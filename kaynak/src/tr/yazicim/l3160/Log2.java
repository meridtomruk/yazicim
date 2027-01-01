package tr.yazicim.l3160;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Tanı raporu için son olayların kısa günlüğü. */
final class Log2 {
    private static final ArrayDeque<String> L = new ArrayDeque<>();
    static synchronized void add(String s) {
        android.util.Log.i("Yazicim", s);
        L.add(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()) + " " + s);
        while (L.size() > 300) L.poll();
    }
    static void err(String w, Throwable t) { add(w + ": " + t + (t.getCause() == null ? "" : " <- " + t.getCause())); }
    static synchronized String text() { return String.join("\n", L); }
}
