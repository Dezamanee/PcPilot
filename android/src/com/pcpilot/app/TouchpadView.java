package com.pcpilot.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

public class TouchpadView extends View {

    public interface Listener {
        void onMove(int dx, int dy);
        void onScroll(int delta);
        void onClick(String button);
        void onButton(String button, boolean down);
    }

    private static final float SENSITIVITY = 1.65f;
    private static final float SCROLL_STEP_DP = 26f;
    private static final int LONG_PRESS_MS = 450;
    private static final int TAP_MS = 450;

    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float density;
    private final float slop;

    private boolean pointerDown;
    private boolean dragArmed;
    private boolean dragActive;
    private boolean singleMoved;
    private boolean twoMoved;
    private int maxPointers;
    private long downTime;
    private long twoDownTime;
    private float downX, downY, lastX, lastY, scrollLastY;
    private float pendingDx, pendingDy, scrollAcc, scrollMovedPx;
    private boolean flushScheduled;

    private final Runnable flushRunnable = new Runnable() {
        @Override
        public void run() {
            flushScheduled = false;
            int dx = Math.round(pendingDx);
            int dy = Math.round(pendingDy);
            if (dx != 0 || dy != 0) {
                pendingDx -= dx;
                pendingDy -= dy;
                listener.onMove(dx, dy);
            }
            if (Math.abs(pendingDx) >= 1f || Math.abs(pendingDy) >= 1f) {
                scheduleFlush();
            }
        }
    };

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (pointerDown && !singleMoved && !dragActive && maxPointers == 1 && !twoMoved) {
                dragArmed = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        }
    };

    public TouchpadView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        density = context.getResources().getDisplayMetrics().density;
        slop = 14f * density;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(0xFF141B26);
        bg.setCornerRadius(24f * density);
        bg.setStroke(Math.max(1, Math.round(density)), 0xFF1F2A3A);
        setBackground(bg);
        setContentDescription("Тачпад");
    }

    private void scheduleFlush() {
        if (flushScheduled) return;
        flushScheduled = true;
        handler.postDelayed(flushRunnable, 16);
    }

    private void flushNow() {
        handler.removeCallbacks(flushRunnable);
        flushScheduled = false;
        int dx = Math.round(pendingDx);
        int dy = Math.round(pendingDy);
        pendingDx = 0f;
        pendingDy = 0f;
        if (dx != 0 || dy != 0) listener.onMove(dx, dy);
    }

    private static float avgY(MotionEvent event) {
        int n = event.getPointerCount();
        if (n <= 0) return 0f;
        int limit = Math.min(n, 2);
        float sum = 0f;
        for (int i = 0; i < limit; i++) sum += event.getY(i);
        return sum / limit;
    }

    private void syncRemainingPointer(MotionEvent event) {
        int actionIndex = event.getActionIndex();
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == actionIndex) continue;
            lastX = event.getX(i);
            lastY = event.getY(i);
            return;
        }
    }

    private void resetGesture() {
        pointerDown = false;
        dragArmed = false;
        dragActive = false;
        singleMoved = false;
        twoMoved = false;
        maxPointers = 0;
        scrollAcc = 0f;
        scrollMovedPx = 0f;
    }

    public void cancelGesture() {
        handler.removeCallbacks(longPressRunnable);
        handler.removeCallbacks(flushRunnable);
        flushScheduled = false;
        if (dragActive) {
            dragActive = false;
            listener.onButton("left", false);
        }
        pendingDx = 0f;
        pendingDy = 0f;
        resetGesture();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelGesture();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pointerDown = true;
                maxPointers = 1;
                singleMoved = false;
                twoMoved = false;
                dragArmed = false;
                dragActive = false;
                scrollAcc = 0f;
                scrollMovedPx = 0f;
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                downTime = System.currentTimeMillis();
                handler.removeCallbacks(longPressRunnable);
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS);
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
                maxPointers = Math.max(maxPointers, event.getPointerCount());
                if (dragActive) {
                    dragActive = false;
                    listener.onButton("left", false);
                }
                dragArmed = false;
                singleMoved = true;
                twoMoved = false;
                scrollAcc = 0f;
                scrollMovedPx = 0f;
                twoDownTime = System.currentTimeMillis();
                scrollLastY = avgY(event);
                handler.removeCallbacks(longPressRunnable);
                return true;

            case MotionEvent.ACTION_MOVE:
                int count = event.getPointerCount();
                if (count >= 2) {
                    float ay = avgY(event);
                    float dy = ay - scrollLastY;
                    scrollLastY = ay;
                    scrollMovedPx += Math.abs(dy);
                    if (scrollMovedPx > slop) twoMoved = true;
                    scrollAcc += dy;
                    float step = SCROLL_STEP_DP * density;
                    int notches = (int) (scrollAcc / step);
                    if (notches != 0) {
                        scrollAcc -= notches * step;
                        twoMoved = true;
                        listener.onScroll(notches * 120);
                    }
                    return true;
                }
                if (maxPointers >= 2) {
                    lastX = event.getX();
                    lastY = event.getY();
                    return true;
                }
                float x = event.getX();
                float y = event.getY();
                float dx = x - lastX;
                float dy = y - lastY;
                lastX = x;
                lastY = y;
                float dist = (float) Math.hypot(x - downX, y - downY);
                if (!singleMoved && dist > slop) {
                    singleMoved = true;
                    handler.removeCallbacks(longPressRunnable);
                    if (dragArmed) {
                        dragArmed = false;
                        dragActive = true;
                        listener.onButton("left", true);
                    }
                }
                if (singleMoved && (dx != 0f || dy != 0f)) {
                    pendingDx += dx * SENSITIVITY;
                    pendingDy += dy * SENSITIVITY;
                    scheduleFlush();
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
                syncRemainingPointer(event);
                return true;

            case MotionEvent.ACTION_UP:
                pointerDown = false;
                handler.removeCallbacks(longPressRunnable);
                long now = System.currentTimeMillis();
                long duration = now - downTime;
                if (dragActive) {
                    dragActive = false;
                    listener.onButton("left", false);
                    flushNow();
                    resetGesture();
                    return true;
                }
                if (dragArmed) {
                    dragArmed = false;
                    flushNow();
                    resetGesture();
                    return true;
                }
                if (maxPointers == 1 && !singleMoved && duration < TAP_MS) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    listener.onClick("left");
                } else if (maxPointers == 2 && !twoMoved && now - twoDownTime < TAP_MS + 150) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    listener.onClick("right");
                }
                flushNow();
                resetGesture();
                return true;

            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        float lineH = 24f * density;

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setColor(0xFF8B98A9);
        titlePaint.setTextSize(18f * scaled);
        titlePaint.setTypeface(Typeface.DEFAULT_BOLD);
        canvas.drawText("Тачпад", cx, cy - lineH * 2.7f, titlePaint);

        Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        hintPaint.setTextAlign(Paint.Align.CENTER);
        hintPaint.setColor(0xFF54606F);
        hintPaint.setTextSize(13f * scaled);
        String[] lines = {
                "Проводите пальцем — курсор",
                "Тап — ЛКМ · два пальца — ПКМ",
                "Два пальца вверх/вниз — прокрутка",
                "Удержание и свайп — перетаскивание"
        };
        float y = cy - lineH * 0.7f;
        for (String line : lines) {
            canvas.drawText(line, cx, y, hintPaint);
            y += lineH;
        }
    }
}
