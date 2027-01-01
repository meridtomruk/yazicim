package tr.yazicim.l3160;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Collections;

/** Fotokopi: camdaki kâğıdı tarar ve hemen basar. */
public class CopyActivity extends Activity {
    private boolean color = true, fit; private int quality; private final int[] n = {1};
    private volatile boolean busy, stop; private TextView go; private PrinterView pv;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        go = Ui.button(this, "Kopyala", true);
        go.setOnClickListener(v -> { if (busy) { stop = true; go.setText("Durduruluyor"); } else copy(); });
        LinearLayout p = Ui.page(this, "Fotokopi", go);
        pv = PrinterView.stage(p, 200, 20); pv.ink(Printer.inks(this)); pv.wifi(Target.current(this) instanceof Target.Net);
        p.addView(Ui.text(this, "Kâğıdı camın üzerine, yazılı yüzü aşağı bakacak şekilde koyun. Kopya A4 düz kâğıda basılır.", 15, R.color.muted, false), Ui.fill(this, 14));
        LinearLayout c = Ui.card(this);
        c.addView(Ui.stepper(this, "Kopya sayısı", 1, 99, n, () -> { }));
        Ui.group(c, "Renk", Ui.chips(this, new String[]{"Renkli", "Siyah beyaz"}, 0, i -> color = i == 0));
        Ui.group(c, "Kalite", Ui.chips(this, new String[]{"Standart", "Yüksek"}, 0, i -> quality = i));
        Ui.group(c, "Boyut", Ui.chips(this, new String[]{"Aynı boyut", "Kenarlara sığdır"}, 0, i -> fit = i == 1));
        p.addView(c, Ui.fill(this, 14));
    }
    private void copy() {
        if (Ui.noPrinter(this)) return;
        busy = true; stop = false; pv.scanning(true); go.setText("Taranıyor, durdurmak için dokunun");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final Opt o = new Opt();
        o.copies = n[0]; o.color = color; o.quality = quality == 1 ? 2 : 1; o.wholePage = !fit;
        new Thread(() -> {
            String err = null; File f = null;
            try {
                f = File.createTempFile("kopya", ".jpg", Loader.dir(this));
                Printer.scan(this, o.color, 300, 0, 0, 2480, 3508, f, () -> stop);
            } catch (ScanProto.Cancelled e) { err = ""; }
            catch (Throwable e) { Log2.err("Fotokopi", e); err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String m = err; final File file = f;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isDestroyed()) return;
                busy = false; pv.scanning(false); go.setText("Kopyala"); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (m != null) { if (!m.isEmpty()) Ui.alert(this, "Kopyalanamadı", m); return; }
                Source s = new Source.Images(this, Collections.singletonList(Uri.fromFile(file))).whiten();
                Jobs.Job j = new Jobs.Job("Fotokopi", s, o, Compose.sheets(o, 1, null));
                Jobs.submit(this, j); Ui.job(this, j, null);
            });
        }).start();
    }
    @Override protected void onDestroy() { stop = true; super.onDestroy(); }
}
