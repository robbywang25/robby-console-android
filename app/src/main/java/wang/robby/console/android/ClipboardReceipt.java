package wang.robby.console.android;

import org.json.JSONArray;
import org.json.JSONObject;

/** Validate a single acknowledgement against the matching receipt and a fresh, same-account read.
 * Neither the expected result nor its status holds the body or a reusable request key.
 */
final class ClipboardReceipt {
    enum Result {
        CONFIRMED, CHANGED, EXPIRED, ACKNOWLEDGED, UNKNOWN;

        String message(String success) {
            return switch (this) {
                case CONFIRMED -> success;
                case CHANGED -> "上次操作已生效，记录随后又有变化。请查看最新状态。";
                case EXPIRED -> "上次操作已生效，记录随后已到期。";
                case ACKNOWLEDGED -> "已收到成功回复，当前状态还未核实。请刷新查看。";
                case UNKNOWN -> "未能确认结果，可能已经提交。请先刷新核对，避免重复操作。";
            };
        }
    }

    interface Call { JSONObject run() throws Exception; }

    Result submit(Call post, Call fetchState) throws Exception {
        JSONObject response = null;
        try {
            response = post.run();
        } catch (MobileApi.ApiError rejected) {
            if (rejected.status >= 400 && rejected.status < 500) throw rejected;
        } catch (java.io.IOException | org.json.JSONException uncertain) {
            // The server might already have committed. Only a read is safe.
        }
        JSONObject state;
        try {
            state = fetchState.run();
        } catch (Exception unavailable) {
            state = null;
        }
        Result found = check(response, state);
        if (found != Result.UNKNOWN || response == null) return found;
        if (verified(response) && matchesAction(response) &&
                ClipboardWindow.instant(response.opt("receiptExpiresAt")) > 0 &&
                matchesItem(response.optJSONObject(trash ? "tombstone" : "item"))) return Result.ACKNOWLEDGED;
        return Result.UNKNOWN;
    }

    private final ClipboardWindow.Row source;
    private final String fingerprint, hash, action, outcome;
    private final boolean trash, targetPublic;
    private final int previous, ttl;

    static ClipboardReceipt create(String key, String text, int days) {
        return new ClipboardReceipt(key, null, null, 0, ClipboardActions.sha256Hex(text), days);
    }

    static ClipboardReceipt change(String key, ClipboardWindow.Write write, ClipboardWindow.Version version) {
        return new ClipboardReceipt(key, write.row, write.intent, version.revision(), version.hash(), 0);
    }

    private ClipboardReceipt(String key, ClipboardWindow.Row row, ClipboardWindow.Intent intent,
                             int previous, String hash, int ttl) {
        source = row;
        fingerprint = ClipboardActions.sha256Hex(key);
        trash = intent == ClipboardWindow.Intent.TRASH;
        targetPublic = intent == ClipboardWindow.Intent.PUBLISH;
        action = row == null ? "create" : trash ? "trash" : "set-visibility";
        outcome = row == null ? "created" : trash ? "trashed" : "updated";
        this.previous = previous;
        this.hash = hash;
        this.ttl = ttl;
    }

    String stateRoute() {
        return trash ? AccountCenter.CLIPBOARD_TRASH_STATE : AccountCenter.CLIPBOARD_MUTATION_STATE;
    }

    private static boolean schema(JSONObject value) {
        return value != null && Integer.valueOf(1).equals(value.opt("schemaVersion"));
    }

    private static boolean flag(JSONObject value, String key, boolean expected) {
        return Boolean.valueOf(expected).equals(value.opt(key));
    }

    private boolean verified(JSONObject response) {
        JSONObject v = response.optJSONObject("verification");
        return schema(response) && v != null && flag(v, "persisted", true) &&
                flag(v, "readAfterWrite", true) && flag(v, "absoluteExpiryPreserved", true) &&
                flag(v, "publicIndex", targetPublic) && flag(v, "ownerIndex", !trash) &&
                (!trash || flag(v, "trashIndex", true));
    }

    private boolean matchesAction(JSONObject record) {
        return action.equals(record.opt("action")) && outcome.equals(record.opt("outcome")) &&
                (source == null ? record.opt("previousRevision") == JSONObject.NULL :
                        Integer.valueOf(previous).equals(record.opt("previousRevision")));
    }

