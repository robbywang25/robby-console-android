package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class EngineeringModelTest {
    @Test public void githubExternalUrlsStrictlyValidateOwnersAndScheme() {
        assertEquals("https://github.com/robbywang25/god", EngineeringModel.validatedGithubUrl("https://github.com/robbywang25/god"));
        assertEquals("https://github.com/robbyisrobby/site-admin/commit/abc", EngineeringModel.validatedGithubUrl("https://github.com/robbyisrobby/site-admin/commit/abc"));
        assertNull(EngineeringModel.validatedGithubUrl("http://github.com/robbywang25/god"));
        assertNull(EngineeringModel.validatedGithubUrl("https://github.com/someoneelse/repo"));
        assertNull(EngineeringModel.validatedGithubUrl("https://evil.example/robbywang25/god"));
        assertNull(EngineeringModel.validatedGithubUrl("https://user@github.com/robbywang25/god"));
        assertNull(EngineeringModel.validatedGithubUrl("https://github.com/robbywang25/../other"));
    }

    @Test public void filtersByRepositoryAndStripsInvalidExternalLinks() throws Exception {
        JSONObject payload = new JSONObject()
            .put("schemaVersion", 2).put("apiVersion", "2026-11-26")
            .put("repositoryIndex", new JSONArray()
                .put(new JSONObject().put("repository", "robbywang25/god").put("name", "god").put("url", "https://github.com/robbywang25/god"))
                .put(new JSONObject().put("repository", "robbywang25/app").put("name", "app").put("url", "https://evil.example/x")))
            .put("items", new JSONArray()
                .put(new JSONObject().put("id", "1").put("repository", "robbywang25/god").put("summary", "A").put("commitUrl", "https://github.com/robbywang25/god/commit/1"))
                .put(new JSONObject().put("id", "2").put("repository", "robbywang25/app").put("summary", "B").put("commitUrl", "http://github.com/robbywang25/app/commit/2")));
        EngineeringModel.Model m = EngineeringModel.parse(payload);
        assertEquals(2, m.repos.size());
        assertNotNull(m.repos.get(0).url);
        assertNull(m.repos.get(1).url);
        assertEquals(1, EngineeringModel.filterItems(m, "robbywang25/god").size());
        assertNull(m.items.get(1).commitUrl);
    }

    @Test public void clientLimitMarksTruncatedWhenServerSaysComplete() throws Exception {
        EngineeringModel.Model m = EngineeringModel.parse(new JSONObject()
            .put("coverage", new JSONObject().put("truncated", false).put("returnedItems", 1200))
            .put("items", items(1001)));
        assertEquals(1000, m.items.size());
        assertEquals("0", m.items.get(0).id);
        assertEquals("999", m.items.get(999).id);
        assertTrue(m.truncated);
        assertEquals(1200, m.returnedItems);
    }

    @Test public void clientLimitMarksTruncatedWithoutCoverage() throws Exception {
        EngineeringModel.Model m = EngineeringModel.parse(new JSONObject().put("items", items(1001)));
        assertEquals(1000, m.items.size());
        assertTrue(m.truncated);
        assertEquals(1001, m.returnedItems);
    }

    @Test public void missingReturnedCountUsesOriginalArrayLength() throws Exception {
        EngineeringModel.Model m = EngineeringModel.parse(new JSONObject()
            .put("coverage", new JSONObject().put("truncated", false)).put("items", items(1001)));
        assertEquals(1001, m.returnedItems);
    }

    @Test public void invalidReturnedCountsUseOriginalArrayLength() throws Exception {
        Object[] invalid = {JSONObject.NULL, -1, 2.5, "1002", "bad", true, 2147483648L,
            new java.math.BigDecimal("1002.00000000000000001")};
        for (Object count : invalid) {
            EngineeringModel.Model m = EngineeringModel.parse(new JSONObject()
                .put("coverage", new JSONObject().put("returnedItems", count)).put("items", items(1001)));
            assertEquals("count=" + count, 1001, m.returnedItems);
        }
    }

    @Test public void validZeroReturnedCountIsPreserved() throws Exception {
        EngineeringModel.Model m = EngineeringModel.parse(new JSONObject()
            .put("coverage", new JSONObject().put("returnedItems", 0)).put("items", items(1)));
        assertEquals(0, m.returnedItems);
    }

    @Test public void exactClientLimitDoesNotInventTruncationAndServerTruncationSurvives() throws Exception {
        JSONObject payload = new JSONObject().put("items", items(1000));
        EngineeringModel.Model complete = EngineeringModel.parse(payload);
        assertEquals(1000, complete.items.size());
        assertFalse(complete.truncated);
        assertEquals(1000, complete.returnedItems);
        payload.put("coverage", new JSONObject().put("truncated", true).put("returnedItems", 1000));
        assertTrue(EngineeringModel.parse(payload).truncated);
    }

    @Test public void fallbackCountsRawEntriesRatherThanOnlyParsedObjects() throws Exception {
        EngineeringModel.Model m = EngineeringModel.parse(new JSONObject().put("items", new JSONArray()
            .put(JSONObject.NULL).put(new JSONObject().put("id", "valid"))));
        assertEquals(1, m.items.size());
        assertEquals(2, m.returnedItems);
        assertFalse(m.truncated);
    }

    private static JSONArray items(int count) throws Exception {
        JSONArray items = new JSONArray();
        for (int i = 0; i < count; i++) items.put(new JSONObject().put("id", String.valueOf(i)));
        return items;
    }
}
