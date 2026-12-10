package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class MiioLightControlPolicyTest {
    @Test public void failedRefreshDisablesEveryWriteDespiteRetainingTheReading() {
        assertFalse(MiioLightControlPolicy.canWrite(true, false, "灯没有回应"));
        assertFalse(MiioLightControlPolicy.canAdjust(true, true, false, "灯没有回应"));
        assertFalse(MiioLightControlPolicy.canAdjust(true, false, false, "灯没有回应"));
    }

    @Test public void successfulRefreshRestoresControlsOnlyAfterTheNewReadingArrives() {
        assertTrue(MiioLightControlPolicy.canWrite(true, false, null));
        assertFalse(MiioLightControlPolicy.canWrite(true, true, null));
        assertFalse(MiioLightControlPolicy.canWrite(true, false, "读取失败"));
        assertFalse(MiioLightControlPolicy.canWrite(true, true, "读取失败"));
        assertTrue(MiioLightControlPolicy.canWrite(true, false, null));
        assertTrue(MiioLightControlPolicy.canAdjust(true, true, false, null));
    }

    @Test public void missingReadingAndBusyStateDisableBothKindsOfControl() {
        for (String error : new String[]{null, "读取失败"}) {
            assertFalse(MiioLightControlPolicy.canWrite(false, false, error));
            assertFalse(MiioLightControlPolicy.canAdjust(false, true, false, error));
            assertFalse(MiioLightControlPolicy.canWrite(true, true, error));
            assertFalse(MiioLightControlPolicy.canAdjust(true, true, true, error));
        }
    }

    @Test public void freshOffReadingAllowsPowerButKeepsSlidersDisabled() {
        assertTrue(MiioLightControlPolicy.canWrite(true, false, null));
        assertFalse(MiioLightControlPolicy.canAdjust(true, false, false, null));
    }
}
