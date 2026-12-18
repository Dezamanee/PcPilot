package com.pcpilot.app;

import java.net.HttpURLConnection;
import java.net.URL;

public final class Net {

    private Net() { }

    public static String url(String host, int port, String path) {
        return url(host, port, path, "");
    }

    public static String url(String host, int port, String path, String token) {
        String base = "http://" + host + ":" + port + path;
        if (token == null || token.isEmpty()) return base;
        return base + (base.indexOf('?') >= 0 ? "&" : "?") + "token="
                + java.net.URLEncoder.encode(token);
    }

    public static URL makeUrl(String host, int port, String path, String token) throws Exception {
        return new URL(url(host, port, path, token));
    }

    public static HttpURLConnection open(String host, int port, String path, String token,
                                         int connectTimeout, int readTimeout) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) makeUrl(host, port, path, token).openConnection();
        conn.setConnectTimeout(connectTimeout);
        conn.setReadTimeout(readTimeout);
        return conn;
    }
}
