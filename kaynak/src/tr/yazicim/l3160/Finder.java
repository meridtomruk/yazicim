package tr.yazicim.l3160;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Aynı Wi-Fi'daki yazıcıları bulur (AirPrint ve Mopria'nın kullandığı duyuru). */
final class Finder {
    interface Found { void list(java.util.List<Target.Net> l); }
    private final Context c; private final NsdManager m; private final Found cb; private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Target.Net> nets = new LinkedHashMap<>(); private final Map<String, Integer> scan = new LinkedHashMap<>();
    private final ArrayDeque<NsdServiceInfo> queue = new ArrayDeque<>(); private boolean resolving, on;
    private NsdManager.DiscoveryListener a, b;

    Finder(Context c, Found cb) { this.c = c.getApplicationContext(); this.cb = cb; m = (NsdManager) c.getSystemService(Context.NSD_SERVICE); }

    void start() { if (on || m == null) return; on = true; a = listen("_ipp._tcp"); b = listen("_uscan._tcp"); }
    void stop() {
        if (!on) return;
        on = false; queue.clear();
        for (NsdManager.DiscoveryListener l : new NsdManager.DiscoveryListener[]{a, b}) if (l != null) try { m.stopServiceDiscovery(l); } catch (Exception ignored) { }
    }
    private NsdManager.DiscoveryListener listen(final String type) {
        NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo i) { ui.post(() -> { if (on) { queue.add(i); next(); } }); }
            @Override public void onServiceLost(NsdServiceInfo i) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onStartDiscoveryFailed(String t, int e) { Log2.add("Wi-Fi arama başlamadı " + t + " " + e); }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
        };
        try { m.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l); return l; }
        catch (Exception e) { Log2.err("Wi-Fi arama", e); return null; }
    }
    private void next() {
        if (resolving || !on) return;
        NsdServiceInfo i = queue.poll();
        if (i == null) return;
        resolving = true;
        try {
            m.resolveService(i, new NsdManager.ResolveListener() {
                @Override public void onResolveFailed(NsdServiceInfo x, int e) { ui.post(() -> { resolving = false; next(); }); }
                @Override public void onServiceResolved(NsdServiceInfo x) { ui.post(() -> { resolving = false; if (on) take(x); next(); }); }
            });
        } catch (Exception e) { resolving = false; }
    }
    private static String txt(NsdServiceInfo x, String k) { byte[] v = x.getAttributes().get(k); return v == null ? "" : new String(v, StandardCharsets.UTF_8).trim(); }
    private void take(NsdServiceInfo x) {
        if (x.getHost() == null) return;
        String h = x.getHost().getHostAddress();
        if (h == null || h.startsWith("fe80")) return;
        if (String.valueOf(x.getServiceType()).contains("uscan")) scan.put(h, x.getPort());
        else {
            String n = txt(x, "ty"), p = txt(x, "rp");
            if (n.isEmpty()) n = x.getServiceName();
            nets.put(h, new Target.Net(h, x.getPort(), p.isEmpty() ? "ipp/print" : p, 0, Target.tidy("", n)));
        }
        java.util.List<Target.Net> l = new java.util.ArrayList<>();
        for (Target.Net n : nets.values()) { Integer s = scan.get(n.host); if (s != null) n.scanPort = s; l.add(n); }
        // Kayıtlı yazıcının adresi değiştiyse güncelle
        for (Target.Net o : Target.saved(c)) for (Target.Net n : l) if (o.id().equals(n.id()) && !o.line().equals(n.line())) Target.add(c, n);
        cb.list(l);
    }
}
