package com.emptydust.pocketclipboard;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.ScrollView;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;

/** Renders the actual Android views for visual review; these are not device screenshots. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w393dp-h852dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UiPreviewTest {
    @Test public void renderHomeAndSettingsInBothThemes() throws Exception {
        SettingsStore store = new SettingsStore(RuntimeEnvironment.getApplication());
        for (String mode : new String[] {SettingsStore.THEME_LIGHT, SettingsStore.THEME_DARK}) {
            store.save("123456", SettingsStore.DEFAULT_SERVER_URL, "", true, mode);
            try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
                render(controller.get(), R.id.home_page, "home-" + mode);
            }
            try (ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class).setup()) {
                render(controller.get(), R.id.settings_page, "settings-" + mode);
            }
        }
    }

    private void render(Activity page, int rootId, String name) throws Exception {
        View root = page.findViewById(rootId);
        int width = 1179;
        int height = 2556;
        if (root instanceof ScrollView) {
            View content = ((ScrollView) root).getChildAt(0);
            content.measure(View.MeasureSpec.makeMeasureSpec(width - root.getPaddingLeft() - root.getPaddingRight(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            height = Math.max(height, content.getMeasuredHeight() + root.getPaddingTop() + root.getPaddingBottom());
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(page.getColor(R.color.page_background));
        root.draw(canvas);
        File directory = new File("build/reports/ui-previews");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        try (FileOutputStream output = new FileOutputStream(new File(directory, name + ".png"))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
        bitmap.recycle();
    }
}
