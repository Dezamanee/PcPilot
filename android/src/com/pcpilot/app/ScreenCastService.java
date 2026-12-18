package com.pcpilot.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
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
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class ScreenCastService extends Service {

    public static final String ACTION_STOP = "com.pcpilot.app.STOP_SCREENCAST";
    public static volatile boolean Running = false;
    public static volatile String LastStatus = "";

    private static final String CHANNEL = "screencast";
    private static final int NOTIF_ID = 7;
    private static final int MAX_WIDTH = 540;
    private static final int JPEG_QUALITY = 55;
    private static final long MIN_FRAME_INTERVAL_MS = 16;

    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread imageThread;
    private Handler imageHandler;
    private Thread uploadThread;
    private volatile boolean uploading = false;
    private final Object uploadLock = new Object();
    private byte[] pendingJpeg = null;
    private boolean pendingReady = false;
    private volatile String host = "";
    private volatile int port = 8081;
    private volatile String token = "";
    private volatile long lastSend = 0;
    private volatile boolean sendErrorReported = false;
    private volatile boolean userStopped = false;
    private volatile boolean destroying = false;
    private PowerManager.WakeLock wakeLock;

    private Bitmap paddedBitmap;
    private Bitmap croppedBitmap;
    private Canvas cropCanvas;
    private final ByteArrayOutputStream jpegBuffer = new ByteArrayOutputStream(128 * 1024);

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            userStopped = true;
            LastStatus = "показ остановлен";
            report("показ остановлен");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        int code = intent.getIntExtra("code", 0);
        Intent data = intent.getParcelableExtra("data");
        String h = intent.getStringExtra("host");
        int p = intent.getIntExtra("port", 8081);
        String tk = intent.getStringExtra("token");
        host = h == null ? "" : h;
        port = p;
        token = tk == null ? "" : tk;
        if (data == null || host.isEmpty()) {
            report("ошибка: нет разрешения на захват экрана (data=null)");
            stopSelf();
            return START_NOT_STICKY;
        }

        try {
            startForegroundSafe(buildNotification());
            acquireWakeLock();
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
                    if (destroying) return;
                    Running = false;
                    report(userStopped ? "показ остановлен" : "захват экрана прерван системой");
                    notifyStopped();
                    stopSelf();
                }
            }, null);
            startUploader();
            startCapture();
            Running = true;
            report("показ запущен");
        } catch (Throwable e) {
            report("ошибка запуска: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            stopSelf();
        }
        return START_STICKY;
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PcPilot:ScreenCast");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        } catch (Exception ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null) {
                if (wakeLock.isHeld()) wakeLock.release();
                wakeLock = null;
            }
        } catch (Exception ignored) {
        }
    }

    private void report(final String msg) {
        LastStatus = msg;
        final String h = host;
        final int p = port;
        if (h == null || h.isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = Net.makeUrl(h, p, "/api/screen/report?msg="
                        + java.net.URLEncoder.encode(msg == null ? "" : msg, "UTF-8"), token);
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
        Intent stopIntent = new Intent(this, ScreenCastService.class);
        stopIntent.setAction(ACTION_STOP);
        int flags = Build.VERSION.SDK_INT >= 23
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getService(this, 0, stopIntent, flags);
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("PcPilot")
                .setContentText("Экран телефона транслируется на ПК")
                .setSmallIcon(android.R.drawable.ic_menu_share)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "Остановить", pi).build())
                .build();
    }

    private void startUploader() {
        uploading = true;
        uploadThread = new Thread(() -> {
            long lastNet = SystemClock.elapsedRealtime();
            while (uploading) {
                byte[] jpeg = null;
                boolean has = false;
                synchronized (uploadLock) {
                    if (uploading && !pendingReady) {
                        try {
                            uploadLock.wait(400);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    if (!uploading) return;
                    if (pendingReady) {
                        jpeg = pendingJpeg;
                        pendingJpeg = null;
                        pendingReady = false;
                        has = true;
                    }
                }
                if (has && jpeg != null && jpeg.length > 0) {
                    sendFrame(jpeg);
                    lastNet = SystemClock.elapsedRealtime();
                } else if (uploading && SystemClock.elapsedRealtime() - lastNet > 1000) {
                    sendHeartbeat();
                    lastNet = SystemClock.elapsedRealtime();
                }
            }
        }, "PcPilotUpload");
        uploadThread.start();
    }

    private void sendHeartbeat() {
        HttpURLConnection conn = null;
        try {
            URL url = Net.makeUrl(host, port, "/api/screen/ping", token);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(0);
            conn.getOutputStream().close();
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in != null) {
                byte[] tmp = new byte[128];
                while (in.read(tmp) > 0) { }
                in.close();
            }
        } catch (Exception ignored) {
        }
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

        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
        display = projection.createVirtualDisplay("PcPilotScreen", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, null);

        imageThread = new HandlerThread("PcPilotScreen");
        imageThread.start();
        imageHandler = new Handler(imageThread.getLooper());

        reader.setOnImageAvailableListener(imageReader -> {
            Image image = null;
            try {
                image = imageReader.acquireLatestImage();
                if (image == null) return;
                long now = SystemClock.elapsedRealtime();
                if (lastSend != 0 && now - lastSend < MIN_FRAME_INTERVAL_MS) return;
                lastSend = now;
                byte[] jpeg = imageToJpeg(image, w, h);
                if (jpeg != null && jpeg.length > 0) {
                    synchronized (uploadLock) {
                        pendingJpeg = jpeg;
                        pendingReady = true;
                        uploadLock.notifyAll();
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (image != null) {
                    try { image.close(); } catch (Exception ignored) { }
                }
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

        if (paddedBitmap == null || paddedBitmap.getWidth() != bitmapW || paddedBitmap.getHeight() != h) {
            paddedBitmap = Bitmap.createBitmap(bitmapW, h, Bitmap.Config.ARGB_8888);
        }
        buffer.rewind();
        paddedBitmap.copyPixelsFromBuffer(buffer);

        Bitmap outBitmap;
        if (bitmapW == w) {
            outBitmap = paddedBitmap;
        } else {
            if (croppedBitmap == null || croppedBitmap.getWidth() != w || croppedBitmap.getHeight() != h) {
                croppedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                cropCanvas = new Canvas(croppedBitmap);
            }
            if (cropCanvas == null) cropCanvas = new Canvas(croppedBitmap);
            cropCanvas.drawBitmap(paddedBitmap, 0, 0, null);
            outBitmap = croppedBitmap;
        }

        jpegBuffer.reset();
        outBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegBuffer);
        return jpegBuffer.toByteArray();
    }

    private void sendFrame(byte[] jpeg) {
        HttpURLConnection conn = null;
        try {
            URL url = Net.makeUrl(host, port, "/api/screen/frame", token);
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
            int code = conn.getResponseCode();
            if (code < 400) sendErrorReported = false;
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in != null) {
                byte[] tmp = new byte[256];
                while (in.read(tmp) > 0) { }
                in.close();
            }
        } catch (Exception e) {
            if (!sendErrorReported) {
                sendErrorReported = true;
                report("ошибка отправки кадра: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }

    @Override
    public void onDestroy() {
        destroying = true;
        boolean wasRunning = Running;
        Running = false;
        if (userStopped) {
            LastStatus = "показ остановлен";
        }
        uploading = false;
        releaseWakeLock();
        synchronized (uploadLock) {
            pendingJpeg = null;
            pendingReady = false;
            uploadLock.notifyAll();
        }
        Thread ut = uploadThread;
        uploadThread = null;
        if (ut != null && ut != Thread.currentThread()) {
            try { ut.join(400); } catch (InterruptedException ignored) { }
        }
        try { if (display != null) display.release(); } catch (Exception ignored) { }
        display = null;
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        reader = null;
        try { if (imageThread != null) imageThread.quitSafely(); } catch (Exception ignored) { }
        imageThread = null;
        imageHandler = null;
        paddedBitmap = null;
        croppedBitmap = null;
        cropCanvas = null;
        try {
            if (projection != null) {
                MediaProjection p = projection;
                projection = null;
                p.stop();
            }
        } catch (Exception ignored) { }
        if (wasRunning || userStopped) {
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
                URL url = Net.makeUrl(h, p, "/api/screen/stop", token);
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
