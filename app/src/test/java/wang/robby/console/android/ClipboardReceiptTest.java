package wang.robby.console.android;

import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
import static wang.robby.console.android.ClipboardReceipt.Result.*;

/** No Android account, network or system clipboard. */
public final class ClipboardReceiptTest {
    private static final long DAY = 86_400_000L;
    private static final long START = Instant.parse("2026-12-30T12:00:00Z").toEpochMilli();
    private static final String ID = "a".repeat(32), TEXT = "临时草稿\n 🪁 ";
    private static String time(long offset) { return Instant.ofEpochMilli(START + offset).toString(); }

    private static final class Example {
        final String key = MobileApi.newIdempotencyKey();
        final ClipboardReceipt check;
        final JSONObject response, state, entry, item;
        final String field;

        Example(ClipboardWindow.Intent intent) throws Exception {
            boolean create = intent == null;
            boolean publish = intent == ClipboardWindow.Intent.PUBLISH;
            boolean trash = intent == ClipboardWindow.Intent.TRASH;
            String hash = ClipboardActions.sha256Hex(TEXT);
            String action = create ? "create" : trash ? "trash" : "set-visibility";
            int version = create ? 1 : 6;
            JSONObject source = new JSONObject().put("id",ID).put("createdAt",time(0)).put("expiresAt",time(7 * DAY))
                    .put("isPublic", !publish);
            if (create) {
                check = ClipboardReceipt.create(key,TEXT,7);
            } else {
                JSONObject list = new JSONObject().put("apiVersion","2026-07-01").put("generatedAt",time(0))
                        .put("partial",false).put("stale",false).put("items",new JSONArray().put(source))
                        .put("sourceStatus",new JSONObject().put("available",true).put("stale",false));
                ClipboardWindow.Sample start = new ClipboardWindow.Sample(START,0);
                ClipboardWindow page = new ClipboardWindow(list,start,() -> true,() -> start);
                ClipboardWindow.Version previous = new ClipboardWindow.Version(5,hash);
                ClipboardWindow.Read read = null;
                if (publish) {
                    read = page.begin(page.row(source), () -> {});
                    assertTrue(read.open() && read.review(previous,hash));
                }
                check = ClipboardReceipt.change(key,page.startWrite(page.row(source),intent,read),previous);
            }
            field = trash ? "tombstone" : "item";
            item = new JSONObject(source.toString()).put("ttlDays",7).put("contentHash",hash);
            if (trash) {
                item.remove("isPublic");
                item.put("wasPublic",true).put("previousRevision",5).put("trashRevision",6)
                        .put("trashedAt",time(1_000)).put("restoreUntil",time(7 * DAY));
            } else item.put("isPublic",publish).put("revision",version);
            JSONObject verification = new JSONObject().put("persisted",true).put("readAfterWrite",true)
                    .put("ownerIndex",!trash).put("publicIndex",publish).put("absoluteExpiryPreserved",true);
            if (trash) verification.put("trashIndex",true);
            response = new JSONObject().put("schemaVersion",1).put("action",action)
                    .put("outcome",create ? "created" : trash ? "trashed" : "updated")
                    .put("previousRevision",create ? JSONObject.NULL : 5).put(field,item)
                    .put("receiptExpiresAt",time(DAY + 1_000)).put("verification",verification);
            if (trash) response.put("item",JSONObject.NULL);
            entry = new JSONObject(response.toString()).put("requestFingerprint",ClipboardActions.sha256Hex(key));
            if (!trash) {
                entry.put("expiresAt",entry.remove("receiptExpiresAt"));
                entry.remove("verification");
                entry.remove("schemaVersion");
            }
            state = new JSONObject().put("schemaVersion",1).put("generatedAt",time(5_000))
                    .put("receipts",new JSONArray().put(entry))
                    .put("items",new JSONArray()).put(field+"s",new JSONArray().put(new JSONObject(item.toString())));
        }
    }

    @Test public void everyOperationRequiresOneMatchingReceiptAndTheCorrectCurrentRecord() throws Exception {
        for (ClipboardWindow.Intent operation : new ClipboardWindow.Intent[]{null, ClipboardWindow.Intent.PUBLISH,
                ClipboardWindow.Intent.RETRACT, ClipboardWindow.Intent.TRASH}) {
            Example e = new Example(operation);
            assertEquals(CONFIRMED,e.check.check(e.response,e.state));
            assertEquals(CONFIRMED,e.check.check(null,e.state));
            assertEquals(UNKNOWN,e.check.check(e.response,new JSONObject()));
            assertEquals(UNKNOWN,e.check.check(e.response,null));
            assertEquals(UNKNOWN,e.check.check(null,null));
            e.state.getJSONArray("receipts").put(e.entry);
            assertEquals(UNKNOWN,e.check.check(e.response,e.state));
            e.state.getJSONArray("receipts").remove(1);
            e.entry.put("requestFingerprint",ClipboardActions.sha256Hex(MobileApi.newIdempotencyKey()));
            assertEquals(UNKNOWN,e.check.check(e.response,e.state));
        }
    }

