package wang.robby.console.android;

import java.math.BigDecimal;
import java.math.BigInteger;

/** Count relationships shared by the overview and its service widget. */
final class ServiceCounts {
    final BigInteger down, unknown;

    private ServiceCounts(BigInteger down, BigInteger unknown) {
        this.down = down;
        this.unknown = unknown;
    }

    /** Unknown unless every count is a finite nonnegative integer and online <= known <= total. */
    static ServiceCounts from(Object online, Object known, Object total) {
        BigInteger o = count(online), k = count(known), t = count(total);
        if (o == null || k == null || t == null || o.compareTo(k) > 0 || k.compareTo(t) > 0) return null;
        return new ServiceCounts(k.subtract(o), t.subtract(k));
    }

    private static BigInteger count(Object value) {
        if (!(value instanceof Number)) return null;
        if ((value instanceof Double || value instanceof Float) && !Double.isFinite(((Number) value).doubleValue())) return null;
        try {
            // Preserve integer precision rather than truncating fractions or overflowing long subtraction.
            BigInteger count = new BigDecimal(value.toString()).toBigIntegerExact();
            return count.signum() < 0 ? null : count;
        } catch (NumberFormatException | ArithmeticException invalid) {
            return null;
        }
    }
}
