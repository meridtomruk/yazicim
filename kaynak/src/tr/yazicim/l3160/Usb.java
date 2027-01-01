package tr.yazicim.l3160;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbRequest;
import android.os.Build;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Yazıcıyı USB'de bulur, izin ister ve baskı/tarama/IPP hatlarını açar. */
final class Usb {
    static final int EPSON = 0x04B8;
    static final String ACTION_PERMISSION = "tr.yazicim.l3160.USB_IZIN";

    static UsbManager mgr(Context c) { return (UsbManager) c.getSystemService(Context.USB_SERVICE); }

    static UsbDevice find(Context c) {
        UsbManager m = mgr(c);
        if (m == null) return null;
        for (UsbDevice d : m.getDeviceList().values()) if (raw(d) != null || ipp(d) != null) return d;
        return null;
    }
    static boolean allowed(Context c, UsbDevice d) { return d != null && mgr(c).hasPermission(d); }

    static void ask(Context c, UsbDevice d) {
        Intent i = new Intent(ACTION_PERMISSION).setPackage(c.getPackageName());
        int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        mgr(c).requestPermission(d, PendingIntent.getBroadcast(c, 0, i, f));
    }

    static void register(Context c, BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(r, f);
    }
    static IntentFilter filter() {
        IntentFilter f = new IntentFilter(ACTION_PERMISSION);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        return f;
    }

