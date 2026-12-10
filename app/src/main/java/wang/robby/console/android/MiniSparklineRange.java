package wang.robby.console.android;

/** Fixed, zero-inclusive chart bounds; normalization keeps even extreme finite quotes drawable. */
final class MiniSparklineRange {
    final double min, max, scale;

    MiniSparklineRange(double[] values) {
        double low = 0, high = 0;
        for (double value : values) if (Double.isFinite(value)) {
            low = Math.min(low, value); high = Math.max(high, value);
        }
        scale = Math.max(1, Math.max(Math.abs(low), Math.abs(high)));
        low /= scale; high /= scale;
        // Leave space for the stroke, including a true flat series at its zero baseline.
        double pad = Math.max((high - low) * .08, .1);
        min = low - pad; max = high + pad;
    }
}
