package wang.robby.console.android;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class OverviewNoticesContractTest {
    @Test public void missingNoticesRemainReadableAsAnOverviewButNotAsNoReminders() throws Exception {
        assertUnreadable(snapshot());
    }

    @Test public void invalidNoticeTypesNeverClaimThereAreNoReminders() throws Exception {
        for (Object value : new Object[]{JSONObject.NULL, "", 0, false, new JSONObject()})
            assertUnreadable(snapshot().put("notices", value));
    }

    @Test public void validEmptyArrayAloneShowsTheGreenNoRemindersChip() throws Exception {
        JSONObject p = snapshot().put("notices", new JSONArray());
        assertEquals("暂无提醒", FeatureRenderer.overviewNoticeText(p));
        assertEquals(StatusPage.OK, FeatureRenderer.overviewNoticeTone(p));
    }

    @Test public void validNonemptyArrayKeepsItsCountAndWarningTone() throws Exception {
        JSONObject p = snapshot().put("notices", new JSONArray()
                .put(new JSONObject().put("title", "续费提醒"))
                .put(new JSONObject().put("title", "到期提醒")));
        assertEquals("2 条提醒", FeatureRenderer.overviewNoticeText(p));
        assertEquals(StatusPage.WARN, FeatureRenderer.overviewNoticeTone(p));
    }

    private static void assertUnreadable(JSONObject p) {
        assertTrue(FeatureRenderer.isCompatible(FeatureCatalog.find("overview"), p));
        assertEquals("提醒暂不可读", FeatureRenderer.overviewNoticeText(p));
        assertEquals(StatusPage.NONE, FeatureRenderer.overviewNoticeTone(p));
    }

    private static JSONObject snapshot() throws Exception {
        return new JSONObject().put("apiVersion", "2026-08-01").put("summary", new JSONObject())
                .put("status", new JSONObject().put("schemaVersion", 2));
    }
}
