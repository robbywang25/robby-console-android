package wang.robby.console.android;

import static org.junit.Assert.*;
import java.time.ZoneId;
import org.json.JSONObject;
import org.junit.Test;

public final class AccountDisplayZoneTest {
    @Test public void backgroundingOnAnotherTabInvalidatesFreshnessAndOldRepliesWithoutClearingChoice() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session();
        state.accept(epoch, state.mark(), "Asia/Singapore", 100);
        assertEquals(0, state.begin(101, false));
        long oldHint = state.mark(), oldRead = state.begin(102, true);
        state.invalidate(); // MainActivity.onStop, regardless of selected page.
        assertEquals(epoch, state.session());
        assertEquals(ZoneId.of("Asia/Singapore"), state.zone());
        assertFalse(state.finish(epoch, oldRead, "UTC", 103));
        assertFalse(state.accept(epoch, oldHint, "UTC", 104));
        long nextPage = state.begin(2000, false); // Resume on overview, then open clipboard/engineering.
        assertTrue(nextPage > oldRead);
        assertTrue(state.finish(epoch, nextPage, "America/Los_Angeles", 2001));
        assertEquals(ZoneId.of("America/Los_Angeles"), state.zone());
    }
    @Test public void forcedRefreshRejectsOlderAccountHintButKeepsNewerSuccessfulHint() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session(), oldHint = state.mark(), refresh = state.begin(100, true);
        assertFalse(state.accept(epoch, oldHint, "UTC", 101));
        long newHint = state.mark();
        assertTrue(state.accept(epoch, newHint, "Asia/Tokyo", 102));
        assertFalse(state.finish(epoch, refresh, "UTC", 103));
        assertEquals(ZoneId.of("Asia/Tokyo"), state.zone());
        assertEquals(0, state.begin(104, false));
    }
    @Test public void successfulResponseStartsFreshnessAtCompletionAndExpiresAtOneMinute() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session(), read = state.begin(100, false);
        assertEquals(0, state.begin(60_200, false));
        assertTrue(state.finish(epoch, read, "Asia/Tokyo", 60_300));
        assertEquals(0, state.begin(120_299, false));
        assertTrue(state.begin(120_300, false) > read);
    }
    @Test public void forcedRefreshSupersedesPendingReadAndRejectsItsLateReply() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session(), old = state.begin(100, false);
        long refresh = state.begin(101, true);
        assertTrue("a forced refresh must start even with an older read in flight", refresh > old);
        assertFalse(state.finish(epoch, old, "UTC", 102));
        assertEquals(ZoneId.systemDefault(), state.zone());
        assertTrue(state.finish(epoch, refresh, "Asia/Tokyo", 103));
        assertFalse(state.finish(epoch, old, "UTC", 104));
        assertEquals(ZoneId.of("Asia/Tokyo"), state.zone());
        assertEquals(0, state.begin(105, false));
    }
    @Test public void failedColdReadCanRetryImmediatelyWhenAnotherPageOpens() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session(), cold = state.begin(100, false);
        assertFalse(state.finish(epoch, cold, null, 101));
        long retry = state.begin(2100, false);
        assertTrue("a failed read must not consume the success freshness window", retry > cold);
        assertTrue(state.finish(epoch, retry, "Asia/Tokyo", 2101));
    }
    @Test public void failedForcedRefreshRetainsChoiceButAllowsAnOrdinaryRetry() {
        AccountDisplayZone state = new AccountDisplayZone();
        long epoch = state.session();
        assertTrue(state.accept(epoch, state.mark(), "Asia/Tokyo", 100));
        long refresh = state.begin(101, true);
        assertFalse(state.finish(epoch, refresh, null, 102));
        assertEquals(ZoneId.of("Asia/Tokyo"), state.zone());
        assertTrue(state.begin(103, false) > refresh);
    }
    @Test public void warmAccountSkipsReadAndColdReadCoalesces() throws Exception {
        AccountDisplayZone state = new AccountDisplayZone();
        assertEquals(AccountCenter.DISPLAY_ZONE,MobileApi.checkedPath(AccountCenter.DISPLAY_ZONE));
        assertFalse(AccountCenter.writeRoute(AccountCenter.DISPLAY_ZONE));
        long epoch=state.session();
        assertTrue(state.accept(epoch,state.mark(),"Asia/Singapore",100));
        assertEquals(0,state.begin(130,false));
        state.reset();
        long cold=state.begin(200,false);
        assertTrue(cold>0);
        assertEquals(0,state.begin(201,false));
        assertFalse(state.finish(epoch,cold,"Asia/Tokyo",202));
        assertTrue(state.finish(state.session(),cold,"America/Los_Angeles",203));
        assertEquals(ZoneId.of("America/Los_Angeles"),state.zone());
    }
    @Test public void oldStatusAndOfflineResponsesDoNotClearConfirmedAccountChoice() throws Exception {
        assertNull(AccountDisplayZone.hint(new JSONObject("{}")));
        assertNull(AccountDisplayZone.reply(new JSONObject("{\"schemaVersion\":1,\"timeZone\":123}")));
        assertNull(AccountDisplayZone.reply(new JSONObject("{\"schemaVersion\":2,\"timeZone\":\"UTC\"}")));
        assertEquals("browser",AccountDisplayZone.reply(new JSONObject("{\"schemaVersion\":1,\"timeZone\":null}")));
        AccountDisplayZone state=new AccountDisplayZone();
        long epoch=state.session(),oldRead=state.begin(10,false),warm=state.mark();
        assertTrue(state.accept(epoch,warm,"Asia/Tokyo",12));
        assertFalse(state.finish(epoch,oldRead,"UTC",13));
        long retry=state.begin(14,true);
        assertFalse(state.finish(epoch,retry,null,15));
        assertEquals(ZoneId.of("Asia/Tokyo"),state.zone());
        state.reset(); assertEquals(ZoneId.systemDefault(),state.zone());
    }
    @Test public void refreshChangesExistingRawEventDatesWithoutReparsingAccount() throws Exception {
        AccountDisplayZone state = new AccountDisplayZone();
        String stamp = "2026-03-07T16:30:00Z";
        AccountCenter.Status account = AccountCenter.status(new JSONObject()
                .put("timeZone", "Asia/Singapore")
                .put("security", new JSONObject().put("passkeys", new org.json.JSONArray()
                        .put(new JSONObject().put("id", "0123456789abcdef").put("createdAt", stamp)))));
        long epoch = state.session();
        assertTrue(state.accept(epoch, state.mark(), account.displayZoneHint, 100));
        assertEquals("添加于 2026-03-08", account.passkeys.get(0).detail(state.zone()));
        assertEquals("2026/03/08 00:30", EngineeringModel.formatTime(stamp, state.zone()));
        long refresh = state.begin(101, true);
        assertTrue(refresh > 0);
        assertTrue(state.finish(epoch, refresh,
                AccountDisplayZone.reply(new JSONObject("{\"schemaVersion\":1,\"timeZone\":\"America/Los_Angeles\"}")), 102));
        assertEquals("添加于 2026-03-07", account.passkeys.get(0).detail(state.zone()));
        assertEquals("2026/03/07 08:30", EngineeringModel.formatTime(stamp, state.zone()));
    }
    @Test public void coldOldGatewayFallsBackToDeviceAndExplicitDeviceChoiceFollowsDeviceChanges() throws Exception {
        java.util.TimeZone previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Singapore"));
            AccountDisplayZone state = new AccountDisplayZone();
            long epoch = state.session(), read = state.begin(100, false);
            assertNull(AccountCenter.status(new JSONObject()).displayZoneHint);
            assertFalse(state.finish(epoch, read, AccountDisplayZone.reply(new JSONObject("{\"schemaVersion\":1}")), 101));
            assertEquals(ZoneId.of("Asia/Singapore"), state.zone());
            assertTrue(state.accept(epoch, state.mark(), "UTC", 102));
            assertTrue(state.accept(epoch, state.mark(), AccountDisplayZone.hint(new JSONObject().put("timeZone", JSONObject.NULL)), 103));
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
            assertEquals(ZoneId.of("America/Los_Angeles"), state.zone());
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }
}
