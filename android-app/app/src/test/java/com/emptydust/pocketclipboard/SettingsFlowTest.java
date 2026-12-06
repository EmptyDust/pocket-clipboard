package com.emptydust.pocketclipboard;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Switch;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 28, 35})
public class SettingsFlowTest {
    private SharedPreferences preferences;
    private SettingsStore store;

    @Before public void reset() {
        Context context = RuntimeEnvironment.getApplication();
        preferences = context.getSharedPreferences("pocket_clipboard", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        store = new SettingsStore(context);
    }

    @Test public void legacyConfigurationStillLoads() {
        preferences.edit().putString("pair_code", "123456").putString("server_url", "http://192.168.1.2:8787/")
                .putBoolean("save_local_photo", false).commit();
        assertEquals("123456", store.pairCode());
        assertEquals("http://192.168.1.2:8787", store.serverUrl());
        assertFalse(store.saveLocalPhoto());
        assertEquals(SettingsStore.THEME_SYSTEM, store.themeMode());
    }

    @Test public void settingsFormSavesAllFieldsAndReturnsHome() {
        SettingsActivity page = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        store.savePairCode("654321");
        ((EditText) page.findViewById(R.id.server_url)).setText(" http://192.168.1.10:8787/// ");
        ((Switch) page.findViewById(R.id.save_local_photo)).setChecked(false);
        ((RadioGroup) page.findViewById(R.id.theme_mode)).check(R.id.theme_dark);
        page.findViewById(R.id.save_settings).performClick();
        assertTrue(page.isFinishing());
        assertEquals("654321", store.pairCode());
        assertEquals("http://192.168.1.10:8787", store.serverUrl());
        assertFalse(store.saveLocalPhoto());
        assertEquals(SettingsStore.THEME_DARK, store.themeMode());
        SettingsActivity reopened = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNull(reopened.findViewById(R.id.pair_code));
        assertEquals("654321", store.pairCode());
        assertEquals(R.id.theme_dark, ((RadioGroup) reopened.findViewById(R.id.theme_mode)).getCheckedRadioButtonId());
        assertNight(reopened, Configuration.UI_MODE_NIGHT_YES);
    }

    @Test public void invalidServerDoesNotReplaceSavedConfiguration() throws Exception {
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_LIGHT);
        SettingsActivity page = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        EditText url = page.findViewById(R.id.server_url);
        url.setText("https://example.com/?token=secret");
        page.findViewById(R.id.save_settings).performClick();
        assertFalse(page.isFinishing());
        assertNotNull(url.getError());
        assertEquals("123456", store.pairCode());
        assertEquals(SettingsStore.DEFAULT_SERVER_URL, store.serverUrl());
    }

    @Test public void shortPairCodeIsRejectedWithoutSaving() {
        MainActivity page = Robolectric.buildActivity(MainActivity.class).setup().get();
        EditText code = page.findViewById(R.id.pair_code);
        code.setText("123");
        page.findViewById(R.id.take_photo).performClick();
        assertNotNull(code.getError());
        assertFalse(page.isFinishing());
        assertEquals("", store.pairCode());
    }

    @Test public void returningWithoutSavingKeepsExistingConfiguration() {
        SettingsActivity page = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        ((EditText) page.findViewById(R.id.server_url)).setText("https://example.com");
        ((RadioGroup) page.findViewById(R.id.theme_mode)).check(R.id.theme_dark);
        page.findViewById(R.id.back_button).performClick();
        assertTrue(page.isFinishing());
        assertEquals("", store.pairCode());
        assertEquals(SettingsStore.THEME_SYSTEM, store.themeMode());
    }

    @Test public void homeOnlyEditsPairCodeAndUnpairedShutterStaysOnHome() {
        MainActivity page = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(page.findViewById(R.id.pair_code));
        assertNull(page.findViewById(R.id.server_url));
        assertNull(page.findViewById(R.id.sevenbu_token));
        assertNotNull(page.findViewById(R.id.choose_photo));
        assertNotNull(page.findViewById(R.id.take_photo));
        page.findViewById(R.id.take_photo).performClick();
        Intent next = shadowOf(page).getNextStartedActivity();
        assertNull(next);
        assertNotNull(((EditText) page.findViewById(R.id.pair_code)).getError());
    }

    @Test public void dayModeOverridesDarkSystem() throws Exception {
        RuntimeEnvironment.setQualifiers("+night");
        store.save("", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_LIGHT);
        assertNight(Robolectric.buildActivity(MainActivity.class).setup().get(), Configuration.UI_MODE_NIGHT_NO);
    }

