package com.pcpilot.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
    private static final int ICON = 0xFFDDE3EA;

    private final float d;
    private final float spScale;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    private final Typeface regular = Typeface.DEFAULT;
    private final Path path = new Path();
    private final RectF rectF = new RectF();

    private final List<Tile> tiles = new ArrayList<>();
    private final Map<String, R> rects = new HashMap<>();
    private Listener listener;

    private float pad, gap, headerH, halfH;

    private boolean connected;
    private boolean obsConnected, obsStreaming, obsRecording, obsReplay;
    private String obsScene = "";
    private int cpuPct, gpuPct, gpuTemp = -1, memPct, pingMs = -1;
    private int volPct = 0, micPct = -1;
    private boolean volMuted, micMuted;
    private String weatherText = "—", weatherDesc = "Погода";
    private boolean shutdownScheduled;
    private int shutdownRemaining = 0;
    private boolean mediaAvailable;
    private String mediaStatus = "none";
    private String mediaTitle = "";
    private String mediaArtist = "";
    private long mediaPosMs = 0;
    private long mediaDurMs = 0;
    private int turnOffMinutes = 60;
    private final List<Float> fpsPoints = new ArrayList<>();

    private String dragId;
    private R dragRect;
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

    public void setMediaState(boolean available, String status, String title, String artist,
                              long posMs, long durMs) {
        mediaAvailable = available;
        mediaStatus = status == null ? "none" : status;
        mediaTitle = title == null ? "" : title;
        mediaArtist = artist == null ? "" : artist;
        mediaPosMs = Math.max(0, posMs);
        mediaDurMs = Math.max(0, durMs);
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
        headerH = 32 * d;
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
                R r1 = new R();
                r1.x = pad; r1.y = y; r1.w = halfW; r1.h = halfH;
                rects.put(t.id, r1);
                if (t2 != null) {
                    R r2 = new R();
                    r2.x = pad + halfW + gap; r2.y = y; r2.w = halfW; r2.h = halfH;
                    rects.put(t2.id, r2);
                    i += 2;
                } else {
                    i++;
                }
                y += halfH + gap;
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

    // ---------- текст с подгонкой ----------

    private float measure(String s, float sp, boolean isBold) {
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(sp * spScale);
        return p.measureText(s == null ? "" : s);
    }

    private String fitString(String s, float baseSp, float maxW, boolean isBold) {
        if (s == null) s = "";
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(baseSp * spScale);
        if (p.measureText(s) <= maxW) return s;
        String ell = "…";
        int end = s.length();
        while (end > 0 && p.measureText(s.substring(0, end) + ell) > maxW) end--;
        return s.substring(0, end) + ell;
    }

    private void txt(Canvas c, String s, float x, float y, float sizeSp, int color, boolean isBold) {
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(sizeSp * spScale);
        p.setColor(color);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s == null ? "" : s, x, y, p);
    }

    private void txtFit(Canvas c, String s, float x, float y, float baseSp, float minSp, float maxW,
                        int color, boolean isBold) {
        if (s == null) s = "";
        float size = baseSp;
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(size * spScale);
        while (size > minSp && p.measureText(s) > maxW) {
            size -= 1f;
            p.setTextSize(size * spScale);
        }
        if (p.measureText(s) > maxW) s = fitString(s, size, maxW, isBold);
        p.setColor(color);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s, x, y, p);
    }

    private void txtCFit(Canvas c, String s, float cx, float y, float baseSp, float minSp, float maxW,
                         int color, boolean isBold) {
        if (s == null) s = "";
        float size = baseSp;
        p.setTypeface(isBold ? bold : regular);
        p.setTextSize(size * spScale);
        while (size > minSp && p.measureText(s) > maxW) {
            size -= 1f;
            p.setTextSize(size * spScale);
        }
        if (p.measureText(s) > maxW) s = fitString(s, size, maxW, isBold);
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s, cx, y, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    private void drawHeader(Canvas canvas) {
        float y = headerH - 9 * d;
        txt(canvas, "PcPilot", pad, y, 15, TEXT, true);
        String time = String.format(Locale.US, "%02d:%02d",
                Calendar.getInstance().get(Calendar.HOUR_OF_DAY), Calendar.getInstance().get(Calendar.MINUTE));
        txt(canvas, time, pad + 62 * d, y, 12, MUTED, false);

        float leftEdge = pad + 112 * d;
        float rightEdge = getWidth() - pad - (connected ? 16 * d : 0);
        float avail = Math.max(40 * d, rightEdge - leftEdge);
        String[] parts = {
                gpuTemp >= 0 ? "GPU " + gpuTemp + "°" : "",
                cpuPct > 0 ? "ЦП " + cpuPct + "%" : "",
                memPct > 0 ? "ОЗУ " + memPct + "%" : "",
                pingMs >= 0 ? "пинг " + pingMs + " мс" : ""
        };
        float size = 10f;
        String stats = joinParts(parts);
        while (size > 7.5f && measure(stats, size, false) > avail) {
            size -= 0.5f;
        }
        if (measure(stats, size, false) > avail) {
            for (int i = parts.length - 1; i >= 0 && measure(stats, size, false) > avail; i--) {
                parts[i] = "";
                stats = joinParts(parts);
            }
        }
        if (!stats.isEmpty()) {
            p.setTypeface(regular);
            p.setTextSize(size * spScale);
            p.setColor(connected ? MUTED : FAINT);
            float tw = p.measureText(stats);
            canvas.drawText(stats, rightEdge - tw, y, p);
        }
        if (connected) {
            p.setColor(GREEN);
            canvas.drawCircle(getWidth() - pad - 5 * d, y - 4 * d, 4 * d, p);
        }
    }

    private static String joinParts(String[] parts) {
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append("  ");
            sb.append(s);
        }
        return sb.toString();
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

    // ---------- рисование плиток ----------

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

        int save = canvas.save();
        path.reset();
        rectF.set(x + 1, y + 1, x + w - 1, y + h - 1);
        path.addRoundRect(rectF, 19 * d, 19 * d, Path.Direction.CW);
        canvas.clipPath(path);

        drawTileContent(canvas, t, id, x, y, w, h);

        canvas.restoreToCount(save);
    }

    private void drawTileContent(Canvas canvas, Tile t, String id, float x, float y, float w, float h) {
        float px = x + 14 * d;
        float bottom = y + h;
        float maxW = w - 28 * d;
        float cx = x + w / 2f;

        if (id.equals("fps") || id.equals("game")) {
            String v = fpsPoints.isEmpty() ? "—" : String.valueOf(Math.round(fpsPoints.get(fpsPoints.size() - 1)));
            txtFit(canvas, v, px, y + 66 * d, 46, 26, maxW * 0.5f, TEXT, true);
            txtFit(canvas, "кадров в секунду", px, y + 86 * d, 10, 8, maxW, MUTED, false);
            drawSpark(canvas, x + 14 * d, bottom - 48 * d, w - 28 * d, 36 * d);
            return;
        }
        if (id.equals("gpu")) {
            txtFit(canvas, gpuPct + "%", px, y + 52 * d, 27, 17, maxW, TEXT, true);
            txtFit(canvas, "Видеокарта", px, y + 72 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("cpu")) {
            txtFit(canvas, cpuPct + "%", px, y + 52 * d, 27, 17, maxW, TEXT, true);
            txtFit(canvas, "Процессор", px, y + 72 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("ping")) {
            txtFit(canvas, pingMs >= 0 ? pingMs + " мс" : "—", px, y + 52 * d, 26, 16, maxW, TEXT, true);
            txtFit(canvas, "Пинг", px, y + 72 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("system")) {
            txtFit(canvas, memPct + "%", px, y + 52 * d, 27, 17, maxW, TEXT, true);
            txtFit(canvas, "Система", px, y + 72 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("mic")) {
            float cy = y + 48 * d;
            fillStyle(0x33FFFFFF);
            canvas.drawCircle(cx, cy, 24 * d, p);
            iconMic(canvas, cx, cy, micMuted);
            if (micMuted) {
                fillStyle(RED);
                canvas.drawCircle(x + w - 16 * d, y + 16 * d, 5 * d, p);
            }
            txtCFit(canvas, "Микрофон", cx, bottom - 13 * d, 11, 8, w - 20 * d, TEXT, true);
            return;
        }
        if (id.equals("vol")) {
            txtFit(canvas, "Голос", px, y + 24 * d, 12, 9, maxW * 0.6f, TEXT, true);
            txtFit(canvas, volMuted ? "выкл" : String.valueOf(volPct),
                    cx, y + 38 * d, 20, 12, maxW - measure("Голос", 12, true) - 10 * d, TEXT, true);
            float tx0 = x + 16 * d;
            float tx1 = x + w - 16 * d;
            float ty = bottom - 34 * d;
            strokeStyle(5, 0x44FFFFFF);
            canvas.drawLine(tx0, ty, tx1, ty, p);
            float frac = Math.max(0f, Math.min(1f, volPct / 100f));
            float kx = tx0 + frac * (tx1 - tx0);
            strokeStyle(5, volMuted ? MUTED : TEXT);
            canvas.drawLine(tx0, ty, kx, ty, p);
            fillStyle(TEXT);
            p.setStrokeCap(Paint.Cap.BUTT);
            canvas.drawRoundRect(kx - 5 * d, ty - 10 * d, kx + 5 * d, ty + 10 * d, 4 * d, 4 * d, p);
            return;
        }
        if (id.equals("sound")) {
            txtFit(canvas, "Звук и OBS", px, y + 24 * d, 14, 10, maxW, TEXT, true);
            txtFit(canvas, volMuted ? "Громкость: без звука" : "Громкость: " + volPct + "%",
                    px, y + 48 * d, 11, 8, maxW, MUTED, false);
            String obsTxt = !obsConnected ? "OBS: ждём OBS…"
                    : (obsStreaming ? "OBS: в эфире" : (obsRecording ? "OBS: идёт запись" : "OBS: готов"));
            txtFit(canvas, obsTxt, px, y + 68 * d, 11, 8, maxW, MUTED, false);
            txtFit(canvas, "нажмите, чтобы открыть раздел «Звук»", px, bottom - 12 * d, 10, 8, maxW, FAINT, false);
            return;
        }
        if (id.equals("broadcast") || id.equals("record")) {
            boolean isStream = id.equals("broadcast");
            boolean on = isStream ? obsStreaming : obsRecording;
            float cy = y + 38 * d;
            fillStyle(on ? (isStream ? ACCENT : RED) : 0xFF343A43);
            canvas.drawCircle(cx, cy, 19 * d, p);
            fillStyle(TEXT);
            if (on) {
                canvas.drawRoundRect(cx - 6 * d, cy - 6 * d, cx + 6 * d, cy + 6 * d, 2 * d, 2 * d, p);
            } else {
                canvas.drawCircle(cx, cy, 6 * d, p);
            }
            txtCFit(canvas, on ? (isStream ? "Остановить эфир" : "Остановить запись")
                    : (isStream ? "Начать эфир" : "Запись"), cx, bottom - 30 * d, 11, 8, w - 16 * d, TEXT, true);
            String subTxt = !obsConnected ? "ждём OBS…" : (on ? "нажмите, чтобы остановить" : "готово");
            txtCFit(canvas, subTxt, cx, bottom - 12 * d, 10, 7.5f, w - 16 * d, MUTED, false);
            return;
        }
        if (id.equals("scene")) {
            txtFit(canvas, "Сцены OBS", px, y + 20 * d, 10, 8, maxW, MUTED, false);
            if (!obsConnected) {
                txtFit(canvas, "ждём OBS…", px, y + 58 * d, 16, 11, maxW, MUTED, false);
            } else {
                txtFit(canvas, obsScene == null || obsScene.isEmpty() ? "Выберите сцену" : obsScene,
                        px, y + 58 * d, 21, 12, maxW, TEXT, true);
            }
            txtFit(canvas, "нажмите, чтобы переключить сцену", px, bottom - 12 * d, 10, 8, maxW, FAINT, false);
            return;
        }
        if (id.equals("repeat")) {
            txtFit(canvas, "Повтор", px, y + 22 * d, 11, 8, maxW, MUTED, false);
            fillStyle(obsReplay ? GREEN : MUTED);
            canvas.drawCircle(px + 5 * d, y + 42 * d, 4 * d, p);
            txtFit(canvas, obsReplay ? "вкл" : "выкл", px + 14 * d, y + 46 * d, 13, 9,
                    maxW - 20 * d, obsReplay ? GREEN : MUTED, true);
            txtFit(canvas, !obsConnected ? "ждём OBS…" : (obsReplay ? "нажмите: сохранить повтор" : "нажмите, чтобы включить"),
                    px, bottom - 12 * d, 10, 7.5f, maxW, MUTED, false);
            return;
        }
        if (id.equals("media")) {
            iconMusic(canvas, x + 32 * d, y + 36 * d, 1.2f, TEXT);
            String line1 = mediaTitle.isEmpty() ? "Плеер" : mediaTitle;
            String line2 = mediaTitle.isEmpty()
                    ? "медиа-клавиши ПК"
                    : (mediaArtist.isEmpty() ? "сейчас играет" : mediaArtist);
            txtFit(canvas, line1, px + 54 * d, y + 28 * d, 14, 9, w - 54 * d - 14 * d, TEXT, true);
            txtFit(canvas, line2, px + 54 * d, y + 46 * d, 10, 8, w - 54 * d - 14 * d, MUTED, false);
            if (mediaDurMs > 0) {
                float ptx0 = px + 54 * d;
                float ptx1 = x + w - 14 * d;
                float pty = y + 60 * d;
                strokeStyle(3, 0x33FFFFFF);
                canvas.drawLine(ptx0, pty, ptx1, pty, p);
                float frac = Math.max(0f, Math.min(1f, (float) mediaPosMs / (float) mediaDurMs));
                if (frac > 0.01f) {
                    strokeStyle(3, ACCENT);
                    canvas.drawLine(ptx0, pty, ptx0 + (ptx1 - ptx0) * frac, pty, p);
                }
            }
            float by = bottom - 36 * d;
            float b1 = cx - 96 * d;
            float b2 = cx - 32 * d;
            float b3 = cx + 32 * d;
            float b4 = cx + 96 * d;
            boolean playing = "playing".equals(mediaStatus);
            // назад
            fillStyle(0xFF2A3038);
            canvas.drawCircle(b1, by, 18 * d, p);
            iconPrev(canvas, b1, by, 0.72f, TEXT);
            // пауза/продолжить
            fillStyle(playing ? ACCENT : 0xFF4B525C);
            canvas.drawRoundRect(b2 - 27 * d, by - 18 * d, b2 + 27 * d, by + 18 * d,
                    18 * d, 18 * d, p);
            if (playing) iconPause(canvas, b2, by, 0.9f, 0xFF171B22);
            else iconPlay(canvas, b2, by, 0.9f, TEXT);
            // стоп
            fillStyle(0xFF2A3038);
            canvas.drawCircle(b3, by, 18 * d, p);
            fillStyle(TEXT);
            canvas.drawRoundRect(b3 - 5.2f * d, by - 5.2f * d, b3 + 5.2f * d, by + 5.2f * d,
                    1.4f * d, 1.4f * d, p);
            // следующий трек
            fillStyle(0xFF2A3038);
            canvas.drawCircle(b4, by, 18 * d, p);
            iconNext(canvas, b4, by, 0.72f, TEXT);
            return;
        }
        if (id.equals("clock")) {
            txtFit(canvas, curTime(), px, y + 48 * d, 32, 20, maxW, TEXT, true);
            txtFit(canvas, curDate(), px, y + 70 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("weather")) {
            txtFit(canvas, weatherText, px, y + 48 * d, 29, 18, maxW, TEXT, true);
            txtFit(canvas, weatherDesc, px, y + 68 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("screenshot")) {
            iconScreenshot(canvas, px + 13 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Снимок", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            txtFit(canvas, "Win Shift S", px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("lock")) {
            iconLock(canvas, px + 12 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Заблокировать", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            txtFit(canvas, "Windows", px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("turnoff")) {
            iconPower(canvas, px + 12 * d, y + 34 * d, 1.0f, ICON);
            txtFit(canvas, "Выключить", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            String sub = shutdownScheduled
                    ? ("через " + Math.max(1, (shutdownRemaining + 59) / 60) + " мин")
                    : ("через " + turnOffMinutes + " мин");
            txtFit(canvas, sub, px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            if (shutdownScheduled) {
                fillStyle(ACCENT);
                canvas.drawCircle(x + w - 16 * d, y + 16 * d, 5 * d, p);
            }
            return;
        }
        if (id.equals("files")) {
            iconClipboard(canvas, px + 12 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Файлы и буфер", px, bottom - 34 * d, 13, 8.5f, maxW, TEXT, true);
            txtFit(canvas, "буфер обмена", px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("touchpad")) {
            iconTouchpad(canvas, px + 13 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Тачпад", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            txtFit(canvas, "управление курсором", px, bottom - 16 * d, 10, 7.5f, maxW, MUTED, false);
            return;
        }
        if (id.equals("chat")) {
            iconChat(canvas, px + 13 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Чат", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            txtFit(canvas, "скоро", px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("hotkey")) {
            iconFlag(canvas, px + 12 * d, y + 36 * d, 1.0f, ICON);
            txtFit(canvas, "Отметка", px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
            txtFit(canvas, "Ctrl Alt M", px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
            return;
        }
        if (id.equals("prepare")) {
            iconPrepare(canvas, px + 12 * d, y + 34 * d, 1.0f, ICON);
            txtFit(canvas, "Перед игрой", px, y + 78 * d, 14, 10, maxW, TEXT, true);
            txtFit(canvas, "Закрыть лишнее и освободить память", px, y + 98 * d, 11, 8, maxW, MUTED, false);
            txtFit(canvas, "нажмите, чтобы подготовить ПК", px, y + 116 * d, 10, 8, maxW, FAINT, false);
            return;
        }
        if (t.type != null && t.type.equals("action")) {
            if (id.startsWith("hk:")) {
                iconKeyboard(canvas, px + 13 * d, y + 36 * d, 1.0f, ICON);
            } else {
                fillStyle(ICON);
                canvas.drawCircle(px + 13 * d, y + 36 * d, 13 * d, p);
                fillStyle(CARD);
                path.reset();
                path.moveTo(px + 9 * d, y + 29 * d);
                path.lineTo(px + 9 * d, y + 43 * d);
                path.lineTo(px + 20 * d, y + 36 * d);
                path.close();
                canvas.drawPath(path, p);
            }
            txtFit(canvas, t.title == null ? "" : t.title, px, bottom - 34 * d, 13, 8, maxW, TEXT, true);
            txtFit(canvas, t.sub == null ? "" : t.sub, px, bottom - 16 * d, 10, 7.5f, maxW, MUTED, false);
            return;
        }
        // Раздел
        iconChevron(canvas, px + 12 * d, y + 36 * d, 1.0f, ICON);
        txtFit(canvas, t.title == null ? "" : t.title, px, bottom - 34 * d, 13, 9, maxW, TEXT, true);
        txtFit(canvas, t.sub == null ? "" : t.sub, px, bottom - 16 * d, 10, 8, maxW, MUTED, false);
    }

    private void drawSpark(Canvas canvas, float x, float y, float w, float h) {
        strokeStyle(1, 0x22FFFFFF);
        for (int i = 1; i <= 2; i++) {
            float yy = y + h * i / 3f;
            canvas.drawLine(x, yy, x + w, yy, p);
        }
        int n = fpsPoints.size();
        if (n < 2) return;
        float max = 60f;
        for (float v : fpsPoints) if (v > max) max = v;
        max = max * 1.15f;
        float stepX = w / 39f;
        float startX = x + w - (n - 1) * stepX;
        path.reset();
        strokeStyle(2, ACCENT);
        for (int i = 0; i < n; i++) {
            float v = Math.max(0f, Math.min(max, fpsPoints.get(i)));
            float px = startX + i * stepX;
            float py = y + h - (v / max) * h;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        canvas.drawPath(path, p);
        fillStyle(ACCENT);
    }

    // ---------- иконки (векторные) ----------

    private void fillStyle(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    private void strokeStyle(float widthDp, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(widthDp * d);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
    }

    private void iconMic(Canvas canvas, float cx, float cy, boolean muted) {
        fillStyle(TEXT);
        canvas.drawRoundRect(cx - 4.5f * d, cy - 11 * d, cx + 4.5f * d, cy + 3 * d,
                4.5f * d, 4.5f * d, p);
        strokeStyle(2, TEXT);
        rectF.set(cx - 9 * d, cy - 4 * d, cx + 9 * d, cy + 7 * d);
        canvas.drawArc(rectF, 0, 180, false, p);
        canvas.drawLine(cx, cy + 7 * d, cx, cy + 11 * d, p);
        canvas.drawLine(cx - 6 * d, cy + 11 * d, cx + 6 * d, cy + 11 * d, p);
        if (muted) {
            strokeStyle(2.4f, RED);
            canvas.drawLine(cx - 10 * d, cy - 10 * d, cx + 10 * d, cy + 11 * d, p);
        }
    }

    private void iconMusic(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2.2f * s, color);
        fillStyle(color);
        float r = 4.2f * d * s;
        canvas.drawCircle(cx - 7 * d * s, cy + 8 * d * s, r, p);
        canvas.drawCircle(cx + 7 * d * s, cy + 5 * d * s, r, p);
        strokeStyle(2.2f * s, color);
        canvas.drawLine(cx - 3 * d * s, cy + 8 * d * s, cx - 3 * d * s, cy - 10 * d * s, p);
        canvas.drawLine(cx + 11 * d * s, cy + 5 * d * s, cx + 11 * d * s, cy - 13 * d * s, p);
        canvas.drawLine(cx - 3 * d * s, cy - 10 * d * s, cx + 11 * d * s, cy - 13 * d * s, p);
    }

    private void iconPlay(Canvas canvas, float cx, float cy, float s, int color) {
        fillStyle(color);
        path.reset();
        path.moveTo(cx - 6 * d * s, cy - 9 * d * s);
        path.lineTo(cx - 6 * d * s, cy + 9 * d * s);
        path.lineTo(cx + 9 * d * s, cy);
        path.close();
        canvas.drawPath(path, p);
    }

    private void iconPause(Canvas canvas, float cx, float cy, float s, int color) {
        fillStyle(color);
        canvas.drawRoundRect(cx - 6.5f * d * s, cy - 8 * d * s, cx - 1.5f * d * s, cy + 8 * d * s,
                1.2f * d * s, 1.2f * d * s, p);
        canvas.drawRoundRect(cx + 1.5f * d * s, cy - 8 * d * s, cx + 6.5f * d * s, cy + 8 * d * s,
                1.2f * d * s, 1.2f * d * s, p);
    }

    private void iconPrev(Canvas canvas, float cx, float cy, float s, int color) {
        fillStyle(color);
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
        fillStyle(color);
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

    private void iconScreenshot(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2 * s, color);
        float a = 11 * d * s;
        float b = 5 * d * s;
        // уголки рамки
        canvas.drawLine(cx - a, cy - a + b, cx - a, cy - a, p);
        canvas.drawLine(cx - a, cy - a, cx - a + b, cy - a, p);
        canvas.drawLine(cx + a - b, cy - a, cx + a, cy - a, p);
        canvas.drawLine(cx + a, cy - a, cx + a, cy - a + b, p);
        canvas.drawLine(cx - a, cy + a - b, cx - a, cy + a, p);
        canvas.drawLine(cx - a, cy + a, cx - a + b, cy + a, p);
        canvas.drawLine(cx + a - b, cy + a, cx + a, cy + a, p);
        canvas.drawLine(cx + a, cy + a, cx + a, cy + a - b, p);
        strokeStyle(1.6f * s, color);
        canvas.drawLine(cx - 5 * d * s, cy + 5 * d * s, cx + 5 * d * s, cy - 5 * d * s, p);
    }

    private void iconLock(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2 * s, color);
        rectF.set(cx - 7 * d * s, cy - 12 * d * s, cx + 7 * d * s, cy + 1 * d * s);
        canvas.drawArc(rectF, 180, 180, false, p);
        fillStyle(color);
        canvas.drawRoundRect(cx - 10 * d * s, cy - 2 * d * s, cx + 10 * d * s, cy + 11 * d * s,
                3 * d * s, 3 * d * s, p);
        fillStyle(CARD);
        canvas.drawCircle(cx, cy + 4 * d * s, 1.9f * d * s, p);
        canvas.drawRect(cx - 0.9f * d * s, cy + 4 * d * s, cx + 0.9f * d * s, cy + 8 * d * s, p);
    }

    private void iconPower(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2 * s, color);
        rectF.set(cx - 9 * d * s, cy - 8 * d * s, cx + 9 * d * s, cy + 10 * d * s);
        canvas.drawArc(rectF, -55, 290, false, p);
        canvas.drawLine(cx, cy - 11 * d * s, cx, cy + 1 * d * s, p);
    }

    private void iconClipboard(Canvas canvas, float cx, float cy, float s, int color) {
        fillStyle(color);
        canvas.drawRoundRect(cx - 9 * d * s, cy - 8 * d * s, cx + 9 * d * s, cy + 11 * d * s,
                2.6f * d * s, 2.6f * d * s, p);
        fillStyle(0xFF171B22);
        canvas.drawRoundRect(cx - 6.6f * d * s, cy - 4.4f * d * s, cx + 6.6f * d * s, cy + 8.6f * d * s,
                1.6f * d * s, 1.6f * d * s, p);
        fillStyle(color);
        canvas.drawRoundRect(cx - 4.4f * d * s, cy - 11.5f * d * s, cx + 4.4f * d * s, cy - 6 * d * s,
                2 * d * s, 2 * d * s, p);
        fillStyle(0xFF171B22);
        canvas.drawRoundRect(cx - 4 * d * s, cy - 1.2f * d * s, cx + 4 * d * s, cy + 0.6f * d * s,
                0.9f * d * s, 0.9f * d * s, p);
        canvas.drawRoundRect(cx - 4 * d * s, cy + 2.4f * d * s, cx + 4 * d * s, cy + 4.2f * d * s,
                0.9f * d * s, 0.9f * d * s, p);
        canvas.drawRoundRect(cx - 4 * d * s, cy + 6f * d * s, cx + 1 * d * s, cy + 7.8f * d * s,
                0.9f * d * s, 0.9f * d * s, p);
    }

    private void iconTouchpad(Canvas canvas, float cx, float cy, float s, int color) {
        fillStyle(color);
        canvas.drawRoundRect(cx - 10.5f * d * s, cy - 11.5f * d * s, cx + 10.5f * d * s, cy + 11.5f * d * s,
                4.2f * d * s, 4.2f * d * s, p);
        fillStyle(0xFF171B22);
        canvas.drawRoundRect(cx - 7.6f * d * s, cy - 8.6f * d * s, cx + 7.6f * d * s, cy + 8.6f * d * s,
                2.4f * d * s, 2.4f * d * s, p);
        fillStyle(color);
        canvas.drawCircle(cx, cy - 0.5f * d * s, 2.7f * d * s, p);
        canvas.drawRoundRect(cx - 1.4f * d * s, cy - 0.5f * d * s, cx + 1.4f * d * s, cy + 6f * d * s,
                1.4f * d * s, 1.4f * d * s, p);
    }

    private void iconChat(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(1.8f * s, color);
        rectF.set(cx - 11 * d * s, cy - 10 * d * s, cx + 11 * d * s, cy + 6 * d * s);
        canvas.drawRoundRect(rectF, 5 * d * s, 5 * d * s, p);
        canvas.drawLine(cx - 5 * d * s, cy + 6 * d * s, cx - 7 * d * s, cy + 11 * d * s, p);
        canvas.drawLine(cx - 7 * d * s, cy + 11 * d * s, cx, cy + 6 * d * s, p);
        fillStyle(color);
        canvas.drawCircle(cx - 5 * d * s, cy - 2 * d * s, 1.5f * d * s, p);
        canvas.drawCircle(cx, cy - 2 * d * s, 1.5f * d * s, p);
        canvas.drawCircle(cx + 5 * d * s, cy - 2 * d * s, 1.5f * d * s, p);
    }

    private void iconFlag(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2 * s, color);
        canvas.drawLine(cx - 7 * d * s, cy - 11 * d * s, cx - 7 * d * s, cy + 11 * d * s, p);
        fillStyle(color);
        path.reset();
        path.moveTo(cx - 6 * d * s, cy - 10 * d * s);
        path.lineTo(cx + 10 * d * s, cy - 6 * d * s);
        path.lineTo(cx - 6 * d * s, cy);
        path.close();
        canvas.drawPath(path, p);
        canvas.drawRect(cx - 7 * d * s, cy - 10 * d * s, cx - 5 * d * s, cy, p);
    }

    private void iconKeyboard(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(1.8f * s, color);
        rectF.set(cx - 11 * d * s, cy - 8 * d * s, cx + 11 * d * s, cy + 8 * d * s);
        canvas.drawRoundRect(rectF, 3 * d * s, 3 * d * s, p);
        fillStyle(color);
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 4; c++) {
                float kx = cx - 7.5f * d * s + c * 5 * d * s;
                float ky = cy - 3.5f * d * s + r * 5 * d * s;
                canvas.drawCircle(kx, ky, 1.2f * d * s, p);
            }
        }
        canvas.drawRoundRect(cx - 4 * d * s, cy + 5.5f * d * s, cx + 4 * d * s, cy + 7 * d * s, 1 * d, 1 * d, p);
    }

    private void iconChevron(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2.2f * s, color);
        path.reset();
        path.moveTo(cx - 4 * d * s, cy - 8 * d * s);
        path.lineTo(cx + 4 * d * s, cy);
        path.lineTo(cx - 4 * d * s, cy + 8 * d * s);
        canvas.drawPath(path, p);
    }

    private void iconPrepare(Canvas canvas, float cx, float cy, float s, int color) {
        strokeStyle(2 * s, color);
        rectF.set(cx - 9 * d * s, cy - 9 * d * s, cx + 9 * d * s, cy + 9 * d * s);
        canvas.drawRoundRect(rectF, 4 * d * s, 4 * d * s, p);
        // молния
        fillStyle(color);
        path.reset();
        path.moveTo(cx + 2 * d * s, cy - 7 * d * s);
        path.lineTo(cx - 4 * d * s, cy + 1 * d * s);
        path.lineTo(cx, cy + 1 * d * s);
        path.lineTo(cx - 2 * d * s, cy + 7 * d * s);
        path.lineTo(cx + 4 * d * s, cy - 1 * d * s);
        path.lineTo(cx, cy - 1 * d * s);
        path.close();
        canvas.drawPath(path, p);
    }

    // ---------- касания ----------

    private String findId(float tx, float ty) {
        for (Tile t : tiles) {
            if (t.id == null) continue;
            R r = rects.get(t.id);
            if (r == null) continue;
            if (tx >= r.x && tx <= r.x + r.w && ty >= r.y && ty <= r.y + r.h) return t.id;
        }
        return null;
    }

    private String mediaActionAt(float tx, float ty) {
        R r = rects.get("media");
        if (r == null) return "playpause";
        float cx = r.x + r.w / 2f;
        float by = r.y + r.h - 40 * d;
        String[] actions = {"prev", "playpause", "stop", "next"};
        float[] offsets = {-96 * d, -32 * d, 32 * d, 96 * d};
        float[] halfWidths = {26 * d, 34 * d, 26 * d, 26 * d};
        if (Math.abs(ty - by) <= 26 * d) {
            for (int i = 0; i < actions.length; i++) {
                if (Math.abs(tx - (cx + offsets[i])) <= halfWidths[i]) return actions[i];
            }
        }
        return null;
    }

    private void updateVolFromTouch(float tx) {
        if (dragRect == null) return;
        float tx0 = dragRect.x + 16 * d;
        float tx1 = dragRect.x + dragRect.w - 16 * d;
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
                    if (dur >= 600) {
                        listener.onTileLong(id);
                    } else if ("media".equals(id)) {
                        String mact = mediaActionAt(tx, ty);
                        listener.onTileTap(mact == null ? "media" : "__media:" + mact);
                    } else {
                        listener.onTileTap(id);
                    }
                }
            }
            return true;
        }
        return super.onTouchEvent(ev);
    }
}
