package com.pcpilot.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class DashView extends View {

    public static class Tile {
        public String id;
        public String type;
        public String title;
        public String sub;
        public String arg;
        public int color;
    }

    public interface Listener {
        void onTileTap(String id);
        void onTileLong(String id);
    }

    private static class R {
        float x, y, w, h;
    }

    private static final int BG = 0xFF0B0D10;
    private static final int CARD = 0xFF171B22;
    private static final int STROKE = 0xFF252B34;
    private static final int TEXT = 0xFFF1F3F6;
    private static final int MUTED = 0xFF8A93A0;
    private static final int FAINT = 0xFF5A6472;
    private static final int ACCENT = 0xFFFF7A45;
    private static final int GREEN = 0xFF38D37B;
    private static final int RED = 0xFFFF5A4A;
    private static final int MIC_BG = 0xFF7A3B27;
    private static final int MIC_BG_MUTED = 0xFF3B2626;
    private static final int VOL_BG = 0xFF2A3024;

    private final float d;
    private final float spScale;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    private final Typeface regular = Typeface.DEFAULT;
    private final Path path = new Path();

    private final List<Tile> tiles = new ArrayList<>();
    private final Map<String, R> rects = new HashMap<>();
    private Listener listener;

    private float pad, gap, headerH;
    private float halfH;

    private boolean connected;
    private boolean obsConnected, obsStreaming, obsRecording, obsReplay;
    private String obsScene = "";
    private int cpuPct, gpuPct, gpuTemp = -1, memPct, pingMs = -1;
    private int volPct = 0, micPct = -1;
    private boolean volMuted, micMuted;
    private String weatherText = "—", weatherDesc = "Погода";
    private boolean shutdownScheduled;
    private int shutdownRemaining = 0;
    private int turnOffMinutes = 60;
    private final List<Float> fpsPoints = new ArrayList<>();

    private String dragId;
    private R dragRect;
    private float downY;
    private long downAt;
    private boolean draggingVol;

    public DashView(Context context) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
        spScale = context.getResources().getDisplayMetrics().scaledDensity;
        setBackgroundColor(BG);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setScenario(List<Tile> list) {
        tiles.clear();
        if (list != null) tiles.addAll(list);
        requestLayout();
        invalidate();
    }

    public void setStats(boolean connected, boolean obsConnected, boolean obsStreaming, boolean obsRecording,
                         boolean obsReplay, String obsScene, int cpuPct, int gpuPct, int gpuTemp, int memPct,
                         int pingMs, int volPct, boolean volMuted, int micPct, String weatherText,
                         String weatherDesc, boolean shutdownScheduled, int shutdownRemainingSec,
                         float gpuPoints, float cpuPoints) {
        this.connected = connected;
        this.obsConnected = obsConnected;
        this.obsStreaming = obsStreaming;
        this.obsRecording = obsRecording;
        this.obsReplay = obsReplay;
        this.obsScene = obsScene == null ? "" : obsScene;
        this.cpuPct = cpuPct;
        this.gpuPct = gpuPct;
        this.gpuTemp = gpuTemp;
        this.memPct = memPct;
        this.pingMs = pingMs;
        this.volPct = volPct;
        this.volMuted = volMuted;
        this.micPct = micPct;
        if (weatherText != null) this.weatherText = weatherText;
        if (weatherDesc != null) this.weatherDesc = weatherDesc;
        this.shutdownScheduled = shutdownScheduled;
        this.shutdownRemaining = shutdownRemainingSec;
        invalidate();
    }

    public void setMicMuted(boolean muted) {
        micMuted = muted;
        invalidate();
    }

    public void setTurnOffMinutes(int m) {
        turnOffMinutes = Math.max(1, m);
        invalidate();
    }

    public void addFpsPoint(float fps) {
        if (fpsPoints.size() >= 40) fpsPoints.remove(0);
        fpsPoints.add(fps);
        invalidate();
    }

    private boolean isWide(Tile t) {
        String id = t.id == null ? "" : t.id;
        return id.equals("fps") || id.equals("scene") || id.equals("sound") || id.equals("media");
    }

    private float tileHeight(Tile t) {
        String id = t.id == null ? "" : t.id;
        if (id.equals("fps")) return 168 * d;
        if (id.equals("scene")) return 138 * d;
        if (id.equals("sound")) return 128 * d;
        if (id.equals("media")) return 148 * d;
        return halfH;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int hSize = MeasureSpec.getSize(heightMeasureSpec);
        pad = 10 * d;
        gap = 8 * d;
        headerH = 30 * d;
        halfH = 122 * d;
        float innerW = w - 2 * pad;
        float halfW = (innerW - gap) / 2f;
        rects.clear();
        float y = headerH;
        int i = 0;
        while (i < tiles.size()) {
            Tile t = tiles.get(i);
            if (t.id == null || t.id.isEmpty()) { i++; continue; }
            if (isWide(t)) {
                R r = new R();
                r.x = pad; r.y = y; r.w = innerW; r.h = tileHeight(t);
                rects.put(t.id, r);
                y += r.h + gap;
                i++;
            } else {
                Tile t2 = null;
                if (i + 1 < tiles.size() && tiles.get(i + 1).id != null && !tiles.get(i + 1).id.isEmpty()
                        && !isWide(tiles.get(i + 1))) {
                    t2 = tiles.get(i + 1);
                }
                float hh = halfH;
                R r1 = new R();
                r1.x = pad; r1.y = y; r1.w = halfW; r1.h = hh;
                rects.put(t.id, r1);
                if (t2 != null) {
                    R r2 = new R();
                    r2.x = pad + halfW + gap; r2.y = y; r2.w = halfW; r2.h = hh;
                    rects.put(t2.id, r2);
                    i += 2;
                } else {
                    i++;
                }
                y += hh + gap;
            }
        }
        float total = y - gap + pad;
        int measuredH = (int) Math.ceil(total);
        if (hMode == MeasureSpec.EXACTLY && hSize > measuredH) measuredH = hSize;
        setMeasuredDimension(w, measuredH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawHeader(canvas);
        for (Tile t : tiles) {
            if (t.id == null) continue;
            R r = rects.get(t.id);
            if (r == null) continue;
            drawTile(canvas, t, r.x, r.y, r.w, r.h);
        }
    }

    private void txt(Canvas c, String s, float x, float y, float sizeSp, int color, boolean isBold) {
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(sizeSp * spScale);
        p.setColor(color);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s == null ? "" : s, x, y, p);
    }

    private void txtC(Canvas c, String s, float cx, float y, float sizeSp, int color, boolean isBold) {
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(sizeSp * spScale);
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s == null ? "" : s, cx, y, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    private void drawHeader(Canvas canvas) {
        float y = headerH - 9 * d;
        txt(canvas, "PcPilot", pad, y, 15, TEXT, true);
        String time = String.format(Locale.US, "%02d:%02d",
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY), Calendar.getInstance().get(Calendar.MINUTE));
        txt(canvas, time, pad + 62 * d, y, 12, MUTED, false);
        StringBuilder sb = new StringBuilder();
        if (gpuTemp >= 0) sb.append("GPU ").append(gpuTemp).append("°  ");
        if (cpuPct >= 0) sb.append("ЦП ").append(cpuPct).append("%  ");
        if (memPct > 0) sb.append("ОЗУ ").append(memPct).append("%  ");
        if (pingMs >= 0) sb.append("пинг ").append(pingMs).append(" мс");
        String stats = sb.toString().trim();
        p.setTypeface(regular);
        p.setTextSize(10 * spScale);
        p.setColor(connected ? MUTED : FAINT);
        float tw = p.measureText(stats);
        float maxX = getWidth() - pad - (connected ? 18 * d : 0);
        float sx = Math.max(pad + 112 * d, maxX - tw);
        canvas.drawText(stats, sx, y, p);
        if (connected) {
            p.setColor(GREEN);
            canvas.drawCircle(getWidth() - pad - 5 * d, y - 4 * d, 4 * d, p);
        }
    }

    private String curTime() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    private String curDate() {
        Calendar c = Calendar.getInstance();
        String[] days = {"вс", "пн", "вт", "ср", "чт", "пт", "сб"};
        String[] months = {"янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"};
        return days[c.get(Calendar.DAY_OF_WEEK) - 1] + ", "
                + c.get(Calendar.DAY_OF_MONTH) + " " + months[c.get(Calendar.MONTH)];
    }

    private void drawTile(Canvas canvas, Tile t, float x, float y, float w, float h) {
        String id = t.id == null ? "" : t.id;
        int bg = t.color == 0 ? CARD : t.color;
        if (id.equals("mic")) bg = micMuted ? MIC_BG_MUTED : MIC_BG;
        if (id.equals("vol") || id.equals("sound")) bg = VOL_BG;
        p.setStyle(Paint.Style.FILL);
        p.setColor(bg);
        canvas.drawRoundRect(x, y, x + w, y + h, 20 * d, 20 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1f);
        p.setColor(STROKE);
        canvas.drawRoundRect(x + 0.5f, y + 0.5f, x + w - 0.5f, y + h - 0.5f, 20 * d, 20 * d, p);
        p.setStyle(Paint.Style.FILL);

        float px = x + 12 * d;
        float bottom = y + h;

        if (id.equals("fps") || id.equals("game")) {
            String v = fpsPoints.isEmpty() ? "—" : String.valueOf(Math.round(fpsPoints.get(fpsPoints.size() - 1)));
            txt(canvas, v, px, y + 66 * d, 46, TEXT, true);
            txt(canvas, "кадров в секунду", px, y + 86 * d, 10, MUTED, false);
            drawSpark(canvas, x + 12 * d, bottom - 46 * d, w - 24 * d, 36 * d);
            return;
        }
        if (id.equals("gpu")) {
            txt(canvas, gpuPct + "%", px, y + 52 * d, 27, TEXT, true);
            txt(canvas, "Видеокарта", px, y + 72 * d, 10, MUTED, false);
            if (gpuTemp >= 0) txt(canvas, gpuTemp + "°", x + w - 30 * d, y + 26 * d, 11, MUTED, false);
            return;
        }
        if (id.equals("cpu")) {
            txt(canvas, cpuPct + "%", px, y + 52 * d, 27, TEXT, true);
            txt(canvas, "Процессор", px, y + 72 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("ping")) {
            txt(canvas, pingMs >= 0 ? pingMs + " мс" : "—", px, y + 52 * d, 26, TEXT, true);
            txt(canvas, "Пинг", px, y + 72 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("system")) {
            txt(canvas, memPct + "%", px, y + 52 * d, 27, TEXT, true);
            txt(canvas, "Система", px, y + 72 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("mic")) {
            float cx = x + w / 2f;
            float cy = y + 46 * d;
            p.setColor(0x33FFFFFF);
            canvas.drawCircle(cx, cy, 24 * d, p);
            drawMicGlyph(canvas, cx, cy);
            if (micMuted) {
                p.setColor(RED);
                canvas.drawCircle(x + w - 16 * d, y + 16 * d, 5 * d, p);
            }
            txtC(canvas, "Микрофон", cx, bottom - 14 * d, 11, TEXT, true);
            return;
        }
        if (id.equals("vol")) {
            txt(canvas, "Голос", px, y + 24 * d, 12, TEXT, true);
            txt(canvas, volMuted ? "выкл" : String.valueOf(volPct),
                    x + w - 14 * d, y + 34 * d, 22, TEXT, true);
            float tx0 = x + 14 * d;
            float tx1 = x + w - 14 * d;
            float ty = bottom - 34 * d;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x44FFFFFF);
            canvas.drawLine(tx0, ty, tx1, ty, p);
            float frac = Math.max(0f, Math.min(1f, volPct / 100f));
            float kx = tx0 + frac * (tx1 - tx0);
            p.setColor(volMuted ? MUTED : TEXT);
            canvas.drawLine(tx0, ty, kx, ty, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(TEXT);
            canvas.drawRoundRect(kx - 5 * d, ty - 10 * d, kx + 5 * d, ty + 10 * d, 4 * d, 4 * d, p);
            return;
        }
        if (id.equals("sound")) {
            txt(canvas, "Звук и OBS", px, y + 24 * d, 14, TEXT, true);
            txt(canvas, volMuted ? "Громкость: без звука" : "Громкость: " + volPct + "%",
                    px, y + 48 * d, 11, MUTED, false);
            String obsTxt = !obsConnected ? "OBS: ждём OBS…"
                    : (obsStreaming ? "OBS: в эфире" : (obsRecording ? "OBS: идёт запись" : "OBS: готов"));
            txt(canvas, obsTxt, px, y + 68 * d, 11, MUTED, false);
            txt(canvas, "нажмите, чтобы открыть раздел «Звук»", px, bottom - 12 * d, 10, FAINT, false);
            return;
        }
        if (id.equals("broadcast") || id.equals("record")) {
            boolean isStream = id.equals("broadcast");
            boolean on = isStream ? obsStreaming : obsRecording;
            float cx = x + w / 2f;
            float cy = y + 36 * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? (isStream ? ACCENT : RED) : 0xFF343A43);
            canvas.drawCircle(cx, cy, 19 * d, p);
            if (on) {
                p.setColor(TEXT);
                canvas.drawRoundRect(cx - 6 * d, cy - 6 * d, cx + 6 * d, cy + 6 * d, 2 * d, 2 * d, p);
            } else {
                p.setColor(TEXT);
                canvas.drawCircle(cx, cy, 6 * d, p);
            }
            txtC(canvas, on ? (isStream ? "Остановить эфир" : "Остановить запись")
                    : (isStream ? "Начать эфир" : "Запись"), cx, bottom - 30 * d, 11, TEXT, true);
            String subTxt = !obsConnected ? "ждём OBS…" : (on ? "нажмите, чтобы остановить" : "готово");
            txtC(canvas, subTxt, cx, bottom - 12 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("scene")) {
            txt(canvas, "Сцены OBS", px, y + 20 * d, 10, MUTED, false);
            if (!obsConnected) {
                txt(canvas, "ждём OBS…", px, y + 58 * d, 16, MUTED, false);
            } else {
                txt(canvas, obsScene == null || obsScene.isEmpty() ? "Выберите сцену" : obsScene,
                        px, y + 58 * d, 21, TEXT, true);
            }
            txt(canvas, "нажмите, чтобы переключить сцену", px, bottom - 12 * d, 10, FAINT, false);
            return;
        }
        if (id.equals("repeat")) {
            txt(canvas, "Повтор", px, y + 22 * d, 11, MUTED, false);
            p.setColor(obsReplay ? GREEN : MUTED);
            canvas.drawCircle(px + 5 * d, y + 44 * d, 4 * d, p);
            txt(canvas, obsReplay ? "вкл" : "выкл", px + 14 * d, y + 48 * d, 13, obsReplay ? GREEN : MUTED, true);
            txt(canvas, !obsConnected ? "ждём OBS…" : (obsReplay ? "нажмите: сохранить повтор" : "нажмите, чтобы включить"),
                    px, bottom - 12 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("media")) {
            txt(canvas, "♪", px, y + 34 * d, 24, TEXT, true);
            txt(canvas, "медиа-клавиши ПК", px + 32 * d, y + 28 * d, 11, MUTED, false);
            float cx = x + w / 2f;
            float by = bottom - 26 * d;
            txtC(canvas, "◀◀", cx - 60 * d, by + 5 * d, 13, MUTED, false);
            p.setColor(0xFF555B65);
            canvas.drawRoundRect(cx - 34 * d, by - 16 * d, cx + 34 * d, by + 16 * d, 16 * d, 16 * d, p);
            p.setColor(TEXT);
            path.reset();
            path.moveTo(cx - 6 * d, by - 8 * d);
            path.lineTo(cx - 6 * d, by + 8 * d);
            path.lineTo(cx + 9 * d, by);
            path.close();
            canvas.drawPath(path, p);
            txtC(canvas, "▶▶", cx + 60 * d, by + 5 * d, 13, MUTED, false);
            return;
        }
        if (id.equals("clock")) {
            txt(canvas, curTime(), px, y + 48 * d, 32, TEXT, true);
            txt(canvas, curDate(), px, y + 70 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("weather")) {
            txt(canvas, weatherText, px, y + 48 * d, 29, TEXT, true);
            txt(canvas, weatherDesc, px, y + 68 * d, 10, MUTED, false);
            return;
        }
        if (id.equals("screenshot")) { drawActionTile(canvas, "✂", "Снимок", "Win Shift S", x, y, w, h); return; }
        if (id.equals("lock")) { drawActionTile(canvas, "🔒", "Заблокировать", "Windows", x, y, w, h); return; }
        if (id.equals("turnoff")) {
            String big = "⏻";
            String sub = shutdownScheduled
                    ? ("через " + Math.max(1, (shutdownRemaining + 59) / 60) + " мин")
                    : ("через " + turnOffMinutes + " мин");
            txt(canvas, big, px, y + 42 * d, 22, TEXT, true);
            txt(canvas, "Выключить", px, bottom - 34 * d, 13, TEXT, true);
            txt(canvas, sub, px, bottom - 16 * d, 10, MUTED, false);
            if (shutdownScheduled) {
                p.setColor(ACCENT);
                canvas.drawCircle(x + w - 16 * d, y + 16 * d, 5 * d, p);
            }
            return;
        }
        if (id.equals("files")) { drawActionTile(canvas, "📋", "Файлы и буфер", "буфер обмена", x, y, w, h); return; }
        if (id.equals("touchpad")) { drawActionTile(canvas, "▢", "Тачпад", "раздел", x, y, w, h); return; }
        if (id.equals("chat")) { drawActionTile(canvas, "💬", "Чат", "скоро", x, y, w, h); return; }
        if (id.equals("hotkey")) { drawActionTile(canvas, "🏷", "Отметка", "Ctrl Alt M", x, y, w, h); return; }
        if (id.equals("prepare")) {
            txt(canvas, "Перед игрой", px, y + 26 * d, 14, TEXT, true);
            txt(canvas, "Закрыть лишнее и освободить память", px, y + 48 * d, 11, MUTED, false);
            txt(canvas, "нажмите, чтобы подготовить ПК", px, y + 68 * d, 10, FAINT, false);
            return;
        }
        if (t.type != null && t.type.equals("action")) {
            String glyph = id.startsWith("hk:") ? "🏷" : "▶";
            drawActionTile(canvas, glyph, t.title == null ? "" : t.title,
                    t.sub == null ? "" : t.sub, x, y, w, h);
            return;
        }
        drawActionTile(canvas, "›", t.title == null ? "" : t.title,
                t.sub == null ? "" : t.sub, x, y, w, h);
    }

    private void drawActionTile(Canvas canvas, String glyph, String title, String sub, float x, float y, float w, float h) {
        float px = x + 12 * d;
        float size = glyph != null && glyph.length() > 1 && Character.isLetterOrDigit(glyph.charAt(0)) ? 12 : 22;
        txt(canvas, glyph == null ? "" : glyph, px, y + 42 * d, size, 0xCCDDE3EA, false);
        txt(canvas, title == null ? "" : title, px, y + h - 32 * d, 13, TEXT, true);
        if (sub != null && !sub.isEmpty()) txt(canvas, sub, px, y + h - 14 * d, 10, MUTED, false);
    }

    private void drawMicGlyph(Canvas canvas, float cx, float cy) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(TEXT);
        canvas.drawRoundRect(cx - 4 * d, cy - 10 * d, cx + 4 * d, cy + 3 * d, 4 * d, 4 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        canvas.drawLine(cx, cy + 3 * d, cx, cy + 9 * d, p);
        canvas.drawLine(cx - 6 * d, cy + 9 * d, cx + 6 * d, cy + 9 * d, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawSpark(Canvas canvas, float x, float y, float w, float h) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * d);
        p.setColor(0x22FFFFFF);
        for (int i = 1; i <= 2; i++) {
            float yy = y + h * i / 3f;
            canvas.drawLine(x, yy, x + w, yy, p);
        }
        int n = fpsPoints.size();
        if (n < 2) { p.setStyle(Paint.Style.FILL); return; }
        float max = 1f;
        for (float v : fpsPoints) if (v > max) max = v;
        max = Math.max(60f, max * 1.15f);
        float stepX = w / 39f;
        float startX = x + w - (n - 1) * stepX;
        path.reset();
        path.moveTo(startX, y + h);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(ACCENT);
        float firstX = 0, firstY = 0, lastX = 0, lastY = 0;
        for (int i = 0; i < n; i++) {
            float v = Math.max(0f, Math.min(max, fpsPoints.get(i)));
            float px = startX + i * stepX;
            float py = y + h - (v / max) * h;
            if (i == 0) { firstX = px; firstY = py; path.moveTo(px, py); }
            else path.lineTo(px, py);
            lastX = px; lastY = py;
        }
        canvas.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private String findId(float tx, float ty) {
        for (Tile t : tiles) {
            if (t.id == null) continue;
            R r = rects.get(t.id);
            if (r == null) continue;
            if (tx >= r.x && tx <= r.x + r.w && ty >= r.y && ty <= r.y + r.h) return t.id;
        }
        return null;
    }

    private void updateVolFromTouch(float tx) {
        if (dragRect == null) return;
        float tx0 = dragRect.x + 14 * d;
        float tx1 = dragRect.x + dragRect.w - 14 * d;
        float f = (tx - tx0) / Math.max(1f, tx1 - tx0);
        int v = Math.max(0, Math.min(100, Math.round(f * 100f)));
        volPct = v;
        volMuted = false;
        if (listener != null) listener.onTileTap("__vol:" + dragId + ":" + v);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float tx = ev.getX();
        float ty = ev.getY();
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downAt = System.currentTimeMillis();
            downY = ty;
            dragId = findId(tx, ty);
            dragRect = dragId == null ? null : rects.get(dragId);
            draggingVol = "vol".equals(dragId);
            if (draggingVol) {
                updateVolFromTouch(tx);
                return true;
            }
            return dragId != null;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (draggingVol) {
                updateVolFromTouch(tx);
                return true;
            }
            return dragId != null;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (draggingVol) {
                draggingVol = false;
                dragId = null;
                return true;
            }
            if (dragId != null) {
                String id = dragId;
                dragId = null;
                if (action == MotionEvent.ACTION_UP && listener != null) {
                    long dur = System.currentTimeMillis() - downAt;
                    if (dur >= 600) listener.onTileLong(id);
                    else listener.onTileTap(id);
                }
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
