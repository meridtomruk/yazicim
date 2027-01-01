package tr.yazicim.l3160;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** USB üzerinden HTTP/1.1 (IPP-over-USB). */
final class Http implements java.io.Closeable {
    static final String HOST = "localhost:60000";
    private final Pipe p;
    private final byte[] buf = new byte[16384];
    private int pos, end;
    private int timeout = 20000;

    static final class Reply {
        int code; final Map<String, String> h = new LinkedHashMap<>(); byte[] body = new byte[0];
        String get(String k) { return h.get(k.toLowerCase(Locale.ROOT)); }
        String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    private final String host;
    Http(Pipe p, String host) throws IOException {
        this.p = p; this.host = host;
        byte[] junk = new byte[4096];
        for (int i = 0; i < 64 && p instanceof Usb.UsbPipe && p.read(junk, 0, junk.length, 40) > 0; i++) { }
    }

    Reply get(String path) throws IOException { return send("GET", path, null, null, 0, null, 20000, null); }
    Reply delete(String path) throws IOException { return send("DELETE", path, null, null, 0, null, 10000, null); }
    Reply post(String path, String type, byte[] b, int timeoutMs) throws IOException {
        return send("POST", path, type, new java.io.ByteArrayInputStream(b), b.length, null, timeoutMs, null);
    }

    Reply send(String method, String path, String type, InputStream body, long len, OutputStream sink,
               int timeoutMs, Pipe.Watch watch) throws IOException {
        timeout = timeoutMs;
        StringBuilder s = new StringBuilder(method).append(' ').append(path).append(" HTTP/1.1\r\nHost: ").append(host)
                .append("\r\nUser-Agent: Yazicim/1.0\r\nAccept: */*\r\n");
        if (type != null) s.append("Content-Type: ").append(type).append("\r\n");
        if (body != null) s.append("Content-Length: ").append(len).append("\r\n");
        s.append("\r\n");
        ByteArrayOutputStream first = new ByteArrayOutputStream();
        first.write(s.toString().getBytes(StandardCharsets.US_ASCII));
        byte[] t = new byte[16384];
        if (body != null) {
            // Başlık ve gövdenin ilk parçası birlikte gider
            int n;
            while (first.size() < 16384 && (n = body.read(t, 0, 16384 - first.size())) > 0) first.write(t, 0, n);
        }
        p.write(first.toByteArray(), 0, first.size(), watch);
        if (body != null) {
            int n;
            while ((n = full(body, t)) > 0) p.write(t, 0, n, watch);
        }
        Reply r;
        do r = head(); while (r.code == 100);
        ByteArrayOutputStream mem = sink == null ? new ByteArrayOutputStream() : null;
        OutputStream o = sink == null || r.code / 100 != 2 ? (mem = new ByteArrayOutputStream()) : sink;
        String te = r.get("transfer-encoding"), cl = r.get("content-length");
        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
            while (true) {
                String l = line();
                int sc = l.indexOf(';');
                if (sc >= 0) l = l.substring(0, sc);
                int n = Integer.parseInt(l.trim(), 16);
                if (n == 0) { while (!line().isEmpty()) { } break; }
                copy(o, n);
                line();
            }
        } else if (cl != null) copy(o, Long.parseLong(cl.trim()));
        if (mem != null) r.body = mem.toByteArray();
        return r;
    }

    private static int full(InputStream in, byte[] t) throws IOException {
        int n = 0, k;
        while (n < t.length && (k = in.read(t, n, t.length - n)) > 0) n += k;
        return n;
    }
    private void fill() throws IOException {
        int n = p.read(buf, 0, buf.length, timeout);
        if (n <= 0) throw new java.net.SocketTimeoutException("Yazıcı yanıt vermedi");
        pos = 0; end = n;
    }
    private String line() throws IOException {
        StringBuilder s = new StringBuilder();
        while (true) {
            if (pos >= end) fill();
            int c = buf[pos++] & 0xFF;
            if (c == '\n') return s.toString();
            if (c != '\r') s.append((char) c);
            if (s.length() > 16000) throw new IOException("Bozuk HTTP yanıtı");
        }
    }
    private Reply head() throws IOException {
        String l = line();
        for (int i = 0; i < 4 && l.isEmpty(); i++) l = line();
        String[] a = l.split(" ", 3);
        if (a.length < 2 || !a[0].startsWith("HTTP/")) throw new IOException("Beklenmeyen yanıt: " + l);
        Reply r = new Reply();
        r.code = Integer.parseInt(a[1].trim());
        while (!(l = line()).isEmpty()) {
            int i = l.indexOf(':');
            if (i > 0) r.h.put(l.substring(0, i).trim().toLowerCase(Locale.ROOT), l.substring(i + 1).trim());
        }
        return r;
    }
    private void copy(OutputStream o, long n) throws IOException {
        while (n > 0) {
            if (pos >= end) fill();
            int k = (int) Math.min(n, end - pos);
            o.write(buf, pos, k);
            pos += k; n -= k;
        }
    }
    @Override public void close() { p.close(); }
}
