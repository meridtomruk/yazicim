package tr.yazicim.l3160;

/** Desteklenen kâğıtlar. Ölçüler 1/360 inç; Epson'un Linux sürücüsündeki tabloyla aynıdır. */
final class Paper {
    final String id, label;
    final int w, h;          // kâğıt (360 dpi)
    final int aw, ah;        // kenarlıklı baskı alanı
    final int left, top;     // baskı alanının kâğıttaki yeri
    final boolean borderless;
    final float mmW, mmH;

    private Paper(String id, String label, int w, int h, int aw, int ah, boolean bl, float mmW, float mmH) {
        this.id = id; this.label = label; this.w = w; this.h = h; this.aw = aw; this.ah = ah;
        this.left = 42; this.top = 42; this.borderless = bl; this.mmW = mmW; this.mmH = mmH;
    }

    /** Kenarsız baskıda görüntü kâğıttan biraz büyük basılır (taşma payı). */
    int areaW(boolean bl) { return bl ? w + 72 : aw; }
    int areaH(boolean bl) { return bl ? h + 112 : ah; }
    int marginLeft(boolean bl) { return bl ? -36 : left; }
    int marginTop(boolean bl) { return bl ? -42 : top; }
    int milsW() { return Math.round(mmW / 25.4f * 1000); }
    int milsH() { return Math.round(mmH / 25.4f * 1000); }

    private static Paper p(String id, String l, int w, int h, int aw, int ah, boolean bl, double mw, double mh) {
        return new Paper(id, l, w, h, aw, ah, bl, (float) mw, (float) mh);
    }

    static final Paper[] ALL = {
        p("A4", "A4", 2976, 4209, 2892, 4125, false, 210, 297),
        p("A5", "A5", 2098, 2976, 2014, 2892, false, 148, 210),
        p("A6", "A6", 1488, 2098, 1404, 2014, false, 105, 148),
        p("B5", "B5", 2580, 3643, 2496, 3559, false, 182, 257),
        p("B6", "B6", 1814, 2580, 1730, 2496, false, 128, 182),
        p("4X6", "10 × 15 cm", 1440, 2160, 1356, 2076, true, 101.6, 152.4),
        p("L", "9 × 13 cm", 1261, 1800, 1177, 1716, true, 89, 127),
        p("2L", "13 × 18 cm", 1800, 2522, 1716, 2438, false, 127, 178),
        p("4X7", "10 × 18 cm (16:9)", 1440, 2560, 1356, 2476, true, 101.6, 180.6),
        p("POST", "Kartpostal 100 × 148", 1417, 2098, 1333, 2014, true, 100, 148),
        p("5X8", "13 × 20 cm", 1800, 2880, 1716, 2796, false, 127, 203.2),
        p("8X10", "20 × 25 cm", 2880, 3600, 2796, 3516, false, 203.2, 254),
        p("LETTER", "Letter", 3060, 3960, 2976, 3876, false, 215.9, 279.4),
        p("LEGAL", "Legal", 3060, 5040, 2976, 4956, false, 215.9, 355.6),
        p("16K", "16K", 2764, 3827, 2680, 3743, false, 195, 270),
        p("DL", "Zarf DL", 1559, 3118, 1419, 2793, false, 110, 220),
        p("C6", "Zarf C6", 1616, 2296, 1476, 1971, false, 114, 162),
        p("A3", "A3", 4209, 5953, 4125, 5869, false, 297, 420),
        p("ENV10", "Zarf #10", 1485, 3420, 1345, 3095, false, 104.8, 241.3),
    };

    boolean envelope() { return id.equals("DL") || id.equals("C6") || id.equals("ENV10"); }
    /** Bu yazıcının basabileceği kâğıtlar. */
    static Paper[] list(Caps c) {
        java.util.List<Paper> l = new java.util.ArrayList<>();
        for (Paper p : ALL) if (!p.id.equals("A3") || c.a3) l.add(p);
        return l.toArray(new Paper[0]);
    }
    static Paper byId(String id) {
        for (Paper p : ALL) if (p.id.equals(id)) return p;
        return ALL[0];
    }

    /** Android'in verdiği ölçüye (mil) en yakın kâğıt. */
    static Paper nearest(int milsW, int milsH) {
        int a = Math.min(milsW, milsH), b = Math.max(milsW, milsH);
        Paper best = ALL[0]; long d = Long.MAX_VALUE;
        for (Paper p : ALL) {
            long x = p.milsW() - a, y = p.milsH() - b, e = x * x + y * y;
            if (e < d) { d = e; best = p; }
        }
        return best;
    }
}
