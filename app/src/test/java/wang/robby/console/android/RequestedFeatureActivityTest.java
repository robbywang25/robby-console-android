package wang.robby.console.android;

import android.content.Intent;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.concurrent.ExecutorService;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercises the Activity's auth wiring with Android JVM stubs; no UI or network is started. */
public final class RequestedFeatureActivityTest {
    private final BrowserActivity activity = new BrowserActivity();

    private static final class BrowserActivity extends MainActivity {
        int plainLaunches, resultLaunches, requestCode;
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

    @Test public void authFailureWhilePausedCannotLeakTargetIntoAnotherLogin() throws Exception {
        RequestedFeature route = (RequestedFeature) field("requestedFeature");
        route.request("tokens", false);
        route.beginLogin();
        // Default resumed=false: state cleanup must not depend on whether an error dialog can show.
        activity.onAuthError("Synthetic token exchange failure");
        assertNull("a failed login must discard its destination immediately", route.pending());
        route.beginLogin();
        assertNull(route.take(true));
        assertFalse(route.browserReturned());
    }

    @Test public void externalBrowserFallbackRequestsACancellationResult() throws Exception {
        RequestedFeature route = (RequestedFeature) field("requestedFeature");
        route.request("tokens", false);
        route.beginLogin();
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
