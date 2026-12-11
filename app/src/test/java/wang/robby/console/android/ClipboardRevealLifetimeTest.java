package wang.robby.console.android;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Pure JVM checks of the cleanup used by the view's detach listener and hide timer. */
public final class ClipboardRevealLifetimeTest {
    private static final class Reveal {
        String text = "合成正文\nsynthetic clipboard body";
        int hides;
        int clears;
        final List<Runnable> pending = new ArrayList<>();
        final ClipboardReveal.Lifetime lifetime = new ClipboardReveal.Lifetime(
            () -> { hides++; lifetimeDetach(); },
            () -> { text = ""; clears++; }, pending::remove);

        Reveal() { pending.add(lifetime); }
        private void lifetimeDetach() { lifetime.detach(); }
    }

    @Test public void leavingPageImmediatelyClearsBodyAndCancelsExactHideCallback() {
        Reveal reveal = new Reveal();
        Runnable unrelated = () -> {};
        reveal.pending.add(unrelated);
        reveal.lifetime.detach();
        assertEquals("", reveal.text);
        assertEquals(1, reveal.clears);
        assertEquals(List.of(unrelated), reveal.pending);
        assertEquals(0, reveal.hides);
    }

    @Test public void repeatedDetachAndStaleTimerCannotRestoreOrRebuildBody() {
        Reveal reveal = new Reveal();
        Runnable staleTimer = reveal.pending.get(0);
        reveal.lifetime.detach();
        reveal.lifetime.detach();
        staleTimer.run();
        assertEquals("", reveal.text);
        assertEquals(1, reveal.clears);
        assertTrue(reveal.pending.isEmpty());
        assertEquals(0, reveal.hides);
    }

    @Test public void attachedRevealStillHidesAndClearsWhenTimerFires() {
        Reveal reveal = new Reveal();
        assertFalse(reveal.text.isEmpty());
        assertEquals(60_000L, ClipboardReveal.LIFETIME_MS);
        reveal.pending.get(0).run();
        assertEquals(1, reveal.hides);
        assertEquals("", reveal.text);
        assertTrue(reveal.pending.isEmpty());
    }

    @Test public void reopeningUsesIndependentRevealLifetime() {
        Reveal previous = new Reveal();
        previous.lifetime.detach();
        Reveal reopened = new Reveal();
        previous.lifetime.run();
        assertFalse(reopened.text.isEmpty());
        assertEquals(1, reopened.pending.size());
        reopened.lifetime.run();
        assertEquals("", reopened.text);
        assertEquals(1, reopened.hides);
    }
}
