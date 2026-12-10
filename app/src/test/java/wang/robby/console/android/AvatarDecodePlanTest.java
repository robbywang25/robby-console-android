package wang.robby.console.android;

import static org.junit.Assert.*;
import org.junit.Test;

public final class AvatarDecodePlanTest {
    @Test public void landscapeDecodesOnlyTheCenteredSquare() {
        assertPlan(4000, 2000, 2048, 1024, 512, 0, 1024);
    }

    @Test public void portraitDecodesOnlyTheCenteredSquare() {
        assertPlan(2000, 4000, 1024, 2048, 0, 512, 1024);
    }

    @Test public void extremeAspectRatiosDoNotAllocateTheLongEdge() {
        assertPlan(900, 20000, 900, 20000, 0, 9550, 900);
        assertPlan(20000, 900, 20000, 900, 9550, 0, 900);
        assertPlan(1, Integer.MAX_VALUE, 1, Integer.MAX_VALUE, 0, 1073741823, 1);
        assertPlan(Integer.MAX_VALUE, 1, Integer.MAX_VALUE, 1, 1073741823, 0, 1);
    }

    @Test public void smallAndOddImagesKeepExistingCenterCropAndDoNotUpscaleDuringDecode() {
        assertPlan(601, 400, 601, 400, 100, 0, 400);
        assertPlan(400, 601, 400, 601, 0, 100, 400);
        assertPlan(256, 256, 256, 256, 0, 0, 256);
        assertEquals(512, AvatarDecodePlan.OUTPUT_SIZE);
    }

    @Test public void squareAndLargeImagesStayWithinDecodeBudget() {
        assertPlan(1024, 1024, 1024, 1024, 0, 0, 1024);
        assertPlan(8000, 8000, 1024, 1024, 0, 0, 1024);
        assertPlan(20000, 2000, 10240, 1024, 4608, 0, 1024);
    }

    @Test public void cropAlwaysFitsScaledImageAndBoundsDecodedArea() {
        int[] dimensions = {1, 255, 511, 512, 900, 1024, 1025, 2000, 20000, Integer.MAX_VALUE};
        for (int width : dimensions) for (int height : dimensions) {
            AvatarDecodePlan p = AvatarDecodePlan.forImage(width, height);
            int side = Math.min(p.targetWidth, p.targetHeight);
            assertEquals(side, p.right - p.left);
            assertEquals(side, p.bottom - p.top);
            assertEquals((p.targetWidth - side) / 2, p.left);
            assertEquals((p.targetHeight - side) / 2, p.top);
            assertTrue(p.left >= 0 && p.top >= 0);
            assertTrue(p.right <= p.targetWidth && p.bottom <= p.targetHeight);
            assertTrue((long) (p.right - p.left) * (p.bottom - p.top) <= 1024L * 1024);
        }
    }

    @Test public void invalidDimensionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> AvatarDecodePlan.forImage(0, 900));
        assertThrows(IllegalArgumentException.class, () -> AvatarDecodePlan.forImage(900, -1));
    }

    private static void assertPlan(int width, int height, int targetWidth, int targetHeight,
                                   int left, int top, int side) {
        AvatarDecodePlan p = AvatarDecodePlan.forImage(width, height);
        assertEquals(targetWidth, p.targetWidth);
        assertEquals(targetHeight, p.targetHeight);
        assertEquals(left, p.left);
        assertEquals(top, p.top);
        assertEquals(side, p.right - p.left);
        assertEquals(side, p.bottom - p.top);
    }
}
