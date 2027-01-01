package tr.yazicim.l3160;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/** Baskı sürerken uygulamanın kapatılmasını önler ve ilerlemeyi bildirimde gösterir. */
public class KeepAlive extends Service implements Jobs.Listener {
    static void start(Context c) {
        try { c.startForegroundService(new Intent(c, KeepAlive.class)); }
        catch (Exception e) { Log2.err("Bildirim hizmeti", e); }   // arka planda izin yoksa baskı yine sürer
    }
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("baski", "Baskı durumu", NotificationManager.IMPORTANCE_LOW));
        show();
        Jobs.listen(this);
    }
    @Override public int onStartCommand(Intent i, int f, int id) {
        last = id; show(); quit();
        return START_NOT_STICKY;
    }
    private int last;
    private void show() { try { startForeground(1, note(Jobs.current())); } catch (Exception e) { Log2.err("Ön plan", e); } }
    /** Yalnız son başlatma isteği işlendiyse kapanır; yoksa Android uygulamayı kapatır. */
    private void quit() { if (!Jobs.busy() && last != 0) stopSelfResult(last); }
    private Notification note(Jobs.Job j) {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, "baski").setSmallIcon(R.drawable.ic_print).setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true)
                .setColor(getColor(R.color.accent));
        if (j == null) b.setContentTitle("Yazdırılıyor");
        else b.setContentTitle(j.title).setContentText(j.blocked != null ? j.blocked : j.message).setProgress(100, Math.round(j.progress * 100), false);
        return b.build();
    }
    @Override public void changed(Jobs.Job j) { if (j.finished()) quit(); else getSystemService(NotificationManager.class).notify(1, note(j)); }
    @Override public void onDestroy() { Jobs.unlisten(this); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
