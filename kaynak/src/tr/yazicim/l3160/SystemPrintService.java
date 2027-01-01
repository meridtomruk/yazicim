package tr.yazicim.l3160;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.print.PrintAttributes;
import android.print.PrintJobId;
import android.print.PrintJobInfo;
import android.print.PrinterCapabilitiesInfo;
import android.print.PrinterId;
import android.print.PrinterInfo;
import android.printservice.PrintJob;
import android.printservice.PrintService;
import android.printservice.PrinterDiscoverySession;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Android'in "Tüm yazıcılar" listesine kablodaki ve kayıtlı Wi-Fi yazıcılarını ekleyen yazdırma hizmeti. */
public class SystemPrintService extends PrintService {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<PrintJobId, Jobs.Job> jobs = new HashMap<>();

    @Override protected PrinterDiscoverySession onCreatePrinterDiscoverySession() { return new Session(); }

    private final class Session extends PrinterDiscoverySession {
        private boolean on, asked;
        private final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { publish(); }
        };
        @Override public void onStartPrinterDiscovery(List<PrinterId> p) {
            if (!on) { on = true; Usb.register(SystemPrintService.this, rx, Usb.filter()); }
            publish();
        }
        @Override public void onStopPrinterDiscovery() { if (on) { on = false; unregisterReceiver(rx); } }
        @Override public void onValidatePrinters(List<PrinterId> ids) { publish(); }
        @Override public void onStartPrinterStateTracking(PrinterId id) { publish(); }
        @Override public void onStopPrinterStateTracking(PrinterId id) { }
        @Override public void onDestroy() { onStopPrinterDiscovery(); }

