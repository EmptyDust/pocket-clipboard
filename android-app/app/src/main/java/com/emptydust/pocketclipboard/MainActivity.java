package com.emptydust.pocketclipboard;

import android.Manifest;
import android.content.ContentValues;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Build;
import android.provider.MediaStore;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import org.json.JSONObject;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends ThemedActivity {
    private static final int CAMERA_REQUEST = 42;
    private static final int GALLERY_REQUEST = 43;
    private EditText codeInput;
    private TextView status;
    private ImageView preview;
    private Uri photoUri;
    private boolean deleteCapturedPhotoAfterSend;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile HttpURLConnection activeConnection;
    private volatile boolean destroyed;
    private boolean sending;
    private Button cameraButton;
    private Button galleryButton;
    private Button settingsButton;
    private String captureCode;
    private String captureServerUrl;
    private Bitmap previewBitmap;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildUi();
        if (state != null) {
            String savedUri = state.getString("photo_uri");
            photoUri = savedUri == null ? null : Uri.parse(savedUri);
            deleteCapturedPhotoAfterSend = state.getBoolean("delete_photo");
            captureCode = state.getString("capture_code");
            captureServerUrl = state.getString("capture_server_url");
        }
    }

    private void buildUi() {
        setContentView(R.layout.activity_main);
        applyInsets(findViewById(R.id.home_page));
        codeInput = findViewById(R.id.pair_code);
        codeInput.setText(settings.pairCode());
        codeInput.setOnFocusChangeListener((view, focused) -> {
            if (!focused) settings.savePairCode(codeInput.getText().toString());
        });
        status = findViewById(R.id.send_status);
        preview = findViewById(R.id.photo_preview);
        cameraButton = findViewById(R.id.take_photo);
        galleryButton = findViewById(R.id.choose_photo);
        settingsButton = findViewById(R.id.open_settings);
        cameraButton.setOnClickListener(view -> takePhoto());
        galleryButton.setOnClickListener(view -> choosePhoto());
        settingsButton.setOnClickListener(view -> openSettings());
    }

    @Override protected void onPause() {
        settings.savePairCode(codeInput.getText().toString());
        super.onPause();
    }

    private void openSettings() {
        if (!sending) startActivity(new Intent(this, SettingsActivity.class));
    }

    private void takePhoto() {
        if (sending) return;
        String code = codeInput.getText().toString().trim();
        if (!code.matches("[0-9]{6}")) {
            codeInput.setError(getString(R.string.pair_code_invalid));
            codeInput.requestFocus(); return;
        }
        settings.savePairCode(code);
        java.util.ArrayList<String> missing = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT <= 28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (!missing.isEmpty()) { requestPermissions(missing.toArray(new String[0]), CAMERA_REQUEST); return; }
        captureCode = code;
        captureServerUrl = settings.serverUrl();
        deleteCapturedPhotoAfterSend = !settings.saveLocalPhoto();
        ContentValues values = new ContentValues(); values.put(MediaStore.Images.Media.DISPLAY_NAME, "PocketClipboard_" + timestamp() + ".jpg"); values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PocketClipboard");
        photoUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (photoUri == null) { status.setText("无法创建照片文件"); return; }
        // The camera is a separate app. A pending MediaStore item can be unreadable to it,
        // so make the output URI visible and explicitly grant it read/write access.
        status.setText(getString(R.string.opening_camera));
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
        intent.setClipData(ClipData.newRawUri("Pocket Clipboard photo", photoUri));
        int uriPermissions = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        intent.addFlags(uriPermissions);
        for (ResolveInfo handler : getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            grantUriPermission(handler.activityInfo.packageName, photoUri, uriPermissions);
        }
        try {
            startActivityForResult(intent, CAMERA_REQUEST);
        } catch (Exception error) {
            cleanupPhoto(photoUri, true); photoUri = null;
            status.setText(getString(R.string.camera_open_failed, error.getMessage()));
        }
    }

    private void choosePhoto() {
        if (sending) return;
        String code = codeInput.getText().toString().trim();
        if (!code.matches("[0-9]{6}")) {
            codeInput.setError(getString(R.string.pair_code_invalid));
            codeInput.requestFocus(); return;
        }
        settings.savePairCode(code);
        captureCode = code;
        captureServerUrl = settings.serverUrl();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, GALLERY_REQUEST);
        } catch (Exception error) {
            status.setText(getString(R.string.gallery_open_failed, error.getMessage()));
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != CAMERA_REQUEST || results.length == 0) return;
        for (int result : results) {
            if (result != PackageManager.PERMISSION_GRANTED) { status.setText(getString(R.string.permission_required)); return; }
        }
        takePhoto();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CAMERA_REQUEST && request != GALLERY_REQUEST) return;
        if (result != RESULT_OK) {
            if (request == CAMERA_REQUEST) { cleanupPhoto(photoUri, true); photoUri = null; }
            status.setText(request == CAMERA_REQUEST ? getString(R.string.camera_cancelled) : getString(R.string.gallery_cancelled)); return;
        }
        if (request == GALLERY_REQUEST) {
            if (data == null || data.getData() == null) return;
            photoUri = data.getData();
            deleteCapturedPhotoAfterSend = false;
        }
        if (photoUri == null || sending) return;
        if (request == CAMERA_REQUEST && !deleteCapturedPhotoAfterSend) publishCapturedPhoto();
        status.setText(request == CAMERA_REQUEST ? getString(R.string.sending_photo) : getString(R.string.sending_gallery));
        final Uri selectedUri = photoUri;
        final boolean deleteAfterSend = deleteCapturedPhotoAfterSend;
        final String code = captureCode == null ? settings.pairCode() : captureCode;
        final String serverUrl = captureServerUrl == null ? settings.serverUrl() : captureServerUrl;
        final String token = settings.token();
        setSending(true);
        worker.execute(() -> {
            Bitmap thumbnail = null;
            try {
                byte[] bytes = compressPhoto(selectedUri);
                if (Thread.currentThread().isInterrupted() || destroyed) return;
                BitmapFactory.Options previewOptions = new BitmapFactory.Options();
                previewOptions.inSampleSize = 4;
                thumbnail = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, previewOptions);
                String hostedStatus = upload(bytes, code, token, serverUrl);
                final Bitmap readyPreview = thumbnail;
                thumbnail = null;
                runOnUiThread(() -> {
                    if (destroyed) { if (readyPreview != null) readyPreview.recycle(); return; }
                    status.setText(uploadStatusText(hostedStatus));
                    preview.setImageBitmap(readyPreview);
                    findViewById(R.id.preview_placeholder).setVisibility(android.view.View.GONE);
                    if (previewBitmap != null) previewBitmap.recycle();
                    previewBitmap = readyPreview;
                });
            } catch (Exception error) {
                runOnUiThread(() -> { if (!destroyed) status.setText(getString(R.string.send_failed, error.getMessage())); });
            } finally {
                if (thumbnail != null) thumbnail.recycle();
                cleanupPhoto(selectedUri, deleteAfterSend);
                runOnUiThread(() -> { if (!destroyed) { photoUri = null; setSending(false); } });
            }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (photoUri != null) state.putString("photo_uri", photoUri.toString());
        state.putBoolean("delete_photo", deleteCapturedPhotoAfterSend);
        state.putString("capture_code", captureCode);
        state.putString("capture_server_url", captureServerUrl);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
        HttpURLConnection connection = activeConnection;
        if (connection != null) connection.disconnect();
        preview.setImageDrawable(null);
        if (previewBitmap != null) previewBitmap.recycle();
        super.onDestroy();
    }

    private void setSending(boolean value) {
        sending = value;
        cameraButton.setEnabled(!value);
        codeInput.setEnabled(!value);
        galleryButton.setEnabled(!value);
        settingsButton.setEnabled(!value);
    }

    private String timestamp() { return new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date()); }

    private void publishCapturedPhoto() { if (Build.VERSION.SDK_INT >= 29 && photoUri != null) { ContentValues values = new ContentValues(); values.put(MediaStore.Images.Media.IS_PENDING, 0); getContentResolver().update(photoUri, values, null, null); } }

    private void cleanupPhoto(Uri uri, boolean delete) {
        if (uri == null || !delete) return;
        try { getContentResolver().delete(uri, null, null); } catch (Exception ignored) { }
    }

    private byte[] compressPhoto(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(input, null, bounds); }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new Exception("无法读取照片");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 2200) options.inSampleSize *= 2;
        Bitmap source;
        try (InputStream input = getContentResolver().openInputStream(uri)) { source = BitmapFactory.decodeStream(input, null, options); }
        if (source == null) throw new Exception("无法读取照片");
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!source.compress(Bitmap.CompressFormat.JPEG, 82, output)) throw new Exception("无法压缩照片");
            byte[] bytes = output.toByteArray();
            if (bytes.length > 8 * 1024 * 1024) throw new Exception("压缩后图片超过 8 MB");
            return bytes;
        } finally { source.recycle(); }
    }

    private String upload(byte[] bytes, String code, String token, String serverUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(serverUrl + "/api/room/" + code + "/image").openConnection();
        activeConnection = connection;
        try {
            if (destroyed || Thread.currentThread().isInterrupted()) throw new Exception("发送已取消");
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setConnectTimeout(15000); connection.setReadTimeout(30000);
            connection.setRequestProperty("Content-Type", "image/jpeg");
            if (!token.isEmpty()) connection.setRequestProperty("X-Sevenbu-Token", token);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
            int response = connection.getResponseCode();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream input = response >= 200 && response < 300 ? connection.getInputStream() : connection.getErrorStream()) {
                if (input != null) {
                    byte[] buffer = new byte[1024]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (body.size() + count > 65536) throw new Exception("服务器响应过大");
                        body.write(buffer, 0, count);
                    }
                }
            }
            if (response < 200 || response >= 300) throw new Exception("服务器返回 " + response);
            return new JSONObject(body.toString("UTF-8")).optString("hostedStatus", "disabled");
        } finally {
            connection.disconnect();
            activeConnection = null;
        }
    }

    private String uploadStatusText(String hostedStatus) {
        if ("pending".equals(hostedStatus)) return getString(R.string.archive_pending);
        if ("completed".equals(hostedStatus)) return getString(R.string.archive_completed);
        if ("failed".equals(hostedStatus)) return getString(R.string.archive_failed);
        return getString(R.string.sent);
    }

}
