package tr.yazicim.l3160;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Ana ekran: yazıcının durumu ve dört ana iş. */
public class MainActivity extends Activity implements Jobs.Listener {
    private static final ExecutorService BG = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView state, detail, action; private PrinterView printer; private LinearLayout inkBox; private TextView noInk;
    private LinearLayout news; private Status now; private Finder finder; private boolean shown, asked, polling;
    private final Runnable tick = new Runnable() { @Override public void run() { poll(); ui.postDelayed(this, now == null || now.state == Status.State.UNKNOWN ? 5000 : 15000); } };
    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { asked = asked && Usb.find(MainActivity.this) != null; ui.postDelayed(() -> poll(), 300); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !Opt.prefs(this).getBoolean("bildirim", false)) {
            Opt.prefs(this).edit().putBoolean("bildirim", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        if (!Jobs.busy()) for (File f : listOf(Loader.dir(this))) f.delete();
    }
    private static File[] listOf(File d) { File[] f = d.listFiles(); return f == null ? new File[0] : f; }

    private void build() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(getColor(R.color.bg)); sv.setFillViewport(true);
        LinearLayout all = Ui.col(this);
        sv.addView(all);
        boolean wide = Ui.wide(this);
        int full = getResources().getDisplayMetrics().widthPixels;
        int side = Math.max(Ui.dp(this, 16), (full - Ui.dp(this, 860)) / 2);

        // Sahne: yazıcının kendisi durumu anlatır
        LinearLayout stage = wide ? Ui.row(this) : Ui.col(this);
        stage.setBackgroundColor(getColor(R.color.stage)); stage.setClipChildren(false); stage.setClipToPadding(false);
        int in = side + Ui.dp(this, 6);
        stage.setPadding(in, Ui.dp(this, 20), wide ? 0 : in, 0);
        LinearLayout words = Ui.col(this);
        detail = Ui.text(this, "", 15, R.color.on_stage2, false);
        state = Ui.text(this, "Bakılıyor", 36, R.color.on_stage, true);
        state.setLineSpacing(0, 1f);
        words.addView(state);
        // Yazıcının adı: dokununca yazıcı seçme açılır
        LinearLayout who = Ui.row(this);
        who.setMinimumHeight(Ui.dp(this, 40)); who.setBackground(Ui.touch(this, null, Ui.dp(this, 10)));
        who.addView(detail); who.addView(Ui.icon(this, R.drawable.ic_down, R.color.on_stage2, 20), Ui.lp(Ui.dp(this, 20), Ui.dp(this, 20), 0, Ui.dp(this, 4), 0, 0, 0));
        who.setContentDescription("Yazıcı seç"); who.setOnClickListener(v -> choose());
        words.addView(who, Ui.lp(-2, -2, 0, 0, 0, 0, 0));
        action = Ui.button(this, "İzin ver", true);
        action.setTextColor(getColor(R.color.stage_btn_text));
        action.setBackground(Ui.touch(this, Ui.shape(getColor(R.color.stage_btn), Ui.dp(this, 16)), Ui.dp(this, 16)));
        action.setVisibility(View.GONE);
        words.addView(action, Ui.lp(-2, -2, 0, 0, Ui.dp(this, 16), 0, 0));
        printer = new PrinterView(this);
        LinearLayout legend = Ui.row(this);
        legend.setGravity(Gravity.TOP);
        inkBox = legend;
        noInk = Ui.text(this, "Yazıcı mürekkep düzeyini bildirmedi.", 13.5f, R.color.on_stage2, false);
        if (wide) {
            words.addView(legend, Ui.fill(this, 26)); words.addView(noInk, Ui.fill(this, 20));
            stage.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            stage.addView(printer, Ui.lp(0, Ui.dp(this, 250), 1, 0, 0, side, Ui.dp(this, 14)));
        } else {
            stage.addView(words);
            stage.addView(printer, Ui.lp(-1, Math.min(Ui.dp(this, 216), full * 204 / 340), 0, 0, Ui.dp(this, 6), 0, 0));
            stage.addView(legend, Ui.lp(-1, -2, 0, 0, Ui.dp(this, 12), 0, Ui.dp(this, 18)));
            stage.addView(noInk, Ui.lp(-1, -2, 0, 0, Ui.dp(this, 10), 0, Ui.dp(this, 18)));
        }
        all.addView(stage);

        LinearLayout l = Ui.col(this);
        l.setPadding(side, Ui.dp(this, 16), side, Ui.dp(this, 28));
        all.addView(l);
        news = Ui.col(this); l.addView(news); news(Update.known(this));
        LinearLayout g1 = Ui.row(this), g2 = wide ? g1 : Ui.row(this);
        tile(g1, R.drawable.ic_photo, "Fotoğraf yazdır", R.color.t_m, R.color.i_m, v -> pick("foto"));
        tile(g1, R.drawable.ic_doc, "Belge yazdır", R.color.t_k, R.color.i_k, v -> pick("belge"));
        tile(g2, R.drawable.ic_scan, "Tara", R.color.t_c, R.color.i_c, v -> startActivity(new Intent(this, ScanActivity.class)));
        tile(g2, R.drawable.ic_copy, "Fotokopi", R.color.t_y, R.color.i_y, v -> startActivity(new Intent(this, CopyActivity.class)));
        l.addView(g1);
        if (g2 != g1) l.addView(g2, Ui.fill(this, 10));
        l.addView(Ui.list(this,
                Ui.item(this, R.drawable.ic_help, "Kullanım kılavuzu", "Adım adım anlatım ve İngilizce terimler sözlüğü", () -> startActivity(new Intent(this, GuideActivity.class))),
                Ui.item(this, R.drawable.ic_care, "Bakım ve ayarlar", "Uç kontrolü, kafa temizliği, deneme sayfası", () -> startActivity(new Intent(this, CareActivity.class))),
                Ui.item(this, R.drawable.ic_print, "Diğer uygulamalardan yazdırma", "Yazdır menüsünde bu yazıcı çıkmıyorsa buradan açın", () -> settings(this))), Ui.fill(this, 14));
        getWindow().setStatusBarColor(getColor(R.color.stage));
        View dv = getWindow().getDecorView();
        dv.setSystemUiVisibility(dv.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        setContentView(sv);
        show(Status.of(Status.State.UNKNOWN, "Bakılıyor"));
    }
    private void tile(LinearLayout g, int ic, String s, int back, int front, View.OnClickListener go) {
        LinearLayout t = Ui.col(this);
        int p = Ui.dp(this, 17); t.setPadding(p, p, p, Ui.dp(this, 15));
        t.setBackground(Ui.touch(this, Ui.shape(getColor(back), Ui.dp(this, 20)), Ui.dp(this, 20)));
        t.addView(Ui.icon(this, ic, front, 38));
        t.addView(Ui.text(this, s, 17, front, true), Ui.fill(this, 20));
        t.setOnClickListener(go);
        g.addView(t, Ui.lp(0, -2, 1, g.getChildCount() == 0 ? 0 : Ui.dp(this, 10), 0, 0, 0));
    }

    /** Yeni sürüm varsa iş düğmelerinin üstünde tek satır gösterir. */
    private void news(final Update u) {
        news.removeAllViews();
        if (u != null) news.addView(Ui.item(this, R.drawable.ic_update, "Yeni sürüm hazır", "Yazıcım " + u.name + " sürümüne geçmek için dokunun", () -> u.offer(this)), Ui.lp(-1, -2, 0, 0, 0, 0, Ui.dp(this, 12)));
    }
    private void choose() { startActivity(new Intent(this, AddPrinterActivity.class)); }
    private void legend(java.util.List<Supply> l) {
        inkBox.removeAllViews();
        for (Supply x : l) {
            LinearLayout q = Ui.col(this);
            android.widget.LinearLayout bar = Ui.row(this);
            for (int c : x.colors) { View v = new View(this); v.setBackgroundColor(c); bar.addView(v, new LinearLayout.LayoutParams(0, -1, 1)); }
            bar.setBackground(Ui.shape(0, Ui.dp(this, 2))); bar.setClipToOutline(true);
            q.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 4)));
            q.addView(Ui.text(this, x.level < 0 ? "?" : "%" + x.level, l.size() > 4 ? 16 : 19, R.color.on_stage, true), Ui.fill(this, 5));
            TextView n = Ui.text(this, x.name, l.size() > 4 ? 11 : 12.5f, R.color.on_stage2, false);
            q.addView(n);
            inkBox.addView(q, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    static void settings(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_PRINT_SETTINGS)); }
        catch (ActivityNotFoundException e) { Ui.alert(a, "Ayarlar açılamadı", "Telefonun Ayarlar uygulamasında \"yazdırma\" diye aratıp Yazıcım hizmetini açın."); }
    }

    private void pick(String kind) {
        boolean photo = kind.equals("foto");
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE);
        if (photo) i.setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        else i.setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        try { startActivityForResult(Intent.createChooser(i, photo ? "Fotoğraf seçin" : "PDF veya resim seçin"), photo ? 1 : 2); }
        catch (ActivityNotFoundException e) { Ui.toast(this, "Dosya seçici bulunamadı"); }
    }
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        if (rs != RESULT_OK || d == null || rq > 2) return;
        ArrayList<Uri> u = new ArrayList<>();
        ClipData cd = d.getClipData();
        if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) u.add(cd.getItemAt(i).getUri());
        else if (d.getData() != null) u.add(d.getData());
        if (u.isEmpty()) return;
        Intent i = new Intent(this, PrintActivity.class).putExtra("tur", rq == 1 ? "foto" : "belge").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.putParcelableArrayListExtra("uris", u);
        startActivity(i);
    }

    // ---- Durum ----
    private void poll() {
        if (!shown || polling) return;
        UsbDevice d = Usb.find(this);
        if (d != null && !Usb.allowed(this, d) && !asked) { asked = true; Usb.ask(this, d); }
        Jobs.Job j = Jobs.current();
        if (Jobs.busy() && j != null && !j.finished()) { changed(j); return; }
        polling = true;
        BG.execute(() -> { Status s; try { s = Printer.status(this); } catch (Exception e) { s = Status.of(Status.State.UNKNOWN, "Bağlı"); } final Status r = s; ui.post(() -> { polling = false; if (shown) show(r); }); });
    }
    private void show(Status s) {
        now = s;
        state.setText(s.message); detail.setText(s.model); ((View) detail.getParent()).setVisibility(s.model.isEmpty() ? View.GONE : View.VISIBLE);
        boolean on = s.state != Status.State.NONE && s.state != Status.State.NO_PERMISSION, look = "Bakılıyor".equals(s.message);
        printer.link(s.state != Status.State.NONE);
        printer.lamp(s.state == Status.State.PROBLEM || s.state == Status.State.NO_PERMISSION ? R.color.lamp_warn : R.color.lamp_ok);
        printer.paper(!s.message.startsWith("Kâğıt bitti"));
        printer.print(-1);
        printer.ink(on ? s.ink : new ArrayList<>()); printer.wifi(Target.current(this) instanceof Target.Net);
        legend(s.ink);
        noInk.setText(s.message.startsWith("Kabloyla des") ? "Bu model yalnız kendi üreticisinin dilini anlıyor. Yazıcının Wi-Fi'ı varsa yukarıdan Wi-Fi ile seçin." : "Yazıcı mürekkep düzeyini bildirmedi.");
        inkBox.setVisibility(on && s.hasInk() ? View.VISIBLE : View.GONE);
        noInk.setVisibility(on && !look && !s.hasInk() ? View.VISIBLE : View.GONE);
        action.setVisibility(on ? View.GONE : View.VISIBLE);
        if (s.state == Status.State.NO_PERMISSION) { action.setText("USB izni ver"); action.setOnClickListener(v -> { UsbDevice d = Usb.find(this); if (d != null) Usb.ask(this, d); }); }
        else if (s.state == Status.State.NONE) { action.setText("Yazıcı seç"); action.setOnClickListener(v -> choose()); }
        // Seçili Wi-Fi yazıcısının adresi değişmiş olabilir: ağda yeniden ara
        boolean lost = s.state == Status.State.NONE && Target.current(this) instanceof Target.Net;
        if (lost && finder == null) { finder = new Finder(this, l -> { }); finder.start(); }
        else if (!lost && finder != null) { finder.stop(); finder = null; }
    }
    @Override public void changed(Jobs.Job j) {
        if (!shown || now == null) return;
        if (j.finished()) { ui.postDelayed(this::poll, 1500); return; }
        state.setText(j.blocked != null ? j.blocked : "Yazdırılıyor %" + Math.round(j.progress * 100));
        printer.print(j.progress); printer.paper(j.blocked == null || !j.blocked.contains("Kâğıt bitti"));
        printer.lamp(j.blocked != null ? R.color.lamp_warn : R.color.lamp_ok);
    }
    @Override protected void onStart() { super.onStart(); shown = true; Usb.register(this, rx, Usb.filter()); Jobs.listen(this); ui.post(tick); Update.check(this, false, (u, e) -> { if (e == null && !isDestroyed()) news(u); }); }
    @Override protected void onStop() { shown = false; if (finder != null) { finder.stop(); finder = null; } ui.removeCallbacks(tick); unregisterReceiver(rx); Jobs.unlisten(this); super.onStop(); }
}
