package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class RequestedFeatureTest {
    private final RequestedFeatureFixture saved = new RequestedFeatureFixture();
    private final RequestedFeature route = saved.route();

    @Test public void authenticatedLaunchOpensImmediatelyAndClearsAnyOldTarget() {
        for (String id : new String[]{"tokens", "tibo", "quota-calendar", "status", "wechat-messages"}) {
            route.request("tokens", false);
            assertEquals(id, route.request(id, true));
            assertTrue(saved.disk.isEmpty()); assertNull(route.take(true));
        }
    }

    @Test public void storesOnlyFeatureAndCreationTimeAndConsumesOnAnyAuthenticatedState() {
        assertNull(route.request("tokens", false));
        assertEquals(2, saved.disk.size());
        assertEquals("tokens", saved.disk.get("feature"));
        assertEquals(saved.now, saved.disk.get("createdAt"));
        assertNull(route.take(false));
        assertEquals("tokens", route.take(true));
        assertTrue(saved.disk.isEmpty()); assertNull(route.take(true));
    }

    @Test public void latestValidLaunchWinsAndRestartsItsTenMinuteWindow() {
        route.request("tokens", false); saved.now += RequestedFeature.MAX_AGE;
        route.request("tibo", false); saved.now += 1;
        assertEquals("tibo", route.take(true));
    }

    @Test public void tenMinutesIsInclusiveButAnythingOlderExpiresEvenWhileSignedOut() {
        for (boolean loggedIn : new boolean[]{false, true}) {
            route.request("tokens", false); saved.now += RequestedFeature.MAX_AGE + 1;
            assertNull(route.take(loggedIn)); assertTrue(saved.disk.isEmpty());
        }
        route.request("tokens", false); saved.now += RequestedFeature.MAX_AGE;
        assertEquals("tokens", route.take(true));
    }

    @Test public void newPreferencesHandleAfterProcessDeathRestoresAndConsumesOnlyOnce() {
        route.request("tibo", false); saved.now += 30_000;
        assertEquals("tibo", saved.route().take(true));
        assertNull(route.take(true)); assertNull(saved.route().take(true));
    }

    @Test public void recreationDoesNotRenewTheOriginalExpiry() {
        route.request("tokens", false); saved.now += RequestedFeature.MAX_AGE;
        RequestedFeature recreated = saved.route();
        assertNull(recreated.take(false)); saved.now++;
        assertNull(recreated.take(true)); assertTrue(saved.disk.isEmpty());
    }

    @Test public void explicitClearPersistsAcrossRecreation() {
        route.request("tokens", false); saved.route().clear();
        assertNull(route.take(true)); assertTrue(saved.disk.isEmpty());
    }

    @Test public void unknownIdsCannotOpenOrReplaceAValidPendingDestination() {
        for (String id : new String[]{null, "", "overview", "not-a-feature", "https://example.com", "../tokens"}) {
            assertNull(route.request(id, true)); assertNull(route.request(id, false));
            route.request("tokens", false); assertNull(route.request(id, false));
            assertEquals("tokens", route.take(true));
            saved.disk.put("feature", id); saved.disk.put("createdAt", saved.now);
            assertNull(saved.route().take(true)); assertTrue(saved.disk.isEmpty());
        }
    }

    @Test public void missingMalformedAndFutureTimestampsAreDiscarded() {
        for (Object at : new Object[]{null, "invalid", -1L, saved.now + 1}) {
            saved.disk.put("feature", "tokens");
            if (at != null) saved.disk.put("createdAt", at);
            assertNull(route.take(true)); assertTrue(saved.disk.isEmpty());
        }
        saved.disk.put("feature", 42L); saved.disk.put("createdAt", saved.now);
        assertNull(route.take(true)); assertTrue(saved.disk.isEmpty());
    }
}
