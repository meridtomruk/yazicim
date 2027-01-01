package tr.yazicim.l3160;

/** Kâğıt türleri: ad, ESC/P-R kodu, IPP adı ve o türün desteklediği kalite düzeyleri. */
final class Media {
    final String id, label, ipp;
    final int code;
    final int[] quality;      // 0 taslak/standart, 1 normal, 2 yüksek
    final String[] qualityLabel;

    private Media(String id, String label, int code, String ipp, int[] q, String... ql) {
        this.id = id; this.label = label; this.code = code; this.ipp = ipp; quality = q; qualityLabel = ql;
    }

    static final Media[] ALL = {
        new Media("PLAIN", "Düz kâğıt", 0x00, "stationery", new int[]{1, 2}, "Standart", "Yüksek"),
        new Media("PGPHOTO", "Parlak fotoğraf", 0x0B, "photographic-glossy", new int[]{0, 1, 2}, "Standart", "Yüksek", "En iyi"),
        new Media("PSPHOTO", "Yarı parlak", 0x0C, "photographic-semi-gloss", new int[]{0, 1, 2}, "Standart", "Yüksek", "En iyi"),
        new Media("PLATINA", "Ultra parlak", 0x26, "photographic-high-gloss", new int[]{1, 2}, "Standart", "En iyi"),
        new Media("LCPP", "Fotoğraf (ekonomik)", 0x34, "photographic", new int[]{0, 1, 2}, "Standart", "Yüksek", "En iyi"),
        new Media("MATTE", "Mat kâğıt", 0x05, "photographic-matte", new int[]{1, 2}, "Standart", "Yüksek"),
        new Media("ENV", "Zarf", 0x25, "envelope", new int[]{1, 2}, "Standart", "Yüksek"),
    };

    static Media[] list(Caps c) {
        java.util.List<Media> l = new java.util.ArrayList<>();
        for (Media m : ALL) if (c.allows(m)) l.add(m);
        return l.toArray(new Media[0]);
    }
    static Media byId(String id) {
        for (Media m : ALL) if (m.id.equals(id)) return m;
        return ALL[0];
    }
    int clampQuality(int q) {
        for (int x : quality) if (x == q) return q;
        return 1;
    }
}
