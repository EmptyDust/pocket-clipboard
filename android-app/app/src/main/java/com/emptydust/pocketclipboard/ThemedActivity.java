package com.emptydust.pocketclipboard;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

public abstract class ThemedActivity extends Activity {
    protected SettingsStore settings;
    private int appliedNightMode;
    private String appliedThemeMode;

    @Override protected void attachBaseContext(Context base) {
        settings = new SettingsStore(base);
        Configuration system = base.getApplicationContext().getResources().getConfiguration();
        appliedNightMode = settings.nightMode(system);
        appliedThemeMode = settings.themeMode();
        if (SettingsStore.THEME_SYSTEM.equals(appliedThemeMode)) {
            super.attachBaseContext(base);
            return;
        }
        Configuration override = new Configuration();
        override.uiMode = (system.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | appliedNightMode;
        super.attachBaseContext(base.createConfigurationContext(override));
    }

    @Override protected void onCreate(Bundle state) {
        setTheme(R.style.AppTheme);
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            View decor = getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(appliedNightMode == Configuration.UI_MODE_NIGHT_NO
                    ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            getWindow().setNavigationBarColor(0xff111917);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!appliedThemeMode.equals(settings.themeMode())
                || appliedNightMode != settings.nightMode(getApplicationContext().getResources().getConfiguration())) recreate();
    }

    protected void applyInsets(View root) {
        int horizontal = Math.round(24 * getResources().getDisplayMetrics().density);
        int vertical = Math.round(16 * getResources().getDisplayMetrics().density);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(horizontal + insets.getSystemWindowInsetLeft(), vertical + insets.getSystemWindowInsetTop(),
                    horizontal + insets.getSystemWindowInsetRight(), vertical + insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        root.requestApplyInsets();
    }
}
