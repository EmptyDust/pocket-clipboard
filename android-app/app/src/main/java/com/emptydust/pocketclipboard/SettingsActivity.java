package com.emptydust.pocketclipboard;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

public class SettingsActivity extends ThemedActivity {
    private EditText serverInput;
    private EditText tokenInput;
    private Switch saveLocal;
    private RadioGroup theme;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_settings);
        applyInsets(findViewById(R.id.settings_page));
        serverInput = findViewById(R.id.server_url);
        tokenInput = findViewById(R.id.sevenbu_token);
        saveLocal = findViewById(R.id.save_local_photo);
        theme = findViewById(R.id.theme_mode);
        status = findViewById(R.id.settings_status);
        serverInput.setText(settings.serverUrl());
        tokenInput.setText(settings.token());
        saveLocal.setChecked(settings.saveLocalPhoto());
        String mode = settings.themeMode();
        theme.check(SettingsStore.THEME_LIGHT.equals(mode) ? R.id.theme_light
                : SettingsStore.THEME_DARK.equals(mode) ? R.id.theme_dark : R.id.theme_system);
        findViewById(R.id.back_button).setOnClickListener(view -> finish());
        findViewById(R.id.save_settings).setOnClickListener(view -> save());
    }

    private void save() {
        String server = SettingsStore.normalizeServerUrl(serverInput.getText().toString());
        if (server == null) {
            serverInput.setError(getString(R.string.server_url_invalid)); serverInput.requestFocus(); return;
        }
        int selected = theme.getCheckedRadioButtonId();
        String mode = selected == R.id.theme_light ? SettingsStore.THEME_LIGHT
                : selected == R.id.theme_dark ? SettingsStore.THEME_DARK : SettingsStore.THEME_SYSTEM;
        try {
            settings.save(settings.pairCode(), server, tokenInput.getText().toString(), saveLocal.isChecked(), mode);
            finish();
        } catch (Exception error) {
            status.setText(getString(R.string.settings_save_failed));
        }
    }
}
