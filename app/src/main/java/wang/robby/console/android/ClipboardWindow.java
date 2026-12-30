package wang.robby.console.android;

import android.os.SystemClock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * In-memory authority for one metadata response. Never stores the text.
 * Changes happen on the UI thread. The worker rechecks the same handles before transport.
 */
final class ClipboardWindow {
    record Sample(long wall, long elapsed) {
        static Sample now() { return new Sample(System.currentTimeMillis(), SystemClock.elapsedRealtime()); }
    }

    static long instant(Object raw) {
        if (!(raw instanceof String value) || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-5][0-9](?:\\.[0-9]{1,9})?Z")) return -1;
        try { return Instant.parse(value).toEpochMilli(); }
        catch (DateTimeParseException badDate) { return -1; }
    }

    record Row(String id, String created, String expires, boolean isPublic, long end) {
        static Row parse(JSONObject item) {
            if (item == null || !(item.opt("id") instanceof String id) || !ClipboardReveal.validId(id)
                    || !(item.opt("isPublic") instanceof Boolean visible)) return null;
            long start = instant(item.opt("createdAt")), end = instant(item.opt("expiresAt"));
            if (start < 0 || end <= start) return null;
            return new Row(id, item.optString("createdAt"), item.optString("expiresAt"), visible, end);
        }

        String verifiedText(JSONObject response) {
            JSONObject item = response == null ? null : response.optJSONObject("item");
            if (item == null || !"2026-07-01".equals(response.opt("apiVersion"))
                    || item.length() != 5 || !equals(parse(item))) throw changed();
            return ClipboardReveal.content(response, id);
        }