    @Test public void galleryUsesSystemDocumentPickerWithoutReadPermissions() throws Exception {
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_SYSTEM);
        MainActivity page = Robolectric.buildActivity(MainActivity.class).setup().get();
        page.findViewById(R.id.choose_photo).performClick();
        Intent picker = shadowOf(page).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertEquals("image/*", picker.getType());
        assertTrue(picker.hasCategory(Intent.CATEGORY_OPENABLE));
        String[] requested = page.getPackageManager().getPackageInfo(page.getPackageName(), android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions;
        for (String permission : requested) {
            assertNotEquals("android.permission.READ_MEDIA_IMAGES", permission);
            if (android.os.Build.VERSION.SDK_INT >= 29) assertNotEquals("android.permission.READ_EXTERNAL_STORAGE", permission);
        }
    }

    @Test public void nightModeOverridesLightSystem() throws Exception {
        RuntimeEnvironment.setQualifiers("+notnight");
        store.save("", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_DARK);
        assertNight(Robolectric.buildActivity(MainActivity.class).setup().get(), Configuration.UI_MODE_NIGHT_YES);
    }

    @Test public void systemThemeFollowsBothSystemModes() {
        RuntimeEnvironment.setQualifiers("+night");
        assertNight(Robolectric.buildActivity(MainActivity.class).setup().get(), Configuration.UI_MODE_NIGHT_YES);
        RuntimeEnvironment.setQualifiers("+notnight");
        assertNight(Robolectric.buildActivity(MainActivity.class).setup().get(), Configuration.UI_MODE_NIGHT_NO);
    }

    @Test public void clearingTokenRemovesBothLegacyCiphertextFields() throws Exception {
        preferences.edit().putString("sevenbu_token", "old-ciphertext").putString("sevenbu_token_iv", "old-iv").commit();
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_SYSTEM);
        assertFalse(preferences.contains("sevenbu_token"));
        assertFalse(preferences.contains("sevenbu_token_iv"));
    }

    @Test public void malformedUrlsAreRejected() {
        for (String value : new String[] {"", "example.com", "ftp://example.com", "https://user:password@example.com",
                "https://example.com/#fragment", "http://example.com:70000", "http://bad host"}) {
            assertNull(value, SettingsStore.normalizeServerUrl(value));
        }
    }

    @Test public void pairCodePersistsWhenOpeningSettings() {
        org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity page = controller.get();
        ((EditText) page.findViewById(R.id.pair_code)).setText("654321");
        page.findViewById(R.id.open_settings).performClick();
        assertEquals(SettingsActivity.class.getName(), shadowOf(page).getNextStartedActivity().getComponent().getClassName());
        controller.pause();
        assertEquals("654321", store.pairCode());
        assertEquals("654321", ((EditText) Robolectric.buildActivity(MainActivity.class).setup().get()
                .findViewById(R.id.pair_code)).getText().toString());
    }

    @Test public void changingThemeWhileHomeIsPausedAppliesOnReturn() throws Exception {
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_LIGHT);
        org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        controller.pause();
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_DARK);
        controller.resume();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNight(controller.get(), Configuration.UI_MODE_NIGHT_YES);
    }

    @Test public void switchingFromManualToSystemRecreatesEvenWhenColorsMatch() throws Exception {
        RuntimeEnvironment.setQualifiers("+notnight");
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_LIGHT);
        org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity original = controller.get();
        controller.pause();
        store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, SettingsStore.THEME_SYSTEM);
        controller.resume();
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNotSame(original, controller.get());
        assertNight(controller.get(), Configuration.UI_MODE_NIGHT_NO);
    }

    @Test public void cameraIntentAndDestinationSurviveActivityRecreation() throws Exception {
        store.save("123456", "http://192.168.1.2:8787", "", false, SettingsStore.THEME_SYSTEM);
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.CAMERA, android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        MainActivity page = Robolectric.buildActivity(MainActivity.class).setup().get();
        page.findViewById(R.id.take_photo).performClick();
        Intent capture = shadowOf(page).getNextStartedActivityForResult().intent;
        assertEquals(android.provider.MediaStore.ACTION_IMAGE_CAPTURE, capture.getAction());
        assertNotNull(capture.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT));
        assertNotNull(capture.getClipData());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                capture.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        android.os.Bundle saved = new android.os.Bundle();
        page.onSaveInstanceState(saved);
        store.save("654321", "https://example.com", "", true, SettingsStore.THEME_SYSTEM);
        MainActivity restored = Robolectric.buildActivity(MainActivity.class).create(saved).start().restoreInstanceState(saved).resume().get();
        android.os.Bundle afterRestore = new android.os.Bundle();
        restored.onSaveInstanceState(afterRestore);
        assertEquals("123456", afterRestore.getString("capture_code"));
        assertEquals("http://192.168.1.2:8787", afterRestore.getString("capture_server_url"));
        assertTrue(afterRestore.getBoolean("delete_photo"));
    }

    private void assertNight(android.app.Activity activity, int mode) {
        assertEquals(mode, activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK);
        int background = activity.getColor(R.color.page_background);
        assertEquals(mode == Configuration.UI_MODE_NIGHT_YES ? 0xff111917 : 0xfff5f3ed, background);
    }

}
