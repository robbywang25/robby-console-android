package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class DispatchPageTest {
    private static final String[] COUNTS = {"totalAgents", "onlineAgents", "workingAgents", "activeClaims", "blockedClaims", "reviewClaims", "pendingCommands"};

    @Test public void missingSummaryOrIndividualCountsStayUnknown() throws Exception {
        assertCounts(-1, DispatchPage.parse(payload()));
        assertCounts(-1, DispatchPage.parse(payload().put("summary", new JSONObject())));
        for (String key : COUNTS) {
            JSONObject sum = summary(5);
            sum.remove(key);
            assertEquals(key, -1, value(DispatchPage.parse(payload().put("summary", sum)), key));
        }
    }

    @Test public void malformedCountsStayUnknownInsteadOfBecomingZeroOrTruncated() throws Exception {
        Object[] invalid = {JSONObject.NULL, "bad", "0", true, new JSONObject(), new JSONArray(), -1, 1.5, 2147483648L};
        for (Object raw : invalid) assertCounts(-1, DispatchPage.parse(payload().put("summary", summary(raw))));
        assertCounts(-1, DispatchPage.parse(payload().put("summary", "bad")));
    }

    @Test public void realZeroAndNonzeroCountsRemainKnown() throws Exception {
        assertCounts(0, DispatchPage.parse(payload().put("summary", summary(0))));
        assertCounts(7, DispatchPage.parse(payload().put("summary", summary(7))));
        assertCounts(Integer.MAX_VALUE, DispatchPage.parse(payload().put("summary", summary(Integer.MAX_VALUE))));
    }

    @Test public void cardAndDetailMetricsFormatUnknownZeroAndMixedCounts() throws Exception {
        DispatchPage.Model unknown = DispatchPage.parse(payload());
        assertEquals("未知 / 未知", DispatchPage.agentCountText(unknown));
        assertEquals("Agent 未知/未知 工作中 · 进行中 未知 · 阻塞 未知", DispatchPage.cardSummary(unknown));
        DispatchPage.Model invalid = DispatchPage.parse(payload().put("summary", summary("bad")));
        assertEquals("未知 / 未知", DispatchPage.agentCountText(invalid));
        assertEquals(DispatchPage.cardSummary(unknown), DispatchPage.cardSummary(invalid));
        DispatchPage.Model zero = DispatchPage.parse(payload().put("summary", summary(0)));
        assertEquals("0 / 0", DispatchPage.agentCountText(zero));
        assertEquals("Agent 0/0 工作中 · 进行中 0", DispatchPage.cardSummary(zero));
        DispatchPage.Model mixed = DispatchPage.parse(payload().put("summary", new JSONObject()
            .put("totalAgents", 4).put("activeClaims", 0).put("blockedClaims", 2)));
        assertEquals("未知 / 4", DispatchPage.agentCountText(mixed));
        assertEquals("Agent 未知/4 工作中 · 进行中 0 · 阻塞 2", DispatchPage.cardSummary(mixed));
    }

    private static JSONObject payload() throws Exception {
        return new JSONObject().put("schemaVersion", 1).put("status", "ready");
    }
    private static JSONObject summary(Object value) throws Exception {
        JSONObject sum = new JSONObject();
        for (String key : COUNTS) sum.put(key, value);
        return sum;
    }
    private static void assertCounts(int expected, DispatchPage.Model m) {
        assertNotNull(m);
        for (String key : COUNTS) {
            assertEquals(key, expected, value(m, key));
            assertEquals(key, expected < 0 ? "未知" : String.valueOf(expected), DispatchPage.countText(value(m, key)));
        }
    }
    private static int value(DispatchPage.Model m, String key) {
        return switch (key) {
            case "totalAgents" -> m.totalAgents;
            case "onlineAgents" -> m.onlineAgents;
            case "workingAgents" -> m.workingAgents;
            case "activeClaims" -> m.activeClaims;
            case "blockedClaims" -> m.blockedClaims;
            case "reviewClaims" -> m.reviewClaims;
            case "pendingCommands" -> m.pendingCommands;
            default -> throw new AssertionError(key);
        };
    }
}
