package wang.robby.console.android;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class BowlSessionAudioWriteTest {
    private static final float[] SAMPLES = {.1f, -.1f, .2f, -.2f, .3f, -.3f, .4f, -.4f};

    @Test public void fullWriteConsumesOneBlock() {
        FakeWriter writer = new FakeWriter(8);
        assertTrue(BowlAudioWrite.writeFully(SAMPLES, writer));
        assertEquals(List.of("0:8"), writer.ranges);
        assertArrayEquals(SAMPLES, writer.accepted(), 0f);
    }

    @Test public void consecutiveShortWritesPreserveEverySampleInOrder() {
        FakeWriter writer = new FakeWriter(2, 2, 4);
        assertTrue(BowlAudioWrite.writeFully(SAMPLES, writer));
        assertEquals(List.of("0:8", "2:6", "4:4"), writer.ranges);
        assertArrayEquals(SAMPLES, writer.accepted(), 0f);
    }

    @Test public void zeroProgressStopsWithoutRetry() {
        FakeWriter writer = new FakeWriter(0);
        assertFalse(BowlAudioWrite.writeFully(SAMPLES, writer));
        assertEquals(List.of("0:8"), writer.ranges);
        assertEquals(0, writer.accepted().length);
    }

    @Test public void zeroAfterShortWriteStopsWithoutRetry() {
        FakeWriter writer = new FakeWriter(2, 0);
        assertFalse(BowlAudioWrite.writeFully(SAMPLES, writer));
        assertEquals(List.of("0:8", "2:6"), writer.ranges);
        assertArrayEquals(new float[] {.1f, -.1f}, writer.accepted(), 0f);
    }

    @Test public void errorsStopWithoutRetry() {
        for (int error : new int[] {-1, -6}) {
            FakeWriter writer = new FakeWriter(error);
            assertFalse(BowlAudioWrite.writeFully(SAMPLES, writer));
            assertEquals(List.of("0:8"), writer.ranges);
            assertEquals(0, writer.accepted().length);
        }
    }

    @Test public void errorsAfterShortWriteStopWithoutRetry() {
        for (int error : new int[] {-1, -6}) {
            FakeWriter writer = new FakeWriter(2, error);
            assertFalse(BowlAudioWrite.writeFully(SAMPLES, writer));
            assertEquals(List.of("0:8", "2:6"), writer.ranges);
            assertArrayEquals(new float[] {.1f, -.1f}, writer.accepted(), 0f);
        }
    }

    private static final class FakeWriter implements BowlAudioWrite.Writer {
        final List<String> ranges = new ArrayList<>();
        final List<Float> output = new ArrayList<>();
        final int[] results;

        FakeWriter(int... results) { this.results = results; }

        @Override public int write(float[] samples, int offset, int length) {
            assertSame(SAMPLES, samples);
            assertTrue("Unexpected retry after completion or no progress", ranges.size() < results.length);
            int written = results[ranges.size()];
            ranges.add(offset + ":" + length);
            assertTrue(written <= length);
            for (int i = 0; i < written; i++) output.add(samples[offset + i]);
            return written;
        }

        float[] accepted() {
            float[] samples = new float[output.size()];
            for (int i = 0; i < samples.length; i++) samples[i] = output.get(i);
            return samples;
        }
    }
}
