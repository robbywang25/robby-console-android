package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public final class TokenTrendSamplesTest {
    @Test public void largeInputHasFixedViewBudgetAndReadsEachPointOnce() {
        int[] calls = {0};
        TokenTrendSamples samples = TokenTrendSamples.from(100_000, i -> { calls[0]++; return i; });
        assertTrue(samples.values.length <= TokenTrendSamples.MAX_POINTS);
        assertEquals(100_000, calls[0]);
        assertEquals(100_000, samples.validCount);
        assertEquals(99_999, samples.latest, 0);
        assertEquals(0, samples.indices[0]);
        assertEquals(99_999, samples.indices[samples.indices.length - 1]);
        for (int i = 1; i < samples.indices.length; i++) assertTrue(samples.indices[i] > samples.indices[i - 1]);
    }

    @Test public void thresholdAndBucketBoundariesKeepEveryBucketExtreme() {
        for (int length : new int[]{179, 180, 181, 182, 1001, 100_003}) {
            double[] input = new double[length];
            for (int i = 0; i < length; i++) input[i] = Math.sin(i * 1.7) * 100;
            TokenTrendSamples samples = sample(input);
            assertTrue(samples.values.length <= TokenTrendSamples.MAX_POINTS);
            if (length <= TokenTrendSamples.MAX_POINTS) {
                assertArrayEquals(input, samples.values, 0);
                continue;
            }
            int buckets = (TokenTrendSamples.MAX_POINTS - 3) / 2;
            for (int bucket = 0; bucket < buckets; bucket++) {
                int start = 1 + (int) ((long) (length - 2) * bucket / buckets);
                int end = 1 + (int) ((long) (length - 2) * (bucket + 1) / buckets);
                double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
                for (int i = start; i < end; i++) { min = Math.min(min, input[i]); max = Math.max(max, input[i]); }
                double sampledMin = Double.POSITIVE_INFINITY, sampledMax = Double.NEGATIVE_INFINITY;
                for (int i = 0; i < samples.indices.length; i++) {
                    if (samples.indices[i] < start || samples.indices[i] >= end) continue;
                    sampledMin = Math.min(sampledMin, samples.values[i]);
                    sampledMax = Math.max(sampledMax, samples.values[i]);
                }
                assertEquals(min, sampledMin, 0);
                assertEquals(max, sampledMax, 0);
            }
        }
    }

    @Test public void briefPeaksAndTroughsSurviveInChronologicalOrder() {
        double[] input = new double[10_000];
        Arrays.fill(input, 50);
        input[3123] = 99; input[3124] = 1;
        input[8123] = 2; input[8124] = 98;
        TokenTrendSamples samples = sample(input);
        assertTrue(samples.values.length <= TokenTrendSamples.MAX_POINTS);
        for (int index : new int[]{3123, 3124, 8123, 8124}) {
            int slot = Arrays.binarySearch(samples.indices, index);
            assertTrue("lost extreme at " + index, slot >= 0);
            assertEquals(input[index], samples.values[slot], 0);
        }
    }

    @Test public void latestValidPointSurvivesTrailingGapsEvenWhenItIsNotAnExtreme() {
        double[] input = new double[10_000];
        Arrays.fill(input, 50);
        input[9950] = 99; input[9951] = 1; input[9952] = 42;
        Arrays.fill(input, 9953, input.length, Double.NaN);
        TokenTrendSamples samples = sample(input);
        assertEquals(42, samples.latest, 0);
        assertEquals(9953, samples.validCount);
        assertTrue(Arrays.binarySearch(samples.indices, 9952) >= 0);
        assertTrue(Double.isNaN(samples.values[samples.values.length - 1]));
    }

    @Test public void everyOmittedGapStillBreaksTheDrawnLine() {
        double[] input = new double[20_000];
        Arrays.fill(input, 50);
        // Multiple one-point gaps in a bucket, including one between its extrema.
        for (int i = 3; i < input.length; i += 11) input[i] = Double.NaN;
        input[151] = 1; input[160] = 99;
        TokenTrendSamples samples = sample(input);
        assertTrue(samples.values.length <= TokenTrendSamples.MAX_POINTS);
        for (int slot = 1; slot < samples.indices.length; slot++) {
            boolean gap = false;
            for (int i = samples.indices[slot - 1]; i < samples.indices[slot]; i++)
                gap |= !Double.isFinite(input[i]);
            if (gap && Double.isFinite(samples.values[slot])) assertTrue(samples.breakBefore[slot]);
        }
    }

    @Test public void smallInputsKeepSpacingAndNormalizeMissingAndInfiniteValues() {
        TokenTrendSamples samples = sample(new double[]{10, Double.NaN, 20, Double.POSITIVE_INFINITY, 30});
        assertArrayEquals(new int[]{0, 1, 2, 3, 4}, samples.indices);
        assertArrayEquals(new double[]{10, Double.NaN, 20, Double.NaN, 30}, samples.values, 0);
        assertEquals(3, samples.validCount);
        assertEquals(30, samples.latest, 0);
        assertTrue(samples.breakBefore[2]);
        assertTrue(samples.breakBefore[4]);
    }

    @Test public void emptySingleAndEntirelyMissingInputsAreSafe() {
        assertEquals(0, sample(new double[0]).values.length);
        assertEquals(1, sample(new double[]{7}).validCount);
        TokenTrendSamples missing = TokenTrendSamples.from(50_000, i -> Double.NaN);
        assertTrue(missing.values.length <= TokenTrendSamples.MAX_POINTS);
        assertEquals(0, missing.validCount);
        assertTrue(Double.isNaN(missing.latest));
    }

    @Test public void rendererProjectsJsonWithoutCoercingMissingValuesToZero() throws Exception {
        JSONArray points = new JSONArray();
        points.put(new JSONObject().put("remaining", 20));
        points.put(JSONObject.NULL);
        points.put(new JSONObject().put("remaining", "15"));
        points.put(new JSONObject().put("remaining", 12));
        points.put(new JSONObject());
        TokenTrendSamples samples = FeatureRenderer.tokenTrendSamples(points);
        assertArrayEquals(new double[]{20, Double.NaN, Double.NaN, 12, Double.NaN}, samples.values, 0);
        assertEquals(2, samples.validCount);
        assertEquals(12, samples.latest, 0);
        assertEquals(0, FeatureRenderer.tokenTrendSamples(null).values.length);
    }

    private static TokenTrendSamples sample(double[] values) {
        return TokenTrendSamples.from(values.length, i -> values[i]);
    }
}
