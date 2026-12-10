package wang.robby.console.android;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** The UU 远程 links follow netease-uuyc/uuremote-integration-guide; results God did not ask for are dropped. */
public final class UURemoteTest {
    @Test public void bindRequestEncodesTheCallbackAndCarriesTheNonce() {
        String url = UURemote.bindRequest(UURemote.bindCallback("wang.robby.console.android"), "n-1");
        assertEquals("uuremote://external/device/authorize?callback=wang.robby.console.android%3A%2F%2Fuuremote%2Fbind&nonce=n-1", url);
    }
    @Test public void controlRequestOnlySendsACallbackForPictureInPicture() {
        String id = "ab+c/d==";
        assertEquals("uuremote://external/device/control?anonymous_device_id=ab%2Bc%2Fd%3D%3D&window_type=0", UURemote.controlRequest(id, UURemote.FULL_SCREEN, "x://y"));
        String cb = UURemote.controlCallback("wang.robby.console.android", "k1", "n2");
        assertEquals("wang.robby.console.android://uuremote/control?d=k1&n=n2", cb);
        assertEquals("uuremote://external/device/control?anonymous_device_id=ab%2Bc%2Fd%3D%3D&window_type=1&callback=wang.robby.console.android%3A%2F%2Fuuremote%2Fcontrol%3Fd%3Dk1%26n%3Dn2",
            UURemote.controlRequest(id, UURemote.PICTURE_IN_PICTURE, cb));
    }
    @Test public void queryDecodesValues() {
        Map<String, String> q = UURemote.query("anonymous_device_id=ab%2Bc%2Fd%3D%3D&nonce=&flag");
        assertEquals("ab+c/d==", q.get("anonymous_device_id")); assertEquals("", q.get("nonce")); assertEquals("", q.get("flag"));
        assertTrue(UURemote.query(null).isEmpty());
    }
    @Test public void bindResultMustMatchThePendingNonce() {
        assertNull(UURemote.readBind(UURemote.query("anonymous_device_id=x&nonce=other"), "mine"));
        assertNull("nothing pending", UURemote.readBind(UURemote.query("anonymous_device_id=x&nonce=mine"), null));
        UURemote.Result ok = UURemote.readBind(UURemote.query("anonymous_device_id=x%3D&nonce=mine"), "mine");
        assertTrue(ok.bind); assertTrue(ok.ok); assertEquals("x=", ok.code);
        UURemote.Result no = UURemote.readBind(UURemote.query("error=no_device&nonce=mine"), "mine");
        assertFalse(no.ok); assertEquals("no_device", no.code);
        assertEquals("internal_error", UURemote.readBind(UURemote.query("nonce=mine"), "mine").code);
    }
    @Test public void controlResultKeepsOurParametersAndMapsUnknownReasons() {
        UURemote.Result ok = UURemote.readControl(UURemote.query("d=k1&n=n2&status=success"), "n2");
        assertFalse(ok.bind); assertTrue(ok.ok); assertEquals("k1", ok.device);
        UURemote.Result off = UURemote.readControl(UURemote.query("d=k1&n=n2&status=failure&reason=device_offline"), "n2");
        assertFalse(off.ok); assertEquals("device_offline", off.code);
        assertEquals("connect_failed", UURemote.readControl(UURemote.query("d=k1&n=n2&status=failure&reason=brand_new"), "n2").code);
        assertEquals("connect_failed", UURemote.readControl(UURemote.query("d=k1&n=n2&status=failure"), "n2").code);
        assertNull(UURemote.readControl(UURemote.query("d=k1&n=old&status=success"), "n2"));
    }
    @Test public void everyDocumentedCodeHasText() {
        for (String c : List.of("no_device", "user_cancel", "timeout", "not_logined", "superseded", "logout", "internal_error")) assertFalse(UURemote.bindText(c).isEmpty());
        for (String r : List.of("busy", "device_offline", "device_not_found", "pip_unsupported", "login_timeout", "network_unavailable", "not_allowed",
                "connect_timeout", "connect_failed", "user_cancel", "invalid_request", "internal_error")) assertNotNull(r, UURemote.controlText(r));
        assertNull(UURemote.controlText("brand_new"));
    }
    @Test public void versionsCompareNumerically() {
        assertEquals(0, UURemote.compareVersions("4.42.0", UURemote.MIN_VERSION));
        assertEquals(1, UURemote.compareVersions("4.100.0", "4.42.0"));
        assertEquals(-1, UURemote.compareVersions("4.9.9", "4.42.0"));
        assertEquals(0, UURemote.compareVersions("4.42", "4.42.0"));
        assertEquals(1, UURemote.compareVersions("4.42.1-beta", "4.42.0"));
        assertEquals(-1, UURemote.compareVersions("", "4.42.0"));
    }
    @Test public void devicesRoundTripAndGetFreeDefaultNames() {
        List<UURemote.Device> two = List.of(new UURemote.Device("a", "id1", "电脑 1", 10, "", 0), new UURemote.Device("b", "id2", "书房", 20, "device_not_found", 30));
        List<UURemote.Device> back = UURemote.parseDevices(UURemote.serialize(two));
        assertEquals(2, back.size()); assertEquals("id2", back.get(1).id); assertEquals("书房", back.get(1).name); assertTrue(back.get(1).stale()); assertFalse(back.get(0).stale());
        assertEquals("电脑 2", UURemote.defaultName(two));
    }
    @Test public void validEmptyListsDifferFromCorruptSavedDevices() {
        assertTrue("no preference is a first visit", UURemote.parseDevices(null).isEmpty());
        assertTrue(UURemote.parseDevices("[]").isEmpty());
        for (String corrupt : List.of("", "not json", "[", "{}", "null", "[] trailing", "[null]", "[42]", "[{\"key\":\"a\"}]", "[{\"key\":\"a\",\"id\":42}]",
                "[{\"key\":\"a\",\"id\":\"one\"},{\"key\":\"b\"}]")) {
            assertNull("corrupt list must not look empty or partly valid: " + corrupt, UURemote.parseDevices(corrupt));
        }
    }
    @Test public void bindCallbackRereadsAndPreservesCorruptionInsteadOfSavingANewList() {
        MemoryPreferences p = new MemoryPreferences();
        p.values.put("devices", "[]");
        assertTrue(UURemote.parseDevices((String) p.values.get("devices")).isEmpty());
        // Storage became corrupt while UU's picker was in front.
        String raw = "[{\"key\":\"old\",\"id\":\"saved\"},";
        p.pending(raw);
        UURemote.Result r = UURemote.receiveBind(p.prefs, UURemote.query("nonce=mine&anonymous_device_id=new-id"), 100);
        assertNotNull(r); assertFalse(r.ok); assertEquals("local_devices_unreadable", r.code);
        assertEquals("original preference is retained byte for byte", raw, p.values.get("devices"));
        assertEquals(0, p.deviceWrites);
        assertNull("callback is consumed even when storage is unreadable", UURemote.receiveBind(p.prefs, UURemote.query("nonce=mine&anonymous_device_id=new-id"), 100));
    }
    @Test public void bindCallbackSavesARealEmptyListNormally() {
        MemoryPreferences p = new MemoryPreferences(); p.pending("[]");
        UURemote.Result r = UURemote.receiveBind(p.prefs, UURemote.query("nonce=mine&anonymous_device_id=new-id"), 100);
        assertTrue(r.ok); assertEquals("new", r.code); assertEquals(1, p.deviceWrites);
        assertEquals("new-id", UURemote.parseDevices((String) p.values.get("devices")).get(0).id);
    }
    @Test public void staleRowActionsDoNotOverwriteCorruptStorage() {
        MemoryPreferences p = new MemoryPreferences(); String raw = "not json"; p.values.put("devices", raw);
        Context ctx = new ContextWrapper(null) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return p.prefs; }
        };
        assertNull(UURemote.device(ctx, "old"));
        UURemote.rename(ctx, "old", "新名字"); UURemote.remove(ctx, "old");
        assertEquals(raw, p.values.get("devices")); assertEquals(0, p.deviceWrites);
        assertFalse("binding must stop before opening another app", UURemote.bind(ctx, null));
        assertFalse(p.values.containsKey("bindNonce"));
    }
    private static final class MemoryPreferences {
        final Map<String, Object> values = new HashMap<>(); int deviceWrites;
        final SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
            SharedPreferences.Editor.class.getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "putString", "putLong" -> { values.put((String) args[0], args[1]); if ("devices".equals(args[0])) deviceWrites++; }
                    case "remove" -> values.remove(args[0]);
                    case "apply" -> { return null; }
                    default -> throw new AssertionError(method.getName());
                }
                return proxy;
            });
        final SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                return switch (method.getName()) {
                    case "getString", "getLong" -> values.getOrDefault(args[0], args[1]);
                    case "edit" -> editor;
                    default -> throw new AssertionError(method.getName());
                };
            });
        void pending(String raw) { values.put("devices", raw); values.put("bindNonce", "mine"); values.put("bindAt", 100L); }
    }
    @Test public void rebindTakesOverTheStaleRowAndItsName() {
        List<UURemote.Device> before = List.of(new UURemote.Device("a", "id1", "书房", 10, "device_not_found", 30), new UURemote.Device("b", "id2", "公司", 20, "", 0));
        UURemote.Merge m = UURemote.merge(before, "id9", "a", "n", 99);
        assertEquals("replaced", m.code); assertEquals("n", m.key); assertEquals(2, m.devices.size());
        assertEquals("id9", m.devices.get(0).id); assertEquals("书房", m.devices.get(0).name); assertFalse(m.devices.get(0).stale());
        UURemote.Merge plain = UURemote.merge(before, "id9", null, "n", 99);
        assertEquals("new", plain.code); assertEquals(3, plain.devices.size()); assertEquals("电脑 1", plain.devices.get(2).name);
        UURemote.Merge same = UURemote.merge(before, "id1", "a", "n", 99);
        assertEquals("the same id comes back: the row works again", "replaced", same.code); assertEquals("a", same.key); assertEquals(2, same.devices.size()); assertFalse(same.devices.get(0).stale());
        UURemote.Merge other = UURemote.merge(before, "id2", "a", "n", 99);
        assertEquals("b", other.key); assertEquals(1, other.devices.size()); assertEquals("书房", other.devices.get(0).name);
        assertEquals("existing", UURemote.merge(before, "id2", null, "n", 99).code);
        assertEquals("a row that is gone is not replaced", "new", UURemote.merge(before, "id9", "zz", "n", 99).code);
    }
    @Test public void catalogListsItAsALocalTool() {
        FeatureCatalog.Feature f = FeatureCatalog.find("uu-remote");
        assertNotNull(f); assertTrue(f.local()); assertEquals("工具", f.group);
        assertTrue(FeatureCatalog.search("远程桌面").contains(f));
        assertTrue(FeatureCatalog.search("远控").contains(f));
    }
}
