package com.emptydust.pocketclipboard;

import android.Manifest;
import android.app.Activity;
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
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import org.json.JSONObject;
import java.security.KeyStore;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class MainActivity extends Activity {
    private static final String DEFAULT_API_BASE = "https://pocket.emptydust.com";
    private static final String SERVER_URL_KEY = "server_url";
    private static final int CAMERA_REQUEST = 42;
    private static final int GALLERY_REQUEST = 43;
    private static final int GALLERY_PERMISSION_REQUEST = 44;
    private EditText codeInput;
    private EditText serverUrlInput;
    private EditText tokenInput;
    private Switch saveLocalSwitch;
    private TextView status;
    private ImageView preview;
    private Uri photoUri;
    private boolean deleteCapturedPhotoAfterSend;
    private SharedPreferences preferences;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile HttpURLConnection activeConnection;
    private volatile boolean destroyed;
    private boolean sending;
    private Button cameraButton;
    private Button galleryButton;
    private Bitmap previewBitmap;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("pocket_clipboard", MODE_PRIVATE);
        buildUi();
        if (state != null) {
            String savedUri = state.getString("photo_uri");
            photoUri = savedUri == null ? null : Uri.parse(savedUri);
            deleteCapturedPhotoAfterSend = state.getBoolean("delete_photo");
        }
    }

    private void buildUi() {
        int pad = dp(24);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setPadding(pad, dp(32), pad, pad); root.setBackgroundColor(0xfff4f1ea);

        TextView title = text("Pocket Clipboard", 28, 0xff1e2422);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView subtitle = text("手机拍照，直接发送到电脑剪贴板", 16, 0xff737a75);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2); subParams.topMargin = dp(8); root.addView(subtitle, subParams);

        codeInput = new EditText(this); codeInput.setHint("输入电脑上的六位配对码"); codeInput.setInputType(2); codeInput.setSingleLine(); codeInput.setTextSize(20); codeInput.setGravity(Gravity.CENTER); codeInput.setPadding(dp(12), 0, dp(12), 0);
        codeInput.setText(preferences.getString("pair_code", ""));
        codeInput.setSelectAllOnFocus(true);
        codeInput.setOnFocusChangeListener((view, focused) -> { if (!focused) saveCode(); });
        LinearLayout.LayoutParams codeParams = new LinearLayout.LayoutParams(-1, dp(58)); codeParams.topMargin = dp(30); root.addView(codeInput, codeParams);

        TextView serverLabel = text("服务器 URL", 13, 0xff737a75); LinearLayout.LayoutParams serverLabelParams = new LinearLayout.LayoutParams(-1, -2); serverLabelParams.topMargin = dp(8); root.addView(serverLabel, serverLabelParams);
        serverUrlInput = new EditText(this); serverUrlInput.setHint("例如 https://pocket.emptydust.com"); serverUrlInput.setSingleLine(); serverUrlInput.setTextSize(14); serverUrlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); serverUrlInput.setText(loadServerUrl()); serverUrlInput.setSelectAllOnFocus(true); serverUrlInput.setOnFocusChangeListener((view, focused) -> { if (!focused) saveServerUrl(); });
        LinearLayout.LayoutParams serverParams = new LinearLayout.LayoutParams(-1, dp(48)); serverParams.topMargin = dp(2); root.addView(serverUrlInput, serverParams);

        tokenInput = new EditText(this); tokenInput.setHint("可选：7bu Token（仅本机加密保存）"); tokenInput.setSingleLine(); tokenInput.setTextSize(14); tokenInput.setInputType(0x81); tokenInput.setText(loadToken()); tokenInput.setOnFocusChangeListener((view, focused) -> { if (!focused) saveToken(); });
        LinearLayout.LayoutParams tokenParams = new LinearLayout.LayoutParams(-1, dp(48)); tokenParams.topMargin = dp(10); root.addView(tokenInput, tokenParams);

        saveLocalSwitch = new Switch(this); saveLocalSwitch.setText("保存拍摄原图到手机相册"); saveLocalSwitch.setTextSize(14); saveLocalSwitch.setChecked(preferences.getBoolean("save_local_photo", true)); saveLocalSwitch.setOnCheckedChangeListener((button, checked) -> preferences.edit().putBoolean("save_local_photo", checked).apply());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, dp(44)); saveParams.topMargin = dp(4); root.addView(saveLocalSwitch, saveParams);

        LinearLayout actions = new LinearLayout(this); actions.setOrientation(LinearLayout.HORIZONTAL); actions.setGravity(Gravity.CENTER); actions.setWeightSum(2);
        Button camera = new Button(this); cameraButton = camera; camera.setText("拍照并发送"); camera.setTextSize(16); camera.setOnClickListener(v -> takePhoto());
        Button gallery = new Button(this); galleryButton = gallery; gallery.setText("从相册选择"); gallery.setTextSize(16); gallery.setOnClickListener(v -> choosePhoto());
        actions.addView(camera, new LinearLayout.LayoutParams(0, dp(58), 1)); actions.addView(gallery, new LinearLayout.LayoutParams(0, dp(58), 1));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, dp(58)); buttonParams.topMargin = dp(16); root.addView(actions, buttonParams);

        status = text("输入配对码后即可开始", 15, 0xff737a75); status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2); statusParams.topMargin = dp(14); root.addView(status, statusParams);
        preview = new ImageView(this); preview.setScaleType(ImageView.ScaleType.CENTER_INSIDE); preview.setBackgroundColor(0xfffaf8f2);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, 0, 1); previewParams.topMargin = dp(24); root.addView(preview, previewParams);
        setContentView(root);
    }

    private void takePhoto() {
        if (sending) return;
        String code = codeInput.getText().toString().trim();
        if (!code.matches("\\d{6}")) { status.setText("请输入六位数字配对码"); return; }
        if (!saveServerUrl()) { status.setText("请输入有效的服务器 URL（http:// 或 https://）"); return; }
        saveCode();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_REQUEST); return; }
        boolean saveLocal = saveLocalSwitch.isChecked();
        deleteCapturedPhotoAfterSend = !saveLocal;
        preferences.edit().putBoolean("save_local_photo", saveLocal).apply();
        ContentValues values = new ContentValues(); values.put(MediaStore.Images.Media.DISPLAY_NAME, "PocketClipboard_" + timestamp() + ".jpg"); values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PocketClipboard");
        photoUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (photoUri == null) { status.setText("无法创建照片文件"); return; }
        // The camera is a separate app. A pending MediaStore item can be unreadable to it,
        // so make the output URI visible and explicitly grant it read/write access.
        status.setText("正在打开相机…");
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
            status.setText("无法打开相机：" + error.getMessage());
        }
    }

    private void choosePhoto() {
        if (sending) return;
        String code = codeInput.getText().toString().trim();
        if (!code.matches("\\d{6}")) { status.setText("请输入六位数字配对码"); return; }
        if (!saveServerUrl()) { status.setText("请输入有效的服务器 URL（http:// 或 https://）"); return; }
        deleteCapturedPhotoAfterSend = false;
        saveCode();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES}, GALLERY_PERMISSION_REQUEST); return;
        }
        if (Build.VERSION.SDK_INT < 33 && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, GALLERY_PERMISSION_REQUEST); return;
        }
        openGallery();
    }

    private void openGallery() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*"); intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, GALLERY_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == CAMERA_REQUEST && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) takePhoto();
        if (request == GALLERY_PERMISSION_REQUEST && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openGallery();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CAMERA_REQUEST && result != RESULT_OK) { cleanupPhoto(photoUri, true); photoUri = null; status.setText("拍照已取消"); return; }
        if (request == GALLERY_REQUEST && result == RESULT_OK && data != null && data.getData() != null) photoUri = data.getData();
        if ((request != CAMERA_REQUEST && request != GALLERY_REQUEST) || result != RESULT_OK || photoUri == null) return;
        if (request == CAMERA_REQUEST && saveLocalSwitch.isChecked()) publishCapturedPhoto();
        status.setText(request == CAMERA_REQUEST ? "正在读取照片并发送…" : "正在压缩并发送…");
        saveToken();
        if (sending) return;
        final Uri selectedUri = photoUri;
        final boolean deleteAfterSend = request == CAMERA_REQUEST && deleteCapturedPhotoAfterSend;
        final String code = codeInput.getText().toString().trim();
        final String token = loadToken();
        if (!saveServerUrl()) {
            cleanupPhoto(selectedUri, deleteAfterSend);
            photoUri = null;
            status.setText("请输入有效的服务器 URL（http:// 或 https://）");
            return;
        }
        final String serverUrl = loadServerUrl();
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
                    if (previewBitmap != null) previewBitmap.recycle();
                    previewBitmap = readyPreview;
                });
            } catch (Exception error) {
                runOnUiThread(() -> { if (!destroyed) status.setText("发送失败：" + error.getMessage()); });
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
        cameraButton.setEnabled(!value); galleryButton.setEnabled(!value);
        codeInput.setEnabled(!value); serverUrlInput.setEnabled(!value); tokenInput.setEnabled(!value); saveLocalSwitch.setEnabled(!value);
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
        if ("pending".equals(hostedStatus)) return "已发送到电脑，图床归档中…";
        if ("completed".equals(hostedStatus)) return "已发送到电脑，图床已归档";
        if ("failed".equals(hostedStatus)) return "已发送到电脑，但图床归档失败";
        return "已发送到电脑";
    }

    private void saveToken() { if (tokenInput == null) return; try { String value = tokenInput.getText().toString().trim(); if (value.isEmpty()) { preferences.edit().remove("sevenbu_token").remove("sevenbu_token_iv").apply(); return; } Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, getTokenKey()); byte[] encrypted = cipher.doFinal(value.getBytes("UTF-8")); preferences.edit().putString("sevenbu_token", Base64.getEncoder().encodeToString(encrypted)).putString("sevenbu_token_iv", Base64.getEncoder().encodeToString(cipher.getIV())).apply(); } catch (Exception ignored) { }
    }

    private String loadToken() { try { String encrypted = preferences.getString("sevenbu_token", ""); String iv = preferences.getString("sevenbu_token_iv", ""); if (encrypted.isEmpty() || iv.isEmpty()) return ""; Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, getTokenKey(), new GCMParameterSpec(128, Base64.getDecoder().decode(iv))); return new String(cipher.doFinal(Base64.getDecoder().decode(encrypted)), "UTF-8"); } catch (Exception ignored) { return ""; } }

    private String loadServerUrl() {
        String saved = normalizedServerUrl(preferences.getString(SERVER_URL_KEY, DEFAULT_API_BASE));
        return saved == null ? DEFAULT_API_BASE : saved;
    }

    private boolean saveServerUrl() {
        String normalized = normalizedServerUrl(serverUrlInput == null ? "" : serverUrlInput.getText().toString());
        if (normalized == null) return false;
        serverUrlInput.setText(normalized);
        preferences.edit().putString(SERVER_URL_KEY, normalized).apply();
        return true;
    }

    private String normalizedServerUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return null;
        try {
            URL parsed = new URL(value);
            String protocol = parsed.getProtocol();
            if (!("http".equalsIgnoreCase(protocol) || "https".equalsIgnoreCase(protocol)) || parsed.getHost() == null || parsed.getHost().isEmpty() || parsed.getUserInfo() != null || parsed.getQuery() != null || parsed.getRef() != null) return null;
            while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
            return value;
        } catch (Exception ignored) {
            return null;
        }
    }

    private SecretKey getTokenKey() throws Exception { KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null); String alias = "pocket_clipboard_sevenbu"; if (!store.containsAlias(alias)) { KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"); generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); generator.generateKey(); } return (SecretKey) store.getKey(alias, null); }

    private TextView text(String value, int size, int color) { TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color); return view; }
    private void saveCode() { if (codeInput != null) preferences.edit().putString("pair_code", codeInput.getText().toString().trim()).apply(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
