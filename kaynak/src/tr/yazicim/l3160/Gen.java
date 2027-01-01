package tr.yazicim.l3160;

import android.graphics.Bitmap;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Ortak yazıcı dilleri: PCL (siyah beyaz ve renkli) ile PostScript. Eski HP, Brother, Samsung, Xerox lazerleri içindir. */
final class Gen {
    private Gen() { }
    static void put(OutputStream o, String s) throws IOException { o.write(s.getBytes(StandardCharsets.ISO_8859_1)); }

    // ---------------- PCL ----------------
    /** PCL 5 kâğıt kodu; yoksa -1. */
    static int pclSize(Paper p) {
        switch (p.id) {
            case "A4": return 26; case "A3": return 27; case "A5": return 25; case "A6": return 24; case "LETTER": return 2; case "LEGAL": return 3;
            case "B5": return 45; case "DL": return 90; case "ENV10": return 81; case "4X6": return 74; case "C6": return 92;
            default: return -1;
        }
    }
    static final class Pcl {
        private final OutputStream o; private final boolean color, pjl; private final int dpi; private int w, skip; private int[] now, next; private byte[] row, enc;
        Pcl(OutputStream o, int dpi, boolean color, boolean pjl) { this.o = o; this.dpi = dpi; this.color = color; this.pjl = pjl; }
        void start() throws IOException { if (pjl) put(o, "\033%-12345X@PJL\r\n@PJL SET RESOLUTION=" + dpi + "\r\n@PJL ENTER LANGUAGE=PCL\r\n"); put(o, "\033E"); }
        /** Mantıksal sayfanın sola uzaklığı (px): bu kadarı yazıcı tarafından zaten boş bırakılır. */
        static int inset(Paper p, int dpi) { return Math.round((p.id.equals("LETTER") || p.id.equals("LEGAL") ? 75 : 71) * dpi / 300f); }
        void page(Paper p, int width) throws IOException {
            w = width; skip = 0; now = new int[w + 2]; next = new int[w + 2];
            row = new byte[color ? w * 3 : (w + 7) / 8]; enc = new byte[row.length * 2 + 16];
            put(o, "\033&l1X\033&l0O\033&l" + pclSize(p) + "A\033&l0E\033&l0L\033&u" + dpi + "D\033*p0x0Y");
            if (color) { o.write(new byte[]{27, '*', 'v', '6', 'W', 0, 3, 0, 8, 8, 8}); put(o, "\033*t4J"); }
            put(o, "\033*t" + dpi + "R\033*r0F\033*r" + w + "S\033*r1A\033*b2M");
        }
        /** ARGB satır, off'tan itibaren w piksel. */
        void line(int[] a, int off) throws IOException {
            boolean ink = false;
            if (color) {
                for (int x = 0, j = 0; x < w; x++) { int v = a[off + x]; row[j++] = (byte) (v >> 16); row[j++] = (byte) (v >> 8); row[j++] = (byte) v; if ((v & 0xFFFFFF) != 0xFFFFFF) ink = true; }
            } else {
                // Floyd-Steinberg: grileri noktalara çevirir
                java.util.Arrays.fill(row, (byte) 0);
                for (int x = 0; x < w; x++) {
                    int v = Compose.lum(a[off + x]);
                    if (v > 250) { now[x + 1] = 0; continue; }
                    v += now[x + 1] / 16;
                    int e;
                    if (v < 128) { row[x >> 3] |= 0x80 >> (x & 7); ink = true; e = v; } else e = v - 255;
                    now[x + 2 > w + 1 ? w + 1 : x + 2] += e * 7; if (x > 0) next[x] += e * 3; next[x + 1] += e * 5; next[x + 2 > w + 1 ? w + 1 : x + 2] += e;
                }
                int[] t = now; now = next; next = t; java.util.Arrays.fill(next, 0);
            }
            // Renklide atlanan satır siyah dolar, o yüzden beyaz satır da gönderilir
            if (!ink && !color) { skip++; return; }
            if (skip > 0) { put(o, "\033*b" + skip + "Y"); skip = 0; }
            int n = pack(row, row.length, enc);
            put(o, "\033*b" + n + "W"); o.write(enc, 0, n);
        }
        void endPage() throws IOException { put(o, "\033*rC\033*rB\f"); }
        void end() throws IOException { put(o, "\033E"); if (pjl) put(o, "\033%-12345X"); }
    }
    /** TIFF PackBits. */
    static int pack(byte[] s, int n, byte[] d) {
        int i = 0, k = 0;
        while (i < n) {
            int r = 1;
            while (i + r < n && r < 128 && s[i + r] == s[i]) r++;
            if (r > 1) { d[k++] = (byte) (1 - r); d[k++] = s[i]; i += r; continue; }
            int b = i;
            while (i < n && i - b < 128 && !(i + 1 < n && s[i] == s[i + 1])) i++;
            d[k++] = (byte) (i - b - 1);
            System.arraycopy(s, b, d, k, i - b); k += i - b;
        }
        return k;
    }

    // ---------------- PostScript ----------------
    static void psStart(OutputStream o, boolean pjl) throws IOException { if (pjl) put(o, "\033%-12345X@PJL ENTER LANGUAGE=POSTSCRIPT\r\n"); put(o, "%!PS-Adobe-3.0\n"); }
    static void psPage(OutputStream o, Bitmap b, Paper p, boolean color) throws IOException {
        ByteArrayOutputStream j = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 93, j);
        psPage(o, j.toByteArray(), b.getWidth(), b.getHeight(), Math.round(p.mmW * 72 / 25.4f), Math.round(p.mmH * 72 / 25.4f));
    }
    static void psPage(OutputStream o, byte[] jpg, int w, int h, int pw, int ph) throws IOException {
        put(o, "<</PageSize[" + pw + " " + ph + "]/ImagingBBox null>>setpagedevice\ngsave " + pw + " " + ph + " scale\n/DeviceRGB setcolorspace\n<</ImageType 1/Width " + w + "/Height " + h
                + "/BitsPerComponent 8/Decode[0 1 0 1 0 1]/ImageMatrix[" + w + " 0 0 -" + h + " 0 " + h + "]/DataSource currentfile/ASCII85Decode filter/DCTDecode filter>>image\n");
        a85(o, jpg);
        put(o, "\ngrestore showpage\n");
    }
    private static void a85(OutputStream o, byte[] b) throws IOException {
        byte[] t = new byte[5]; int col = 0;
        for (int i = 0; i < b.length; i += 4) {
            int n = Math.min(4, b.length - i); long v = 0;
            for (int k = 0; k < 4; k++) v = v << 8 | (k < n ? b[i + k] & 255 : 0);
            if (v == 0 && n == 4) { o.write('z'); col++; }
            else { for (int k = 4; k >= 0; k--) { t[k] = (byte) (33 + v % 85); v /= 85; } o.write(t, 0, n + 1); col += 5; }
            if (col > 75) { o.write('\n'); col = 0; }
        }
        put(o, "~>");
    }
    static void psEnd(OutputStream o, boolean pjl) throws IOException { put(o, pjl ? "\033%-12345X" : "\004"); }
}
