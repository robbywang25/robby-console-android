package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.junit.Test;

public final class ClipboardActionsTest {
    @Test public void createKeepsDialogOpenUntilSuccessAndIgnoresDuplicateSubmit() {
        CreateFixture f = new CreateFixture();
        f.draft.submit("保留草稿", 7);
        assertEquals(0, f.closed);
        assertTrue(f.busy);
        f.draft.submit("保留草稿", 7);
        assertEquals(1, f.keys.size());
        f.done.run();
        assertFalse(f.busy);
        assertEquals(1, f.closed);
    }

    @Test public void failedCreateKeepsDialogAndReusesKeyForIdenticalRetry() {
        CreateFixture f = new CreateFixture();
        f.draft.submit("草稿\n原样保留 ", 30);
        String firstKey = f.keys.get(0);
        f.error.accept("响应丢失");
        assertEquals("响应丢失", f.message);
        assertFalse(f.busy);
        assertEquals(0, f.closed);
        f.draft.submit("草稿\n原样保留 ", 30);
        assertEquals(firstKey, f.keys.get(1));
        assertEquals("草稿\n原样保留 ", f.contents.get(1));
    }

    @Test public void retryReusesKeyOnlyWhileContentAndExpiryMatch() {
        CreateFixture f = new CreateFixture();
        f.draft.submit("hello", 7);
        f.error.accept("响应丢失");
        f.draft.submit("hello", 7);
        assertEquals(f.keys.get(0), f.keys.get(1));
        f.error.accept("响应丢失");
        f.draft.submit("hello ", 7);
        assertNotEquals(f.keys.get(1), f.keys.get(2));
        f.error.accept("响应丢失");
        f.draft.submit("hello ", 30);
        assertNotEquals(f.keys.get(2), f.keys.get(3));
        f.error.accept("响应丢失");
        f.draft.submit("hello", 7);
        assertNotEquals(f.keys.get(0), f.keys.get(4));
        for (String key : f.keys) {
            assertTrue(key.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"));
        }
    }

    @Test public void newDialogUsesFreshKeyAndInvalidInputDoesNotSend() {
        CreateFixture first = new CreateFixture();
        first.draft.submit("hello", 7);
        CreateFixture next = new CreateFixture();
        next.draft.submit(" ", 7);
        assertEquals("请输入剪贴内容", next.message);
        assertEquals(0, next.keys.size());
        assertFalse(next.busy);
        next.draft.submit("hello", 7);
        assertNotEquals(first.keys.get(0), next.keys.get(0));
    }

    private static final class CreateFixture implements ClipboardActions.CreateSender {
        final List<String> keys = new ArrayList<>();
        final List<String> contents = new ArrayList<>();
        int closed;
        boolean busy;
        String message;
        Runnable done;
        Consumer<String> error;
        final ClipboardActions.CreateDraft draft = new ClipboardActions.CreateDraft(
            this, () -> closed++, message -> this.message = message, busy -> this.busy = busy);

        @Override public void clipboardCreate(String content, int ttlDays, String key, Runnable done, Consumer<String> error) {
            keys.add(key);
            contents.add(content);
            this.done = done;
            this.error = error;
        }
    }

    @Test public void createPublishAndTrashPayloadsMatchSotConfirmations() throws Exception {
        String text = "hello clipboard";
        String expectedHash = ClipboardActions.sha256Hex(text);
        JSONObject create = ClipboardActions.createBody(text, 7);
        assertEquals(1, create.getInt("schemaVersion"));
        assertEquals(7, create.getInt("ttlDays"));
        assertEquals("create-private:7:" + expectedHash, create.getString("confirmation"));

        String id = "0123456789abcdef0123456789abcdef";
        JSONObject pub = ClipboardActions.visibilityBody(id, 3, expectedHash, true);
        assertEquals("publish:" + id + ":3:" + expectedHash, pub.getString("confirmation"));

        JSONObject unpub = ClipboardActions.visibilityBody(id, 4, expectedHash, false);
        assertEquals("unpublish:" + id + ":4:" + expectedHash, unpub.getString("confirmation"));

        JSONObject trash = ClipboardActions.trashBody(id, 4, expectedHash, false);
        assertEquals("trash:" + id + ":4:" + expectedHash + ":0", trash.getString("confirmation"));
        assertEquals("clipboard/" + id + "/actions/trash", ClipboardActions.trashRoute(id));
        assertTrue(MobileApi.writable(AccountCenter.CLIPBOARD_CREATE));
        assertTrue(MobileApi.writable(ClipboardActions.visibilityRoute(id)));
        assertTrue(MobileApi.writable(ClipboardActions.trashRoute(id)));
    }

    @Test public void insufficientScopeReturnsFriendlyChineseGuidance() {
        String msg = ClipboardActions.explainError(new MobileApi.ApiError(403, "insufficient_scope", "forbidden"));
        assertTrue(msg.contains("没有这项权限"));
        assertTrue(msg.contains("网页端"));
        assertFalse(msg.contains("insufficient_scope"));
    }
}
