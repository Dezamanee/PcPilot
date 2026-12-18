package com.pcpilot.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

public class MediaControlsView extends View {

    public interface Listener {
        void onAction(String action);
    }

    private static final int ACCENT = 0xFFFF7A45;
    private static final int TEXT = 0xFFF1F3F6;
    private static final int BTN_BG = 0xFF1B2026;
    private static final int BTN_STROKE = 0xFF2A313A;

    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean playing;
    private Listener listener;
    private String pressedAction;

    private static final String[] ACTIONS = {"prev", "playpause", "stop", "next"};

    public MediaControlsView(Context context) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setPlaying(boolean playing) {
        if (this.playing != playing) {
            this.playing = playing;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, (int) (84 * d));
    }

    private float centerX(int index, float w) {
        float cx = w / 2f;
        float[] offsets = {-117 * d, -39 * d, 39 * d, 117 * d};
        return cx + offsets[index];
    }

    private float centerY() {
        return getHeight() / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float cy = centerY();
        for (int i = 0; i < 4; i++) {
            boolean big = i == 1;
            float cx = centerX(i, w);
            float r = big ? 27 * d : 21 * d;
            boolean pressed = ACTIONS[i].equals(pressedAction);
            p.setStyle(Paint.Style.FILL);
            if (big) {
                p.setColor(pressed ? 0xFFFF9A6E : (playing ? ACCENT : 0xFF2A3038));
            } else {
                p.setColor(pressed ? 0xFF2F3742 : BTN_BG);
            }
            canvas.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f);
            p.setColor(BTN_STROKE);
            canvas.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.FILL);
            if (i == 0) {
                iconPrev(canvas, cx, cy, 0.85f, TEXT);
            } else if (i == 1) {
                if (playing) iconPause(canvas, cx, cy, 1.0f, 0xFF18120A);
                else iconPlay(canvas, cx, cy, 1.0f, TEXT);
            } else if (i == 2) {
                p.setColor(TEXT);
                canvas.drawRoundRect(cx - 5.5f * d, cy - 5.5f * d, cx + 5.5f * d, cy + 5.5f * d,
                        1.5f * d, 1.5f * d, p);
            } else {
                iconNext(canvas, cx, cy, 0.85f, TEXT);
            }
        }
    }

    private void iconPlay(Canvas canvas, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        path.reset();
        path.moveTo(cx - 6 * d * s, cy - 9 * d * s);
        path.lineTo(cx - 6 * d * s, cy + 9 * d * s);
        path.lineTo(cx + 9 * d * s, cy);
        path.close();
        canvas.drawPath(path, p);
    }

    private void iconPause(Canvas canvas, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        canvas.drawRoundRect(cx - 6.5f * d * s, cy - 8 * d * s, cx - 1.5f * d * s, cy + 8 * d * s,
                1.2f * d * s, 1.2f * d * s, p);
        canvas.drawRoundRect(cx + 1.5f * d * s, cy - 8 * d * s, cx + 6.5f * d * s, cy + 8 * d * s,
                1.2f * d * s, 1.2f * d * s, p);
    }

    private void iconPrev(Canvas canvas, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        path.reset();
        path.moveTo(cx - 2 * d * s, cy);
        path.lineTo(cx + 8 * d * s, cy - 7 * d * s);
        path.lineTo(cx + 8 * d * s, cy + 7 * d * s);
        path.close();
        canvas.drawPath(path, p);
        path.reset();
        path.moveTo(cx - 12 * d * s, cy);
        path.lineTo(cx - 2 * d * s, cy - 7 * d * s);
        path.lineTo(cx - 2 * d * s, cy + 7 * d * s);
        path.close();
        canvas.drawPath(path, p);
    }

    private void iconNext(Canvas canvas, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        path.reset();
        path.moveTo(cx + 12 * d * s, cy);
        path.lineTo(cx + 2 * d * s, cy - 7 * d * s);
        path.lineTo(cx + 2 * d * s, cy + 7 * d * s);
        path.close();
        canvas.drawPath(path, p);
        path.reset();
        path.moveTo(cx + 2 * d * s, cy);
        path.lineTo(cx - 8 * d * s, cy - 7 * d * s);
        path.lineTo(cx - 8 * d * s, cy + 7 * d * s);
        path.close();
        canvas.drawPath(path, p);
    }

    private String actionAt(float x, float y) {
        float w = getWidth();
        float cy = centerY();
        for (int i = 0; i < 4; i++) {
            float cx = centerX(i, w);
            float hit = (i == 1 ? 34 : 28) * d;
            if (Math.abs(x - cx) <= hit && Math.abs(y - cy) <= hit) return ACTIONS[i];
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pressedAction = actionAt(ev.getX(), ev.getY());
            invalidate();
            return pressedAction != null;
        }
        if (action == MotionEvent.ACTION_UP) {
            String act = pressedAction;
            pressedAction = null;
            invalidate();
            if (act != null && listener != null) listener.onAction(act);
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            pressedAction = null;
            invalidate();
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
