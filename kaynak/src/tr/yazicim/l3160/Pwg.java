package tr.yazicim.l3160;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** PWG Raster ve Apple Raster (URF). Satır sıkıştırması ikisinde aynıdır. */
final class Pwg {
    private final OutputStream out;
    private int w, bpp, repeat;
    private byte[] prev; private byte[] enc;
    private int left;

    /** Apple Raster (AirPrint) başlangıcı. */
    static Pwg urf(OutputStream o, int pages) throws IOException {
        Pwg p = new Pwg(o, false);
        o.write("UNIRAST\0".getBytes(StandardCharsets.US_ASCII)); o.write(ByteBuffer.allocate(4).putInt(pages).array());
        return p;
    }
    private Pwg(OutputStream o, boolean unused) { out = o; }
    private void begin(int width, int height, boolean color) { w = width; bpp = color ? 3 : 1; left = height; prev = null; repeat = 0; enc = new byte[w * bpp + w / 64 + 256]; }
    void urfPage(int width, int height, int dpi, boolean color, int quality) throws IOException {
        begin(width, height, color);
        ByteBuffer b = ByteBuffer.allocate(32);
        b.put((byte) (8 * bpp)).put((byte) (color ? 1 : 0)).put((byte) 1).put((byte) quality);
        b.putInt(12, width); b.putInt(16, height); b.putInt(20, dpi);
        out.write(b.array());
    }

    Pwg(OutputStream o) throws IOException { out = o; o.write("RaS2".getBytes(StandardCharsets.US_ASCII)); }

    private static void s(ByteBuffer b, int at, String v) { byte[] x = v.getBytes(StandardCharsets.US_ASCII); for (int i = 0; i < x.length; i++) b.put(at + i, x[i]); }

    void page(int width, int height, int dpi, boolean color, int ptW, int ptH, String media, String type, int quality, int total) throws IOException {
        begin(width, height, color);
        ByteBuffer b = ByteBuffer.allocate(1796);
        s(b, 0, "PwgRaster"); s(b, 128, type);
        b.putInt(276, dpi); b.putInt(280, dpi);
        b.putInt(340, 1);                              // NumCopies
        b.putInt(352, ptW); b.putInt(356, ptH);        // PageSize
        b.putInt(372, w); b.putInt(376, height);
        b.putInt(384, 8); b.putInt(388, 8 * bpp); b.putInt(392, w * bpp);
        b.putInt(400, color ? 19 : 18);                // sRGB / sGray
        b.putInt(420, bpp);
        b.putInt(452, total); b.putInt(456, 1); b.putInt(460, 1);
        b.putInt(480, 0xFFFFFF);
        b.putInt(484, quality);
        s(b, 1732, media);
        out.write(b.array());
    }

    void line(byte[] l) throws IOException {
        int n = w * bpp;
        if (prev != null && repeat < 256 && eq(prev, l, n)) { repeat++; }
        else {
            flush();
            if (prev == null) prev = new byte[n];
            System.arraycopy(l, 0, prev, 0, n);
            repeat = 1;
        }
        if (--left == 0) { flush(); prev = null; }
    }
    private static boolean eq(byte[] a, byte[] b, int n) { for (int i = 0; i < n; i++) if (a[i] != b[i]) return false; return true; }
    private boolean px(int a, int b) { for (int i = 0; i < bpp; i++) if (prev[a * bpp + i] != prev[b * bpp + i]) return false; return true; }

    private void flush() throws IOException {
        if (repeat == 0) return;
        int d = 0, i = 0;
        while (i < w) {
            int r = 1;
            while (i + r < w && r < 128 && px(i, i + r)) r++;
            if (r > 1 || i + 1 == w) {
                enc[d++] = (byte) (r - 1);
                for (int k = 0; k < bpp; k++) enc[d++] = prev[i * bpp + k];
                i += r;
            } else {
                r = 1;
                while (i + r < w && r < 128 && !(i + r + 1 < w && px(i + r, i + r + 1))) r++;
                if (r == 1) { enc[d++] = 0; } else enc[d++] = (byte) (257 - r);
                System.arraycopy(prev, i * bpp, enc, d, r * bpp);
                d += r * bpp; i += r;
            }
        }
        out.write(repeat - 1);
        out.write(enc, 0, d);
        repeat = 0;
    }
}
