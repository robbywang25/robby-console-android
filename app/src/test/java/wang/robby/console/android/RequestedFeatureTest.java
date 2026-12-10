package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;
import wang.robby.console.android.auth.LoginLifecycleHarness;

public final class RequestedFeatureTest {
    private final RequestedFeature route = new RequestedFeature();
    private final LoginLifecycleHarness auth = new LoginLifecycleHarness();
    private void begin() { route.beginLogin(auth.coordinator.login()); auth.drain(); }
    private String take(boolean loggedIn) { return route.take(loggedIn, auth.coordinator.loginAttempt()); }
    private void success() { auth.callback(); auth.drain(); }
    private void request(String id) { route.request(id, false, auth.coordinator.loginAttempt()); }

    @Test public void authenticatedLaunchOpensImmediatelyAndOnlyOnce() {
        for (String id : new String[]{"tokens", "tibo", "quota-calendar", "status", "wechat-messages"}) {
            assertEquals(id, route.request(id, true, null));
            assertNull(take(true)); assertNull(route.pending());
        }
    }

    @Test public void signedOutLaunchWaitsForItsSuccessfulAttemptThenOpensOnce() {
        request("tokens");
        assertEquals("tokens", route.pending());
        assertNull(take(false));
        // A logged-in flag alone cannot consume a target without its attempt succeeding.
        assertNull(take(true)); begin(); assertNull(take(true));
        assertNull(take(false)); success();
        assertEquals("tokens", take(true)); assertNull(take(true)); assertNull(route.pending());
    }

    @Test public void latestValidLaunchWinsWhileWaitingForLogin() {
        request("tokens"); begin(); request("tibo"); success();
        assertEquals("tibo", take(true)); assertNull(take(true));
    }

    @Test public void cancellingOrSigningOutClearsTheDestinationBeforeAnotherLogin() {
        request("tokens"); begin(); route.clear();
        assertNull(route.pending()); assertNull(route.attemptId()); success(); assertNull(take(true));
        request("tibo"); route.clear(); assertNull(take(true));
    }

    @Test public void unknownIdsAndTheOverviewCannotBeQueuedOrOpened() {
        for (String id : new String[]{null, "", "overview", "not-a-feature", "https://example.com", "../tokens"}) {
            assertNull(route.request(id, true, null)); request(id);
            route.restore(id, "synthetic-attempt");
            assertNull(route.pending()); assertNull(route.attemptId()); assertNull(take(true));
        }
    }

    @Test public void invalidLaunchDoesNotReplaceAValidPendingDestination() {
        request("tokens"); begin(); request("not-a-feature"); success();
        assertEquals("tokens", take(true));
    }

    @Test public void newLoginAlwaysDropsBoundTargetEvenWithoutBrowserCancellation() {
        request("tokens"); begin(); begin(); success();
        assertNull(route.pending()); assertNull(take(true));
    }

    @Test public void newLauncherRequestAfterACompletedAttemptGetsItsOwnLogin() {
        request("tokens"); begin(); auth.failure = "Synthetic failure"; auth.callback(); auth.drain();
        request("tibo"); begin(); auth.failure = null; success();
        assertEquals("tibo", take(true));
    }

    @Test public void recreationRestoresBindingAndDoesNotReplayTheDestination() {
        request("tibo"); begin();
        RequestedFeature recreated = new RequestedFeature();
        recreated.restore(route.pending(), route.attemptId());
        assertNull(recreated.take(false, auth.coordinator.loginAttempt())); success();
        assertEquals("tibo", recreated.take(true, auth.coordinator.loginAttempt()));
        RequestedFeature afterLogin = new RequestedFeature();
        afterLogin.restore(recreated.pending(), recreated.attemptId());
        assertNull(afterLogin.take(true, auth.coordinator.loginAttempt()));
    }

    @Test public void recreationCannotBindAnOldTargetToAnotherProcessOrAttempt() {
        request("tokens"); begin();
        RequestedFeature recreated = new RequestedFeature();
        recreated.restore(route.pending(), route.attemptId());
        LoginLifecycleHarness fresh = new LoginLifecycleHarness();
        // A new coordinator has no in-memory attempt, even if Activity state survived process death.
        recreated.reconcile(fresh.coordinator.loginAttempt());
        assertNull(recreated.pending());
        fresh.coordinator.login(); fresh.drain(); fresh.callback(); fresh.drain();
        assertNull(recreated.take(true, fresh.coordinator.loginAttempt()));
    }

    @Test public void rejectedBusyLoginDoesNotDiscardItsOngoingTarget() {
        request("tokens"); route.beginLogin(auth.coordinator.login());
        String id = route.attemptId();
        route.beginLogin(auth.coordinator.login()); // No new attempt is accepted while busy.
        assertEquals(id, route.attemptId()); auth.drain(); success(); assertEquals("tokens", take(true));
    }
}