        private void publish() {
            final Context c = SystemPrintService.this;
            UsbDevice d = Usb.find(c);
            PrinterId id = generatePrinterId(Target.USB);
            List<PrinterInfo> l = new ArrayList<>();
            String known = Opt.prefs(c).getString("kablo", Opt.prefs(c).getBoolean("goruldu", false) ? "Epson yazıcı" : "");
            if (d == null && known.isEmpty()) removePrinters(Collections.singletonList(id));
            else {
                Target.Cable t = d == null ? null : new Target.Cable(d);
                if (t != null && !known.equals(t.name())) Opt.prefs(c).edit().putString("kablo", known = t.name()).apply();
                boolean ok = Usb.allowed(c, d);
                if (d != null && !ok && !asked) { asked = true; Usb.ask(c, d); }
                l.add(info(id, known, d == null ? "Kablo takılı değil veya yazıcı kapalı" : ok ? "USB ile bağlı" : "USB ile bağlı, izin bekliyor", d != null, t));
            }
            for (Target.Net n : Target.saved(c)) l.add(info(generatePrinterId(n.id()), n.name, "Wi-Fi ile bağlı", true, n));
            // Uygulamadan silinen Wi-Fi yazıcılarını listeden çıkar
            List<PrinterId> gone = new ArrayList<>();
            for (PrinterInfo p : getPrinters()) { boolean in = false; for (PrinterInfo x : l) if (x.getId().equals(p.getId())) in = true; if (!in) gone.add(p.getId()); }
            if (!gone.isEmpty()) removePrinters(gone);
            if (!l.isEmpty()) addPrinters(l);
        }
        private PrinterInfo info(PrinterId id, String name, String about, boolean on, Target t) {
            return new PrinterInfo.Builder(id, name, !on ? PrinterInfo.STATUS_UNAVAILABLE : Jobs.busy() ? PrinterInfo.STATUS_BUSY : PrinterInfo.STATUS_IDLE)
                    .setDescription(about).setIconResourceId(R.drawable.ic_printer_color).setCapabilities(caps(id, Caps.of(SystemPrintService.this, t))).build();
        }
    }

    private static PrinterCapabilitiesInfo caps(PrinterId id, Caps c) {
        PrinterCapabilitiesInfo.Builder b = new PrinterCapabilitiesInfo.Builder(id);
        for (Paper p : Paper.list(c)) b.addMediaSize(media(p), p.id.equals("A4"));
        b.addResolution(new PrintAttributes.Resolution("360", "360 dpi", 360, 360), true);
        if (c.color) b.setColorModes(PrintAttributes.COLOR_MODE_COLOR | PrintAttributes.COLOR_MODE_MONOCHROME, PrintAttributes.COLOR_MODE_COLOR);
        else b.setColorModes(PrintAttributes.COLOR_MODE_MONOCHROME, PrintAttributes.COLOR_MODE_MONOCHROME);
        b.setDuplexModes(PrintAttributes.DUPLEX_MODE_NONE, PrintAttributes.DUPLEX_MODE_NONE);
        int m = Math.max(118, c.escpr() ? 0 : Math.round(c.margin * 1000 / 360f));
        b.setMinMargins(new PrintAttributes.Margins(m, m, m, m));
        return b.build();
    }
    private static PrintAttributes.MediaSize media(Paper p) {
        switch (p.id) {
            case "A3": return PrintAttributes.MediaSize.ISO_A3;
            case "A4": return PrintAttributes.MediaSize.ISO_A4;
            case "A5": return PrintAttributes.MediaSize.ISO_A5;
            case "A6": return PrintAttributes.MediaSize.ISO_A6;
            case "B5": return PrintAttributes.MediaSize.JIS_B5;
            case "B6": return PrintAttributes.MediaSize.JIS_B6;
            case "LETTER": return PrintAttributes.MediaSize.NA_LETTER;
            case "LEGAL": return PrintAttributes.MediaSize.NA_LEGAL;
            default: return new PrintAttributes.MediaSize("yazicim_" + p.id, p.label, p.milsW(), p.milsH());
        }
    }

    /** Sistem penceresindeki iş için seçenekler (gelişmiş ayarlar dahil). */
    static Opt options(Context c, PrintJobInfo i) {
        Opt o = new Opt();
        PrintAttributes a = i.getAttributes();
        if (a.getMediaSize() != null) o.paper = Paper.nearest(a.getMediaSize().getWidthMils(), a.getMediaSize().getHeightMils());
        o.color = a.getColorMode() != PrintAttributes.COLOR_MODE_MONOCHROME;
        o.copies = Math.max(1, i.getCopies());
        o.wholePage = true;
        String m = i.getAdvancedStringOption("tur");
        if (m == null && o.paper.envelope()) m = "ENV";
        if (m != null) o.media = Media.byId(m);
        o.quality = o.media.clampQuality(i.hasAdvancedOption("kalite") ? i.getAdvancedIntOption("kalite") : 1);
        o.borderless = "1".equals(i.getAdvancedStringOption("kenarsiz"));
        o.reverse = "1".equals(i.getAdvancedStringOption("ters"));
        if (i.hasAdvancedOption("parlaklik")) o.brightness = i.getAdvancedIntOption("parlaklik");
        return o;
    }

    @Override protected void onPrintJobQueued(final PrintJob job) {
        final PrintJobInfo info = job.getInfo();
        final Opt o = options(this, info);
        final ParcelFileDescriptor fd = job.getDocument().getData();
        final String title = info.getLabel() == null ? "Belge" : info.getLabel().toString();
        if (fd == null || !job.start()) { job.fail("Belge alınamadı"); return; }
        new Thread(() -> {
            File f = null;
            try {
                f = File.createTempFile("baski", ".pdf", getCacheDir());
                try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd); OutputStream out = new FileOutputStream(f)) {
                    byte[] b = new byte[65536]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                }
                final File file = f;
                final Source src = new Source.Pdf(f);
                final Jobs.Job j = new Jobs.Job(title, src, o, Compose.sheets(o, src.count(), null));
                j.system = true;
                j.target = info.getPrinterId() == null ? null : info.getPrinterId().getLocalId();
                j.own = x -> update(job, x, file);
                ui.post(() -> {
                    jobs.put(job.getId(), j);
                    if (job.isCancelled()) j.cancel();
                    Jobs.submit(this, j);
                });
            } catch (Exception e) {
                Log2.err("Sistem işi", e);
                if (f != null) f.delete();
                ui.post(() -> job.fail("Belge açılamadı"));
            }
        }).start();
    }

    private void update(PrintJob job, Jobs.Job j, File f) {
        if (j.finished()) {
            if (jobs.remove(job.getId()) == null) return;
            f.delete();
            if (job.isBlocked()) job.start();
            if (j.state == Jobs.DONE) job.complete();
            else if (j.state == Jobs.STOP) job.cancel();
            else job.fail(j.message);
            return;
        }
        if (j.blocked != null) { if (job.isStarted()) job.block(j.blocked); }
        else {
            if (job.isBlocked()) job.start();
            job.setProgress(Math.min(1f, j.progress));
            job.setStatus(j.message);
        }
    }

    @Override protected void onRequestCancelPrintJob(PrintJob job) {
        Jobs.Job j = jobs.get(job.getId());
        if (j != null) j.cancel(); else job.cancel();
    }
}
