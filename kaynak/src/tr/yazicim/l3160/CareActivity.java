package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;

import java.io.IOException;

/** Bakım işlemleri, bağlantı ayarları ve tanı raporu. */
public class CareActivity extends Activity {
    private interface Act { void run() throws IOException; }
    private boolean busy;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout p = Ui.page(this, "Bakım ve ayarlar", null);
        Target t = Target.current(this); boolean epson = t == null || t.hasRaw() && Caps.of(this, t).escpr();
        p.addView(Ui.list(this, Ui.item(this, R.drawable.ic_print, "Yazıcı seç", t == null ? "Kablo ya da Wi-Fi" : t.name() + ", " + t.how(), () -> { startActivity(new Intent(this, AddPrinterActivity.class)); finish(); }),
                Ui.item(this, R.drawable.ic_help, "Kullanım kılavuzu", "Nasıl yapılır, sorun çözme", () -> startActivity(new Intent(this, GuideActivity.class))),
                Ui.item(this, R.drawable.ic_search, "İngilizce terimler sözlüğü", "Türkçe anlamı ve okunuşu", () -> startActivity(new Intent(this, GuideActivity.class).putExtra("sekme", 2)))));
        View nozzle = Ui.item(this, R.drawable.ic_nozzle, "Püskürtme ucu kontrolü", "Çizgili desen basar. Kopukluk varsa kafa temizliği yapın.", () -> ask("Püskürtme ucu kontrolü", "Yazıcıya bir A4 kâğıt koyun.", "Yazdır", "Kontrol deseni yazıcıya gönderildi", () -> Printer.nozzle(this)));
        View clean = Ui.item(this, R.drawable.ic_care, "Yazıcı kafası temizliği", "Mürekkep kullanır, yalnız baskıda kopukluk varsa yapın.", () -> ask("Yazıcı kafası temizliği", "İşlem birkaç dakika sürebilir ve mürekkep harcar. Güç ışığı yanıp sönerken yazıcıyı kapatmayın.", "Temizle", "Temizlik başladı", () -> Printer.clean(this)));
        View test = Ui.item(this, R.drawable.ic_doc, "Deneme sayfası", "Renkleri ve ince çizgileri gösterir", () -> {
            if (none()) return;
            Opt o = new Opt(); o.wholePage = true;
            Jobs.Job j = new Jobs.Job("Deneme sayfası", new Source.Test(), o, Compose.sheets(o, 1, null));
            Jobs.submit(this, j); Ui.job(this, j, null);
        });
        p.addView(epson ? Ui.list(this, nozzle, clean, test) : Ui.list(this, test), Ui.fill(this, 14));
        if (!epson) p.addView(Ui.text(this, t.epson() ? "Uç kontrolü ve kafa temizliği için yazıcıyı kabloyla bağlayın ya da yazıcının kendi menüsünü kullanın." : "Uç kontrolü ve kafa temizliğini bu yazıcının kendi menüsünden yapın.", 13.5f, R.color.muted, false), Ui.fill(this, 10));

        LinearLayout c = Ui.card(this);
        Ui.group(c, "Baskı yolu", Ui.chips(this, new String[]{"Otomatik", "Epson'un kendi dili", "Evrensel yol"}, Opt.route(this), i -> Opt.prefs(this).edit().putInt("yol", i).apply()));
        Ui.group(c, "Tarama yolu", Ui.chips(this, new String[]{"Otomatik", "Evrensel yol", "Epson'un kendi dili"}, Opt.prefs(this).getInt("tarama", 0), i -> Opt.prefs(this).edit().putInt("tarama", i).apply()));
        c.addView(Ui.text(this, "Otomatik her yazıcıya uygun olanı seçer. Yalnız sorun varsa değiştirin.", 13.5f, R.color.muted, false), Ui.fill(this, 10));
        if (epson) p.addView(c, Ui.fill(this, 14));
        p.addView(Ui.item(this, R.drawable.ic_update, "Güncellemeleri denetle", "Kurulu sürüm " + BuildInfo.VERSION, () -> {
            Ui.toast(this, "Yeni sürüm aranıyor");
            Update.check(this, true, (u, e) -> { if (isDestroyed()) return; if (e != null) Ui.alert(this, "Bakılamadı", e); else if (u == null) Ui.alert(this, "Uygulama güncel", "En yeni sürümü kullanıyorsunuz."); else u.offer(this); });
        }), Ui.fill(this, 14));
        p.addView(Ui.item(this, R.drawable.ic_share, "Tanı raporu paylaş", "Bir şey çalışmazsa sorunu bulmaya yarar", this::report), Ui.fill(this, 14));
        p.addView(Ui.text(this, "Yazıcım " + BuildInfo.VERSION + ". Yazıcı üreticileriyle bağlantısı yoktur.", 13, R.color.muted, false), Ui.fill(this, 20));
    }
    private boolean none() { return Ui.noPrinter(this); }
    private void ask(String t, String m, String yes, final String ok, final Act a) {
        if (none() || busy) return;
        if (Jobs.busy()) { Ui.toast(this, "Önce baskının bitmesini bekleyin"); return; }
        new AlertDialog.Builder(this, R.style.Dialog).setTitle(t).setMessage(m).setNegativeButton("Vazgeç", null).setPositiveButton(yes, (d, w) -> {
            busy = true;
            new Thread(() -> {
                String e = null;
                try { a.run(); } catch (Exception x) { Log2.err(t, x); e = String.valueOf(x.getMessage()); }
                final String r = e;
                new Handler(Looper.getMainLooper()).post(() -> { busy = false; if (r == null) Ui.toast(this, ok); else Ui.alert(this, "Yapılamadı", r); });
            }).start();
        }).show();
    }
    private void report() {
        Ui.toast(this, "Rapor hazırlanıyor");
        new Thread(() -> {
            String s; try { s = Printer.report(this); } catch (Throwable e) { s = "Rapor hatası: " + e + "\n" + Log2.text(); }
            final Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Yazıcım tanı raporu").putExtra(Intent.EXTRA_TEXT, s);
            new Handler(Looper.getMainLooper()).post(() -> { if (!isDestroyed()) startActivity(Intent.createChooser(i, "Tanı raporu")); });
        }).start();
    }
}
