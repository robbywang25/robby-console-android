package wang.robby.console.android;

/** Audio output policy, independent of the Android track so writes can be tested offline. */
final class BowlAudioWrite {
    private BowlAudioWrite() {}

    interface Writer {
        int write(float[] samples, int offset, int length);
    }

    /** Finish this block before it is rendered over; stop on an error or no progress. */
    static boolean writeFully(float[] samples, Writer writer) {
        int offset = 0;
        while (offset < samples.length) {
            int written = writer.write(samples, offset, samples.length - offset);
            if (written <= 0) return false;
            offset += written;
        }
        return true;
    }
}
