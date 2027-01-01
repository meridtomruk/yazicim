package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Yazıcı seç: kablodaki yazıcı, Wi-Fi'dakiler ve adresle ekleme. Android'in "Yazıcı ekle" listesinden de açılır. */
public class AddPrinterActivity extends Activity {
    private LinearLayout cable, wifi; private TextView hint; private Finder finder; private List<Target.Net> found = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable late = () -> { if (found.isEmpty()) hint.setText("Wi-Fi'da yazıcı bulunamadı. Yazıcı ve telefon aynı Wi-Fi'da mı? Aramaya devam ediliyor."); };
    private final BroadcastReceiver rx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { fill(); } };
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout p = Ui.page(this, "Yazıcı seç", null);
        p.addView(Ui.text(this, "Kablo", 17, R.color.ink, true));
        cable = Ui.col(this); p.addView(cable, Ui.fill(this, 10));
        p.addView(Ui.text(this, "Wi-Fi", 17, R.color.ink, true), Ui.fill(this, 24));
        wifi = Ui.col(this); p.addView(wifi, Ui.fill(this, 10));
        hint = Ui.text(this, "Wi-Fi'daki yazıcılar aranıyor", 14, R.color.muted, false);
        p.addView(hint, Ui.fill(this, 10));
        p.addView(Ui.list(this, Ui.item(this, R.drawable.ic_plus, "Adresle ekle", "Yazıcı listede çıkmıyorsa IP adresini yazın", () -> byAddress()),
                Ui.item(this, R.drawable.ic_help, "Nasıl bağlanır?", "Adım adım anlatım", () -> startActivity(new Intent(this, GuideActivity.class)))), Ui.fill(this, 24));
    }
    private LinearLayout row(int ic, String title, String sub, boolean on, Runnable go) {
        LinearLayout r = Ui.item(this, ic, title, sub, go);
        ImageView e = (ImageView) r.getChildAt(r.getChildCount() - 1);
        e.setImageResource(on ? R.drawable.ic_check : R.drawable.ic_next);
        if (on) { e.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.good))); e.setContentDescription("Seçili"); }
        return r;
    }
    private void fill() {
        final UsbDevice d = Usb.find(this);
        cable.removeAllViews();
        if (d == null) cable.addView(Ui.list(this, Ui.item(this, R.drawable.ic_usb, "Kablolu yazıcı yok", "Yazıcıyı açıp USB kablosunu takın, kendiliğinden görünür", () -> startActivity(new Intent(this, GuideActivity.class)))));
        else {
            boolean ok = Usb.allowed(this, d);
            cable.addView(Ui.list(this, row(R.drawable.ic_usb, new Target.Cable(d).name(), ok ? "Bağlı, kullanılıyor" : "USB izni vermek için dokunun", ok, () -> { if (!Usb.allowed(this, d)) Usb.ask(this, d); else done(); })));
        }
        String sel = d != null ? "" : Opt.prefs(this).getString("secili", "");
        List<Target.Net> all = new ArrayList<>(Target.saved(this)); int own = all.size();
        for (Target.Net n : found) { boolean in = false; for (Target.Net x : all) if (x.id().equals(n.id()) || x.host.equals(n.host)) in = true; if (!in) all.add(n); }
        wifi.removeAllViews();
        android.view.View[] v = new android.view.View[all.size()];
        for (int i = 0; i < v.length; i++) {
            final Target.Net n = all.get(i); final boolean mine = i < own;
            v[i] = row(R.drawable.ic_wifi, n.name, n.id().equals(sel) ? "Seçili, " + n.host : mine ? "Kayıtlı, " + n.host : n.host, n.id().equals(sel), () -> {
                Target.select(this, n);
                if (d != null) Ui.toast(this, "Kaydedildi. Kablo takılıyken kablodaki yazıcı kullanılır.");
                done();
            });
            if (mine) v[i].setOnLongClickListener(x -> { new AlertDialog.Builder(this, R.style.Dialog).setTitle(n.name).setMessage("Bu yazıcı listeden silinsin mi?").setNegativeButton("Vazgeç", null).setPositiveButton("Sil", (a, w) -> { Target.remove(this, n); fill(); }).show(); return true; });
        }
        if (v.length > 0) wifi.addView(Ui.list(this, v));
        if (!found.isEmpty() || own > 0) hint.setText(own > 0 ? "Kayıtlı bir yazıcıyı silmek için üzerine basılı tutun." : "Kullanmak istediğiniz yazıcıya dokunun.");
    }
    private void done() { setResult(RESULT_OK); finish(); }

    private void byAddress() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); e.setSingleLine();
        e.setHint("Örnek: 192.168.1.25"); e.setTextColor(getColor(R.color.ink)); e.setHintTextColor(getColor(R.color.muted));
        FrameLayout f = new FrameLayout(this); f.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), 0); f.addView(e);
        new AlertDialog.Builder(this, R.style.Dialog).setTitle("Yazıcının IP adresi").setView(f).setNegativeButton("Vazgeç", null)
                .setPositiveButton("Ekle", (a, w) -> probe(e.getText().toString().trim())).show();
    }
    private void probe(String s) {
        if (s.isEmpty()) return;
        s = s.replaceFirst("^[a-z]+://", ""); String path = null; int port = 631;
        int k = s.indexOf('/'); if (k >= 0) { if (k < s.length() - 1) path = s.substring(k); s = s.substring(0, k); }
        k = s.lastIndexOf(':'); if (k > 0 && s.indexOf(':') == k) { try { port = Integer.parseInt(s.substring(k + 1)); } catch (NumberFormatException ignored) { } s = s.substring(0, k); }
        final String host = s, want = path; final int pt = port;
        Ui.toast(this, "Yazıcıya bakılıyor");
        new Thread(() -> {
            String err = "Bu adreste yazıcı bulunamadı"; Target.Net ok = null;
            for (String q : want != null ? new String[]{want} : new String[]{"/ipp/print", "/ipp/printer", "/ipp", "/"}) {
                Target.Net n = new Target.Net(host, pt, q, 0, host);
                try (Http h = n.web(this)) {
                    Ipp.Reply r = Ipp.printer(h, n);
                    if (r.status >= 0x0100) continue;
                    String m = r.str("printer-make-and-model");
                    ok = new Target.Net(host, pt, q, 0, m == null || m.isEmpty() ? host : Target.tidy("", m)); break;
                } catch (Exception e) { Log2.err("Adres", e); if (e.getMessage() != null) err = e.getMessage(); if (err.startsWith("Yazıcıya ulaş")) break; }
            }
            final Target.Net n = ok; final String m = err;
            ui.post(() -> { if (isDestroyed()) return; if (n == null) Ui.alert(this, "Eklenemedi", m); else { Target.select(this, n); Ui.toast(this, n.name + " eklendi"); done(); } });
        }).start();
    }
    @Override protected void onStart() {
        super.onStart(); Usb.register(this, rx, Usb.filter());
        finder = new Finder(this, l -> { found = l; fill(); }); finder.start(); ui.postDelayed(late, 8000); fill();
    }
    @Override protected void onStop() { finder.stop(); ui.removeCallbacks(late); unregisterReceiver(rx); super.onStop(); }
}
