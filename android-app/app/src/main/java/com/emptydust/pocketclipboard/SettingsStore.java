package com.emptydust.pocketclipboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.net.URL;
import java.security.KeyStore;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SettingsStore {
    static final String DEFAULT_SERVER_URL = "https://pocket.emptydust.com";
    static final String THEME_SYSTEM = "system";
    static final String THEME_LIGHT = "light";
    static final String THEME_DARK = "dark";
    private final SharedPreferences preferences;

    SettingsStore(Context context) {
        // Keep the existing preferences and Keystore alias so upgrades retain configuration.
        preferences = context.getSharedPreferences("pocket_clipboard", Context.MODE_PRIVATE);
    }

    String pairCode() { return preferences.getString("pair_code", ""); }
    boolean savePairCode(String value) {
        String code = value.trim();
        if (!code.isEmpty() && !code.matches("[0-9]{6}")) return false;
        preferences.edit().putString("pair_code", code).apply();
        return true;
    }
    boolean saveLocalPhoto() { return preferences.getBoolean("save_local_photo", true); }
    String themeMode() { return preferences.getString("theme_mode", THEME_SYSTEM); }
    String serverUrl() {
        String saved = normalizeServerUrl(preferences.getString("server_url", DEFAULT_SERVER_URL));
        return saved == null ? DEFAULT_SERVER_URL : saved;
    }

    int nightMode(Configuration system) {
        if (THEME_LIGHT.equals(themeMode())) return Configuration.UI_MODE_NIGHT_NO;
        if (THEME_DARK.equals(themeMode())) return Configuration.UI_MODE_NIGHT_YES;
        return (system.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
    }

    String token() {
        try {
            String encrypted = preferences.getString("sevenbu_token", "");
            String iv = preferences.getString("sevenbu_token_iv", "");
            if (encrypted.isEmpty() || iv.isEmpty()) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, tokenKey(), new GCMParameterSpec(128, Base64.getDecoder().decode(iv)));
            return new String(cipher.doFinal(Base64.getDecoder().decode(encrypted)), "UTF-8");
        } catch (Exception ignored) { return ""; }
    }

    void save(String code, String serverUrl, String token, boolean saveLocal, String theme) throws Exception {
        String normalized = normalizeServerUrl(serverUrl);
        code = code.trim();
        token = token.trim();
        if (!code.isEmpty() && !code.matches("[0-9]{6}")) throw new IllegalArgumentException("请输入六位数字配对码");
        if (normalized == null) throw new IllegalArgumentException("请输入有效的 http:// 或 https:// 服务器地址");
        if (!THEME_SYSTEM.equals(theme) && !THEME_LIGHT.equals(theme) && !THEME_DARK.equals(theme)) {
            throw new IllegalArgumentException("请选择外观模式");
        }
        SharedPreferences.Editor editor = preferences.edit();
        if (token.isEmpty()) {
            editor.remove("sevenbu_token").remove("sevenbu_token_iv");
        } else if (!token.equals(token())) {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, tokenKey());
            byte[] encrypted = cipher.doFinal(token.getBytes("UTF-8"));
            editor.putString("sevenbu_token", Base64.getEncoder().encodeToString(encrypted))
                    .putString("sevenbu_token_iv", Base64.getEncoder().encodeToString(cipher.getIV()));
        }
        // Apply the entire form only after validation and encryption succeed.
        editor.putString("pair_code", code).putString("server_url", normalized)
                .putBoolean("save_local_photo", saveLocal).putString("theme_mode", theme).apply();
    }

    static String normalizeServerUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return null;
        try {
            URL parsed = new URL(value);
            parsed.toURI();
            String protocol = parsed.getProtocol();
            if (!("http".equalsIgnoreCase(protocol) || "https".equalsIgnoreCase(protocol))
                    || parsed.getHost().isEmpty() || parsed.getUserInfo() != null
                    || parsed.getQuery() != null || parsed.getRef() != null
                    || parsed.getPort() == 0 || parsed.getPort() > 65535) return null;
            while (value.endsWith("/")) value = value.substring(0, value.length() - 1);
            return value;
        } catch (Exception ignored) { return null; }
    }

    private SecretKey tokenKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        String alias = "pocket_clipboard_sevenbu";
        if (!store.containsAlias(alias)) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(alias, null);
    }
}
