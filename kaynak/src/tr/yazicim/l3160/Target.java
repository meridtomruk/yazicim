package tr.yazicim.l3160;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Kullanılan yazıcı: kabloyla takılı olan ya da kayıtlı bir Wi-Fi yazıcısı. */
abstract class Target {
    static final String USB = "epson-usb";   // eski sürümle aynı kalmalı: Android son seçilen yazıcıyı bununla hatırlar

    abstract String id();
    /** Özelliklerin saklandığı ad. */
    abstract String key();
    abstract String name();
    abstract String how();
    abstract boolean epson();
    boolean ready(Context c) { return true; }
    boolean hasRaw() { return false; }
    boolean hasScanner() { return false; }
    abstract boolean hasWeb();
    abstract Http web(Context c) throws IOException;
    Http scanWeb(Context c) throws IOException { return web(c); }
    Usb.UsbPipe raw(Context c) throws IOException { throw new IOException("Bu işlem için yazıcıyı kabloyla bağlayın"); }
    Usb.UsbPipe scanner(Context c) throws IOException { throw new IOException("Bu işlem için yazıcıyı kabloyla bağlayın"); }
    String path() { return "/ipp/print"; }
    String uri() { return "ipp://" + Http.HOST + path(); }

    /** Kablo takılıysa o, değilse seçili Wi-Fi yazıcısı. */
    static Target current(Context c) {
        UsbDevice d = Usb.find(c);
        if (d != null) return new Cable(d);
        String id = Opt.prefs(c).getString("secili", "");
        for (Net n : saved(c)) if (n.id().equals(id)) return n;
        return null;
    }
    static Target byId(Context c, String id) {
        if (id == null) return current(c);
        if (id.equals(USB)) { UsbDevice d = Usb.find(c); return d == null ? null : new Cable(d); }
        for (Net n : saved(c)) if (n.id().equals(id)) return n;
        return null;
    }
    /** İş başlamadan: yazıcı var mı, izin var mı? */
    static Target require(Context c, String id) throws IOException {
        Target t = byId(c, id);
        if (t == null) throw new IOException(USB.equals(id) ? "Yazıcı bulunamadı. Kabloyu ve yazıcının açık olduğunu kontrol edin." : "Yazıcı seçilmedi. Kabloyu takın ya da Yazıcı seç bölümünden bir Wi-Fi yazıcısı seçin.");
        if (t instanceof Cable) return new Cable(Usb.require(c, 60));
        return t;
    }

    static List<Net> saved(Context c) {
        List<Net> l = new ArrayList<>();
        for (String s : Opt.prefs(c).getString("wifi", "").split("\n")) { Net n = Net.parse(s); if (n != null) l.add(n); }
        return l;
    }
    private static void store(Context c, List<Net> l) {
        StringBuilder s = new StringBuilder();
        for (Net n : l) s.append(n.line()).append('\n');
        Opt.prefs(c).edit().putString("wifi", s.toString()).apply();
    }
    static synchronized void add(Context c, Net n) {
        List<Net> l = saved(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id().equals(n.id())) l.remove(i);
        l.add(n); store(c, l);
    }
    static synchronized void remove(Context c, Net n) {
        List<Net> l = saved(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id().equals(n.id())) l.remove(i);
        store(c, l);
    }
    static void select(Context c, Net n) { add(c, n); Opt.prefs(c).edit().putString("secili", n.id()).apply(); }

    static String tidy(String maker, String product) {
        String p = product == null ? "" : product.trim(), m = maker == null ? "" : maker.trim();
        m = m.replaceAll("(?i)hewlett[- ]packard", "HP").replaceAll("(?i),? ?(inc|corp|co|ltd)\\.?.*$", "").trim();
        if (m.equalsIgnoreCase("EPSON")) m = "Epson";
        p = p.replaceAll("(?i)EPSON", "Epson").replaceAll("(?i) ?series$", "").replaceAll("(?i)hewlett[- ]packard", "HP").trim();
        if (p.toLowerCase(Locale.ROOT).startsWith("usb") || p.isEmpty()) p = "yazıcı";
        return m.isEmpty() || p.toLowerCase(Locale.ROOT).startsWith(m.toLowerCase(Locale.ROOT)) ? p : m + " " + p;
    }

    // ---------------- Kablo ----------------
    static final class Cable extends Target {
        final UsbDevice d;
        Cable(UsbDevice d) { this.d = d; }
        @Override String id() { return USB; }
        @Override String key() { return String.format(Locale.ROOT, "usb.%04x.%04x", d.getVendorId(), d.getProductId()); }
        @Override String name() { return tidy(epson() ? "Epson" : d.getManufacturerName(), d.getProductName()); }
        @Override String how() { return "kabloyla bağlı"; }
        @Override boolean epson() { return d.getVendorId() == Usb.EPSON; }
        @Override boolean ready(Context c) { return Usb.allowed(c, d); }
        @Override boolean hasRaw() { return Usb.raw(d) != null; }
        @Override boolean hasWeb() { return Usb.ipp(d) != null; }
        @Override boolean hasScanner() { return epson() && Usb.scanner(d) != null; }
        @Override Http web(Context c) throws IOException { return new Http(Usb.open(c, d, Usb.ipp(d)), Http.HOST); }
        @Override Usb.UsbPipe raw(Context c) throws IOException { return Usb.open(c, d, Usb.raw(d)); }
        @Override Usb.UsbPipe scanner(Context c) throws IOException { return Usb.open(c, d, Usb.scanner(d)); }
    }

