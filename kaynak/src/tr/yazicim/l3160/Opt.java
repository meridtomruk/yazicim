package tr.yazicim.l3160;

import android.content.Context;
import android.content.SharedPreferences;

/** Baskı seçenekleri. */
final class Opt implements Cloneable {
    static final int FIT = 0, FILL = 1, ACTUAL = 2;
    static final int ALL = 0, ODD = 1, EVEN = 2;
    static final int AUTO = 0, ESCPR = 1, IPP = 2;
    Paper paper = Paper.ALL[0];
    Media media = Media.ALL[0];
    int quality = 1, copies = 1, scale = FIT, perSheet = 1, sides = ALL;
    int brightness, contrast, saturation;
    boolean color = true, borderless, reverse;
    /** Sistem yazdırma penceresinden gelen PDF: sayfa kâğıdın tamamıdır, yeniden sığdırılmaz. */
    boolean wholePage;
    /** Yazıcının bıraktığı kenar boşluğu (1/360 inç) ve kenarsız baskı yeteneği. */
    int margin = 42; boolean canBorderless = true;

    /** Seçenekleri yazıcının yapabildiklerine uydurur. */
    Opt fit(Caps c) {
        margin = c.escpr() ? 42 : c.margin; canBorderless = c.borderless;
        if (!c.color) color = false;
        if (paper.id.equals("A3") && !c.a3) paper = Paper.ALL[0];
        if (!c.allows(media)) { media = media.id.equals("PLAIN") || media.id.equals("ENV") || !c.allows(Media.byId("LCPP")) ? Media.ALL[0] : Media.byId("LCPP"); quality = media.clampQuality(quality); }
        return this;
    }
    boolean borderlessFits() { return canBorderless && paper.borderless && !media.id.equals("ENV") && !media.id.equals("PLAIN"); }

    @Override public Opt clone() { try { return (Opt) super.clone(); } catch (CloneNotSupportedException e) { throw new AssertionError(e); } }
    boolean bl() { return borderless && borderlessFits(); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ayar", Context.MODE_PRIVATE); }
    static int route(Context c) { return prefs(c).getInt("yol", AUTO); }

    static Opt load(Context c, String key) {
        SharedPreferences p = prefs(c);
        Opt o = new Opt();
        boolean photo = key.equals("foto");
        o.paper = Paper.byId(p.getString(key + ".kagit", photo ? "4X6" : "A4"));
        o.media = Media.byId(p.getString(key + ".tur", photo ? "PGPHOTO" : "PLAIN"));
        o.quality = o.media.clampQuality(p.getInt(key + ".kalite", 1));
        o.color = p.getBoolean(key + ".renk", true);
        o.borderless = p.getBoolean(key + ".kenarsiz", photo);
        o.scale = p.getInt(key + ".olcek", photo ? FILL : FIT);
        o.reverse = p.getBoolean(key + ".ters", false);
        return o;
    }
    void save(Context c, String key) {
        prefs(c).edit().putString(key + ".kagit", paper.id).putString(key + ".tur", media.id).putInt(key + ".kalite", quality)
                .putBoolean(key + ".renk", color).putBoolean(key + ".kenarsiz", borderless).putInt(key + ".olcek", scale)
                .putBoolean(key + ".ters", reverse).apply();
    }
    String summary() {
        String q = "";
        for (int i = 0; i < media.quality.length; i++) if (media.quality[i] == quality) q = media.qualityLabel[i];
        return paper.label + ", " + media.label.toLowerCase(new java.util.Locale("tr")) + ", " + q.toLowerCase(new java.util.Locale("tr")) + (bl() ? ", kenarsız" : "");
    }
}
