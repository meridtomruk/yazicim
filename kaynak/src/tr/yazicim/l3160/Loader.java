package tr.yazicim.l3160;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Seçilen dosyaları uygulamanın alanına alır; PDF mi resim mi olduğunu içeriğinden anlar. */
final class Loader {
    final List<File> files = new ArrayList<>();
    boolean pdf;
    static File dir(Context c) { File d = new File(c.getCacheDir(), "belge"); d.mkdirs(); return d; }

    static Loader load(Context c, List<Uri> uris) throws IOException {
        Loader l = new Loader();
        for (Uri u : uris) {
            File f = File.createTempFile("secim", ".bin", dir(c));
            try {
                try { Source.copy(c, u, f); }
                catch (IOException first) { ScanProto.pause(400); Source.copy(c, u, f); }   // bulut dosyası henüz inmemiş olabilir
            }
            catch (SecurityException e) { throw new IOException("Dosyaya erişim izni yok"); }
            byte[] h = new byte[1024];
            int n; try (InputStream in = new FileInputStream(f)) { n = in.read(h); }
            boolean p = n > 4 && new String(h, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1).contains("%PDF-");
            if (p && uris.size() > 1) throw new IOException("PDF belgelerini tek tek seçin");
            l.pdf = p;
            l.files.add(f);
        }
        l.open(c).close();
        return l;
    }
    Source open(Context c) throws IOException {
        if (pdf) return new Source.Pdf(files.get(0));
        List<Uri> u = new ArrayList<>();
        for (File f : files) u.add(Uri.fromFile(f));
        Source s = new Source.Images(c, u);
        s.w(0);
        return s;
    }
}
