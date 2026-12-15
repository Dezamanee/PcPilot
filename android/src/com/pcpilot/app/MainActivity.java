package com.pcpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0B0F14;
    private static final int CARD = 0xFF141B26;
    private static final int STROKE = 0xFF1F2A3A;
    private static final int FIELD = 0xFF0F151E;
    private static final int TEXT = 0xFFE6EDF3;
    private static final int MUTED = 0xFF8B98A9;
    private static final int FAINT = 0xFF54606F;
    private static final int ACCENT = 0xFF4CC9F0;
    private static final int GREEN = 0xFF3DDC97;
    private static final int RED = 0xFFFF6B6B;

    private static final String[] TABS = {"Звук", "Микрофон", "AMD", "Экран", "Настройки"};
    private static final int REQUEST_SCREEN = 4242;

    private SharedPreferences prefs;
    private FrameLayout content;
    private TextView[] navItems;
    private TextView statusPill;
    private int tab = 0;

    private String host;
    private int port;
    private boolean connected = false;
    private boolean paused = false;

    private boolean audioLoaded = false;
    private int pcVol = 60;
    private boolean pcMuted = false;
    private int pcMic = 70;
    private boolean pcMicMuted = false;
    private boolean volDragging = false;
    private boolean micDragging = false;
    private SeekBar volSeek;
    private TextView volPct;
    private SeekBar micSeek;
    private TextView micPct;
    private boolean amdLoaded = false;
    private String amdTemp = "—";
    private String amdLoad = "—";
    private String amdClock = "—";
    private TextView amdTempView;
    private TextView amdLoadView;
    private TextView amdClockView;
    private long lastVolSendAt = 0;
    private int volSendScheduled = -1;
    private final Runnable volSendTask = new Runnable() {
        public void run() {
            volSendScheduled = -1;
            lastVolSendAt = System.currentTimeMillis();
            sendCommand("/api/volume?value=" + pcVol);
        }
    };
    private long lastMicSendAt = 0;
    private int micSendScheduled = -1;
    private final Runnable micSendTask = new Runnable() {
        public void run() {
            micSendScheduled = -1;
            lastMicSendAt = System.currentTimeMillis();
            sendCommand("/api/mic?value=" + pcMic);
        }
    };

    private boolean updateAvailable = false;
    private boolean updateChecked = false;
    private boolean checkDialogShown = false;
    private long updateCheckStartedAt = 0;

    private Button screenBtn;
    private TextView screenTitleView;
    private TextView screenStatusView;
    private boolean screenUiRunning;
    private String screenUiStatus = "";
    private final Runnable screenUiLoop = new Runnable() {
        public void run() {
            refreshScreenUi();
            pingHandler.postDelayed(this, 400);
        }
    };
    private boolean pendingInstall = false;
    private String updateVersion = "";
    private String updateApkUrl = "";
    private String updateNotes = "";
    private String updateMessage = "Проверка обновлений…";

    private String pcName = "";
    private TextView pcStatusView;
    private final android.os.Handler pingHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pingLoop = new Runnable() {
        public void run() {
            if (!paused && !host.isEmpty()) ping();
            pingHandler.postDelayed(this, 4000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pcpilot", MODE_PRIVATE);
        host = prefs.getString("host", "");
        port = prefs.getInt("port", 8081);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        root.addView(buildHeader());

        content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(content);

        root.addView(buildNav());

        setContentView(root);

        selectTab(0);
        if (!host.isEmpty()) ping();
        checkForUpdate();
    }

    private ViewGroup buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(18), dp(20), dp(10));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("PcPilot");
        title.setTextSize(24);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("пульт компьютера");
        sub.setTextSize(12);
        sub.setTextColor(MUTED);
        titles.addView(sub);

        header.addView(titles);

        statusPill = new TextView(this);
        statusPill.setText("не подключено");
        statusPill.setTextSize(12);
        statusPill.setTextColor(MUTED);
        statusPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        statusPill.setBackground(round(FIELD, 20, STROKE));
        statusPill.setOnClickListener(v -> toggleConnection());
        header.addView(statusPill);

        return header;
    }

    private ViewGroup buildNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(dp(10), dp(8), dp(10), dp(12));
        nav.setBackgroundColor(0xFF0D1218);

        navItems = new TextView[TABS.length];
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            TextView item = new TextView(this);
            item.setText(TABS[i]);
            item.setTextSize(12);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(12), 0, dp(12));
            item.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setOnClickListener(v -> selectTab(index));
            nav.addView(item);
            navItems[i] = item;
        }
        return nav;
    }

    private void selectTab(int index) {
        tab = index;
        for (int i = 0; i < navItems.length; i++) {
            boolean active = i == index;
            navItems[i].setTextColor(active ? 0xFF062026 : MUTED);
            navItems[i].setTypeface(null, active
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            navItems[i].setBackground(active ? round(ACCENT, 16, 0) : null);
        }
        pcStatusView = null;
        volSeek = null;
        volPct = null;
        micSeek = null;
        micPct = null;
        amdTempView = null;
        amdLoadView = null;
        amdClockView = null;
        screenBtn = null;
        screenTitleView = null;
        screenStatusView = null;
        pingHandler.removeCallbacks(screenUiLoop);
        content.removeAllViews();
        content.addView(tab == 0 ? soundTab()
                : tab == 1 ? micTab()
                : tab == 2 ? amdTab()
                : tab == 3 ? screenTab()
                : settingsTab());
        if (index == 2 && connected) fetchAmd();
        if (index == 3) {
            refreshScreenUi();
            pingHandler.post(screenUiLoop);
        }
    }

    // ---------- плитки (в духе Windows Phone) ----------
    private LinearLayout tile(int bgColor, int heightDp) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setBackground(round(bgColor, 24, 0));
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
        return t;
    }

    private LinearLayout halfTile(int bgColor, int heightDp, boolean left) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setBackground(round(bgColor, 24, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), 1f);
        if (!left) lp.leftMargin = dp(12);
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout rowBox() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private TextView tileLabel(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private LinearLayout.LayoutParams midParams(int heightDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), 1f);
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        return lp;
    }

    // ---------- вкладка Звук ----------
    private View soundTab() {
        LinearLayout box = column();
        int vol = audioLoaded ? pcVol : prefs.getInt("vol", 60);
        boolean mute = audioLoaded ? pcMuted : prefs.getBoolean("mute", false);

        LinearLayout volTile = tile(0xFF2563EB, 176);
        LinearLayout top = rowBox();
        top.addView(tileLabel("Громкость ПК", 15, 0xFFFFFFFF, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pctText = tileLabel(vol + "%", 34, 0xFFFFFFFF, true);
        top.addView(pctText);
        volTile.addView(top);
        volTile.addView(tileLabel(connected ? "Синхронизация с ПК" : "Нет связи с ПК", 12, 0xCCFFFFFF, false));

        SeekBar seek = makeSeek(100, vol, 0xFFFFFFFF, 0x66FFFFFF);
        volSeek = seek;
        volPct = pctText;
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                pctText.setText(p + "%");
                prefs.edit().putInt("vol", p).apply();
                if (fromUser) {
                    pcVol = p;
                    sendVolumeLive();
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                volDragging = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                volDragging = false;
                pcVol = s.getProgress();
                if (volSendScheduled >= 0) {
                    pingHandler.removeCallbacks(volSendTask);
                    volSendScheduled = -1;
                }
                lastVolSendAt = System.currentTimeMillis();
                sendCommand("/api/volume?value=" + pcVol);
            }
        });
        volTile.addView(seek);
        box.addView(volTile);

        LinearLayout row = rowBox();
        LinearLayout muteTile = halfTile(mute ? 0xFFB91C1C : 0xFF0D9488, 132, true);
        muteTile.addView(tileLabel(mute ? "Без звука" : "Звук включён", 17, 0xFFFFFFFF, true));
        muteTile.addView(tileLabel(mute ? "нажмите, чтобы включить" : "нажмите, чтобы заглушить", 11, 0xCCFFFFFF, false));
        muteTile.setOnClickListener(v -> {
            boolean nowMute = !(audioLoaded ? pcMuted : prefs.getBoolean("mute", false));
            pcMuted = nowMute;
            audioLoaded = true;
            prefs.edit().putBoolean("mute", nowMute).apply();
            Toast.makeText(this, nowMute ? "Звук заглушён" : "Звук включён", Toast.LENGTH_SHORT).show();
            sendCommand("/api/mute?value=" + (nowMute ? "1" : "0"));
            selectTab(0);
        });
        row.addView(muteTile);

        LinearLayout appsTile = halfTile(0xFFDB2777, 132, false);
        appsTile.addView(tileLabel("Приложения", 17, 0xFFFFFFFF, true));
        appsTile.addView(tileLabel("громкость по программам — скоро", 11, 0xCCFFFFFF, false));
        row.addView(appsTile);
        box.addView(row, gap(row));

        LinearLayout card2 = makeCard();
        card2.addView(titleText("Приложения"));
        card2.addView(bodyText("Список программ, их громкость и «выключить звук» появятся здесь после подключения к ПК."));
        box.addView(card2, gap(card2));

        return wrapScroll(box);
    }

    // ---------- вкладка Микрофон ----------
    private View micTab() {
        LinearLayout box = column();
        int mic = audioLoaded ? pcMic : prefs.getInt("mic", 70);
        boolean micMute = audioLoaded ? pcMicMuted : prefs.getBoolean("micmute", false);

        LinearLayout micTile = tile(0xFF7C3AED, 176);
        LinearLayout top = rowBox();
        top.addView(tileLabel("Микрофон", 15, 0xFFFFFFFF, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pctText = tileLabel(mic + "%", 34, 0xFFFFFFFF, true);
        top.addView(pctText);
        micTile.addView(top);
        micTile.addView(tileLabel(connected ? "Синхронизация с ПК" : "Нет связи с ПК", 12, 0xCCFFFFFF, false));

        SeekBar seek = makeSeek(100, mic, 0xFFFFFFFF, 0x66FFFFFF);
        micSeek = seek;
        micPct = pctText;
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                pctText.setText(p + "%");
                prefs.edit().putInt("mic", p).apply();
                if (fromUser) {
                    pcMic = p;
                    sendMicLive();
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                micDragging = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                micDragging = false;
                pcMic = s.getProgress();
                if (micSendScheduled >= 0) {
                    pingHandler.removeCallbacks(micSendTask);
                    micSendScheduled = -1;
                }
                lastMicSendAt = System.currentTimeMillis();
                sendCommand("/api/mic?value=" + pcMic);
            }
        });
        micTile.addView(seek);
        box.addView(micTile);

        LinearLayout row = rowBox();
        LinearLayout toggleTile = halfTile(micMute ? 0xFFB91C1C : 0xFF10B981, 132, true);
        toggleTile.addView(tileLabel(micMute ? "Микрофон выключен" : "Микрофон включён", 16, 0xFFFFFFFF, true));
        toggleTile.addView(tileLabel("нажмите, чтобы переключить", 11, 0xCCFFFFFF, false));
        toggleTile.setOnClickListener(v -> {
            boolean nowMute = !(audioLoaded ? pcMicMuted : prefs.getBoolean("micmute", false));
            pcMicMuted = nowMute;
            audioLoaded = true;
            prefs.edit().putBoolean("micmute", nowMute).apply();
            Toast.makeText(this, nowMute ? "Микрофон заглушён" : "Микрофон включён", Toast.LENGTH_SHORT).show();
            sendCommand("/api/micmute?value=" + (nowMute ? "1" : "0"));
            selectTab(1);
        });
        row.addView(toggleTile);

        LinearLayout nrTile = halfTile(0xFF334155, 132, false);
        nrTile.addView(tileLabel("Шумоподавление", 16, 0xFFFFFFFF, true));
        nrTile.addView(tileLabel("скоро", 11, 0xCCFFFFFF, false));
        row.addView(nrTile);
        box.addView(row, gap(row));

        return wrapScroll(box);
    }

    // ---------- вкладка Экран ----------
    private View screenTab() {
        LinearLayout box = column();

        LinearLayout head = tile(0xFF0F766E, 120);
        head.addView(tileLabel("Экран телефона на ПК", 19, 0xFFFFFFFF, true));
        head.addView(tileLabel("Окно на ПК + камера «OBS Virtual Camera» для Discord и Лолки", 12, 0xCCFFFFFF, false));
        box.addView(head);

        LinearLayout card = makeCard();
        TextView tvTitle = titleText(ScreenCastService.Running ? "Трансляция идёт" : "Трансляция выключена");
        screenTitleView = tvTitle;
        card.addView(tvTitle);
        card.addView(bodyText(ScreenCastService.Running
                ? "Экран телефона показывается в окне на ПК и доступен как камера «OBS Virtual Camera» — выбери её в Discord или Лолке."
                : "Нажмите «Начать показ экрана» и подтвердите запрос Android — экран откроется в окне на ПК и включится камера «OBS Virtual Camera» (для Discord и Лолки)."));
        String st = ScreenCastService.LastStatus;
        if (st == null) st = "";
        screenUiStatus = st;
        TextView tvStatus = bodyText("Статус: " + (st.isEmpty() ? "—" : st));
        screenStatusView = tvStatus;
        card.addView(tvStatus);
        Button btn = new Button(this);
        screenBtn = btn;
        screenUiRunning = ScreenCastService.Running;
        btn.setAllCaps(false);
        btn.setText(ScreenCastService.Running ? "Остановить показ" : "Начать показ экрана");
        btn.setTextSize(16);
        btn.setTextColor(ScreenCastService.Running ? TEXT : 0xFF062026);
        btn.setBackground(round(ScreenCastService.Running ? 0xFF3A2430 : ACCENT, 16, STROKE));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        blp.topMargin = dp(16);
        btn.setOnClickListener(v -> {
            if (ScreenCastService.Running) {
                stopService(new Intent(this, ScreenCastService.class));
                return;
            }
            if (host.isEmpty()) {
                Toast.makeText(this, "Сначала подключитесь к ПК в «Настройках»", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!connected) {
                Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                startActivityForResult(mpm.createScreenCaptureIntent(), REQUEST_SCREEN);
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось запустить захват экрана: " + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        });
        card.addView(btn, blp);
        box.addView(card, gap(card));

        box.addView(noteText("OBS запустится сам в трее и включит виртуальную камеру; при остановке показа камера выключится."), gap(box));
        return wrapScroll(box);
    }

    private void refreshScreenUi() {
        if (tab != 3 || screenBtn == null) return;
        boolean running = ScreenCastService.Running;
        String st = ScreenCastService.LastStatus;
        if (st == null) st = "";
        if (running != screenUiRunning) {
            screenUiRunning = running;
            screenBtn.setText(running ? "Остановить показ" : "Начать показ экрана");
            screenBtn.setTextColor(running ? TEXT : 0xFF062026);
            screenBtn.setBackground(round(running ? 0xFF3A2430 : ACCENT, 16, STROKE));
            if (screenTitleView != null)
                screenTitleView.setText(running ? "Трансляция идёт" : "Трансляция выключена");
        }
        if (!st.equals(screenUiStatus)) {
            screenUiStatus = st;
            if (screenStatusView != null)
                screenStatusView.setText("Статус: " + (st.isEmpty() ? "—" : st));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SCREEN) return;
        if (resultCode == RESULT_OK && data != null) {
            Intent svc = new Intent(this, ScreenCastService.class);
            svc.putExtra("code", resultCode);
            svc.putExtra("data", data);
            svc.putExtra("host", host);
            svc.putExtra("port", port);
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
            Toast.makeText(this, "Трансляция экрана запускается…", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Доступ к экрану не выдан", Toast.LENGTH_SHORT).show();
        }
        if (tab == 3) selectTab(3);
    }

    // ---------- вкладка AMD ----------
    private View amdTab() {
        LinearLayout box = column();

        LinearLayout stats = rowBox();
        stats.addView(statTile("Температура", amdLoaded ? amdTemp : "—", "°C", 0xFFEA580C));
        stats.addView(statTile("Загрузка", amdLoaded ? amdLoad : "—", "%", 0xFFDC2626), midParams(118));
        stats.addView(statTile("Частота", amdLoaded ? amdClock : "—", "МГц", 0xFF9333EA));
        box.addView(stats);

        LinearLayout launchTile = tile(0xFFDC2626, 104);
        launchTile.addView(tileLabel("Radeon Software", 19, 0xFFFFFFFF, true));
        launchTile.addView(tileLabel("Открыть лаунчер AMD на ПК", 12, 0xCCFFFFFF, false));
        launchTile.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Сначала подключитесь к ПК во вкладке «Настройки»",
                        Toast.LENGTH_SHORT).show();
            } else {
                sendAmdLaunch();
            }
        });
        box.addView(launchTile, gap(launchTile));

        LinearLayout quick = rowBox();
        quick.addView(miniTile("Anti-Lag", true));
        quick.addView(miniTile("RSR", false), midParams(84));
        quick.addView(miniTile("FreeSync", false));
        box.addView(quick, gap(quick));

        return wrapScroll(box);
    }

    private LinearLayout statTile(String name, String value, String unit, int bg) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setBackground(round(bg, 24, 0));
        c.setLayoutParams(new LinearLayout.LayoutParams(0, dp(118), 1f));
        c.addView(tileLabel(name, 11, 0xDDFFFFFF, false));
        TextView val = tileLabel(value, 26, 0xFFFFFFFF, true);
        if ("Температура".equals(name)) amdTempView = val;
        else if ("Загрузка".equals(name)) amdLoadView = val;
        else if ("Частота".equals(name)) amdClockView = val;
        c.addView(val);
        c.addView(tileLabel(unit, 11, 0xCCFFFFFF, false));
        return c;
    }

    private LinearLayout miniTile(String name, boolean left) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setBackground(round(0xFF334155, 24, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(84), 1f);
        if (!left) lp.leftMargin = dp(12);
        c.setLayoutParams(lp);
        c.addView(tileLabel(name, 14, 0xFFFFFFFF, true));
        c.addView(tileLabel("скоро", 11, 0xCCFFFFFF, false));
        return c;
    }

    // ---------- вкладка Настройки ----------
    private View settingsTab() {
        LinearLayout box = column();

        LinearLayout card = makeCard();
        card.addView(titleText("Компьютер"));

        card.addView(fieldLabel("IP-адрес ПК", dp(12)));
        final EditText ip = new EditText(this);
        ip.setHint("192.168.1.10");
        ip.setText(host);
        ip.setHintTextColor(FAINT);
        ip.setTextColor(TEXT);
        ip.setTextSize(15);
        ip.setSingleLine(true);
        ip.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setBackground(round(FIELD, 10, STROKE));
        ip.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(ip);

        card.addView(fieldLabel("Порт", dp(12)));
        final EditText portInput = new EditText(this);
        portInput.setHint("8081");
        portInput.setText(String.valueOf(port));
        portInput.setHintTextColor(FAINT);
        portInput.setTextColor(TEXT);
        portInput.setTextSize(15);
        portInput.setSingleLine(true);
        portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        portInput.setBackground(round(FIELD, 10, STROKE));
        portInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(portInput);

        Button find = new Button(this);
        find.setAllCaps(false);
        find.setText("Найти ПК в сети");
        find.setTextColor(TEXT);
        find.setTextSize(15);
        find.setBackground(round(0xFF233044, 14, STROKE));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        flp.topMargin = dp(12);
        find.setOnClickListener(v -> {
            find.setText("Поиск в сети Wi-Fi…");
            find.setEnabled(false);
            new Thread(() -> {
                Discovery.Found f = Discovery.find(8082, 2500);
                runOnUiThread(() -> {
                    find.setEnabled(true);
                    find.setText("Найти ПК в сети");
                    if (f == null) {
                        Toast.makeText(this,
                                "ПК не найден. Проверьте, что телефон в той же Wi-Fi сети и сервер запущен на ПК",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    host = f.host;
                    port = f.port;
                    ip.setText(host);
                    portInput.setText(String.valueOf(port));
                    prefs.edit().putString("host", host).putInt("port", port).apply();
                    paused = false;
                    connected = false;
                    pcName = f.name;
                    setPill("подключение…", MUTED);
                    if (pcStatusView != null) pcStatusView.setText(connectionLine());
                    Toast.makeText(this, "Найден ПК: " + f.name, Toast.LENGTH_SHORT).show();
                    ping();
                });
            }).start();
        });
        card.addView(find, flp);

        Button save = new Button(this);
        save.setAllCaps(false);
        save.setText("Сохранить и проверить");
        save.setTextColor(0xFF062026);
        save.setTextSize(15);
        save.setBackground(round(ACCENT, 14, STROKE));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(16);
        card.addView(save, blp);

        box.addView(card);

        LinearLayout statusCard = makeCard();
        statusCard.addView(titleText("Состояние"));
        final TextView status = bodyText(connectionLine());
        pcStatusView = status;
        statusCard.addView(status);

        Button connBtn = new Button(this);
        connBtn.setAllCaps(false);
        connBtn.setText(paused ? "Подключиться" : "Отключиться от ПК");
        connBtn.setTextColor(paused ? 0xFF062026 : TEXT);
        connBtn.setTextSize(15);
        connBtn.setBackground(round(paused ? ACCENT : 0xFF3A2430, 14, STROKE));
        LinearLayout.LayoutParams connLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        connLp.topMargin = dp(12);
        connBtn.setOnClickListener(v -> {
            if (paused) reconnect();
            else disconnectNow();
        });
        statusCard.addView(connBtn, connLp);
        box.addView(statusCard, gap(statusCard));

        final Runnable refresh = new Runnable() {
            public void run() {
                status.setText(connectionLine());
            }
        };

        save.setOnClickListener(v -> {
            host = ip.getText().toString().trim();
            try {
                port = Integer.parseInt(portInput.getText().toString().trim());
            } catch (NumberFormatException e) {
                port = 8081;
            }
            prefs.edit().putString("host", host).putInt("port", port).apply();
            paused = false;
            connected = false;
            refresh.run();
            setPill("подключение…", MUTED);
            ping();
        });

        LinearLayout upd = makeCard();
        upd.addView(titleText("Обновления"));
        upd.addView(bodyText("Установлена версия " + Updater.installedVersionName(this)));
        upd.addView(bodyText(updateMessage));
        Button check = new Button(this);
        check.setAllCaps(false);
        check.setText(updateAvailable ? "Скачать и установить" : "Проверить обновление");
        check.setTextColor(0xFF062026);
        check.setTextSize(15);
        check.setBackground(round(ACCENT, 14, STROKE));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        clp.topMargin = dp(12);
        check.setOnClickListener(v -> {
            if (updateAvailable) {
                beginInstall();
            } else {
                updateMessage = "Проверка обновлений…";
                refreshSettings();
                checkForUpdate();
            }
        });
        upd.addView(check, clp);
        box.addView(upd, gap(upd));

        box.addView(noteText("Сервер на ПК будет работать в фоне, без окна: запустится при входе в Windows и свернётся в трей."), gap(box));

        return wrapScroll(box);
    }

    // ---------- автообновление ----------
    private void checkForUpdate() {
        updateCheckStartedAt = System.currentTimeMillis();
        new Thread(() -> {
            Updater.Info info = Updater.fetchLatest();
            runOnUiThread(() -> {
                if (info == null) {
                    if (!updateAvailable) updateMessage = "Не удалось проверить обновления (нет сети?)";
                } else {
                    int current = Updater.installedVersionCode(this);
                    if (info.versionCode > current) {
                        updateAvailable = true;
                        updateVersion = info.versionName;
                        updateApkUrl = info.apkUrl;
                        updateNotes = info.notes;
                        updateMessage = "Доступно обновление " + info.versionName;
                        if (!checkDialogShown) {
                            checkDialogShown = true;
                            showUpdateDialog();
                        }
                    } else {
                        updateAvailable = false;
                        checkDialogShown = false;
                        updateMessage = "У вас последняя версия";
                    }
                }
                updateChecked = true;
                refreshSettings();
            });
        }).start();
    }

    private void refreshSettings() {
        if (tab == 4) selectTab(4);
    }

    private void showUpdateDialog() {
        String msg = updateNotes == null || updateNotes.isEmpty()
                ? "Новая версия готова к установке." : updateNotes;
        new AlertDialog.Builder(this)
                .setTitle("Доступно обновление PcPilot " + updateVersion)
                .setMessage(msg)
                .setPositiveButton("Обновить", (d, w) -> beginInstall())
                .setNegativeButton("Позже", null)
                .show();
    }

    private void beginInstall() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            pendingInstall = true;
            Toast.makeText(this,
                    "Разрешите установку неизвестных приложений для PcPilot",
                    Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS));
                } catch (Exception ignored) { }
            }
            return;
        }
        downloadAndInstall();
    }

    private void downloadAndInstall() {
        if (updateApkUrl.isEmpty()) {
            Toast.makeText(this, "Нет ссылки на обновление", Toast.LENGTH_SHORT).show();
            return;
        }
        updateMessage = "Скачивание обновления…";
        refreshSettings();
        new Thread(() -> {
            final int[] lastPct = {-1};
            boolean ok = Updater.download(this, updateApkUrl, pct -> {
                if (pct - lastPct[0] < 5 && pct < 100) return;
                lastPct[0] = pct;
                runOnUiThread(() -> {
                    updateMessage = "Скачивание обновления… " + pct + "%";
                    refreshSettings();
                });
            });
            runOnUiThread(() -> {
                if (!ok) {
                    updateMessage = "Не удалось скачать обновление";
                    refreshSettings();
                    Toast.makeText(this, "Не удалось скачать обновление", Toast.LENGTH_LONG).show();
                    return;
                }
                updateMessage = "Загрузка завершена, открываю установщик…";
                refreshSettings();
                installApk();
            });
        }).start();
    }

    private void installApk() {
        try {
            Uri uri = Uri.parse("content://com.pcpilot.app.files/PcPilot.apk");
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть установщик: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingInstall && getPackageManager().canRequestPackageInstalls()) {
            pendingInstall = false;
            downloadAndInstall();
        }
        if (tab == 3) selectTab(3);
        if (System.currentTimeMillis() - updateCheckStartedAt > 45000) checkForUpdate();
        pingHandler.post(pingLoop);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pingHandler.removeCallbacks(pingLoop);
        pingHandler.removeCallbacks(screenUiLoop);
    }

    // ---------- связь ----------
    private String connectionLine() {
        if (host.isEmpty()) return "Адрес ПК не задан. Нажмите «Найти ПК в сети» или впишите IP вручную.";
        if (paused) return "Отключено от ПК. Нажмите «Подключиться», чтобы снова подключиться.";
        if (connected) {
            return "На связи" + (pcName.isEmpty() ? "" : " · " + pcName)
                    + ": http://" + host + ":" + port;
        }
        return "Нет связи с http://" + host + ":" + port
                + ". Убедитесь, что сервер PcPilot запущен на ПК и телефон в той же Wi-Fi сети.";
    }

    private void ping() {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            boolean ok = false;
            String name = "";
            try {
                String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL;
                String appVer = "";
                try {
                    appVer = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                } catch (Exception ignored) {
                }
                URL url = new URL("http://" + h + ":" + p + "/api/info?client=phone&device="
                        + java.net.URLEncoder.encode(model, "UTF-8")
                        + "&ver=" + java.net.URLEncoder.encode(appVer == null ? "" : appVer, "UTF-8"));
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                conn.setRequestMethod("GET");
                if (conn.getResponseCode() == 200) {
                    ok = true;
                    try {
                        java.io.InputStream in = conn.getInputStream();
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] b = new byte[1024];
                        int n;
                        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                        in.close();
                        org.json.JSONObject o = new org.json.JSONObject(
                                new String(bo.toByteArray(), "UTF-8"));
                        name = o.optString("name", "");
                    } catch (Exception ignored) {
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final boolean result = ok;
            final String pc = name;
            runOnUiThread(() -> {
                if (paused) return;
                connected = result;
                if (result) pcName = pc;
                setPill(result ? "на связи" : "не подключено",
                        result ? GREEN : MUTED);
                if (pcStatusView != null) pcStatusView.setText(connectionLine());
                if (result) {
                    fetchAudio();
                    if (tab == 2) fetchAmd();
                }
            });
        }).start();
    }

    // ---------- AMD ----------
    private void fetchAmd() {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused || !connected) return;
        new Thread(() -> {
            try {
                URL url = new URL("http://" + h + ":" + p + "/api/amd");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(2500);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    final org.json.JSONObject o = new org.json.JSONObject(new String(bo.toByteArray(), "UTF-8"));
                    runOnUiThread(() -> applyAmdJson(o));
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void applyAmdJson(org.json.JSONObject o) {
        if (paused) return;
        amdLoaded = true;
        amdTemp = o.has("temperature") && !o.isNull("temperature") ? String.valueOf(o.optInt("temperature")) : "—";
        amdLoad = o.has("load") && !o.isNull("load") ? String.valueOf(o.optInt("load")) : "—";
        amdClock = o.has("clock") && !o.isNull("clock") ? String.valueOf(o.optInt("clock")) : "—";
        if (amdTempView != null) amdTempView.setText(amdTemp);
        if (amdLoadView != null) amdLoadView.setText(amdLoad);
        if (amdClockView != null) amdClockView.setText(amdClock);
    }

    private void sendAmdLaunch() {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            int code = 0;
            try {
                URL url = new URL("http://" + h + ":" + p + "/api/amd/launch");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                code = conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final int result = code;
            runOnUiThread(() -> Toast.makeText(this,
                    result == 200 ? "Radeon Software открывается на ПК" : "Не удалось открыть Radeon Software",
                    Toast.LENGTH_SHORT).show());
        }).start();
    }

    // ---------- звук ПК ----------
    private void fetchAudio() {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused || !connected) return;
        new Thread(() -> {
            try {
                URL url = new URL("http://" + h + ":" + p + "/api/audio");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    final org.json.JSONObject o = new org.json.JSONObject(new String(bo.toByteArray(), "UTF-8"));
                    runOnUiThread(() -> applyAudioJson(o));
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void sendCommand(final String path) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            try {
                URL url = new URL("http://" + h + ":" + p + path);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(2000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    final org.json.JSONObject o = new org.json.JSONObject(new String(bo.toByteArray(), "UTF-8"));
                    runOnUiThread(() -> applyAudioJson(o));
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void applyAudioJson(org.json.JSONObject o) {
        if (paused) return;
        int v = o.optInt("volume", -1);
        int mi = o.optInt("mic", -1);
        boolean m = o.optBoolean("muted", pcMuted);
        boolean mm = o.optBoolean("micMuted", pcMicMuted);
        boolean stateChanged = !audioLoaded
                || (o.has("muted") && !o.isNull("muted") && m != pcMuted)
                || (o.has("micMuted") && !o.isNull("micMuted") && mm != pcMicMuted);
        boolean volChangedByServer = v >= 0 && !volDragging && v != pcVol;
        boolean micChangedByServer = mi >= 0 && !micDragging && mi != pcMic;
        if (v >= 0 && !volDragging) pcVol = v;
        if (mi >= 0 && !micDragging) pcMic = mi;
        if (volChangedByServer || micChangedByServer) {
            // На ПК меняют громкость — показываем актуальное значение и тихо обновляем ползунок.
            if (volChangedByServer) {
                if (volSeek != null && !volDragging) {
                    volSeek.setProgress(pcVol);
                    if (volPct != null) volPct.setText(pcVol + "%");
                }
            }
            if (micChangedByServer) {
                if (micSeek != null && !micDragging) {
                    micSeek.setProgress(pcMic);
                    if (micPct != null) micPct.setText(pcMic + "%");
                }
            }
        }
        pcMuted = m;
        pcMicMuted = mm;
        audioLoaded = true;
        prefs.edit().putInt("vol", pcVol).putBoolean("mute", pcMuted)
                .putInt("mic", pcMic).putBoolean("micmute", pcMicMuted).apply();

        if (stateChanged && (tab == 0 || tab == 1) && !volDragging && !micDragging) {
            selectTab(tab);
        } else {
            applyAudioToViews();
        }
    }

    private void applyAudioToViews() {
        if (volSeek != null && !volDragging) {
            if (volSeek.getProgress() != pcVol) volSeek.setProgress(pcVol);
            if (volPct != null) volPct.setText(pcVol + "%");
        }
        if (micSeek != null && !micDragging) {
            if (micSeek.getProgress() != pcMic) micSeek.setProgress(pcMic);
            if (micPct != null) micPct.setText(pcMic + "%");
        }
    }

    private void sendVolumeLive() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastVolSendAt;
        if (elapsed >= 70) {
            lastVolSendAt = now;
            if (volSendScheduled >= 0) {
                pingHandler.removeCallbacks(volSendTask);
                volSendScheduled = -1;
            }
            sendCommand("/api/volume?value=" + pcVol);
        } else if (volSendScheduled < 0) {
            volSendScheduled = pcVol;
            pingHandler.postDelayed(volSendTask, 70 - elapsed);
        }
    }

    private void sendMicLive() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastMicSendAt;
        if (elapsed >= 70) {
            lastMicSendAt = now;
            if (micSendScheduled >= 0) {
                pingHandler.removeCallbacks(micSendTask);
                micSendScheduled = -1;
            }
            sendCommand("/api/mic?value=" + pcMic);
        } else if (micSendScheduled < 0) {
            micSendScheduled = pcMic;
            pingHandler.postDelayed(micSendTask, 70 - elapsed);
        }
    }

    private void toggleConnection() {
        if (host.isEmpty()) {
            Toast.makeText(this, "Сначала укажите ПК в «Настройках»", Toast.LENGTH_SHORT).show();
            return;
        }
        if (paused) {
            reconnect();
        } else if (connected) {
            disconnectNow();
        } else {
            setPill("подключение…", MUTED);
            ping();
        }
    }

    private void disconnectNow() {
        paused = true;
        connected = false;
        setPill("отключено", MUTED);
        sendDisconnect();
        if (tab == 4) selectTab(4);
        else if (pcStatusView != null) pcStatusView.setText(connectionLine());
    }

    private void reconnect() {
        paused = false;
        setPill("подключение…", MUTED);
        if (tab == 4) selectTab(4);
        ping();
    }

    private void sendDisconnect() {
        final String h = host;
        final int p = port;
        if (h.isEmpty()) return;
        new Thread(() -> {
            try {
                String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL;
                URL url = new URL("http://" + h + ":" + p + "/api/disconnect?client=phone&device="
                        + java.net.URLEncoder.encode(model, "UTF-8"));
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(1500);
                conn.setReadTimeout(1500);
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void setPill(String text, int color) {
        statusPill.setText(text);
        statusPill.setTextColor(color);
    }

    // ---------- вью-хелперы ----------
    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(20));
        return box;
    }

    private View wrapScroll(LinearLayout box) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(box);
        return sv;
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(round(CARD, 22, STROKE));
        return c;
    }

    private LinearLayout titleRow(String title, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTextColor(TEXT);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(15);
        v.setTextColor(ACCENT);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        row.addView(v);
        return row;
    }

    private TextView titleText(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(TEXT);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    private TextView bodyText(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(MUTED);
        t.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView noteText(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(FAINT);
        return t;
    }

    private TextView fieldLabel(String text, int topMargin) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(MUTED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout.LayoutParams gap(View target) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private SeekBar makeSeek(int max, int value, int progressColor, int trackColor) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setSplitTrack(false);
        s.setProgressTintList(ColorStateList.valueOf(progressColor));
        s.setThumbTintList(ColorStateList.valueOf(progressColor));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(trackColor));
        s.setPadding(0, dp(10), 0, 0);
        return s;
    }

    private GradientDrawable round(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
