package com.pcpilot.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

public class ScreenCastService extends Service {

    public static volatile boolean Running = false;
    public static volatile String LastStatus = "";

    private static final String CHANNEL = "screencast";
    private static final int NOTIF_ID = 7;
    private static final int MAX_WIDTH = 540;
    private static final long FRAME_INTERVAL_MS = 120;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread imageThread;
    private Handler imageHandler;
    private String host = "";
    private int port = 8081;
    private long lastSend = 0;
    private boolean sendErrorReported = false;
    private final AtomicBoolean busy = new AtomicBoolean(false);

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        int code = intent.getIntExtra("code", 0);
        Intent data = intent.getParcelableExtra("data");
        String h = intent.getStringExtra("host");
        int p = intent.getIntExtra("port", 8081);
        host = h == null ? "" : h;
        port = p;
        if (data == null || host.isEmpty()) {
            report("ошибка: нет разрешения на захват экрана (data=null)");
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startForegroundSafe(buildNotification());
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) {
                report("ошибка: MediaProjection = null");
                stopSelf();
                return START_NOT_STICKY;
            }
            projection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    stopSelf();
                }
            }, null);
            startCapture();
            Running = true;
            report("показ запущен");
        } catch (Throwable e) {
            report("ошибка запуска: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void report(final String msg) {
        LastStatus = msg;
        final String h = host;
        final int p = port;
        if (h == null || h.isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("http://" + h + ":" + p + "/api/screen/report?msg="
                        + java.net.URLEncoder.encode(msg == null ? "" : msg, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(1500);
                conn.setReadTimeout(1500);
                conn.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void startForegroundSafe(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(NOTIF_ID, notification);
            }
        } catch (Exception e) {
            startForeground(NOTIF_ID, notification);
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Трансляция экрана",
                NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(ch);
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("PcPilot")
                .setContentText("Экран телефона транслируется на ПК")
                .setSmallIcon(android.R.drawable.ic_menu_share)
                .setOngoing(true)
                .build();
    }

    private void startCapture() {
        int srcW;
        int srcH;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            Rect bounds = wm.getMaximumWindowMetrics().getBounds();
            srcW = bounds.width();
            srcH = bounds.height();
        } else {
            srcW = dm.widthPixels;
            srcH = dm.heightPixels;
        }

        double scale = Math.min(1.0, (double) MAX_WIDTH / Math.max(1, srcW));
        final int w = Math.max(2, ((int) Math.round(srcW * scale)) & ~1);
        final int h = Math.max(2, ((int) Math.round(srcH * scale)) & ~1);

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        display = projection.createVirtualDisplay("PcPilotScreen", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, null);

        imageThread = new HandlerThread("PcPilotScreen");
        imageThread.start();
        imageHandler = new Handler(imageThread.getLooper());

        reader.setOnImageAvailableListener(imageReader -> {
            if (!busy.compareAndSet(false, true)) {
                Image skip = null;
                try { skip = imageReader.acquireLatestImage(); } catch (Exception ignored) { }
                if (skip != null) skip.close();
                return;
            }
            Image image = null;
            try {
                image = imageReader.acquireLatestImage();
                if (image == null) return;
                long now = SystemClock.elapsedRealtime();
                if (now - lastSend < FRAME_INTERVAL_MS) return;
                lastSend = now;
                byte[] jpeg = imageToJpeg(image, w, h);
                if (jpeg != null) sendFrame(jpeg);
            } catch (Exception ignored) {
            } finally {
                if (image != null) {
                    try { image.close(); } catch (Exception ignored) { }
                }
                busy.set(false);
            }
        }, imageHandler);
    }

    private byte[] imageToJpeg(Image image, int w, int h) {
        Image.Plane[] planes = image.getPlanes();
        java.nio.ByteBuffer buffer = planes[0].getBuffer();
        int pixelStride = planes[0].getPixelStride();
        int rowStride = planes[0].getRowStride();
        int rowPadding = rowStride - pixelStride * w;
        int bitmapW = w + rowPadding / pixelStride;

        Bitmap padded = Bitmap.createBitmap(bitmapW, h, Bitmap.Config.ARGB_8888);
        padded.copyPixelsFromBuffer(buffer);
        Bitmap frame = Bitmap.createBitmap(padded, 0, 0, w, h);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        frame.compress(Bitmap.CompressFormat.JPEG, 55, out);
        if (padded != frame) padded.recycle();
        frame.recycle();
        return out.toByteArray();
    }

    private void sendFrame(byte[] jpeg) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + host + ":" + port + "/api/screen/frame");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "image/jpeg");
            conn.setFixedLengthStreamingMode(jpeg.length);
            OutputStream os = conn.getOutputStream();
            os.write(jpeg);
            os.close();
            conn.getResponseCode();
        } catch (Exception e) {
            if (!sendErrorReported) {
                sendErrorReported = true;
                report("ошибка отправки кадра: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @Override
    public void onDestroy() {
        boolean wasRunning = Running;
        Running = false;
        try { if (display != null) display.release(); } catch (Exception ignored) { }
        display = null;
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        reader = null;
        try { if (imageThread != null) imageThread.quitSafely(); } catch (Exception ignored) { }
        imageThread = null;
        imageHandler = null;
        try {
            if (projection != null) {
                MediaProjection p = projection;
                projection = null;
                p.stop();
            }
        } catch (Exception ignored) { }
        if (wasRunning) {
            report("показ остановлен");
            notifyStopped();
        }
        super.onDestroy();
    }

    private void notifyStopped() {
        final String h = host;
        final int p = port;
        if (h == null || h.isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("http://" + h + ":" + p + "/api/screen/stop");
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(1500);
                conn.setReadTimeout(1500);
                conn.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
