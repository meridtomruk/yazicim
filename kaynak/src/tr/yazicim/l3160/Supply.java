package tr.yazicim.l3160;

/** Bir mürekkep ya da toner. */
final class Supply {
    final String name; final int[] colors; final int level;   // level -1: bilinmiyor
    Supply(String n, int level, int... c) { name = n; this.level = level; colors = c; }
    static final int K = 0xFF05080A, C = 0xFF0098CC, M = 0xFFCF1A6B, Y = 0xFFF4BE0B;
    static Supply cmyk(int i, int level) { return new Supply(new String[]{"Siyah", "Camgöbeği", "Macenta", "Sarı"}[i], level, new int[]{K, C, M, Y}[i]); }
    boolean same(Supply o) { return level == o.level && name.equals(o.name); }
}
