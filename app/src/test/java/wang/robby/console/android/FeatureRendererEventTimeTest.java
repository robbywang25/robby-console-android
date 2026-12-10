package wang.robby.console.android;

import static org.junit.Assert.*;
import java.time.ZoneId;
import org.json.JSONObject;
import org.junit.Test;

public final class FeatureRendererEventTimeTest {
    @Test public void clipboardDatesFollowRefreshedAccountZoneWithoutChangingEventInstants() throws Exception {
        JSONObject item = new JSONObject().put("createdAt", "2026-03-07T16:30:00Z")
                .put("expiresAt", "2026-03-08T16:30:00Z");
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session();
        state.accept(epoch, state.mark(), "Asia/Singapore", 100);
        assertEquals("03-08 00:30", FeatureRenderer.date(item, "createdAt", state.zone()));
        assertEquals("03-09 00:30", FeatureRenderer.date(item, "expiresAt", state.zone()));
        long refresh = state.begin(101, true);
        assertTrue(state.finish(epoch, refresh, "America/Los_Angeles", 102));
        assertEquals("03-07 08:30", FeatureRenderer.date(item, "createdAt", state.zone()));
        assertEquals("03-08 09:30", FeatureRenderer.date(item, "expiresAt", state.zone()));
        assertEquals("2026-03-07T16:30:00Z", item.getString("createdAt"));
        assertEquals("2026-03-08T16:30:00Z", item.getString("expiresAt"));
    }

    @Test public void missingOrInvalidServerDatesStayUnknown() throws Exception {
        JSONObject item = new JSONObject().put("createdAt", "invalid").put("expiresAt", JSONObject.NULL);
        for (String key : new String[]{"createdAt", "expiresAt", "missing"})
            assertEquals("未知", FeatureRenderer.date(item, key, ZoneId.of("UTC")));
    }
}
