package wang.robby.console.android;

import static org.junit.Assert.*;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class TokenBalanceAccuracyTest {
    static final long NOW = Instant.parse("2026-12-29T10:00:00Z").toEpochMilli();
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static String at(long delta) { return Instant.ofEpochMilli(NOW + delta).toString(); }
    static JSONObject account(double value) throws Exception {
        return new JSONObject().put("id", "codex-1").put("product", "codex").put("status", "connected")
            .put("lastSuccessAt", at(0)).put("sourceCollectedAt", at(0))
            .put("windows",new JSONArray().put(new JSONObject().put("id","week").put("quotaGroup","default")
                .put("label","每周").put("resetsAt",at(600_000L)).put("remainingPercent",value)))
            .put("credits",new JSONObject().put("remaining",value));
    }
    private static JSONObject widget(JSONObject account) throws Exception {
        return WidgetSnapshot.tokens(new JSONObject().put("accounts",new JSONArray().put(account)),Set.of())
            .getJSONArray("rows").getJSONObject(0);
    }

    @Test public void detailRetainsSmallPointsAndDoesNotRoundAcrossThresholds() throws Exception {
        double[] values = {0,0.001,0.29,19.999,49.999,99.999,100};
        String[] expected = {"0","<0.01","0.29","19.99","49.99","99.99","100"};
        for (int i=0; i<values.length; i++) {
            JSONObject a=account(values[i]);
            assertEquals(expected[i]+"%",TokensModel.headline(a,NOW));
            assertEquals(expected[i],TokensModel.balances(a,NOW).get(0)[1]);
            assertTrue(TokensModel.boardExtras(a,true,NOW,ZONE).contains("Points "+expected[i]));
        }
    }
    @Test public void widgetsUseTheSameValueForTextAndLowColor() throws Exception {
        JSONObject row=widget(account(19.999));
        assertEquals("19%",WidgetSnapshot.value(row));
        assertTrue(WidgetSnapshot.low(row));
        assertTrue(WidgetSnapshot.tokenLine(row,ZONE,NOW).contains("19%"));
        assertEquals("<1%",WidgetSnapshot.value(widget(account(0.001))));
        assertEquals("0%",WidgetSnapshot.value(widget(account(0))));
        assertEquals("99%",WidgetSnapshot.value(widget(account(99.999))));
    }
    @Test public void pastOrPresentDeadlineWinsOverCachedDuration() throws Exception {
        for (long delta : new long[]{-30_000L,0}) {
            JSONObject a=account(25).put("etaAt",at(delta)).put("etaMinutesLeft",90);
            assertNull(TokenForecast.summaryLine(a,ZONE,NOW));
            assertNull(TokenForecast.analyze(a,NOW).minutesLeft);
        }
    }
    @Test public void cachedForecastDecreasesUntilDeadline() throws Exception {
        JSONObject a=account(25).put("etaAt",at(120_000)).put("etaMinutesLeft",2);
        assertEquals(Long.valueOf(1),TokenForecast.analyze(a,NOW+60_000).minutesLeft);
        assertNull(TokenForecast.summaryLine(a,ZONE,NOW+120_000));
    }
    @Test public void inconsistentServerDurationsDoNotPairWithAnUnrelatedClock() throws Exception {
        JSONObject a=account(25).put("etaAt",at(90*60_000L)).put("etaMinutesLeft",45);
        String text=TokenForecast.summaryLine(a,ZONE,NOW);
        assertTrue(text,text.contains("45 分钟后"));
        assertFalse(text,text.contains("19:30"));
        a.put("etaMinutesLeft",0);
        assertTrue(TokenForecast.summaryLine(a,ZONE,NOW).contains("即将耗尽"));
        assertFalse(TokenForecast.summaryLine(a,ZONE,NOW).contains("19:30"));
    }
    @Test public void widgetColorsExpireBySourceTimeAndByActualReset() throws Exception {
        JSONObject a=account(19.999).put("sourceCollectedAt",at(-60_000));
        JSONObject row=widget(a);
        assertTrue(WidgetSnapshot.fresh(row,NOW+60_000L));
        assertFalse(WidgetSnapshot.fresh(row,NOW+60_001L));
        assertTrue(WidgetSnapshot.tokenLine(row,ZONE,NOW+60_001L).contains("上次 19%"));
        a.getJSONArray("windows").getJSONObject(0).put("resetsAt",at(20_000));
        row=widget(a);
        assertTrue(WidgetSnapshot.fresh(row,NOW+19_999L));
        assertFalse(WidgetSnapshot.fresh(row,NOW+20_000L));
        assertFalse(WidgetSnapshot.fresh(widget(a.put("sourceCollectedAt",at(60_001L))),NOW));
        a.remove("sourceCollectedAt");
        assertFalse(WidgetSnapshot.fresh(widget(a),NOW));
        assertTrue(WidgetSnapshot.fresh(new JSONObject().put("percent", 5),NOW));
    }
    @Test public void zeroProgressIsEmptyAndOnlyRealFullCanFillTheBar() throws Exception {
        for(double v : new double[]{0,0.001,0.29,19.999,99.999,100}) {
            JSONObject row=widget(account(v));
            assertEquals(v == 0, WidgetSnapshot.progress(row) == 0);
            assertEquals(v == 100, WidgetSnapshot.progress(row) == 10000);
            assertEquals(v < 20, WidgetSnapshot.low(row));
        }
    }
}
