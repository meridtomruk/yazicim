package tr.yazicim.l3160;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Taranan dosyaların paylaşılması, İndirilenler'e kaydedilmesi ve PDF yapılması. */
public class Files extends ContentProvider {
    static final String AUTH = "tr.yazicim.l3160.dosya";
    static File dir(Context c) { File d = new File(c.getCacheDir(), "tarama"); d.mkdirs(); return d; }
    static Uri uri(File f) { return new Uri.Builder().scheme("content").authority(AUTH).appendPath(f.getName()).build(); }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || n.contains("/") || n.startsWith(".")) throw new FileNotFoundException();
        File f = new File(dir(getContext()), n);
        if (!f.isFile()) throw new FileNotFoundException(n);
        return f;
    }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException { return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public String getType(Uri u) { return String.valueOf(u.getLastPathSegment()).endsWith(".pdf") ? "application/pdf" : "image/jpeg"; }
    @Override public Cursor query(Uri u, String[] pr, String s, String[] a, String o) {
        try {
            File f = file(u);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        } catch (FileNotFoundException e) { return null; }
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }

    /** JPEG sayfalardan, görüntüyü yeniden sıkıştırmadan PDF yapar. */
    static void pdf(List<File> jpgs, int[] dpi, File out) throws IOException {
        List<Long> at = new ArrayList<>();
        long[] pos = {0};
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(out))) {
            StringBuilder kids = new StringBuilder();
            for (int i = 0; i < jpgs.size(); i++) kids.append(3 + i * 3).append(" 0 R ");
            put(o, pos, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
            at.add(pos[0]); put(o, pos, "1 0 obj\n<</Type/Catalog/Pages 2 0 R>>\nendobj\n");
            at.add(pos[0]); put(o, pos, "2 0 obj\n<</Type/Pages/Kids[" + kids + "]/Count " + jpgs.size() + ">>\nendobj\n");
            for (int i = 0; i < jpgs.size(); i++) {
                File f = jpgs.get(i);
                BitmapFactory.Options b = new BitmapFactory.Options(); b.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), b);
                String w = String.format(Locale.ROOT, "%.2f", b.outWidth * 72f / dpi[i]), h = String.format(Locale.ROOT, "%.2f", b.outHeight * 72f / dpi[i]);
                int n = 3 + i * 3;
                String cont = "q " + w + " 0 0 " + h + " 0 0 cm /I Do Q";
                at.add(pos[0]); put(o, pos, n + " 0 obj\n<</Type/Page/Parent 2 0 R/MediaBox[0 0 " + w + " " + h + "]/Contents " + (n + 1) + " 0 R/Resources<</XObject<</I " + (n + 2) + " 0 R>>>>>>\nendobj\n");
                at.add(pos[0]); put(o, pos, (n + 1) + " 0 obj\n<</Length " + cont.length() + ">>\nstream\n" + cont + "\nendstream\nendobj\n");
                at.add(pos[0]); put(o, pos, (n + 2) + " 0 obj\n<</Type/XObject/Subtype/Image/Width " + b.outWidth + "/Height " + b.outHeight + "/ColorSpace/" + (components(f) == 1 ? "DeviceGray" : "DeviceRGB") + "/BitsPerComponent 8/Filter/DCTDecode/Length " + f.length() + ">>\nstream\n");
                try (InputStream in = new FileInputStream(f)) { pos[0] += pipe(in, o); }
                put(o, pos, "\nendstream\nendobj\n");
            }
            long x = pos[0];
            put(o, pos, "xref\n0 " + (at.size() + 1) + "\n0000000000 65535 f \n");
            for (long a : at) put(o, pos, String.format(Locale.ROOT, "%010d 00000 n \n", a));
            put(o, pos, "trailer\n<</Size " + (at.size() + 1) + "/Root 1 0 R>>\nstartxref\n" + x + "\n%%EOF\n");
        }
    }
    private static void put(OutputStream o, long[] pos, String s) throws IOException { byte[] b = s.getBytes(StandardCharsets.ISO_8859_1); o.write(b); pos[0] += b.length; }
    static long pipe(InputStream in, OutputStream o) throws IOException { byte[] b = new byte[65536]; int n; long t = 0; while ((n = in.read(b)) > 0) { o.write(b, 0, n); t += n; } return t; }

    /** JPEG'in renk bileşeni sayısı (1 gri, 3 renkli). */
    static int components(File f) throws IOException {
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new FileInputStream(f)))) {
            in.readShort();
            while (true) {
                int m; do m = in.readUnsignedByte(); while (m != 0xFF);
                do m = in.readUnsignedByte(); while (m == 0xFF);
                if (m == 0xD8 || m == 1 || m >= 0xD0 && m <= 0xD7) continue;
                int len = in.readUnsignedShort();
                if (m >= 0xC0 && m <= 0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) { in.skipBytes(5); return in.readUnsignedByte(); }
                in.skipBytes(len - 2);
            }
        } catch (java.io.EOFException e) { return 3; }
    }

    /** İndirilenler/Yazicim klasörüne kaydeder. */
    static void save(Context c, File f) throws IOException {
        String mime = f.getName().endsWith(".pdf") ? "application/pdf" : "image/jpeg";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Yazicim");
            Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException("Kaydedilemedi");
            try (InputStream in = new FileInputStream(f); OutputStream o = c.getContentResolver().openOutputStream(u)) { pipe(in, o); }
        } else {
            File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Yazicim");
            d.mkdirs();
            File t = new File(d, f.getName());
            try (InputStream in = new FileInputStream(f); OutputStream o = new FileOutputStream(t)) { pipe(in, o); }
            c.sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(t)));
        }
    }
    static void share(Context c, List<File> fs) {
        ArrayList<Uri> u = new ArrayList<>();
        for (File f : fs) u.add(uri(f));
        Intent i = new Intent(u.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE)
                .setType(fs.get(0).getName().endsWith(".pdf") ? "application/pdf" : "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (u.size() == 1) i.putExtra(Intent.EXTRA_STREAM, u.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        android.content.ClipData cd = android.content.ClipData.newRawUri("", u.get(0));
        for (int k = 1; k < u.size(); k++) cd.addItem(new android.content.ClipData.Item(u.get(k)));
        i.setClipData(cd);
        c.startActivity(Intent.createChooser(i, "Paylaş"));
    }
}
