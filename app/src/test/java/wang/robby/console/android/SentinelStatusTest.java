package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class SentinelStatusTest {
    private static OpsReadPages.SentinelSummary summary(boolean partial, String... severities) throws Exception {
        JSONArray alerts = new JSONArray();
        for (String severity : severities) alerts.put(new JSONObject().put("severity", severity).put("title", "测试告警"));
        return OpsReadPages.parseSentinel(new JSONObject().put("schemaVersion", 1).put("partial", partial).put("alerts", alerts));
    }

    @Test public void partialWithoutAlertsDoesNotClaimAllHealthy() throws Exception {
        OpsReadPages.SentinelSummary m = summary(true);
        assertTrue(m.partial);
        assertEquals("部分探测缺失", OpsReadPages.sentinelCardTitle(m));
    }

    @Test public void partialDetailWithoutAlertsDoesNotClaimAllLinksHealthy() throws Exception {
        OpsReadPages.SentinelSummary m = summary(true);
        assertEquals("部分探测缺失", OpsReadPages.sentinelAlertsTitle(m));
    }

    @Test public void partialHasWarningToneWithoutInventingFaults() throws Exception {
        OpsReadPages.SentinelSummary m = summary(true);
        assertTrue(OpsReadPages.sentinelHasWarning(m));
        assertEquals(0, m.criticalCount);
        assertEquals(0, m.warningCount);
        assertTrue(m.alerts.isEmpty());
    }

    @Test public void completeWithoutAlertsRemainsHealthy() throws Exception {
        OpsReadPages.SentinelSummary m = summary(false);
        assertEquals("全部正常", OpsReadPages.sentinelCardTitle(m));
        assertEquals("所有核心链路正常", OpsReadPages.sentinelAlertsTitle(m));
        assertFalse(OpsReadPages.sentinelHasWarning(m));
    }

    @Test public void partialRetainsActualAlertCountsAndPriority() throws Exception {
        OpsReadPages.SentinelSummary m = summary(true, "critical", "warning");
        assertEquals("2 项关注", OpsReadPages.sentinelCardTitle(m));
        assertEquals("活跃告警 (2)", OpsReadPages.sentinelAlertsTitle(m));
        assertEquals(1, m.criticalCount);
        assertEquals(1, m.warningCount);
    }

    @Test public void completeWarningStillNeedsAttention() throws Exception {
        OpsReadPages.SentinelSummary m = summary(false, "warning");
        assertTrue(OpsReadPages.sentinelHasWarning(m));
        assertEquals("1 项关注", OpsReadPages.sentinelCardTitle(m));
        assertEquals("活跃告警 (1)", OpsReadPages.sentinelAlertsTitle(m));
    }
}
