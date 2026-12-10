package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class MiioLightDeadlineTest {
    private static final long MS = 1_000_000L;

    @Test public void repeatedUnmatchedPacketsConsumeTheSameMonotonicBudget() {
        long start = 7_000 * MS;
        MiioLightDeadline deadline = new MiioLightDeadline(1500, start);
        assertEquals(1500, deadline.remainingMillis(start));
        assertEquals(1499, deadline.remainingMillis(start + MS));
        assertEquals(900, deadline.remainingMillis(start + 600 * MS));
        assertEquals(1, deadline.remainingMillis(start + 1499 * MS));
        assertEquals(0, deadline.remainingMillis(start + 1500 * MS));
        assertEquals(0, deadline.remainingMillis(start + 9000 * MS));
    }

    @Test public void subMillisecondRemainderNeverBecomesAnInfiniteSocketTimeout() {
        MiioLightDeadline deadline = new MiioLightDeadline(1500, 0);
        assertEquals(1500, deadline.remainingMillis(1));
        assertEquals(1, deadline.remainingMillis(1500 * MS - 1));
        assertEquals(0, deadline.remainingMillis(1500 * MS));
        assertEquals(0, deadline.remainingMillis(1500 * MS + 1));
    }

    @Test public void arbitraryNegativeOriginAndNanoTimeWrapKeepTheSameBudget() {
        for (long start : new long[]{-9_000 * MS, Long.MAX_VALUE - 500 * MS}) {
            MiioLightDeadline deadline = new MiioLightDeadline(1500, start);
            assertEquals(1500, deadline.remainingMillis(start));
            assertEquals(500, deadline.remainingMillis(start + 1000 * MS));
            assertEquals(0, deadline.remainingMillis(start + 1500 * MS));
            assertEquals(0, deadline.remainingMillis(start + 2000 * MS));
        }
    }

    @Test public void eachRetryGetsItsOwnFullBudget() {
        MiioLightDeadline first = new MiioLightDeadline(1500, 0);
        assertEquals(0, first.remainingMillis(1500 * MS));
        MiioLightDeadline retry = new MiioLightDeadline(1500, 1500 * MS);
        assertEquals(1500, retry.remainingMillis(1500 * MS));
        assertEquals(1000, retry.remainingMillis(2000 * MS));
    }
}
