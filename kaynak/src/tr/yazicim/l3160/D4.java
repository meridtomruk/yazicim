package tr.yazicim.l3160;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/** IEEE 1284.4 üzerinden Epson durum sorgusu (IPP durumu alınamazsa yedek yol). */
final class D4 {
    private static final byte[] ENTER = Escpr.b(0, 0, 0, 0x1B, 1, "@EJL 1284.4\n@EJL\n@EJL\n");
    private final Pipe p;
    private byte[] acc = new byte[0];
    private int rev = 0x20;

    private D4(Pipe p) { this.p = p; }

    static byte[] status(Pipe p) throws IOException {
        D4 d = new D4(p);
        d.connect();
        try { return d.request(Escpr.b("st", 1, 0, 1)); }
        finally { try { d.send(0, 0, Escpr.b(8), 1); d.recv(800); } catch (IOException ignored) { } }
    }

    private void send(int ps, int ss, byte[] pay, int credit) throws IOException {
        int n = pay.length + 6;
        byte[] b = Escpr.b(ps, ss, n >> 8, n & 255, credit, 0, pay);
        p.write(b, 0, b.length, null);
    }
    private boolean fill(int ms) throws IOException {
        byte[] t = new byte[4096];
        int n = p.read(t, 0, t.length, ms);
        if (n <= 0) return false;
        int o = acc.length;
        acc = Arrays.copyOf(acc, o + n);
        System.arraycopy(t, 0, acc, o, n);
        return true;
    }
    private byte[] recv(int ms) throws IOException {
        while (acc.length < 6) if (!fill(ms)) return null;
        int len = (acc[2] & 255) << 8 | acc[3] & 255;
        if (len < 6) len = 6;
        while (acc.length < len) if (!fill(ms)) { acc = new byte[0]; return null; }
        byte[] r = Arrays.copyOf(acc, len);
        acc = Arrays.copyOfRange(acc, len, acc.length);
        return r;
    }
    private void connect() throws IOException {
        while (fill(200)) { }
        acc = new byte[0];
        p.write(ENTER, 0, ENTER.length, null);
        recv(2500);
        boolean ok = false;
        for (int i = 0; i < 3 && !ok; i++) {
            send(0, 0, new byte[]{0, (byte) rev}, 1);
            byte[] r = recv(2500);
            if (r == null || r.length < 9 || (r[6] & 255) != 0x80) break;
            if (r[7] == 0) ok = true;
            else if (r[8] != 0 && (r[8] & 255) != rev) rev = r[8] & 255;
            else break;
        }
        if (!ok) throw new IOException("Durum kanalı açılamadı");
        send(0, 0, rev == 0x10 ? Escpr.b(1, 2, 2, 1, 0, 1, 0, 0, 0, 0, 0) : Escpr.b(1, 2, 2, 1, 0, 1, 0, 0, 0), 1);
        byte[] r = recv(2500);
        if (r == null || r.length < 8 || (r[6] & 255) != 0x81 || r[7] != 0) throw new IOException("Durum kanalı reddedildi");
    }
    private byte[] request(byte[] frame) throws IOException {
        send(0, 0, rev == 0x10 ? Escpr.b(4, 2, 2, 0, 0x80, 0xFF, 0xFF) : Escpr.b(4, 2, 2, 0, 8), 1);
        for (int i = 0; i < 4; i++) { byte[] r = recv(1500); if (r == null || r.length > 6 && (r[6] & 255) == 0x84) break; }
        send(0, 0, Escpr.b(3, 2, 2, 0, 8), 1);
        recv(1200);
        send(2, 2, frame, 8);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int i = 0; i < 6; i++) {
            byte[] r = recv(2000);
            if (r == null) { if (all.size() > 0) break; continue; }
            if (r[0] == 2 && r.length > 6) {
                all.write(r, 6, r.length - 6);
                if (complete(all.toByteArray())) break;
            }
        }
        return all.toByteArray();
    }
    static int find(byte[] b) {
        byte[] k = "@BDC ST2\r\n".getBytes();
        outer: for (int i = 0; i + k.length <= b.length; i++) { for (int j = 0; j < k.length; j++) if (b[i + j] != k[j]) continue outer; return i + k.length; }
        return -1;
    }
    private static boolean complete(byte[] b) {
        int i = find(b);
        return i > 0 && b.length >= i + 2 && b.length >= i + 2 + ((b[i] & 255) | (b[i + 1] & 255) << 8);
    }
}
