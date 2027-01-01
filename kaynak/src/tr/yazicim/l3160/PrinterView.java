package tr.yazicim.l3160;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

/** Yazıcının canlı çizimi: haznelerdeki mürekkep, çıkan kâğıt, tarama ışığı, kablo ve ışık gerçek durumu gösterir. */
public class PrinterView extends View {
    private static final float W = 340, H = 204;
    private static final int[] INK = {R.color.k, R.color.c, R.color.m, R.color.y};
    private static final int MAX = 6;
    private java.util.List<Supply> ink = new java.util.ArrayList<>();
    private final float[] shown = new float[MAX], from = new float[MAX];
    private boolean linked = true, paper = true, scanning; private float print = -1, sweep; private int lamp = R.color.lamp_ok;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path path = new Path(); private final RectF r = new RectF();
    private ValueAnimator level, light;

    public PrinterView(Context c) { super(c); }

    void link(boolean on) { if (linked != on) { linked = on; invalidate(); } }
    void paper(boolean on) { if (paper != on) { paper = on; invalidate(); } }
    void lamp(int color) { if (lamp != color) { lamp = color; invalidate(); } }
    /** @param f 0-1 arası ilerleme; -1 baskı yok */
    void print(float f) { print = f; invalidate(); }
    private boolean wifi;
    /** Wi-Fi yazıcısında kablo yerine dalgalar çizilir. */
    void wifi(boolean on) { if (wifi != on) { wifi = on; invalidate(); } }
    void ink(java.util.List<Supply> v) {
        boolean same = v.size() == ink.size();
        for (int i = 0; same && i < v.size(); i++) same = v.get(i).same(ink.get(i));
        StringBuilder s = new StringBuilder("Yazıcı. ");
        for (Supply x : v) if (x.level >= 0) s.append(x.name).append(" yüzde ").append(x.level).append(". ");
        setContentDescription(s);
        if (same) return;
        ink = new java.util.ArrayList<>(v.subList(0, Math.min(MAX, v.size())));
        if (level != null) level.cancel();
        System.arraycopy(shown, 0, from, 0, MAX);
        level = ValueAnimator.ofFloat(0, 1).setDuration(900);
        level.setInterpolator(new DecelerateInterpolator(1.8f));
        level.addUpdateListener(a -> { float f = (float) a.getAnimatedValue(); for (int i = 0; i < MAX; i++) { float to = i < ink.size() ? Math.max(0, ink.get(i).level) : 0; shown[i] = from[i] + (to - from[i]) * f; } invalidate(); });
        level.start();
    }
    void scanning(boolean on) {
        if (scanning == on) return;
        scanning = on;
        if (light != null) light.cancel();
        light = null;
        if (on) {
            light = ValueAnimator.ofFloat(0, 1).setDuration(1900);
            light.setRepeatCount(ValueAnimator.INFINITE); light.setRepeatMode(ValueAnimator.REVERSE); light.setInterpolator(new LinearInterpolator());
            light.addUpdateListener(a -> { sweep = (float) a.getAnimatedValue(); invalidate(); });
            light.start();
        }
        invalidate();
    }
    @Override protected void onDetachedFromWindow() { if (level != null) level.end(); if (light != null) light.cancel(); super.onDetachedFromWindow(); }

