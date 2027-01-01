package tr.yazicim.l3160;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tarama protokolleri: eSCL (sürücüsüz tarama) ve ESC/I-2 (Epson'un kendi dili). İkisi de JPEG üretir. */
final class ScanProto {
    interface Cancel { boolean cancelled(); }
    static final class Cancelled extends IOException { Cancelled() { super("İptal edildi"); } }

    // ---------------- eSCL ----------------
    /** Alan 1/300 inç cinsindendir. */
    static void escl(Http h, boolean color, int dpi, int x, int y, int w, int hh, OutputStream out, Cancel c) throws IOException {
        String caps = h.get("/eSCL/ScannerCapabilities").text();
        boolean ext = caps.contains("DocumentFormatExt");
        dpi = nearestDpi(caps, dpi);
        int mw = max(caps, "MaxWidth", 2550), mh = max(caps, "MaxHeight", 3508);
        w = Math.min(w, mw - x); hh = Math.min(hh, mh - y);
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<scan:ScanSettings xmlns:pwg=\"http://www.pwg.org/schemas/2010/12/sm\" xmlns:scan=\"http://schemas.hp.com/imaging/escl/2011/05/03\">"
                + "<pwg:Version>2.0</pwg:Version><pwg:ScanRegions><pwg:ScanRegion>"
                + "<pwg:ContentRegionUnits>escl:ThreeHundredthsOfInches</pwg:ContentRegionUnits>"
                + "<pwg:XOffset>" + x + "</pwg:XOffset><pwg:YOffset>" + y + "</pwg:YOffset>"
                + "<pwg:Width>" + w + "</pwg:Width><pwg:Height>" + hh + "</pwg:Height></pwg:ScanRegion></pwg:ScanRegions>"
                + "<pwg:InputSource>Platen</pwg:InputSource><scan:ColorMode>" + (color ? "RGB24" : "Grayscale8") + "</scan:ColorMode>"
                + "<pwg:DocumentFormat>image/jpeg</pwg:DocumentFormat>" + (ext ? "<scan:DocumentFormatExt>image/jpeg</scan:DocumentFormatExt>" : "")
                + "<scan:XResolution>" + dpi + "</scan:XResolution><scan:YResolution>" + dpi + "</scan:YResolution></scan:ScanSettings>";
        Http.Reply r = null;
        for (int i = 0; i < 20; i++) {
            if (c.cancelled()) throw new Cancelled();
            r = h.post("/eSCL/ScanJobs", "text/xml", xml.getBytes(StandardCharsets.UTF_8), 60000);
            if (r.code != 503) break;
            pause(1000);
        }
        if (r.code != 201 || r.get("location") == null) throw new IOException("Tarama başlatılamadı (eSCL " + r.code + ")");
        String job = r.get("location");
        if (job.startsWith("http")) job = URI.create(job).getRawPath();
        if (!job.startsWith("/")) job = "/eSCL/ScanJobs/" + job;
        if (job.endsWith("/")) job = job.substring(0, job.length() - 1);
        try {
            for (int i = 0; ; i++) {
                if (c.cancelled()) throw new Cancelled();
                BufferedOutputStream bo = new BufferedOutputStream(new CancelStream(out, c), 65536);
                r = h.send("GET", job + "/NextDocument", null, null, 0, bo, 180000, null);
                bo.flush();
                if (r.code == 200) return;
                if (r.code != 503 || i > 60) throw new IOException("Görüntü alınamadı (eSCL " + r.code + ")");
                pause(1000);
            }
        } finally {
            try { h.delete(job); } catch (IOException ignored) { }
        }
    }
    private static final class CancelStream extends java.io.FilterOutputStream {
        final Cancel c; CancelStream(OutputStream o, Cancel c) { super(o); this.c = c; }
        @Override public void write(byte[] b, int o, int l) throws IOException { if (c.cancelled()) throw new Cancelled(); out.write(b, o, l); }
    }
    static int max(String xml, String tag, int def) {
        Matcher m = Pattern.compile("<(?:\\w+:)?" + tag + ">\\s*(\\d+)").matcher(xml);
        int v = 0; while (m.find()) v = Math.max(v, Integer.parseInt(m.group(1)));
        return v == 0 ? def : v;
    }
    static int nearestDpi(String xml, int want) {
        Matcher m = Pattern.compile("<(?:\\w+:)?XResolution>\\s*(\\d+)").matcher(xml);
        int best = 0;
        while (m.find()) { int v = Integer.parseInt(m.group(1)); if (best == 0 || Math.abs(v - want) < Math.abs(best - want)) best = v; }
        return best == 0 ? want : best;
    }
    static void pause(int ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    // ---------------- ESC/I-2 ----------------
    private static final class Esci {
        final Pipe p; final byte[] head = new byte[64]; byte[] data = new byte[0];
        Esci(Pipe p) { this.p = p; }
        void send(byte[] b) throws IOException { p.write(b, 0, b.length, null); }
        void recv(byte[] b, int n, int ms) throws IOException {
            int k = 0;
            while (k < n) { int r = p.read(b, k, n - k, ms); if (r <= 0) throw new java.net.SocketTimeoutException("Tarayıcı yanıt vermedi"); k += r; }
        }
        String cmd(String name, byte[] param, int ms) throws IOException {
            int n = param == null ? 0 : param.length;
            send(String.format(java.util.Locale.ROOT, "%sx%07x", name, n).getBytes(StandardCharsets.US_ASCII));
            if (n > 0) send(param);
            recv(head, 64, ms);
            String s = new String(head, StandardCharsets.ISO_8859_1);
            if (!s.startsWith(name + "x")) throw new IOException("Tarayıcı komutu reddetti: " + s.substring(0, 12));
            int more = Integer.parseInt(s.substring(5, 12).trim(), 16);
            data = new byte[more];
            if (more > 0) recv(data, more, ms);
            return s.substring(12);
        }
    }
    private static final byte[] LUT = lut();
    /** L3150/L3160 ailesi için beyaz-siyah dengesi eğrisi (SANE tablosuna uydurulmuştur). */
    private static byte[] lut() {
        byte[] t = new byte[256];
        for (int i = 0; i < 256; i++) {
            double v = i < 40 ? 0 : Math.pow(Math.min(1.0, (i - 39) / 186.0), 0.85) * 255;
            t[i] = (byte) Math.max(0, Math.min(255, (int) Math.round(v)));
        }
        return t;
    }

    static void esci2(Pipe pipe, boolean color, int dpi, int x, int y, int w, int h, OutputStream out, Cancel c) throws IOException {
        Esci e = new Esci(pipe);
        byte[] one = new byte[1];
        while (pipe.read(new byte[4096], 0, 4096, 60) > 0) { }
        e.send(new byte[]{0x1C, 'X'});
        e.recv(one, 1, 4000);
        if (one[0] != 6) throw new IOException("Tarayıcı meşgul");
        boolean started = false;
        try {
            for (int i = 0; ; i++) {
                String s = e.cmd("INFO", null, 10000);
                if (!s.contains("#nrdBUSY")) break;
                if (i > 15 || c.cancelled()) throw new IOException("Tarayıcı meşgul");
                pause(2000);
            }
            e.cmd("CAPA", null, 10000);
            java.io.ByteArrayOutputStream q = new java.io.ByteArrayOutputStream();
            String res = dpi > 999 ? String.format(java.util.Locale.ROOT, "#RSMi%07d#RSSi%07d", dpi, dpi) : String.format(java.util.Locale.ROOT, "#RSMd%03d#RSSd%03d", dpi, dpi);
            int pw = (w * dpi / 300) & ~7, ph = h * dpi / 300;
            q.write(("#FB " + (color ? "#COLC024" : "#COLM008") + "#FMTJPG #JPGd090#GMMUG18" + res + "#BSZi1048576"
                    + String.format(java.util.Locale.ROOT, "#ACQi%07di%07di%07di%07d", x * dpi / 300, y * dpi / 300, pw, ph)).getBytes(StandardCharsets.US_ASCII));
            for (String ch : color ? new String[]{"RED ", "GRN ", "BLU "} : new String[]{"MONO"}) {
                q.write(("#GMT" + ch + "h100").getBytes(StandardCharsets.US_ASCII)); q.write(LUT);
            }
            if (e.cmd("PARA", q.toByteArray(), 10000).contains("#parFAIL")) throw new IOException("Tarama ayarı kabul edilmedi");
            e.cmd("TRDT", null, 20000);
            started = true;
            long got = 0;
            while (true) {
                if (c.cancelled()) { e.cmd("CAN ", null, 20000); throw new Cancelled(); }
                String s = e.cmd("IMG ", null, 120000);
                if (s.contains("#err")) throw new IOException("Tarayıcı hatası" + (s.contains("OPN") ? ": kapak açık" : ""));
                if (s.contains("#atnCAN")) throw new Cancelled();
                out.write(e.data); got += e.data.length;
                if (s.contains("#pen") || s.contains("#lftd000")) break;
            }
            if (got == 0) throw new IOException("Tarayıcı görüntü göndermedi");
        } finally {
            try { e.cmd("FIN ", null, 20000); } catch (IOException ignored) { }
        }
    }
}