    // ---------------- Wi-Fi ----------------
    static final class Net extends Target {
        final String host, path, name; final int port; int scanPort;
        Net(String host, int port, String path, int scanPort, String name) { this.host = host; this.port = port; this.path = path.startsWith("/") ? path : "/" + path; this.scanPort = scanPort; this.name = name; }
        static Net parse(String s) {
            String[] a = s.split("\t", -1);
            if (a.length != 5) return null;
            try { return new Net(a[0], Integer.parseInt(a[1]), a[2], Integer.parseInt(a[3]), a[4]); } catch (NumberFormatException e) { return null; }
        }
        String line() { return host + "\t" + port + "\t" + path + "\t" + scanPort + "\t" + name.replaceAll("[\t\n]", " "); }
        /** Ada bağlıdır: modem yazıcıya yeni adres verse de aynı yazıcı sayılır. */
        @Override String id() { return "wifi:" + name; }
        @Override String key() { return "wifi." + name; }
        @Override String name() { return name; }
        @Override String how() { return "Wi-Fi ile bağlı"; }
        @Override boolean epson() { return name.toLowerCase(Locale.ROOT).contains("epson"); }
        @Override boolean hasWeb() { return true; }
        @Override String path() { return path; }
        @Override String uri() { return "ipp://" + host(port) + path; }
        private String host(int p) { return (host.contains(":") ? "[" + host + "]" : host) + ":" + p; }
        private Http open(Context c, int p) throws IOException { return new Http(new Tcp(c, host, p), host(p)); }
        @Override Http web(Context c) throws IOException { return open(c, port); }
        @Override Http scanWeb(Context c) throws IOException {
            IOException last = null;
            for (int p : scanPort > 0 ? new int[]{scanPort, 80, port} : new int[]{80, port, 8080}) {
                try (Http h = open(c, p)) { if (h.get("/eSCL/ScannerCapabilities").code == 200) { scanPort = p; h.close(); return open(c, p); } }
                catch (IOException e) { last = e; }
            }
            throw new IOException("Bu yazıcıda Wi-Fi'dan tarama bulunamadı", last);
        }
    }

    /** Ağ üzerinden bayt hattı. Yazma beklerken iptal edilebilir. */
    static final class Tcp implements Pipe {
        private final SocketChannel ch; private final Selector sel; private final SelectionKey key;
        Tcp(Context c, String host, int port) throws IOException {
            ch = SocketChannel.open();
            try {
                bind(c, ch);
                ch.configureBlocking(false);
                sel = Selector.open();
                key = ch.register(sel, SelectionKey.OP_CONNECT);
                if (!ch.connect(new InetSocketAddress(host, port))) {
                    if (!wait(SelectionKey.OP_CONNECT, 5000) || !ch.finishConnect()) throw new IOException("Yazıcıya ulaşılamadı");
                }
            } catch (IOException e) { ch.close(); throw e.getMessage() != null && e.getMessage().startsWith("Yazıcıya") ? e : new IOException("Yazıcıya ulaşılamadı. Yazıcı açık mı, telefonla aynı Wi-Fi'da mı?", e); }
            catch (RuntimeException e) { ch.close(); throw new IOException("Yazıcı adresi geçersiz", e); }
        }
        /** İnternetsiz Wi-Fi'da Android mobil veriye kayabilir; yerel yazıcı için Wi-Fi seçilir. */
        private static void bind(Context c, SocketChannel ch) {
            try {
                ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                for (Network n : m.getAllNetworks()) {
                    NetworkCapabilities k = m.getNetworkCapabilities(n);
                    if (k != null && !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || k.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) { n.bindSocket(ch.socket()); return; }
                }
            } catch (Exception e) { Log2.err("Ağ seçimi", e); }
        }
        private boolean wait(int op, int ms) throws IOException {
            key.interestOps(op);
            sel.selectedKeys().clear();
            return sel.select(Math.max(1, ms)) > 0;
        }
        @Override public void write(byte[] b, int off, int len, Watch w) throws IOException {
            ByteBuffer o = ByteBuffer.wrap(b, off, len);
            long t0 = System.currentTimeMillis();
            while (o.hasRemaining()) {
                if (ch.write(o) > 0) { t0 = System.currentTimeMillis(); continue; }
                if (wait(SelectionKey.OP_WRITE, 500)) continue;
                long st = System.currentTimeMillis() - t0;
                if (w != null) w.waiting(st); else if (st > 20000) throw new java.net.SocketTimeoutException("Yazıcı veriyi almadı");
            }
        }
        @Override public int read(byte[] b, int off, int len, int ms) throws IOException {
            ByteBuffer i = ByteBuffer.wrap(b, off, len);
            long end = System.currentTimeMillis() + ms;
            while (true) {
                int n = ch.read(i);
                if (n > 0) return n;
                if (n < 0) throw new java.io.EOFException("Yazıcı bağlantıyı kapattı");
                long left = end - System.currentTimeMillis();
                if (left <= 0) return 0;
                wait(SelectionKey.OP_READ, (int) left);
            }
        }
        @Override public void close() { try { sel.close(); } catch (Exception ignored) { } try { ch.close(); } catch (Exception ignored) { } }
    }
}
