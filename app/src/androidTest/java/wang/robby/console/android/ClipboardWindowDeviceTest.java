package wang.robby.console.android;

import android.content.ClipData;
import android.test.InstrumentationTestCase;
import java.time.Instant;
import org.json.JSONArray;
import org.json.JSONObject;

/** Instrument Android's real JSON, time and clip classes with in-memory examples only. */
public final class ClipboardWindowDeviceTest extends InstrumentationTestCase {
    private static final String ID = "a123456789abcdefa123456789abcdef";
    private static final String TEXT = "仅限离线测试\n  🪁 ";

    public void testSensitiveDescriptionDoesNotContainOrPersistBody() {
        ClipData clip = ClipboardReveal.sensitiveClip(TEXT);
        assertTrue(clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        assertEquals(1, clip.getItemCount());
        assertEquals(TEXT, clip.getItemAt(0).getText().toString());
        assertFalse(clip.getDescription().getLabel().toString().contains(TEXT));
        assertTrue(ClipboardReveal.copyStatus(true).contains("不会清除"));
    }

    public void testRealJsonClockVisibilityAndVersionGate() throws Exception {
        ClipboardWindow.Sample start = ClipboardWindow.Sample.now();
        Instant instant = Instant.ofEpochMilli(start.wall());
        JSONObject item = new JSONObject().put("id", ID).put("isPublic", false)
                .put("createdAt", instant.minusSeconds(60).toString()).put("expiresAt", instant.plusSeconds(3600).toString());
        JSONObject list = new JSONObject().put("apiVersion", "2026-07-01").put("generatedAt", instant.toString())
                .put("partial", true).put("stale", false).put("items", new JSONArray().put(item))
                .put("sourceStatus", new JSONObject().put("available", true).put("stale", false));
        ClipboardWindow window = new ClipboardWindow(new JSONObject(list.toString()), start, () -> true);
        ClipboardWindow.Row row = window.row(item);
        assertNotNull(row);
        ClipboardWindow.Read read = window.begin(row, () -> {});
        JSONObject revealed = new JSONObject().put("apiVersion", "2026-07-01")
                .put("item", new JSONObject(item.toString()).put("content", TEXT));
        String text = row.verifiedText(new JSONObject(revealed.toString()));
        assertEquals(TEXT,text);
        assertTrue(read.open());
        String hash = ClipboardActions.sha256Hex(text);
        JSONObject versioned = new JSONObject(item.toString()).put("revision", 3).put("contentHash", hash);
        JSONObject state = new JSONObject().put("schemaVersion", 1).put("items", new JSONArray().put(versioned));
        ClipboardWindow.Version version = row.version(new JSONObject(state.toString()));
        assertTrue(read.review(version,hash));
        ClipboardWindow.Write write = window.startWrite(row, ClipboardWindow.Intent.PUBLISH, read);
        assertFalse(read.showing());
        assertEquals(3, write.body(version).getInt("expectedRevision"));
        assertFalse(write.body(version).has("content"));
        versioned.put("revision",4);
        try { write.body(row.version(state)); fail("A different version cannot use this confirmation"); }
        catch (IllegalArgumentException expected) { /* rejected */ }
        window.pause();
        assertFalse(write.allow());
    }

    public void testElapsedDeadlineWinsAfterDeviceTimeRollback() throws Exception {
        ClipboardWindow.Sample at = ClipboardWindow.Sample.now();
        Instant t = Instant.ofEpochMilli(at.wall());
        JSONObject item = new JSONObject().put("id", ID).put("isPublic", true)
                .put("createdAt", t.minusSeconds(60).toString()).put("expiresAt", t.plusSeconds(2).toString());
        JSONObject list = new JSONObject().put("apiVersion","2026-07-01").put("generatedAt",t.toString())
                .put("partial",false).put("stale",false).put("items",new JSONArray().put(item))
                .put("sourceStatus",new JSONObject().put("available",true).put("stale",false));
        long[] tick = {at.elapsed()};
        ClipboardWindow window = new ClipboardWindow(list,at,()->true,
                () -> new ClipboardWindow.Sample(at.wall()-120_000L,tick[0]));
        ClipboardWindow.Read read = window.begin(window.row(item),()->{});
        tick[0] += 1_999L;
        assertTrue(read.open());
        assertEquals(1L,read.left());
        tick[0]++;
        assertFalse(read.showing());
        assertNull(window.begin(window.row(item),()->{}));
    }

    public void testButtonInkOnDefaultGlassAndLightBackgrounds() {
        getInstrumentation().runOnMainSync(() -> {
            android.content.Context base = getInstrumentation().getTargetContext();
            for (boolean night : new boolean[]{false, true}) {
                android.content.res.Configuration config =
                        new android.content.res.Configuration(base.getResources().getConfiguration());
                config.uiMode = (config.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        | (night ? android.content.res.Configuration.UI_MODE_NIGHT_YES
                                 : android.content.res.Configuration.UI_MODE_NIGHT_NO);
                ConsoleTheme theme = new ConsoleTheme(base.createConfigurationContext(config),true,50);
                assertEquals(night,theme.dark);
                android.widget.Button control = theme.button("立即隐藏", () -> {});
                assertEquals(theme.actionInk(false),control.getCurrentTextColor());
                for (int background : (night ? new int[]{0xff424449,0xff515969} : new int[]{0xfffefefe,0xffcfe1f6})) {
                    for (int text : new int[]{control.getCurrentTextColor(),theme.actionInk(true)}) {
                        double a = android.graphics.Color.luminance(text) + .05;
                        double b = android.graphics.Color.luminance(background) + .05;
                        assertTrue(Math.max(a,b) / Math.min(a,b) >= 4.5);
                    }
                }
                control.setEnabled(false);
                assertEquals(theme.faint,control.getCurrentTextColor());
                theme.button(control,true);
                control.setEnabled(true);
                assertEquals(android.graphics.Color.WHITE,control.getCurrentTextColor());
            }
        });
    }
}
