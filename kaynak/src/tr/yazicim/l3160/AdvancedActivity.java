package tr.yazicim.l3160;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.print.PrintJobInfo;
import android.printservice.PrintService;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sistem yazdırma penceresindeki "Diğer seçenekler": kâğıt türü, kalite, kenarsız. */
public class AdvancedActivity extends Activity {
    private Opt o; private PrintJobInfo info; private LinearLayout page; private Media[] list = Media.ALL;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        info = getIntent().getParcelableExtra(PrintService.EXTRA_PRINT_JOB_INFO);
        if (info == null) { finish(); return; }
        o = SystemPrintService.options(this, info);
        Target t = info.getPrinterId() == null ? null : Target.byId(this, info.getPrinterId().getLocalId());
        if (t != null) { Caps c = Caps.of(this, t); o.fit(c); list = Media.list(c); }
        TextView ok = Ui.button(this, "Uygula", true);
        ok.setOnClickListener(v -> {
            PrintJobInfo.Builder x = new PrintJobInfo.Builder(info);
            x.putAdvancedOption("tur", o.media.id); x.putAdvancedOption("kalite", o.quality);
            x.putAdvancedOption("kenarsiz", o.borderless ? "1" : "0"); x.putAdvancedOption("ters", o.reverse ? "1" : "0"); x.putAdvancedOption("parlaklik", o.brightness);
            PrintJobInfo r = x.build();
            setResult(RESULT_OK, new Intent().putExtra(PrintService.EXTRA_PRINT_JOB_INFO, r));
            finish();
        });
        page = Ui.page(this, "Baskı seçenekleri", ok);
        fill();
    }
    private void fill() {
        page.removeAllViews();
        LinearLayout c = Ui.card(this);
        String[] n = new String[list.length]; int m = 0;
        for (int i = 0; i < n.length; i++) { n[i] = list[i].label; if (list[i] == o.media) m = i; }
        final int[] s = {m};
        Ui.group(c, "Kâğıt türü", Ui.select(this, "Kâğıt türü", n, s, () -> { o.media = list[s[0]]; o.quality = o.media.clampQuality(o.quality); fill(); }));
        int q = 0; for (int i = 0; i < o.media.quality.length; i++) if (o.media.quality[i] == o.quality) q = i;
        Ui.group(c, "Kalite", Ui.chips(this, o.media.qualityLabel, q, i -> o.quality = o.media.quality[i]));
        if (o.borderlessFits()) c.addView(Ui.toggle(this, "Kenarsız", "Kâğıdın kenarlarına kadar basar", o.borderless, v -> o.borderless = v), Ui.fill(this, 14));
        c.addView(Ui.toggle(this, "Son sayfadan başla", "Çıkan kâğıtlar sıralı durur", o.reverse, v -> o.reverse = v), Ui.fill(this, 10));
        c.addView(Ui.slider(this, "Parlaklık", o.brightness, v -> o.brightness = v), Ui.fill(this, 12));
        page.addView(c);
    }
}
