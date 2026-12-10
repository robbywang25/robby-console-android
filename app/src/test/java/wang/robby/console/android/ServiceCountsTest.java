package wang.robby.console.android;

import static org.junit.Assert.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.json.JSONObject;
import org.junit.Test;

public final class ServiceCountsTest {
    @Test public void consistentCountsDistinguishOfflineUnknownAndAllOnline() {
        assertCounts(3, 3, 3, "0", "0");
        assertCounts(0, 0, 0, "0", "0");
        assertCounts(2, 4, 7, "2", "3");
        assertCounts(2.0, 4.0, 7.0, "2", "3");
    }

    @Test public void missingOrNonNumericFieldsAreUnknown() {
        for (Object missing : new Object[]{null, JSONObject.NULL, "3", true}) {
            assertNull(ServiceCounts.from(missing, 3, 3));
            assertNull(ServiceCounts.from(3, missing, 3));
            assertNull(ServiceCounts.from(3, 3, missing));
        }
    }

    @Test public void negativeFractionalAndNonFiniteCountsAreUnknownInEveryField() {
        for (Number bad : new Number[]{-1, 0.5, Double.NaN, Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY, new BigDecimal("3.0000000000000000001")}) {
            assertNull("online=" + bad, ServiceCounts.from(bad, 4, 5));
            assertNull("known=" + bad, ServiceCounts.from(0, bad, 5));
            assertNull("total=" + bad, ServiceCounts.from(0, 0, bad));
        }
    }

    @Test public void invertedRelationshipsCannotBecomeAllOnline() {
        assertNull(ServiceCounts.from(5, 3, 2));
        assertNull(ServiceCounts.from(4, 3, 6));
        assertNull(ServiceCounts.from(1, 4, 3));
    }

    @Test public void largeIntegerCountsDoNotOverflowOrLosePrecision() {
        BigInteger online = new BigInteger("9223372036854775808");
        assertCounts(online, online.add(BigInteger.ONE), online.add(BigInteger.TEN), "1", "9");
        assertCounts(0, online, online.add(BigInteger.ONE), online.toString(), "1");
        BigInteger huge = BigInteger.TEN.pow(400);
        assertCounts(huge, huge.add(BigInteger.ONE), huge.add(BigInteger.TEN), "1", "9");
    }

    private static void assertCounts(Object online, Object known, Object total, String down, String unknown) {
        ServiceCounts counts = ServiceCounts.from(online, known, total);
        assertNotNull(counts);
        assertEquals(new BigInteger(down), counts.down);
        assertEquals(new BigInteger(unknown), counts.unknown);
    }
}
