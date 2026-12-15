package com.pcpilot.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class Updater {

    private static final String RAW_PREFIX =
            "https://raw.githubusercontent.com/Dezamanee/PcPilot/main/";
    private static final String JSD_PREFIX =
            "https://cdn.jsdelivr.net/gh/Dezamanee/PcPilot@main/";

    private static final String[] VERSION_URLS = {
            RAW_PREFIX + "version.json",
            JSD_PREFIX + "version.json",
            "https://github.com/Dezamanee/PcPilot/raw/main/version.json"
    };

    public static class Info {
        public int versionCode;
        public String versionName = "";
        public String apkUrl = "";
        public String notes = "";
    }

    public interface Progress {
        void onProgress(int percent);
    }

    private Updater() { }

    public static int installedVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) return (int) pi.getLongVersionCode();
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String installedVersionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private static String readText(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("User-Agent", "PcPilot");
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            c.disconnect();
        }
    }

    public static Info fetchLatest() {
        for (String url : VERSION_URLS) {
            try {
                String text = readText(url + "?t=" + System.currentTimeMillis());
                JSONObject o = new JSONObject(text);
                Info info = new Info();
                info.versionCode = o.optInt("versionCode", 0);
                info.versionName = o.optString("versionName", "");
                info.apkUrl = o.optString("apkUrl", "");
                info.notes = o.optString("notes", "");
                if (info.versionCode > 0) return info;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static File updateDir(Context ctx) {
        File d = new File(ctx.getExternalFilesDir(null), "update");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File apkFile(Context ctx) {
        return new File(updateDir(ctx), "PcPilot.apk");
    }

    public static boolean download(Context ctx, String apkUrl, Progress cb) {
        if (apkUrl == null || apkUrl.isEmpty()) return false;

        String[] candidates;
        if (apkUrl.startsWith(RAW_PREFIX)) {
            candidates = new String[]{
                    apkUrl,
                    JSD_PREFIX + apkUrl.substring(RAW_PREFIX.length())
            };
        } else {
            candidates = new String[]{apkUrl};
        }

        for (String url : candidates) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(20000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("Cache-Control", "no-cache");
                c.setRequestProperty("User-Agent", "PcPilot");
                if (c.getResponseCode() != 200) continue;

                int total = c.getContentLength();
                File tmp = new File(updateDir(ctx), "PcPilot.apk.part");
                FileOutputStream fos = new FileOutputStream(tmp);
                InputStream in = c.getInputStream();
                byte[] buf = new byte[8192];
                int n;
                long done = 0;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    if (cb != null && total > 0) {
                        int pct = (int) Math.min(100, done * 100 / total);
                        cb.onProgress(pct);
                    }
                }
                fos.close();
                in.close();

                if (tmp.length() == 0) {
                    tmp.delete();
                    continue;
                }

                File out = apkFile(ctx);
                if (out.exists()) out.delete();
                if (!tmp.renameTo(out)) {
                    copyFile(tmp, out);
                    tmp.delete();
                }
                if (out.exists() && out.length() > 0) return true;
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return false;
    }

    private static void copyFile(File from, File to) throws Exception {
        InputStream in = new java.io.FileInputStream(from);
        FileOutputStream out = new FileOutputStream(to);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
    }
}