package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class MarketHistoryProjectionTest {
    @Test public void assetsUseIndependentBaselinesAndAccessibleDirections() throws Exception {
        MarketHistoryProjection p = MarketHistoryProjection.from(payload(
                series("AAA", point(1, 100), point(2, 103.2)),
                series("BBB", point(1, 2000), point(2, 1900))));
        assertArrayEquals(new double[]{0, 3.2}, p.series.get(0).values, .0001);
        assertArrayEquals(new double[]{0, -5}, p.series.get(1).values, .0001);
        assertEquals("近 7 日上涨 3.2%", p.series.get(0).description);
        assertEquals("近 7 日下跌 5.0%", p.series.get(1).description);
        assertTrue(p.series.get(0).drawable);
    }

    @Test public void sortsTimesAndUsesFirstUsablePriceWithoutFillingGaps() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA",
                point(4, 110), point(1, JSONObject.NULL), point(3, "bad"), point(2, 100)))).series.get(0);
        assertTrue(Double.isNaN(s.values[0]));
        assertEquals(0, s.values[1], 0);
        assertTrue(Double.isNaN(s.values[2]));
        assertEquals(10, s.values[3], .0001);
        assertEquals("12-01", s.startLabel);
        assertEquals("12-04", s.endLabel);
        assertEquals("部分数据缺失", s.status);
        assertTrue(s.description.endsWith("部分数据缺失"));
    }

    @Test public void nonfiniteNumericInputRemainsAMarkedGap() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA",
                point(1, 100), point(2, new java.math.BigDecimal("1e999")), point(3, 110)))).series.get(0);
        assertTrue(s.drawable);
        assertTrue(Double.isNaN(s.values[1]));
        assertEquals("部分数据缺失", s.status);
        assertTrue(s.description.contains("上涨 10.0%"));
    }

    @Test public void normalizationOverflowCannotBecomeAFakeFlatTrend() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA",
                point(1, 1e-300), point(2, 1e300)))).series.get(0);
        assertFalse(s.drawable);
        assertTrue(Double.isNaN(s.values[1]));
        assertTrue(s.description.contains("数据不足"));
        assertFalse(s.description.contains("持平"));
    }

    @Test public void discardedTimestampMarksOtherwiseDrawableSeriesAsPartial() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA", point(1, 100),
                new JSONObject().put("timestamp", "invalid").put("price", 120), point(3, 110)))).series.get(0);
        assertTrue(s.drawable);
        assertEquals("部分数据缺失", s.status);
        assertTrue(s.description.endsWith("部分数据缺失"));
    }

    @Test public void zeroNegativeMissingAndNonNumericPricesProvideNoBaseline() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA",
                point(1, 0), point(2, -10), point(3, JSONObject.NULL), point(4, "100")))).series.get(0);
        assertFalse(s.drawable);
        for (double value : s.values) assertTrue(Double.isNaN(value));
        assertEquals("暂无", s.status);
        assertEquals("近 7 日暂无数据 · 暂无", s.description);
    }

    @Test public void singleUsablePriceCannotClaimFlatTrend() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA", point(1, 100)))).series.get(0);
        assertFalse(s.drawable);
        assertTrue(s.description.contains("数据不足"));
        assertFalse(s.description.contains("持平"));
    }

    @Test public void staleAssetKeepsItsValuesAndMarksTheChart() throws Exception {
        JSONObject payload = payload(series("AAA", point(1, 100), point(2, 110)));
        payload.getJSONObject("history").put("staleSymbols", new JSONArray().put("AAA"));
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload).series.get(0);
        assertTrue(s.stale);
        assertTrue(s.drawable);
        assertEquals("已过期", s.status);
        assertTrue(s.description.endsWith("已过期"));
        assertEquals(10, s.values[1], .0001);
    }

    @Test public void staleSourceMarksEveryAsset() throws Exception {
        JSONObject payload = payload(series("AAA", point(1, 2), point(2, 3)), series("BBB", point(1, 3), point(2, 2)));
        payload.getJSONObject("sourceStatus").getJSONObject("history").put("stale", true);
        MarketHistoryProjection p = MarketHistoryProjection.from(payload);
        assertEquals("已过期", p.status);
        for (MarketHistoryProjection.Series s : p.series) assertTrue(s.stale);
    }

    @Test public void unavailableSymbolsNeverDrawEvenIfOldPointsRemain() throws Exception {
        JSONObject payload = payload(series("AAA", point(1, 100), point(2, 110)));
        payload.getJSONObject("history").put("unavailableSymbols", new JSONArray().put("AAA").put("BBB"));
        MarketHistoryProjection p = MarketHistoryProjection.from(payload);
        assertEquals(2, p.series.size());
        for (MarketHistoryProjection.Series s : p.series) {
            assertFalse(s.drawable);
            assertTrue(s.description.contains("暂不可用"));
        }
    }

    @Test public void omittedWatchlistSeriesIsShownAsMissing() throws Exception {
        JSONObject payload = payload(series("AAA", point(1, 100), point(2, 110)));
        payload.put("watchlist", new JSONArray().put(new JSONObject().put("symbol", "BBB").put("label", "示例乙")));
        MarketHistoryProjection.Series missing = MarketHistoryProjection.from(payload).series.get(1);
        assertEquals("示例乙", missing.label);
        assertFalse(missing.drawable);
        assertEquals(0, missing.values.length);
        assertTrue(missing.description.contains("暂无数据"));
    }

    @Test public void unavailableSourceRetainsStaleValuesWithExplicitStatus() throws Exception {
        JSONObject payload = payload(series("AAA", point(1, 100), point(2, 110)));
        payload.getJSONObject("sourceStatus").getJSONObject("history").put("available", false).put("stale", true);
        MarketHistoryProjection p = MarketHistoryProjection.from(payload);
        assertEquals("已过期 · 来源暂不可用", p.status);
        assertTrue(p.series.get(0).drawable);
        assertTrue(p.series.get(0).description.contains("暂不可用"));
    }

    @Test public void missingAndMalformedPayloadsDoNotInventData() throws Exception {
        assertTrue(MarketHistoryProjection.from(null).series.isEmpty());
        assertTrue(MarketHistoryProjection.from(new JSONObject()).status.contains("暂无"));
        JSONObject payload = payload(series("AAA", new JSONObject().put("price", 100),
                new JSONObject().put("timestamp", "broken").put("price", 110)));
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload).series.get(0);
        assertFalse(s.drawable);
        assertEquals(0, s.values.length);
    }

    @Test public void trueUnchangedPricesRemainAValidFlatTrend() throws Exception {
        MarketHistoryProjection.Series s = MarketHistoryProjection.from(payload(series("AAA", point(1, 100), point(2, 100)))).series.get(0);
        assertTrue(s.drawable);
        assertEquals("近 7 日持平", s.description);
    }

    private static JSONObject payload(JSONObject... series) throws Exception {
        return new JSONObject().put("history", new JSONObject().put("periodDays", 7).put("series", new JSONArray(series)))
                .put("sourceStatus", new JSONObject().put("history", new JSONObject().put("available", true).put("stale", false)));
    }
    private static JSONObject series(String symbol, JSONObject... points) throws Exception {
        return new JSONObject().put("symbol", symbol).put("label", symbol + " 示例").put("currency", "USD").put("points", new JSONArray(points));
    }
    private static JSONObject point(int day, Object price) throws Exception {
        return new JSONObject().put("timestamp", String.format(java.util.Locale.ROOT, "2026-12-%02dT00:00:00Z", day)).put("price", price);
    }
}
