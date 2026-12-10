package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class OpenAIUsageProjectionTest {
    private static JSONObject project(String alias, Object input, Object output, Object requests) throws Exception {
        return new JSONObject().put("label", alias).put("inputTokens", input).put("outputTokens", output).put("requests", requests);
    }
    private static OpenAIUsageProjection projection(JSONObject... rows) throws Exception {
        return OpenAIUsageProjection.from(new JSONObject().put("projects", new JSONArray(rows)));
    }

    @Test public void ranksByTotalTokensAndPreservesServerAliases() throws Exception {
        OpenAIUsageProjection p = projection(project("项目 1", 900, 0, 9999), project("项目 2", 300, 800, 1), project("项目 3", 100, 0, 100));
        assertEquals("项目 2", p.projects.get(0).label);
        assertEquals("1,100 Token", p.projects.get(0).usage());
        assertEquals("输入 300 / 输出 800 · 请求 1", p.projects.get(0).summary());
        assertEquals("项目 1", p.projects.get(1).label);
        assertEquals("项目 3", p.projects.get(2).label);
    }

    @Test public void emptyMissingAndMalformedGroupsStayEmpty() throws Exception {
        assertTrue(projection().projects.isEmpty());
        assertTrue(OpenAIUsageProjection.from(null).projects.isEmpty());
        assertTrue(OpenAIUsageProjection.from(new JSONObject()).projects.isEmpty());
        assertTrue(OpenAIUsageProjection.from(new JSONObject().put("projects", "bad")).projects.isEmpty());
        assertTrue(projection(new JSONObject()).projects.isEmpty());
        assertEquals("暂无", OpenAIUsageProjection.NONE);
    }

    @Test public void onlyAcceptsSanitizedAliasesAndNeverCopiesSensitiveFields() throws Exception {
        JSONObject safe = project("项目 7", 3, 2, 1).put("projectId", "proj_SYNTHETIC").put("apiKey", "sk_SYNTHETIC").put("requestId", "req_SYNTHETIC");
        OpenAIUsageProjection p = projection(project("proj_SYNTHETIC", 9, 9, 9), project("项目 1 sk_SYNTHETIC", 9, 9, 9), project("项目 0", 9, 9, 9), safe);
        assertEquals(1, p.projects.size());
        assertEquals("项目 7", p.projects.get(0).label);
        String presentation = p.projects.get(0).label + p.projects.get(0).usage() + p.projects.get(0).summary();
        assertFalse(presentation.contains("SYNTHETIC"));
    }

    @Test public void missingMetricNeverBecomesZeroOrPartialTotal() throws Exception {
        OpenAIUsageProjection.Project p = projection(project("项目 1", 40, JSONObject.NULL, JSONObject.NULL)).projects.get(0);
        assertNull(p.totalTokens);
        assertEquals("暂无", p.usage());
        assertEquals("输入 40 / 输出 暂无 · 请求 暂无", p.summary());
        p = projection(new JSONObject().put("label", "项目 2")).projects.get(0);
        assertEquals("暂无", p.usage());
        assertEquals("输入 暂无 / 输出 暂无 · 请求 暂无", p.summary());
    }

    @Test public void rejectsInvalidMetricsButPreservesActualZero() throws Exception {
        OpenAIUsageProjection p = projection(project("项目 1", "20", -1, true), project("项目 2", 0, 0, 0), project("项目 3", 1e100, 10, "0"));
        assertEquals("项目 2", p.projects.get(0).label);
        assertEquals("0 Token", p.projects.get(0).usage());
        assertEquals("输入 0 / 输出 0 · 请求 0", p.projects.get(0).summary());
        assertEquals("暂无", p.projects.get(1).usage());
        assertEquals("暂无", p.projects.get(2).usage());
    }

    @Test public void sortsUnknownLastAndKeepsTiesStable() throws Exception {
        OpenAIUsageProjection p = projection(project("项目 1", 100, null, 1), project("项目 2", 10, 20, null), project("项目 3", 20, 10, 5));
        assertEquals("项目 2", p.projects.get(0).label);
        assertEquals("项目 3", p.projects.get(1).label);
        assertEquals("项目 1", p.projects.get(2).label);
    }

    @Test public void unavailableSourceAndDuplicateAliasesDoNotCreateRankedUsage() throws Exception {
        JSONObject row = project("项目 1", 1, 2, 3);
        assertEquals(1, projection(row, row).projects.size());
        assertTrue(OpenAIUsageProjection.from(new JSONObject().put("projects", new JSONArray().put(row))
            .put("sourceStatus", new JSONObject().put("projects", false))).projects.isEmpty());
    }

    @Test public void ranksAllValidProjectsBeforeLimitingToTwelve() throws Exception {
        JSONArray rows = new JSONArray();
        for (int i = 1; i <= 12; i++) rows.put(project("项目 " + i, 100, 0, 1));
        rows.put(project("项目 13", 1_000_000, 0, 1));
        OpenAIUsageProjection p = OpenAIUsageProjection.from(new JSONObject().put("projects", rows));
        assertEquals(12, p.projects.size());
        assertEquals("项目 13", p.projects.get(0).label);
        for (int i = 1; i < 12; i++) assertEquals("项目 " + i, p.projects.get(i).label);
    }

    @Test public void discardedRowsDoNotConsumeTheProjectDisplayLimit() throws Exception {
        JSONArray rows = new JSONArray().put(JSONObject.NULL).put("bad").put(project("private-id", 999, 0, 1));
        for (int i = 0; i < 9; i++) rows.put(project("项目 1", 100, 0, 1));
        rows.put(project("项目 2", 200, 0, 1));
        OpenAIUsageProjection p = OpenAIUsageProjection.from(new JSONObject().put("projects", rows));
        assertEquals(2, p.projects.size());
        assertEquals("项目 2", p.projects.get(0).label);
        assertEquals("项目 1", p.projects.get(1).label);
    }

    @Test public void unavailableObjectSourceHidesCachedProjects() throws Exception {
        assertUnavailableSource(new JSONObject().put("available", false));
    }

    @Test public void unavailableStateSourceHidesCachedProjects() throws Exception {
        assertUnavailableSource(new JSONObject().put("state", "unavailable"));
    }

    @Test public void availableObjectSourceStillRanksProjects() throws Exception {
        JSONObject payload = new JSONObject().put("projects", new JSONArray().put(project("项目 1", 1, 2, 3)))
                .put("sourceStatus", new JSONObject().put("projects", new JSONObject().put("available", true)));
        assertEquals(1, OpenAIUsageProjection.from(payload).projects.size());
    }

    private static void assertUnavailableSource(JSONObject source) throws Exception {
        JSONObject payload = new JSONObject().put("projects", new JSONArray().put(project("项目 1", 1, 2, 3)))
                .put("sourceStatus", new JSONObject().put("projects", source));
        assertTrue(OpenAIUsageProjection.from(payload).projects.isEmpty());
    }
}
