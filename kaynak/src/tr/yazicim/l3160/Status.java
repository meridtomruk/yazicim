package tr.yazicim.l3160;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Yazıcının anlık durumu. */
final class Status {
    enum State { NONE, NO_PERMISSION, READY, BUSY, PROBLEM, UNKNOWN }
    State state = State.UNKNOWN;
    String message = "";
    String model = "";
    List<Supply> ink = new ArrayList<>();
    boolean hasInk() { for (Supply i : ink) if (i.level >= 0) return true; return false; }

    static Status of(State s, String m) { Status x = new Status(); x.state = s; x.message = m; return x; }

    static Status fromIpp(Ipp.Reply r) {
        Status s = new Status();
        int st = r.num("printer-state", 0);
        s.state = st == 3 ? State.READY : st == 4 ? State.BUSY : st == 5 ? State.PROBLEM : State.UNKNOWN;
        s.message = st == 3 ? "Hazır" : st == 4 ? "Çalışıyor" : st == 5 ? "Yazıcı durdu" : "Bağlı";
        for (Object o : r.all("printer-state-reasons")) {
            String t = reason(String.valueOf(o));
            if (t == null) continue;
            s.message = t;
            if (!String.valueOf(o).endsWith("-report") && !String.valueOf(o).contains("low")) s.state = State.PROBLEM;
            break;
        }
        List<Object> lv = r.all("marker-levels"), nm = r.all("marker-names"), cl = r.all("marker-colors"), tp = r.all("marker-types");
        Supply[] main = new Supply[4]; List<Supply> more = new ArrayList<>();
        for (int i = 0; i < lv.size(); i++) {
            if (!(lv.get(i) instanceof Integer)) continue;
            int v = (Integer) lv.get(i); v = v < 0 || v > 100 ? -1 : v;
            String n = String.valueOf(i < nm.size() ? nm.get(i) : "").toLowerCase(Locale.ROOT), t = String.valueOf(i < tp.size() ? tp.get(i) : "").toLowerCase(Locale.ROOT);
            if ((t + n).matches(".*(waste|maintenance|fuser|drum|transfer|staple|clean).*")) continue;    // mürekkep değil
            List<Integer> c = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("#([0-9a-fA-F]{6})").matcher(String.valueOf(i < cl.size() ? cl.get(i) : ""));
            while (m.find()) c.add(0xFF000000 | Integer.parseInt(m.group(1), 16));
            if (c.size() > 1 || n.contains("tri") || n.contains("color") && !n.contains("black")) { more.add(new Supply("Renkli", v, Supply.C, Supply.M, Supply.Y)); continue; }
            int x = c.isEmpty() ? 0 : c.get(0) & 0xFFFFFF; boolean light = n.contains("light") || n.contains("photo") || n.contains("gray") || n.contains("grey") || n.contains("matte");
            int k = n.contains("black") || !c.isEmpty() && x == 0 ? 0 : n.contains("cyan") || x == 0x00FFFF ? 1 : n.contains("magenta") || x == 0xFF00FF ? 2 : n.contains("yellow") || x == 0xFFFF00 ? 3 : -1;
            if (k >= 0 && main[k] == null && !light) main[k] = Supply.cmyk(k, v);
            else more.add(k == 1 ? new Supply("Açık mavi", v, 0xFF7FD0EA) : k == 2 ? new Supply("Açık pembe", v, 0xFFEE8FBB) : k == 0 ? new Supply(n.contains("gray") || n.contains("grey") ? "Gri" : "Foto siyah", v, 0xFF59636A)
                    : new Supply("Renk " + (i + 1), v, c.isEmpty() ? 0xFF8A949A : c.get(0)));
        }
        for (Supply x : main) if (x != null) s.ink.add(x);
        s.ink.addAll(more);
        String m = r.str("printer-make-and-model");
        if (m != null && !m.isEmpty()) s.model = Target.tidy("", m);
        return s;
    }

    static String reason(String r) {
        if (r.startsWith("none")) return null;
        if (r.startsWith("media-empty") || r.startsWith("media-needed")) return "Kâğıt bitti";
        if (r.startsWith("media-jam")) return "Kâğıt sıkıştı";
        if (r.startsWith("cover-open") || r.startsWith("door-open") || r.startsWith("interlock-open")) return "Kapak açık";
        if (r.startsWith("marker-supply-empty")) return "Mürekkep bitti";
        if (r.startsWith("toner-empty")) return "Toner bitti";
        if (r.startsWith("toner-low")) return "Toner azaldı";
        if (r.startsWith("output-area-full") || r.startsWith("output-tray-missing")) return "Çıkış tepsisi dolu veya kapalı";
        if (r.startsWith("connecting-to-device") || r.startsWith("spool-area-full")) return null;
        if (r.startsWith("marker-supply-low")) return "Mürekkep azaldı";
        if (r.startsWith("marker-waste-full")) return "Atık mürekkep pedi doldu";
        if (r.startsWith("marker-waste-almost-full")) return "Atık mürekkep pedi dolmak üzere";
        if (r.startsWith("paused")) return "Duraklatıldı";
        if (r.startsWith("input-tray-missing")) return "Kâğıt tepsisi yok";
        return r.endsWith("-error") ? "Yazıcı hatası" : null;
    }

    static Status fromSt2(byte[] b) {
        int i = D4.find(b);
        if (i < 0 || b.length < i + 2) return null;
        Status s = new Status();
        int end = Math.min(b.length, i + 2 + ((b[i] & 255) | (b[i + 1] & 255) << 8));
        i += 2;
        int err = -1;
        while (i + 2 <= end) {
            int t = b[i] & 255, n = b[i + 1] & 255; i += 2;
            if (i + n > end) break;
            if (t == 1 && n > 0) {
                int c = b[i] & 255;
                s.state = c == 3 || c == 4 ? State.READY : c == 0 ? State.PROBLEM : State.BUSY;
                s.message = c == 0 ? "Yazıcı hatası" : c == 3 || c == 4 ? "Hazır" : c == 7 ? "Kafa temizleniyor" : c == 1 || c == 15 ? "Kontrol sayfası basılıyor" : c == 0x11 ? "Mürekkep dolduruluyor" : "Çalışıyor";
            } else if (t == 2 && n > 0) err = b[i] & 255;
            else if (t == 0x0F && n > 1) {
                int k = b[i] & 255;
                int[] q = {-1, -1, -1, -1};
                if (k >= 3) for (int j = i + 1; j + 2 < i + n; j += k) {
                    int c = b[j + 1] & 255, v = b[j + 2] & 255;
                    if (c < 4) q[c] = v <= 100 ? v : -1;
                }
                for (int c = 0; c < 4; c++) s.ink.add(Supply.cmyk(c, q[c]));
            }
            i += n;
        }
        if (err >= 0 && s.state == State.PROBLEM) s.message = err == 2 || err == 0x37 ? "Kapak açık" : err == 4 ? "Kâğıt sıkıştı" : err == 5 ? "Mürekkep bitti"
                : err == 6 ? "Kâğıt bitti" : err == 0x0C ? "Kâğıt boyutu uyuşmuyor" : err == 0x10 ? "Atık mürekkep pedi doldu" : err == 0x12 ? "Birden çok kâğıt çekildi" : "Yazıcı hatası (" + err + ")";
        return s;
    }
}
