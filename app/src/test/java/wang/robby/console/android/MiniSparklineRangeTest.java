package wang.robby.console.android;

import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import org.junit.Test;

public final class MiniSparklineRangeTest {
    @Test public void viewKeepsItsFixedDataRangeInAnInstanceCache() throws Exception {
        Field range = MiniSparkline.class.getDeclaredField("range");
        assertEquals(MiniSparklineRange.class, range.getType());
        assertTrue("range must be computed once for the copied data", Modifier.isFinal(range.getModifiers()));
        assertFalse("different charts need independent ranges", Modifier.isStatic(range.getModifiers()));
    }

    @Test public void allZeroQuotesKeepAPaddedZeroBaseline() {
        assertRange(new double[]{0, 0, 0}, -.1, .1, 1);
    }

    @Test public void mixedQuotesKeepTheExistingNormalizationAndPadding() {
        assertRange(new double[]{-4, 0, 2}, -1.12, .62, 4);
    }

    @Test public void oneSidedQuotesStillIncludeZero() {
        assertRange(new double[]{2, 4}, -.1, 1.1, 4);
        assertRange(new double[]{-2, -4}, -1.1, .1, 4);
        assertRange(new double[]{.2, .4}, -.1, .5, 1);
    }

    @Test public void nonFiniteQuotesDoNotChangeTheFiniteRange() {
        assertRange(new double[]{Double.NaN, -4, Double.POSITIVE_INFINITY, 2, Double.NEGATIVE_INFINITY},
                -1.12, .62, 4);
    }

    @Test public void missingOrEmptySeriesKeepTheSameZeroRange() {
        assertRange(new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}, -.1, .1, 1);
        assertRange(new double[0], -.1, .1, 1);
    }

    @Test public void singleQuoteAndExtremeQuotesHaveFiniteBounds() {
        assertRange(new double[]{5}, -.1, 1.1, 5);
        assertRange(new double[]{-Double.MAX_VALUE, Double.MAX_VALUE}, -1.16, 1.16, Double.MAX_VALUE);
    }

    @Test public void calculatedRangeDoesNotRetainMutableInput() {
        double[] values = {-4, 2};
        MiniSparklineRange range = new MiniSparklineRange(values);
        values[0] = -100; values[1] = 100;
        assertEquals(-1.12, range.min, 1e-12);
        assertEquals(.62, range.max, 1e-12);
        assertEquals(4, range.scale, 0);
    }

    private static void assertRange(double[] values, double min, double max, double scale) {
        MiniSparklineRange range = new MiniSparklineRange(values);
        assertEquals(min, range.min, 1e-12);
        assertEquals(max, range.max, 1e-12);
        assertEquals(scale, range.scale, 0);
    }
}
