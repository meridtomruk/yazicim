package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Ortak arayüz parçaları. */
final class Ui {
    interface Pick { void at(int i); }
    interface Flag { void set(boolean b); }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static boolean wide(Context c) { return c.getResources().getConfiguration().screenWidthDp >= 720; }

    static GradientDrawable shape(int color, float radius) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radius); return g; }
    static Drawable touch(Context c, Drawable d, float r) { return new RippleDrawable(ColorStateList.valueOf(c.getColor(R.color.press)), d, shape(Color.WHITE, r)); }

    static TextView text(Context c, String s, float sp, int color, boolean strong) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(c.getColor(color));
        if (strong) t.setTypeface(c.getResources().getFont(R.font.baslik));
        t.setLineSpacing(0, 1.12f);
        return t;
    }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(int w, int h, float weight, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight); p.setMargins(l, t, r, b); return p; }
    static LinearLayout.LayoutParams fill(Context c, float top) { return lp(-1, -2, 0, 0, dp(c, top), 0, 0); }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(shape(c.getColor(R.color.card), dp(c, 20)));
        int p = dp(c, 18); l.setPadding(p, p, p, p);
        return l;
    }
    static ImageView icon(Context c, int res, int color, int size) {
        ImageView i = new ImageView(c); i.setImageResource(res);
        if (color != 0) i.setImageTintList(ColorStateList.valueOf(c.getColor(color)));
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return i;
    }

    /** Başlıklı, kaydırılabilir sayfa. Dönen düzene içerik eklenir; bar alt çubuktur (null olabilir). */
    static LinearLayout page(final Activity a, String title, View bar) {
        LinearLayout root = col(a);
        root.setBackgroundColor(a.getColor(R.color.bg));
        LinearLayout head = row(a);
        head.setPadding(dp(a, 8), dp(a, 8), dp(a, 20), dp(a, 4));
        FrameLayout back = new FrameLayout(a);
        ImageView i = icon(a, R.drawable.ic_back, R.color.ink, 24);
        back.addView(i, new FrameLayout.LayoutParams(dp(a, 24), dp(a, 24), Gravity.CENTER));
        back.setBackground(touch(a, null, dp(a, 24)));
        back.setContentDescription("Geri");
        back.setOnClickListener(v -> a.onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)));
        TextView t = text(a, title, 25, R.color.ink, true);
        head.addView(t, lp(0, -2, 1, dp(a, 4), 0, 0, 0));
        root.addView(head);
        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(true); sv.setClipToPadding(false);
        LinearLayout in = col(a);
        int side = Math.max(dp(a, 16), (a.getResources().getDisplayMetrics().widthPixels - dp(a, wide(a) ? 1040 : 640)) / 2);
        in.setPadding(side, dp(a, 8), side, dp(a, 28));
        sv.addView(in);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        if (bar != null) {
            FrameLayout f = new FrameLayout(a);
            f.setBackgroundColor(a.getColor(R.color.card));
            f.setPadding(side, dp(a, 12), side, dp(a, 12));
            f.addView(bar);
            root.addView(f);
        }
        a.setContentView(root);
        return in;
    }

    static TextView button(Context c, String s, boolean primary) {
        TextView t = text(c, s, 16, primary ? R.color.on_accent : R.color.accent, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 54));
        t.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 8));
        t.setBackground(touch(c, shape(c.getColor(primary ? R.color.accent : R.color.accent_soft), dp(c, 16)), dp(c, 16)));
        return t;
    }
    static void enable(View v, boolean on) { v.setEnabled(on); v.setAlpha(on ? 1f : .45f); }

    static TextView label(Context c, String s) { TextView t = text(c, s, 14, R.color.muted, false); return t; }

    /** Tek seçimli düğmeler; sığmazsa alt satıra geçer. */
    static Flow chips(final Context c, final String[] names, int sel, final Pick p) {
        final Flow f = new Flow(c);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView t = text(c, names[i], 15, R.color.ink, false);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(c, 42)); t.setPadding(dp(c, 16), dp(c, 6), dp(c, 16), dp(c, 6));
            t.setOnClickListener(v -> { mark(f, k); p.at(k); });
            f.addView(t);
        }
        mark(f, sel);
        return f;
    }
    static void mark(Flow f, int sel) {
        Context c = f.getContext();
        for (int i = 0; i < f.getChildCount(); i++) {
            TextView t = (TextView) f.getChildAt(i);
            boolean on = i == sel;
            t.setSelected(on);
            t.setTextColor(c.getColor(on ? R.color.on_accent : R.color.ink));
            t.setBackground(touch(c, shape(c.getColor(on ? R.color.accent : R.color.field), dp(c, 13)), dp(c, 13)));
        }
    }
    static void group(LinearLayout to, String title, View v) {
        Context c = to.getContext();
        to.addView(label(c, title), fill(c, to.getChildCount() == 0 ? 0 : 18));
        to.addView(v, fill(c, 8));
    }
    static LinearLayout toggle(final Context c, String title, String sub, boolean on, final Flag f) {
        LinearLayout r = row(c);
        LinearLayout t = col(c);
        t.addView(text(c, title, 16, R.color.ink, false));
        if (sub != null) t.addView(text(c, sub, 13, R.color.muted, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        final Switch s = new Switch(c);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{c.getColor(R.color.accent), c.getColor(R.color.thumb)}));
        s.setTrackTintList(new ColorStateList(st, new int[]{c.getColor(R.color.accent), c.getColor(R.color.muted)}));
        s.setOnCheckedChangeListener((b, v) -> f.set(v));
        r.addView(s);
        r.setMinimumHeight(dp(c, 48));
        r.setOnClickListener(v -> s.toggle());
        return r;
    }
    static LinearLayout stepper(final Context c, String title, final int min, final int max, final int[] val, final Runnable changed) {
        LinearLayout r = row(c);
        r.addView(text(c, title, 16, R.color.ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        final TextView n = text(c, "" + val[0], 18, R.color.ink, true);
        n.setGravity(Gravity.CENTER);
        for (final int d : new int[]{-1, 1}) {
            TextView b = text(c, d < 0 ? "−" : "+", 22, R.color.accent, true);
            b.setGravity(Gravity.CENTER);
            b.setContentDescription(d < 0 ? "Azalt" : "Artır");
            b.setBackground(touch(c, shape(c.getColor(R.color.field), dp(c, 13)), dp(c, 13)));
            b.setOnClickListener(v -> { val[0] = Math.max(min, Math.min(max, val[0] + d)); n.setText("" + val[0]); changed.run(); });
            if (d > 0) r.addView(n, new LinearLayout.LayoutParams(dp(c, 52), -2));
            r.addView(b, new LinearLayout.LayoutParams(dp(c, 46), dp(c, 46)));
        }
        return r;
    }
    static LinearLayout slider(final Context c, String title, int v, final Pick p) {
        LinearLayout l = col(c), r = row(c);
        final TextView n = text(c, sign(v), 14, R.color.ink, true);
        r.addView(text(c, title, 15, R.color.ink, false), new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(n); l.addView(r);
        SeekBar s = new SeekBar(c);
        s.setMax(20); s.setProgress(v / 5 + 10);
        s.setProgressTintList(ColorStateList.valueOf(c.getColor(R.color.accent))); s.setThumbTintList(ColorStateList.valueOf(c.getColor(R.color.accent)));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int x, boolean u) { n.setText(sign((x - 10) * 5)); p.at((x - 10) * 5); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        s.setMinimumHeight(dp(c, 40));
        l.addView(s, new LinearLayout.LayoutParams(-1, dp(c, 40)));
        return l;
    }
    private static String sign(int v) { return v > 0 ? "+" + v : "" + v; }

    /** Değeri sağda gösteren, dokununca liste açan satır. */
    static LinearLayout select(final Context c, final String title, final String[] names, final int[] sel, final Runnable changed) {
        LinearLayout r = row(c);
        r.setBackground(touch(c, shape(c.getColor(R.color.field), dp(c, 13)), dp(c, 13)));
        r.setPadding(dp(c, 16), 0, dp(c, 12), 0); r.setMinimumHeight(dp(c, 50));
        final TextView t = text(c, names[sel[0]], 16, R.color.ink, true);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(icon(c, R.drawable.ic_down, R.color.muted, 22));
        r.setOnClickListener(v -> new AlertDialog.Builder(c, R.style.Dialog).setTitle(title)
                .setSingleChoiceItems(names, sel[0], (d, w) -> { sel[0] = w; t.setText(names[w]); d.dismiss(); changed.run(); })
                .setNegativeButton("Kapat", null).show());
        return r;
    }
    static LinearLayout item(Context c, int ic, String title, String sub, Runnable go) {
        LinearLayout r = row(c);
        int p = dp(c, 14);
        r.setPadding(p, p, p, p);
        r.setBackground(touch(c, shape(c.getColor(R.color.card), dp(c, 18)), dp(c, 18)));
        r.addView(icon(c, ic, R.color.accent, 26));
        LinearLayout t = col(c);
        t.addView(text(c, title, 16, R.color.ink, true));
        if (sub != null) { TextView s = text(c, sub, 13.5f, R.color.muted, false); t.addView(s, fill(c, 2)); }
        r.addView(t, lp(0, -2, 1, dp(c, 14), 0, dp(c, 8), 0));
        r.addView(icon(c, R.drawable.ic_next, R.color.muted, 20));
        r.setOnClickListener(v -> go.run());
        return r;
    }
    /** Satırları tek kartta, ince çizgilerle toplar. */
    static LinearLayout list(Context c, View... rows) {
        LinearLayout l = col(c);
        l.setBackground(shape(c.getColor(R.color.card), dp(c, 20))); l.setClipToOutline(true);
        for (int i = 0; i < rows.length; i++) {
            if (i > 0) { View d = new View(c); d.setBackgroundColor(c.getColor(R.color.bg)); l.addView(d, lp(-1, dp(c, 1.5f), 0, dp(c, 56), 0, 0, 0)); }
            l.addView(rows[i]);
        }
        return l;
    }
    /** Yazıcı yoksa seçme ekranını önerir. */
    static boolean noPrinter(final Activity a) {
        if (Target.current(a) != null) return false;
        new AlertDialog.Builder(a, R.style.Dialog).setTitle("Yazıcı bağlı değil").setMessage("Yazıcıyı açıp USB kablosunu takın ya da Wi-Fi'daki bir yazıcıyı seçin.")
                .setPositiveButton("Yazıcı seç", (d, w) -> a.startActivity(new android.content.Intent(a, AddPrinterActivity.class))).setNegativeButton("Kapat", null).show();
        return true;
    }
    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); }
    static void alert(Activity a, String title, String msg) { if (!a.isFinishing() && !a.isDestroyed()) new AlertDialog.Builder(a, R.style.Dialog).setTitle(title).setMessage(msg).setPositiveButton("Tamam", null).show(); }

    /** Baskının ilerlemesini gösteren pencere: kâğıt, baskı ilerledikçe yazıcıdan çıkar. */
    static void job(final Activity a, final Jobs.Job j, final Runnable done) {
        LinearLayout l = col(a);
        final PrinterView pv = PrinterView.stage(l, 196, 0);
        pv.ink(Printer.inks(a)); pv.wifi(Target.current(a) instanceof Target.Net); pv.print(0);
        LinearLayout in = col(a);
        int p = dp(a, 22); in.setPadding(p, dp(a, 18), p, dp(a, 18));
        LinearLayout h = row(a);
        h.addView(text(a, j.title, 21, R.color.ink, true), new LinearLayout.LayoutParams(0, -2, 1));
        final TextView pc = text(a, "%0", 21, R.color.accent, true);
        h.addView(pc);
        final TextView m = text(a, j.message, 15, R.color.muted, false);
        final TextView n = text(a, "", 15, R.color.warn, true);
        n.setVisibility(View.GONE);
        in.addView(h); in.addView(m, fill(a, 4)); in.addView(n, fill(a, 6));
        TextView stop = button(a, "İptal et", false), hide = button(a, "Arka planda sürdür", true);
        LinearLayout bs = row(a);
        stop.setPadding(dp(a, 8), 0, dp(a, 8), 0); hide.setPadding(dp(a, 8), 0, dp(a, 8), 0);
        bs.addView(stop, lp(0, -2, 2, 0, 0, dp(a, 10), 0)); bs.addView(hide, lp(0, -2, 3, 0, 0, 0, 0));
        in.addView(bs, fill(a, 18));
        l.addView(in);
        l.setBackground(shape(a.getColor(R.color.card), dp(a, 26))); l.setClipToOutline(true);
        final android.app.Dialog d = new android.app.Dialog(a, R.style.Dialog);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.setContentView(l); d.setCancelable(false);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        final Jobs.Listener[] ls = new Jobs.Listener[1];
        ls[0] = x -> {
            if (x != j) return;
            if (a.isFinishing() || a.isDestroyed()) { Jobs.unlisten(ls[0]); return; }
            m.setText(j.message); pc.setText("%" + Math.round(j.progress * 100));
            // Çok sayfalı işte her sayfa baştan çıkar
            int pages = Math.max(1, j.sheets.size() * j.opt.copies);
            float f = j.progress * pages; pv.print(j.progress >= 1 ? 1 : f - (float) Math.floor(f));
            pv.paper(j.blocked == null || !j.blocked.contains("Kâğıt bitti")); pv.lamp(j.blocked == null ? R.color.lamp_ok : R.color.lamp_warn);
            n.setVisibility(j.blocked == null ? View.GONE : View.VISIBLE);
            n.setText(j.blocked == null ? "" : j.blocked + ". Giderince baskı sürer.");
            if (j.finished()) {
                Jobs.unlisten(ls[0]);
                if (d.isShowing()) d.dismiss();
                if (j.state == Jobs.DONE) { if (done != null) done.run(); else toast(a, "Yazıcıya gönderildi"); }
                else if (j.state == Jobs.FAIL) alert(a, "Yazdırılamadı", j.message);
                else toast(a, "Baskı iptal edildi");
            }
        };
        hide.setOnClickListener(v -> d.dismiss());
        stop.setOnClickListener(v -> { j.cancel(); stop.setText("Durduruluyor"); enable(stop, false); });
        Jobs.listen(ls[0]);
        d.show();
        d.getWindow().setLayout(Math.min(dp(a, 420), a.getResources().getDisplayMetrics().widthPixels - dp(a, 32)), -2);
        ls[0].changed(j);
    }

    /** Satıra sığmayan öğeleri alta geçiren düzen. */
    static final class Flow extends ViewGroup {
        private final int gap;
        Flow(Context c) { super(c); gap = dp(c, 8); }
        private int run(int w, boolean place) {
            int x = 0, y = 0, rh = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                if (!place) v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
                if (x > 0 && x + cw > w) { x = 0; y += rh + gap; rh = 0; }
                if (place) v.layout(x, y, x + cw, y + ch);
                x += cw + gap; rh = Math.max(rh, ch);
            }
            return y + rh;
        }
        @Override protected void onMeasure(int ws, int hs) { int w = MeasureSpec.getSize(ws); setMeasuredDimension(w, run(w, false)); }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { run(r - l, true); }
    }
}
