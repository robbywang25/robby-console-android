package wang.robby.console.android;

import android.content.Intent;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import wang.robby.console.android.auth.LoginLifecycleHarness;
import static org.junit.Assert.*;

/** Real Activity auth/navigation wiring with Android JVM stubs; no UI or network is started. */
public final class RequestedFeatureActivityTest {
    private final RequestedFeatureFixture saved = new RequestedFeatureFixture();
    private final BrowserActivity activity = new BrowserActivity();
    private RequestedFeature route;

    private static final class BrowserActivity extends MainActivity {
        int resultLaunches, requestCode, opens, profileSyncs;
        boolean authenticated;
        String opened;
        @Override boolean loggedIn() { return authenticated; }
        // Android JVM stubs have no application context or Keystore. Isolate account I/O in both
        // variants; Release must still exercise the real auth callback and destination consumer.
        @Override void syncAuthProfile() { profileSyncs++; }
        @Override void build() { }
        @Override void openRequestedFeature(String id) {
            if (id != null) { opened = id; opens++; }
        }
        @Override public void startActivityForResult(Intent intent, int request) {
            resultLaunches++; requestCode = request;
        }
    }

    private Object field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true); return field.get(activity);
    }
    private void set(String name, Object value) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true); field.set(activity, value);
    }
    private void call(String name, Class<?>[] types, Object... values) throws Exception {
        Method method = MainActivity.class.getDeclaredMethod(name, types);
        method.setAccessible(true); method.invoke(activity, values);
    }
    @Before public void prepare() throws Exception {
        route = saved.route(); set("requestedFeature", route);
        set("coordinator", new LoginLifecycleHarness().coordinator);
    }
    @After public void stopExecutors() throws Exception {
        for (String name : new String[]{"worker", "boardReads", "updater"})
            ((ExecutorService) field(name)).shutdownNow();
        ((NativeLogin) field("nativeLogin")).dispose();
    }

    @Test public void authChangedConsumesOnceWhenForegroundAndAuthenticated() throws Exception {
        route.request("tokens", false); set("resumed", true);
        activity.onAuthChanged(); assertNull(activity.opened);
        activity.authenticated = true; activity.onAuthChanged();
        assertEquals("tokens", activity.opened); assertTrue(saved.disk.isEmpty());
        activity.onAuthChanged(); assertEquals(1, activity.opens);
        assertEquals(3, activity.profileSyncs);
    }

    @Test public void backgroundAuthChangedLeavesTargetForTheResumeConsumer() throws Exception {
        route.request("tokens", false); activity.authenticated = true;
        activity.onAuthChanged(); assertNull(activity.opened); assertFalse(saved.disk.isEmpty());
        assertEquals(0, activity.profileSyncs);
        // This is the same consumer onResume calls, independent of a later coordinator notification.
        set("resumed", true); activity.consumeRequestedFeature();
        assertEquals("tokens", activity.opened); assertTrue(saved.disk.isEmpty());
        activity.onAuthChanged(); assertEquals(1, activity.opens);
        assertEquals(1, activity.profileSyncs);
    }

    @Test public void expiryIsCheckedAgainWhenResumingAfterBackgroundCompletion() throws Exception {
        route.request("tokens", false); activity.authenticated = true;
        activity.onAuthChanged(); saved.now += RequestedFeature.MAX_AGE + 1;
        set("resumed", true); activity.consumeRequestedFeature();
        assertNull(activity.opened); assertTrue(saved.disk.isEmpty());
    }

    @Test public void authFailureAndCancelledBrowserResultPreserveTheOriginalRecord() throws Exception {
        route.request("tokens", false);
        activity.onAuthError("Synthetic failure");
        Field authTab = MainActivity.class.getDeclaredField("AUTH_TAB"); authTab.setAccessible(true);
        activity.onActivityResult(authTab.getInt(null), MainActivity.RESULT_CANCELED, null);
        assertEquals("tokens", saved.disk.get("feature"));
        assertEquals(saved.now, saved.disk.get("createdAt"));
        activity.authenticated = true; set("resumed", true); activity.onAuthChanged();
        assertEquals("tokens", activity.opened);
    }

    @Test public void externalBrowserFallbackPreservesTheTarget() throws Exception {
        route.request("tokens", false); set("resumed", true); set("browserLogin", true);
        set("session", new TextView(null));
        activity.onAuthorizationReady("https://example.test/authorize");
        assertEquals(1, activity.resultLaunches);
        Field authTab = MainActivity.class.getDeclaredField("AUTH_TAB"); authTab.setAccessible(true);
        assertEquals(authTab.getInt(null), activity.requestCode);
        assertEquals("tokens", saved.disk.get("feature"));
    }

    @Test public void authenticatedManualNavigationClearsBeforeTheAuthNotificationCanReplay() throws Exception {
        for (String method : new String[]{"switchTab", "openPage", "openBoardEditor", "openHiddenPage",
                "openAccount", "openAbout", "tabHome", "goBack"}) {
            route.request("tokens", false); activity.authenticated = true;
            set("group", "总览"); set("selectedId", "tokens");
            if (method.equals("switchTab")) call(method, new Class<?>[]{String.class}, "功能");
            else if (method.equals("openPage")) call(method, new Class<?>[]{String.class}, "about");
            else call(method, new Class<?>[0]);
            assertTrue(method, saved.disk.isEmpty());
            set("resumed", true); activity.onAuthChanged();
            assertNull(method, activity.opened);
        }
    }

    @Test public void signedOutBackAndTabNavigationPreserveTheTargetForRetry() throws Exception {
        route.request("tokens", false); set("selectedId", "tokens");
        call("goBack", new Class<?>[0]);
        call("switchTab", new Class<?>[]{String.class}, "功能");
        assertEquals("tokens", route.take(true));
    }
}
