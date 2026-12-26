package dev.shahrear.visave;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FooterTest {
    @Test @Config(qualifiers = "notnight-mdpi")
    public void lightMode() { checkScreens(); }

    @Test @Config(qualifiers = "night-mdpi")
    public void darkMode() { checkScreens(); }

    private void checkScreens() {
        checkScreen(DashboardActivity.class);
        checkScreen(SettingsActivity.class);
    }

    private <T extends MainScreenActivity> void checkScreen(Class<T> type) {
        try (ActivityController<T> controller = Robolectric.buildActivity(type).setup()) {
            T activity = controller.get();
            View root = activity.findViewById(R.id.main_screen);
            TextView footer = activity.findViewById(R.id.visave_developer_credit);
            ScrollView content = activity.findViewById(R.id.screen_content);
            assertEquals("Developed by - shahriar-dev", footer.getText().toString());
            int background = ((ColorDrawable) footer.getBackground()).getColor();
            assertTrue(ColorUtils.calculateContrast(footer.getCurrentTextColor(), background) >= 4.5);

            for (int[] size : new int[][] {{320, 480}, {640, 320}, {800, 1280}}) {
                for (int bottom : new int[] {16, 48}) {
                    WindowInsetsCompat bounds = new WindowInsetsCompat.Builder()
                            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, bottom))
                            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0))
                            .build();
                    ViewCompat.dispatchApplyWindowInsets(root, bounds);
                    root.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
                    root.layout(0, 0, size[0], size[1]);
                    assertTrue(footer.getHeight() > 0);
                    assertEquals(size[1] - bottom, ((View)root.findViewById(R.id.navigation)).getBottom());
                    assertTrue(content.getBottom() <= footer.getTop());
                    content.scrollTo(0, content.getChildAt(0).getHeight());
                    assertEquals(size[1] - bottom, ((View)root.findViewById(R.id.navigation)).getBottom());
                }
            }
        }
    }
}
