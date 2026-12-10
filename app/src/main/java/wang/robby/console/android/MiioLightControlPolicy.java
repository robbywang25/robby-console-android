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

    /** Power may always be switched; brightness and color temperature only reach a lamp that is still on. */
    static boolean canSend(boolean power, boolean hasReading, boolean on, boolean busy, String error) {
        return power ? canWrite(hasReading, busy, error) : canAdjust(hasReading, on, busy, error);
    }
}
