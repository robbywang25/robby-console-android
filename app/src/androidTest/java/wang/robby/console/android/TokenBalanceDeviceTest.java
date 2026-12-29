package wang.robby.console.android;

import android.test.InstrumentationTestCase;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** The platform JSONObject and decimal formatter must preserve real, synthetic readings. */
public final class TokenBalanceDeviceTest extends InstrumentationTestCase {
    public void testDetailsAndWidgetOnTheDevice() throws Exception {
        long now = Instant.parse("2026-12-29T10:00:00Z").toEpochMilli();
        String stamp = Instant.ofEpochMilli(now).toString();
        JSONObject window = new JSONObject().put("id","week").put("quotaGroup","default").put("remainingPercent",19.999);
        JSONObject account = new JSONObject().put("id","codex-1").put("product","codex")
            .put("status","connected").put("lastSuccessAt",stamp).put("sourceCollectedAt",stamp)
            .put("windows",new JSONArray().put(window))
            .put("credits",new JSONObject().put("remaining",0.009));
        JSONObject quota = new JSONObject().put("accounts",new JSONArray().put(account));
        JSONObject row = WidgetSnapshot.tokens(new JSONObject(quota.toString()),Set.of()).getJSONArray("rows").getJSONObject(0);
        assertEquals("19%",WidgetSnapshot.value(row));
        assertEquals("19.99%",TokensModel.headline(account, now).replace(',', '.'));
        assertEquals("<0.01",TokensModel.balances(account,now).get(0)[1]);
        assertEquals("0.29",TokensModel.number(0.29).replace(',', '.'));
        assertEquals(1999, WidgetSnapshot.progress(row));
        assertEquals(2,WidgetSnapshot.level(row));
        assertTrue(WidgetSnapshot.fresh(row,now));
        assertFalse(WidgetSnapshot.fresh(row,now+120_001L));
        assertTrue(WidgetSnapshot.tokenLine(row,ZoneId.of("Asia/Shanghai"),now+120_001L).contains("上次 19%"));
    }
}
