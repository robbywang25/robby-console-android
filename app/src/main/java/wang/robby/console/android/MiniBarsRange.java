package wang.robby.console.android;

/** Zero-based daily-bar scale, calculated once from the chart's owned samples. */
final class MiniBarsRange {
    final double max;

    MiniBarsRange(double[] values) {
        double peak = 0;
        for (double value : values) if (!Double.isNaN(value)) peak = Math.max(peak, value);
        max = peak;
    }
}
