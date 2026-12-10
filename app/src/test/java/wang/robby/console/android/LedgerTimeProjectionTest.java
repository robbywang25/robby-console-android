package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;
import java.time.DateTimeException;
import java.time.Instant;

public class LedgerTimeProjectionTest {
    @Test public void projectsValidUtcIntoThePaymentZoneIncludingDateRollover() {
        LedgerTimeProjection.Result result = LedgerTimeProjection.project("2026-12-10T23:30:00.000Z", "Asia/Shanghai");
        assertEquals("2026-12-11 07:30", result.wallTime);
        assertEquals("Asia/Shanghai", result.timeZone);
        assertEquals("", result.warning);
        assertEquals("2026-12-11 12:30", LedgerTimeProjection.project("2026-12-10T23:30:00Z", "Pacific/Auckland").wallTime);
    }

    @Test public void missingOrMalformedTimeShowsRecoveryWithoutInventingATime() {
        for (String utc : new String[] { null, "", "not-a-time", "2026-02-30T12:00:00Z" }) {
            LedgerTimeProjection.Result result = LedgerTimeProjection.project(utc, "Asia/Shanghai");
            assertEquals("", result.wallTime);
            assertEquals("Asia/Shanghai", result.timeZone);
            assertRecovery(result);
        }
    }

    @Test public void missingOrInvalidZoneIsEditableAndExplainsReloadAndManualRecovery() {
        for (String zone : new String[] { null, "", "Invalid/Zone" }) {
            LedgerTimeProjection.Result result = LedgerTimeProjection.project("2026-12-10T23:30:00Z", zone);
            assertEquals("", result.wallTime);
            assertEquals(zone == null ? "" : zone, result.timeZone);
            assertRecovery(result);
        }
    }

    @Test public void unreadableSourceCannotPreviewUntilVerifiedTimeAndZoneAreEntered() {
        LedgerTimeProjection.Result result = LedgerTimeProjection.project("bad-time", "Invalid/Zone");
        assertThrows(DateTimeException.class, () -> LedgerTimeProjection.parseInput(result.wallTime, result.timeZone));
        assertThrows(DateTimeException.class, () -> LedgerTimeProjection.parseInput("", "Asia/Shanghai"));
        assertEquals(result.warning, result.inputError());
        assertEquals(Instant.parse("2026-12-10T23:30:00Z"),
            LedgerTimeProjection.parseInput(" 2026-12-11 07:30 ", " Asia/Shanghai "));
    }

    @Test public void previewRejectsInvalidCalendarDatesAndDstGapsOrOverlaps() {
        for (String wall : new String[] { "2026-02-30 12:00", "2026-12-10 24:00", "2026-12-10", "bad-time" }) {
            assertThrows(DateTimeException.class, () -> LedgerTimeProjection.parseInput(wall, "Asia/Shanghai"));
        }
        assertThrows(DateTimeException.class, () -> LedgerTimeProjection.parseInput("2026-03-08 02:30", "America/New_York"));
        assertThrows(DateTimeException.class, () -> LedgerTimeProjection.parseInput("2026-11-01 01:30", "America/New_York"));
        assertTrue(LedgerTimeProjection.project("2026-12-10T23:30:00Z", "Asia/Shanghai").inputError().contains("付款时间或时区无效"));
    }

    private static void assertRecovery(LedgerTimeProjection.Result result) {
        assertTrue(result.warning.contains("原记录"));
        assertTrue(result.warning.contains("关闭编辑"));
        assertTrue(result.warning.contains("重新打开"));
        assertTrue(result.warning.contains("已核实"));
        assertTrue(result.warning.contains("时区"));
    }
}
