package wang.robby.console.android;

import android.content.Intent;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;
import org.junit.After;
import org.junit.Test;
import wang.robby.console.android.auth.LoginLifecycleHarness;
import static org.junit.Assert.*;

/** Exercises the Activity's auth wiring with Android JVM stubs; no UI or network is started. */
public final class RequestedFeatureActivityTest {
    private final BrowserActivity activity = new BrowserActivity();

    private static final class BrowserActivity extends MainActivity {
        int plainLaunches, resultLaunches, requestCode, errors;
        boolean ignoreError;
        @Override public void onAuthError(String message) {
            errors++;
            if (!ignoreError) super.onAuthError(message);
        }
        @Override public void startActivity(Intent intent) { plainLaunches++; }
        @Override public void startActivityForResult(Intent intent, int request) {
            resultLaunches++;
            requestCode = request;
        }
    }

    private Object field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(activity);
    }

    private void set(String name, Object value) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(activity, value);
    }

    @After public void stopExecutors() throws Exception {
        for (String name : new String[]{"worker", "boardReads", "updater"})
            ((ExecutorService) field(name)).shutdownNow();
        ((NativeLogin) field("nativeLogin")).dispose();
    }

    @Test public void replayedAttemptStateClearsDetachedFailuresWithoutErrorUi() throws Exception {
        for (String failure : new String[]{"已拒绝设备登录。", "设备登录已过期，请重新开始。", "Synthetic exchange failure"}) {
            LoginLifecycleHarness auth = new LoginLifecycleHarness();
            set("coordinator", auth.coordinator);
            activity.ignoreError = true;
            RequestedFeature route = (RequestedFeature) field("requestedFeature");
            route.request("tokens", false, null);
            boolean device = !failure.contains("exchange");
            route.beginLogin(device ? auth.coordinator.loginWithDevice() : auth.coordinator.login());
            auth.coordinator.attach(activity); auth.drain();
            auth.failure = failure;
            if (!device) auth.callback(); // RESULT_OK, then detach before token exchange.
            auth.coordinator.detach(activity);
            if (device) auth.poll(); else auth.drain();
            assertEquals("tokens", route.pending());
            // resumed=false prevents UI work, but the real Activity must reconcile state on attach.
            auth.coordinator.attach(activity); auth.drain();
            assertNull("Activity wiring must invalidate the attempt independently of onAuthError", route.pending());
            assertNull(route.attemptId());
            auth.coordinator.detach(activity);
        }
        assertEquals(3, activity.errors);
    }

    @Test public void cancelledBrowserResultKeepsOnlyTheSameAttemptCallbackEligible() throws Exception {
        LoginLifecycleHarness auth = new LoginLifecycleHarness();
        set("coordinator", auth.coordinator);
        RequestedFeature route = (RequestedFeature) field("requestedFeature");
        route.request("tokens", false, null);
        route.beginLogin(auth.coordinator.login()); auth.drain();
        Field authTab = MainActivity.class.getDeclaredField("AUTH_TAB");
        authTab.setAccessible(true);
        activity.onActivityResult(authTab.getInt(null), MainActivity.RESULT_CANCELED, null);
        assertEquals("tokens", route.pending());
        auth.callback(); auth.drain();
        assertEquals("tokens", route.take(true, auth.coordinator.loginAttempt()));
        assertNull(route.take(true, auth.coordinator.loginAttempt()));
    }

    @Test public void externalBrowserFallbackRequestsACancellationResult() throws Exception {
        RequestedFeature route = (RequestedFeature) field("requestedFeature");
        route.request("tokens", false, null);
        set("resumed", true);
        set("browserLogin", true);
        set("session", new TextView(null));
        activity.onAuthorizationReady("https://example.test/authorize");
        assertEquals("the external browser must report return through AUTH_TAB", 1, activity.resultLaunches);
        assertEquals(0, activity.plainLaunches);
        Field authTab = MainActivity.class.getDeclaredField("AUTH_TAB");
        authTab.setAccessible(true);
        assertEquals(authTab.getInt(null), activity.requestCode);
        assertEquals("launching the fallback must preserve the requested page for its callback", "tokens", route.pending());
    }
}
