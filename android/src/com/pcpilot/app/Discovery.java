package com.pcpilot.app;

import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

public final class Discovery {

    public static class Found {
        public String host = "";
        public String name = "";
        public int port = 8081;
    }

    private Discovery() { }

    public static Found find(int discoveryPort, int timeoutMs) {
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(Math.max(300, timeoutMs));

            byte[] req = "PCPILOT_DISCOVER".getBytes("UTF-8");
            InetAddress broadcast = InetAddress.getByName("255.255.255.255");
            socket.send(new DatagramPacket(req, req.length, broadcast, discoveryPort));

            long deadline = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[1024];
            while (System.currentTimeMillis() < deadline) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(p);
                } catch (java.net.SocketTimeoutException e) {
                    break;
                }
                String text = new String(p.getData(), 0, p.getLength(), "UTF-8");
                try {
                    JSONObject o = new JSONObject(text);
                    if (!"pcpilot".equals(o.optString("service"))) continue;
                    Found f = new Found();
                    f.host = p.getAddress().getHostAddress();
                    f.name = o.optString("name", "");
                    f.port = o.optInt("port", 8081);
                    return f;
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null) socket.close();
        }
        return null;
    }
}