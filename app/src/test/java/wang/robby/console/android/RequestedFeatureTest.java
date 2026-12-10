package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class RequestedFeatureTest {
    @Test public void authenticatedLaunchOpensImmediatelyAndOnlyOnce() {
        RequestedFeature route = new RequestedFeature();
        for (String id : new String[]{"tokens", "tibo", "quota-calendar", "status", "wechat-messages"}) {
            assertEquals(id, route.request(id, true));
            assertNull(route.take(true));
            assertNull(route.pending());
        }
    }

    @Test public void signedOutLaunchWaitsThroughAuthNotificationsThenOpensOnce() {
        RequestedFeature route = new RequestedFeature();
        assertNull(route.request("tokens", false));
        assertEquals("tokens", route.pending());
        assertNull(route.take(false));
        assertNull(route.take(false));
        assertEquals("tokens", route.take(true));
        assertNull(route.take(true));
        assertNull(route.pending());
    }

    @Test public void latestValidLaunchWinsWhileWaitingForLogin() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        route.request("tibo", false);
        assertEquals("tibo", route.take(true));
        assertNull(route.take(true));
    }

    @Test public void cancellingOrSigningOutClearsTheDestinationBeforeAnotherLogin() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        assertEquals("tokens", route.pending());
        route.clear();
        assertNull(route.pending());
        assertNull(route.take(true));
        route.request("tibo", false);
        assertEquals("tibo", route.pending());
        route.clear();
        assertNull(route.take(true));
    }

    @Test public void unknownIdsAndTheOverviewCannotBeQueuedOrOpened() {
        RequestedFeature route = new RequestedFeature();
        for (String id : new String[]{null, "", "overview", "not-a-feature", "https://example.com", "../tokens"}) {
            assertNull(route.request(id, true));
            assertNull(route.request(id, false));
            route.restore(id, false);
            assertNull(route.pending());
            assertNull(route.take(true));
        }
    }

    @Test public void invalidLaunchDoesNotReplaceAValidPendingDestination() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        assertNull(route.request("not-a-feature", false));
        assertEquals("tokens", route.take(true));
    }

    @Test public void browserFallbackCallbackCanStillOpenTheOriginalTarget() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        route.beginLogin();
        route.onBrowserReturned();
        assertNull(route.take(false));
        assertEquals("tokens", route.take(true));
        assertNull(route.take(true));
    }

    @Test public void cancelledBrowserTargetCannotLeakIntoANewLoginAfterRecreation() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        route.onBrowserReturned();
        RequestedFeature recreated = new RequestedFeature();
        recreated.restore(route.pending(), route.browserReturned());
        recreated.beginLogin();
        assertNull(recreated.pending());
        assertNull(recreated.take(true));
    }

    @Test public void aNewLauncherRequestAfterBrowserCancellationSupersedesTheOldTarget() {
        RequestedFeature route = new RequestedFeature();
        route.request("tokens", false);
        route.onBrowserReturned();
        route.request("tibo", false);
        route.beginLogin();
        assertEquals("tibo", route.take(true));
    }

    @Test public void recreationRestoresOnlyThePendingDestinationAndDoesNotReplayIt() {
        RequestedFeature first = new RequestedFeature();
        first.request("tibo", false);
        RequestedFeature recreated = new RequestedFeature();
        recreated.restore(first.pending(), first.browserReturned());
        assertNull(recreated.take(false));
        assertEquals("tibo", recreated.take(true));
        RequestedFeature afterLogin = new RequestedFeature();
        afterLogin.restore(recreated.pending(), recreated.browserReturned());
        assertNull(afterLogin.take(true));
    }
}