    private int col(int id) { return getContext().getColor(id); }
    private void box(Canvas c, float l, float t, float rr, float b, float rad, int color) { p.setStyle(Paint.Style.FILL); p.setColor(color); r.set(l, t, rr, b); c.drawRoundRect(r, rad, rad, p); }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / W, getHeight() / H);
        c.save();
        c.translate((getWidth() - W * s) / 2, getHeight() - H * s);
        c.scale(s, s);
        int body = col(R.color.p_body), shade = col(R.color.p_shade), dark = col(R.color.p_dark);

        // Kablo: bağlıysa sağa uzanır, değilse fişi boşta durur
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(col(R.color.p_cable));
        path.reset(); path.moveTo(296, 150);
        if (linked && wifi) {
            p.setColor(col(R.color.on_stage2));
            for (int i = 1; i <= 2; i++) { r.set(262 - i * 11, 34 - i * 11, 262 + i * 11, 34 + i * 11); c.drawArc(r, 225, 90, false, p); }
            p.setStyle(Paint.Style.FILL); c.drawCircle(262, 33, 3.4f, p);
        } else if (linked) { path.cubicTo(326, 150, 312, 177, 344, 177); path.lineTo(W / 2 + getWidth() / s / 2 + 160, 177); c.drawPath(path, p); }
        else {
            path.cubicTo(320, 150, 318, 160, 318, 172); c.drawPath(path, p);
            box(c, 311, 171, 325, 187, 3, body); box(c, 314, 187, 322, 194, 1, shade);
        }

        // Arka besleyici ve kâğıtlar
        box(c, 88, 14, 232, 80, 6, shade);
        if (paper) { box(c, 97, 2, 221, 80, 2, col(R.color.p_sheet2)); box(c, 100, 5, 224, 80, 2, col(R.color.p_sheet)); }

        // Gövde, kapak
        box(c, 34, 170, 62, 178, 3, dark); box(c, 262, 170, 290, 178, 3, dark);
        box(c, 24, 74, 300, 173, 13, shade);
        box(c, 24, 74, 300, 167, 13, body);
        box(c, 32, 50, 292, 73, 8, body);
        box(c, 32, 64, 292, 73, 4, shade);
        box(c, 36, 73, 288, 77, 1, dark);
        if (scanning) {
            float x = 44 + sweep * 214;
            box(c, x - 16, 71, x + 38, 79, 4, col(R.color.scan_glow)); box(c, x, 72.5f, x + 22, 77.5f, 2, col(R.color.scan_light));
        }

        // Kumanda paneli
        box(c, 40, 88, 84, 108, 4, dark);
        box(c, 46, 94, 66, 97, 1.5f, col(R.color.p_lcd)); box(c, 46, 100, 58, 103, 1.5f, col(R.color.p_lcd));
        p.setColor(col(linked ? lamp : R.color.p_shade)); c.drawCircle(97, 98, 4, p);
        p.setColor(shade); c.drawCircle(113, 98, 5.5f, p); c.drawCircle(130, 98, 5.5f, p); c.drawCircle(147, 98, 5.5f, p);

        // Kâğıt çıkışı
        box(c, 38, 122, 164, 134, 4, dark);
        if (print >= 0) {
            float h = 6 + 68 * Math.min(1, print), b = 130 + h, k = h / 74 * 5;
            path.reset(); path.moveTo(46, 130); path.lineTo(156, 130); path.lineTo(156 + k, b); path.lineTo(46 - k, b); path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(col(R.color.p_sheet)); c.drawPath(path, p);
            c.save(); c.clipPath(path); c.translate(0, b - 204);
            box(c, 56, 188, 104, 194, 1, col(R.color.k));
            for (int i = 0; i < 3; i++) box(c, 56, 181 - i * 7, 146 - i * 9, 183.5f - i * 7, 1, col(R.color.p_line));
            for (int i = 0; i < 3; i++) box(c, 56 + i * 31, 142, 82 + i * 31, 160, 1, col(INK[i + 1]));
            c.restore();
            box(c, 38, 122, 164, 130, 3, dark);
        }

        // Mürekkep hazneleri
        box(c, 178, 86, 288, 160, 8, dark);
        int n = ink.isEmpty() ? 4 : ink.size(); float tw = (96.2f - (n - 1) * 2.8f) / n;
        for (int i = 0; i < n; i++) {
            float x = 184.9f + i * (tw + 2.8f), t = 93, b = 153;
            box(c, x, t, x + tw, b, 4, col(R.color.p_glass));
            if (shown[i] > 0 && i < ink.size()) {
                float y = b - (b - t) * Math.max(4, shown[i]) / 100f;
                c.save(); path.reset(); r.set(x, t, x + tw, b); path.addRoundRect(r, 4, 4, Path.Direction.CW); c.clipPath(path);
                int[] q = ink.get(i).colors;
                for (int k = 0; k < q.length; k++) { p.setColor(q[k]); c.drawRect(x + tw * k / q.length, y, x + tw * (k + 1) / q.length, b, p); }
                p.setColor(0x38FFFFFF); c.drawRect(x, y, x + tw, y + 2.2f, p);
                c.restore();
            }
            box(c, x + 3, t + 5, x + 5.5f, b - 5, 1.2f, 0x30FFFFFF);
        }
        c.restore();
    }

    /** Yazıcıyı renkli zeminde gösteren kutu. */
    static PrinterView stage(android.widget.LinearLayout to, int heightDp, float radiusDp) {
        Context c = to.getContext();
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        f.setBackground(Ui.shape(c.getColor(R.color.stage), Ui.dp(c, radiusDp)));
        if (radiusDp > 0) f.setClipToOutline(true);
        int d = Ui.dp(c, 16); f.setPadding(0, d, 0, d); f.setClipChildren(false);
        PrinterView v = new PrinterView(c);
        f.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        to.addView(f, new android.widget.LinearLayout.LayoutParams(-1, Ui.dp(c, heightDp)));
        return v;
    }
}
