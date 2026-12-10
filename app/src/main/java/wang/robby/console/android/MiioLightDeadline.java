package wang.robby.console.android;

/** One receive attempt's budget, using only values from System.nanoTime (or a synthetic monotonic clock). */
final class MiioLightDeadline {
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private final long deadlineNanos;

    MiioLightDeadline(int timeoutMillis, long nowNanos) {
        deadlineNanos = nowNanos + timeoutMillis * NANOS_PER_MILLI;
    }

    int remainingMillis(long nowNanos) {
        // Subtract before comparing so nanoTime's arbitrary origin and wrap do not affect a short budget.
        long left = deadlineNanos - nowNanos;
        // A positive fraction must round up: a zero socket timeout means wait forever.
        return left <= 0 ? 0 : (int) ((left + NANOS_PER_MILLI - 1) / NANOS_PER_MILLI);
    }
}
