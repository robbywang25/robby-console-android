package wang.robby.console.android;

import android.content.Intent;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public final class WechatCardLinksTest {
    @Test public void registeredIDsResolveToTheFixedIosLiveAddresses() {
        String[][] registry = {
            {"south-island-home", "https://nz.robby.wang/itinerary/"},
            {"south-island", "https://ai.robby.wang/artifact/fdf3582e07df4ce6c28016d9b142fdb1/"},
            {"about-robby", "https://ai.robby.wang/artifact/974a2bfca9ca42a1843ed1168f113d9d/"},
            {"robby-hackathon", "https://ai.robby.wang/artifact/a877188f0c6c3018ca5ba3bf6f658514/"},
            {"south-island-price-desk", "https://ai.robby.wang/artifact/b1e4c37c3ad8520e6a8eb850e980c235/"},
            {"infj-road", "https://ai.robby.wang/artifact/bd67d8460a37593219a075ae1fcc57c2/"},
            {"sleep-meditation", "https://ai.robby.wang/artifact/ea335d4eee3b6637506da6955d7a1291/"},
            {"qunxiang-relationship-engine", "https://ai.robby.wang/artifact/9a55000cd30ca72fa276b975b77ea277/"},
            {"codex-reset-radar", "https://codex-reset.robby.wang/"}
        };
        for (String[] pair : registry) {
            assertEquals(pair[0], pair[1], WechatCardLinks.forCard(pair[0]));
            assertEquals(pair[1], WechatCardLinks.verified(pair[0], pair[1]));
            assertNotNull(WechatCardLinks.qr(pair[0]));
        }
    }

    @Test public void rejectUrlConfusionAndAnythingOutsideTheExactPair() {
        String[] bad = {
            "http://codex-reset.robby.wang/", "https://example.com/", "https://codex-reset.robby.wang.evil.com/",
            "https://codex-reset.robby.wang@evil.com/", "https://evil.com@codex-reset.robby.wang/",
            "https://codex-reset.robby.wang\\@evil.com/", "https://codex-reset.robby.wang/\\evil.com",
            "https://codex-reset.robby.wang:443/", "https://codex-reset.robby.wang/?x=1",
            "https://codex-reset.robby.wang/#x", " https://codex-reset.robby.wang/",
            "https://codex-reset.robby.wang/%2f", "https://codex-reset.robby.wang/other",
            "https://nz.robby.wang/itinerary/", "javascript:alert(1)", "//codex-reset.robby.wang/", null
        };
        for (String raw : bad) assertNull(String.valueOf(raw), WechatCardLinks.verified("codex-reset-radar", raw));
    }

    @Test public void invalidOrUnknownIdsHaveNoActions() {
        String[] bad = {null, "", "unknown", "about-robby/", "about-robby?x=1", "about-robby#x",
            "about robby", " about-robby", "about-robby ", "about-robby\n", "about-robby\t",
            "about-robby\\", "about@robby", "about-robby%2f", "../about-robby", "ABOUT-ROBBY"};
        for (String id : bad) {
            assertNull(String.valueOf(id), WechatCardLinks.forCard(id));
            assertNull(WechatCardLinks.qr(id));
            RecordingIntent intent = new RecordingIntent();
            assertNull(WechatCardLinks.fillShareIntent(id, intent));
            assertNull(intent.action); assertNull(intent.type); assertTrue(intent.extras.isEmpty());
        }
    }

    @Test public void shareIntentSendsOnlyTheFixedPlainTextLink() {
        RecordingIntent intent = new RecordingIntent();
        assertSame(intent, WechatCardLinks.fillShareIntent("about-robby", intent));
        assertEquals(Intent.ACTION_SEND, intent.action);
        assertEquals("text/plain", intent.type);
        assertEquals(Map.of(Intent.EXTRA_TEXT, "https://ai.robby.wang/artifact/974a2bfca9ca42a1843ed1168f113d9d/"), intent.extras);
    }

    @Test public void qrModulesDecodeToThePublicLink() {
        // Independently read QR byte-mode data, rather than comparing two calls to the same encoder.
        assertEquals("https://codex-reset.robby.wang/", readSmallQr(WechatCardLinks.qr("codex-reset-radar")));
        assertEquals("https://nz.robby.wang/itinerary/", readSmallQr(WechatCardLinks.qr("south-island-home")));
    }

    /** Minimal test reader for level-M versions 1-3 (one RS block), following the QR placement rules. */
    private static String readSmallQr(QrCode q) {
        assertTrue(q.version <= 3);
        int n = q.size;
        boolean[][] reserved = new boolean[n][n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            reserved[y][x] = (x <= 8 && y <= 8) || (x >= n - 8 && y <= 8)
                    || (x <= 8 && y >= n - 8) || x == 6 || y == 6;
            if (q.version > 1 && Math.abs(x - (n - 7)) <= 2 && Math.abs(y - (n - 7)) <= 2) reserved[y][x] = true;
        }
        StringBuilder bits = new StringBuilder();
        boolean up = true;
        for (int right = n - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int step = 0; step < n; step++) {
                int y = up ? n - 1 - step : step;
                for (int dx = 0; dx < 2; dx++) {
                    int x = right - dx;
                    if (!reserved[y][x]) bits.append(q.dark(x, y) ^ masked(q.mask, x, y) ? '1' : '0');
                }
            }
            up = !up;
        }
        assertEquals(4, Integer.parseInt(bits.substring(0, 4), 2));
        int count = Integer.parseInt(bits.substring(4, 12), 2);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) text.append((char) Integer.parseInt(bits.substring(12 + i * 8, 20 + i * 8), 2));
        return text.toString();
    }

    private static boolean masked(int mask, int x, int y) {
        return switch (mask) {
            case 0 -> (x + y) % 2 == 0;
            case 1 -> y % 2 == 0;
            case 2 -> x % 3 == 0;
            case 3 -> (x + y) % 3 == 0;
            case 4 -> (y / 2 + x / 3) % 2 == 0;
            case 5 -> (x * y % 2 + x * y % 3) == 0;
            case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
            case 7 -> ((x + y) % 2 + x * y % 3) % 2 == 0;
            default -> throw new AssertionError(mask);
        };
    }

    /** Android's JVM jar stubs Intent; record the real builder's writes without adding a runtime dependency. */
    private static final class RecordingIntent extends Intent {
        String action, type;
        final Map<String, String> extras = new HashMap<>();
        @Override public Intent setAction(String value) { action = value; return this; }
        @Override public Intent setType(String value) { type = value; return this; }
        @Override public Intent putExtra(String key, String value) { extras.put(key, value); return this; }
    }
}
