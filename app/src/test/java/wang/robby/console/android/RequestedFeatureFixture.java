package wang.robby.console.android;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** In-memory SharedPreferences handles sharing a disk image, plus a manually advanced wall clock. */
final class RequestedFeatureFixture {
    final Map<String,Object> disk = new HashMap<>();
    long now = 1_800_000_000_000L;

    RequestedFeature route() { return new RequestedFeature(preferences(), () -> now); }

    SharedPreferences preferences() {
        return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getString": return disk.containsKey(args[0]) ? (String) disk.get(args[0]) : args[1];
                case "getLong": return disk.containsKey(args[0]) ? (Long) disk.get(args[0]) : args[1];
                case "edit": return editor();
                default: throw new AssertionError(method.getName());
            }
        });
    }

    private SharedPreferences.Editor editor() {
        Map<String,Object> changes = new HashMap<>();
        boolean[] clear = {false};
        return (SharedPreferences.Editor) Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "putString": case "putLong": changes.put((String)args[0], args[1]); return proxy;
                case "clear": clear[0] = true; return proxy;
                case "apply": case "commit":
                    if (clear[0]) disk.clear();
                    disk.putAll(changes);
                    return method.getName().equals("commit") ? Boolean.TRUE : null;
                default: throw new AssertionError(method.getName());
            }
        });
    }
}