    private boolean matchesItem(JSONObject item) {
        if (item == null || !hash.equals(item.opt("contentHash")) ||
                !Integer.valueOf(previous + 1).equals(item.opt(trash ? "trashRevision" : "revision"))) return false;
        if (source == null) {
            ClipboardWindow.Row created = ClipboardWindow.Row.parse(item);
            return created != null && !created.isPublic() && Integer.valueOf(ttl).equals(item.opt("ttlDays"))
                    && created.end() - ClipboardWindow.instant(created.created()) == ttl * 86_400_000L;
        }
        if (!source.id().equals(item.opt("id")) || !source.created().equals(item.opt("createdAt")) ||
                !source.expires().equals(item.opt("expiresAt"))) return false;
        if (!trash) return flag(item, "isPublic", targetPublic);
        long removed = ClipboardWindow.instant(item.opt("trashedAt"));
        long until = ClipboardWindow.instant(item.opt("restoreUntil"));
        return flag(item, "wasPublic", source.isPublic()) && Integer.valueOf(previous).equals(item.opt("previousRevision"))
                && removed >= ClipboardWindow.instant(source.created()) && until > removed &&
                until == Math.min(source.end(), removed + 7L * 86_400_000);
    }

    private JSONObject matchingReceipt(JSONObject state) {
        JSONArray receipts = state.optJSONArray("receipts");
        if (receipts == null) return null;
        JSONObject match = null;
        for (int i = 0; i < receipts.length(); i++) {
            JSONObject entry = receipts.optJSONObject(i);
            if (entry == null || !fingerprint.equals(entry.opt("requestFingerprint"))) continue;
            if (match != null || !matchesAction(entry) || (trash && !verified(entry))) return null;
            match = entry;
        }
        return match;
    }

    private boolean sameItem(JSONObject a, JSONObject b) {
        if (!matchesItem(b)) return false;
        for (String key : new String[]{"id", "createdAt", "expiresAt", "ttlDays"}) {
            if (a.opt(key) == null || !a.opt(key).equals(b.opt(key))) return false;
        }
        return !trash || (a.opt("trashedAt").equals(b.opt("trashedAt")) &&
                a.opt("restoreUntil").equals(b.opt("restoreUntil")));
    }

    /** A lost reply can be recovered by reading the receipt, never by automatically resending. */
    Result check(JSONObject response, JSONObject state) {
        if (!schema(state)) return Result.UNKNOWN;
        long generated = ClipboardWindow.instant(state.opt("generatedAt"));
        JSONObject receipt = matchingReceipt(state);
        if (receipt == null || generated < 0) return Result.UNKNOWN;
        String field = trash ? "tombstone" : "item";
        JSONObject expected = receipt.optJSONObject(field);
        Object expiry = receipt.opt(trash ? "receiptExpiresAt" : "expiresAt");
        if (!matchesItem(expected) || ClipboardWindow.instant(expiry) <= generated ||
                ClipboardWindow.instant(expected.opt(trash ? "trashedAt" : "createdAt")) > generated) return Result.UNKNOWN;
        if (response != null && (!matchesAction(response) || !verified(response) ||
                !expiry.equals(response.opt("receiptExpiresAt")) ||
                !sameItem(expected, response.optJSONObject(field)))) return Result.UNKNOWN;

        JSONArray current = state.optJSONArray(trash ? "tombstones" : "items");
        if (current == null) return Result.UNKNOWN;
        JSONObject match = null;
        String id = expected.optString("id");
        for (int i = 0; i < current.length(); i++) {
            JSONObject candidate = current.optJSONObject(i);
            if (candidate == null || !id.equals(candidate.opt("id"))) continue;
            if (match != null) return Result.UNKNOWN;
            match = candidate;
        }
        if (trash) {
            JSONArray live = state.optJSONArray("items");
            if (live == null) return Result.UNKNOWN;
            for (int i = 0; i < live.length(); i++) {
                JSONObject item = live.optJSONObject(i);
                if (item != null && id.equals(item.opt("id"))) {
                    if (match != null) return Result.UNKNOWN;
                    return item.opt("revision") instanceof Integer revision && revision > previous + 1
                            ? Result.CHANGED : Result.UNKNOWN;
                }
            }
        }
        if (match == null) {
            if (generated >= ClipboardWindow.instant(expected.opt("expiresAt"))) return Result.EXPIRED;
            return Result.UNKNOWN;
        }
        if (match.opt(trash ? "trashRevision" : "revision") instanceof Integer revision
                && revision > previous + 1 && expected.opt("createdAt").equals(match.opt("createdAt"))) return Result.CHANGED;
        if (generated >= ClipboardWindow.instant(expected.opt(trash ? "restoreUntil" : "expiresAt"))) return Result.UNKNOWN;
        return sameItem(expected, match) ? Result.CONFIRMED : Result.UNKNOWN;
    }
}
