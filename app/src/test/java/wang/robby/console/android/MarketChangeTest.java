package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;

public final class MarketChangeTest {
    @Test public void upIsRedArrowUpDownIsGreenArrowDown() throws Exception {
        JSONObject n = new JSONObject().put("up", 1.234).put("down", -5.2821).put("flat", 0.001).put("text", "1.2");
        assertEquals("▲ 1.23%", MarketChange.text(n, "up")); assertEquals(1, MarketChange.direction(n, "up"));
        assertEquals("▼ 5.28%", MarketChange.text(n, "down")); assertEquals(-1, MarketChange.direction(n, "down"));
        assertEquals("0.00%", MarketChange.text(n, "flat")); assertEquals(0, MarketChange.direction(n, "flat"));
        assertNull(MarketChange.text(n, "missing")); assertNull(MarketChange.text(n, "text")); assertEquals(0, MarketChange.direction(n, "text"));
        assertEquals("涨跌 上涨 1.23% · 今年以来 下跌 5.28%", MarketChange.speakable("涨跌 ▲ 1.23% · 今年以来 ▼ 5.28%"));
    }

    @Test public void formattedLengthIncludesTheArrowAndRoundingCarry() throws Exception {
        for (double sign : new double[] { 1, -1 }) {
            JSONObject n = new JSONObject().put("edge", sign * 999999.99)
                    .put("roundedInside", sign * 999999.994)
                    .put("roundedOutside", sign * 999999.999)
                    .put("outside", sign * 1000000);
            String expected = (sign > 0 ? "▲ " : "▼ ") + "999999.99%";
            assertEquals(12, expected.length());
            assertEquals(expected, MarketChange.text(n, "edge"));
            assertEquals(expected, MarketChange.text(n, "roundedInside"));
            assertNull(MarketChange.text(n, "roundedOutside"));
            assertNull(MarketChange.text(n, "outside"));
        }
    }

    @Test public void extremeFiniteChangesAreOmitted() throws Exception {
        for (double value : new double[] { Double.MAX_VALUE, -Double.MAX_VALUE, 1e100, -1e100 }) {
            assertNull(MarketChange.text(new JSONObject().put("change", value), "change"));
        }
    }

    @Test public void nonFiniteAndMissingChangesAreOmitted() throws Exception {
        // JSONObject.put rejects non-finite doubles, so model an untrusted Number at the boundary.
        for (double value : new double[] { Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY }) {
            JSONObject n = new JSONObject() {
                @Override public Object opt(String key) { return value; }
            };
            assertNull(MarketChange.text(n, "change"));
        }
        assertNull(MarketChange.text(new JSONObject().put("change", JSONObject.NULL), "change"));
        assertNull(MarketChange.text(new JSONObject(), "change"));
        assertEquals("0.00%", MarketChange.text(new JSONObject().put("change", -0.0), "change"));
    }
}
