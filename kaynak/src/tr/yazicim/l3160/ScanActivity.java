package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tarama: birden çok sayfa, düzeltme, PDF/JPG kaydetme, paylaşma ve yazdırma. */
public class ScanActivity extends Activity {
    static final String[] AREA = {"A4", "A5", "B5", "10 × 15 cm", "13 × 18 cm", "Kimlik kartı"};
    private static final int[][] SIZE = {{2480, 3508}, {1748, 2480}, {2150, 3035}, {1200, 1800}, {1500, 2102}, {1011, 638}};
    private static final int[] DPI = {150, 300, 600};

    private static final class Page { File raw, out; int turn, filter, dpi; RectF crop = new RectF(0, 0, 1, 1); boolean plain() { return turn == 0 && filter == 0 && crop.left == 0 && crop.top == 0 && crop.right == 1 && crop.bottom == 1; } }

    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Page> pages = new ArrayList<>();
    private boolean color = true; private int dpi = 1, area, cur; private volatile boolean busy, stop;
    private TextView go; private PrinterView pv; private LinearLayout result; private Page picked;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        color = Opt.prefs(this).getBoolean("t.renk", true); dpi = Opt.prefs(this).getInt("t.dpi", 1);
        for (File f : Files.dir(this).listFiles()) f.delete();
        go = Ui.button(this, "Tara", true);
        go.setOnClickListener(v -> { if (busy) { stop = true; go.setText("Durduruluyor"); } else scan(); });
        LinearLayout p = Ui.page(this, "Tara", go);
        LinearLayout c = Ui.card(this);
        Ui.group(c, "Renk", Ui.chips(this, new String[]{"Renkli", "Gri"}, color ? 0 : 1, i -> color = i == 0));
        Ui.group(c, "Netlik", Ui.chips(this, new String[]{"Hızlı 150", "Belge 300", "Fotoğraf 600"}, dpi, i -> dpi = i));
        Ui.group(c, "Taranacak alan", Ui.chips(this, AREA, area, i -> area = i));
        result = Ui.col(this);
        if (Ui.wide(this)) {
            LinearLayout r = Ui.row(this); r.setGravity(Gravity.TOP);
            r.addView(c, new LinearLayout.LayoutParams(0, -2, 1)); r.addView(result, Ui.lp(0, -2, 1, Ui.dp(this, 20), 0, 0, 0)); p.addView(r);
        } else { p.addView(result); p.addView(c, Ui.fill(this, 0)); }
        show();
    }

    private void scan() {
        if (Ui.noPrinter(this)) return;
        Opt.prefs(this).edit().putBoolean("t.renk", color).putInt("t.dpi", dpi).apply();
        busy = true; stop = false; if (pv != null) pv.scanning(true); go.setText("Taranıyor, durdurmak için dokunun");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final Page p = new Page(); p.dpi = DPI[dpi];
        p.raw = p.out = new File(Files.dir(this), "Tarama_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".jpg");
        final int[] s = SIZE[area]; final boolean col = color;
        bg.execute(() -> {
            String err = null;
            try { Printer.scan(this, col, p.dpi, 0, 0, s[0], s[1], p.raw, () -> stop); }
            catch (ScanProto.Cancelled e) { err = ""; }
            catch (Throwable e) { Log2.err("Tarama", e); err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String m = err;
            ui.post(() -> {
                if (isDestroyed()) return;
                busy = false; if (pv != null) pv.scanning(false); go.setText(pages.isEmpty() && m != null ? "Tara" : "Yeni sayfa tara");
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (m == null) { pages.add(p); cur = pages.size() - 1; show(); }
                else { p.raw.delete(); if (!m.isEmpty()) Ui.alert(this, "Taranamadı", m); }
            });
        });
    }

    private void show() {
        result.removeAllViews();
        if (pages.isEmpty()) {
            pv = PrinterView.stage(result, 200, 20); pv.ink(Printer.inks(this)); pv.wifi(Target.current(this) instanceof Target.Net); pv.scanning(busy);
            result.addView(Ui.text(this, "Kâğıdı camın üzerine, yazılı yüzü aşağı bakacak şekilde koyun ve Tara'ya dokunun.", 15, R.color.muted, false), Ui.lp(-1, -2, 0, 0, Ui.dp(this, 12), 0, Ui.dp(this, 14)));
            return;
        }
        pv = null;
        cur = Math.max(0, Math.min(cur, pages.size() - 1));
        final Page p = pages.get(cur);
        LinearLayout c = Ui.card(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView v = new ImageView(this);
        v.setAdjustViewBounds(true); v.setElevation(Ui.dp(this, 3)); v.setImageBitmap(thumb(p.out, 1100));
        v.setContentDescription("Taranan sayfa " + (cur + 1));
        c.addView(v, new LinearLayout.LayoutParams(-1, Ui.dp(this, Ui.wide(this) ? 460 : 330)));
        if (pages.size() > 1) {
            String[] n = new String[pages.size()];
            for (int i = 0; i < n.length; i++) n[i] = "" + (i + 1);
            c.addView(Ui.chips(this, n, cur, i -> { cur = i; show(); }), Ui.fill(this, 12));
        }
        LinearLayout r = Ui.row(this);
        small(r, "Döndür", () -> { p.turn = (p.turn + 90) % 360; p.crop = turned(p.crop); rebuild(p); });
        small(r, "Kırp", () -> crop(p));
        small(r, "Sil", () -> { pages.remove(p); p.raw.delete(); if (p.out != p.raw) p.out.delete(); if (pages.isEmpty()) go.setText("Tara"); show(); });
        c.addView(r, Ui.fill(this, 12));
        Ui.group(c, "Görünüm", Ui.chips(this, new String[]{"Olduğu gibi", "Belge", "Siyah beyaz"}, p.filter, i -> { p.filter = i; rebuild(p); }));
        result.addView(c);
        LinearLayout a = Ui.row(this), b = Ui.row(this);
        act(a, "PDF kaydet", () -> export(true, true)); act(a, "JPG kaydet", () -> export(false, true));
        act(b, "Paylaş", () -> new AlertDialog.Builder(this, R.style.Dialog).setTitle("Nasıl paylaşılsın?").setItems(new String[]{"PDF", "JPG"}, (d, w) -> export(w == 0, false)).show());
        act(b, "Yazdır", this::print);
        result.addView(a, Ui.fill(this, 12)); result.addView(b, Ui.fill(this, 10));
        result.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, 16)));
    }
    private void small(LinearLayout r, String s, Runnable go) {
        TextView t = Ui.text(this, s, 15, R.color.accent, true); t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.touch(this, Ui.shape(getColor(R.color.field), Ui.dp(this, 13)), Ui.dp(this, 13)));
        t.setOnClickListener(v -> go.run());
        r.addView(t, Ui.lp(0, Ui.dp(this, 46), 1, r.getChildCount() == 0 ? 0 : Ui.dp(this, 8), 0, 0, 0));
    }
    private void act(LinearLayout r, String s, Runnable go) {
        TextView t = Ui.button(this, s, false); t.setOnClickListener(v -> go.run());
        r.addView(t, Ui.lp(0, -2, 1, r.getChildCount() == 0 ? 0 : Ui.dp(this, 10), 0, 0, 0));
    }
    static Bitmap thumb(File f, int max) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int s = 1; while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2;
        o.inJustDecodeBounds = false; o.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }
    private static RectF turned(RectF r) { return new RectF(1 - r.bottom, r.left, 1 - r.top, r.right); }

    /** Döndürme, kırpma ve görünümü asıl taramaya uygular. */
    private void rebuild(final Page p) {
        bg.execute(() -> {
            File n = p.raw;
            try {
                if (!p.plain()) {
                    Bitmap b = BitmapFactory.decodeFile(p.raw.getPath());
                    Matrix m = new Matrix(); m.postRotate(p.turn);
                    boolean side = p.turn % 180 != 0;
                    int w = side ? b.getHeight() : b.getWidth(), h = side ? b.getWidth() : b.getHeight();
                    if (p.turn == 90) m.postTranslate(w, 0); else if (p.turn == 180) m.postTranslate(w, h); else if (p.turn == 270) m.postTranslate(0, h);
                    int cw = Math.max(16, Math.round(p.crop.width() * w)), ch = Math.max(16, Math.round(p.crop.height() * h));
                    m.postTranslate(-p.crop.left * w, -p.crop.top * h);
                    Bitmap r = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888);
                    Paint q = new Paint(Paint.FILTER_BITMAP_FLAG);
                    if (p.filter > 0) {
                        ColorMatrix cm = new ColorMatrix(); if (p.filter == 2) cm.setSaturation(0);
                        float k = p.filter == 2 ? 2.2f : 1.45f, t = p.filter == 2 ? -170 : -62;
                        cm.postConcat(new ColorMatrix(new float[]{k, 0, 0, 0, t, 0, k, 0, 0, t, 0, 0, k, 0, t, 0, 0, 0, 1, 0}));
                        q.setColorFilter(new ColorMatrixColorFilter(cm));
                    }
                    new Canvas(r).drawBitmap(b, m, q);
                    b.recycle();
                    n = new File(Files.dir(this), p.raw.getName().replace(".jpg", "") + "_" + System.nanoTime() % 100000 + ".jpg");
                    try (OutputStream o = new FileOutputStream(n)) { r.compress(Bitmap.CompressFormat.JPEG, 92, o); }
                    r.recycle();
                }
            } catch (Throwable e) { Log2.err("Düzenleme", e); ui.post(() -> Ui.toast(this, "Düzenleme yapılamadı")); return; }
            final File f = n;
            ui.post(() -> { if (p.out != p.raw) p.out.delete(); p.out = f; if (!isDestroyed()) show(); });
        });
    }

    private void crop(final Page p) {
        // Kırpma her zaman kırpılmamış, döndürülmüş görüntü üzerinde yapılır
        Bitmap b = thumb(p.raw, 900);
        if (b == null) return;
        Matrix m = new Matrix(); m.postRotate(p.turn);
        final CropView v = new CropView(this, Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true), new RectF(p.crop));
        v.setMinimumHeight(Ui.dp(this, 420));
        new AlertDialog.Builder(this, R.style.Dialog).setTitle("Köşeleri sürükleyin").setView(v)
                .setPositiveButton("Kırp", (d, w) -> { p.crop = v.r; rebuild(p); })
                .setNeutralButton("Tümü", (d, w) -> { p.crop = new RectF(0, 0, 1, 1); rebuild(p); }).setNegativeButton("Vazgeç", null).show();
    }
    static final class CropView extends View {
        final RectF r; private final Bitmap b; private final RectF img = new RectF(); private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private int hx, hy; private float lx, ly;
        CropView(android.content.Context c, Bitmap b, RectF r) { super(c); this.b = b; this.r = r; setContentDescription("Kırpma alanı"); }
        @Override protected void onMeasure(int w, int h) { int x = MeasureSpec.getSize(w); setMeasuredDimension(x, Math.min(MeasureSpec.getSize(h) > 0 ? MeasureSpec.getSize(h) : 99999, Ui.dp(getContext(), 440))); }
        @Override protected void onDraw(Canvas c) {
            float pad = Ui.dp(getContext(), 22), s = Math.min((getWidth() - 2 * pad) / b.getWidth(), (getHeight() - 2 * pad) / b.getHeight());
            float w = b.getWidth() * s, h = b.getHeight() * s, x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
            img.set(x, y, x + w, y + h);
            p.setStyle(Paint.Style.FILL); p.setAlpha(255); c.drawBitmap(b, null, img, p);
            RectF q = new RectF(x + r.left * w, y + r.top * h, x + r.right * w, y + r.bottom * h);
            p.setColor(0x99000000);
            c.drawRect(x, y, x + w, q.top, p); c.drawRect(x, q.bottom, x + w, y + h, p); c.drawRect(x, q.top, q.left, q.bottom, p); c.drawRect(q.right, q.top, x + w, q.bottom, p);
            p.setColor(getContext().getColor(R.color.accent)); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(getContext(), 2)); c.drawRect(q, p);
            p.setStyle(Paint.Style.FILL);
            for (float cx : new float[]{q.left, q.right}) for (float cy : new float[]{q.top, q.bottom}) c.drawCircle(cx, cy, Ui.dp(getContext(), 10), p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = (e.getX() - img.left) / img.width(), y = (e.getY() - img.top) / img.height();
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                hx = Math.abs(x - r.left) < .13f ? -1 : Math.abs(x - r.right) < .13f ? 1 : 0; hy = Math.abs(y - r.top) < .13f ? -1 : Math.abs(y - r.bottom) < .13f ? 1 : 0;
                lx = x; ly = y;
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float dx = x - lx, dy = y - ly; lx = x; ly = y;
                if (hx == 0 && hy == 0) { dx = Math.max(-r.left, Math.min(1 - r.right, dx)); dy = Math.max(-r.top, Math.min(1 - r.bottom, dy)); r.offset(dx, dy); }
                if (hx < 0) r.left = Math.max(0, Math.min(r.right - .05f, r.left + dx)); if (hx > 0) r.right = Math.min(1, Math.max(r.left + .05f, r.right + dx));
                if (hy < 0) r.top = Math.max(0, Math.min(r.bottom - .05f, r.top + dy)); if (hy > 0) r.bottom = Math.min(1, Math.max(r.top + .05f, r.bottom + dy));
                invalidate();
            }
            return true;
        }
    }

    private boolean wantPdf;
    private void export(final boolean pdf, final boolean save) {
        if (save && Build.VERSION.SDK_INT < 29 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            wantPdf = pdf; requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3); return;
        }
        final List<Page> ps = new ArrayList<>(pages);
        bg.execute(() -> {
            try {
                final List<File> fs = new ArrayList<>();
                for (Page p : ps) fs.add(p.out);
                if (pdf) {
                    File f = new File(Files.dir(this), "Tarama_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".pdf");
                    int[] d = new int[fs.size()]; for (int i = 0; i < d.length; i++) d[i] = ps.get(i).dpi;
                    Files.pdf(fs, d, f); fs.clear(); fs.add(f);
                }
                if (save) for (File f : fs) Files.save(this, f);
                ui.post(() -> { if (isDestroyed()) return; if (save) Ui.toast(this, "İndirilenler/Yazicim klasörüne kaydedildi"); else Files.share(this, fs); });
            } catch (Exception e) { Log2.err("Kaydetme", e); ui.post(() -> Ui.toast(this, "Kaydedilemedi: " + e.getMessage())); }
        });
    }
    @Override public void onRequestPermissionsResult(int rq, String[] p, int[] r) { if (rq == 3 && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) export(wantPdf, true); }
    private void print() {
        ArrayList<Uri> u = new ArrayList<>();
        for (Page p : pages) u.add(Files.uri(p.out));
        startActivity(new Intent(this, PrintActivity.class).putExtra("tur", "belge").putParcelableArrayListExtra("uris", u));
    }
    @Override public void onBackPressed() {
        if (pages.isEmpty() && !busy) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this, R.style.Dialog).setTitle("Çıkılsın mı?").setMessage("Kaydetmediğiniz taramalar silinir.")
                .setPositiveButton("Çık", (d, w) -> { stop = true; finish(); }).setNegativeButton("Kal", null).show();
    }
    @Override protected void onDestroy() { stop = true; bg.shutdown(); super.onDestroy(); }
}
