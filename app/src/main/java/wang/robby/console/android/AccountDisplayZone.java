package wang.robby.console.android;

import org.json.JSONObject;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Session-local owner preference. A missing field from an older gateway is not an explicit device choice. */
final class AccountDisplayZone {
    private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList("browser","UTC","Asia/Singapore","Asia/Shanghai","Asia/Tokyo","America/Los_Angeles","America/New_York","Europe/London","Pacific/Auckland"));
    private static final long FRESH_MS = 60_000;
    private String choice = "browser";
    private long session, sequence, pending, checkedAt = -1, accepted = -1;

    static String hint(JSONObject json) {
        if (json == null || !json.has("timeZone")) return null;
        if (json.isNull("timeZone")) return "browser";
        Object value = json.opt("timeZone");
        return value instanceof String && ALLOWED.contains(value) ? (String)value : null;
    }
    static String reply(JSONObject json) {
        return json != null && Integer.valueOf(1).equals(json.opt("schemaVersion")) ? hint(json) : null;
    }
    ZoneId zone() { return "browser".equals(choice) ? ZoneId.systemDefault() : ZoneId.of(choice); }
    long session() { return session; }
    long mark() { return ++sequence; }
    long begin(long now, boolean force) {
        if (pending != 0 || (!force && checkedAt >= 0 && now - checkedAt < FRESH_MS)) return 0;
        checkedAt = now; pending = mark(); return pending;
    }
    boolean accept(long epoch, long order, String value, long now) {
        if (epoch != session || !ALLOWED.contains(value) || order < accepted) return false;
        accepted = order; checkedAt = now;
        boolean changed = !value.equals(choice); choice = value; return changed;
    }
    boolean finish(long epoch, long order, String value, long now) {
        if (order != pending || epoch != session) return false;
        pending = 0; return accept(epoch, order, value, now);
    }
    void reset() { session++; pending = 0; accepted = -1; checkedAt = -1; choice = "browser"; }
}
