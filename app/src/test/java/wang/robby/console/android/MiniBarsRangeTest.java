package wang.robby.console.android;

import static org.junit.Assert.*;

import org.junit.Test;

public final class MiniBarsRangeTest {
    @Test public void emptyMissingAndZeroSamplesKeepTheZeroBaseline() {
        for (double[] values : new double[][] {
                {}, { Double.NaN, Double.NaN }, { 0, -0.0, 0 }, { Double.NaN, 0 }, { -5, -1 }
        }) {
            assertEquals(0, new MiniBarsRange(values).max, 0);
        }
    }

    @Test public void peakIncludesEveryDayAndSkipsMissingSamples() {
        assertEquals(7, new MiniBarsRange(new double[] { 2, Double.NaN, 7, 3 }).max, 0);
        assertEquals(7, new MiniBarsRange(new double[] { 7, 3, Double.NaN, 2 }).max, 0);
        assertEquals(7, new MiniBarsRange(new double[] { 2, 3, Double.NaN, 7 }).max, 0);
        assertEquals(0.25, new MiniBarsRange(new double[] { 0, 0.25, 0.1 }).max, 0);
        assertEquals(Double.MAX_VALUE, new MiniBarsRange(new double[] { 1, Double.MAX_VALUE }).max, 0);
    }

    @Test public void peakIsPrecomputedRatherThanRescanningTheSource() {
        double[] values = { 2, Double.NaN, 7 };
        MiniBarsRange range = new MiniBarsRange(values);
        for (int redraw = 0; redraw < 3; redraw++) {
            values[0] = 100 + redraw;
            values[2] = 0;
            assertEquals(7, range.max, 0);
        }
    }
}