        Version version(JSONObject payload) {
            JSONArray list = payload == null ? null : payload.optJSONArray("items");
            Version result = null;
            if (list == null || !Integer.valueOf(1).equals(payload.opt("schemaVersion"))) throw changed();
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item == null || !id.equals(item.opt("id"))) continue;
                if (result != null || !equals(parse(item)) || !(item.opt("revision") instanceof Integer rev)
                        || rev < 1 || !(item.opt("contentHash") instanceof String hash)
                        || !ClipboardActions.validHash(hash)) throw changed();
                result = new Version(rev, hash);
            }
            if (result == null) throw changed();
            return result;
        }
    }

    record Version(int revision, String hash) {}
    enum Intent { PUBLISH, RETRACT, TRASH }

    private final Sample requested;
    private final long baseline;
    private final Supplier<Sample> time;
    private final BooleanSupplier onPage;
    private final Map<String, Row> rows = new HashMap<>();
    private volatile boolean closed;
    private volatile Read current;
    private volatile Write writing;
    private Runnable clearDraft;

    void trackDraft(Runnable clear) {
        if (closed) { clear.run(); return; }
        if (clearDraft != null) clearDraft.run();
        clearDraft = clear;
    }

    void releaseDraft(Runnable clear) {
        if (clearDraft == clear) clearDraft = null;
    }

    ClipboardWindow(JSONObject data, Sample requested, BooleanSupplier onPage) {
        this(data, requested, onPage, Sample::now);
    }

    ClipboardWindow(JSONObject data, Sample requested, BooleanSupplier onPage, Supplier<Sample> time) {
        this.requested = requested;
        this.onPage = onPage;
        this.time = time;
        long server = data == null ? -1 : instant(data.opt("generatedAt"));
        baseline = Math.max(server, requested.wall);
        JSONObject source = data == null ? null : data.optJSONObject("sourceStatus");
        JSONArray items = data == null ? null : data.optJSONArray("items");
        if (server < 0 || source == null || items == null || items.length() > 50
                || !"2026-07-01".equals(data.opt("apiVersion"))
                || !Boolean.TRUE.equals(source.opt("available")) || !Boolean.FALSE.equals(source.opt("stale"))
                || !(data.opt("partial") instanceof Boolean) || !Boolean.FALSE.equals(data.opt("stale"))) return;
        for (int i = 0; i < items.length(); i++) {
            Row row = Row.parse(items.optJSONObject(i));
            if (row == null || instant(row.created) > server || rows.put(row.id, row) != null) {
                rows.clear();
                return;
            }
        }
    }

    Row row(JSONObject item) {
        Row candidate = Row.parse(item);
        if (candidate == null) return null;
        Row actual = rows.get(candidate.id);
        return candidate.equals(actual) ? actual : null;
    }

    /** Charge the request's transit time even if the device date is changed while the page is visible. */
    long remaining(Row row) { return remaining(row, time.get()); }
    private long remaining(Row row, Sample now) {
        if (closed || row == null || rows.get(row.id) != row || now.elapsed < requested.elapsed) return 0;
        return Math.max(0, Math.min(row.end - now.wall, row.end - baseline - (now.elapsed - requested.elapsed)));
    }

    boolean available(Row row) { return onPage.getAsBoolean() && remaining(row) > 0 && writing == null; }

    Read begin(Row row, Runnable mask) {
        if (!available(row)) return null;
        hide();
        current = new Read(row, mask);
        return current;
    }

    void hide() {
        Read old = current;
        current = null;
        if (old != null) old.mask.run();
    }

    void pause() {
        writing = null;
        hide();
    }

    void close() {
        closed = true;
        pause();
        if (clearDraft != null) clearDraft.run();
        clearDraft = null;
    }

    final class Read {
        final Row row;
        private final Runnable mask;
        private volatile long opened = -1;
        private volatile Version reviewed;

        private Read(Row row, Runnable mask) { this.row = row; this.mask = mask; }
        boolean current() { return current == this; }
        void dismiss() { if (current()) hide(); }

        long left() {
            if (!current() || !onPage.getAsBoolean()) return 0;
            Sample now = time.get();
            long source = remaining(row, now);
            if (opened < 0) return source;
            if (now.elapsed < opened) return 0;
            return Math.max(0, Math.min(source, ClipboardReveal.LIFETIME_MS - (now.elapsed - opened)));
        }

        boolean allow() { return left() > 0; }
        boolean open() {
            if (opened >= 0 || !allow()) return false;
            opened = time.get().elapsed;
            return allow();
        }

        boolean showing() { return opened >= 0 && allow(); }
        boolean review(Version version, String displayedHash) {
            if (!showing() || row.isPublic || reviewed != null || version == null || version.revision < 1
                    || !ClipboardActions.validHash(displayedHash) || !displayedHash.equals(version.hash)) return false;
            reviewed = version;
            return true;
        }
    }

    Write startWrite(Row row, Intent intent, Read proof) {
        if (!available(row) || intent == null) return null;
        if (intent == Intent.PUBLISH && (row.isPublic || proof == null || proof != current
                || proof.row != row || proof.reviewed == null || !proof.showing())) return null;
        if (intent == Intent.RETRACT && !row.isPublic) return null;
        writing = new Write(row, intent, intent == Intent.PUBLISH ? proof : null);
        hide();
        return writing;
    }

    /** The confirmed revision and original display deadline survive the UI masking, never its text. */
    final class Write {
        final Row row;
        final Intent intent;
        private final Version reviewed;
        private final long opened;

        private Write(Row row, Intent intent, Read proof) {
            this.row = row;
            this.intent = intent;
            reviewed = proof == null ? null : proof.reviewed;
            opened = proof == null ? -1 : proof.opened;
        }

        boolean allow() {
            Sample now = time.get();
            return currentWrite() && remaining(row, now) > 0 &&
                    (opened < 0 || (now.elapsed >= opened && now.elapsed - opened < ClipboardReveal.LIFETIME_MS));
        }

        boolean currentWrite() { return writing == this && !closed && onPage.getAsBoolean(); }
        void finish() { if (writing == this) writing = null; }

        JSONObject body(Version actual) {
            if (!allow() || actual == null || (intent == Intent.PUBLISH && !actual.equals(reviewed))) throw changed();
            return intent == Intent.TRASH
                    ? ClipboardActions.trashBody(row.id, actual.revision, actual.hash, row.isPublic)
                    : ClipboardActions.visibilityBody(row.id, actual.revision, actual.hash, intent == Intent.PUBLISH);
        }
    }

    static IllegalArgumentException changed() {
        return new IllegalArgumentException("条目已到期或发生变化，请刷新后重新核对");
    }
}
