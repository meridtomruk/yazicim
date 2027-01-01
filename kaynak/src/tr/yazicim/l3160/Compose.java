package tr.yazicim.l3160;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Sayfaları kâğıda yerleştirir. Önizleme ile baskı aynı koddan çıkar. */
final class Compose {
    final Source src; final Opt o;
    /** Çizim alanı (px) ve ölçek: 1.0 = 360 dpi. */
    final float s; final int w, h;
    private final RectF paper, box;

    /** @param full true: tuval kâğıdın tamamı (önizleme, IPP); false: yalnız baskı alanı (ESC/P-R) */
    Compose(Source src, Opt o, float s, boolean full) {
        this.src = src; this.o = o; this.s = s;
        boolean bl = o.bl();
        Paper p = o.paper;
        float ml = p.marginLeft(bl), mt = p.marginTop(bl), aw = p.areaW(bl), ah = p.areaH(bl);
        if (!bl && o.margin > 42) { ml = mt = o.margin; aw = p.w - 2 * o.margin; ah = p.h - 2 * o.margin; }
        float ox = full ? 0 : -ml, oy = full ? 0 : -mt;
        paper = new RectF(ox * s, oy * s, (ox + p.w) * s, (oy + p.h) * s);
        box = new RectF((ox + ml) * s, (oy + mt) * s, (ox + ml + aw) * s, (oy + mt + ah) * s);
        w = Math.round((full ? p.w : aw) * s); h = Math.round((full ? p.h : ah) * s);
    }

    /** Basılacak yapraklar; her yaprak kaynak sayfa numaralarının listesidir. */
    static List<int[]> sheets(Opt o, int count, boolean[] sel) {
        List<Integer> pages = new ArrayList<>();
        for (int i = 0; i < count; i++) if (sel == null || sel[i]) pages.add(i);
        List<int[]> all = new ArrayList<>();
        for (int i = 0; i < pages.size(); i += o.perSheet) {
            int[] a = new int[Math.min(o.perSheet, pages.size() - i)];
            for (int k = 0; k < a.length; k++) a[k] = pages.get(i + k);
            all.add(a);
        }
        List<int[]> r = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) if (o.sides == Opt.ALL || (i % 2 == 0) == (o.sides == Opt.ODD)) r.add(all.get(i));
        if (o.reverse && o.sides == Opt.ALL) Collections.reverse(r);
        return r;
    }

    void draw(int[] sheet, Bitmap strip, int y0) throws IOException {
        strip.eraseColor(Color.WHITE);
        for (int k = 0; k < sheet.length; k++) {
            RectF cell = cell(k);
            int p = sheet[k];
            float pw = src.w(p), ph = src.h(p);
            Matrix m = new Matrix();
            if ((pw > ph) != (cell.width() > cell.height()) && Math.abs(pw - ph) > 1) {
                m.postRotate(90); m.postTranslate(ph, 0);
                float t = pw; pw = ph; ph = t;
            }
            float fx = cell.width() / pw, fy = cell.height() / ph, f;
            RectF clip = new RectF(cell);
            if (o.wholePage) f = o.bl() ? Math.max(fx, fy) : Math.min(fx, fy);
            else if (o.scale == Opt.FILL) f = Math.max(fx, fy);
            else if (o.scale == Opt.ACTUAL && src.points() && o.perSheet == 1) f = 5 * s;
            else f = Math.min(fx, fy);
            m.postScale(f, f);
            m.postTranslate(cell.left + (cell.width() - pw * f) / 2, cell.top + (cell.height() - ph * f) / 2 - y0);
            clip.offset(0, -y0);
            if (!clip.intersect(box.left, box.top - y0, box.right, box.bottom - y0)) continue;
            Rect c = new Rect((int) Math.floor(clip.left), (int) Math.floor(clip.top), (int) Math.ceil(clip.right), (int) Math.ceil(clip.bottom));
            if (!c.intersect(0, 0, strip.getWidth(), strip.getHeight())) continue;
            src.draw(p, strip, m, c);
        }
    }

    private RectF cell(int k) {
        RectF b = o.wholePage && !o.bl() ? paper : box;
        if (o.perSheet == 1) return b;
        float g = 20 * s;
        if (o.perSheet == 2) {
            float hh = (b.height() - g) / 2;
            float t = b.top + k * (hh + g);
            return new RectF(b.left, t, b.right, t + hh);
        }
        float ww = (b.width() - g) / 2, hh = (b.height() - g) / 2;
        float l = b.left + (k % 2) * (ww + g), t = b.top + (k / 2) * (hh + g);
        return new RectF(l, t, l + ww, t + hh);
    }

    /** Ekran önizlemesi: kâğıdın tamamı. */
    static Bitmap preview(Source src, Opt o, int[] sheet, int maxPx) throws IOException {
        float s = (float) maxPx / Math.max(o.paper.w, o.paper.h);
        Compose c = new Compose(src, o, s, true);
        Bitmap b = Bitmap.createBitmap(Math.max(1, c.w), Math.max(1, c.h), Bitmap.Config.ARGB_8888);
        c.draw(sheet, b, 0);
        if (!o.color) gray(b);
        return b;
    }
    private static void gray(Bitmap b) {
        int[] r = new int[b.getWidth()];
        for (int y = 0; y < b.getHeight(); y++) {
            b.getPixels(r, 0, r.length, 0, y, r.length, 1);
            for (int i = 0; i < r.length; i++) { int g = lum(r[i]); r[i] = 0xFF000000 | g << 16 | g << 8 | g; }
            b.setPixels(r, 0, r.length, 0, y, r.length, 1);
        }
    }
    static int lum(int c) { return ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 151 + (c & 255) * 28) >> 8; }
}
