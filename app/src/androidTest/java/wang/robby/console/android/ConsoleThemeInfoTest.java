package wang.robby.console.android;

import android.test.InstrumentationTestCase;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Offline view regression tests: no Activity, account, preferences or API access. */
public final class ConsoleThemeInfoTest extends InstrumentationTestCase {
    public void testNotesAreCreatedOnlyOnFirstExpansionAndReused() {
        getInstrumentation().runOnMainSync(() -> {
            ConsoleTheme theme = new ConsoleTheme(getInstrumentation().getTargetContext(), false, 50);
            List<String> notes = new ArrayList<>(List.of("第一条说明", "第二条说明\n补充内容"));
            LinearLayout box = theme.info(notes);
            View button = box.getChildAt(0);
            LinearLayout panel = (LinearLayout) box.getChildAt(1);
            assertEquals(View.GONE, panel.getVisibility());
            assertEquals("Collapsed notes must not allocate TextViews", 0, panel.getChildCount());
            assertButtonState(button, "已收起");
            // Keep the call-time contents, as the former eager implementation did.
            notes.clear();
            assertTrue(button.performClick());
            assertEquals(View.VISIBLE, panel.getVisibility());
            assertEquals(2, panel.getChildCount());
            assertButtonState(button, "已展开");
            String[] expected = {"第一条说明", "第二条说明\n补充内容"};
            for (int i = 0; i < expected.length; i++) {
                TextView text = (TextView) panel.getChildAt(i);
                assertEquals(expected[i], text.getText().toString());
                assertEquals(View.VISIBLE, text.getVisibility());
                assertEquals(theme.dp(2), text.getPaddingTop());
                assertFalse(text.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                assertFalse(text.getImportantForAccessibility() == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            assertEquals(theme.dp(12), panel.getPaddingLeft());
            assertEquals(theme.dp(8), panel.getPaddingTop());
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panel.getLayoutParams();
            assertEquals(theme.dp(6), lp.leftMargin);
            View first = panel.getChildAt(0);
            assertTrue(button.performClick());
            assertEquals(View.GONE, panel.getVisibility());
            assertButtonState(button, "已收起");
            assertTrue(button.performClick());
            assertEquals(View.VISIBLE, panel.getVisibility());
            assertEquals(2, panel.getChildCount());
            assertSame(first, panel.getChildAt(0));
        });
    }

    public void testEmptyNotesCanBeExpandedAndCollapsedRepeatedly() {
        getInstrumentation().runOnMainSync(() -> {
            LinearLayout box = new ConsoleTheme(getInstrumentation().getTargetContext(), false, 50).info(List.of());
            View button = box.getChildAt(0);
            LinearLayout panel = (LinearLayout) box.getChildAt(1);
            for (int i = 0; i < 3; i++) {
                assertTrue(button.performClick());
                assertEquals(View.VISIBLE, panel.getVisibility());
                assertEquals(0, panel.getChildCount());
                assertButtonState(button, "已展开");
                assertTrue(button.performClick());
                assertEquals(View.GONE, panel.getVisibility());
                assertButtonState(button, "已收起");
            }
        });
    }

    private static void assertButtonState(View button, String state) {
        assertTrue(button.isFocusable());
        assertTrue(button.isClickable());
        assertEquals("说明", button.getContentDescription().toString());
        assertEquals(state, button.getStateDescription().toString());
    }
}
