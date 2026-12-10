package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class PromptLocalStorageTest {
    private static final String VALID = "[{\"id\":\"old\",\"title\":\"旧模板\",\"body\":\"审查 {{repo}}\",\"tag\":\"工程\"}]";
    private static final String BROKEN = "[{\"id\":\"old\",\"body\":\"未完成";

    private static final class MemoryStore implements PromptCheatsheetPage.LocalStore {
        String raw;
        int writes;
        MemoryStore(String raw) { this.raw = raw; }
        @Override public String read() { return raw; }
        @Override public void write(String raw) { this.raw = raw; writes++; }
    }

    private static PromptCheatsheetPage.PromptItem newPrompt() {
        return new PromptCheatsheetPage.PromptItem("new", "新模板", "新正文", List.of(), List.of("常用", "本机"), List.of(), true, true);
    }

    @Test public void validLocalJsonKeepsExistingPromptWhenAdding() {
        MemoryStore store = new MemoryStore(VALID);
        PromptCheatsheetPage.LocalPrompts loaded = PromptCheatsheetPage.parseLocal(store.read());
        assertFalse(loaded.unreadable);
        assertEquals("旧模板", loaded.items.get(0).title);
        assertEquals(List.of("repo"), loaded.items.get(0).variables);
        List<PromptCheatsheetPage.PromptItem> next = new ArrayList<>(loaded.items);
        next.add(0, newPrompt());
        assertTrue(PromptCheatsheetPage.saveLocal(store, next, false));
        List<PromptCheatsheetPage.PromptItem> saved = PromptCheatsheetPage.parseLocal(store.raw).items;
        assertEquals(2, saved.size());
        assertEquals("new", saved.get(0).id);
        assertEquals("old", saved.get(1).id);
        assertEquals("审查 {{repo}}", saved.get(1).body);
    }

    @Test public void brokenJsonCannotBeOverwrittenWithoutConfirmation() {
        MemoryStore store = new MemoryStore(BROKEN);
        assertTrue(PromptCheatsheetPage.parseLocal(store.read()).unreadable);
        assertFalse(PromptCheatsheetPage.saveLocal(store, List.of(newPrompt()), false));
        assertEquals("Keep the exact original value", BROKEN, store.raw);
        assertEquals(0, store.writes);
        // Cancelling and trying again must still preserve the original data.
        assertFalse(PromptCheatsheetPage.saveLocal(store, List.of(), false));
        assertEquals(BROKEN, store.raw);
        assertEquals(0, store.writes);
    }

    @Test public void explicitConfirmationAllowsReplacingBrokenJson() {
        MemoryStore store = new MemoryStore(BROKEN);
        assertTrue(PromptCheatsheetPage.saveLocal(store, List.of(newPrompt()), true));
        assertEquals(1, store.writes);
        PromptCheatsheetPage.LocalPrompts saved = PromptCheatsheetPage.parseLocal(store.raw);
        assertFalse(saved.unreadable);
        assertEquals(1, saved.items.size());
        assertEquals("new", saved.items.get(0).id);
    }

    @Test public void saveRechecksCurrentValueRatherThanEarlierSuccessfulLoad() {
        MemoryStore store = new MemoryStore(VALID);
        List<PromptCheatsheetPage.PromptItem> next = PromptCheatsheetPage.parseLocal(store.read()).items;
        store.raw = BROKEN;
        assertFalse(PromptCheatsheetPage.saveLocal(store, next, false));
        assertEquals(BROKEN, store.raw);
        assertEquals(0, store.writes);
    }

    @Test public void missingOrEmptyLocalValueAllowsFirstSave() {
        for (String raw : new String[]{null, "", "[]"}) {
            MemoryStore store = new MemoryStore(raw);
            assertFalse(PromptCheatsheetPage.parseLocal(raw).unreadable);
            assertTrue(PromptCheatsheetPage.saveLocal(store, List.of(newPrompt()), false));
            assertEquals(1, PromptCheatsheetPage.parseLocal(store.raw).items.size());
        }
    }
}
