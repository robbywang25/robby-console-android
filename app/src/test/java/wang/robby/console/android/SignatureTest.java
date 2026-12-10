package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class SignatureTest {
    @Test public void keepsOneShortLine() {
        assertEquals("", Signature.clean(null));
        assertEquals("", Signature.clean("  \n\t "));
        assertEquals("保持好奇 每天进步", Signature.clean("  保持好奇\n\n每天进步  "));
        assertEquals("a b", Signature.clean("a\u0000 b"));
    }
    @Test public void cutsAtThirtyCharactersWithoutSplittingEmoji() {
        String long40 = "一二三四五六七八九十".repeat(4);
        assertEquals(30, Signature.clean(long40).length());
        String emoji = "😀".repeat(35);
        String cut = Signature.clean(emoji);
        assertEquals(30, cut.codePointCount(0, cut.length()));
        assertFalse(Character.isHighSurrogate(cut.charAt(cut.length() - 1)));
    }

    @Test public void collapsesNonBreakingSpacesWithOrdinarySpaces() {
        assertEquals("保持好奇 每天进步", Signature.clean("保持好奇\u00a0\u00a0每天进步"));
        assertEquals("保持好奇 每天进步", Signature.clean("保持好奇\u202f\u202f每天进步"));
        assertEquals("a b", Signature.clean("a \u00a0 \u202f  b"));
    }

    @Test public void trimsMixedUnicodeWhitespaceAtBothEnds() {
        assertEquals("", Signature.clean(" \u00a0\t\u202f\n "));
        assertEquals("保持好奇", Signature.clean("\u00a0 \t\u202f保持好奇\u202f\n \u00a0"));
        assertEquals("a b", Signature.clean("\u2003\u00a0a\u2009 \u202fb\u3000"));
    }
}
