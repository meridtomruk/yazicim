package tr.yazicim.l3160;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Internet Printing Protocol iletileri. */
final class Ipp {
    static final int INT = 0x21, ENUM = 0x23, KEYWORD = 0x44, URI = 0x45, CHARSET = 0x47, LANG = 0x48, MIME = 0x49, NAME = 0x42;
    static final int GET_PRINTER = 0x000B, PRINT_JOB = 0x0002, GET_JOB = 0x0009, CANCEL_JOB = 0x0008;

    private final ByteArrayOutputStream raw = new ByteArrayOutputStream();
    private final DataOutputStream o = new DataOutputStream(raw);

    Ipp(int op, String uri) throws IOException {
        o.writeShort(0x0200); o.writeShort(op); o.writeInt(1);
        o.writeByte(1);
        str(CHARSET, "attributes-charset", "utf-8");
        str(LANG, "attributes-natural-language", "en");
        str(URI, "printer-uri", uri);
        str(NAME, "requesting-user-name", "android");
    }
    Ipp group(int tag) throws IOException { o.writeByte(tag); return this; }
    private void head(int tag, String name) throws IOException {
        byte[] n = name.getBytes(StandardCharsets.US_ASCII);
        o.writeByte(tag); o.writeShort(n.length); o.write(n);
    }
    Ipp str(int tag, String name, String... v) throws IOException {
        for (int i = 0; i < v.length; i++) {
            head(tag, i == 0 ? name : "");
            byte[] b = v[i].getBytes(StandardCharsets.UTF_8);
            o.writeShort(b.length); o.write(b);
        }
        return this;
    }
    Ipp num(int tag, String name, int v) throws IOException { head(tag, name); o.writeShort(4); o.writeInt(v); return this; }
    private void member(String n) throws IOException { head(0x4A, ""); byte[] b = n.getBytes(StandardCharsets.US_ASCII); o.writeShort(b.length); o.write(b); }
    private void memInt(String n, int v) throws IOException { member(n); num(INT, "", v); }
    private void begin(String name) throws IOException { head(0x34, name); o.writeShort(0); }
    private void finish() throws IOException { head(0x37, ""); o.writeShort(0); }

    /** Kâğıt ölçüsü (1/100 mm), türü ve kenar boşlukları. */
    static final String[] SIDES = {"top", "bottom", "left", "right"};
    Ipp mediaCol(int w, int h, String type, int[] margin) throws IOException {
        begin("media-col");
        member("media-size"); begin("");
        memInt("x-dimension", w); memInt("y-dimension", h);
        finish();
        for (int i = 0; i < 4; i++) memInt("media-" + SIDES[i] + "-margin", margin[i]);
        if (type != null) { member("media-type"); str(KEYWORD, "", type); }
        finish();
        return this;
    }
    byte[] done() throws IOException { o.writeByte(3); o.flush(); return raw.toByteArray(); }

    static final class Reply {
        int status; final Map<String, List<Object>> a = new LinkedHashMap<>();
        String str(String k) { List<Object> l = a.get(k); return l == null || l.isEmpty() ? null : String.valueOf(l.get(0)); }
        int num(String k, int d) { List<Object> l = a.get(k); return l != null && !l.isEmpty() && l.get(0) instanceof Integer ? (Integer) l.get(0) : d; }
        List<Object> all(String k) { List<Object> l = a.get(k); return l == null ? new ArrayList<>() : l; }
        boolean has(String k, String v) { for (Object x : all(k)) if (v.equals(x)) return true; return false; }
        boolean ok() { return status < 0x0100; }
    }

    static Reply parse(byte[] b) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
        Reply r = new Reply();
        in.readShort(); r.status = in.readUnsignedShort(); in.readInt();
        String name = null; int depth = 0;
        try {
            while (true) {
                int tag = in.readUnsignedByte();
                if (tag == 3) break;
                if (tag < 0x10) { name = null; continue; }
                byte[] n = new byte[in.readUnsignedShort()]; in.readFully(n);
                byte[] v = new byte[in.readUnsignedShort()]; in.readFully(v);
                if (depth == 0 && n.length > 0) name = new String(n, StandardCharsets.US_ASCII);
                Object x;
                switch (tag) {
                    case 0x34: depth++; x = "{"; break;
                    case 0x37: depth--; x = "}"; break;
                    case 0x21: case 0x23: x = v.length == 4 ? i4(v, 0) : 0; break;
                    case 0x22: x = v.length > 0 && v[0] != 0; break;
                    case 0x32: x = v.length == 9 ? i4(v, 0) + "x" + i4(v, 4) + (v[8] == 3 ? "dpi" : "dpcm") : "?"; break;
                    case 0x33: x = v.length == 8 ? i4(v, 0) + "-" + i4(v, 4) : "?"; break;
                    case 0x4A: x = "." + new String(v, StandardCharsets.UTF_8); break;
                    default: x = tag < 0x20 ? "(yok)" : tag == 0x30 || tag == 0x31 ? "(ikili)" : new String(v, StandardCharsets.UTF_8);
                }
                if (name != null) {
                    List<Object> l = r.a.get(name);
                    if (l == null) r.a.put(name, l = new ArrayList<>());
                    l.add(x);
                }
            }
        } catch (EOFException e) { /* eksik son: elde olanla devam */ }
        return r;
    }
    private static int i4(byte[] v, int i) { return (v[i] & 255) << 24 | (v[i + 1] & 255) << 16 | (v[i + 2] & 255) << 8 | v[i + 3] & 255; }

    static Reply call(Http h, Target t, byte[] msg) throws IOException {
        Http.Reply r = h.post(t.path(), "application/ipp", msg, 20000);
        if (r.code / 100 != 2) throw new IOException("IPP: HTTP " + r.code);
        return parse(r.body);
    }
    static Reply printer(Http h, Target t) throws IOException {
        return call(h, t, new Ipp(GET_PRINTER, t.uri()).str(KEYWORD, "requested-attributes", "all").done());
    }
}
