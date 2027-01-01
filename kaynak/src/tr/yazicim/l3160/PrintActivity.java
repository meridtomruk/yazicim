package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Önizleme ve baskı seçenekleri. */
public class PrintActivity extends Activity {
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String key = "belge";
    private Loader doc; private Source src; private Opt o;
    private int at; private boolean[] sel; private boolean twoSide, more; private int seq;
    private List<int[]> sheets = new ArrayList<>();
    private ImageView view; private TextView pos, info, go; private LinearLayout opts;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        ArrayList<Uri> u = new ArrayList<>();
        if (i.hasExtra("uris")) u = i.getParcelableArrayListExtra("uris");
        else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) { ArrayList<Uri> x = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (x != null) u = x; }
        else if (Intent.ACTION_SEND.equals(i.getAction())) { Uri x = i.getParcelableExtra(Intent.EXTRA_STREAM); if (x != null) u.add(x); }
        else if (i.getData() != null) u.add(i.getData());
        String t = i.getStringExtra("tur");
        key = t != null ? t : i.getType() != null && i.getType().startsWith("image/") ? "foto" : "belge";
        o = Opt.load(this, key);
        layout();
        if (u.isEmpty()) { Ui.toast(this, "Yazdırılacak dosya yok"); finish(); return; }
        final ArrayList<Uri> uris = u;
        bg.execute(() -> {
            try {
                final Loader l = Loader.load(this, uris); final Source s = l.open(this);
                ui.post(() -> { if (isDestroyed()) { s.close(); return; } doc = l; src = s; sel = new boolean[s.count()]; java.util.Arrays.fill(sel, true); options(); refresh(); });
            } catch (Throwable e) {
                Log2.err("Belge", e);
                ui.post(() -> { Ui.toast(this, e.getMessage() == null ? "Dosya açılamadı" : e.getMessage()); finish(); });
            }
        });
    }

    private void layout() {
        LinearLayout bar = Ui.row(this);
        info = Ui.text(this, "Açılıyor", 13.5f, R.color.muted, false);
        info.setMaxLines(2);
        go = Ui.button(this, "Yazdır", true);
        go.setOnClickListener(v -> print());
        Ui.enable(go, false);
        bar.addView(info, Ui.lp(0, -2, 1, 0, 0, Ui.dp(this, 14), 0));
        bar.addView(go, new LinearLayout.LayoutParams(Ui.dp(this, 140), -2));
        LinearLayout p = Ui.page(this, key.equals("foto") ? "Fotoğraf yazdır" : "Belge yazdır", bar);

        LinearLayout prev = Ui.col(this);
        prev.setGravity(Gravity.CENTER_HORIZONTAL);
        view = new ImageView(this);
        view.setAdjustViewBounds(true); view.setElevation(Ui.dp(this, 4)); view.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS); view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout fr = new FrameLayout(this);
        fr.setClipToPadding(false); int m = Ui.dp(this, 10); fr.setPadding(m, m, m, m);
        fr.addView(view, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        boolean wide = Ui.wide(this);
        prev.addView(fr, new LinearLayout.LayoutParams(-1, Ui.dp(this, wide ? 520 : 300)));
        LinearLayout nav = Ui.row(this); nav.setGravity(Gravity.CENTER);
        TextView a = arrow("‹", "Önceki sayfa", -1), z = arrow("›", "Sonraki sayfa", 1);
        pos = Ui.text(this, "", 14.5f, R.color.muted, false); pos.setGravity(Gravity.CENTER);
        nav.addView(a, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 48)));
        nav.addView(pos, new LinearLayout.LayoutParams(Ui.dp(this, 130), -2));
        nav.addView(z, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 48)));
        prev.addView(nav, Ui.fill(this, 4));
        opts = Ui.col(this);
        if (wide) {
            LinearLayout r = Ui.row(this); r.setGravity(Gravity.TOP);
            r.addView(prev, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(opts, Ui.lp(0, -2, 1, Ui.dp(this, 24), 0, 0, 0));
            p.addView(r);
        } else { p.addView(prev); p.addView(opts, Ui.fill(this, 8)); }
    }
    private TextView arrow(String s, String d, final int step) {
        TextView t = Ui.text(this, s, 28, R.color.accent, true);
        t.setGravity(Gravity.CENTER); t.setContentDescription(d);
        t.setBackground(Ui.touch(this, null, Ui.dp(this, 14)));
        t.setOnClickListener(v -> { int n = at + step; if (n >= 0 && n < sheets.size()) { at = n; refresh(); } });
        return t;
    }

    private void options() {
        opts.removeAllViews();
        final Target t = Target.current(this); final Caps caps = Caps.of(this, t);
        o.fit(caps);
        final Paper[] papers = Paper.list(caps); final Media[] medias = Media.list(caps);
        LinearLayout c = Ui.card(this);
        String[] pn = new String[papers.length]; int pi = 0;
        for (int i = 0; i < pn.length; i++) { pn[i] = papers[i].label; if (papers[i] == o.paper) pi = i; }
        final int[] ps = {pi};
        Ui.group(c, "Kâğıt boyutu", Ui.select(this, "Kâğıt boyutu", pn, ps, () -> {
            o.paper = papers[ps[0]];
            if (o.paper.envelope()) { o.media = Media.byId("ENV"); o.quality = 1; }
            else if (o.media.id.equals("ENV")) o.media = Media.byId("PLAIN");
            options(); refresh();
        }));
        String[] mn = new String[medias.length]; int mi = 0;
        for (int i = 0; i < mn.length; i++) { mn[i] = medias[i].label; if (medias[i] == o.media) mi = i; }
        final int[] ms = {mi};
        Ui.group(c, "Kâğıt türü", Ui.select(this, "Kâğıt türü", mn, ms, () -> { o.media = medias[ms[0]]; o.quality = o.media.clampQuality(o.quality); options(); refresh(); }));
        int qi = 0;
        for (int i = 0; i < o.media.quality.length; i++) if (o.media.quality[i] == o.quality) qi = i;
        Ui.group(c, "Kalite", Ui.chips(this, o.media.qualityLabel, qi, i -> { o.quality = o.media.quality[i]; refresh(); }));
        if (caps.color) Ui.group(c, "Renk", Ui.chips(this, new String[]{"Renkli", "Siyah beyaz"}, o.color ? 0 : 1, i -> { o.color = i == 0; refresh(); }));
        final int[] cp = {o.copies};
        c.addView(Ui.stepper(this, "Kopya sayısı", 1, 99, cp, () -> { o.copies = cp[0]; refresh(); }), Ui.fill(this, 18));
        if (o.borderlessFits())
            c.addView(Ui.toggle(this, "Kenarsız", "Kâğıdın kenarlarına kadar basar", o.borderless, v -> { o.borderless = v; refresh(); }), Ui.fill(this, 10));
        opts.addView(c);

        LinearLayout d = Ui.card(this);
        String[] sc = doc.pdf ? new String[]{"Sığdır", "Doldur", "Gerçek boyut"} : new String[]{"Sığdır", "Doldur"};
        if (!doc.pdf && o.scale == Opt.ACTUAL) o.scale = Opt.FIT;
        Ui.group(d, "Yerleşim", Ui.chips(this, sc, o.scale, i -> { o.scale = i; refresh(); }));
        if (src.count() > 1) {
            Ui.group(d, "Her yaprağa", Ui.chips(this, new String[]{"1 sayfa", "2 sayfa", "4 sayfa"}, o.perSheet == 1 ? 0 : o.perSheet == 2 ? 1 : 2, i -> { o.perSheet = i == 0 ? 1 : i * 2; at = 0; refresh(); }));
            LinearLayout r = Ui.item(this, R.drawable.ic_doc, "Sayfalar", range(), this::askRange);
            r.setBackground(Ui.touch(this, Ui.shape(getColor(R.color.field), Ui.dp(this, 13)), Ui.dp(this, 13)));
            d.addView(r, Ui.fill(this, 16));
            d.addView(Ui.toggle(this, "Arkalı önlü", "Önce ön yüzler basılır, sonra kâğıtları çevirirsiniz", twoSide, v -> { twoSide = v; refresh(); }), Ui.fill(this, 10));
            d.addView(Ui.toggle(this, "Son sayfadan başla", "Çıkan kâğıtlar sıralı durur", o.reverse, v -> { o.reverse = v; refresh(); }), Ui.fill(this, 6));
        }
        opts.addView(d, Ui.fill(this, 12));

        LinearLayout e = Ui.card(this);
        if (!more) {
            TextView rt = Ui.text(this, "Renk ayarları", 16, R.color.accent, true);
            e.setOnClickListener(v -> { more = true; options(); });
            e.addView(rt);
        } else {
            e.addView(Ui.slider(this, "Parlaklık", o.brightness, v -> o.brightness = v));
            e.addView(Ui.slider(this, "Karşıtlık", o.contrast, v -> o.contrast = v), Ui.fill(this, 8));
            e.addView(Ui.slider(this, "Doygunluk", o.saturation, v -> o.saturation = v), Ui.fill(this, 8));
            e.addView(Ui.text(this, "Bu ayarlar baskıda uygulanır, önizlemede görünmez.", 13, R.color.muted, false), Ui.fill(this, 6));
        }
        opts.addView(e, Ui.fill(this, 12));
    }

    /** Yazıcı bu ekran açıkken değişmiş olabilir. */
    @Override protected void onStart() { super.onStart(); if (src != null) { options(); refresh(); } }

    private String range() {
        StringBuilder s = new StringBuilder(); int n = 0;
        for (int i = 0; i < sel.length; i++) if (sel[i]) {
            int k = i; while (k + 1 < sel.length && sel[k + 1]) k++;
            s.append(s.length() > 0 ? ", " : "").append(i + 1).append(k > i ? "-" + (k + 1) : ""); n += k - i + 1; i = k;
        }
        return n == sel.length ? "Tümü (" + n + ")" : s.toString();
    }
    static boolean[] parse(String s, int n) {
        boolean[] r = new boolean[n]; boolean any = false;
        for (String p : s.split("[,; ]+")) {
            if (p.isEmpty()) continue;
            String[] a = p.split("-", -1);
            if (a.length > 2) return null;
            try {
                int f = a[0].isEmpty() ? 1 : Integer.parseInt(a[0]), l = a.length == 1 ? f : a[1].isEmpty() ? n : Integer.parseInt(a[1]);
                for (int i = Math.max(1, f); i <= Math.min(n, l); i++) { r[i - 1] = true; any = true; }
            } catch (NumberFormatException e) { return null; }
        }
        return any ? r : null;
    }
    private void askRange() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setHint("Örnek: 1-3, 5, 8"); e.setTextColor(getColor(R.color.ink)); e.setHintTextColor(getColor(R.color.muted));
        FrameLayout f = new FrameLayout(this); f.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), 0); f.addView(e);
        new AlertDialog.Builder(this, R.style.Dialog).setTitle("Hangi sayfalar? (1-" + src.count() + ")").setView(f)
                .setPositiveButton("Tamam", (d, w) -> { boolean[] r = parse(e.getText().toString(), src.count()); if (r == null) Ui.toast(this, "Sayfa aralığı anlaşılamadı"); else { sel = r; at = 0; options(); refresh(); } })
                .setNeutralButton("Tümü", (d, w) -> { java.util.Arrays.fill(sel, true); at = 0; options(); refresh(); })
                .setNegativeButton("Vazgeç", null).show();
    }

    private void refresh() {
        if (src == null) return;
        sheets = Compose.sheets(o, src.count(), sel);
        at = Math.max(0, Math.min(at, sheets.size() - 1));
        pos.setText(sheets.size() > 1 ? (at + 1) + " / " + sheets.size() : "");
        ((View) pos.getParent()).setVisibility(sheets.size() > 1 ? View.VISIBLE : View.GONE);
        int total = sheets.size() * o.copies;
        info.setText(o.summary() + "\n" + (twoSide ? (sheets.size() + 1) / 2 * o.copies : total) + " yaprak");
        Ui.enable(go, true);
        final Opt c = o.clone(); final int[] sh = sheets.get(at); final int id = ++seq;
        bg.execute(() -> {
            if (id != seq || src == null) return;
            try { final Bitmap b = Compose.preview(src, c, sh, Ui.wide(this) ? 1100 : 800); ui.post(() -> { if (id == seq) view.setImageBitmap(b); }); }
            catch (Throwable e) { Log2.err("Önizleme", e); }
        });
    }

    private void print() {
        if (Caps.of(this, Target.current(this)).color) o.save(this, key); else { Opt k = o.clone(); k.color = Opt.load(this, key).color; k.save(this, key); }
        if (Ui.noPrinter(this)) return;
        String name = key.equals("foto") ? "Fotoğraf" : "Belge";
        if (!twoSide || src.count() == 1) { start(o.clone(), name, null); return; }
        Opt a = o.clone(); a.sides = Opt.ODD; a.reverse = false;
        final Opt b = o.clone(); b.sides = Opt.EVEN; b.reverse = false;
        if (o.copies > 1) { Ui.alert(this, "Arkalı önlü baskı", "Arkalı önlü baskıda kopya sayısı 1 olmalı."); return; }
        start(a, name + " (ön yüzler)", () -> {
            if (Compose.sheets(b, src.count(), sel).isEmpty()) return;
            new AlertDialog.Builder(this, R.style.Dialog).setTitle("Kâğıtları çevirin").setCancelable(false)
                    .setMessage("Yazıcı durunca kâğıtları sıralarını bozmadan alın. Yazılı yüz arkaya baksın, yazının üst kenarı aşağıda olsun; arka besleyiciye böyle yerleştirin.")
                    .setPositiveButton("Arka yüzleri yazdır", (d, w) -> start(b, name + " (arka yüzler)", null)).setNegativeButton("Bitir", null).show();
        });
    }
    private void start(final Opt opt, final String name, final Runnable done) {
        try {
            Source s = doc.open(this);
            Jobs.Job j = new Jobs.Job(name, s, opt, Compose.sheets(opt, s.count(), sel));
            Jobs.submit(this, j);
            Ui.job(this, j, done);
        } catch (Exception e) { Ui.alert(this, "Yazdırılamadı", String.valueOf(e.getMessage())); }
    }
    @Override protected void onDestroy() { seq++; bg.execute(() -> { if (src != null) src.close(); src = null; }); bg.shutdown(); super.onDestroy(); }
}
