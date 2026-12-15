package com.pcpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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

    private static final String[] TABS = {"Звук", "Микрофон", "AMD", "Настройки"};

    private SharedPreferences prefs;
    private FrameLayout content;
    private TextView[] navItems;
    private TextView statusPill;
    private int tab = 0;

    private String host;
    private int port;
    private boolean connected = false;
    private boolean paused = false;

    private boolean updateAvailable = false;
    private boolean updateChecked = false;
    private boolean checkDialogShown = false;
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
            item.setTextSize(13);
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
            navItems[i].setTextColor(active ? ACCENT : MUTED);
            navItems[i].setTypeface(null, active
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            navItems[i].setBackground(active
                    ? round(0x1A4CC9F0, 12, 0x00000000) : null);
        }
        pcStatusView = null;
        content.removeAllViews();
        content.addView(tab == 0 ? soundTab()
                : tab == 1 ? micTab()
                : tab == 2 ? amdTab()
                : settingsTab());
    }

    // ---------- вкладка Звук ----------
    private View soundTab() {
        LinearLayout box = column();
        int vol = prefs.getInt("vol", 60);
        boolean mute = prefs.getBoolean("mute", false);

        LinearLayout card = makeCard();
        LinearLayout row = titleRow("Системная громкость", vol + "%");
        card.addView(row);
        final TextView pctText = (TextView) row.getChildAt(1);

        SeekBar seek = makeSeek(100, vol);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                pctText.setText(p + "%");
                prefs.edit().putInt("vol", p).apply();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        card.addView(seek);

        Switch sw = new Switch(this);
        sw.setText("Без звука");
        sw.setTextColor(TEXT);
        sw.setTextSize(14);
        sw.setChecked(mute);
        sw.setPadding(0, dp(8), 0, 0);
        sw.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sw.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("mute", checked).apply());
        card.addView(sw);

        box.addView(card);

        LinearLayout card2 = makeCard();
        card2.addView(titleText("Приложения"));
        TextView hint = bodyText("Список программ, их громкость и «выключить звук» появятся здесь после подключения к ПК.");
        card2.addView(hint);
        LinearLayout.LayoutParams lp = gap(card2);
        box.addView(card2, lp);

        return wrapScroll(box);
    }

    // ---------- вкладка Микрофон ----------
    private View micTab() {
        LinearLayout box = column();
        int mic = prefs.getInt("mic", 70);
        boolean micMute = prefs.getBoolean("micmute", false);

        LinearLayout card = makeCard();
        LinearLayout row = titleRow("Чувствительность микрофона", mic + "%");
        final TextView pctText = (TextView) row.getChildAt(1);
        card.addView(row);

        SeekBar seek = makeSeek(100, mic);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                pctText.setText(p + "%");
                prefs.edit().putInt("mic", p).apply();
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        card.addView(seek);

        TextView hint = bodyText("Тишина, шумоподавление и выбор устройства захвата — сразу под слайдером после подключения.");
        card.addView(hint);
        box.addView(card);

        LinearLayout card2 = makeCard();
        card2.addView(titleText("Микрофон"));
        final Button big = new Button(this);
        big.setAllCaps(false);
        big.setTextSize(16);
        big.setText(micMute ? "Микрофон выключен" : "Микрофон включён");
        big.setTextColor(micMute ? TEXT : 0xFF062026);
        big.setBackground(round(micMute ? 0xFF2A3547 : ACCENT, 14, STROKE));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(12);
        big.setOnClickListener(v -> {
            boolean nowMute = !prefs.getBoolean("micmute", false);
            prefs.edit().putBoolean("micmute", nowMute).apply();
            big.setText(nowMute ? "Микрофон выключен" : "Микрофон включён");
            big.setTextColor(nowMute ? TEXT : 0xFF062026);
            big.setBackground(round(nowMute ? 0xFF2A3547 : ACCENT, 14, STROKE));
            Toast.makeText(this, nowMute ? "Микрофон заглушён" : "Микрофон включён",
                    Toast.LENGTH_SHORT).show();
        });
        card2.addView(big);
        box.addView(card2, gap(card2));

        return wrapScroll(box);
    }

    // ---------- вкладка AMD ----------
    private View amdTab() {
        LinearLayout box = column();

        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.addView(statCard("Температура", "—", "°C"));
        stats.addView(statCard("Загрузка GPU", "—", "%"), gap2());
        stats.addView(statCard("Частота", "—", "МГц"));
        box.addView(stats);

        LinearLayout card = makeCard();
        card.addView(titleText("Radeon Software"));
        card.addView(bodyText("Открыть лаунчер AMD на компьютере, не подходя к нему. Окно может остаться свёрнутым."));
        Button launch = new Button(this);
        launch.setAllCaps(false);
        launch.setText("Открыть Radeon Software");
        launch.setTextColor(0xFFFFFFFF);
        launch.setTextSize(15);
        launch.setBackground(round(0xFFC8282E, 14, STROKE));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        blp.topMargin = dp(12);
        launch.setOnClickListener(v -> {
            if (!connected) {
                Toast.makeText(this, "Сначала подключитесь к ПК во вкладке «Настройки»",
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Запуск AMD — будет доступен после обновления сервера",
                        Toast.LENGTH_SHORT).show();
            }
        });
        card.addView(launch, blp);
        box.addView(card, gap(card));

        LinearLayout card2 = makeCard();
        card2.addView(titleText("Быстрые действия"));
        card2.addView(bodyText("Anti-Lag, RSR, FreeSync и профили появятся здесь после подключения к серверу."));
        box.addView(card2, gap(card2));

        return wrapScroll(box);
    }

    private LinearLayout statCard(String name, String value, String unit) {
        LinearLayout c = makeCard();
        c.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.setPadding(dp(10), dp(12), dp(10), dp(12));

        TextView n = new TextView(this);
        n.setText(name);
        n.setTextSize(11);
        n.setTextColor(MUTED);
        n.setMaxLines(2);
        c.addView(n);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(24);
        v.setTextColor(TEXT);
        v.setTypeface(null, android.graphics.Typeface.BOLD);
        c.addView(v);

        TextView u = new TextView(this);
        u.setText(unit);
        u.setTextSize(11);
        u.setTextColor(FAINT);
        c.addView(u);
        return c;
    }

    private LinearLayout.LayoutParams gap2() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(8);
        lp.rightMargin = dp(8);
        return lp;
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
                        updateMessage = "У вас последняя версия";
                    }
                }
                updateChecked = true;
                refreshSettings();
            });
        }).start();
    }

    private void refreshSettings() {
        if (tab == 3) selectTab(3);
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
        pingHandler.post(pingLoop);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pingHandler.removeCallbacks(pingLoop);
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
                URL url = new URL("http://" + h + ":" + p + "/api/info?client=phone&device="
                        + java.net.URLEncoder.encode(model, "UTF-8"));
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
            });
        }).start();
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
        if (tab == 3) selectTab(3);
        else if (pcStatusView != null) pcStatusView.setText(connectionLine());
    }

    private void reconnect() {
        paused = false;
        setPill("подключение…", MUTED);
        if (tab == 3) selectTab(3);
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
        c.setBackground(round(CARD, 16, STROKE));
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

    private SeekBar makeSeek(int max, int value) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF243041));
        s.setPadding(0, dp(10), 0, dp(6));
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