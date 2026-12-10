package wang.robby.console.android;

import org.junit.Test;
import static org.junit.Assert.*;
import wang.robby.console.android.auth.AuthCoordinator;
import wang.robby.console.android.auth.LoginLifecycleHarness;

/** Exercise actual detach/attach and worker delivery, never call onAuthError by hand. */
public final class RequestedFeatureLifecycleTest {
    private static final class Owner implements AuthCoordinator.Listener {
        final LoginLifecycleHarness auth;
        final RequestedFeature route = new RequestedFeature();
        String opened, pendingAfterState;
        int errors, changes;
        Owner(LoginLifecycleHarness auth) { this.auth = auth; }
        public void onAuthChanged() {
            changes++;
            String next = route.take(auth.loggedIn, auth.coordinator.loginAttempt());
            if (next != null) opened = next;
            pendingAfterState = route.pending();
        }
        public void onAuthorizationReady(String url) { }
        public void onAuthError(String message) { errors++; route.clear(); }
        void begin(boolean device) {
            route.beginLogin(device ? auth.coordinator.loginWithDevice() : auth.coordinator.login());
        }
    }

    @Test public void detachedDeviceFailureInvalidatesDestinationFromReplayedState() {
        for (String failure : new String[]{"已拒绝设备登录。", "设备登录已过期，请重新开始。", "Synthetic network failure"}) {
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
            auth.coordinator.attach(owner); auth.drain();
            owner.route.request("tokens", false, auth.coordinator.loginAttempt()); owner.begin(true); auth.drain();
            int changes = owner.changes;
            auth.coordinator.detach(owner); auth.failure = failure; auth.poll();
            assertEquals("no state or error callback while detached", changes, owner.changes);
            assertEquals(0, owner.errors);
            auth.coordinator.attach(owner); auth.drain();
            assertNull("replayed state must invalidate the failed attempt before error UI", owner.pendingAfterState);
            assertNull(owner.route.pending());
        }
    }

    @Test public void detachedTokenExchangeFailureInvalidatesDestinationFromReplayedState() {
        LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
        auth.coordinator.attach(owner); auth.drain();
        owner.route.request("tokens", false, auth.coordinator.loginAttempt()); owner.begin(false); auth.drain();
        // Auth Tab RESULT_OK queues token exchange; then onPause detaches before it completes.
        auth.callback(); auth.coordinator.detach(owner); auth.failure = "Synthetic exchange failure"; auth.drain();
        assertEquals(0, owner.errors);
        auth.coordinator.attach(owner); auth.drain();
        assertNull("terminal state must suffice even without an error callback", owner.pendingAfterState);
    }

    @Test public void startingAnotherLoginBeforeAttachDiscardsFailedDeviceOrTokenTarget() {
        for (boolean device : new boolean[]{false, true}) {
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
            auth.coordinator.attach(owner); auth.drain();
            owner.route.request("tokens", false, auth.coordinator.loginAttempt()); owner.begin(device); auth.drain();
            auth.coordinator.detach(owner); auth.failure = "Synthetic failure";
            if (device) auth.poll(); else { auth.callback(); auth.drain(); }
            owner.begin(true); // Clears the coordinator's old error before attach can replay it.
            assertNull("a new attempt must drop the previous destination immediately", owner.route.pending());
            auth.failure = null; auth.drain(); auth.poll();
            auth.coordinator.attach(owner); auth.drain();
            assertTrue(auth.loggedIn); assertNull(owner.opened); assertEquals(0, owner.errors);
        }
    }

    @Test public void unrelatedSuccessfulAttemptCannotConsumeThePreviousTarget() {
        LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
        owner.route.request("tokens", false, auth.coordinator.loginAttempt()); owner.begin(false); auth.drain();
        auth.coordinator.loginWithDevice(); // Another entry point starts a new attempt while detached.
        auth.drain(); auth.poll(); auth.coordinator.attach(owner); auth.drain();
        assertTrue(auth.loggedIn);
        assertNull("only the attempt bound to the target may open it", owner.opened);
        assertNull(owner.route.pending());
    }

    @Test public void detachedCancellationInvalidatesDestinationWithoutAnyErrorCallback() {
        LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
        auth.coordinator.attach(owner); auth.drain();
        owner.route.request("tokens", false, null); owner.begin(true); auth.drain();
        auth.coordinator.detach(owner); auth.coordinator.cancelDeviceLogin(); auth.poll(); auth.drain();
        auth.coordinator.attach(owner); auth.drain();
        assertNull(owner.route.pending()); assertEquals(0, owner.errors);
        owner.begin(true); auth.drain(); auth.poll(); assertNull(owner.opened);
    }

    @Test public void failedAttemptRemainsInvalidAfterItsErrorWasAlreadyConsumed() {
        LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
        owner.route.request("tokens", false, null); owner.begin(true); auth.drain();
        // Keep the saved Activity state from before the failure, as during recreation.
        String pending = owner.route.pending(), attemptId = owner.route.attemptId();
        auth.coordinator.attach(owner); auth.drain(); auth.failure = "已拒绝设备登录。"; auth.poll();
        assertEquals(1, owner.errors); auth.coordinator.detach(owner);
        Owner recreated = new Owner(auth); recreated.route.restore(pending, attemptId);
        auth.coordinator.attach(recreated); auth.drain();
        assertEquals("error UI is one-shot", 0, recreated.errors);
        assertNull("terminal attempt state must survive error consumption", recreated.route.pending());
    }

    @Test public void sameAttemptSuccessInBackgroundOpensExactlyOnceAfterAttach() {
        for (boolean device : new boolean[]{false, true}) {
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth);
            auth.coordinator.attach(owner); auth.drain();
            owner.route.request("tokens", false, auth.coordinator.loginAttempt()); owner.begin(device); auth.drain();
            String attemptId = owner.route.attemptId();
            assertEquals(attemptId, auth.coordinator.loginAttempt().id);
            assertFalse(auth.coordinator.loginAttempt().finished);
            auth.coordinator.detach(owner);
            if (device) auth.poll(); else { auth.callback(); auth.drain(); }
            assertEquals(attemptId, auth.coordinator.loginAttempt().id);
            assertTrue(auth.coordinator.loginAttempt().succeeded);
            assertNull(owner.opened);
            auth.coordinator.attach(owner); auth.drain(); assertEquals("tokens", owner.opened);
            owner.opened = null;
            auth.coordinator.detach(owner); auth.coordinator.attach(owner); auth.drain();
            assertNull(owner.opened); assertNull(owner.route.pending());
        }
    }
}
