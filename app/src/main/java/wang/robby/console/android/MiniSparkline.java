package wang.robby.console.android;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Small normalized-price line chart. Missing quotes break the path; zero is the real starting price. */
@SuppressLint("ViewConstructor") // Constructed with a projected series, never inflated from XML.
final class MiniSparkline extends View {
    private final double[] values;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    MiniSparkline(Context context, double[] values, int color, int faint, String description) {
        super(context); this.values = values.clone();
        line.setColor(color); line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(getResources().getDisplayMetrics().density * 2);
        line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND);
        base.setColor(faint); base.setStrokeWidth(getResources().getDisplayMetrics().density);
        setContentDescription(description); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (values.length < 2) return;
        double min = 0, max = 0;
        for (double value : values) if (Double.isFinite(value)) { min = Math.min(min, value); max = Math.max(max, value); }
        // Leave space for the stroke, including a true flat series at its zero baseline.
        double scale = Math.max(1, Math.max(Math.abs(min), Math.abs(max)));
        min /= scale; max /= scale;
        double span = max - min;
        double pad = Math.max(span * .08, .1);
        min -= pad; max += pad;
        float inset = line.getStrokeWidth(), left = getPaddingLeft() + inset, top = getPaddingTop() + inset;
        float width = getWidth() - getPaddingRight() - inset - left, height = getHeight() - getPaddingBottom() - inset - top;
        if (width <= 0 || height <= 0) return;
        float zero = top + (float) (max / (max - min)) * height;
        canvas.drawLine(left, zero, left + width, zero, base);
        path.reset(); boolean connected = false;
        for (int i = 0; i < values.length; i++) {
            double value = values[i];
            if (!Double.isFinite(value)) { connected = false; continue; }
            float x = left + width * i / (values.length - 1), y = top + (float) ((max - value / scale) / (max - min)) * height;
            if (connected) path.lineTo(x, y); else path.moveTo(x, y);
            // A quote next to gaps remains visible without joining across unavailable data.
            canvas.drawPoint(x, y, line); connected = true;
        }
        canvas.drawPath(path, line);
    }
}
