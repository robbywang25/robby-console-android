package wang.robby.console.android;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import wang.robby.console.android.AppSecretsSync.Step;

/** 心力球's keys and the 米家 lamp across phones: when this phone uploads, applies the account's copy, or leaves it, and what it accepts. */
public final class AppSecretsSyncTest {
    private static final String AT = "2026-10-23T01:00:00Z", LATER = "2026-10-23T02:00:00Z";

    @Test public void incompatibleAccountDocumentsNeverUploadOrChangeLocalValues() throws Exception {
        JSONObject keys = new JSONObject();
        for (String f : AppSecretsSync.FIELDS) keys.put(f, JSONObject.NULL);
        JSONObject lamp = AppSecretsSync.light("台灯", "192.168.1.15", "00112233445566778899aabbccddeeff");
        for (Object document : new Object[] {
                new JSONObject(keys.toString()).put("futureKey", "future-value"),
                new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, lamp.put("futureSetting", true)),
                "a future document encoding", null }) {
            for (boolean dirty : new boolean[] {false, true}) {
              for (boolean legacy : new boolean[] {false, true}) {
                MemoryPreferences p = new MemoryPreferences();
                p.values.put("model", "local-model");
                p.values.put(MindBall.KEY_DEEPSEEK, "synthetic-sealed-value");
                p.values.put(AppSecretsSync.DIRTY, dirty); p.values.put(AppSecretsSync.LIGHT_DIRTY, dirty);
                p.values.put(AppSecretsSync.SYNCED_AT, AT); p.values.put(AppSecretsSync.SYNCED_V2, true);
                p.values.put(AppSecretsSync.KEYS_REV, 3); p.values.put(AppSecretsSync.LIGHT_REV, 4);
                Map<String, Object> before = new HashMap<>(p.values);
                int[] uploads = {0};
                try {
                    AppSecretsSync.once(p.context(), p.prefs, new AppSecretsSync.Requests() {
                        @Override public JSONObject get(String path) throws Exception {
                            if (legacy && AppSecretsSync.V2.equals(path)) throw new MobileApi.ApiError(404, "not_found", "legacy gateway");
                            JSONObject result = new JSONObject().put("updatedAt", LATER);
                            return document == null ? result : result.put("secrets", document);
                        }
                        @Override public JSONObject post(String path, JSONObject body) throws Exception { uploads[0]++; return new JSONObject().put("updatedAt", LATER); }
                    });
                    fail("an incompatible document must pause synchronization");
                } catch (AppSecretsSync.IncompatibleDocument expected) {
                    assertTrue(expected.getMessage().contains("格式暂不兼容"));
                    assertTrue(expected.getMessage().contains("本机值已保留"));
                    assertTrue(expected.getMessage().contains("重试同步"));
                }
                assertEquals("an incompatible account copy must never be replaced", 0, uploads[0]);
                assertEquals("keep values, dirty flags and the last accepted stamp", before, p.values);
              }
            }
        }
    }
    @Test public void retryingAfterCompatibilityReturnsSendsTheRetainedPendingChange() throws Exception {
        MemoryPreferences p = new MemoryPreferences(); p.values.put("model", "local-model");
        p.values.put(AppSecretsSync.DIRTY, true); p.values.put(AppSecretsSync.LIGHT_DIRTY, true);
        JSONObject keys = new JSONObject(); for (String f : AppSecretsSync.FIELDS) keys.put(f, JSONObject.NULL);
        boolean[] compatible = {false}; int[] uploads = {0};
        AppSecretsSync.Requests api = new AppSecretsSync.Requests() {
            @Override public JSONObject get(String path) throws Exception {
                JSONObject doc = new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, JSONObject.NULL);
                if (!compatible[0]) doc.put("futureKey", true);
                return new JSONObject().put("secrets", doc).put("updatedAt", LATER);
            }
            @Override public JSONObject post(String path, JSONObject body) throws Exception {
                uploads[0]++; assertEquals("local-model", body.getString("model"));
                return new JSONObject().put("updatedAt", LATER);
            }
        };
        try { AppSecretsSync.once(p.context(), p.prefs, api); fail("must pause"); }
        catch (AppSecretsSync.IncompatibleDocument expected) {}
        assertTrue(p.prefs.getBoolean(AppSecretsSync.DIRTY, false)); assertEquals(0, uploads[0]);
        compatible[0] = true; AppSecretsSync.once(p.context(), p.prefs, api);
        assertEquals(1, uploads[0]); assertEquals("local-model", p.values.get("model"));
        assertFalse(p.prefs.getBoolean(AppSecretsSync.DIRTY, true));
        assertFalse(p.prefs.getBoolean(AppSecretsSync.LIGHT_DIRTY, true));
        assertEquals(LATER, p.values.get(AppSecretsSync.SYNCED_AT));
    }
    @Test public void anExplicitlyEmptyAccountStillAcceptsLocalChanges() throws Exception {
        MemoryPreferences p = new MemoryPreferences(); p.values.put("model", "local-model");
        int[] uploads = {0};
        AppSecretsSync.once(p.context(), p.prefs, new AppSecretsSync.Requests() {
            @Override public JSONObject get(String path) throws Exception { return new JSONObject().put("secrets", JSONObject.NULL); }
            @Override public JSONObject post(String path, JSONObject body) throws Exception {
                uploads[0]++; assertEquals("local-model", body.getString("model")); return new JSONObject().put("updatedAt", LATER);
            }
        });
        assertEquals(1, uploads[0]);
    }
    private static final class MemoryPreferences {
        final Map<String, Object> values = new HashMap<>();
        final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
            SharedPreferences.Editor.class.getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "putString", "putBoolean", "putInt" -> values.put((String) args[0], args[1]);
                    case "remove" -> values.remove(args[0]);
                    case "apply" -> { return null; }
                    default -> throw new AssertionError(method.getName());
                }
                return proxy;
            });
        final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getString", "getBoolean", "getInt" -> values.getOrDefault(args[0], args[1]);
                case "contains" -> values.containsKey(args[0]);
                case "edit" -> editor;
                default -> throw new AssertionError(method.getName());
            });
        Context context() { return new ContextWrapper(null) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
        }; }
    }

    @Test public void anUnsentChangeHereIsUploadedFirst() {
        assertEquals(Step.UPLOAD, AppSecretsSync.decide(true, true, AT, LATER, true, true, false));
        assertEquals("a key cleared here is a change too", Step.UPLOAD, AppSecretsSync.decide(true, false, AT, LATER, true, true, false));
    }
    @Test public void anEmptyAccountIsFilledFromThePhoneThatHasKeys() {
        assertEquals(Step.UPLOAD, AppSecretsSync.decide(false, true, null, null, false, true, false));
        assertEquals("nothing on either side: nothing to do", Step.NONE, AppSecretsSync.decide(false, false, null, null, false, true, false));
        assertEquals("a copy the server can no longer read is replaced", Step.UPLOAD, AppSecretsSync.decide(false, true, AT, null, false, true, false));
    }
    @Test public void anotherPhonesNewerSaveReplacesThisCopy() {
        assertEquals("a new phone takes the account's keys", Step.APPLY, AppSecretsSync.decide(false, false, null, AT, true, true, false));
        assertEquals("even over keys typed here earlier and already sent", Step.APPLY, AppSecretsSync.decide(false, true, AT, LATER, true, true, false));
        assertEquals(Step.NONE, AppSecretsSync.decide(false, true, LATER, LATER, true, true, false));
    }
    @Test public void theAccountsDocumentIsCheckedBeforeItIsWrittenHere() throws Exception {
        JSONObject ok = new JSONObject().put("deepseekKey", "sk-a").put("asrKey", JSONObject.NULL).put("asrUrl", "https://api.siliconflow.cn/v1").put("asrModel", JSONObject.NULL).put("model", "deepseek-flash");
        assertEquals("sk-a", AppSecretsSync.checked(ok).getString("deepseekKey"));
        assertTrue(AppSecretsSync.checked(ok).isNull("asrKey"));
        for (JSONObject bad : new JSONObject[] {
                new JSONObject(ok.toString()).put("extra", 1), new JSONObject(ok.toString()).put("deepseekKey", ""), new JSONObject(ok.toString()).put("asrKey", 3),
                new JSONObject(ok.toString()).put("asrUrl", "http://plain.example/v1"), new JSONObject().put("deepseekKey", "sk-a") }) {
            try { AppSecretsSync.checked(bad); fail("accepted " + bad); } catch (JSONException expected) {}
        }
        try { AppSecretsSync.checked(null); fail("accepted null"); } catch (JSONException expected) {}
    }
    @Test public void aLampSetUpBeforeSyncingReachesTheAccount() {
        assertEquals("the account has keys but no lamp yet", Step.UPLOAD, AppSecretsSync.decide(false, true, AT, AT, true, false, true));
        assertEquals("another phone saved newer keys meanwhile: take them, then send the lamp", Step.MERGE, AppSecretsSync.decide(false, true, AT, LATER, true, false, true));
        assertEquals("no lamp here either: nothing to send", Step.NONE, AppSecretsSync.decide(false, true, AT, AT, true, false, false));
        assertEquals("once the account knows the lamp, the later save wins as for the keys", Step.APPLY, AppSecretsSync.decide(false, true, AT, LATER, true, true, true));
        assertEquals(Step.NONE, AppSecretsSync.decide(false, true, LATER, LATER, true, true, true));
    }
    @Test public void theLampInTheAccountsDocumentIsCheckedToo() throws Exception {
        JSONObject keys = new JSONObject();
        for (String f : AppSecretsSync.FIELDS) keys.put(f, JSONObject.NULL);
        JSONObject lamp = AppSecretsSync.light("台灯", "192.168.1.15", "00112233445566778899aabbccddeeff");
        JSONObject ok = new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, lamp);
        assertEquals("192.168.1.15", AppSecretsSync.checked(ok).getJSONObject(AppSecretsSync.LIGHT).getString("address"));
        assertTrue("removed on another phone", AppSecretsSync.checked(new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, JSONObject.NULL)).isNull(AppSecretsSync.LIGHT));
        assertFalse("an older document has no lamp at all", AppSecretsSync.checked(keys).has(AppSecretsSync.LIGHT));
        assertTrue(AppSecretsSync.hasAny(ok)); assertFalse(AppSecretsSync.hasAny(new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, JSONObject.NULL)));
        for (JSONObject bad : new JSONObject[] {
                new JSONObject(lamp.toString()).put("address", "8.8.8.8"), new JSONObject(lamp.toString()).put("token", "0011"), new JSONObject(lamp.toString()).put("token", "00112233445566778899AABBCCDDEEFF"),
                new JSONObject(lamp.toString()).put("name", " "), new JSONObject(lamp.toString()).put("name", 7), new JSONObject(lamp.toString()).put("model", "yeelink.light.lamp22") }) {
            try { AppSecretsSync.checked(new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, bad)); fail("accepted " + bad); } catch (JSONException expected) {}
        }
        try { AppSecretsSync.checked(new JSONObject(keys.toString()).put(AppSecretsSync.LIGHT, "192.168.1.15")); fail("accepted a bare address"); } catch (JSONException expected) {}
        assertEquals("account/app-secrets?version=2", MobileApi.checkedPath(AppSecretsSync.V2));
    }
    @Test public void theVersionedPathIsTheOneWriteWithAQuery() {
        assertTrue(MobileApi.writable(AppSecretsSync.V2)); assertTrue(MobileApi.writable(AccountCenter.APP_SECRETS));
        assertFalse(MobileApi.writable(AccountCenter.APP_SECRETS + "?version=3")); assertFalse(MobileApi.writable(AccountCenter.PREFERENCES + "?version=2"));
    }
    @Test public void aStampFromAViewWithoutTheLampDoesNotHideIt() {
        // 0.44.0 recorded AT from the five-key view; on version 2 the phone compares against nothing, so the lamp is applied.
        assertEquals(Step.APPLY, AppSecretsSync.decide(false, true, null, AT, true, true, false));
    }
    @Test public void namesAreShapedTheWayTheAccountAcceptsThem() {
        assertEquals("台灯", AppSecretsSync.syncName(" 台灯 "));
        String longName = new String(new char[50]).replace('\0', '灯');
        for (String n : new String[] {longName, "😀" + longName}) { String cut = AppSecretsSync.syncName(n); assertEquals("0.44.0 had no limit", AppSecretsSync.NAME_MAX, cut.codePointCount(0, cut.length())); }
        assertTrue("a surrogate pair is never split", AppSecretsSync.syncName("😀" + longName).startsWith("😀"));
        assertEquals("书房灯", AppSecretsSync.syncName("书房\u0007灯"));
        assertEquals("米家灯", AppSecretsSync.syncName("\t")); assertEquals("米家灯", AppSecretsSync.syncName(null));
    }
    @Test public void anUploadFirstTakesWhatTheAccountChangedMeanwhile() {
        // A lamp set up offline on a new phone must not send its never-downloaded keys back as null.
        assertTrue(AppSecretsSync.takeFirst(Step.UPLOAD, true));
        assertFalse("nothing newer to take", AppSecretsSync.takeFirst(Step.UPLOAD, false));
        assertTrue(AppSecretsSync.takeFirst(Step.APPLY, true)); assertTrue(AppSecretsSync.takeFirst(Step.MERGE, true));
        assertFalse(AppSecretsSync.takeFirst(Step.NONE, false));
    }
    @Test public void aChangeSavedDuringAnUploadStaysPending() {
        assertTrue(AppSecretsSync.sent(3, 3));
        assertFalse("the lamp was edited again while the earlier upload was in flight", AppSecretsSync.sent(3, 4));
    }
    @Test public void aDocumentWithOnlyDefaultsHasNothingToUpload() throws Exception {
        JSONObject empty = new JSONObject();
        for (String f : AppSecretsSync.FIELDS) empty.put(f, JSONObject.NULL);
        assertFalse(AppSecretsSync.hasAny(empty));
        assertTrue(AppSecretsSync.hasAny(empty.put("model", "deepseek-v4-pro")));
    }
    @Test public void onlyABusyGatewayIsRetriedAndOnlyOnce() {
        assertEquals(3_000L, AppSecretsSync.retryDelay(429, 0));
        assertEquals(-1L, AppSecretsSync.retryDelay(429, 1));
        for (int status : new int[] {401, 403, 404, 500, 503}) assertEquals(-1L, AppSecretsSync.retryDelay(status, 0));
    }
    @Test public void theAccountIsAskedOnlyNowAndThen() {
        long now = 5_000_000L;
        assertTrue("the first sync in a process", AppSecretsSync.due(false, -1, now, AppSecretsSync.ROUND_AGE));
        assertFalse(AppSecretsSync.due(false, now - AppSecretsSync.ROUND_AGE + 1, now, AppSecretsSync.ROUND_AGE));
        assertTrue(AppSecretsSync.due(false, now - AppSecretsSync.ROUND_AGE, now, AppSecretsSync.ROUND_AGE));
        assertTrue("a change saved here goes at once", AppSecretsSync.due(true, now - 1, now, AppSecretsSync.ROUND_AGE));
        assertTrue("the settings row", AppSecretsSync.due(false, now, now, 0));
        assertTrue(AppSecretsSync.PAGE_AGE < AppSecretsSync.RESUME_AGE && AppSecretsSync.RESUME_AGE < AppSecretsSync.ROUND_AGE);
    }
    @Test public void theRouteIsRegisteredForReadingAndSaving() {
        assertTrue(AccountCenter.readRoute(AccountCenter.APP_SECRETS));
        assertTrue(AccountCenter.writeRoute(AccountCenter.APP_SECRETS));
        assertEquals("account/app-secrets", MobileApi.checkedPath(AccountCenter.APP_SECRETS));
        assertEquals("服务器还没有开通同步", AppSecretsSync.reason(404));
        assertEquals("需要重新登录一次", AppSecretsSync.reason(403));
    }
}
