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

    private static final String[] TABS = {"Звук", "Микрофон", "AMD", "Экран", "Тачпад", "Система", "Питание", "Обои"};
    private static final String[] TILE_SUBS = {"Громкость и без звука", "Микрофон ПК", "Температура и настройки", "Трансляция и OBS", "Управление курсором", "ЦП, ОЗУ, процессы", "Выключить, сон, блокировка", "Обычные и живые"};
    private static final int[] TILE_COLORS = {0xFF2563EB, 0xFF7C3AED, 0xFFDC2626, 0xFF0F766E, 0xFFDB2777, 0xFF334155, 0xFFEA580C, 0xFF0E7490};
    private static final int[] TILE_ICONS = {R.drawable.ic_sound, R.drawable.ic_mic, R.drawable.ic_amd,
            R.drawable.ic_screen, R.drawable.ic_touchpad, R.drawable.ic_system, R.drawable.ic_power, R.drawable.ic_wallpaper};
    private static final int HOME_TAB = -1;
    private static final int TAB_SETTINGS = 8;
    private static final int TAB_HELP = 9;
    private static final int TAB_PROFILE = 10;
    private static final int TAB_UPDATES = 11;
    private static final int REQUEST_SCREEN = 4242;
    private static final int REQUEST_WALLPAPER = 4243;
    private static final int REQUEST_AVATAR = 4244;
    private static final String DEFAULT_SCENARIOS_JSON =
            "[\"Тест\",\"Игра\",\"Стрим\",\"Работа\",\"Офис\"]";

    private SharedPreferences prefs;
    private FrameLayout content;
    private TextView statusPill;
    private TextView backBtn;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private TextView drawerAvatarLetter;
    private android.widget.ImageView drawerAvatarImage;
    private TextView drawerNickView;
    private boolean drawerOpen = false;
    private int drawerWidthPx = 0;
    private int tab = HOME_TAB;

    private String host;
    private int port;
    private String token = "";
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
    private String amdMem = "—";
    private String amdFan = "—";
    private String amdVolt = "—";
    private TextView amdTempView;
    private TextView amdLoadView;
    private TextView amdClockView;
    private TextView amdMemView;
    private TextView amdFanView;
    private TextView amdVoltView;
    private boolean amdSettingsLoaded = false;
    private boolean amdSettingsUpdating = false;
    private boolean amdTouching = false;
    private int amdPowerMin = -50;
    private int amdPowerMax = 50;
    private int amdPowerStep = 1;
    private int amdFanMin = 576;
    private int amdFanMax = 3200;
    private int amdFanStep = 1;
    private int amdTempMin = 35;
    private int amdTempMax = 85;
    private int amdMaxTempMin = 35;
    private int amdMaxTempMax = 85;
    private int amdAcousticMin = 300;
    private int amdAcousticMax = 1545;
    private int amdAcousticStep = 5;
    private boolean amdFreeSyncSupported = false;
    private boolean amdFreeSyncEnabled = false;
    private SeekBar amdPowerSeek;
    private SeekBar amdFanSeek;
    private SeekBar amdTempSeek;
    private SeekBar amdMaxTempSeek;
    private SeekBar amdAcousticSeek;
    private TextView amdPowerVal;
    private TextView amdFanVal;
    private TextView amdTempVal;
    private TextView amdMaxTempVal;
    private TextView amdAcousticVal;
    private TextView amdFreeSyncVal;
    private long lastVolSendAt = 0;
    private long lastUserAudioChangeAt = 0;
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
    private TouchpadView touchpadView;
    private android.os.Handler mouseHandler;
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
    private TextView updateStatusView;
    private Button updateButton;
    private volatile boolean sysRequestRunning = false;
    private TextView sysCpuView;
    private TextView sysRamView;
    private TextView sysGpuView;
    private TextView sysDiskView;
    private TextView sysNetView;
    private TextView sysDetailView;
    private TextView sysUpdatedView;
    private LinearLayout processListBox;
    private String processListSig = "";
    private final java.util.List<TextView> procRowSubs = new java.util.ArrayList<>();
    private final java.util.HashMap<String, android.graphics.Bitmap> procIconCache = new java.util.HashMap<>();
    private final java.util.HashMap<String, java.util.ArrayList<android.widget.ImageView>> procIconWaiters = new java.util.HashMap<>();
    private android.os.Handler procIconHandler;
    private LinearLayout wallpaperGrid;
    private TextView wallpaperStatusView;
    private volatile boolean wallpaperRequestRunning = false;
    private DashView dashView;
    private LinearLayout dashChipsRow;
    private int activeScenario = 0;
    private volatile boolean dashRequestRunning = false;
    private boolean dashLoaded = false;
    private volatile boolean obsConnected = false;
    private volatile boolean obsStreaming = false;
    private volatile boolean obsRecording = false;
    private volatile boolean obsReplay = false;
    private volatile String obsScene = "";
    private final java.util.List<String> obsScenes = new java.util.ArrayList<>();
    private volatile String weatherText = "";
    private volatile String weatherDesc = "";
    private volatile int cpuPct = 0;
    private volatile int gpuPct = 0;
    private volatile int gpuTemp = -1;
    private volatile int memPct = 0;
    private volatile int dashPingMs = -1;
    private volatile int dashFpsValue = 0;
    private volatile int volPctShown = 60;
    private volatile int micPctShown = 70;
    private volatile int turnOffMinutes = 60;
    private volatile String gpuClock = "—";
    private volatile String gpuTempText = "—";
    private AlertDialog mediaDialog;
    private android.widget.ImageView mediaArtView;
    private TextView mediaArtPlaceholder;
    private TextView mediaDialogTitle;
    private TextView mediaDialogArtist;
    private SeekBar mediaSeek;
    private TextView mediaPosText;
    private TextView mediaDurText;
    private MediaControlsView mediaControls;
    private SeekBar mediaVolSeek;
    private TextView mediaVolVal;
    private boolean mediaSeekDragging = false;
    private boolean mediaVolTouching = false;
    private String mediaArtLoadedKey = "";
    private final java.util.HashMap<String, android.graphics.Bitmap> mediaArtCache = new java.util.HashMap<>();
    private volatile boolean mediaHasArt = false;
    private volatile String dashMediaStatus = "none";
    private volatile String dashMediaTitle = "";
    private volatile String dashMediaArtist = "";
    private volatile String dashMediaSource = "";
    private volatile long dashMediaPos = 0;
    private volatile long dashMediaDur = 0;
    private volatile boolean amdRequestRunning = false;
    private volatile long amdLastSettingsAt = 0;
    private TextView amdUpdatedView;
    private SparklineView amdLoadSpark;
    private SparklineView amdTempSpark;
    private TextView amdLoadGraphVal;
    private TextView amdTempGraphVal;
    private SparklineView amdDialogSpark;
    private TextView amdDialogValue;
    private boolean amdDialogIsTemp;
    private AlertDialog amdDialog;
    private final android.os.Handler pingHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable pingLoop = new Runnable() {
        public void run() {
            if (!paused && !host.isEmpty()) ping();
            pingHandler.postDelayed(this, 4000);
        }
    };
    private final Runnable amdLoop = new Runnable() {
        public void run() {
            if (tab == 2 && !paused && connected) fetchAmd();
            if (tab == 2) pingHandler.postDelayed(this, 500);
        }
    };
    private final Runnable sysLoop = new Runnable() {
        public void run() {
            if (tab == 5 && !paused && connected) fetchSystem();
            if (tab == 5) pingHandler.postDelayed(this, 1000);
        }
    };
    private final Runnable dashLoop = new Runnable() {
        public void run() {
            if (tab == HOME_TAB && !paused && connected) fetchDash();
            if (tab == HOME_TAB) pingHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pcpilot", MODE_PRIVATE);
        host = prefs.getString("host", "");
        port = prefs.getInt("port", 8081);
        token = prefs.getString("token", "");
        migrateScenarios();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        root.addView(buildHeader());

        content = new FrameLayout(this);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(content);

        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(BG);
        wrap.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x99000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setOnClickListener(v -> closeDrawer());
        wrap.addView(drawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        drawerWidthPx = Math.max(dp(220), Math.min(Math.round(screenW * 0.52f), dp(360)));
        drawerPanel = buildDrawer();
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                drawerWidthPx, ViewGroup.LayoutParams.MATCH_PARENT);
        drawerPanel.setLayoutParams(dlp);
        drawerPanel.setTranslationX(-drawerWidthPx);
        drawerPanel.setVisibility(View.GONE);
        wrap.addView(drawerPanel);

        setContentView(wrap);

        selectTab(HOME_TAB);
        if (!host.isEmpty()) ping();
        checkForUpdate();
    }

    @Override
    public void onBackPressed() {
        if (mediaDialog != null) {
            dismissMediaDialog();
            return;
        }
        if (drawerOpen) {
            closeDrawer();
        } else if (tab != HOME_TAB) {
            selectTab(HOME_TAB);
        } else {
            super.onBackPressed();
        }
    }

    private LinearLayout buildDrawer() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(round(0xFF0E1116, 0, 0));
        panel.setPadding(dp(14), dp(20), dp(12), dp(16));
        panel.setElevation(dp(12));

        LinearLayout profile = new LinearLayout(this);
        profile.setOrientation(LinearLayout.HORIZONTAL);
        profile.setGravity(Gravity.CENTER_VERTICAL);
        profile.setBackground(round(0xFF171B22, 20, 0xFF252B34));
        profile.setPadding(dp(12), dp(12), dp(12), dp(12));
        profile.setClickable(true);
        profile.setOnClickListener(v -> {
            closeDrawer();
            selectTab(TAB_PROFILE);
        });
        pressFeedback(profile);

        FrameLayout avatar = new FrameLayout(this);
        avatar.setBackground(round(0xFFFF7A45, 999, 0));
        avatar.setClipToOutline(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(46), dp(46));
        alp.rightMargin = dp(12);
        profile.addView(avatar, alp);

        TextView letter = new TextView(this);
        drawerAvatarLetter = letter;
        letter.setTextSize(20);
        letter.setTextColor(0xFFFFFFFF);
        letter.setTypeface(null, android.graphics.Typeface.BOLD);
        letter.setGravity(Gravity.CENTER);
        letter.setText(profileInitial());
        avatar.addView(letter, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.widget.ImageView avatarImg = new android.widget.ImageView(this);
        drawerAvatarImage = avatarImg;
        avatarImg.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        avatarImg.setVisibility(View.GONE);
        avatar.addView(avatarImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        profile.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        drawerNickView = tileLabel(profileNick(), 17, 0xFFF1F3F6, true);
        drawerNickView.setSingleLine(true);
        drawerNickView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        names.addView(drawerNickView);
        names.addView(tileLabel("профиль", 11, 0xFF8A93A0, false));

        panel.addView(profile);

        panel.addView(drawerItem("Справка", "как подключить и что умеет", R.drawable.ic_system,
                () -> selectTab(TAB_HELP)));
        panel.addView(drawerItem("Настройки", "адрес ПК, порт и токен", R.drawable.ic_settings,
                () -> selectTab(TAB_SETTINGS)));
        panel.addView(drawerItem("Обновления", "версия и установка новой", R.drawable.ic_refresh,
                () -> selectTab(TAB_UPDATES)));

        View spacer = new View(this);
        panel.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView close = tileLabel("Закрыть", 14, 0xFFFF7A45, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(round(0xFF171B22, 18, 0xFF252B34));
        close.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        close.setOnClickListener(v -> closeDrawer());
        panel.addView(close);

        return panel;
    }

    private String profileNick() {
        String custom = prefs == null ? "" : prefs.getString("nick", "");
        if (custom != null && !custom.trim().isEmpty()) return custom.trim();
        if (!pcName.isEmpty()) return pcName;
        if (!host.isEmpty()) return host;
        return "PcPilot";
    }

    private String profileInitial() {
        String n = profileNick();
        return n.isEmpty() ? "P" : n.substring(0, 1).toUpperCase();
    }

    private android.graphics.Bitmap loadAvatarBitmap() {
        if (prefs == null) return null;
        String path = prefs.getString("avatar", "");
        if (path == null || path.isEmpty()) return null;
        try {
            java.io.File f = new java.io.File(path);
            if (!f.exists() || f.length() == 0) return null;
            return android.graphics.BitmapFactory.decodeFile(path);
        } catch (Exception e) {
            return null;
        }
    }

    private void applyAvatar(android.widget.ImageView image, TextView letter) {
        android.graphics.Bitmap bmp = loadAvatarBitmap();
        if (image != null) {
            if (bmp != null) {
                image.setImageBitmap(bmp);
                image.setVisibility(View.VISIBLE);
            } else {
                image.setImageDrawable(null);
                image.setVisibility(View.GONE);
            }
        }
        if (letter != null) {
            if (bmp != null) {
                letter.setVisibility(View.INVISIBLE);
            } else {
                letter.setVisibility(View.VISIBLE);
                letter.setText(profileInitial());
            }
        }
    }

    private void refreshDrawerProfile() {
        if (drawerNickView != null) drawerNickView.setText(profileNick());
        if (drawerAvatarLetter != null) drawerAvatarLetter.setText(profileInitial());
        applyAvatar(drawerAvatarImage, drawerAvatarLetter);
    }

    private View drawerItem(String title, String sub, int iconRes, final Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(0xFF171B22, 18, 0xFF252B34));
        row.setPadding(dp(12), dp(10), dp(10), dp(10));
        row.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setBackground(round(0xFF232830, 12, 0));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(38), dp(38));
        ilp.rightMargin = dp(12);
        row.addView(iconWrap, ilp);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(0xFFFF7A45);
        iconWrap.addView(icon, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(tileLabel(title, 15, 0xFFF1F3F6, true));
        texts.addView(tileLabel(sub, 11, 0xFF8A93A0, false));

        android.widget.ImageView chevron = new android.widget.ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron);
        chevron.setColorFilter(0xFF5A6472);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(16), dp(16)));

        row.setOnClickListener(v -> {
            closeDrawer();
            if (onClick != null) onClick.run();
        });
        pressFeedback(row);
        return row;
    }

    private void openDrawer() {
        if (drawerOpen || drawerPanel == null) return;
        drawerOpen = true;
        refreshDrawerProfile();
        drawerPanel.setVisibility(View.VISIBLE);
        drawerPanel.setTranslationX(-drawerWidthPx);
        drawerPanel.animate().translationX(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        if (drawerScrim != null) {
            drawerScrim.setVisibility(View.VISIBLE);
            drawerScrim.setAlpha(0f);
            drawerScrim.animate().alpha(1f).setDuration(260).start();
        }
    }

    private void closeDrawer() {
        if (!drawerOpen || drawerPanel == null) return;
        drawerOpen = false;
        drawerPanel.animate().translationX(-drawerWidthPx).setDuration(220)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f))
                .withEndAction(() -> {
                    if (!drawerOpen && drawerPanel != null) drawerPanel.setVisibility(View.GONE);
                }).start();
        if (drawerScrim != null) {
            drawerScrim.animate().alpha(0f).setDuration(200)
                    .withEndAction(() -> {
                        if (!drawerOpen && drawerScrim != null) drawerScrim.setVisibility(View.GONE);
                    }).start();
        }
    }

    private ViewGroup buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(18), dp(20), dp(10));

        TextView menuBtn = new TextView(this);
        menuBtn.setText("☰");
        menuBtn.setTextSize(22);
        menuBtn.setTextColor(TEXT);
        menuBtn.setPadding(dp(4), dp(2), dp(14), dp(6));
        menuBtn.setOnClickListener(v -> openDrawer());
        header.addView(menuBtn);

        backBtn = new TextView(this);
        backBtn.setText("‹ Назад");
        backBtn.setTextSize(14);
        backBtn.setTextColor(ACCENT);
        backBtn.setPadding(0, dp(6), dp(12), dp(6));
        backBtn.setVisibility(View.GONE);
        backBtn.setOnClickListener(v -> selectTab(HOME_TAB));
        header.addView(backBtn);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("PcPilot");
        title.setTextSize(24);
        title.setTextColor(TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setOnClickListener(v -> selectTab(HOME_TAB));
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

    private View homeTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0D10);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        dashView = new DashView(this);
        dashView.setId(android.view.View.generateViewId());
        dashView.setListener(new DashView.Listener() {
            public void onTileTap(String id) {
                if (id != null && id.startsWith("__vol:")) {
                    handleDashVolume(id);
                } else {
                    handleDashTileTap(id);
                }
            }
            public void onTileLong(String id) {
                openTileMenu(id);
            }
        });
        scroll.addView(dashView);
        root.addView(scroll);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(dp(10), dp(4), dp(10), dp(10));
        chips.setBackgroundColor(0xFF0B0D10);
        root.addView(chips);
        dashChipsRow = chips;

        int savedActive = prefs.getInt("dash_active", 0);
        if (savedActive < 0 || savedActive >= scenarioCount()) savedActive = 0;
        activeScenario = savedActive;
        renderScenarioChips();
        applyScenarioToDash();
        return root;
    }

    private void migrateScenarios() {
        if (prefs == null) return;
        String raw = prefs.getString("dash_scenarios", "");
        if (raw == null || raw.isEmpty()) return;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            int removeIdx = -1;
            for (int i = 0; i < arr.length(); i++) {
                if ("Тест 2".equals(arr.optString(i))) {
                    removeIdx = i;
                    break;
                }
            }
            if (removeIdx < 0) return;
            org.json.JSONArray out = new org.json.JSONArray();
            java.util.List<String> layouts = new java.util.ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                layouts.add(prefs.getString("dash_layout_" + i, null));
                if (i != removeIdx) out.put(arr.optString(i));
            }
            android.content.SharedPreferences.Editor ed = prefs.edit();
            for (int i = 0; i < arr.length(); i++) ed.remove("dash_layout_" + i);
            int j = 0;
            for (int i = 0; i < arr.length(); i++) {
                if (i == removeIdx) continue;
                String l = layouts.get(i);
                if (l != null) ed.putString("dash_layout_" + j, l);
                j++;
            }
            ed.putString("dash_scenarios", out.toString());
            int active = prefs.getInt("dash_active", 0);
            if (active > removeIdx) active--;
            if (active >= out.length()) active = Math.max(0, out.length() - 1);
            ed.putInt("dash_active", active);
            ed.apply();
        } catch (Exception ignored) {
        }
    }

    private void renderScenarioChips() {
        if (dashChipsRow == null) return;
        dashChipsRow.removeAllViews();
        int count = scenarioCount();
        for (int i = 0; i < count; i++) {
            final int idx = i;
            String name = scenarioName(i);
            boolean active = i == activeScenario;
            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(14), dp(10), dp(14), dp(10));
            chip.setBackground(round(active ? 0xFF2A2F37 : 0xFF161A20, 20, active ? 0 : 0xFF262B33));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
            lp.rightMargin = dp(8);
            chip.setLayoutParams(lp);
            chip.setClickable(true);
            if (active) {
                View dot = new View(this);
                dot.setBackground(round(0xFFFF7A45, 8, 0));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(8), dp(8));
                dlp.rightMargin = dp(8);
                chip.addView(dot, dlp);
            }
            TextView tv = tileLabel(name, 14, active ? 0xFFFFFFFF : 0xFFC7CDD6, active);
            chip.addView(tv);
            chip.setOnClickListener(v -> switchScenario(idx));
            chip.setOnLongClickListener(v -> {
                openScenarioMenu(idx);
                return true;
            });
            dashChipsRow.addView(chip);
        }
        LinearLayout plus = new LinearLayout(this);
        plus.setGravity(Gravity.CENTER_VERTICAL);
        plus.setPadding(dp(12), dp(10), dp(12), dp(10));
        plus.setBackground(round(0xFF161A20, 20, 0xFF262B33));
        plus.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView pt = tileLabel("+", 18, 0xFFC7CDD6, true);
        plus.addView(pt);
        plus.setOnClickListener(v -> addScenario());
        dashChipsRow.addView(plus);
    }

    private void switchScenario(int idx) {
        if (idx < 0 || idx >= scenarioCount()) return;
        activeScenario = idx;
        prefs.edit().putInt("dash_active", idx).apply();
        renderScenarioChips();
        applyScenarioToDash();
        fetchDash();
    }

    private String scenarioName(int idx) {
        String raw = prefs.getString("dash_scenarios", DEFAULT_SCENARIOS_JSON);
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            return arr.optString(idx, "Сценарий");
        } catch (Exception e) {
            try {
                return new org.json.JSONArray(DEFAULT_SCENARIOS_JSON).optString(idx, "Сценарий");
            } catch (Exception e2) {
                return "Сценарий";
            }
        }
    }

    private int scenarioCount() {
        String raw = prefs.getString("dash_scenarios", DEFAULT_SCENARIOS_JSON);
        try {
            return Math.max(1, new org.json.JSONArray(raw).length());
        } catch (Exception e) {
            return 6;
        }
    }

    private void addScenario() {
        final EditText input = new EditText(this);
        input.setHint("Название сценария (например, «Стрим»)");
        input.setHintTextColor(FAINT);
        input.setTextColor(TEXT);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setBackground(round(FIELD, 12, STROKE));
        input.setPadding(dp(12), dp(12), dp(12), dp(12));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(18), dp(10), dp(18), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Новый сценарий")
                .setView(wrap)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Добавить", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    try {
                        org.json.JSONArray arr = new org.json.JSONArray(prefs.getString("dash_scenarios", DEFAULT_SCENARIOS_JSON));
                        arr.put(name);
                        prefs.edit().putString("dash_scenarios", arr.toString()).apply();
                        switchScenario(arr.length() - 1);
                    } catch (Exception ignored) {
                    }
                })
                .show();
    }

    private void openScenarioMenu(final int idx) {
        String[] items = {"Переименовать", "Сбросить плитки", "Удалить сценарий"};
        new AlertDialog.Builder(this)
                .setTitle("Сценарий «" + scenarioName(idx) + "»")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        final EditText input = new EditText(this);
                        input.setText(scenarioName(idx));
                        input.setTextColor(TEXT);
                        input.setTextSize(15);
                        input.setSingleLine(true);
                        input.setBackground(round(FIELD, 12, STROKE));
                        input.setPadding(dp(12), dp(12), dp(12), dp(12));
                        FrameLayout wrap = new FrameLayout(this);
                        wrap.setPadding(dp(18), dp(10), dp(18), 0);
                        wrap.addView(input);
                        new AlertDialog.Builder(this)
                                .setTitle("Название сценария")
                                .setView(wrap)
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Сохранить", (dd, ww) -> {
                                    String name = input.getText().toString().trim();
                                    if (name.isEmpty()) return;
                                    try {
                                        org.json.JSONArray arr = new org.json.JSONArray(prefs.getString("dash_scenarios", DEFAULT_SCENARIOS_JSON));
                                        arr.put(idx, name);
                                        prefs.edit().putString("dash_scenarios", arr.toString()).apply();
                                        renderScenarioChips();
                                    } catch (Exception ignored) {
                                    }
                                })
                                .show();
                    } else if (which == 1) {
                        prefs.edit().remove("dash_layout_" + idx).apply();
                        applyScenarioToDash();
                    } else if (which == 2) {
                        try {
                            org.json.JSONArray arr = new org.json.JSONArray(prefs.getString("dash_scenarios", DEFAULT_SCENARIOS_JSON));
                            if (arr.length() <= 1) {
                                Toast.makeText(this, "Нельзя удалить последний сценарий", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            org.json.JSONArray out = new org.json.JSONArray();
                            for (int i = 0; i < arr.length(); i++) if (i != idx) out.put(arr.optString(i));
                            prefs.edit().putString("dash_scenarios", out.toString()).apply();
                            prefs.edit().remove("dash_layout_" + idx).apply();
                            activeScenario = Math.max(0, Math.min(activeScenario, out.length() - 1));
                            prefs.edit().putInt("dash_active", activeScenario).apply();
                            renderScenarioChips();
                            applyScenarioToDash();
                        } catch (Exception ignored) {
                        }
                    }
                })
                .show();
    }

    private org.json.JSONArray defaultTilesForScenario(int idx) {
        try {
            org.json.JSONArray all = new org.json.JSONArray(DEFAULT_SCENARIOS_JSON);
            String name = all.optString(idx, "");
            if (name.equals("Тест")) {
                return new org.json.JSONArray(
                        "[\"broadcast\",\"record\",\"scene\",\"fps\",\"mic\",\"repeat\",\"vol\",\"chat\",\"hotkey\",\"sound\"]");
            }
            if (name.equals("Игра")) {
                return new org.json.JSONArray(
                        "[\"fps\",\"gpu\",\"cpu\",\"ping\",\"mic\",\"vol\",\"media\",\"prepare\",\"repeat\",\"lock\"]");
            }
            if (name.equals("Стрим")) {
                return new org.json.JSONArray(
                        "[\"broadcast\",\"record\",\"scene\",\"fps\",\"mic\",\"repeat\",\"vol\",\"sound\",\"hotkey\"]");
            }
            if (name.equals("Офис") || name.equals("Работа")) {
                return new org.json.JSONArray(
                        "[\"clock\",\"weather\",\"media\",\"screenshot\",\"lock\",\"turnoff\",\"files\",\"touchpad\",\"vol\",\"system\"]");
            }
            return new org.json.JSONArray(
                    "[\"fps\",\"gpu\",\"cpu\",\"ping\",\"mic\",\"vol\",\"clock\",\"weather\",\"sound\",\"system\"]");
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    private org.json.JSONArray scenarioTileIds(int idx) {
        String raw = prefs.getString("dash_layout_" + idx, null);
        if (raw != null) {
            try {
                return new org.json.JSONArray(raw);
            } catch (Exception ignored) {
            }
        }
        return defaultTilesForScenario(idx);
    }

    private void saveScenarioTiles(int idx, org.json.JSONArray ids) {
        prefs.edit().putString("dash_layout_" + idx, ids.toString()).apply();
    }

    private void dismissMediaDialog() {
        if (mediaDialog != null) {
            try { mediaDialog.dismiss(); } catch (Exception ignored) { }
        }
        mediaDialog = null;
        mediaArtView = null;
        mediaArtPlaceholder = null;
        mediaDialogTitle = null;
        mediaDialogArtist = null;
        mediaSeek = null;
        mediaPosText = null;
        mediaDurText = null;
        mediaControls = null;
        mediaVolSeek = null;
        mediaVolVal = null;
        mediaSeekDragging = false;
        mediaVolTouching = false;
        mediaArtLoadedKey = "";
    }

    private void showMediaPlayerDialog() {
        if (paused || host.isEmpty()) {
            Toast.makeText(this, "Нет связи с ПК", Toast.LENGTH_SHORT).show();
            return;
        }
        dismissMediaDialog();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(14));
        root.setBackground(round(0xFF10141A, 24, 0xFF252B34));

        FrameLayout artWrap = new FrameLayout(this);
        artWrap.setBackground(round(0xFF1B2026, 20, 0xFF252B34));
        artWrap.setClipToOutline(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(190), dp(190));
        alp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(artWrap, alp);

        TextView placeholder = tileLabel("♪", 64, 0xFF5A6472, true);
        placeholder.setGravity(Gravity.CENTER);
        artWrap.addView(placeholder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mediaArtPlaceholder = placeholder;

        android.widget.ImageView art = new android.widget.ImageView(this);
        art.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        art.setVisibility(View.GONE);
        artWrap.addView(art, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mediaArtView = art;

        mediaDialogTitle = tileLabel("—", 18, 0xFFF1F3F6, true);
        mediaDialogTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        mediaDialogTitle.setSingleLine(true);
        mediaDialogTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        root.addView(mediaDialogTitle, tlp);

        mediaDialogArtist = tileLabel("", 13, 0xFF8A93A0, false);
        mediaDialogArtist.setGravity(Gravity.CENTER_HORIZONTAL);
        mediaDialogArtist.setSingleLine(true);
        mediaDialogArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams al2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al2.topMargin = dp(2);
        root.addView(mediaDialogArtist, al2);

        mediaSeek = makeSeek(1000, 0, 0xFFFF7A45, 0x33FFFFFF);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(6);
        root.addView(mediaSeek, slp);
        mediaSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser && mediaPosText != null) {
                    mediaPosText.setText(fmtMs((long) ((double) progress / 1000.0 * dashMediaDur)));
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                mediaSeekDragging = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                mediaSeekDragging = false;
                long pos = (long) ((double) s.getProgress() / 1000.0 * dashMediaDur);
                sendDashCommand("/api/media?action=seek&pos=" + pos, "Перемотка");
            }
        });

        LinearLayout times = rowBox();
        mediaPosText = tileLabel("0:00", 11, 0xFF8A93A0, false);
        times.addView(mediaPosText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mediaDurText = tileLabel("0:00", 11, 0xFF8A93A0, false);
        mediaDurText.setGravity(Gravity.END);
        times.addView(mediaDurText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(times);

        mediaControls = new MediaControlsView(this);
        mediaControls.setListener(action -> {
            if ("playpause".equals(action)) sendDashCommand("/api/media?action=playpause", "Пауза / продолжить");
            else if ("stop".equals(action)) sendDashCommand("/api/media?action=stop", "Стоп");
            else if ("next".equals(action)) sendDashCommand("/api/media?action=next", "Следующий трек");
            else if ("prev".equals(action)) sendDashCommand("/api/media?action=prev", "Предыдущий трек");
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(84));
        clp.topMargin = dp(4);
        root.addView(mediaControls, clp);

        LinearLayout volRow = rowBox();
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        volRow.setPadding(0, dp(4), 0, 0);
        volRow.addView(tileLabel("Громкость", 12, 0xFF8A93A0, false));
        mediaVolSeek = makeSeek(100, pcVol, 0xFFFF7A45, 0x33FFFFFF);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        vlp.leftMargin = dp(10);
        vlp.rightMargin = dp(8);
        volRow.addView(mediaVolSeek, vlp);
        mediaVolVal = tileLabel(pcVol + "%", 12, 0xFFF1F3F6, true);
        volRow.addView(mediaVolVal);
        mediaVolSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser) {
                    mediaVolVal.setText(p + "%");
                    pcVol = p;
                    lastUserAudioChangeAt = System.currentTimeMillis();
                    if (volSendScheduled >= 0) pingHandler.removeCallbacks(volSendTask);
                    volSendScheduled = (int) (System.currentTimeMillis() & 0x3FFFFFFF);
                    pingHandler.postDelayed(volSendTask, 120);
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                mediaVolTouching = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                mediaVolTouching = false;
                sendCommand("/api/volume?value=" + pcVol);
            }
        });
        root.addView(volRow);

        mediaDialog = new AlertDialog.Builder(this).setView(root).create();
        mediaDialog.setOnDismissListener(d -> {
            mediaDialog = null;
            mediaArtView = null;
            mediaArtPlaceholder = null;
            mediaDialogTitle = null;
            mediaDialogArtist = null;
            mediaSeek = null;
            mediaPosText = null;
            mediaDurText = null;
            mediaControls = null;
            mediaVolSeek = null;
            mediaVolVal = null;
            mediaSeekDragging = false;
            mediaVolTouching = false;
        });
        mediaDialog.show();
        applyMediaToDialog();
        fetchDash();
    }

    private void applyMediaToDialog() {
        if (mediaDialogTitle == null) return;
        mediaDialogTitle.setText(dashMediaTitle.isEmpty() ? "Ничего не играет" : dashMediaTitle);
        String sub = dashMediaArtist;
        if (sub.isEmpty()) sub = dashMediaSource;
        mediaDialogArtist.setText(sub);
        if (!mediaSeekDragging && mediaSeek != null) {
            int prog = dashMediaDur > 0 ? (int) Math.round(1000.0 * dashMediaPos / dashMediaDur) : 0;
            mediaSeek.setProgress(clampInt(prog, 0, 1000));
            if (mediaPosText != null) mediaPosText.setText(fmtMs(dashMediaPos));
        }
        if (mediaDurText != null) mediaDurText.setText(fmtMs(dashMediaDur));
        if (mediaControls != null) mediaControls.setPlaying("playing".equals(dashMediaStatus));
        if (mediaVolVal != null) mediaVolVal.setText(pcVol + "%");
        if (mediaVolSeek != null && !mediaVolTouching) mediaVolSeek.setProgress(clampInt(pcVol, 0, 100));
        updateMediaArt();
    }

    private void updateMediaArt() {
        if (mediaArtView == null) return;
        String key = dashMediaTitle + "|" + dashMediaArtist;
        if (key.equals(mediaArtLoadedKey)) return;
        mediaArtLoadedKey = key;
        boolean hasArt = mediaHasArt && !dashMediaTitle.isEmpty();
        if (!hasArt) {
            mediaArtView.setVisibility(View.GONE);
            if (mediaArtPlaceholder != null) mediaArtPlaceholder.setVisibility(View.VISIBLE);
            return;
        }
        android.graphics.Bitmap cached = mediaArtCache.get(key);
        if (cached != null) {
            mediaArtView.setImageBitmap(cached);
            mediaArtView.setVisibility(View.VISIBLE);
            if (mediaArtPlaceholder != null) mediaArtPlaceholder.setVisibility(View.GONE);
            return;
        }
        loadMediaArt(key);
    }

    private void loadMediaArt(final String key) {
        final String h = host;
        final int p = port;
        new Thread(() -> {
            byte[] data = httpGetBytes(h, p, "/api/media/art");
            android.graphics.Bitmap bmp = null;
            if (data != null && data.length > 0) {
                bmp = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
            }
            final android.graphics.Bitmap result = bmp;
            if (result != null) {
                mediaArtCache.put(key, result);
            }
            runOnUiThread(() -> {
                if (mediaArtView == null || !key.equals(mediaArtLoadedKey)) return;
                if (result != null) {
                    mediaArtView.setImageBitmap(result);
                    mediaArtView.setVisibility(View.VISIBLE);
                    if (mediaArtPlaceholder != null) mediaArtPlaceholder.setVisibility(View.GONE);
                } else {
                    mediaArtView.setVisibility(View.GONE);
                    if (mediaArtPlaceholder != null) mediaArtPlaceholder.setVisibility(View.VISIBLE);
                }
            });
        }).start();
    }

    private byte[] httpGetBytes(String h, int p, String path) {
        try {
            URL url = Net.makeUrl(h, p, path, token);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(6000);
            if (conn.getResponseCode() == 200) {
                java.io.InputStream in = conn.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                conn.disconnect();
                return bo.toByteArray();
            }
            conn.disconnect();
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String fmtMs(long ms) {
        if (ms < 0) ms = 0;
        long total = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", total / 60, total % 60);
    }

    private void openPrepareDialog() {
        if (host.isEmpty() || paused) {
            Toast.makeText(this, "Нет связи с ПК", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            String body = httpGetText(host, port, "/api/apps/running");
            runOnUiThread(() -> {
                if (body == null) {
                    Toast.makeText(this, "Нет связи с ПК", Toast.LENGTH_SHORT).show();
                    return;
                }
                final java.util.List<String> names = new java.util.ArrayList<>();
                java.util.List<String> labels = new java.util.ArrayList<>();
                final java.util.Set<String> preselect = new java.util.HashSet<>();
                String saved = prefs.getString("prepare_close", "chrome,msedge,Telegram,Discord,steamwebhelper");
                for (String s : saved.split(",")) if (!s.trim().isEmpty()) preselect.add(s.trim());
                try {
                    org.json.JSONArray arr = new org.json.JSONObject(body).optJSONArray("items");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            org.json.JSONObject it = arr.optJSONObject(i);
                            if (it == null) continue;
                            String n = it.optString("name", "");
                            if (n.isEmpty() || names.contains(n)) continue;
                            names.add(n);
                            labels.add(n + " — " + it.optString("title", "") + " (" + it.optInt("memMb", 0) + " МБ)");
                        }
                    }
                } catch (Exception ignored) {
                }
                final boolean[] checked = new boolean[names.size()];
                for (int i = 0; i < names.size(); i++) checked[i] = preselect.contains(names.get(i));
                new AlertDialog.Builder(this)
                        .setTitle("Перед игрой")
                        .setMultiChoiceItems(labels.toArray(new String[0]), checked,
                                (dd, which, isChecked) -> checked[which] = isChecked)
                        .setNegativeButton("Отмена", null)
                        .setNeutralButton("Только память",
                                (dd, ww) -> sendDashCommand("/api/apps/memory", "Память очищена"))
                        .setPositiveButton("Подготовить", (dd, ww) -> {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < names.size(); i++) {
                                if (checked[i]) {
                                    if (sb.length() > 0) sb.append(',');
                                    sb.append(names.get(i));
                                }
                            }
                            prefs.edit().putString("prepare_close", sb.toString()).apply();
                            sendDashCommand("/api/apps/prepare?close=" + wpEncode(sb.toString()),
                                    "Приложения закрыты, память очищена");
                        })
                        .show();
            });
        }).start();
    }

    private void openClipboardDialog() {
        if (host.isEmpty() || paused) {
            Toast.makeText(this, "Нет связи с ПК", Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            String body = httpGetText(host, port, "/api/clipboard");
            runOnUiThread(() -> {
                String text = "";
                if (body != null) {
                    try {
                        text = new org.json.JSONObject(body).optString("text", "");
                    } catch (Exception ignored) {
                    }
                }
                final EditText input = new EditText(this);
                input.setText(text);
                input.setHint("Текст буфера обмена");
                input.setHintTextColor(FAINT);
                input.setTextColor(TEXT);
                input.setTextSize(15);
                input.setSingleLine(false);
                input.setMinLines(3);
                input.setGravity(Gravity.TOP | Gravity.START);
                input.setBackground(round(FIELD, 12, STROKE));
                input.setPadding(dp(12), dp(10), dp(12), dp(10));
                FrameLayout wrap = new FrameLayout(this);
                wrap.setPadding(dp(18), dp(8), dp(18), 0);
                wrap.addView(input);
                new AlertDialog.Builder(this)
                        .setTitle("Файлы и буфер")
                        .setView(wrap)
                        .setNegativeButton("Закрыть", null)
                        .setNeutralButton("Скопировать", (dd, ww) -> copyToPhoneClipboard(input.getText().toString()))
                        .setPositiveButton("В буфер ПК", (dd, ww) -> postClipboardText(input.getText().toString()))
                        .show();
            });
        }).start();
    }

    private void copyToPhoneClipboard(String text) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("PcPilot", text));
            Toast.makeText(this, "Скопировано в телефон", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось скопировать", Toast.LENGTH_SHORT).show();
        }
    }

    private void postClipboardText(final String text) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            String out = "Нет связи с ПК";
            try {
                URL url = Net.makeUrl(h, p, "/api/clipboard", token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(5000);
                byte[] data = text.getBytes("UTF-8");
                conn.setFixedLengthStreamingMode(data.length);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(data);
                os.close();
                int code = conn.getResponseCode();
                java.io.InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                String resp = "";
                if (in != null) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[1024];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close();
                    resp = new String(bo.toByteArray(), "UTF-8");
                }
                conn.disconnect();
                org.json.JSONObject j = new org.json.JSONObject(resp);
                out = j.optBoolean("ok", false) ? "Текст сохранён в буфер ПК" : j.optString("error", "Ошибка");
            } catch (Exception ignored) {
            }
            final String msg = out;
            runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
        }).start();
    }

    private void applyScenarioToDash() {
        if (dashView == null) return;
        org.json.JSONArray ids = scenarioTileIds(activeScenario);
        java.util.List<DashView.Tile> tiles = new java.util.ArrayList<>();
        for (int i = 0; i < ids.length(); i++) {
            String id = ids.optString(i);
            DashView.Tile t = tileById(id);
            if (t != null) tiles.add(t);
        }
        dashView.setScenario(tiles);
    }

    private DashView.Tile tileById(String id) {
        if (id == null) return null;
        if (id.startsWith("hk:")) {
            String keys = id.substring(3);
            DashView.Tile t = new DashView.Tile();
            t.id = id; t.type = "action"; t.title = keys; t.sub = "Клавиши"; t.arg = id;
            t.color = 0xFF232830;
            return t;
        }
        if (id.startsWith("app:")) {
            String name = id.substring(4);
            DashView.Tile t = new DashView.Tile();
            t.id = id; t.type = "action"; t.title = name; t.sub = "Запуск"; t.arg = id;
            t.color = 0xFF232830;
            return t;
        }
        if (id.startsWith("open:")) {
            int tab = 0;
            try { tab = Integer.parseInt(id.substring(5)); } catch (Exception ignored) { }
            DashView.Tile t = new DashView.Tile();
            t.id = id; t.type = "tab"; t.title = tab >= 0 && tab < TABS.length ? TABS[tab] : "Раздел";
            t.sub = "Раздел"; t.arg = String.valueOf(tab);
            t.color = 0xFF232830;
            return t;
        }
        DashView.Tile t = new DashView.Tile();
        t.id = id;
        t.type = "native";
        t.color = 0xFF171B22;
        switch (id) {
            case "broadcast": t.title = "Начать эфир"; t.sub = "OBS"; break;
            case "record": t.title = "Запись"; t.sub = "OBS"; break;
            case "scene": t.title = "Сцены OBS"; t.sub = ""; break;
            case "fps": t.title = "FPS, игра"; t.sub = ""; break;
            case "game": t.title = "Игра"; t.sub = ""; break;
            case "gpu": t.title = "Видеокарта"; t.sub = ""; break;
            case "cpu": t.title = "Процессор"; t.sub = ""; break;
            case "ping": t.title = "Пинг"; t.sub = ""; break;
            case "mic":
                t.title = "Микрофон"; t.sub = ""; t.color = 0xFF7A3B27; break;
            case "vol":
                t.title = "Громкость"; t.sub = ""; t.color = 0xFF2A3024; break;
            case "sound":
                t.title = "Звук"; t.sub = ""; t.color = 0xFF2A3024; break;
            case "repeat": t.title = "Повтор"; t.sub = "OBS"; break;
            case "chat": t.title = "Чат"; t.sub = "Twitch"; break;
            case "hotkey": t.title = "Отметка"; t.sub = "Ctrl Alt M"; break;
            case "media": t.title = "Плеер"; t.sub = ""; break;
            case "clock": t.title = "Часы"; t.sub = ""; break;
            case "weather": t.title = "Погода"; t.sub = ""; break;
            case "prepare": t.title = "Перед игрой"; t.sub = ""; break;
            case "screenshot": t.title = "Снимок"; t.sub = "Win Shift S"; break;
            case "lock": t.title = "Заблокировать"; t.sub = ""; break;
            case "turnoff": t.title = "Выключить"; t.sub = "через час"; break;
            case "files": t.title = "Файлы и буфер"; t.sub = ""; break;
            case "touchpad": t.title = "Тачпад"; t.sub = ""; break;
            case "system": t.title = "Система"; t.sub = ""; break;
            default: return null;
        }
        return t;
    }

    private void handleDashVolume(String payload) {
        String[] parts = payload.split(":");
        if (parts.length < 3) return;
        int v = 0;
        try { v = Integer.parseInt(parts[2]); } catch (Exception ignored) { return; }
        pcVol = v;
        lastUserAudioChangeAt = System.currentTimeMillis();
        prefs.edit().putInt("vol", v).apply();
        if (volSendScheduled >= 0) pingHandler.removeCallbacks(volSendTask);
        volSendScheduled = (int) (System.currentTimeMillis() & 0x3FFFFFFF);
        pingHandler.postDelayed(volSendTask, 120);
    }

    private void handleDashTileTap(final String id) {
        if (id == null) return;
        if (id.startsWith("open:")) {
            int idx = 0;
            try { idx = Integer.parseInt(id.substring(5)); } catch (Exception ignored) { }
            selectTab(idx);
            return;
        }
        if (!connected) {
            Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
            return;
        }
        if (id.startsWith("__media:")) {
            String act = id.substring(8);
            String msg;
            switch (act) {
                case "stop": msg = "Стоп"; break;
                case "next": msg = "Следующий трек"; break;
                case "prev": msg = "Предыдущий трек"; break;
                default: msg = "Пауза / продолжить"; break;
            }
            sendDashCommand("/api/media?action=" + wpEncode(act), msg);
            return;
        }
        switch (id) {
            case "broadcast":
                sendDashCommand("/api/obs/stream?action=" + (obsStreaming ? "stop" : "start"),
                        obsStreaming ? "Эфир остановлен" : "Эфир запущен");
                break;
            case "record":
                sendDashCommand("/api/obs/record?action=" + (obsRecording ? "stop" : "start"),
                        obsRecording ? "Запись остановлена" : "Запись запущена");
                break;
            case "repeat":
                if (!obsReplay) sendDashCommand("/api/obs/replay?action=start", "Буфер повтора включён");
                else sendDashCommand("/api/obs/replay?action=save", "Сохранение повтора");
                break;
            case "scene":
                if (obsScenes.isEmpty()) {
                    Toast.makeText(this, obsConnected ? "Сцен нет" : "OBS не запущен", Toast.LENGTH_SHORT).show();
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle("Сцена OBS")
                            .setItems(obsScenes.toArray(new String[0]), (d, w) ->
                                    sendDashCommand("/api/obs/scene?name=" + wpEncode(obsScenes.get(w)),
                                            "Сцена: " + obsScenes.get(w)))
                            .show();
                }
                break;
            case "gpu": selectTab(2); break;
            case "system": selectTab(5); break;
            case "touchpad": selectTab(4); break;
            case "files":
                openClipboardDialog();
                break;
            case "prepare":
                openPrepareDialog();
                break;
            case "hotkey":
                sendDashCommand("/api/hotkey?keys=" + wpEncode("ctrl+alt+m"), "Отметка отправлена");
                break;
            case "chat":
                Toast.makeText(this, "Чат Twitch появится позже", Toast.LENGTH_SHORT).show();
                break;
            case "screenshot":
                sendDashCommand("/api/screenshot?mode=clip", "Снимок области: Ctrl+Shift+Win+S");
                break;
            case "lock":
                confirmDash("Заблокировать ПК?", "Экран блокировки Windows.", "/api/power?action=lock", "Компьютер заблокирован");
                break;
            case "turnoff":
                openTurnOffDialog();
                break;
            case "media":
                showMediaPlayerDialog();
                break;
            case "vol":
                sendDashCommand("/api/mute?value=" + (pcMuted ? "0" : "1"), pcMuted ? "Звук включён" : "Звук заглушён");
                break;
            case "sound":
                sendDashCommand("/api/mute?value=" + (pcMuted ? "0" : "1"), pcMuted ? "Звук включён" : "Звук заглушён");
                break;
            case "mic":
                sendDashCommand("/api/micmute?value=" + (pcMicMuted ? "0" : "1"), pcMicMuted ? "Микрофон включён" : "Микрофон выключен");
                break;
            case "clock":
            case "weather":
                break;
            default:
                if (id.startsWith("hk:")) {
                    sendDashCommand("/api/hotkey?keys=" + wpEncode(id.substring(3).replace(' ', '+')), "Отправлено: " + id.substring(3));
                } else if (id.startsWith("app:")) {
                    sendDashCommand("/api/apps/launch?name=" + wpEncode(id.substring(4)), "Запуск: " + id.substring(4));
                }
                break;
        }
    }

    private void openTileMenu(final String id) {
        if (id == null) return;
        java.util.List<String> labels = new java.util.ArrayList<>();
        final java.util.List<String> actions = new java.util.ArrayList<>();
        if (!id.startsWith("hk:") && !id.startsWith("app:") && !id.startsWith("open:")) {
            labels.add("⠿ Вверх панели");
            actions.add("up");
            labels.add("Убрать плитку");
            actions.add("remove");
        }
        if (id.equals("turnoff")) {
            labels.add("Выключить через 30 минут");
            actions.add("t30");
            labels.add("Выключить через 1 час");
            actions.add("t60");
            labels.add("Выключить через 2 часа");
            actions.add("t120");
            labels.add("Отменить таймер");
            actions.add("t0");
        }
        labels.add("Добавить плитку…");
        actions.add("add");
        new AlertDialog.Builder(this)
                .setTitle("Плитка")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    String act = actions.get(w);
                    if (act.equals("up")) {
                        moveTileUp(id);
                    } else if (act.equals("remove")) {
                        org.json.JSONArray ids = scenarioTileIds(activeScenario);
                        org.json.JSONArray out = new org.json.JSONArray();
                        for (int i = 0; i < ids.length(); i++) {
                            if (!ids.optString(i).equals(id)) out.put(ids.optString(i));
                        }
                        saveScenarioTiles(activeScenario, out);
                        applyScenarioToDash();
                    } else if (act.startsWith("t")) {
                        int min = 0;
                        try { min = Integer.parseInt(act.substring(1)); } catch (Exception ignored) { }
                        if (min == 0) sendDashCommand("/api/power?action=cancel_timer", "Таймер отменён");
                        else {
                            turnOffMinutes = min;
                            sendDashCommand("/api/power?action=shutdown_timer&minutes=" + min, "Выключение через " + min + " мин");
                        }
                    } else if (act.equals("add")) {
                        openAddTileDialog();
                    }
                })
                .show();
    }

    private void moveTileUp(String id) {
        org.json.JSONArray ids = scenarioTileIds(activeScenario);
        java.util.List<String> list = new java.util.ArrayList<>();
        for (int i = 0; i < ids.length(); i++) list.add(ids.optString(i));
        int pos = list.indexOf(id);
        if (pos <= 0) return;
        list.remove(pos);
        list.add(0, id);
        saveScenarioTiles(activeScenario, new org.json.JSONArray(list));
        applyScenarioToDash();
    }

    private void openAddTileDialog() {
        final String[] allIds = {"broadcast", "record", "scene", "repeat", "fps", "game", "gpu", "cpu", "ping",
                "mic", "vol", "sound", "media", "clock", "weather", "screenshot", "lock", "turnoff", "files",
                "touchpad", "system", "chat", "hotkey"};
        String[] names = {"Начать эфир (OBS)", "Запись (OBS)", "Сцены OBS", "Повтор (OBS)", "FPS", "Игра FPS",
                "Видеокарта", "Процессор", "Пинг", "Микрофон", "Громкость", "Звук", "Плеер", "Часы", "Погода",
                "Снимок области", "Заблокировать", "Выключить через час", "Файлы и буфер", "Тачпад", "Система",
                "Чат", "Клавиши Ctrl Alt M"};
        new AlertDialog.Builder(this)
                .setTitle("Добавить плитку")
                .setItems(names, (d, w) -> {
                    org.json.JSONArray ids = scenarioTileIds(activeScenario);
                    ids.put(allIds[w]);
                    saveScenarioTiles(activeScenario, ids);
                    applyScenarioToDash();
                })
                .show();
    }

    private void confirmDash(String title, String msg, final String path, final String okMsg) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Да", (d, w) -> sendDashCommand(path, okMsg))
                .show();
    }

    private void openTurnOffDialog() {
        final int[] mins = {30, 60, 120, 180};
        String[] names = {"30 минут", "1 час", "2 часа", "3 часа", "Отменить таймер"};
        new AlertDialog.Builder(this)
                .setTitle("Выключить ПК через")
                .setItems(names, (d, w) -> {
                    if (w >= mins.length) {
                        sendDashCommand("/api/power?action=cancel_timer", "Таймер выключения отменён");
                    } else {
                        turnOffMinutes = mins[w];
                        dashView.setTurnOffMinutes(turnOffMinutes);
                        sendDashCommand("/api/power?action=shutdown_timer&minutes=" + turnOffMinutes,
                                "ПК выключится через " + turnOffMinutes + " мин");
                    }
                })
                .show();
    }

    private void sendDashCommand(final String path, final String okMsg) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            String out = "Нет связи с ПК";
            try {
                String resp = httpGetText(h, p, path);
                if (resp != null) {
                    org.json.JSONObject o = new org.json.JSONObject(resp);
                    if (o.optBoolean("ok", false)) out = okMsg;
                    else {
                        String err = o.optString("error", "");
                        out = err.isEmpty() ? okMsg : err;
                    }
                }
            } catch (Exception ignored) {
            }
            final String msg = out;
            runOnUiThread(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                fetchDash();
            });
        }).start();
    }

    private void fetchDash() {
        if (host.isEmpty() || paused || !connected || dashRequestRunning) return;
        dashRequestRunning = true;
        final String h = host;
        final int p = port;
        new Thread(() -> {
            String body = null;
            try {
                body = httpGetText(h, p, "/api/dash");
            } catch (Exception ignored) {
            }
            final String b = body;
            runOnUiThread(() -> {
                dashRequestRunning = false;
                if (b == null || paused) return;
                try {
                    applyDashJson(new org.json.JSONObject(b));
                } catch (Exception ignored) {
                }
            });
        }).start();
    }

    private void applyDashJson(org.json.JSONObject o) {
        if (paused || dashView == null) return;
        dashLoaded = true;
        org.json.JSONObject gpu = o.optJSONObject("gpu");
        org.json.JSONObject cpu = o.optJSONObject("cpu");
        org.json.JSONObject mem = o.optJSONObject("memory");
        org.json.JSONObject fps = o.optJSONObject("fps");
        org.json.JSONObject audio = o.optJSONObject("audio");
        org.json.JSONObject obs = o.optJSONObject("obs");
        org.json.JSONObject weather = o.optJSONObject("weather");
        org.json.JSONObject shutdown = o.optJSONObject("shutdown");
        org.json.JSONObject media = o.optJSONObject("media");

        if (gpu != null) {
            gpuPct = gpu.optInt("load", 0);
            gpuTemp = gpu.has("temperature") && !gpu.isNull("temperature") ? gpu.optInt("temperature", -1) : -1;
            Integer clock = gpu.has("clock") && !gpu.isNull("clock") ? gpu.optInt("clock", 0) : null;
            gpuClock = clock == null ? "—" : String.valueOf(clock);
            gpuTempText = gpuTemp >= 0 ? String.valueOf(gpuTemp) : "—";
        }
        if (cpu != null) cpuPct = cpu.optInt("percent", 0);
        memPct = mem != null ? mem.optInt("percent", 0) : 0;
        if (fps != null && fps.optBoolean("available", false) && fps.has("fps") && !fps.isNull("fps")) {
            int f = fps.optInt("fps", 0);
            dashFpsValue = f;
            dashView.addFpsPoint(f);
        }
        if (audio != null) {
            if (audio.has("volume") && !audio.isNull("volume")) {
                pcVol = audio.optInt("volume", pcVol);
                if (!volDragging) volPctShown = pcVol;
            }
            pcMuted = audio.optBoolean("muted", false);
            if (audio.has("mic") && !audio.isNull("mic")) {
                pcMic = audio.optInt("mic", pcMic);
                micPctShown = pcMic;
            }
            pcMicMuted = audio.optBoolean("micMuted", false);
            audioLoaded = true;
            if (dashView != null) dashView.setMicMuted(pcMicMuted);
        }
        if (obs != null) {
            obsConnected = obs.optBoolean("connected", false);
            obsStreaming = obs.optBoolean("streaming", false);
            obsRecording = obs.optBoolean("recording", false);
            obsReplay = obs.optBoolean("replay", false);
            obsScene = obs.optString("scene", "");
            obsScenes.clear();
            org.json.JSONArray sc = obs.optJSONArray("scenes");
            if (sc != null) for (int i = 0; i < sc.length(); i++) obsScenes.add(sc.optString(i));
        }
        if (weather != null && weather.optBoolean("available", false)) {
            double t = weather.optDouble("temp", Double.NaN);
            weatherText = Double.isNaN(t) ? "—" : (Math.round(t) + "°");
            weatherDesc = weather.optString("desc", "");
        }
        if (media != null) {
            dashMediaStatus = media.optString("status", "none");
            dashMediaTitle = media.optString("title", "");
            dashMediaArtist = media.optString("artist", "");
            dashMediaSource = media.optString("source", "");
            dashMediaPos = media.optLong("positionMs", 0);
            dashMediaDur = media.optLong("durationMs", 0);
            mediaHasArt = media.optBoolean("hasArt", false);
            if (dashView != null) {
                dashView.setMediaState(media.optBoolean("available", false), dashMediaStatus,
                        dashMediaTitle, dashMediaArtist, dashMediaPos, dashMediaDur);
            }
            applyMediaToDialog();
        }
        boolean sched = false;
        int remain = 0;
        if (shutdown != null) {
            sched = shutdown.optBoolean("scheduled", false);
            remain = shutdown.optInt("remainingSec", 0);
        }
        dashView.setStats(connected, obsConnected, obsStreaming, obsRecording, obsReplay, obsScene,
                cpuPct, gpuPct, gpuTemp, memPct, dashPingMs, volPctShown, pcMuted, micPctShown,
                weatherText, weatherDesc, sched, remain, 0, 0);
    }

    private int homeTileSizePx() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        int avail = Math.min(w, h) - dp(28) - dp(12);
        int size = avail / 2;
        return Math.max(dp(110), Math.min(size, dp(210)));
    }

    private View homeTile(final int index, int sizePx) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.setBackground(round(TILE_COLORS[index], 26, 0));
        t.setLayoutParams(new LinearLayout.LayoutParams(sizePx, sizePx));
        t.setClickable(true);

        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(TILE_ICONS[index]);
        icon.setColorFilter(0xFFFFFFFF);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        t.addView(icon);

        View spacer = new View(this);
        t.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        t.addView(tileLabel(TABS[index], 21, 0xFFFFFFFF, true));
        TextView sub = tileLabel(TILE_SUBS[index], 11, 0xDDFFFFFF, false);
        sub.setMaxLines(2);
        t.addView(sub);

        t.setOnClickListener(v -> selectTab(index));
        pressFeedback(t);
        return t;
    }

    private void selectTab(int index) {
        boolean animate = tab != index;
        if (index != HOME_TAB) dismissMediaDialog();
        tab = index;
        if (backBtn != null) backBtn.setVisibility(index == HOME_TAB ? View.GONE : View.VISIBLE);
        pcStatusView = null;
        updateStatusView = null;
        updateButton = null;
        sysCpuView = null;
        sysRamView = null;
        sysGpuView = null;
        sysDiskView = null;
        sysNetView = null;
        sysDetailView = null;
        sysUpdatedView = null;
        processListBox = null;
        processListSig = "";
        procRowSubs.clear();
        sysRequestRunning = false;
        pingHandler.removeCallbacks(sysLoop);
        wallpaperGrid = null;
        wallpaperStatusView = null;
        wallpaperRequestRunning = false;
        pingHandler.removeCallbacks(dashLoop);
        dashView = null;
        dashChipsRow = null;
        dashRequestRunning = false;
        dashLoaded = false;
        volSeek = null;
        volPct = null;
        micSeek = null;
        micPct = null;
        amdTempView = null;
        amdLoadView = null;
        amdClockView = null;
        amdMemView = null;
        amdFanView = null;
        amdVoltView = null;
        amdPowerSeek = null;
        amdFanSeek = null;
        amdTempSeek = null;
        amdMaxTempSeek = null;
        amdAcousticSeek = null;
        amdPowerVal = null;
        amdFanVal = null;
        amdTempVal = null;
        amdMaxTempVal = null;
        amdAcousticVal = null;
        amdFreeSyncVal = null;
        amdTouching = false;
        screenBtn = null;
        screenTitleView = null;
        screenStatusView = null;
        amdUpdatedView = null;
        amdLoadSpark = null;
        amdTempSpark = null;
        amdLoadGraphVal = null;
        amdTempGraphVal = null;
        amdDialogSpark = null;
        amdDialogValue = null;
        if (amdDialog != null) {
            try { amdDialog.dismiss(); } catch (Exception ignored) { }
            amdDialog = null;
        }
        amdRequestRunning = false;
        pingHandler.removeCallbacks(screenUiLoop);
        pingHandler.removeCallbacks(amdLoop);
        if (touchpadView != null) {
            touchpadView.cancelGesture();
            touchpadView = null;
        }
        content.removeAllViews();
        content.addView(index == HOME_TAB ? homeTab()
                : index == 0 ? soundTab()
                : index == 1 ? micTab()
                : index == 2 ? amdTab()
                : index == 3 ? screenTab()
                : index == 4 ? touchpadTab()
                : index == 5 ? systemTab()
                : index == 6 ? powerTab()
                : index == 7 ? wallpaperTab()
                : index == TAB_SETTINGS ? settingsTab()
                : index == TAB_HELP ? helpTab()
                : index == TAB_PROFILE ? profileTab()
                : updatesTab());
        if (animate) animateTabIn(index);
        if (index == 2) {
            amdLastSettingsAt = 0;
            if (connected) fetchAmd();
            pingHandler.removeCallbacks(amdLoop);
            pingHandler.postDelayed(amdLoop, 500);
        }
        if (index == 3) {
            refreshScreenUi();
            pingHandler.post(screenUiLoop);
        }
        if (index == 5) {
            if (connected) fetchSystem();
            pingHandler.removeCallbacks(sysLoop);
            pingHandler.postDelayed(sysLoop, 1000);
        }
        if (index == 7) {
            if (connected) fetchWallpaper();
        }
        if (index == HOME_TAB) {
            pingHandler.post(dashLoop);
        }
    }

    private void animateTabIn(int index) {
        View v = content.getChildAt(0);
        if (v == null) return;
        android.view.animation.AnimationSet set = new android.view.animation.AnimationSet(true);

        android.view.animation.AlphaAnimation fade =
                new android.view.animation.AlphaAnimation(0f, 1f);
        fade.setDuration(480);
        set.addAnimation(fade);

        float fromScale = index == HOME_TAB ? 0.96f : 0.97f;
        android.view.animation.ScaleAnimation scale = new android.view.animation.ScaleAnimation(
                fromScale, 1f, fromScale, 1f,
                android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f,
                android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f);
        scale.setDuration(600);
        set.addAnimation(scale);

        if (index != HOME_TAB) {
            android.view.animation.TranslateAnimation slide =
                    new android.view.animation.TranslateAnimation(0, 0, dp(40), 0);
            slide.setDuration(600);
            set.addAnimation(slide);
        }

        set.setInterpolator(new android.view.animation.PathInterpolator(
                0.22f, 0.61f, 0.36f, 1f));
        v.startAnimation(set);
    }

    private void pressFeedback(final View v) {
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(140).start();
            } else if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(260).start();
            }
            return false;
        });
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
                    lastUserAudioChangeAt = System.currentTimeMillis();
                    pcVol = p;
                    sendVolumeLive();
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                volDragging = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                volDragging = false;
                lastUserAudioChangeAt = System.currentTimeMillis();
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
            lastUserAudioChangeAt = System.currentTimeMillis();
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
                    lastUserAudioChangeAt = System.currentTimeMillis();
                    pcMic = p;
                    sendMicLive();
                }
            }
            public void onStartTrackingTouch(SeekBar s) {
                micDragging = true;
            }
            public void onStopTrackingTouch(SeekBar s) {
                micDragging = false;
                lastUserAudioChangeAt = System.currentTimeMillis();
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
            lastUserAudioChangeAt = System.currentTimeMillis();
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
                Intent stop = new Intent(this, ScreenCastService.class);
                stop.setAction(ScreenCastService.ACTION_STOP);
                startService(stop);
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

        Button keepOn = new Button(this);
        keepOn.setAllCaps(false);
        keepOn.setText("Не выключать экран при трансляции");
        keepOn.setTextSize(14);
        keepOn.setTextColor(TEXT);
        keepOn.setBackground(round(FIELD, 12, STROKE));
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        klp.topMargin = dp(10);
        keepOn.setOnClickListener(v -> {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            keepOn.setText("Экран не гаснет — можно свернуть");
            Toast.makeText(this, "Экран не будет гаснуть, пока приложение открыто", Toast.LENGTH_SHORT).show();
        });
        card.addView(keepOn, klp);

        Button batt = new Button(this);
        batt.setAllCaps(false);
        batt.setText("Разрешить работу в фоне (батарея)");
        batt.setTextSize(14);
        batt.setTextColor(TEXT);
        batt.setBackground(round(FIELD, 12, STROKE));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        blp2.topMargin = dp(10);
        batt.setOnClickListener(v -> {
            try {
                Intent i = new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                startActivity(i);
                Toast.makeText(this, "Найдите PcPilot и разрешите работу без ограничений", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) { }
            }
        });
        card.addView(batt, blp2);

        box.addView(card, gap(card));

        box.addView(noteText("OBS запустится сам в трее и включит виртуальную камеру; при остановке показа камера выключится. Трансляция идёт в фоновом сервисе, но системный ограничитель батареи может остановить её — разрешите работу в фоне и не выключайте экран."), gap(box));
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
        if (requestCode == REQUEST_WALLPAPER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                uploadWallpaperFromUri(data.getData());
            }
            return;
        }
        if (requestCode == REQUEST_AVATAR) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                saveAvatarFromUri(data.getData());
            }
            return;
        }
        if (requestCode != REQUEST_SCREEN) return;
        if (resultCode == RESULT_OK && data != null) {
            Intent svc = new Intent(this, ScreenCastService.class);
            svc.putExtra("code", resultCode);
            svc.putExtra("data", data);
            svc.putExtra("host", host);
            svc.putExtra("port", port);
            svc.putExtra("token", token);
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

        LinearLayout stats2 = rowBox();
        stats2.addView(statTile("Память", amdLoaded ? amdMem : "—", "МГц", 0xFF0891B2));
        stats2.addView(statTile("Вентилятор", amdLoaded ? amdFan : "—", "об/мин", 0xFF0D9488), midParams(118));
        stats2.addView(statTile("Напряжение", amdLoaded ? amdVolt : "—", "мВ", 0xFF64748B));
        box.addView(stats2, gap(stats2));

        TextView amdUpd = noteText("Обновление данных…");
        amdUpdatedView = amdUpd;
        amdUpd.setOnClickListener(v -> {
            if (connected) fetchAmd();
        });
        box.addView(amdUpd, gap(amdUpd));

        LinearLayout graphs = rowBox();
        LinearLayout loadCard = new LinearLayout(this);
        loadCard.setOrientation(LinearLayout.VERTICAL);
        loadCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        loadCard.setBackground(round(CARD, 20, STROKE));
        loadCard.addView(tileLabel("Загрузка ГП", 11, MUTED, false));
        amdLoadGraphVal = tileLabel("—", 18, TEXT, true);
        loadCard.addView(amdLoadGraphVal);
        amdLoadSpark = new SparklineView(this, 0xFFEF4444, 100f);
        LinearLayout.LayoutParams lsp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lsp.topMargin = dp(6);
        loadCard.addView(amdLoadSpark, lsp);
        LinearLayout.LayoutParams glp1 = new LinearLayout.LayoutParams(0, dp(148), 1f);
        loadCard.setLayoutParams(glp1);
        loadCard.setOnClickListener(v -> showAmdGraphDialog(false));
        graphs.addView(loadCard);

        LinearLayout tempCard = new LinearLayout(this);
        tempCard.setOrientation(LinearLayout.VERTICAL);
        tempCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        tempCard.setBackground(round(CARD, 20, STROKE));
        tempCard.addView(tileLabel("Температура ГП", 11, MUTED, false));
        amdTempGraphVal = tileLabel("—", 18, TEXT, true);
        tempCard.addView(amdTempGraphVal);
        amdTempSpark = new SparklineView(this, 0xFFF59E0B, 100f);
        LinearLayout.LayoutParams tsp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tsp.topMargin = dp(6);
        tempCard.addView(amdTempSpark, tsp);
        LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(0, dp(148), 1f);
        glp2.leftMargin = dp(10);
        tempCard.setLayoutParams(glp2);
        tempCard.setOnClickListener(v -> showAmdGraphDialog(true));
        graphs.addView(tempCard);
        box.addView(graphs, gap(graphs));

        TextView graphHint = noteText("Нажмите на график, чтобы раскрыть его");
        box.addView(graphHint, gap(graphHint));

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
        quick.addView(miniTile("Anti-Lag", "в Radeon Software", true));
        quick.addView(miniTile("RSR", "в Radeon Software", false), midParams(84));
        box.addView(quick, gap(quick));

        LinearLayout fsTile = tile(amdFreeSyncEnabled ? 0xFF1D4ED8 : 0xFF334155, 96);
        fsTile.addView(tileLabel("FreeSync", 17, 0xFFFFFFFF, true));
        TextView fsVal = tileLabel(freeSyncText(), 12, 0xCCFFFFFF, false);
        amdFreeSyncVal = fsVal;
        fsTile.addView(fsVal);
        fsTile.setOnClickListener(v -> toggleFreeSync());
        box.addView(fsTile, gap(fsTile));

        LinearLayout card = makeCard();
        card.addView(titleText("Настройки видеокарты"));
        card.addView(bodyText("Применяются сразу на ПК. Частоты ГП и памяти через PcPilot не меняются — только в Radeon Software."));

        amdPowerVal = addSliderRow(card, "Лимит мощности", "—");
        amdPowerSeek = makeSeek(100, 50, ACCENT, 0xFF223044);
        amdPowerSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int val = amdPowerMin + p * amdPowerStep;
                if (amdPowerVal != null) amdPowerVal.setText(val + " %");
            }
            public void onStartTrackingTouch(SeekBar s) { amdTouching = true; }
            public void onStopTrackingTouch(SeekBar s) {
                amdTouching = false;
                sendAmdSet("power", amdPowerMin + s.getProgress() * amdPowerStep);
            }
        });
        card.addView(amdPowerSeek);

        amdFanVal = addSliderRow(card, "Скорость вентилятора", "—");
        amdFanSeek = makeSeek(100, 50, ACCENT, 0xFF223044);
        amdFanSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int val = amdFanMin + p * amdFanStep;
                if (amdFanVal != null) amdFanVal.setText(val + " %");
            }
            public void onStartTrackingTouch(SeekBar s) { amdTouching = true; }
            public void onStopTrackingTouch(SeekBar s) {
                amdTouching = false;
                sendAmdSet("fanspeed", amdFanMin + s.getProgress() * amdFanStep);
            }
        });
        card.addView(amdFanSeek);

        Button fanAuto = new Button(this);
        fanAuto.setAllCaps(false);
        fanAuto.setText("Вентилятор: авторежим");
        fanAuto.setTextSize(13);
        fanAuto.setTextColor(TEXT);
        fanAuto.setBackground(round(FIELD, 12, STROKE));
        LinearLayout.LayoutParams falp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        falp.topMargin = dp(6);
        fanAuto.setOnClickListener(v -> sendAmdSet("fanauto", 1));
        card.addView(fanAuto, falp);

        amdTempVal = addSliderRow(card, "Целевая температура вентилятора", "—");
        amdTempSeek = makeSeek(50, 25, ACCENT, 0xFF223044);
        amdTempSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int val = amdTempMin + p;
                if (amdTempVal != null) amdTempVal.setText(val + " °C");
            }
            public void onStartTrackingTouch(SeekBar s) { amdTouching = true; }
            public void onStopTrackingTouch(SeekBar s) {
                amdTouching = false;
                sendAmdSet("fantemp", amdTempMin + s.getProgress());
            }
        });
        card.addView(amdTempSeek);

        amdMaxTempVal = addSliderRow(card, "Макс. температура", "—");
        amdMaxTempSeek = makeSeek(50, 25, ACCENT, 0xFF223044);
        amdMaxTempSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int val = amdMaxTempMin + p;
                if (amdMaxTempVal != null) amdMaxTempVal.setText(val + " °C");
            }
            public void onStartTrackingTouch(SeekBar s) { amdTouching = true; }
            public void onStopTrackingTouch(SeekBar s) {
                amdTouching = false;
                sendAmdSet("maxtemp", amdMaxTempMin + s.getProgress());
            }
        });
        card.addView(amdMaxTempSeek);

        amdAcousticVal = addSliderRow(card, "Акустический предел (частота ГП)", "—");
        amdAcousticSeek = makeSeek(100, 50, ACCENT, 0xFF223044);
        amdAcousticSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int val = amdAcousticMin + p * amdAcousticStep;
                if (amdAcousticVal != null) amdAcousticVal.setText(val + " МГц");
            }
            public void onStartTrackingTouch(SeekBar s) { amdTouching = true; }
            public void onStopTrackingTouch(SeekBar s) {
                amdTouching = false;
                sendAmdSet("acoustic", amdAcousticMin + s.getProgress() * amdAcousticStep);
            }
        });
        card.addView(amdAcousticSeek);

        box.addView(card, gap(card));
        return wrapScroll(box);
    }

    private TextView addSliderRow(LinearLayout card, String title, String value) {
        LinearLayout row = rowBox();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(12);
        row.setLayoutParams(rlp);
        row.addView(tileLabel(title, 13, TEXT, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = tileLabel(value, 13, ACCENT, true);
        row.addView(val);
        card.addView(row);
        return val;
    }

    private String freeSyncText() {
        if (!amdSettingsLoaded) return "загрузка…";
        if (!amdFreeSyncSupported) return "Монитор не поддерживает FreeSync";
        return amdFreeSyncEnabled ? "Включён — нажмите, чтобы выключить" : "Выключен — нажмите, чтобы включить";
    }

    private void toggleFreeSync() {
        if (!amdSettingsLoaded) {
            fetchAmd();
            return;
        }
        if (!amdFreeSyncSupported) {
            Toast.makeText(this, "Монитор не поддерживает FreeSync", Toast.LENGTH_SHORT).show();
            return;
        }
        sendAmdSet("freesync", amdFreeSyncEnabled ? 0 : 1);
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
        else if ("Память".equals(name)) amdMemView = val;
        else if ("Вентилятор".equals(name)) amdFanView = val;
        else if ("Напряжение".equals(name)) amdVoltView = val;
        c.addView(val);
        c.addView(tileLabel(unit, 11, 0xCCFFFFFF, false));
        return c;
    }

    private LinearLayout miniTile(String name, String subtitle, boolean left) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.setBackground(round(0xFF334155, 24, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(84), 1f);
        if (!left) lp.leftMargin = dp(12);
        c.setLayoutParams(lp);
        c.addView(tileLabel(name, 14, 0xFFFFFFFF, true));
        c.addView(tileLabel(subtitle, 11, 0xCCFFFFFF, false));
        return c;
    }

    // ---------- вкладка Система ----------
    private TextView addSysTile(LinearLayout row, String title, String sub, boolean first) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(12), dp(12), dp(12), dp(10));
        t.setBackground(round(0xFF171B22, 20, 0xFF252B34));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(108), 1f);
        if (!first) lp.leftMargin = dp(8);
        t.setLayoutParams(lp);
        TextView val = tileLabel("—", 25, 0xFFF1F3F6, true);
        val.setSingleLine(true);
        val.setAutoSizeTextTypeUniformWithConfiguration(10, 25, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        t.addView(val);
        View sp = new View(this);
        t.addView(sp, new LinearLayout.LayoutParams(1, 0, 1f));
        t.addView(tileLabel(title, 12, 0xFFF1F3F6, true));
        t.addView(tileLabel(sub, 10, 0xFF8A93A0, false));
        row.addView(t);
        return val;
    }

    private LinearLayout sysCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.setBackground(round(0xFF12161C, 20, 0xFF252B34));
        return c;
    }

    private View systemTab() {
        LinearLayout box = column();
        box.setPadding(dp(10), dp(8), dp(10), dp(14));

        LinearLayout row1 = rowBox();
        sysCpuView = addSysTile(row1, "ЦП", "загрузка", true);
        sysRamView = addSysTile(row1, "Память", "ОЗУ", false);
        sysGpuView = addSysTile(row1, "GPU", "загрузка", false);
        box.addView(row1);

        LinearLayout row2 = rowBox();
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(8);
        sysDiskView = addSysTile(row2, "Диск", "занято", true);
        sysNetView = addSysTile(row2, "Сеть", "↓ / ↑ КБ/с", false);
        box.addView(row2, r2lp);

        LinearLayout detailCard = sysCard();
        sysDetailView = tileLabel("Загрузка данных о системе…", 13, 0xFFE6EAF0, false);
        detailCard.addView(sysDetailView);
        box.addView(detailCard, gap(detailCard));

        sysUpdatedView = tileLabel("Обновление данных…", 10, 0xFF8A93A0, false);
        sysUpdatedView.setOnClickListener(v -> {
            if (connected) fetchSystem();
        });
        box.addView(sysUpdatedView, gap(sysUpdatedView));

        LinearLayout card = sysCard();
        card.addView(tileLabel("Процессы ПК", 15, 0xFFF1F3F6, true));
        TextView hint = tileLabel("Топ процессов по памяти. Нажмите «Завершить», чтобы закрыть процесс на ПК.",
                11, 0xFF8A93A0, false);
        hint.setPadding(0, dp(4), 0, 0);
        card.addView(hint);
        processListBox = new LinearLayout(this);
        processListBox.setOrientation(LinearLayout.VERTICAL);
        card.addView(processListBox);
        box.addView(card, gap(card));
        return wrapScroll(box);
    }

    private void fetchSystem() {
        if (host.isEmpty() || paused || !connected || sysRequestRunning) return;
        sysRequestRunning = true;
        final String h = host;
        final int p = port;
        new Thread(() -> {
            String data = null;
            try {
                URL url = Net.makeUrl(h, p, "/api/system", token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(4000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[4096];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    data = new String(bo.toByteArray(), "UTF-8");
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final String body = data;
            runOnUiThread(() -> {
                sysRequestRunning = false;
                if (body == null || paused) return;
                try {
                    applySystemJson(new org.json.JSONObject(body));
                } catch (Exception ignored) {
                }
            });
        }).start();
    }

    private void applySystemJson(org.json.JSONObject o) {
        if (paused) return;
        org.json.JSONObject m = o.optJSONObject("metrics");
        if (m == null) m = o;
        int cpu = m.optInt("cpuPercent", 0);
        int ram = m.optInt("ramPercent", 0);
        long ramUsed = m.optLong("ramUsedMb", 0);
        long ramTotal = m.optLong("ramTotalMb", 0);
        int gpu = m.optInt("gpuPercent", 0);
        int disk = m.optInt("diskPercent", 0);
        long diskFree = m.optLong("diskFreeGb", 0);
        long diskTotal = m.optLong("diskTotalGb", 0);
        long down = m.optLong("netDownKBps", 0);
        long up = m.optLong("netUpKBps", 0);

        if (sysCpuView != null) sysCpuView.setText(cpu + "%");
        if (sysRamView != null) sysRamView.setText(ram + "%");
        if (sysGpuView != null) sysGpuView.setText(gpu + "%");
        if (sysDiskView != null) sysDiskView.setText(disk + "%");
        if (sysNetView != null) sysNetView.setText("↓" + down + " ↑" + up);
        if (sysDetailView != null) {
            sysDetailView.setText("ОЗУ: " + ramUsed + " / " + ramTotal + " МБ  ·  Диск: свободно "
                    + diskFree + " из " + diskTotal + " ГБ");
        }
        if (sysUpdatedView != null) {
            String time = String.valueOf(android.text.format.DateFormat.format(
                    "HH:mm:ss", System.currentTimeMillis()));
            sysUpdatedView.setText("Обновлено в " + time + " · обновляется каждую секунду");
        }

        org.json.JSONArray procs = o.optJSONArray("processes");
        if (procs != null && processListBox != null) {
            java.util.List<org.json.JSONObject> list = new java.util.ArrayList<>();
            StringBuilder sig = new StringBuilder();
            for (int i = 0; i < procs.length(); i++) {
                org.json.JSONObject p = procs.optJSONObject(i);
                if (p == null) continue;
                list.add(p);
                sig.append(p.optInt("pid", 0)).append(',');
            }
            String signature = sig.toString();
            if (!signature.equals(processListSig)) {
                processListSig = signature;
                rebuildProcessList(list);
            } else {
                updateProcessRows(list);
            }
        }
    }

    private void updateProcessRows(java.util.List<org.json.JSONObject> list) {
        int n = Math.min(list.size(), procRowSubs.size());
        for (int i = 0; i < n; i++) {
            org.json.JSONObject p = list.get(i);
            TextView sub = procRowSubs.get(i);
            if (sub == null) continue;
            sub.setText("PID " + p.optInt("pid", 0) + " · " + p.optLong("memMb", 0) + " МБ · ЦП "
                    + p.optInt("cpuPercent", 0) + "%");
        }
    }

    private void rebuildProcessList(java.util.List<org.json.JSONObject> list) {
        if (processListBox == null) return;
        processListBox.removeAllViews();
        procRowSubs.clear();
        if (list.isEmpty()) {
            processListBox.addView(bodyText("Процессы не найдены"));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            org.json.JSONObject p = list.get(i);
            final int pid = p.optInt("pid", 0);
            final String name = p.optString("name", "?");
            long mem = p.optLong("memMb", 0);
            int cpu = p.optInt("cpuPercent", 0);
            boolean prot = p.optBoolean("protected", false);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(10);
            row.setLayoutParams(rlp);

            final String iconKey = p.optString("icon", "");
            android.widget.ImageView iconView = new android.widget.ImageView(this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(32), dp(32));
            ilp.rightMargin = dp(10);
            iconView.setLayoutParams(ilp);
            iconView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            iconView.setImageResource(android.R.drawable.sym_def_app_icon);
            iconView.setAlpha(0.35f);
            row.addView(iconView);
            if (!iconKey.isEmpty()) loadProcessIcon(iconKey, iconView);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView nm = tileLabel(name, 15, TEXT, true);
            nm.setSingleLine(true);
            left.addView(nm);
            TextView sub = tileLabel("PID " + pid + " · " + mem + " МБ · ЦП " + cpu + "%", 11, MUTED, false);
            left.addView(sub);
            procRowSubs.add(sub);
            row.addView(left);

            Button kill = new Button(this);
            kill.setAllCaps(false);
            kill.setTextSize(12);
            kill.setText(prot ? "Системный" : "Завершить");
            kill.setTextColor(prot ? FAINT : RED);
            kill.setBackground(round(FIELD, 12, STROKE));
            kill.setEnabled(!prot);
            kill.setLayoutParams(new LinearLayout.LayoutParams(dp(104), dp(42)));
            if (!prot) {
                kill.setOnClickListener(v -> confirmKillProcess(pid, name));
            }
            row.addView(kill);
            processListBox.addView(row);
        }
    }

    private void loadProcessIcon(final String key, final android.widget.ImageView view) {
        if (key == null || key.isEmpty() || view == null) return;
        synchronized (procIconCache) {
            android.graphics.Bitmap cached = procIconCache.get(key);
            if (cached != null) {
                view.setImageBitmap(cached);
                view.setAlpha(1f);
                return;
            }
            java.util.ArrayList<android.widget.ImageView> list = procIconWaiters.get(key);
            if (list != null) {
                list.add(view);
                return;
            }
            list = new java.util.ArrayList<>();
            list.add(view);
            procIconWaiters.put(key, list);
        }
        if (procIconHandler == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("PcPilotIcons");
            t.start();
            procIconHandler = new android.os.Handler(t.getLooper());
        }
        procIconHandler.post(() -> {
            android.graphics.Bitmap bmp = null;
            try {
                URL url = Net.makeUrl(host, port, "/api/process/icon?key=" + key, token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2500);
                conn.setReadTimeout(3000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[4096];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    byte[] data = bo.toByteArray();
                    bmp = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final android.graphics.Bitmap result = bmp;
            final java.util.ArrayList<android.widget.ImageView> waiters;
            synchronized (procIconCache) {
                if (result != null) procIconCache.put(key, result);
                waiters = procIconWaiters.remove(key);
            }
            if (result != null && waiters != null && !waiters.isEmpty()) {
                runOnUiThread(() -> {
                    for (android.widget.ImageView v : waiters) {
                        if (v != null && v.isAttachedToWindow()) {
                            v.setImageBitmap(result);
                            v.setAlpha(1f);
                        }
                    }
                });
            }
        });
    }

    private void confirmKillProcess(final int pid, final String name) {
        new AlertDialog.Builder(this)
                .setTitle("Завершить процесс?")
                .setMessage(name + " (PID " + pid + ") будет закрыт на ПК.")
                .setPositiveButton("Завершить", (d, w) -> sendKillProcess(pid, name))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void sendKillProcess(final int pid, final String name) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            boolean ok = false;
            String err = "";
            try {
                URL url = Net.makeUrl(h, p, "/api/process/kill?pid=" + pid, token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(5000);
                int code = conn.getResponseCode();
                java.io.InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                if (in != null) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    org.json.JSONObject o = new org.json.JSONObject(new String(bo.toByteArray(), "UTF-8"));
                    ok = o.optBoolean("ok", false);
                    err = o.optString("error", "");
                }
                conn.disconnect();
            } catch (Exception e) {
                err = "Нет связи с ПК";
            }
            final boolean fok = ok;
            final String ferr = err;
            runOnUiThread(() -> {
                if (fok) {
                    Toast.makeText(this, "Процесс " + name + " завершён", Toast.LENGTH_SHORT).show();
                    fetchSystem();
                } else {
                    Toast.makeText(this, ferr.isEmpty() ? "Не удалось завершить процесс" : ferr,
                            Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    // ---------- вкладка Тачпад ----------
    private final Object mouseLock = new Object();
    private java.net.Socket mouseSock;
    private java.io.OutputStream mouseOut;
    private java.io.InputStream mouseIn;
    private String mouseSockHost = "";
    private int mouseSockPort = 0;
    private int mouseDx = 0;
    private int mouseDy = 0;
    private int mouseScroll = 0;
    private boolean mouseWorkerRunning = false;
    private final java.util.ArrayDeque<String> mouseClicks = new java.util.ArrayDeque<>();

    private void closeMouseSocket() {
        synchronized (mouseLock) {
            try { if (mouseSock != null) mouseSock.close(); } catch (Exception ignored) { }
            mouseSock = null;
            mouseOut = null;
            mouseIn = null;
            mouseSockHost = "";
            mouseSockPort = 0;
        }
    }

    private boolean ensureMouseSocket(String h, int p) {
        synchronized (mouseLock) {
            if (mouseSock != null && mouseSock.isConnected() && !mouseSock.isClosed()
                    && h.equals(mouseSockHost) && p == mouseSockPort) {
                return true;
            }
            try { if (mouseSock != null) mouseSock.close(); } catch (Exception ignored) { }
            mouseSock = null;
            try {
                java.net.Socket s = new java.net.Socket();
                s.setTcpNoDelay(true);
                s.setSoTimeout(1500);
                s.connect(new java.net.InetSocketAddress(h, p), 1500);
                mouseSock = s;
                mouseOut = s.getOutputStream();
                mouseIn = s.getInputStream();
                mouseSockHost = h;
                mouseSockPort = p;
                return true;
            } catch (Exception e) {
                mouseSock = null;
                mouseOut = null;
                mouseIn = null;
                return false;
            }
        }
    }

    private boolean mouseRequest(String h, int p, String path, String method) {
        if (!ensureMouseSocket(h, p)) return false;
        try {
            String fullPath = path;
            if (token != null && !token.isEmpty()) {
                fullPath = path + (path.indexOf('?') >= 0 ? "&" : "?") + "token="
                        + java.net.URLEncoder.encode(token);
            }
            String req = method + " " + fullPath + " HTTP/1.1\r\nHost: " + h + ":" + p
                    + "\r\nConnection: keep-alive\r\nContent-Length: 0\r\n\r\n";
            synchronized (mouseLock) {
                if (mouseOut == null) return false;
                mouseOut.write(req.getBytes("US-ASCII"));
                mouseOut.flush();
                int contentLength = -1;
                while (true) {
                    String line = readLine(mouseIn);
                    if (line == null) throw new java.io.IOException("closed");
                    if (line.isEmpty()) break;
                    String lower = line.toLowerCase();
                    if (lower.startsWith("content-length:")) {
                        contentLength = Integer.parseInt(line.substring(15).trim());
                    }
                }
                if (contentLength > 0) {
                    int left = contentLength;
                    byte[] buf = new byte[512];
                    while (left > 0) {
                        int n = mouseIn.read(buf, 0, Math.min(buf.length, left));
                        if (n <= 0) throw new java.io.IOException("eof");
                        left -= n;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            synchronized (mouseLock) {
                try { if (mouseSock != null) mouseSock.close(); } catch (Exception ignored) { }
                mouseSock = null;
                mouseOut = null;
                mouseIn = null;
                mouseSockHost = "";
                mouseSockPort = 0;
            }
            return false;
        }
    }

    private static String readLine(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream sb = new java.io.ByteArrayOutputStream();
        int b;
        while (true) {
            b = in.read();
            if (b < 0) return null;
            if (b == '\n') break;
            if (b != '\r') sb.write(b);
            if (sb.size() > 4096) return null;
        }
        return new String(sb.toByteArray(), "US-ASCII");
    }

    private void ensureMouseWorker() {
        synchronized (mouseLock) {
            if (mouseWorkerRunning) return;
            mouseWorkerRunning = true;
        }
        new Thread(this::mouseWorker, "PcPilotMouse").start();
    }

    private void mouseWorker() {
        while (true) {
            String h;
            int p;
            String path = null;
            synchronized (mouseLock) {
                if (paused || !connected || host.isEmpty()) {
                    mouseWorkerRunning = false;
                    mouseDx = 0;
                    mouseDy = 0;
                    mouseScroll = 0;
                    mouseClicks.clear();
                    closeMouseSocket();
                    return;
                }
                if (mouseDx == 0 && mouseDy == 0 && mouseScroll == 0 && mouseClicks.isEmpty()) {
                    mouseWorkerRunning = false;
                    return;
                }
                h = host;
                p = port;
                if (mouseDx != 0 || mouseDy != 0) {
                    path = "/api/mouse/move?dx=" + mouseDx + "&dy=" + mouseDy;
                    mouseDx = 0;
                    mouseDy = 0;
                } else if (mouseScroll != 0) {
                    path = "/api/mouse/scroll?delta=" + mouseScroll;
                    mouseScroll = 0;
                } else {
                    path = mouseClicks.pollFirst();
                }
            }
            if (path == null) continue;
            if (!mouseRequest(h, p, path, "GET")) {
                sleepQuiet(25);
                mouseRequest(h, p, path, "GET");
            }
        }
    }

    private static void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    private void mouseMove(int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        synchronized (mouseLock) {
            mouseDx += dx;
            mouseDy += dy;
        }
        ensureMouseWorker();
    }

    private void mouseScroll(int delta) {
        if (delta == 0) return;
        synchronized (mouseLock) {
            mouseScroll += delta;
        }
        ensureMouseWorker();
    }

    private void mouseClickPath(String path) {
        if (host.isEmpty() || paused || !connected) return;
        synchronized (mouseLock) {
            if (mouseClicks.size() > 60) mouseClicks.clear();
            mouseClicks.addLast(path);
        }
        ensureMouseWorker();
    }

    private void sendMousePath(final String path) {
        if (path == null) return;
        if (path.contains("/api/mouse/move")) {
            int dx = 0, dy = 0;
            try {
                int q = path.indexOf('?');
                if (q >= 0) {
                    for (String kv : path.substring(q + 1).split("&")) {
                        String[] a = kv.split("=");
                        if (a.length == 2) {
                            if (a[0].equals("dx")) dx = Integer.parseInt(a[1]);
                            else if (a[0].equals("dy")) dy = Integer.parseInt(a[1]);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            mouseMove(dx, dy);
            return;
        }
        if (path.contains("/api/mouse/scroll")) {
            int delta = 0;
            try {
                int q = path.indexOf('?');
                if (q >= 0) {
                    for (String kv : path.substring(q + 1).split("&")) {
                        String[] a = kv.split("=");
                        if (a.length == 2 && a[0].equals("delta")) delta = Integer.parseInt(a[1]);
                    }
                }
            } catch (Exception ignored) {
            }
            mouseScroll(delta);
            return;
        }
        mouseClickPath(path);
    }

    private View touchpadTab() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(12));

        TouchpadView.Listener listener = new TouchpadView.Listener() {
            @Override
            public void onMove(int dx, int dy) {
                sendMousePath("/api/mouse/move?dx=" + dx + "&dy=" + dy);
            }

            @Override
            public void onScroll(int delta) {
                sendMousePath("/api/mouse/scroll?delta=" + delta);
            }

            @Override
            public void onClick(String button) {
                sendMousePath("/api/mouse/click?button=" + button);
            }

            @Override
            public void onButton(String button, boolean down) {
                sendMousePath("/api/mouse/button?button=" + button + "&down=" + (down ? 1 : 0));
            }
        };

        touchpadView = new TouchpadView(this, listener);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        box.addView(touchpadView, tlp);

        LinearLayout buttons = rowBox();
        buttons.addView(clickButton("ЛКМ", "left", true));
        buttons.addView(clickButton("ПКМ", "right", false));
        buttons.addView(clickButton("Ср. кнопка", "middle", false));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        blp.topMargin = dp(10);
        box.addView(buttons, blp);

        return box;
    }

    private Button clickButton(String label, final String button, boolean first) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(TEXT);
        b.setBackground(round(CARD, 16, STROKE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!first) lp.leftMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
                return;
            }
            sendMousePath("/api/mouse/click?button=" + button);
        });
        return b;
    }

    // ---------- вкладка Питание ----------
    private View powerTab() {
        LinearLayout box = column();

        LinearLayout head = tile(0xFFEA580C, 104);
        head.addView(tileLabel("Питание ПК", 19, 0xFFFFFFFF, true));
        head.addView(tileLabel(connected ? "Команда выполнится на компьютере" : "Нет связи с ПК", 12, 0xCCFFFFFF, false));
        box.addView(head);

        LinearLayout row1 = rowBox();
        powerTile(row1, "Выключить ПК", "Завершить работу Windows", 0xFFB91C1C,
                "shutdown", "Выключить компьютер?", true);
        powerTile(row1, "Перезагрузить", "Перезапуск Windows", 0xFFC2410C,
                "restart", "Перезагрузить компьютер?", false);
        box.addView(row1, gap(row1));

        LinearLayout row2 = rowBox();
        powerTile(row2, "Спящий режим", "Быстрое засыпание", 0xFF1D4ED8,
                "sleep", "Перевести компьютер в спящий режим?", true);
        powerTile(row2, "Гибернация", "Выключение с сохранением сеанса", 0xFF6D28D9,
                "hibernate", "Перевести компьютер в режим гибернации?", false);
        box.addView(row2, gap(row2));

        LinearLayout row3 = rowBox();
        powerTile(row3, "Заблокировать", "Экран блокировки Windows", 0xFF334155,
                "lock", "Заблокировать компьютер?", true);
        powerTile(row3, "Выйти из аккаунта", "Завершить сеанс Windows", 0xFF0F766E,
                "logoff", "Выйти из учётной записи Windows?", false);
        box.addView(row3, gap(row3));

        TextView note = noteText("Команды выполняются на ПК под текущим пользователем. "
                + "Если Windows не даст выполнить действие или отключить ПК не удалось, "
                + "появится сообщение об ошибке.");
        box.addView(note, gap(note));

        return wrapScroll(box);
    }

    private void powerTile(LinearLayout row, String title, String sub, int color,
                           final String action, final String confirmText, boolean left) {
        LinearLayout t = halfTile(color, 128, left);
        t.setClickable(true);
        t.addView(tileLabel(title, 17, 0xFFFFFFFF, true));
        t.addView(tileLabel(sub, 11, 0xCCFFFFFF, false));
        t.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(confirmText)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Да", (d, w) -> sendPower(action))
                    .show();
        });
        pressFeedback(t);
        row.addView(t);
    }

    private void sendPower(final String action) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            String msg;
            try {
                URL url = Net.makeUrl(h, p, "/api/power?action=" + action, token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(5000);
                int code = conn.getResponseCode();
                java.io.InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                String resp = "";
                if (in != null) {
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    resp = new String(bo.toByteArray(), "UTF-8");
                }
                conn.disconnect();
                org.json.JSONObject o = new org.json.JSONObject(resp);
                if (o.optBoolean("ok", false)) {
                    msg = powerMessage(action);
                } else {
                    String err = o.optString("error", "");
                    msg = err.isEmpty() ? "Ошибка выполнения команды" : err;
                }
            } catch (Exception e) {
                msg = "Нет связи с ПК";
            }
            final String out = msg;
            runOnUiThread(() -> Toast.makeText(this, out, Toast.LENGTH_SHORT).show());
        }).start();
    }

    private static String powerMessage(String action) {
        switch (action) {
            case "shutdown": return "Команда выключения отправлена";
            case "restart": return "Команда перезагрузки отправлена";
            case "sleep": return "ПК переходит в спящий режим";
            case "hibernate": return "ПК переходит в режим гибернации";
            case "lock": return "Компьютер заблокирован";
            case "logoff": return "Выход из учётной записи Windows";
            default: return "Команда отправлена";
        }
    }

    // ---------- вкладка Обои ----------
    private View wallpaperTab() {
        LinearLayout box = column();

        LinearLayout head = tile(0xFF0E7490, 104);
        head.addView(tileLabel("Обои ПК", 19, 0xFFFFFFFF, true));
        head.addView(tileLabel(connected ? "Картинка или живое видео на рабочем столе" : "Нет связи с ПК", 12, 0xCCFFFFFF, false));
        box.addView(head);

        LinearLayout btns = rowBox();
        Button reload = new Button(this);
        reload.setAllCaps(false);
        reload.setText("Обновить");
        reload.setTextSize(13);
        reload.setTextColor(TEXT);
        reload.setBackground(round(FIELD, 14, STROKE));
        LinearLayout.LayoutParams blp1 = new LinearLayout.LayoutParams(0, dp(46), 1f);
        blp1.rightMargin = dp(10);
        reload.setLayoutParams(blp1);
        reload.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
                return;
            }
            fetchWallpaper();
        });
        btns.addView(reload);

        Button upload = new Button(this);
        upload.setAllCaps(false);
        upload.setText("Загрузить с телефона");
        upload.setTextSize(13);
        upload.setTextColor(0xFFFFFFFF);
        upload.setBackground(round(0xFF0E7490, 14, 0));
        upload.setLayoutParams(new LinearLayout.LayoutParams(0, dp(46), 1f));
        upload.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Нет связи с ПК — проверьте подключение", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.setType("*/*");
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(pick, "Выберите обои"), REQUEST_WALLPAPER);
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось открыть выбор файла", Toast.LENGTH_SHORT).show();
            }
        });
        btns.addView(upload);
        box.addView(btns, gap(btns));

        Button stop = new Button(this);
        stop.setAllCaps(false);
        stop.setText("Остановить живые обои");
        stop.setTextSize(13);
        stop.setTextColor(RED);
        stop.setBackground(round(FIELD, 14, STROKE));
        stop.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        stop.setOnClickListener(v -> confirmWallpaperAction("Остановить живые обои?",
                "Живые обои будут выключены на ПК.",
                () -> sendWallpaperCommand("/api/wallpaper/stop", "Живые обои остановлены")));
        LinearLayout stopWrap = column();
        stopWrap.addView(stop);
        box.addView(stopWrap, gap(stopWrap));

        TextView status = noteText("Загрузка списка обоев…");
        wallpaperStatusView = status;
        box.addView(status, gap(status));

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        wallpaperGrid = grid;
        box.addView(grid, gap(grid));

        return wrapScroll(box);
    }

    private void fetchWallpaper() {
        if (host.isEmpty() || paused || !connected || wallpaperRequestRunning) return;
        wallpaperRequestRunning = true;
        final String h = host;
        final int p = port;
        new Thread(() -> {
            String listBody = null;
            String statusBody = null;
            try {
                listBody = httpGetText(h, p, "/api/wallpaper/list");
                statusBody = httpGetText(h, p, "/api/wallpaper/status");
            } catch (Exception ignored) {
            }
            final String lb = listBody;
            final String sb = statusBody;
            runOnUiThread(() -> {
                wallpaperRequestRunning = false;
                if (paused) return;
                try {
                    if (sb != null) applyWallpaperStatus(new org.json.JSONObject(sb));
                    if (lb != null) applyWallpaperList(new org.json.JSONObject(lb));
                } catch (Exception ignored) {
                }
            });
        }).start();
    }

    private String httpGetText(String h, int p, String path) {
        String out = null;
        try {
            URL url = Net.makeUrl(h, p, path, token);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(7000);
            int code = conn.getResponseCode();
            java.io.InputStream in = code == 200 ? conn.getInputStream() : conn.getErrorStream();
            if (in != null) {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                out = new String(bo.toByteArray(), "UTF-8");
            }
            conn.disconnect();
        } catch (Exception ignored) {
        }
        return out;
    }

    private void applyWallpaperStatus(org.json.JSONObject s) {
        if (paused || wallpaperStatusView == null) return;
        String mode = s.optString("mode", "none");
        String file = s.optString("file", "");
        boolean liveActive = s.optBoolean("liveActive", false);
        String liveFile = s.optString("liveFile", "");
        String err = s.optString("lastError", "");
        String curStatic = s.optString("currentStatic", "");
        StringBuilder sb = new StringBuilder();
        if (liveActive) {
            sb.append("Сейчас: живые обои — ").append(liveFile.isEmpty() ? "?" : liveFile);
        } else if ("static".equals(mode) && !file.isEmpty()) {
            sb.append("Сейчас: обои — ").append(file);
        } else if (!curStatic.isEmpty()) {
            String fname = curStatic;
            int sep = Math.max(curStatic.lastIndexOf('\\'), curStatic.lastIndexOf('/'));
            if (sep >= 0 && sep + 1 < curStatic.length()) fname = curStatic.substring(sep + 1);
            sb.append("Сейчас: фон Windows — ").append(fname);
        } else {
            sb.append("Сейчас: обои не выбраны");
        }
        if (!err.isEmpty()) sb.append(" · ошибка: ").append(err);
        wallpaperStatusView.setText(sb.toString());
    }

    private void applyWallpaperList(org.json.JSONObject o) {
        if (paused || wallpaperGrid == null) return;
        wallpaperGrid.removeAllViews();
        org.json.JSONArray arr = o.optJSONArray("entries");
        if (arr == null || arr.length() == 0) {
            TextView empty = noteText("В папке обоев пока пусто. Нажмите «Загрузить с телефона», чтобы добавить картинку или видео.");
            wallpaperGrid.addView(empty);
            return;
        }
        LinearLayout row = rowBox();
        int count = 0;
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject e = arr.optJSONObject(i);
            if (e == null) continue;
            String name = e.optString("name", "");
            String type = e.optString("type", "image");
            if (name.isEmpty()) continue;
            boolean left = row.getChildCount() == 0;
            row.addView(buildWallpaperTile(name, type, left));
            count++;
            if (row.getChildCount() == 2) {
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (count > 2) rlp.topMargin = dp(12);
                wallpaperGrid.addView(row, rlp);
                row = rowBox();
            }
        }
        if (row.getChildCount() == 1) {
            View spacer = new View(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1f);
            slp.leftMargin = dp(12);
            spacer.setLayoutParams(slp);
            row.addView(spacer);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (count > 1) rlp.topMargin = dp(12);
            wallpaperGrid.addView(row, rlp);
        } else if (row.getChildCount() == 2) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (count > 2) rlp.topMargin = dp(12);
            wallpaperGrid.addView(row, rlp);
        }
    }

    private LinearLayout buildWallpaperTile(final String name, final String type, boolean left) {
        boolean video = "video".equals(type);
        LinearLayout t = halfTile(0xFF1E293B, 148, left);
        t.setClickable(true);

        if (video) {
            TextView play = tileLabel("▶", 34, 0xCCFFFFFF, true);
            play.setGravity(Gravity.CENTER);
            play.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            t.addView(play);
        } else {
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(round(FIELD, 12, 0));
            t.addView(iv);
            loadWallpaperThumb(name, iv);
        }

        TextView nm = tileLabel(name, 11, 0xFFFFFFFF, false);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(6);
        nm.setLayoutParams(nlp);
        t.addView(nm);

        t.setOnClickListener(v -> openWallpaperDialog(name, type));
        pressFeedback(t);
        return t;
    }

    private void loadWallpaperThumb(final String name, final android.widget.ImageView view) {
        if (name == null || name.isEmpty() || view == null) return;
        final String h = host;
        final int p = port;
        new Thread(() -> {
            android.graphics.Bitmap bmp = null;
            try {
                URL url = Net.makeUrl(h, p, "/api/wallpaper/thumb?name=" + wpEncode(name), token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(6000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[4096];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    byte[] data = bo.toByteArray();
                    bmp = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final android.graphics.Bitmap result = bmp;
            if (result != null) {
                runOnUiThread(() -> {
                    if (view.isAttachedToWindow()) view.setImageBitmap(result);
                });
            }
        }).start();
    }

    private void openWallpaperDialog(final String name, final String type) {
        boolean canStatic = "image".equals(type) || "gif".equals(type);
        boolean canLive = "video".equals(type) || "gif".equals(type);
        final java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        final java.util.ArrayList<String> actions = new java.util.ArrayList<>();
        if (canStatic) {
            labels.add("Установить как обои");
            actions.add("static");
        }
        if (canLive) {
            labels.add("Сделать живыми обоями");
            actions.add("live");
        }
        labels.add("Удалить с ПК");
        actions.add("delete");
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String act = actions.get(which);
                    if ("static".equals(act)) {
                        confirmWallpaperAction("Установить обои?",
                                name + " станет фоном рабочего стола Windows.",
                                () -> sendWallpaperCommand("/api/wallpaper/set?name=" + wpEncode(name) + "&fit=4", "Обои установлены"));
                    } else if ("live".equals(act)) {
                        confirmWallpaperAction("Сделать живыми обоями?",
                                name + " будет проигрываться на рабочем столе. Остановить можно кнопкой «Остановить живые обои».",
                                () -> sendWallpaperCommand("/api/wallpaper/live?name=" + wpEncode(name) + "&fit=4&mute=1", "Живые обои запущены"));
                    } else {
                        confirmWallpaperAction("Удалить файл?",
                                name + " будет удалён из папки обоев на ПК.",
                                () -> sendWallpaperCommand("/api/wallpaper/delete?name=" + wpEncode(name), "Файл удалён"));
                    }
                })
                .show();
    }

    private void confirmWallpaperAction(String title, String msg, final Runnable action) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Да", (d, w) -> action.run())
                .show();
    }

    private void sendWallpaperCommand(final String path, final String okMsg) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            String out = "Нет связи с ПК";
            try {
                String resp = httpGetText(h, p, path);
                if (resp != null) {
                    org.json.JSONObject o = new org.json.JSONObject(resp);
                    if (o.optBoolean("ok", false)) {
                        out = okMsg;
                    } else {
                        String err = o.optString("error", "");
                        out = err.isEmpty() ? "Ошибка выполнения команды" : err;
                    }
                }
            } catch (Exception ignored) {
            }
            final String msg = out;
            runOnUiThread(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                fetchWallpaper();
            });
        }).start();
    }

    private static String wpEncode(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private void uploadWallpaperFromUri(final Uri uri) {
        if (uri == null) return;
        final String h = host;
        final int p = port;
        new Thread(() -> {
            String out;
            try {
                String name = null;
                android.database.Cursor c = null;
                try {
                    c = getContentResolver().query(uri, null, null, null, null);
                    if (c != null && c.moveToFirst()) {
                        int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (idx >= 0) name = c.getString(idx);
                    }
                } catch (Exception ignored) {
                } finally {
                    if (c != null) {
                        try { c.close(); } catch (Exception ignored) { }
                    }
                }
                if (name == null || name.trim().isEmpty()) {
                    name = uri.getLastPathSegment();
                    if (name != null) {
                        int slash = name.lastIndexOf('/');
                        if (slash >= 0) name = name.substring(slash + 1);
                    }
                }
                if (name == null || name.trim().isEmpty()) name = "wallpaper.jpg";
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                java.io.InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("Не удалось открыть файл");
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                byte[] data = bo.toByteArray();
                URL url = Net.makeUrl(h, p, "/api/wallpaper/upload?name=" + wpEncode(name), token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(120000);
                conn.setFixedLengthStreamingMode(data.length);
                conn.setRequestProperty("Content-Type", "application/octet-stream");
                java.io.OutputStream os = conn.getOutputStream();
                os.write(data);
                os.close();
                int code = conn.getResponseCode();
                java.io.InputStream rin = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                String resp = "";
                if (rin != null) {
                    java.io.ByteArrayOutputStream rb = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int rn;
                    while ((rn = rin.read(buf)) > 0) rb.write(buf, 0, rn);
                    rin.close();
                    resp = new String(rb.toByteArray(), "UTF-8");
                }
                conn.disconnect();
                org.json.JSONObject o = new org.json.JSONObject(resp);
                out = o.optBoolean("ok", false) ? "Загружено: " + name : o.optString("error", "Ошибка загрузки");
            } catch (Exception e) {
                out = "Ошибка загрузки: " + e.getMessage();
            }
            final String msg = out;
            runOnUiThread(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                fetchWallpaper();
            });
        }).start();
    }

    // ---------- вкладка Настройки ----------
    private View settingsTab() {
        LinearLayout box = column();

        LinearLayout card = makeCard();
        card.addView(titleText("Компьютер"));

        card.addView(fieldLabel("IP-адрес ПК или DDNS-домен", dp(12)));
        final EditText ip = new EditText(this);
        ip.setHint("192.168.1.10 или mypc.duckdns.org");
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

        card.addView(fieldLabel("Токен доступа (для мобильной сети)", dp(12)));
        final EditText tokenInput = new EditText(this);
        tokenInput.setHint("оставьте пустым для Wi-Fi");
        tokenInput.setText(token);
        tokenInput.setHintTextColor(FAINT);
        tokenInput.setTextColor(TEXT);
        tokenInput.setTextSize(15);
        tokenInput.setSingleLine(true);
        tokenInput.setInputType(InputType.TYPE_CLASS_TEXT);
        tokenInput.setBackground(round(FIELD, 10, STROKE));
        tokenInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(tokenInput);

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
                    token = "";
                    ip.setText(host);
                    portInput.setText(String.valueOf(port));
                    tokenInput.setText(token);
                    prefs.edit().putString("host", host).putInt("port", port).putString("token", token).apply();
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
            String raw = ip.getText().toString().trim();
            raw = raw.replaceFirst("(?i)^https?://", "");
            int slash = raw.indexOf('/');
            if (slash >= 0) raw = raw.substring(0, slash);
            String portPart = null;
            int colon = raw.indexOf(':');
            if (colon > 0 && raw.indexOf(':', colon + 1) < 0) {
                portPart = raw.substring(colon + 1).trim();
                raw = raw.substring(0, colon);
            }
            host = raw.trim();
            int pVal = 8081;
            try {
                pVal = Integer.parseInt(portPart != null && !portPart.isEmpty()
                        ? portPart : portInput.getText().toString().trim());
            } catch (NumberFormatException e) {
                pVal = 8081;
            }
            port = pVal;
            token = tokenInput.getText().toString().trim();
            ip.setText(host);
            portInput.setText(String.valueOf(port));
            prefs.edit().putString("host", host).putInt("port", port).putString("token", token).apply();
            paused = false;
            connected = false;
            refresh.run();
            setPill("подключение…", MUTED);
            ping();
        });

        box.addView(noteText("Подключение к ПК, обновления и справка — в меню ☰ слева сверху."), gap(box));

        return wrapScroll(box);
    }

    // ---------- вкладка Справка ----------
    private View helpTab() {
        LinearLayout box = column();

        LinearLayout intro = makeCard();
        intro.addView(titleText("Справка"));
        intro.addView(bodyText("PcPilot — пульт для компьютера с телефона: громкость и микрофон, "
                + "датчики и настройки AMD, трансляция экрана в OBS, тачпад, система, питание и обои."));
        box.addView(intro);

        LinearLayout c1 = makeCard();
        c1.addView(titleText("Как подключиться"));
        c1.addView(bodyText("1. На ПК запущен PcPilot Server (значок в трее у часов).\n"
                + "2. Телефон и ПК должны быть в одной Wi-Fi сети, либо в одном Tailscale/VPN.\n"
                + "3. Откройте меню ☰ → «Настройки», впишите IP-адрес ПК и порт (обычно 8081) "
                + "или нажмите «Найти ПК в сети» и сохраните.\n"
                + "4. Для доступа из мобильной сети укажите токен доступа."));
        box.addView(c1, gap(c1));

        LinearLayout c2 = makeCard();
        c2.addView(titleText("Разделы"));
        c2.addView(bodyText("• Звук — громкость ПК, заглушить звук.\n"
                + "• Микрофон — уровень и выключение микрофона.\n"
                + "• AMD — температура, частота, графики, настройки и запуск Radeon Software.\n"
                + "• Экран — показ экрана телефона на ПК и в OBS Virtual Camera.\n"
                + "• Тачпад — управление курсором ПК как ноутбучным тачпадом.\n"
                + "• Система — ЦП, ОЗУ, GPU, диск, сеть и список процессов.\n"
                + "• Питание — выключить, перезагрузить, сон, гибернация, блокировка, выход.\n"
                + "• Обои — установить картинку или живые обои, загрузить файл с телефона."));
        box.addView(c2, gap(c2));

        LinearLayout c3 = makeCard();
        c3.addView(titleText("Советы"));
        c3.addView(bodyText("• Если связь пропадает, отключите оптимизацию батареи для Tailscale "
                + "и выберите для него «Постоянно включённый VPN».\n"
                + "• Приложение обновляется через меню ☰ → «Обновления».\n"
                + "• Настройки подключения — меню ☰ → «Настройки»."));
        box.addView(c3, gap(c3));

        return wrapScroll(box);
    }

    // ---------- вкладка Профиль ----------
    private View profileTab() {
        LinearLayout box = column();

        LinearLayout head = makeCard();
        head.addView(titleText("Профиль"));

        LinearLayout topRow = rowBox();
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout avatar = new FrameLayout(this);
        avatar.setBackground(round(0xFF7C3AED, 999, 0));
        avatar.setClipToOutline(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(72), dp(72));
        alp.rightMargin = dp(14);
        topRow.addView(avatar, alp);

        TextView letter = new TextView(this);
        letter.setTextSize(30);
        letter.setTextColor(0xFFFFFFFF);
        letter.setTypeface(null, android.graphics.Typeface.BOLD);
        letter.setGravity(Gravity.CENTER);
        avatar.addView(letter, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        android.widget.ImageView img = new android.widget.ImageView(this);
        img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        img.setVisibility(View.GONE);
        avatar.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout nickCol = new LinearLayout(this);
        nickCol.setOrientation(LinearLayout.VERTICAL);
        topRow.addView(nickCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView nickView = tileLabel(profileNick(), 20, TEXT, true);
        nickView.setSingleLine(true);
        nickView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nickCol.addView(nickView);
        TextView statusText = tileLabel(connectionLine(), 11, MUTED, false);
        statusText.setMaxLines(2);
        nickCol.addView(statusText);

        head.addView(topRow);
        applyAvatar(img, letter);

        LinearLayout btnRow = rowBox();
        Button pick = new Button(this);
        pick.setAllCaps(false);
        pick.setText("Сменить аватарку");
        pick.setTextSize(13);
        pick.setTextColor(0xFFFFFFFF);
        pick.setBackground(round(0xFF7C3AED, 14, 0));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        plp.rightMargin = dp(10);
        plp.topMargin = dp(14);
        pick.setLayoutParams(plp);
        pick.setOnClickListener(v -> pickAvatar());
        btnRow.addView(pick);

        Button nickBtn = new Button(this);
        nickBtn.setAllCaps(false);
        nickBtn.setText("Сменить никнейм");
        nickBtn.setTextSize(13);
        nickBtn.setTextColor(TEXT);
        nickBtn.setBackground(round(FIELD, 14, STROKE));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        nlp.topMargin = dp(14);
        nickBtn.setLayoutParams(nlp);
        nickBtn.setOnClickListener(v -> showEditNickDialog());
        btnRow.addView(nickBtn);
        head.addView(btnRow);

        String customNick = prefs.getString("nick", "");
        String customAvatar = prefs.getString("avatar", "");
        if (!customNick.isEmpty() || !customAvatar.isEmpty()) {
            Button reset = new Button(this);
            reset.setAllCaps(false);
            reset.setText("Сбросить профиль");
            reset.setTextSize(13);
            reset.setTextColor(RED);
            reset.setBackground(round(FIELD, 14, STROKE));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            rlp.topMargin = dp(10);
            reset.setOnClickListener(v -> resetProfile());
            head.addView(reset, rlp);
        }
        box.addView(head);

        LinearLayout info = makeCard();
        info.addView(titleText("Сведения"));
        info.addView(profileRow("Компьютер", pcName.isEmpty() ? "не определён" : pcName));
        info.addView(profileRow("Адрес ПК", host.isEmpty() ? "не задан" : host));
        info.addView(profileRow("Порт", String.valueOf(port)));
        info.addView(profileRow("Токен", token.isEmpty() ? "не задан" : "задан"));
        info.addView(profileRow("Приложение", Updater.installedVersionName(this)
                + " (" + Updater.installedVersionCode(this) + ")"));
        String model = android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL;
        info.addView(profileRow("Телефон", model.trim()));

        Button connBtn = new Button(this);
        connBtn.setAllCaps(false);
        connBtn.setText(paused ? "Подключиться" : "Отключиться от ПК");
        connBtn.setTextColor(paused ? 0xFF062026 : TEXT);
        connBtn.setTextSize(15);
        connBtn.setBackground(round(paused ? ACCENT : 0xFF3A2430, 14, STROKE));
        LinearLayout.LayoutParams connLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        connLp.topMargin = dp(14);
        connBtn.setOnClickListener(v -> {
            if (paused) reconnect();
            else disconnectNow();
            selectTab(TAB_PROFILE);
        });
        info.addView(connBtn, connLp);
        box.addView(info, gap(info));

        return wrapScroll(box);
    }

    private View profileRow(String label, String value) {
        LinearLayout row = rowBox();
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        row.setLayoutParams(lp);
        TextView l = tileLabel(label, 13, MUTED, false);
        l.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);
        TextView v = tileLabel(value, 14, TEXT, true);
        v.setGravity(Gravity.END);
        row.addView(v);
        return row;
    }

    private void pickAvatar() {
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(pick, "Выберите аватарку"), REQUEST_AVATAR);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть выбор файла", Toast.LENGTH_SHORT).show();
        }
    }

    private void showEditNickDialog() {
        final EditText input = new EditText(this);
        input.setText(prefs.getString("nick", ""));
        input.setHint("Никнейм");
        input.setHintTextColor(FAINT);
        input.setTextColor(TEXT);
        input.setTextSize(16);
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        input.setBackground(round(FIELD, 12, STROKE));
        input.setPadding(dp(12), dp(12), dp(12), dp(12));
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(18), dp(10), dp(18), 0);
        wrap.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Никнейм")
                .setMessage("Оставьте пустым — вернётся имя ПК.")
                .setView(wrap)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String v = input.getText().toString().trim();
                    prefs.edit().putString("nick", v).apply();
                    refreshDrawerProfile();
                    if (tab == TAB_PROFILE) selectTab(TAB_PROFILE);
                })
                .show();
    }

    private void resetProfile() {
        prefs.edit().remove("nick").remove("avatar").apply();
        try {
            new java.io.File(getFilesDir(), "avatar.jpg").delete();
        } catch (Exception ignored) {
        }
        Toast.makeText(this, "Профиль сброшен", Toast.LENGTH_SHORT).show();
        refreshDrawerProfile();
        if (tab == TAB_PROFILE) selectTab(TAB_PROFILE);
    }

    private void saveAvatarFromUri(final Uri uri) {
        if (uri == null) return;
        new Thread(() -> {
            String msg;
            try {
                java.io.InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("нет файла");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                byte[] all = bo.toByteArray();
                android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(all, 0, all.length, bounds);
                int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
                if (maxDim <= 0) throw new Exception("не картинка");
                int sample = 1;
                while (maxDim / sample > 1024) sample *= 2;
                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                opts.inSampleSize = sample;
                android.graphics.Bitmap src = android.graphics.BitmapFactory.decodeByteArray(all, 0, all.length, opts);
                if (src == null) throw new Exception("не картинка");
                int side = Math.min(src.getWidth(), src.getHeight());
                android.graphics.Bitmap square = android.graphics.Bitmap.createBitmap(src,
                        (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
                int outSize = Math.min(side, 512);
                android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(square, outSize, outSize, true);
                java.io.File f = new java.io.File(getFilesDir(), "avatar.jpg");
                java.io.FileOutputStream os = new java.io.FileOutputStream(f);
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, os);
                os.close();
                prefs.edit().putString("avatar", f.getAbsolutePath()).apply();
                msg = "Аватарка обновлена";
            } catch (Exception e) {
                msg = "Не удалось сохранить аватарку";
            }
            final String out = msg;
            runOnUiThread(() -> {
                Toast.makeText(this, out, Toast.LENGTH_SHORT).show();
                refreshDrawerProfile();
                if (tab == TAB_PROFILE) selectTab(TAB_PROFILE);
            });
        }).start();
    }

    // ---------- вкладка Обновления ----------
    private View updatesTab() {
        LinearLayout box = column();

        LinearLayout upd = makeCard();
        upd.addView(titleText("Обновления"));
        upd.addView(bodyText("Установлена версия " + Updater.installedVersionName(this)
                + " (" + Updater.installedVersionCode(this) + ")"));
        final TextView updMsg = bodyText(updateMessage);
        updateStatusView = updMsg;
        upd.addView(updMsg);
        final Button check = new Button(this);
        updateButton = check;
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
                refreshUpdateViews();
                checkForUpdate();
            }
        });
        upd.addView(check, clp);
        box.addView(upd);

        box.addView(noteText("Приложение обновляется прямо с телефона. Сервер на ПК работает в фоне, "
                + "без окна: запускается при входе в Windows и сворачивается в трей."), gap(box));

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
                refreshUpdateViews();
            });
        }).start();
    }

    private void refreshUpdateViews() {
        if (updateStatusView != null) updateStatusView.setText(updateMessage);
        if (updateButton != null) {
            updateButton.setText(updateAvailable ? "Скачать и установить" : "Проверить обновление");
        }
    }

    private void refreshSettings() {
        if (tab == TAB_UPDATES) {
            refreshUpdateViews();
        }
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
        if (tab == 2) {
            amdLastSettingsAt = 0;
            if (connected) fetchAmd();
            pingHandler.removeCallbacks(amdLoop);
            pingHandler.postDelayed(amdLoop, 500);
        }
        if (tab == 5) {
            if (connected) fetchSystem();
            pingHandler.removeCallbacks(sysLoop);
            pingHandler.postDelayed(sysLoop, 1000);
        }
        if (System.currentTimeMillis() - updateCheckStartedAt > 45000) checkForUpdate();
        pingHandler.post(pingLoop);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pingHandler.removeCallbacks(pingLoop);
        pingHandler.removeCallbacks(screenUiLoop);
        pingHandler.removeCallbacks(amdLoop);
        pingHandler.removeCallbacks(sysLoop);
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
        final String tk = token;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            boolean ok = false;
            String name = "";
            String serverToken = "";
            try {
                String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL;
                String appVer = "";
                try {
                    appVer = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                } catch (Exception ignored) {
                }
                URL url = Net.makeUrl(h, p, "/api/info?client=phone&device="
                        + java.net.URLEncoder.encode(model, "UTF-8")
                        + "&ver=" + java.net.URLEncoder.encode(appVer == null ? "" : appVer, "UTF-8"), tk);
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
                        serverToken = o.optString("token", "");
                    } catch (Exception ignored) {
                    }
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final boolean result = ok;
            final String pc = name;
            final String tkResp = serverToken;
            runOnUiThread(() -> {
                if (paused) return;
                connected = result;
                if (result) pcName = pc;
                if (result && tkResp != null && !tkResp.isEmpty() && !tkResp.equals(token)) {
                    token = tkResp;
                    prefs.edit().putString("token", token).apply();
                }
                setPill(result ? "на связи" : "не подключено",
                        result ? GREEN : MUTED);
                if (pcStatusView != null) pcStatusView.setText(connectionLine());
                if (result) {
                    fetchAudio();
                }
            });
        }).start();
    }

    // ---------- AMD ----------
    private String httpGetAmd(String path, int timeoutMs) {
        try {
            URL url = Net.makeUrl(host, port, path, token);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setUseCaches(false);
            conn.setRequestProperty("Connection", "keep-alive");
            int code = conn.getResponseCode();
            if (code == 200) {
                java.io.InputStream in = conn.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[1024];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                return new String(bo.toByteArray(), "UTF-8");
            }
            try {
                java.io.InputStream err = conn.getErrorStream();
                if (err != null) err.close();
            } catch (Exception ignored) {
            }
            conn.disconnect();
        } catch (Exception ignored) {
        }
        return null;
    }

    private void fetchAmd() {
        if (host.isEmpty() || paused || !connected || amdRequestRunning) return;
        amdRequestRunning = true;
        new Thread(() -> {
            try {
                String st = httpGetAmd("/api/amd", 2500);
                if (st != null) {
                    try {
                        final org.json.JSONObject o = new org.json.JSONObject(st);
                        runOnUiThread(() -> applyAmdJson(o));
                    } catch (Exception ignored) {
                    }
                }
                long now = System.currentTimeMillis();
                if (amdLastSettingsAt == 0 || now - amdLastSettingsAt > 4000) {
                    String se = httpGetAmd("/api/amd/settings", 3000);
                    if (se != null) {
                        try {
                            final org.json.JSONObject o = new org.json.JSONObject(se);
                            amdLastSettingsAt = now;
                            runOnUiThread(() -> applyAmdSettingsJson(o));
                        } catch (Exception ignored) {
                        }
                    }
                }
            } finally {
                runOnUiThread(() -> amdRequestRunning = false);
            }
        }).start();
    }

    private void showAmdGraphDialog(boolean temp) {
        SparklineView src = temp ? amdTempSpark : amdLoadSpark;
        if (src == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(10));
        box.setBackgroundColor(BG);
        box.addView(tileLabel(temp ? "Температура ГП" : "Загрузка ГП", 14, MUTED, false));
        TextView val = tileLabel("—", 32, TEXT, true);
        box.addView(val);
        SparklineView big = new SparklineView(this, temp ? 0xFFF59E0B : 0xFFEF4444, 100f);
        big.copyFrom(src);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240));
        glp.topMargin = dp(12);
        box.addView(big, glp);
        box.addView(noteText("Обновляется в реальном времени · раз в 0,5 с"), gap(big));

        amdDialogSpark = big;
        amdDialogValue = val;
        amdDialogIsTemp = temp;
        if (temp) val.setText(amdTemp + " °C");
        else val.setText(amdLoad + " %");

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(box)
                .setNegativeButton("Закрыть", null)
                .create();
        dlg.setOnDismissListener(d -> {
            if (amdDialog == dlg) {
                amdDialog = null;
                amdDialogSpark = null;
                amdDialogValue = null;
            }
        });
        amdDialog = dlg;
        dlg.show();
    }

    private void applyAmdJson(org.json.JSONObject o) {
        if (paused) return;
        amdLoaded = true;
        int tempNum = o.has("temperature") && !o.isNull("temperature") ? o.optInt("temperature") : -1;
        int loadNum = o.has("load") && !o.isNull("load") ? o.optInt("load") : -1;
        amdTemp = tempNum >= 0 ? String.valueOf(tempNum) : "—";
        amdLoad = loadNum >= 0 ? String.valueOf(loadNum) : "—";
        amdClock = o.has("clock") && !o.isNull("clock") ? String.valueOf(o.optInt("clock")) : "—";
        amdMem = o.has("memClock") && !o.isNull("memClock") ? String.valueOf(o.optInt("memClock")) : "—";
        amdVolt = o.has("voltage") && !o.isNull("voltage") ? String.valueOf(o.optInt("voltage")) : "—";
        amdFan = o.has("fanRpm") && !o.isNull("fanRpm") ? String.valueOf(o.optInt("fanRpm")) : "—";
        if (amdTempView != null) amdTempView.setText(amdTemp);
        if (amdLoadView != null) amdLoadView.setText(amdLoad);
        if (amdClockView != null) amdClockView.setText(amdClock);
        if (amdMemView != null) amdMemView.setText(amdMem);
        if (amdVoltView != null) amdVoltView.setText(amdVolt);
        if (amdFanView != null) amdFanView.setText(amdFan);
        if (amdLoadSpark != null && loadNum >= 0) amdLoadSpark.addValue(loadNum);
        if (amdTempSpark != null && tempNum >= 0) amdTempSpark.addValue(tempNum);
        if (amdLoadGraphVal != null) amdLoadGraphVal.setText(loadNum >= 0 ? loadNum + " %" : "—");
        if (amdTempGraphVal != null) amdTempGraphVal.setText(tempNum >= 0 ? tempNum + " °C" : "—");
        if (amdDialogSpark != null) {
            if (amdDialogIsTemp) {
                if (tempNum >= 0) {
                    amdDialogSpark.addValue(tempNum);
                    if (amdDialogValue != null) amdDialogValue.setText(tempNum + " °C");
                }
            } else if (loadNum >= 0) {
                amdDialogSpark.addValue(loadNum);
                if (amdDialogValue != null) amdDialogValue.setText(loadNum + " %");
            }
        }
        if (amdUpdatedView != null) {
            String time = String.valueOf(android.text.format.DateFormat.format(
                    "HH:mm:ss", System.currentTimeMillis()));
            amdUpdatedView.setText("LIVE · обновлено в " + time + " · каждые 0,5 с");
        }
    }

    private void applyAmdSettingsJson(org.json.JSONObject o) {
        if (paused) return;
        if (!o.optBoolean("ok", true)) {
            String err = o.isNull("error") ? "" : o.optString("error", "");
            if (!err.isEmpty()) Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
        }
        if (!o.optBoolean("available", false)) return;
        amdSettingsLoaded = true;
        amdSettingsUpdating = true;
        try {
            org.json.JSONObject power = o.optJSONObject("power");
            if (power != null) {
                amdPowerMin = power.optInt("min", -50);
                amdPowerMax = power.optInt("max", 50);
                amdPowerStep = Math.max(1, power.optInt("step", 1));
                amdMaxTempMin = power.optInt("maxTempMin", 35);
                amdMaxTempMax = power.optInt("maxTempMax", 85);
                if (!amdTouching) {
                    int val = power.optInt("value", 0);
                    int pMax = amdPowerMax > amdPowerMin ? (amdPowerMax - amdPowerMin) / amdPowerStep : 0;
                    if (amdPowerSeek != null) {
                        amdPowerSeek.setMax(pMax);
                        amdPowerSeek.setProgress(clampInt((val - amdPowerMin) / amdPowerStep, 0, pMax));
                    }
                    if (amdPowerVal != null) amdPowerVal.setText(val + " %");
                    int mt = power.optInt("maxTemp", 85);
                    int mtMax = Math.max(1, amdMaxTempMax - amdMaxTempMin);
                    if (amdMaxTempSeek != null) {
                        amdMaxTempSeek.setMax(mtMax);
                        amdMaxTempSeek.setProgress(clampInt(mt - amdMaxTempMin, 0, mtMax));
                    }
                    if (amdMaxTempVal != null) amdMaxTempVal.setText(mt + " °C");
                }
            }
            org.json.JSONObject fan = o.optJSONObject("fan");
            if (fan != null) {
                amdFanMin = fan.optInt("min", 0);
                amdFanMax = fan.optInt("max", 100);
                amdFanStep = Math.max(1, fan.optInt("step", 1));
                amdTempMin = fan.optInt("targetTempMin", 35);
                amdTempMax = fan.optInt("targetTempMax", 85);
                if (!amdTouching) {
                    int target = fan.optInt("value", fan.optInt("percent", 0));
                    boolean manual = fan.optBoolean("manual", false);
                    int fMax = amdFanMax > amdFanMin ? (amdFanMax - amdFanMin) / amdFanStep : 0;
                    if (amdFanSeek != null) {
                        amdFanSeek.setMax(fMax);
                        amdFanSeek.setProgress(clampInt((target - amdFanMin) / amdFanStep, 0, fMax));
                    }
                    if (amdFanVal != null) amdFanVal.setText(target + " %" + (manual ? "" : " (авто)"));
                    int tt = fan.optInt("targetTemp", 75);
                    int tMax = Math.max(1, amdTempMax - amdTempMin);
                    if (amdTempSeek != null) {
                        amdTempSeek.setMax(tMax);
                        amdTempSeek.setProgress(clampInt(tt - amdTempMin, 0, tMax));
                    }
                    if (amdTempVal != null) amdTempVal.setText(tt + " °C");
                }
            }
            org.json.JSONObject gpu = o.optJSONObject("gpu");
            if (gpu != null) {
                amdAcousticMin = gpu.optInt("acousticMin", 300);
                amdAcousticMax = gpu.optInt("acousticMax", 1545);
                amdAcousticStep = Math.max(1, gpu.optInt("acousticStep", 5));
                if (!amdTouching) {
                    int ac = gpu.optInt("acoustic", 1545);
                    int aMax = amdAcousticMax > amdAcousticMin ? (amdAcousticMax - amdAcousticMin) / amdAcousticStep : 0;
                    if (amdAcousticSeek != null) {
                        amdAcousticSeek.setMax(aMax);
                        amdAcousticSeek.setProgress(clampInt((ac - amdAcousticMin) / amdAcousticStep, 0, aMax));
                    }
                    if (amdAcousticVal != null) amdAcousticVal.setText(ac + " МГц");
                }
            }
            org.json.JSONObject fs = o.optJSONObject("freesync");
            if (fs != null) {
                amdFreeSyncSupported = fs.optBoolean("supported", false);
                amdFreeSyncEnabled = fs.optBoolean("enabled", false);
                if (amdFreeSyncVal != null) amdFreeSyncVal.setText(freeSyncText());
            }
        } finally {
            amdSettingsUpdating = false;
        }
    }

    private int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private void sendAmdSet(final String key, final int value) {
        if (host.isEmpty() || paused || !connected) {
            Toast.makeText(this, "Нет связи с ПК", Toast.LENGTH_SHORT).show();
            return;
        }
        final String h = host;
        final int p = port;
        new Thread(() -> {
            String resp = null;
            try {
                URL url = Net.makeUrl(h, p, "/api/amd/set?key=" + key + "&value=" + value, token);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(6000);
                if (conn.getResponseCode() == 200) {
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] b = new byte[1024];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    in.close();
                    resp = new String(bo.toByteArray(), "UTF-8");
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
            final String body = resp;
            runOnUiThread(() -> {
                if (body == null) {
                    Toast.makeText(this, "Не удалось отправить настройку на ПК", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    applyAmdSettingsJson(new org.json.JSONObject(body));
                } catch (Exception ignored) {
                }
            });
        }).start();
    }

    private void sendAmdLaunch() {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        new Thread(() -> {
            int code = 0;
            try {
                URL url = Net.makeUrl(h, p, "/api/amd/launch", token);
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
        final long startedAt = System.currentTimeMillis();
        new Thread(() -> {
            try {
                URL url = Net.makeUrl(h, p, "/api/audio", token);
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
                    runOnUiThread(() -> applyAudioJson(o, startedAt));
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }).start();
    }

    private final java.util.concurrent.ExecutorService audioExec =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.LinkedHashMap<String, String> audioPending = new java.util.LinkedHashMap<>();
    private final Object audioLock = new Object();
    private boolean audioWorkerRunning = false;

    private void sendCommand(final String path) {
        final String h = host;
        final int p = port;
        if (h.isEmpty() || paused) return;
        final int q = path.indexOf('?');
        final String key = q >= 0 ? path.substring(0, q) : path;
        synchronized (audioLock) {
            audioPending.remove(key);
            audioPending.put(key, path);
            if (audioWorkerRunning) return;
            audioWorkerRunning = true;
        }
        final String ah = h; final int ap = p; final String at = token; audioExec.execute(() -> audioWorkerLoop(ah, ap, at));
    }

    private void audioWorkerLoop(String ah, int ap, String at) {
        while (true) {
            String item;
            synchronized (audioLock) {
                if (audioPending.isEmpty()) {
                    audioWorkerRunning = false;
                    return;
                }
                java.util.Iterator<java.util.Map.Entry<String, String>> it = audioPending.entrySet().iterator();
                java.util.Map.Entry<String, String> e = it.next();
                item = e.getValue();
                it.remove();
            }
            try {
                URL url = Net.makeUrl(ah, ap, item, at);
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
                }
                conn.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private void applyAudioJson(org.json.JSONObject o, long requestStartedAt) {
        if (paused) return;
        if (requestStartedAt <= lastUserAudioChangeAt + 400) return;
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
        if (tab == TAB_SETTINGS || tab == TAB_PROFILE) selectTab(tab);
        else if (pcStatusView != null) pcStatusView.setText(connectionLine());
    }

    private void reconnect() {
        paused = false;
        setPill("подключение…", MUTED);
        if (tab == TAB_SETTINGS || tab == TAB_PROFILE) selectTab(tab);
        ping();
    }

    private void sendDisconnect() {
        final String h = host;
        final int p = port;
        if (h.isEmpty()) return;
        new Thread(() -> {
            try {
                String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL;
                URL url = Net.makeUrl(h, p, "/api/disconnect?client=phone&device="
                        + java.net.URLEncoder.encode(model, "UTF-8"), token);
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
