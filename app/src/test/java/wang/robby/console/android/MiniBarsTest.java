package wang.robby.console.android;

import static org.junit.Assert.*;

import android.graphics.Canvas;
import java.lang.reflect.Field;
import org.junit.Test;

public final class MiniBarsTest {
    @Test public void chartOwnsItsValuesAfterConstruction() throws Exception {
        double[] input = { 2, Double.NaN, 7 };
        MiniBars chart = new MiniBars(null, input, 0, 0, "synthetic trend");
        Field values = MiniBars.class.getDeclaredField("values");
        values.setAccessible(true);
        double[] owned = (double[]) values.get(chart);
        assertNotSame(input, owned);
        input[0] = 100;
        input[2] = 0;
        assertArrayEquals(new double[] { 2, Double.NaN, 7 }, owned, 0);
    }

    @Test public void rangeIsReadyBeforeFirstDrawAndReusedAcrossRedraws() throws Exception {
        MiniBars chart = new MiniBars(null, new double[] { 2, Double.NaN, 7 }, 0, 0, "synthetic trend");
        Field rangeField = MiniBars.class.getDeclaredField("range");
        rangeField.setAccessible(true);
        Object range = rangeField.get(chart);
        Field maxField = range.getClass().getDeclaredField("max");
        maxField.setAccessible(true);
        assertEquals(7, maxField.getDouble(range), 0);
        Canvas canvas = new Canvas();
        for (int redraw = 0; redraw < 3; redraw++) {
            chart.onDraw(canvas);
            assertSame(range, rangeField.get(chart));
            assertEquals(7, maxField.getDouble(range), 0);
        }
    }
}
