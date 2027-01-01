package tr.yazicim.l3160;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Yeni sürümü GitHub'dan öğrenir, istenirse indirip kurar. Kurulumu Android onaylatır ve imzayı denetler. */
final class Update {
    interface Done { void at(Update u, String error); }
    final int code; final String name, notes, url;
    private Update(int c, String n, String w, String u) { code = c; name = n; notes = w; url = u; }

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final long DAY = 24 * 3600 * 1000L;
    private static volatile boolean busy;

    private static Update parse(String s) {
        try {
            JSONObject j = new JSONObject(s);
            Update u = new Update(j.getInt("kod"), j.getString("surum"), j.optString("yenilik"), j.getString("apk"));
            return u.code > BuildInfo.CODE ? u : null;
        } catch (Exception e) { return null; }
    }
    /** Daha önce öğrenilmiş, henüz kurulmamış sürüm. */
    static Update known(Context c) { return parse(Opt.prefs(c).getString("guncel", "")); }

    /** force false ise günde en çok bir kez bakar. */
    static void check(final Context c, boolean force, final Done d) {
        final long t = Opt.prefs(c).getLong("guncelBakis", 0), now = System.currentTimeMillis();
        if (!force && now - t < DAY && now >= t) return;
        new Thread(() -> {
            String err = null; Update u = null;
            try (InputStream in = open(BuildInfo.NEWS).getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream(); Files.pipe(in, o);
                String s = new String(o.toByteArray(), StandardCharsets.UTF_8);
                new JSONObject(s);
                Opt.prefs(c).edit().putString("guncel", s).putLong("guncelBakis", System.currentTimeMillis()).apply();
                u = parse(s);
            } catch (Exception e) { Log2.err("Güncelleme", e); err = "Güncelleme bilgisine ulaşılamadı. İnternet bağlantınızı denetleyin."; }
            final Update r = u; final String m = err;
            UI.post(() -> d.at(r, m));
        }).start();
    }
    private static HttpURLConnection open(String u) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(12000); h.setReadTimeout(30000); h.setUseCaches(false);
        if (h.getResponseCode() != 200) { int k = h.getResponseCode(); h.disconnect(); throw new IOException("HTTP " + k); }
        return h;
    }

    void offer(final Activity a) {
        new AlertDialog.Builder(a, R.style.Dialog).setTitle("Yazıcım " + name + " hazır").setMessage((notes.isEmpty() ? "" : notes + "\n\n") + "Ayarlarınız ve kayıtlı yazıcılarınız korunur.")
                .setNegativeButton("Sonra", null).setPositiveButton("Güncelle", (d, w) -> install(a)).show();
    }
    private void install(final Activity a) {
        if (busy) return;
        if (Jobs.busy()) { Ui.toast(a, "Önce baskının bitmesini bekleyin"); return; }
        busy = true;
        final AlertDialog wait = new AlertDialog.Builder(a, R.style.Dialog).setTitle("İndiriliyor").setMessage("Birazdan Android kurulum için onayınızı isteyecek.").setCancelable(false).show();
        final Context c = a.getApplicationContext();
        new Thread(() -> {
            String err = null; File f = new File(c.getCacheDir(), "guncelleme.apk");
            try {
                try (InputStream in = open(url).getInputStream(); OutputStream o = new FileOutputStream(f)) { Files.pipe(in, o); }
                PackageInfo p = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                if (p == null || !c.getPackageName().equals(p.packageName) || p.versionCode < code) throw new IOException("İndirilen dosya beklenen sürüm değil");
                PackageInstaller pi = c.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                sp.setAppPackageName(c.getPackageName());
                int id = pi.createSession(sp);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("yazicim", 0, f.length())) { Files.pipe(in, o); s.fsync(o); }
                    s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Result.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
                }
            } catch (Exception e) { Log2.err("Güncelleme kurulumu", e); err = "Yeni sürüm indirilemedi."; }
            finally { f.delete(); busy = false; }
            final String m = err;
            UI.post(() -> {
                if (a.isDestroyed()) return;
                wait.dismiss();
                if (m != null) new AlertDialog.Builder(a, R.style.Dialog).setTitle("Güncellenemedi").setMessage(m + " Tarayıcıdan indirip elle de kurabilirsiniz.").setNegativeButton("Kapat", null)
                        .setPositiveButton("Tarayıcıda aç", (d, w) -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { Ui.toast(a, "Tarayıcı bulunamadı"); } }).show();
            });
        }).start();
    }

    /** Android'in kurulum yanıtı: önce onay ekranını açar. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent go = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (go != null) try { c.startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { Log2.err("Onay ekranı", e); }
            } else if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
                Log2.add("Kurulum " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                Ui.toast(c, "Güncelleme kurulamadı");
            }
        }
    }
}
