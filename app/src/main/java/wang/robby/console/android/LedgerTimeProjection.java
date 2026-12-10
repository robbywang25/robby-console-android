package wang.robby.console.android;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.List;

/** Projects a stored payment instant without substituting a guessed payment time. */
final class LedgerTimeProjection {
    private LedgerTimeProjection() {}
    private static final DateTimeFormatter WALL_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
        .withResolverStyle(ResolverStyle.STRICT);
    private static final String RECOVERY = "原记录的付款时间或时区无法读取。请关闭编辑后重新打开这笔账目，重新载入；若仍有问题，请手动填写已核实的付款时间和时区，再预览提交。";

    static final class Result {
        final String wallTime;
        final String timeZone;
        final String warning;

        Result(String wallTime, String timeZone, String warning) {
            this.wallTime = wallTime;
            this.timeZone = timeZone;
            this.warning = warning;
        }

        String inputError() {
            return warning.isEmpty() ? "付款时间或时区无效，请核对后重新预览。夏令时跳过或重复的时间不能提交。" : warning;
        }
    }

    static Result project(String utc, String zone) {
        try {
            String wall = WALL_TIME.withZone(ZoneId.of(zone)).format(Instant.parse(utc));
            return new Result(wall, zone, "");
        } catch (DateTimeException | NullPointerException invalidTime) {
            return new Result("", zone == null ? "" : zone, RECOVERY);
        }
    }

    /** Reject invalid dates, DST gaps and ambiguous wall times before preparing a write. */
    static Instant parseInput(String wall, String zone) {
        ZoneId z = ZoneId.of(zone.trim());
        LocalDateTime local = LocalDateTime.parse(wall.trim(), WALL_TIME);
        List<ZoneOffset> offsets = z.getRules().getValidOffsets(local);
        if (offsets.size() != 1) throw new DateTimeException("Ambiguous or nonexistent payment time");
        return local.toInstant(offsets.get(0));
    }
}
