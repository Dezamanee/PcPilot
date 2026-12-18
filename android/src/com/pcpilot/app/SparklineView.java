package com.pcpilot.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

public class SparklineView extends View {

    private static final int MAX_POINTS = 60;
    private final float[] values = new float[MAX_POINTS];
    private int count = 0;
    private int head = 0;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SparklineView(Context context, int color, float maxValue) {
        super(context);
        this.maxValue = maxValue;
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor((color & 0x00FFFFFF) | 0x55000000);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(3f * context.getResources().getDisplayMetrics().density);
        linePaint.setColor(color);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(1f * context.getResources().getDisplayMetrics().density);
        gridPaint.setColor(0x33000000);
    }

    private float maxValue;

    public void setMaxValue(float max) {
        this.maxValue = Math.max(1f, max);
    }

    public void clearValues() {
        count = 0;
        head = 0;
        invalidate();
    }

    public void copyFrom(SparklineView other) {
        if (other == null) {
            clearValues();
            return;
        }
        System.arraycopy(other.values, 0, values, 0, MAX_POINTS);
        count = other.count;
        head = other.head;
        maxValue = other.maxValue;
        invalidate();
    }

    public void addValue(float v) {
        values[head] = v;
        head = (head + 1) % MAX_POINTS;
        if (count < MAX_POINTS) count++;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        for (int i = 1; i < 4; i++) {
            float y = h * i / 4f;
            canvas.drawLine(0, y, w, y, gridPaint);
        }

        if (count < 2) return;
        float max = maxValue;
        float step = (float) w / (MAX_POINTS - 1);
        float startX = w - (count - 1) * step;

        Path line = new Path();
        Path fill = new Path();
        float firstY = 0;
        float lastY = 0;
        for (int i = 0; i < count; i++) {
            int idx = (head - count + i + MAX_POINTS * 2) % MAX_POINTS;
            float v = Math.max(0f, Math.min(max, values[idx]));
            float x = startX + i * step;
            float y = h - (v / max) * (h - 6f) - 3f;
            if (i == 0) {
                line.moveTo(x, y);
                fill.moveTo(x, h);
                fill.lineTo(x, y);
                firstY = y;
            } else {
                line.lineTo(x, y);
                fill.lineTo(x, y);
            }
            lastY = y;
        }
        fill.lineTo(startX + (count - 1) * step, h);
        fill.close();
        canvas.drawPath(fill, fillPaint);
        canvas.drawPath(line, linePaint);
    }
}