    /** Arka planda çağrılır: izin yoksa pencereyi açar ve yanıtı bekler. */
    static UsbDevice require(Context c, int waitSeconds) throws IOException {
        UsbDevice d = find(c);
        if (d == null) throw new IOException("Yazıcı bulunamadı. USB kablosunu ve yazıcının açık olduğunu kontrol edin.");
        if (allowed(c, d)) return d;
        final CountDownLatch l = new CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent i) { if (ACTION_PERMISSION.equals(i.getAction())) l.countDown(); }
        };
        register(c, r, filter());
        try {
            ask(c, d);
            for (int i = 0; i < waitSeconds * 2 && !allowed(c, d); i++) if (l.await(500, TimeUnit.MILLISECONDS)) break;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        finally { c.unregisterReceiver(r); }
        if (!allowed(c, d)) throw new IOException("USB izni verilmedi. Uygulamayı açıp izin verin.");
        return d;
    }

    // ---- Arayüz seçimi ----
    private static UsbEndpoint ep(UsbInterface f, int dir) {
        for (int i = 0; i < f.getEndpointCount(); i++) {
            UsbEndpoint e = f.getEndpoint(i);
            if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK && e.getDirection() == dir) return e;
        }
        return null;
    }
    private static boolean both(UsbInterface f) { return ep(f, UsbConstants.USB_DIR_IN) != null && ep(f, UsbConstants.USB_DIR_OUT) != null; }

    /** ESC/P-R verisinin gittiği klasik yazıcı arayüzü. */
    static UsbInterface raw(UsbDevice d) {
        UsbInterface best = null;
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            if (f.getInterfaceClass() != UsbConstants.USB_CLASS_PRINTER || f.getInterfaceProtocol() == 4) continue;
            if (ep(f, UsbConstants.USB_DIR_OUT) == null) continue;
            if (best == null || f.getInterfaceProtocol() == 2 && best.getInterfaceProtocol() != 2) best = f;
        }
        return best;
    }
    /** Yazıcının kendi tarama arayüzü (ESC/I-2). */
    static UsbInterface scanner(UsbDevice d) {
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            if (f.getInterfaceClass() == 255 && f.getInterfaceSubclass() == 255 && f.getAlternateSetting() == 0 && both(f)) return f;
        }
        return null;
    }
    /** IPP-over-USB arayüzü; baskı ve tarama arayüzleriyle çakışmayan tercih edilir. */
    static UsbInterface ipp(UsbDevice d) {
        UsbInterface raw = raw(d), sc = scanner(d), best = null;
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            if (f.getInterfaceClass() != UsbConstants.USB_CLASS_PRINTER || f.getInterfaceProtocol() != 4 || !both(f)) continue;
            boolean clash = raw != null && raw.getId() == f.getId() || sc != null && sc.getId() == f.getId();
            if (best == null || !clash) best = f;
        }
        return best;
    }

    static UsbPipe open(Context c, UsbDevice d, UsbInterface f) throws IOException {
        if (f == null) throw new IOException("Yazıcı bu bağlantı türünü desteklemiyor");
        IOException last = null;
        for (int i = 0; i < 3; i++) {
            try { return new UsbPipe(mgr(c), d, f); }
            catch (IOException e) { last = e; ScanProto.pause(400); }
        }
        throw last;
    }

    static String describe(UsbDevice d) {
        StringBuilder s = new StringBuilder(String.format("%04x:%04x %s\n", d.getVendorId(), d.getProductId(), d.getProductName()));
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            s.append(String.format("  arayüz %d/%d  %02x:%02x:%02x ", f.getId(), f.getAlternateSetting(), f.getInterfaceClass(), f.getInterfaceSubclass(), f.getInterfaceProtocol()));
            for (int k = 0; k < f.getEndpointCount(); k++) {
                UsbEndpoint e = f.getEndpoint(k);
                s.append(String.format(" [%02x tür%d %d]", e.getAddress(), e.getType(), e.getMaxPacketSize()));
            }
            s.append('\n');
        }
        return s.toString();
    }

    /** Bir USB arayüzü üzerinden bulk okuma/yazma. Zaman aşımı veri kaybettirmez: bekleyen istek sürer. */
    static final class UsbPipe implements Pipe {
        private static final int CHUNK = 16384;
        private final UsbDeviceConnection conn;
        private final UsbInterface face;
        private final UsbRequest inReq, outReq;
        private final ByteBuffer inBuf = ByteBuffer.allocateDirect(CHUNK), outBuf = ByteBuffer.allocateDirect(CHUNK);
        private boolean inPending, inReady, outPending, closed;

        UsbPipe(UsbManager m, UsbDevice d, UsbInterface f) throws IOException {
            conn = m.openDevice(d);
            if (conn == null) throw new IOException("Yazıcıya bağlanılamadı");
            face = f;
            if (!conn.claimInterface(f, true)) { conn.close(); throw new IOException("Yazıcı başka bir uygulama tarafından kullanılıyor"); }
            boolean alts = false;
            for (int i = 0; i < d.getInterfaceCount(); i++) if (d.getInterface(i).getId() == f.getId() && d.getInterface(i).getAlternateSetting() != 0) alts = true;
            if (alts && !conn.setInterface(f)) { conn.releaseInterface(f); conn.close(); throw new IOException("Yazıcı kanalı seçilemedi"); }
            UsbEndpoint in = ep(f, UsbConstants.USB_DIR_IN), out = ep(f, UsbConstants.USB_DIR_OUT);
            outReq = new UsbRequest();
            inReq = in == null ? null : new UsbRequest();
            if (!outReq.initialize(conn, out) || inReq != null && !inReq.initialize(conn, in)) { close(); throw new IOException("USB kanalı açılamadı"); }
        }

        /** Tamamlanan bir isteği işler. @return süre dolduysa false */
        private boolean pump(int ms) throws IOException {
            UsbRequest r;
            try { r = conn.requestWait(Math.max(1, ms)); }
            catch (TimeoutException e) { return false; }
            if (r == null) throw new IOException("USB bağlantısı koptu");
            if (r == inReq) { inPending = false; inReady = true; inBuf.flip(); }
            else if (r == outReq) outPending = false;
            return true;
        }

        @Override public synchronized void write(byte[] b, int off, int len, Watch w) throws IOException {
            while (len > 0) {
                int n = Math.min(len, CHUNK);
                outBuf.clear();
                outBuf.put(b, off, n);
                outBuf.flip();
                if (!outReq.queue(outBuf)) throw new IOException("Yazıcıya veri gönderilemedi (kablo çıkmış olabilir)");
                outPending = true;
                long t0 = System.currentTimeMillis();
                while (outPending) {
                    if (pump(500)) continue;
                    long st = System.currentTimeMillis() - t0;
                    if (w != null) w.waiting(st);
                    else if (st > 20000) throw new java.net.SocketTimeoutException("Yazıcı veriyi almadı");
                }
                if (outBuf.position() < n) throw new IOException("Veri gönderimi yarıda kesildi");
                off += n; len -= n;
            }
        }

        @Override public synchronized int read(byte[] b, int off, int len, int timeoutMs) throws IOException {
            if (inReq == null) return 0;
            long end = System.currentTimeMillis() + timeoutMs;
            while (true) {
                if (inReady) {
                    int n = Math.min(len, inBuf.remaining());
                    inBuf.get(b, off, n);
                    if (!inBuf.hasRemaining()) inReady = false;
                    if (n > 0) return n;
                    // Boş paket: süre dolana dek yeniden dene
                    if (System.currentTimeMillis() >= end) return 0;
                    ScanProto.pause(5);
                }
                if (!inPending) {
                    inBuf.clear();
                    if (!inReq.queue(inBuf)) throw new IOException("Yazıcıdan okunamadı (kablo çıkmış olabilir)");
                    inPending = true;
                }
                long left = end - System.currentTimeMillis();
                if (left <= 0 || !pump((int) left)) return 0;
            }
        }

        String deviceId() {
            byte[] b = new byte[1024];
            int n = conn.controlTransfer(0xA1, 0, 0, face.getId() << 8 | face.getAlternateSetting(), b, b.length, 2000);
            return n > 2 ? new String(b, 2, n - 2, java.nio.charset.StandardCharsets.ISO_8859_1) : "";
        }
        /** Yarım kalan işi yazıcının belleğinden siler. */
        boolean softReset() { return conn.controlTransfer(0x21, 2, 0, face.getId(), null, 0, 3000) >= 0; }

        /** Yazıcı veriyi almıyorsa (kâğıt bitti vb.) true. */
        boolean stuck() { return outPending; }

        void cancelPending() {
            if (outPending) outReq.cancel();
            if (inPending) inReq.cancel();
            for (int i = 0; i < 6 && (outPending || inPending); i++) {
                try { if (!pump(200)) break; } catch (Exception e) { break; }
            }
        }
        @Override public synchronized void close() {
            if (closed) return;
            closed = true;
            cancelPending();
            if (inReq != null) inReq.close();
            outReq.close();
            conn.releaseInterface(face);
            conn.close();
        }
    }
}
