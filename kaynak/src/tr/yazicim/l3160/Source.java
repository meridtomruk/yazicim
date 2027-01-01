package tr.yazicim.l3160;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Basılacak sayfaların kaynağı. */
abstract class Source implements Closeable {
    abstract int count();
    abstract float w(int p) throws IOException;
    abstract float h(int p) throws IOException;
    /** Sayfayı m dönüşümüyle, clip içinde çizer. */
    abstract void draw(int p, Bitmap dst, Matrix m, Rect clip) throws IOException;
    boolean points() { return false; }
    @Override public void close() { }

    static void copy(Context c, Uri u, File f) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(f)) {
            if (in == null) throw new IOException("Dosya açılamadı");
            byte[] b = new byte[65536]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
        }
    }

    static final class Pdf extends Source {
        private final PdfRenderer r;
        private PdfRenderer.Page page; private int cur = -1;
        private final float[] ws, hs;
        Pdf(File f) throws IOException {
            try { r = new PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)); }
            catch (SecurityException e) { throw new IOException("PDF şifreli, açılamadı"); }
            ws = new float[r.getPageCount()]; hs = new float[ws.length];
        }
        private void go(int p) { if (cur != p) { if (page != null) page.close(); page = null; cur = -1; page = r.openPage(p); cur = p; ws[p] = page.getWidth(); hs[p] = page.getHeight(); } }
        @Override int count() { return ws.length; }
        @Override synchronized float w(int p) { if (ws[p] == 0) go(p); return ws[p]; }
        @Override synchronized float h(int p) { if (hs[p] == 0) go(p); return hs[p]; }
        @Override boolean points() { return true; }
        @Override synchronized void draw(int p, Bitmap dst, Matrix m, Rect clip) { go(p); page.render(dst, clip, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT); }
        @Override public synchronized void close() { if (page != null) page.close(); page = null; r.close(); }
    }

    static final class Images extends Source {
        private final ContentResolver cr; private final List<Uri> uris;
        private final int[][] size; private final int[] turn;
        private Bitmap bmp; private int cur = -1, curSample;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

        Images(Context c, List<Uri> u) { cr = c.getContentResolver(); uris = u; size = new int[u.size()][]; turn = new int[u.size()]; }
        /** Fotokopide kâğıdın hafif gri zeminini beyazlatır; yoksa boş alana da mürekkep gider. */
        Images whiten() {
            float k = 255f / 224, t = -12 * k;
            paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{k, 0, 0, 0, t, 0, k, 0, 0, t, 0, 0, k, 0, t, 0, 0, 0, 1, 0}));
            return this;
        }
        @Override int count() { return uris.size(); }
        private void info(int p) throws IOException {
            if (size[p] != null) return;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = cr.openInputStream(uris.get(p))) { BitmapFactory.decodeStream(in, null, o); }
            catch (SecurityException e) { throw new IOException("Resme erişim izni yok"); }
            if (o.outWidth <= 0) throw new IOException("Resim açılamadı");
            try (InputStream in = cr.openInputStream(uris.get(p))) {
                int e = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                turn[p] = e == 6 || e == 5 ? 90 : e == 3 || e == 4 ? 180 : e == 8 || e == 7 ? 270 : 0;
            } catch (Exception ignored) { }
            size[p] = new int[]{o.outWidth, o.outHeight};
        }
        @Override synchronized float w(int p) throws IOException { info(p); return size[p][turn[p] % 180 == 0 ? 0 : 1]; }
        @Override synchronized float h(int p) throws IOException { info(p); return size[p][turn[p] % 180 == 0 ? 1 : 0]; }
        @Override synchronized void draw(int p, Bitmap dst, Matrix m, Rect clip) throws IOException {
            info(p);
            float[] v = new float[9]; m.getValues(v);
            double sc = Math.hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y]);
            int sample = 1;
            while (sc * sample * 2 <= 1.0) sample *= 2;
            while ((long) (size[p][0] / sample) * (size[p][1] / sample) > 40_000_000L) sample *= 2;
            if (cur != p || curSample != sample) {
                if (bmp != null) bmp.recycle();
                bmp = null; cur = -1;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = sample;
                try (InputStream in = cr.openInputStream(uris.get(p))) { bmp = BitmapFactory.decodeStream(in, null, o); }
                if (bmp == null) throw new IOException("Resim açılamadı");
                cur = p; curSample = sample;
            }
            Matrix x = new Matrix();
            x.setScale((float) size[p][0] / bmp.getWidth(), (float) size[p][1] / bmp.getHeight());
            x.postRotate(turn[p]);
            if (turn[p] == 90) x.postTranslate(size[p][1], 0);
            else if (turn[p] == 180) x.postTranslate(size[p][0], size[p][1]);
            else if (turn[p] == 270) x.postTranslate(0, size[p][0]);
            x.postConcat(m);
            Canvas c = new Canvas(dst);
            c.clipRect(clip);
            c.drawBitmap(bmp, x, paint);
        }
        @Override public synchronized void close() { if (bmp != null) bmp.recycle(); bmp = null; cur = -1; }
    }

    /** Renk ve çizgi kontrolü için deneme sayfası. */
    static final class Test extends Source {
        @Override int count() { return 1; }
        @Override float w(int p) { return 595; }
        @Override float h(int p) { return 842; }
        @Override void draw(int p, Bitmap dst, Matrix m, Rect clip) {
            Canvas c = new Canvas(dst); c.clipRect(clip); c.concat(m);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG), f = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(0xFF14202B); t.setTextSize(30); t.setFakeBoldText(true);
            c.drawText("Yazıcım", 50, 80, t);
            t.setFakeBoldText(false); t.setTextSize(12);
            c.drawText("Deneme sayfası. Dört renk ve ince çizgiler kesintisiz görünmelidir.", 50, 104, t);
            int[] col = {0xFF000000, 0xFF00A0E0, 0xFFE0007A, 0xFFFFE100, 0xFFE02020, 0xFF20A040, 0xFF2040B0};
            String[] n = {"Siyah", "Camgöbeği", "Macenta", "Sarı", "Kırmızı", "Yeşil", "Mavi"};
            for (int i = 0; i < 7; i++) {
                float y = 135 + i * 62;
                for (int k = 0; k < 10; k++) {
                    int a = 255 * (k + 1) / 10, cc = col[i];
                    f.setColor(0xFF000000 | mix(cc >> 16, a) << 16 | mix(cc >> 8, a) << 8 | mix(cc, a));
                    c.drawRect(50 + k * 49.5f, y, 50 + (k + 1) * 49.5f, y + 38, f);
                }
                c.drawText(n[i], 50, y + 51, t);
            }
            f.setColor(0xFF000000);
            for (int i = 0; i < 60; i++) { f.setStrokeWidth(0.25f + (i / 12) * 0.25f); c.drawLine(50 + i * 8.3f, 590, 50 + i * 8.3f, 650, f); }
            String s = "Ğğ Üü Şş İı Öö Çç  0123456789";
            float y = 685;
            for (float z : new float[]{8, 11, 15, 21}) { t.setTextSize(z); y += z + 4; c.drawText(s, 50, y, t); }
            f.setStyle(Paint.Style.STROKE); f.setStrokeWidth(0.7f);
            c.drawRect(12, 12, 583, 830, f);
        }
        private static int mix(int v, int a) { v &= 255; return 255 - (255 - v) * a / 255; }
    }
}
