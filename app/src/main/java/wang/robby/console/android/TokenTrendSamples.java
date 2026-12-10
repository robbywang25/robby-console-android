package wang.robby.console.android;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/** Bounded view projection; source indices retain horizontal spacing and gaps break the line. */
final class TokenTrendSamples {
    static final int MAX_POINTS = 180;
    final double[] values;
    final int[] indices;
    final boolean[] breakBefore;
    final int sourceLength, validCount;
    final double latest;

    private TokenTrendSamples(Builder b) {
        values = Arrays.copyOf(b.values, b.size);
        indices = Arrays.copyOf(b.indices, b.size);
        breakBefore = new boolean[b.size];
        for (int i = 0; i < b.size; i++)
            breakBefore[i] = i == 0 || Double.isNaN(values[i - 1]) || b.gaps[i] > b.gaps[i - 1];
        sourceLength = b.length;
        validCount = b.validCount;
        latest = b.latest;
    }

    /** One source scan, O(MAX_POINTS) storage; redraws never need to scan the source again. */
    static TokenTrendSamples from(int length, IntToDoubleFunction source) {
        Builder b = new Builder(length, source);
        if (length <= MAX_POINTS) {
            for (int i = 0; i < length; i++) b.add(i, b.read(i), b.gapCount);
        } else {
            b.add(0, b.read(0), b.gapCount);
            // Reserve first/last positions and the latest finite point, plus each bucket's min/max.
            int buckets = (MAX_POINTS - 3) / 2;
            for (int bucket = 0; bucket < buckets; bucket++) {
                int start = 1 + (int) ((long) (length - 2) * bucket / buckets);
                int end = 1 + (int) ((long) (length - 2) * (bucket + 1) / buckets);
                double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
                int minIndex = -1, maxIndex = -1, minGaps = 0, maxGaps = 0;
                for (int i = start; i < end; i++) {
                    double value = b.read(i);
                    if (Double.isNaN(value)) continue;
                    if (value < min) { min = value; minIndex = i; minGaps = b.gapCount; }
                    if (value >= max) { max = value; maxIndex = i; maxGaps = b.gapCount; }
                }
                if (minIndex >= 0) b.add(minIndex, min, minGaps);
                if (maxIndex >= 0) b.add(maxIndex, max, maxGaps);
            }
            b.add(length - 1, b.read(length - 1), b.gapCount);
            if (b.latestIndex >= 0) b.add(b.latestIndex, b.latest, b.latestGaps);
        }
        return new TokenTrendSamples(b);
    }

    private static final class Builder {
        final int length;
        final IntToDoubleFunction source;
        final double[] values;
        final int[] indices, gaps;
        int size, gapCount, validCount, latestIndex = -1, latestGaps;
        double latest = Double.NaN;

        Builder(int length, IntToDoubleFunction source) {
            this.length = length;
            this.source = source;
            int capacity = Math.min(length, MAX_POINTS);
            values = new double[capacity]; indices = new int[capacity]; gaps = new int[capacity];
        }

        double read(int index) {
            double value = source.applyAsDouble(index);
            if (!Double.isFinite(value)) { gapCount++; return Double.NaN; }
            validCount++; latest = value; latestIndex = index; latestGaps = gapCount;
            return value;
        }

        void add(int index, double value, int gapCount) {
            int slot = Arrays.binarySearch(indices, 0, size, index);
            if (slot >= 0) return;
            slot = -slot - 1;
            System.arraycopy(values, slot, values, slot + 1, size - slot);
            System.arraycopy(indices, slot, indices, slot + 1, size - slot);
            System.arraycopy(gaps, slot, gaps, slot + 1, size - slot);
            values[slot] = value; indices[slot] = index; gaps[slot] = gapCount; size++;
        }
    }
}
