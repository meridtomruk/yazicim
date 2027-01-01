package tr.yazicim.l3160;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Calendar;

/** Epson ESC/P-R baskı dili. Çıktısı Epson'un resmî Linux sürücüsüyle bayt bayt aynıdır (tarih alanı hariç). */
final class Escpr {
    private final OutputStream out;
    private int width, height;
    private byte[] comp = new byte[0];

    Escpr(OutputStream out) { this.out = out; }

    static final byte[] EXIT_PACKET = b(0, 0, 0, 0x1B, 1, "@EJL 1284.4\n@EJL     \n");
    static final byte[] INIT = b(0x1B, 0x40);
    static final byte[] REMOTE = b(0x1B, 0x28, 0x52, 8, 0, 0, "REMOTE1");
    static final byte[] REMOTE_END = b(0x1B, 0, 0, 0);
    static final byte[] JE = b("JE", 1, 0, 0);

    /** Sayı ve yazıları ardışık baytlara çevirir. */
    static byte[] b(Object... v) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (Object x : v) {
            if (x instanceof String) for (char c : ((String) x).toCharArray()) o.write(c);
            else if (x instanceof byte[]) o.write((byte[]) x, 0, ((byte[]) x).length);
            else o.write((Integer) x);
        }
        return o.toByteArray();
    }
    private static byte[] be4(int v) { return new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v}; }
    private static byte[] be2(int v) { return new byte[]{(byte) (v >> 8), (byte) v}; }

    static byte[] time(Calendar c) {
        if (c == null) return b("TI", 8, 0, 0, be2(1900), 1, 1, 1, 1, 1);
        return b("TI", 8, 0, 0, be2(c.get(Calendar.YEAR)), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND));
    }

    void startJob(Calendar now, Paper p, boolean borderless, Media m, int quality, boolean color,
                  int brightness, int contrast, int saturation) throws IOException {
        width = p.areaW(borderless);
        height = p.areaH(borderless);
        comp = new byte[width * 3 + 1024];
        out.write(EXIT_PACKET);
        out.write(INIT);
        out.write(REMOTE);
        out.write(time(now));
        out.write(b("JS", 4, 0, 0, 0, 0, 0));
        out.write(b("JH", 0x0E, 0, 0, 0, 0, 0, 0, 0, "ESCPRLib"));
        out.write(b("HD", 3, 0, 0, 3, 4));
        out.write(b("PP", 3, 0, 0, 1, 0xFF));
        out.write(REMOTE_END);
        out.write(b(0x1B, "(R", 6, 0, 0, "ESCPR"));
        out.write(b(0x1B, "q", 9, 0, 0, 0, "setq", m.code, quality, color ? 0 : 1,
                brightness & 0xFF, contrast & 0xFF, saturation & 0xFF, 0, 0, 0));
        out.write(b(0x1B, "j", 0x16, 0, 0, 0, "setj", be4(p.w), be4(p.h),
                be2(p.marginTop(borderless)), be2(p.marginLeft(borderless)), be4(width), be4(height), 0, 0));
    }

    /** @param remaining bu sayfadan sonra kalan sayfa sayısı */
    void startPage(int remaining) throws IOException {
        out.write(b(0x1B, "p", 0, 0, 0, 0, "sttp"));
        out.write(b(0x1B, "p", 1, 0, 0, 0, "setn", Math.min(remaining, 2)));
    }

    /** Bir satır RGB gönderir; tamamen beyaz satırlar atlanır. */
    void line(int y, byte[] rgb) throws IOException {
        int n = width * 3;
        boolean white = true;
        for (int i = 0; i < n; i++) if (rgb[i] != -1) { white = false; break; }
        if (white) return;
        int len = rle(rgb, width);
        boolean packed = len >= 0;
        if (!packed) len = n;
        int ps = 7 + len;
        byte[] h = {0x1B, 'd', (byte) ps, (byte) (ps >> 8), (byte) (ps >> 16), (byte) (ps >> 24), 'd', 's', 'n', 'd',
                0, 0, (byte) (y >> 8), (byte) y, (byte) (packed ? 1 : 0), (byte) (len >> 8), (byte) len};
        out.write(h);
        out.write(packed ? comp : rgb, 0, len);
    }

    private static boolean same(byte[] s, int a, int b) {
        a *= 3; b *= 3;
        return s[a] == s[b] && s[a + 1] == s[b + 1] && s[a + 2] == s[b + 2];
    }

    /** Sıkıştırma kazanç sağlamazsa -1. */
    private int rle(byte[] s, int px) {
        int limit = px * 3, i = 0, d = 0;
        while (i < px) {
            if (i + 1 < px && same(s, i, i + 1)) {
                int r = 2;
                while (i + r < px && r < 0x81 && same(s, i + r - 1, i + r)) r++;
                if (d + 4 > limit) return -1;
                comp[d++] = (byte) (0xFF - r + 2);
                comp[d++] = s[i * 3]; comp[d++] = s[i * 3 + 1]; comp[d++] = s[i * 3 + 2];
                i += r;
            } else {
                int r = 1;
                while (i + r + 1 < px && r < 0x80 && !same(s, i + r, i + r + 1)) r++;
                if (d + 1 + r * 3 > limit) return -1;
                comp[d++] = (byte) (r - 1);
                System.arraycopy(s, i * 3, comp, d, r * 3);
                d += r * 3;
                i += r;
            }
        }
        return d;
    }

    void endPage() throws IOException { out.write(b(0x1B, "p", 1, 0, 0, 0, "endp", 0)); }

    void endJob() throws IOException {
        out.write(b(0x1B, "j", 0, 0, 0, 0, "endj"));
        out.write(INIT); out.write(REMOTE); out.write(JE); out.write(REMOTE_END);
    }

    // ---- Bakım komutları (Epson kitaplığındaki sıra) ----
    static byte[] nozzleCheck(Calendar c) {
        return b(EXIT_PACKET, INIT, INIT, REMOTE, time(c), b("JS", 4, 0, 0, 0, 0, 0), b("PP", 3, 0, 0, 1, 0xFE),
                b("EX", 8, 0, 0, 0, 0, 0, 0x33, 0xFF, 1, 0), b("NC", 2, 0, 0, 0), REMOTE_END,
                0x0D, 0x0A, 0x0D, 0x0A, REMOTE, b("VI", 2, 0, 0, 0), b("LD", 0, 0), REMOTE_END, 0x0C,
                INIT, INIT, REMOTE, JE, REMOTE_END);
    }
    static byte[] headCleaning(Calendar c) {
        return b(EXIT_PACKET, INIT, INIT, REMOTE, time(c), b("CH", 2, 0, 0, 0), REMOTE_END,
                INIT, INIT, REMOTE, JE, REMOTE_END);
    }
}
