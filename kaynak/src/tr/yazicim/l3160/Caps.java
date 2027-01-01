package tr.yazicim.l3160;

import android.content.Context;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Yazıcının neler yapabildiği. Yazıcıdan öğrenilir, bir sonraki açılış için saklanır. */
final class Caps {
    boolean color = true, borderless, a3, epson, learned;
    /** En geniş zorunlu kenar boşluğu (1/360 inç). */
    int margin = 42;
    /** Yazıcının kabul ettiği kâğıt türleri (IPP adları, virgüllü); boşsa bilinmiyor. */
    String types = "";
    /** Kabloyla kabul ettiği baskı dilleri (büyük harf). null: henüz sorulmadı. */
    String cmd;

    private static final Map<String, Caps> ALL = new ConcurrentHashMap<>();

    static Caps of(Context c, Target t) {
        if (t == null) { Caps d = new Caps(); d.epson = d.borderless = true; return d; }
        Caps x = ALL.get(t.key());
        if (x != null) return x;
        x = new Caps();
        x.epson = t.epson(); x.borderless = t.epson() && t.hasRaw();
        String[] a = Opt.prefs(c).getString("ozellik." + t.key(), "").split("\\|", -1);
        if (a.length == 7) try {
            x.color = a[0].equals("1"); x.borderless = a[1].equals("1"); x.a3 = a[2].equals("1"); x.learned = a[3].equals("1");
            x.margin = Integer.parseInt(a[4]); x.types = a[5]; x.cmd = a[6].equals("?") ? null : a[6];
        } catch (NumberFormatException ignored) { }
        if (!t.hasRaw()) x.cmd = "-";
        ALL.put(t.key(), x);
        return x;
    }
    void save(Context c, Target t) {
        Opt.prefs(c).edit().putString("ozellik." + t.key(), (color ? 1 : 0) + "|" + (borderless ? 1 : 0) + "|" + (a3 ? 1 : 0) + "|" + (learned ? 1 : 0) + "|" + margin + "|"
                + types.replace('|', ' ') + "|" + (cmd == null ? "?" : cmd.replace('|', ' '))).apply();
    }

    void learn(Ipp.Reply r) {
        List<Object> cs = r.all("color-supported");
        if (!cs.isEmpty()) color = Boolean.TRUE.equals(cs.get(0));
        boolean any = false, zero = false; int m = 0;
        for (String side : new String[]{"top", "bottom", "left", "right"}) {
            int least = Integer.MAX_VALUE;
            for (Object o : r.all("media-" + side + "-margin-supported")) if (o instanceof Integer) { any = true; int v = (Integer) o; if (v == 0) zero = true; else least = Math.min(least, v); }
            if (least != Integer.MAX_VALUE) m = Math.max(m, least);
        }
        if (any) { borderless = zero; margin = Math.max(42, Math.min(90, (int) Math.ceil(m * 360 / 2540.0))); }
        a3 = false;
        for (Object o : r.all("media-supported")) if (String.valueOf(o).contains("a3_297x420")) a3 = true;
        StringBuilder t = new StringBuilder();
        for (Object o : r.all("media-type-supported")) t.append(t.length() > 0 ? "," : "").append(o);
        types = t.toString();
        learned = true;
    }

    /** Epson'un kendi baskı dili kabloyla kullanılabiliyor mu? */
    boolean escpr() { return epson && (cmd == null || cmd.isEmpty() || cmd.contains("ESCPR")); }
    boolean has(String token) {
        if (cmd != null) for (String s : cmd.split("[,; ]+")) if (s.equals(token)) return true;
        return false;
    }
    boolean allows(Media m) {
        if (escpr()) return true;
        if (m.id.equals("PLAIN")) return true;
        if (types.isEmpty()) return m.id.equals("ENV") || m.id.equals("LCPP");
        return ("," + types + ",").contains("," + m.ipp + ",");
    }
}
