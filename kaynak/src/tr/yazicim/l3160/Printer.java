package tr.yazicim.l3160;

import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.usb.UsbDevice;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Calendar;
import java.util.List;

/** Yazıcıyla yapılan işler: baskı, durum, bakım, tarama. */
final class Printer {
    static final Object RAW = new Object(), WEB = new Object();
    private static final java.util.Set<String> ippFails = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Map<String, Status> last = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Status st2Last; private static volatile long st2At;

    interface Progress { void at(float f, String msg); boolean cancelled(); }

    /** Son bilinen mürekkep düzeyleri. */
    static List<Supply> inks(Context c) {
        Target t = Target.current(c);
        Status s = t == null ? null : last.get(t.key());
        return s == null ? new java.util.ArrayList<>() : s.ink;
    }

    // ---------- Durum ----------
    static Status status(Context c) { return status(c, Target.current(c)); }
    static Status status(Context c, Target t) {
        if (t == null) { ippFails.clear(); st2Last = null; return Status.of(Status.State.NONE, Target.saved(c).isEmpty() ? "Yazıcı bağlı değil" : "Yazıcı seçilmedi"); }
        if (!t.ready(c)) { Status x = Status.of(Status.State.NO_PERMISSION, "USB izni gerekiyor"); x.model = t.name(); return x; }
        Caps caps = Caps.of(c, t);
        if (t.hasRaw() && caps.cmd == null && !Jobs.busy()) synchronized (RAW) {
            try (Usb.UsbPipe p = t.raw(c)) { caps.cmd = command(p.deviceId()); caps.save(c, t); Log2.add("Baskı dilleri: " + caps.cmd); }
            catch (Exception e) { Log2.err("Kimlik", e); }
        }
        Status s = null, old = last.get(t.key());
        if (t.hasWeb() && !ippFails.contains(t.key())) {
            synchronized (WEB) {
                try (Http h = t.web(c)) { Ipp.Reply r = Ipp.printer(h, t); s = Status.fromIpp(r); caps.learn(r); caps.save(c, t); }
                catch (Exception e) {
                    Log2.err("IPP durum", e);
                    if (t instanceof Target.Net) { Status x = Status.of(Status.State.NONE, "Yazıcıya ulaşılamıyor"); x.model = t.name(); return x; }
                    ippFails.add(t.key());
                }
            }
        }
        if (t.epson() && t.hasRaw() && (s == null || !s.hasInk() && old == null)) {
            Status x = st2(c, t);
            if (x != null) { if (s == null) s = x; else s.ink = x.ink; }
        }
        if (s == null && caps.cmd != null && !caps.escpr() && !t.hasWeb() && language(caps) == null) s = Status.of(Status.State.PROBLEM, "Kabloyla desteklenmiyor");
        if (s == null) s = Status.of(Status.State.UNKNOWN, "Bağlı");
        if (!s.hasInk() && old != null) s.ink = old.ink;
        s.model = t.name();
        last.put(t.key(), s);
        return s;
    }
    /** IEEE 1284 kimliğinden baskı dillerini alır. */
    static String command(String id) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:CMD|COMMAND SET):([^;]*)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(id);
        return m.find() ? m.group(1).toUpperCase(java.util.Locale.ROOT).trim() : "";
    }
    private static Status st2(Context c, Target t) {
        if (Jobs.busy()) return null;
        if (System.currentTimeMillis() - st2At < 60000 && st2Last != null) return st2Last;   // yazıcıyı sık sorgulama
        synchronized (RAW) {
            try (Usb.UsbPipe p = t.raw(c)) { st2Last = Status.fromSt2(D4.status(p)); st2At = System.currentTimeMillis(); return st2Last; }
            catch (Exception e) { Log2.err("D4 durum", e); return null; }
        }
    }

    // ---------- Baskı ----------
    static final class Cancelled extends IOException { Cancelled() { super("İptal edildi"); } }

    static void print(final Context c, String target, Source src, Opt opt, List<int[]> sheets, final Progress pr) throws IOException {
        if (sheets.isEmpty()) throw new IOException("Basılacak sayfa yok");
        Target t = Target.require(c, target);
        Caps caps = Caps.of(c, t);
        // Yazıcı ilk kez kullanılıyorsa önce tanı
        if (t.hasRaw() && caps.cmd == null) synchronized (RAW) {
            try (Usb.UsbPipe p = t.raw(c)) { caps.cmd = command(p.deviceId()); caps.save(c, t); } catch (Exception e) { Log2.err("Kimlik", e); }
        }
        int route = Opt.route(c);
        boolean own = caps.escpr() && t.hasRaw() && !(route == Opt.IPP && t.hasWeb());
        if (!own && t.hasWeb() && !caps.learned) synchronized (WEB) { try (Http h = t.web(c)) { caps.learn(Ipp.printer(h, t)); caps.save(c, t); } }
        Opt o = opt.clone().fit(caps);
        if (!own) o.margin = Math.max(42, caps.margin);
        String way = own ? "ESC/P-R" : t.hasWeb() ? "IPP" : language(caps);
        Log2.add("Baskı: " + t.name() + " " + o.summary() + " yaprak=" + sheets.size() + " kopya=" + o.copies + " " + way);
        if (way == null) throw new IOException("Bu model yalnız kendi üreticisinin dilini anlıyor, kabloyla basılamıyor. Yazıcının Wi-Fi'ı varsa Yazıcı seç bölümünden Wi-Fi ile deneyin.");
        if (own) escpr(c, t, src, o, sheets, pr);
        else if (t.hasWeb()) ipp(c, t, src, o, sheets, pr);
        else common(c, t, way, caps, src, o, sheets, pr);
        Log2.add("Baskı verisi tamam");
    }
    /** Kablodan gönderilebilecek ortak dil. */
    private static String language(Caps c) {
        if (c.has("POSTSCRIPT") || c.has("PS") || c.has("POSTSCRIPT3") || c.has("BR-SCRIPT3") || c.has("BRSCRIPT")) return "PS";
        if (c.has("PCL") || c.has("PCL5E") || c.has("PCL5C") || c.has("PCL5") || c.has("PCL4")) return "PCL";
        if (c.has("PWGRASTER") || c.has("PWG")) return "PWG";
        if (c.has("URF")) return "URF";
        return null;
    }

    /** ESC/P-R dışındaki yollarda parlaklık, karşıtlık ve doygunluğu uygulama ayarlar. */
    private static void adjust(Opt o, int[] a) {
        if (o.brightness == 0 && o.contrast == 0 && o.saturation == 0) return;
        float k = 1 + o.contrast / 100f, t = 128 * (1 - k) + o.brightness * 1.2f, s = 1 + o.saturation / 60f;
        for (int i = 0; i < a.length; i++) {
            int v = a[i]; if ((v & 0xFFFFFF) == 0xFFFFFF) continue;
            float g = Compose.lum(v), r = g + ((v >> 16 & 255) - g) * s, e = g + ((v >> 8 & 255) - g) * s, b = g + ((v & 255) - g) * s;
            a[i] = 0xFF000000 | lim(r * k + t) << 16 | lim(e * k + t) << 8 | lim(b * k + t);
        }
    }
    private static int lim(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }

    private static final int STRIP = 768;

    interface Lines { void line(int y, int[] argb) throws IOException; }
    private static void raster(Compose k, int[] sheet, Bitmap strip, int[] row, Lines out) throws IOException {
        for (int y0 = 0; y0 < k.h; y0 += STRIP) {
            k.draw(sheet, strip, y0);
            int n = Math.min(STRIP, k.h - y0);
            for (int y = 0; y < n; y++) { strip.getPixels(row, 0, k.w, 0, y, k.w, 1); out.line(y0 + y, row); }
        }
    }

    private interface Raw { /** @return true: iş düzgün kapatılarak iptal edildi */ boolean run(Usb.UsbPipe p, OutputStream out) throws IOException; }

    /** Ham baskı kanalını açar; iptal ve kopmada yazıcıda yarım veri bırakmaz. */
    private static void stream(final Context c, final Target t, final Progress pr, Raw job) throws IOException {
        synchronized (RAW) {
            final Usb.UsbPipe p = t.raw(c);
            final String[] note = {null};
            final long[] asked = {0};
            boolean clean = false;
            try {
                // Önceki iş yarım kaldıysa (kablo çıktı, uygulama kapandı) yazıcıdaki artık veriyi sil
                if (Opt.prefs(c).getBoolean("yarim", false)) { p.softReset(); ScanProto.pause(1500); Log2.add("Yarım iş temizlendi"); }
                Opt.prefs(c).edit().putBoolean("yarim", true).commit();
                final Pipe.Watch w = ms -> {
                    if (pr.cancelled()) throw new Cancelled();
                    if (ms > 6000 && System.currentTimeMillis() - asked[0] > 8000) {
                        asked[0] = System.currentTimeMillis();
                        new Thread(() -> { Status s = status(c, t); note[0] = s.state == Status.State.PROBLEM ? s.message : null; }).start();
                    }
                    if (ms > 6000) pr.at(-1, note[0]);
                };
                OutputStream out = new BufferedOutputStream(new OutputStream() {
                    @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }
                    @Override public void write(byte[] b, int off, int len) throws IOException { p.write(b, off, len, w); }
                }, 16384);
                boolean stop = job.run(p, out);
                out.flush();
                clean = true;
                if (stop) throw new Cancelled();
            } finally {
                boolean reset = clean;
                if (!clean) { try { p.cancelPending(); reset = p.softReset(); } catch (Exception ignored) { } }
                if (reset) Opt.prefs(c).edit().putBoolean("yarim", false).commit();
                p.close();
            }
        }
    }
    private static void tell(Progress pr, int page, int total, int y, int h) throws Cancelled {
        if (y % 64 != 0) return;
        if (pr.cancelled()) throw new Cancelled();
        pr.at((page + (float) y / h) / total, "Sayfa " + (page + 1) + " / " + total);
    }

    private static void escpr(Context c, Target t, Source src, Opt o, List<int[]> sheets, final Progress pr) throws IOException {
        stream(c, t, pr, (p, out) -> {
            final Escpr e = new Escpr(out);
            final Compose k = new Compose(src, o, 1f, false);
            final Bitmap strip = Bitmap.createBitmap(k.w, STRIP, Bitmap.Config.ARGB_8888);
            final byte[] rgb = new byte[k.w * 3];
            final boolean color = o.color;
            final int total = sheets.size() * o.copies;
            boolean stop = false;
            try {
                e.startJob(Calendar.getInstance(), o.paper, o.bl(), o.media, o.quality, o.color, o.brightness, o.contrast, o.saturation);
                for (int i = 0; i < total && !stop; i++) {
                    final int page = i;
                    e.startPage(total - 1 - i);
                    try {
                        raster(k, sheets.get(i % sheets.size()), strip, new int[k.w], (y, a) -> {
                            tell(pr, page, total, y, k.h);
                            for (int x = 0, j = 0; x < a.length; x++) {
                                int v = a[x];
                                if (color) { rgb[j++] = (byte) (v >> 16); rgb[j++] = (byte) (v >> 8); rgb[j++] = (byte) v; }
                                else { byte g = (byte) Compose.lum(v); rgb[j++] = g; rgb[j++] = g; rgb[j++] = g; }
                            }
                            e.line(y, rgb);
                        });
                    } catch (Cancelled x) {
                        if (p.stuck()) throw x;
                        stop = true;               // Yazıcı akıyor: sayfayı düzgün kapat
                    }
                    e.endPage();
                }
                e.endJob();
            } finally { strip.recycle(); }
            return stop;
        });
    }

    /** Sayfaları PWG ya da URF olarak yazar. */
    private static void rasterFile(OutputStream out, boolean urf, int dpi, Source src, final Opt o, List<int[]> sheets, final Progress pr, final float share, String msg) throws IOException {
        final Compose k = new Compose(src, o, dpi / 360f, true);
        final int w = Math.round(o.paper.mmW / 25.4f * dpi), h = Math.round(o.paper.mmH / 25.4f * dpi), total = sheets.size() * o.copies;
        final boolean color = o.color;
        final Pwg pw = urf ? Pwg.urf(out, total) : new Pwg(out);
        final byte[] l = new byte[w * (color ? 3 : 1)];
        final Bitmap strip = Bitmap.createBitmap(k.w, STRIP, Bitmap.Config.ARGB_8888);
        try {
            for (int i = 0; i < total; i++) {
                final int page = i; final int[] done = {0};
                if (urf) pw.urfPage(w, h, dpi, color, 3 + o.quality);
                else pw.page(w, h, dpi, color, Math.round(o.paper.mmW * 72 / 25.4f), Math.round(o.paper.mmH * 72 / 25.4f), media(o.paper), o.media.ipp, 3 + o.quality, total);
                java.util.Arrays.fill(l, (byte) -1);
                raster(k, sheets.get(i % sheets.size()), strip, new int[k.w], (y, a) -> {
                    if (y % 64 == 0) { if (pr.cancelled()) throw new Cancelled(); pr.at((page + (float) y / k.h) / total * share, msg != null ? msg : "Sayfa " + (page + 1) + " / " + total); }
                    if (y >= h) return;
                    adjust(o, a);
                    for (int x = 0, j = 0, n = Math.min(w, a.length); x < n; x++) {
                        int v = a[x];
                        if (color) { l[j++] = (byte) (v >> 16); l[j++] = (byte) (v >> 8); l[j++] = (byte) v; } else l[j++] = (byte) Compose.lum(v);
                    }
                    pw.line(l); done[0]++;
                });
                java.util.Arrays.fill(l, (byte) -1);
                while (done[0]++ < h) pw.line(l);
            }
        } finally { strip.recycle(); }
    }
    private static String media(Paper p) {
        switch (p.id) {
            case "A3": return "iso_a3_297x420mm"; case "A4": return "iso_a4_210x297mm"; case "A5": return "iso_a5_148x210mm"; case "A6": return "iso_a6_105x148mm";
            case "B5": return "jis_b5_182x257mm"; case "B6": return "jis_b6_128x182mm"; case "4X6": return "na_index-4x6_4x6in"; case "2L": return "na_5x7_5x7in";
            case "LETTER": return "na_letter_8.5x11in"; case "LEGAL": return "na_legal_8.5x14in"; case "8X10": return "na_govt-letter_8x10in"; case "L": return "oe_photo-l_3.5x5in";
            case "POST": return "jpn_hagaki_100x148mm"; case "DL": return "iso_dl_110x220mm"; case "C6": return "iso_c6_114x162mm"; case "ENV10": return "na_number-10_4.125x9.5in";
            default: return String.format(java.util.Locale.ROOT, "custom_%s_%sx%smm", p.id.toLowerCase(java.util.Locale.ROOT), num(p.mmW), num(p.mmH));
        }
    }

    /** Sayfayı tek resim olarak çizer (PostScript, PDF ve JPEG için). */
    private static Bitmap full(Source src, Opt o, int[] sheet, int dpi) throws IOException {
        Compose k = new Compose(src, o, dpi / 360f, true);
        Bitmap b = Bitmap.createBitmap(k.w, k.h, Bitmap.Config.ARGB_8888);
        k.draw(sheet, b, 0);
        int[] row = new int[k.w];
        if (!o.color || o.brightness != 0 || o.contrast != 0 || o.saturation != 0) for (int y = 0; y < k.h; y++) {
            b.getPixels(row, 0, k.w, 0, y, k.w, 1);
            adjust(o, row);
            if (!o.color) for (int x = 0; x < k.w; x++) { int g = Compose.lum(row[x]); row[x] = 0xFF000000 | g << 16 | g << 8 | g; }
            b.setPixels(row, 0, k.w, 0, y, k.w, 1);
        }
        return b;
    }

    /** IPP'siz kablolu yazıcılar: PostScript, PCL ya da ham raster. */
    private static void common(Context c, Target t, final String way, final Caps caps, Source src, Opt o, List<int[]> sheets, final Progress pr) throws IOException {
        if (way.equals("PCL") && Gen.pclSize(o.paper) < 0) throw new IOException("Bu yazıcı " + o.paper.label + " kâğıdı desteklemiyor. A4 seçin.");
        final boolean pjl = caps.has("PJL");
        final int total = sheets.size() * o.copies;
        stream(c, t, pr, (p, out) -> {
            if (way.equals("PWG") || way.equals("URF")) { rasterFile(out, way.equals("URF"), 300, src, o, sheets, pr, 1, null); return false; }
            if (way.equals("PS")) {
                Gen.psStart(out, pjl);
                for (int i = 0; i < total; i++) {
                    if (pr.cancelled()) { Gen.psEnd(out, pjl); return true; }
                    pr.at((float) i / total, "Sayfa " + (i + 1) + " / " + total);
                    Bitmap b = full(src, o, sheets.get(i % sheets.size()), 300);
                    try { Gen.psPage(out, b, o.paper, o.color); } finally { b.recycle(); }
                }
                Gen.psEnd(out, pjl);
                return false;
            }
            final boolean color = o.color && caps.has("PCL5C");
            final int dpi = !color && (caps.has("PCL5E") || caps.has("PCLXL") || caps.has("PCL6") || caps.has("PCL5C")) ? 600 : 300;
            final Gen.Pcl g = new Gen.Pcl(out, dpi, color, pjl);
            final Compose k = new Compose(src, o, dpi / 360f, true);
            final int in = Gen.Pcl.inset(o.paper, dpi);
            final Bitmap strip = Bitmap.createBitmap(k.w, STRIP, Bitmap.Config.ARGB_8888);
            boolean stop = false;
            try {
                g.start();
                for (int i = 0; i < total && !stop; i++) {
                    final int page = i;
                    g.page(o.paper, k.w - 2 * in);
                    try { raster(k, sheets.get(i % sheets.size()), strip, new int[k.w], (y, a) -> { tell(pr, page, total, y, k.h); adjust(o, a); g.line(a, in); }); }
                    catch (Cancelled x) { if (p.stuck()) throw x; stop = true; }
                    g.endPage();
                }
                g.end();
            } finally { strip.recycle(); }
            return stop;
        });
    }

    /** Sürücüsüz baskı: kablodan ya da Wi-Fi'dan. Biçimi yazıcının listesinden seçer. */
    private static void ipp(Context c, final Target t, Source src, Opt o, List<int[]> sheets, final Progress pr) throws IOException {
        Ipp.Reply caps;
        synchronized (WEB) { try (Http h = t.web(c)) { caps = Ipp.printer(h, t); } }
        final List<Object> fm = caps.all("document-format-supported");
        final String format = fm.isEmpty() || fm.contains("image/pwg-raster") ? "image/pwg-raster" : fm.contains("image/urf") ? "image/urf" : fm.contains("application/pdf") ? "application/pdf"
                : fm.contains("image/jpeg") && sheets.size() * o.copies == 1 ? "image/jpeg" : null;
        if (format == null) throw new IOException("Yazıcı sürücüsüz baskıyı desteklemiyor");
        int dpi = resolution(caps, format, o.quality == 2);
        Log2.add("IPP biçimi " + format + " " + dpi + " dpi");
        File f = new File(c.getCacheDir(), "baski.ipp");
        try {
            if (format.startsWith("image/p") || format.equals("image/urf")) {
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(f), 1 << 17)) { rasterFile(out, format.equals("image/urf"), dpi, src, o, sheets, pr, .3f, "Hazırlanıyor"); }
            } else {
                List<File> js = new java.util.ArrayList<>(), all = new java.util.ArrayList<>();
                try {
                    for (int i = 0; i < sheets.size(); i++) {
                        if (pr.cancelled()) throw new Cancelled();
                        pr.at(.3f * i / sheets.size(), "Hazırlanıyor");
                        File j = new File(c.getCacheDir(), "sayfa" + i + ".jpg"); js.add(j);
                        Bitmap b = full(src, o, sheets.get(i), 300);
                        try (OutputStream out = new FileOutputStream(j)) { b.compress(Bitmap.CompressFormat.JPEG, 92, out); } finally { b.recycle(); }
                    }
                    for (int i = 0; i < o.copies; i++) all.addAll(js);
                    int[] d = new int[all.size()]; java.util.Arrays.fill(d, 300);
                    if (format.equals("image/jpeg")) { f.delete(); if (!js.get(0).renameTo(f)) throw new IOException("Sayfa hazırlanamadı"); }
                    else Files.pdf(all, d, f);
                } finally { for (File j : js) j.delete(); }
            }
            String type = caps.has("media-type-supported", o.media.ipp) || caps.all("media-type-supported").isEmpty() ? o.media.ipp : null;
            // Kenar payını yazıcının bildirdiği değerlerden seç, yoksa işi reddedebilir
            int[] mm = new int[4];
            if (!o.bl()) for (int i = 0; i < 4; i++) {
                int least = Integer.MAX_VALUE;
                for (Object v : caps.all("media-" + Ipp.SIDES[i] + "-margin-supported")) if (v instanceof Integer && (Integer) v > 0) least = Math.min(least, (Integer) v);
                mm[i] = least == Integer.MAX_VALUE ? 300 : least;
            }
            String cm = o.color ? "color" : "monochrome";
            Ipp full = new Ipp(Ipp.PRINT_JOB, t.uri()).str(Ipp.NAME, "job-name", "Yazicim").str(Ipp.MIME, "document-format", format).group(2)
                    .mediaCol(Math.round(o.paper.mmW * 100), Math.round(o.paper.mmH * 100), type, mm).num(Ipp.ENUM, "print-quality", 3 + o.quality).str(Ipp.KEYWORD, "print-color-mode", cm);
            int st = send(c, t, full.done(), f, pr);
            // Bazı yazıcılar ayrıntılı kâğıt tanımını kabul etmez: yalın istekle yeniden dene
            if (st >= 0x0400 && st < 0x0500) { Log2.add("IPP " + Integer.toHexString(st) + ", yalın istek"); st = send(c, t, new Ipp(Ipp.PRINT_JOB, t.uri()).str(Ipp.NAME, "job-name", "Yazicim").str(Ipp.MIME, "document-format", format).group(2).str(Ipp.KEYWORD, "media", media(o.paper)).done(), f, pr); }
            if (st >= 0x0100) throw new IOException(st == 0x0507 || st == 0x0506 ? "Yazıcı şu an iş kabul etmiyor" : "Yazıcı işi reddetti (kod " + Integer.toHexString(st) + ")");
        } finally { f.delete(); }
    }
    private static int resolution(Ipp.Reply r, String format, boolean best) {
        List<Integer> l = new java.util.ArrayList<>();
        if (format.equals("image/pwg-raster")) for (Object o : r.all("pwg-raster-document-resolution-supported")) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)x(\\d+)dpi").matcher(String.valueOf(o)); if (m.matches() && m.group(1).equals(m.group(2))) l.add(Integer.parseInt(m.group(1))); }
        else if (format.equals("image/urf")) for (Object o : r.all("urf-supported")) if (String.valueOf(o).startsWith("RS")) for (String s : String.valueOf(o).substring(2).split("-")) try { l.add(Integer.parseInt(s)); } catch (NumberFormatException ignored) { }
        if (l.isEmpty()) return 300;
        if (best && l.contains(600)) return 600;
        for (int d : new int[]{360, 300, 600}) if (l.contains(d)) return d;
        java.util.Collections.sort(l);
        return l.get(0) <= 1200 ? l.get(0) : 300;
    }
    private static int send(Context c, Target t, byte[] head, File f, final Progress pr) throws IOException {
        final long len = head.length + f.length();
        final long[] sent = {0};
        synchronized (WEB) {
            try (Http h = t.web(c); java.io.InputStream in = new java.io.SequenceInputStream(new java.io.ByteArrayInputStream(head), new BufferedInputStream(new FileInputStream(f))) {
                @Override public int read(byte[] b, int off, int n) throws IOException {
                    if (pr.cancelled()) throw new Cancelled();
                    int r = super.read(b, off, n);
                    if (r > 0) { sent[0] += r; pr.at(.3f + .7f * sent[0] / len, "Yazdırılıyor"); }
                    return r;
                }
            }) {
                Http.Reply r = h.send("POST", t.path(), "application/ipp", in, len, null, 180000, ms -> { if (pr.cancelled()) throw new Cancelled(); if (ms > 8000) pr.at(-1, "Yazıcı bekletiyor, kâğıdı ve kapağı kontrol edin"); });
                if (r.code / 100 != 2) throw new IOException(r.code == 401 || r.code == 403 ? "Yazıcı şifre istiyor, bu uygulamadan basılamaz" : "Yazıcı işi almadı (HTTP " + r.code + ")");
                return Ipp.parse(r.body).status;
            }
        }
    }
    private static String num(float v) { return v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v); }

    // ---------- Bakım ----------
    static void nozzle(Context c) throws IOException { command(c, Escpr.nozzleCheck(Calendar.getInstance())); }
    static void clean(Context c) throws IOException { command(c, Escpr.headCleaning(Calendar.getInstance())); }
    private static void command(Context c, byte[] b) throws IOException {
        Target t = Target.require(c, null);
        if (!t.hasRaw() || !Caps.of(c, t).escpr()) throw new IOException("Bu işlem yalnız kabloyla bağlı Epson yazıcılarda yapılabilir. Diğer yazıcılarda yazıcının kendi menüsünden yapın.");
        synchronized (RAW) { try (Usb.UsbPipe p = t.raw(c)) { p.write(b, 0, b.length, null); } }
        Log2.add("Bakım komutu gönderildi (" + b.length + ")");
    }

    // ---------- Tarama ----------
    /** Alan 1/300 inç. Sonuç JPEG dosyasıdır. */
    static void scan(Context c, boolean color, int dpi, int x, int y, int w, int h, File out, ScanProto.Cancel cancel) throws IOException {
        Target t = Target.require(c, null);
        IOException first = null;
        int way = Opt.prefs(c).getInt("tarama", 0);     // 0 otomatik, 1 eSCL, 2 ESC/I-2
        if ((way != 2 || !t.hasScanner()) && t.hasWeb()) {
            synchronized (WEB) {
                try (Http web = t.scanWeb(c); OutputStream o = new FileOutputStream(out)) {
                    ScanProto.escl(web, color, dpi, x, y, w, h, o, cancel);
                    Log2.add("eSCL tarama tamam");
                } catch (ScanProto.Cancelled e) { throw e; }
                catch (IOException e) { Log2.err("eSCL", e); first = e; }
            }
            if (first == null) { check(out); return; }
        }
        if (way != 1 && t.hasScanner()) {
            try (Usb.UsbPipe p = t.scanner(c); OutputStream o = new BufferedOutputStream(new FileOutputStream(out))) {
                ScanProto.esci2(p, color, dpi, x, y, w, h, o, cancel);
                Log2.add("ESC/I-2 tarama tamam");
            } catch (ScanProto.Cancelled e) { throw e; }
            catch (IOException e) { Log2.err("ESC/I-2", e); throw first != null ? first : e; }
            check(out);
            return;
        }
        throw first != null ? first : new IOException(t instanceof Target.Cable ? "Bu yazıcı kabloyla sürücüsüz taramayı desteklemiyor. Wi-Fi'ı varsa Wi-Fi ile deneyin." : "Bu yazıcıda tarama bulunamadı");
    }
    private static void check(File f) throws IOException {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) throw new IOException("Tarama eksik geldi, yeniden deneyin");
    }

    /** Sorun olursa paylaşılacak rapor. */
    static String report(Context c) {
        StringBuilder s = new StringBuilder("Yazıcım " + BuildInfo.VERSION + "\n" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + " Android " + android.os.Build.VERSION.RELEASE + "\n\n");
        UsbDevice d = Usb.find(c);
        if (d == null) {
            s.append("Kabloyla bağlı yazıcı yok. USB aygıtları:\n");
            for (UsbDevice x : Usb.mgr(c).getDeviceList().values()) s.append(Usb.describe(x));
        } else {
            s.append(Usb.describe(d));
            if (Usb.allowed(c, d)) {
                if (Usb.raw(d) != null && !Jobs.busy()) synchronized (RAW) { try (Usb.UsbPipe p = Usb.open(c, d, Usb.raw(d))) { s.append("\nKimlik: ").append(p.deviceId().replaceAll("SN:[^;]*;", "")).append('\n'); } catch (Exception e) { s.append(e).append('\n'); } }
                if (Usb.ipp(d) != null) synchronized (WEB) {
                    try (Http h = new Target.Cable(d).web(c)) {
                        s.append("\nIPP:\n");
                        for (java.util.Map.Entry<String, List<Object>> e : Ipp.printer(h, new Target.Cable(d)).a.entrySet()) {
                            if (e.getKey().matches(".*(uuid|serial|device-id|dns|uri|wifi|network|geo|location|media-col-(database|ready)).*")) continue;
                            String v = e.getValue().toString();
                            s.append("  ").append(e.getKey()).append(" = ").append(v.length() > 400 ? v.substring(0, 400) + "…" : v).append('\n');
                        }
                        String caps = h.get("/eSCL/ScannerCapabilities").text();
                        caps = caps.replaceAll("<([^>/]*(UUID|SerialNumber))>[^<]*<", "<$1><");
                        s.append("\neSCL:\n").append(caps, 0, Math.min(3000, caps.length())).append('\n');
                    } catch (Exception e) { s.append("IPP hatası: ").append(e).append('\n'); }
                }
                if (d.getVendorId() == Usb.EPSON && Usb.raw(d) != null && !Jobs.busy()) synchronized (RAW) {
                    try (Usb.UsbPipe p = Usb.open(c, d, Usb.raw(d))) { byte[] b = D4.status(p); s.append("\nST2: "); for (int i = 0; i < Math.min(b.length, 200); i++) s.append(String.format("%02x ", b[i])); s.append('\n'); }
                    catch (Exception e) { s.append("D4: ").append(e).append('\n'); }
                }
            } else s.append("USB izni verilmemiş\n");
        }
        Target sel = Target.current(c);
        if (sel instanceof Target.Net) {
            s.append("\nWi-Fi yazıcısı: ").append(sel.name()).append('\n');
            synchronized (WEB) { try (Http h = sel.web(c)) {
                Ipp.Reply r = Ipp.printer(h, sel);
                for (String k : new String[]{"document-format-supported", "urf-supported", "pwg-raster-document-resolution-supported", "media-supported", "media-type-supported", "color-supported", "marker-names", "marker-levels", "marker-colors", "printer-state-reasons", "media-bottom-margin-supported"}) s.append("  ").append(k).append(" = ").append(r.all(k)).append('\n');
            } catch (Exception e) { s.append(e).append('\n'); } }
        }
        return s.append("\nGünlük:\n").append(Log2.text()).toString();
    }
}
