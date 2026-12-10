package wang.robby.console.android;

import android.content.SharedPreferences;
import java.util.function.LongSupplier;

/** One local, allowlisted destination, independent of how the user signs in. */
final class RequestedFeature {
    static final String PREFS = "god-requested-feature";
    static final long MAX_AGE = 10 * 60_000L;
    private final SharedPreferences prefs;
    private final LongSupplier clock;

    RequestedFeature(SharedPreferences prefs, LongSupplier clock) {
        this.prefs = prefs;
        this.clock = clock;
    }

    String request(String id, boolean loggedIn) {
        if (!allowed(id)) return null;
        if (loggedIn) { clear(); return id; }
        prefs.edit().putString("feature", id).putLong("createdAt", clock.getAsLong()).apply();
        return null;
    }

    /** Consume before opening, so later auth notifications or Activity recreation cannot replay it. */
    String take(boolean loggedIn) {
        String id;
        long createdAt;
        try {
            id = prefs.getString("feature", null);
            createdAt = prefs.getLong("createdAt", -1);
        } catch (ClassCastException invalid) { clear(); return null; }
        long now = clock.getAsLong();
        if (!allowed(id) || createdAt < 0 || createdAt > now || now - createdAt > MAX_AGE) {
            clear(); return null;
        }
        if (!loggedIn) return null;
        clear();
        return id;
    }

    void clear() { prefs.edit().clear().apply(); }

    private static boolean allowed(String id) {
        return id != null && !"overview".equals(id) && FeatureCatalog.find(id) != null;
    }
}
