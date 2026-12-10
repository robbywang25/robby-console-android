package wang.robby.console.android;

import org.junit.Test;
import static org.junit.Assert.*;
import wang.robby.console.android.auth.AuthCoordinator;
import wang.robby.console.android.auth.LoginLifecycleHarness;

/** Real coordinator queues and attach/detach, with synthetic login results and injected time. */
public final class RequestedFeatureLifecycleTest {
    private enum Path { DEVICE, NATIVE_PASSKEY, WEB_AUTH_TAB, EXTERNAL_BROWSER, GOOGLE }

    private static final class Owner implements AuthCoordinator.Listener {
        final LoginLifecycleHarness auth;
        final RequestedFeature route;
        String opened;
        int opens, errors;
        Owner(LoginLifecycleHarness auth, RequestedFeatureFixture saved) { this.auth = auth; route = saved.route(); }
        public void onAuthChanged() {
            String next = route.take(auth.loggedIn);
            if (next != null) { opened = next; opens++; }
        }
        public void onAuthorizationReady(String url) { }
        public void onAuthError(String message) { errors++; }
        void start(Path path) {
            if (path == Path.DEVICE) auth.coordinator.loginWithDevice();
            else auth.coordinator.login(path == Path.GOOGLE ? "google" : null);
            auth.drain();
        }
        void complete(Path path) {
            if (path == Path.DEVICE) auth.poll(); else { auth.callback(); auth.drain(); }
        }
    }

    @Test public void everyLoginPathOpensTheTargetOnceOnSuccess() {
        for (Path path : Path.values()) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.route.request("tokens", false); auth.coordinator.attach(owner); owner.start(path);
            assertNull(owner.opened); owner.complete(path);
            assertEquals(path.name(), "tokens", owner.opened); assertTrue(saved.disk.isEmpty());
            auth.coordinator.attach(owner); auth.drain(); assertEquals(1, owner.opens);
        }
    }

    @Test public void everyLoginPathCanBeCancelledAndRetriedWithinTheOriginalWindow() {
        for (Path path : Path.values()) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.route.request("tokens", false); auth.coordinator.attach(owner); owner.start(path);
            if (path == Path.DEVICE) auth.coordinator.cancelDeviceLogin();
            // Passkey sheets and browser cancellation have no successful callback.
            auth.drain(); saved.now += 60_000;
            owner.start(path); owner.complete(path);
            assertEquals(path.name(), "tokens", owner.opened); assertEquals(1, owner.opens);
        }
    }

    @Test public void newShortcutAfterCancellationIsIndependentOfTheAbandonedLogin() {
        for (Path path : Path.values()) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.start(path);
            if (path == Path.DEVICE) auth.coordinator.cancelDeviceLogin();
            auth.drain(); owner.route.request("tibo", false);
            auth.coordinator.attach(owner); owner.start(path); owner.complete(path);
            assertEquals(path.name(), "tibo", owner.opened); assertEquals(1, owner.opens);
        }
    }

    @Test public void nativeFailureCanFallBackToWebAndAuthTabCanFallBackToBrowser() {
        for (Path path : new Path[]{Path.NATIVE_PASSKEY, Path.WEB_AUTH_TAB, Path.GOOGLE}) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.route.request("tokens", false); auth.coordinator.attach(owner); owner.start(path);
            owner.start(path == Path.NATIVE_PASSKEY ? Path.WEB_AUTH_TAB : Path.EXTERNAL_BROWSER);
            owner.complete(Path.EXTERNAL_BROWSER);
            assertEquals("tokens", owner.opened); assertEquals(1, owner.opens);
        }
    }

    @Test public void everyLoginPathCanCompleteWhileDetachedAndOpenOnResume() {
        for (Path path : Path.values()) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.route.request("tokens", false); auth.coordinator.attach(owner); owner.start(path);
            auth.coordinator.detach(owner); owner.complete(path);
            assertTrue(auth.loggedIn); assertNull(owner.opened); assertFalse(saved.disk.isEmpty());
            auth.coordinator.attach(owner); auth.drain();
            assertEquals(path.name(), "tokens", owner.opened); assertEquals(1, owner.opens);
        }
    }

    @Test public void everyLoginPathLeavesFailuresForExpiryWithoutRenewingTheTimestamp() {
        for (Path path : Path.values()) {
            RequestedFeatureFixture saved = new RequestedFeatureFixture();
            LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
            owner.route.request("tokens", false); auth.coordinator.attach(owner); owner.start(path);
            auth.failure = "Synthetic failure"; owner.complete(path);
            assertEquals(1, owner.errors); assertFalse(saved.disk.isEmpty());
            saved.now += RequestedFeature.MAX_AGE + 1;
            auth.failure = null; owner.start(path); owner.complete(path);
            assertTrue(auth.loggedIn); assertNull(owner.opened); assertTrue(saved.disk.isEmpty());
        }
    }

    @Test public void explicitLogoutClearsThePersistentTargetBeforeAnyLaterLogin() {
        RequestedFeatureFixture saved = new RequestedFeatureFixture();
        LoginLifecycleHarness auth = new LoginLifecycleHarness(); Owner owner = new Owner(auth, saved);
        owner.route.request("tokens", false); owner.start(Path.EXTERNAL_BROWSER);
        owner.route.clear(); auth.coordinator.logout(); auth.drain();
        Owner recreated = new Owner(auth, saved); auth.coordinator.attach(recreated);
        recreated.start(Path.DEVICE); recreated.complete(Path.DEVICE);
        assertTrue(auth.loggedIn); assertNull(recreated.opened); assertTrue(saved.disk.isEmpty());
    }

    @Test public void appLinkInANewProcessUsesThePersistedTargetWithoutAnOldCoordinator() {
        RequestedFeatureFixture saved = new RequestedFeatureFixture();
        LoginLifecycleHarness old = new LoginLifecycleHarness(); Owner first = new Owner(old, saved);
        first.route.request("tokens", false); first.start(Path.EXTERNAL_BROWSER);
        LoginLifecycleHarness fresh = new LoginLifecycleHarness(); Owner recreated = new Owner(fresh, saved);
        fresh.coordinator.attach(recreated); recreated.complete(Path.EXTERNAL_BROWSER);
        assertEquals("tokens", recreated.opened); assertTrue(saved.disk.isEmpty());
    }
}