    @Test public void sameVersionDifferentHashAndMismatchedServerAcknowledgementsNeverConfirm() throws Exception {
        Example e = new Example(ClipboardWindow.Intent.PUBLISH);
        for (String key : new String[]{"persisted","readAfterWrite","ownerIndex","publicIndex","absoluteExpiryPreserved"}) {
            JSONObject response = new JSONObject(e.response.toString());
            response.getJSONObject("verification").put(key,false);
            assertEquals(UNKNOWN,e.check.check(response,e.state));
        }
        for (String key : new String[]{"id","createdAt","expiresAt","contentHash","isPublic","revision"}) {
            JSONObject state = new JSONObject(e.state.toString());
            state.getJSONArray("items").getJSONObject(0).put(key,"different");
            assertEquals(UNKNOWN,e.check.check(e.response,state));
        }
        e.state.getJSONArray("items").put(e.item);
        assertEquals(UNKNOWN,e.check.check(e.response,e.state));
    }

    @Test public void publicThenPrivateRequiresVisibleDistinctionFromAnUnconfirmedAttempt() throws Exception {
        Example e = new Example(ClipboardWindow.Intent.PUBLISH);
        JSONObject next = e.state.getJSONArray("items").getJSONObject(0);
        next.put("isPublic",false).put("revision",7);
        assertEquals(CHANGED,e.check.check(e.response,e.state));
        assertEquals(CHANGED,e.check.check(null,e.state));
        e.state.put("items",new JSONArray());
        assertEquals(UNKNOWN,e.check.check(e.response,e.state));
        e.entry.put("expiresAt",time(8*DAY));
        e.state.put("generatedAt",time(7*DAY));
        assertEquals(EXPIRED,e.check.check(null,e.state));
        e.state.put("generatedAt",time(8*DAY));
        assertEquals(UNKNOWN,e.check.check(null,e.state));
    }

    @Test public void trashCannotConfirmOutOfBoundsOrOverlappingRecords() throws Exception {
        Example e = new Example(ClipboardWindow.Intent.TRASH);
        e.state.getJSONArray("tombstones").getJSONObject(0).put("restoreUntil",time(7*DAY+1));
        assertEquals(UNKNOWN,e.check.check(e.response,e.state));
        e.state.put("tombstones",new JSONArray().put(e.item));
        e.state.getJSONArray("items").put(new JSONObject().put("id",ID).put("revision",7));
        assertEquals(UNKNOWN,e.check.check(e.response,e.state));
        e.state.getJSONArray("tombstones").remove(0);
        assertEquals(CHANGED,e.check.check(e.response,e.state));
        e.entry.getJSONObject("verification").put("trashIndex",false);
        assertEquals(UNKNOWN,e.check.check(null,e.state));
    }

    @Test public void missingReplyRechecksWithOneReadAndNoSecondPost() throws Exception {
        Example e = new Example(null);
        AtomicInteger posts = new AtomicInteger(), gets = new AtomicInteger();
        assertEquals(CONFIRMED,e.check.submit(() -> {
            posts.incrementAndGet();
            throw new IOException("reply lost");
        },() -> { gets.incrementAndGet(); return e.state; }));
        assertEquals(1,posts.get());
        assertEquals(1,gets.get());
        assertEquals(UNKNOWN,e.check.submit(() -> { throw new IOException(); },() -> { throw new IOException(); }));
        assertEquals(ACKNOWLEDGED,e.check.submit(() -> e.response,() -> { throw new IOException(); }));
        assertEquals(ACKNOWLEDGED,e.check.submit(() -> e.response,JSONObject::new));
        assertFalse(ACKNOWLEDGED.message("已设为公开").contains("已设为公开"));
        e.response.getJSONObject("item").put("contentHash","b".repeat(64));
        assertEquals(UNKNOWN,e.check.submit(() -> e.response,() -> e.state));
    }

    @Test public void rejectedWriteNeverRetriesOrReadsUnderAnotherAccount() throws Exception {
        Example e = new Example(ClipboardWindow.Intent.RETRACT);
        AtomicInteger writes = new AtomicInteger(), reads = new AtomicInteger();
        for (int status : new int[]{401,403,404,409,429}) {
            assertThrows(MobileApi.ApiError.class, () -> e.check.submit(() -> {
                writes.incrementAndGet();
                throw new MobileApi.ApiError(status,"denied","refused");
            }, () -> { reads.incrementAndGet(); return e.state; }));
        }
        assertEquals(5,writes.get());
        assertEquals(0,reads.get());
    }
}
