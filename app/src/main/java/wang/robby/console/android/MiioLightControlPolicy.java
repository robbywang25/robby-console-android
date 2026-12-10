package wang.robby.console.android;

/** Whether the last lamp reading can be used to issue a command. */
final class MiioLightControlPolicy {
    private MiioLightControlPolicy() {}

    static boolean canWrite(boolean hasReading, boolean busy, String error) {
        return hasReading && !busy && error == null;
    }

    static boolean canAdjust(boolean hasReading, boolean on, boolean busy, String error) {
        return on && canWrite(hasReading, busy, error);
    }
}
