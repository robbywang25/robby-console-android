package wang.robby.console.android;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ClipboardWindowTest {
    private static final String A = "a".repeat(32), B = "b".repeat(32), TEXT = "手写草稿\n  🪁 ";
    private static final String HASH = ClipboardActions.sha256Hex(TEXT);
    private static final long BASE = Instant.parse("2026-12-30T12:00:00Z").toEpochMilli();
    private static String date(long ms) { return Instant.ofEpochMilli(BASE + ms).toString(); }

    private static JSONObject item(String id, boolean visible, long ms) throws Exception {
        return new JSONObject().put("id", id).put("isPublic", visible)
                .put("createdAt", date(-60_000)).put("expiresAt", date(ms));
    }
    private static JSONObject listing(JSONObject... items) throws Exception {
        return new JSONObject().put("apiVersion", "2026-07-01").put("generatedAt", date(0))
                .put("partial", false).put("stale", false).put("items", new JSONArray(items))
                .put("sourceStatus", new JSONObject().put("available", true).put("stale", false));
    }
    private static JSONObject state(JSONObject... items) throws Exception {
        return new JSONObject().put("schemaVersion", 1).put("generatedAt", date(0)).put("items", new JSONArray(items));
    }
    private static JSONObject reply(JSONObject item) throws Exception {
        return new JSONObject().put("apiVersion", "2026-07-01").put("item", item.put("content", TEXT));
    }

    private static final class Fixture {
        final JSONObject first;
        final JSONObject second = item(B, true, 900_000);
        final AtomicInteger masks = new AtomicInteger();
        final ClipboardWindow page;
        final ClipboardWindow.Row a, b;
        long elapsed, skew;
        boolean active = true;
        Fixture(long ttl, long offset) throws Exception {
            first = item(A, false, ttl);
            skew = offset;
            page = new ClipboardWindow(listing(first, second), now(), () -> active, this::now);
            a = page.row(first);
            b = page.row(second);
        }
        ClipboardWindow.Sample now() { return new ClipboardWindow.Sample(BASE + skew + elapsed, 1_000 + elapsed); }
        ClipboardWindow.Read begin() { return page.begin(a, masks::incrementAndGet); }
    }

    @Test public void transitAndClockRollbackConsumeSourceLifetime() throws Exception {
        for (long offset : new long[]{0, -120_000, -86_400_000}) {
            Fixture f = new Fixture(3_000, offset);
            f.elapsed = 1_950;
            ClipboardWindow.Read read = f.begin();
            assertTrue(read.open());
            assertEquals(1_050, read.left());
            f.skew -= 1_000_000;
            f.elapsed = 2_999;
            assertTrue(read.showing());
            f.elapsed++;
            assertFalse(read.showing());
            assertFalse(read.review(new ClipboardWindow.Version(1, HASH), HASH));
            assertNull(f.begin());
        }
    }

    @Test public void aheadClockRollbackCannotReviveShortItem() throws Exception {
        Fixture f = new Fixture(121_000, 120_000);
        assertEquals(1_000, f.page.remaining(f.a));
        f.skew = 0;
        f.elapsed = 1_001;
        assertNull(f.begin());
        f.elapsed = -1;
        assertNull(f.begin());
    }

    @Test public void elapsedDuringRevealDoesNotResetTheSource() throws Exception {
        Fixture f = new Fixture(800, 0);
        ClipboardWindow.Read read = f.begin();
        f.elapsed = 800;
        assertFalse(read.open());
        assertFalse(read.showing());
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.TRASH, null));
    }

    @Test public void onlyOneBodyAndNoLateCallbacksAcrossNewRequestPageOrAccount() throws Exception {
        Fixture f = new Fixture(800_000, 0);
        ClipboardWindow.Read old = f.begin(), replacement = f.begin();
        old.dismiss();
        assertFalse(old.open());
        assertTrue(replacement.open());
        assertFalse(replacement.open());
        assertEquals(1, f.masks.get());
        ClipboardWindow.Read next = f.page.begin(f.b, f.masks::incrementAndGet);
        assertFalse(replacement.showing());
        assertTrue(next.open());
        assertEquals(2, f.masks.get());
        f.page.pause();
        assertFalse(next.showing());
        assertEquals(3, f.masks.get());
        ClipboardWindow.Read pending = f.begin();
        f.active = false;
        assertFalse(pending.open());
        f.page.close();
        f.active = true;
        assertFalse(pending.open());
        assertNull(f.begin());
        assertEquals(4, f.masks.get());
    }

    @Test public void displayEndsAtSixtySecondsEvenWhenRecheckedOrCopied() throws Exception {
        Fixture f = new Fixture(800_000, 0);
        ClipboardWindow.Read read = f.begin();
        f.elapsed = 65_000;
        assertTrue(read.open());
        f.elapsed += 59_999;
        assertEquals(1, read.left());
        assertTrue(read.showing());
        assertTrue(read.review(new ClipboardWindow.Version(1, HASH), HASH));
        f.elapsed++;
        assertFalse(read.showing());
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.PUBLISH, read));
    }

    @Test public void snapshotRejectsMalformedSourcesDuplicatesAndCrossSnapshotRows() throws Exception {
        Fixture f = new Fixture(200_000, 0);
        JSONObject[] broken = {
                listing(f.first).put("partial", 1), listing(f.first).put("stale", "false"),
                listing(f.first).put("generatedAt", date(-120_000)), listing(f.first).put("sourceStatus", JSONObject.NULL),
                listing(f.first).put("apiVersion", "new"), listing(f.first, f.first),
                listing(f.first, item(B, false, 3000).put("expiresAt", "9999-97-27T13:03:23Z")),
                listing(f.first, item(B, false, 3000).put("isPublic", "false")),
        };
        for (JSONObject data : broken) assertNull(new ClipboardWindow(data, f.now(), () -> true, f::now).row(f.first));
        assertNull(f.page.row(item(A, true, 200_000)));
        assertNull(f.page.begin(new Fixture(200_000, 0).a, () -> {}));
    }

    @Test public void exactReplyMetadataAndBoundedVerbatimBodyAreMandatory() throws Exception {
        Fixture f = new Fixture(200_000, 0);
        assertEquals(TEXT, f.a.verifiedText(reply(new JSONObject(f.first.toString()))));
        for (JSONObject response : new JSONObject[]{
                reply(item(B, false, 200_000)), reply(item(A, false, 200_001)), reply(item(A, true, 200_000)),
                reply(item(A, false, 200_000).put("createdAt", date(-59_999))),
                reply(item(A, false, 200_000).put("isPublic", 0)),
                reply(item(A, false, 200_000)).put("apiVersion", "old"),
                reply(item(A, false, 200_000).put("extra", true))
        }) assertThrows(IllegalArgumentException.class, () -> f.a.verifiedText(response));
        for (String wrong : new String[]{"字".repeat(90_000), "\uD800"}) {
            JSONObject response = reply(item(A, false, 200_000));
            response.getJSONObject("item").put("content", wrong);
            assertThrows(IllegalArgumentException.class, () -> f.a.verifiedText(response));
        }
    }

    @Test public void publicationRequiresExplicitReadSameRowAndMatchingHash() throws Exception {
        Fixture f = new Fixture(200_000, 0);
        ClipboardWindow.Read r = f.begin();
        ClipboardWindow.Version version = new ClipboardWindow.Version(3, HASH);
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.PUBLISH, null));
        assertFalse(r.review(version, HASH));
        assertTrue(r.open());
        assertFalse(r.review(version, ClipboardActions.sha256Hex(TEXT.trim())));
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.PUBLISH, r));
        assertTrue(r.review(version, HASH));
        assertFalse(r.review(new ClipboardWindow.Version(4, HASH), HASH));
        assertNull(f.page.startWrite(f.b, ClipboardWindow.Intent.PUBLISH, r));
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.RETRACT, null));
        f.page.hide();
        assertNull(f.page.startWrite(f.a, ClipboardWindow.Intent.PUBLISH, r));
    }

    @Test public void publicationRefusesNewerVersionEvenForTheSameText() throws Exception {
        Fixture f = new Fixture(120_000, 0);
        ClipboardWindow.Read read = f.begin();
        assertTrue(read.open());
        ClipboardWindow.Version matched = f.a.version(state(item(A, false, 120_000).put("revision", 3).put("contentHash", HASH)));
        assertTrue(read.review(matched, HASH));
        ClipboardWindow.Write write = f.page.startWrite(f.a, ClipboardWindow.Intent.PUBLISH, read);
        assertEquals(1, f.masks.get());
        assertFalse(read.showing());
        assertNull(f.begin());
        assertNull(f.page.startWrite(f.b, ClipboardWindow.Intent.TRASH, null));
        assertThrows(IllegalArgumentException.class, () -> write.body(new ClipboardWindow.Version(4, HASH)));
        assertThrows(IllegalArgumentException.class, () -> write.body(new ClipboardWindow.Version(3, "c".repeat(64))));
        assertEquals(3, write.body(matched).getInt("expectedRevision"));
        assertEquals(HASH, write.body(matched).getString("expectedContentHash"));
        assertTrue(write.body(matched).getBoolean("isPublic"));
        assertFalse(write.body(matched).has("content"));
        f.elapsed = 60_000;
        assertFalse(write.allow());
        assertThrows(IllegalArgumentException.class, () -> write.body(matched));
    }

    @Test public void invalidOrAmbiguousWriteStateCannotBeConfirmed() throws Exception {
        Fixture f = new Fixture(120_000, 0);
        JSONObject valid = item(A, false, 120_000).put("revision", 2).put("contentHash", HASH);
        for (JSONObject response : new JSONObject[]{
                state(valid, valid), state(), state(valid).put("schemaVersion", "1"),
                state(new JSONObject(valid.toString()).put("isPublic", true)),
                state(new JSONObject(valid.toString()).put("createdAt", date(-1_000))),
                state(new JSONObject(valid.toString()).put("revision", 2.2)),
                state(new JSONObject(valid.toString()).put("contentHash", 3)),
                state(new JSONObject(valid.toString()).put("revision", 4_294_967_297L))
        }) assertThrows(IllegalArgumentException.class, () -> f.a.version(response));
    }

    @Test public void retractAndTrashRemainAvailableWithoutReadingBodyButExpireOnSwitch() throws Exception {
        Fixture f = new Fixture(8_000, 0);
        ClipboardWindow.Version current = new ClipboardWindow.Version(9, HASH);
        ClipboardWindow.Write retract = f.page.startWrite(f.b, ClipboardWindow.Intent.RETRACT, null);
        assertFalse(retract.body(current).getBoolean("isPublic"));
        retract.finish();
        assertFalse(retract.allow());
        ClipboardWindow.Read read = f.begin();
        assertTrue(read.open());
        ClipboardWindow.Write trash = f.page.startWrite(f.a, ClipboardWindow.Intent.TRASH, null);
        assertFalse(read.showing());
        assertFalse(trash.body(current).getBoolean("expectedIsPublic"));
        f.page.pause();
        assertFalse(trash.allow());
        assertThrows(IllegalArgumentException.class, () -> trash.body(current));
        ClipboardWindow.Write another = f.page.startWrite(f.b, ClipboardWindow.Intent.TRASH, null);
        trash.finish();
        assertTrue(another.body(current).getBoolean("expectedIsPublic"));
        f.page.close();
        assertFalse(another.allow());
    }

    @Test public void partialListStillAllowsValidatedItemsNeverOmittedRows() throws Exception {
        Fixture f = new Fixture(3_000, 0);
        JSONObject data = listing(f.first).put("partial", true);
        ClipboardWindow window = new ClipboardWindow(data, f.now(), () -> true, f::now);
        assertNotNull(window.row(f.first));
        assertNull(window.row(f.second));
        assertTrue(window.begin(window.row(f.first), () -> {}).open());
    }

    @Test public void matchServerCharacterAndByteCeilingsPreservingUnicodeAndSpaces() throws Exception {
        for (String text : new String[]{"a".repeat(200_000), "🎈".repeat(65_536), " 字 \n\t"}) {
            assertEquals(text, ClipboardActions.createBody(text, 7).getString("content"));
        }
        for (String text : new String[]{"a".repeat(200_001), "🎈".repeat(65_536) + "a", "\uD800", "\u3000\u00a0\ufeff"}) {
            assertThrows(IllegalArgumentException.class, () -> ClipboardActions.createBody(text, 7));
        }
    }

    @Test public void maximumControlCharacterBodySurvivesEscapingOnOnlyTheRevealRoute() throws Exception {
        String text = "x" + "\u0001".repeat(199_999);
        JSONObject request = ClipboardActions.createBody(text, 7);
        assertEquals(text, request.getString("content"));
        JSONObject response = reply(item(A, false, 200_000));
        response.getJSONObject("item").put("content", text);
        int bytes = response.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        assertTrue(bytes > 1_048_576);
        assertTrue(bytes <= MobileApi.responseLimit(200, ClipboardReveal.route(A)));
        assertEquals(16_384, MobileApi.responseLimit(403, ClipboardReveal.route(A)));
        assertEquals(524_288, MobileApi.responseLimit(200, "clipboard"));
        assertEquals(1_048_576, MobileApi.responseLimit(200, "engineering"));
        assertEquals(text, new Fixture(200_000, 0).a.verifiedText(response));
    }

    @Test public void closedRequestIsStoppedBeforeAccessingAnAccountOrSubmitting() throws Exception {
        MobileApi api = new MobileApi(null);
        assertThrows(java.io.IOException.class, () -> api.get(ClipboardReveal.route(A), () -> false));
        assertThrows(java.io.IOException.class, () ->
                api.post(ClipboardActions.visibilityRoute(A), new JSONObject(), MobileApi.newIdempotencyKey(), () -> false));
    }

    @Test public void draftLifetimeIsBoundToTheOriginalWindowAndCannotClearNextDraft() throws Exception {
        Fixture f = new Fixture(500_000,0);
        AtomicInteger first = new AtomicInteger(), second = new AtomicInteger();
        Runnable old = first::incrementAndGet;
        f.page.trackDraft(old);
        f.page.trackDraft(second::incrementAndGet);
        f.page.releaseDraft(old);
        assertEquals(1,first.get());
        assertEquals(0,second.get());
        f.page.close();
        f.page.close();
        assertEquals(1,second.get());
        f.page.trackDraft(first::incrementAndGet);
        assertEquals(2,first.get());
    }
}
