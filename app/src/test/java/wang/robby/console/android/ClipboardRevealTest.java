package wang.robby.console.android;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class ClipboardRevealTest {
    private static final String ID = "0123456789abcdef0123456789abcdef";

    @Test public void revealRouteIsRegisteredForOneLowercaseHexItem() {
        assertEquals("clipboard/" + ID + "/reveal", MobileApi.checkedPath(ClipboardReveal.route(ID)));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.route("0123456789ABCDEF0123456789ABCDEF"));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.route("../reveal"));
        assertThrows(IllegalArgumentException.class, () -> MobileApi.checkedPath("clipboard/" + ID + "/delete"));
        assertThrows(IllegalArgumentException.class, () -> MobileApi.checkedPath("clipboard/abc/reveal"));
    }

    @Test public void contentIsTakenOnlyFromTheItemAskedFor() throws Exception {
        JSONObject ok = new JSONObject().put("apiVersion", "2026-07-01").put("item", new JSONObject().put("id", ID).put("content", "你好\nworld"));
        assertEquals("你好\nworld", ClipboardReveal.content(ok, ID));
        assertEquals("", ClipboardReveal.content(new JSONObject().put("item", new JSONObject().put("id", ID).put("content", "")), ID));
        JSONObject other = new JSONObject().put("item", new JSONObject().put("id", "f".repeat(32)).put("content", "x"));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.content(other, ID));
        JSONObject notText = new JSONObject().put("item", new JSONObject().put("id", ID).put("content", 42));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.content(notText, ID));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.content(new JSONObject(), ID));
        JSONObject huge = new JSONObject().put("item", new JSONObject().put("id", ID).put("content", "a".repeat(ClipboardReveal.MAX_CHARACTERS + 1)));
        assertThrows(IllegalArgumentException.class, () -> ClipboardReveal.content(huge, ID));
    }
    @Test public void copyReportsSuccessOnlyAfterTheWriterAcceptsTheText() {
        String[] written = { null };
        assertTrue(ClipboardReveal.copy(value -> { written[0] = value; return true; }, "synthetic body"));
        assertEquals("synthetic body", written[0]);
        assertTrue(ClipboardReveal.copyStatus(true).startsWith("已复制"));
    }

    @Test public void missingClipboardServiceDoesNotReportSuccess() {
        assertFalse(ClipboardReveal.copy(value -> false, "synthetic body"));
        assertFalse(ClipboardReveal.copy((ClipboardReveal.ClipboardWriter) null, "synthetic body"));
        assertCopyFailureStatus();
    }

    @Test public void clipboardRejectionAndPlatformFailureAllowRetryWithTheSameBody() {
        for (RuntimeException error : new RuntimeException[] { new SecurityException("denied"), new IllegalStateException("unavailable") }) {
            String[] attempted = { null };
            ClipboardReveal.ClipboardWriter writer = value -> { attempted[0] = value; throw error; };
            assertFalse(ClipboardReveal.copy(writer, "synthetic body"));
            assertEquals("synthetic body", attempted[0]);
            assertTrue(ClipboardReveal.copy(value -> value.equals(attempted[0]), "synthetic body"));
        }
        assertCopyFailureStatus();
    }

    private static void assertCopyFailureStatus() {
        String status = ClipboardReveal.copyStatus(false);
        assertFalse(status.contains("已复制"));
        assertFalse(status.contains("已清除"));
        assertTrue(status.contains("重试"));
        assertTrue(status.contains("选择文字"));
        assertEquals(60_000L, ClipboardReveal.LIFETIME_MS);
    }
}
