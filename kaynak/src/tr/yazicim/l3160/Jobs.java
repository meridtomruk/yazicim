package tr.yazicim.l3160;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Baskı kuyruğu: işler sırayla, tek iş parçacığında basılır. */
final class Jobs {
    static final int WAIT = 0, RUN = 1, DONE = 2, FAIL = 3, STOP = 4;
    interface Listener { void changed(Job j); }

    static final class Job implements Printer.Progress {
        final String title; final Source src; final Opt opt; final List<int[]> sheets;
        volatile int state = WAIT; volatile float progress; volatile String message = "Sırada"; volatile String blocked;
        /** Sistem yazdırma penceresinden geldiyse bildirimi Android gösterir. */
        boolean system;
        /** Hangi yazıcıya gidecek; null: o an seçili olan. */
        String target;
        private volatile boolean cancel; private long shown;
        Listener own;
        Job(String t, Source s, Opt o, List<int[]> sh) { title = t; src = s; opt = o; sheets = sh; }
        void cancel() { cancel = true; }
        boolean finished() { return state >= DONE; }
        @Override public boolean cancelled() { return cancel; }
        @Override public void at(float f, String msg) {
            boolean b = f < 0;
            if (b) blocked = msg; else { blocked = null; progress = Math.max(progress, f); message = msg; }
            long n = System.currentTimeMillis();
            if (b || n - shown > 250) { shown = n; tell(this); }
        }
    }

    private static final ExecutorService EX = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> LS = new CopyOnWriteArrayList<>();
    private static volatile Job current; private static volatile int pending;

    static boolean busy() { return pending > 0; }
    static Job current() { return current; }
    static void listen(Listener l) { LS.add(l); }
    static void unlisten(Listener l) { LS.remove(l); }
    static void tell(final Job j) { UI.post(() -> { if (j.own != null) j.own.changed(j); for (Listener l : LS) l.changed(j); }); }

    static void submit(Context ctx, final Job j) {
        final Context c = ctx.getApplicationContext();
        synchronized (Jobs.class) { pending++; }
        if (j.target == null) { Target t = Target.current(c); if (t != null) j.target = t.id(); }
        if (!j.system) KeepAlive.start(c);
        EX.execute(() -> {
            PowerManager.WakeLock wl = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yazicim:baski");
            wl.acquire(60 * 60 * 1000L);
            current = j;
            try {
                if (j.cancelled()) throw new Printer.Cancelled();
                j.state = RUN; j.message = "Başlıyor"; tell(j);
                Printer.print(c, j.target, j.src, j.opt, j.sheets, j);
                j.progress = 1; j.message = "Yazıcıya gönderildi"; j.state = DONE;
            } catch (Printer.Cancelled e) { j.message = "İptal edildi"; j.state = STOP; Log2.add("Baskı iptal"); }
            catch (Throwable e) {
                Log2.err("Baskı", e);
                j.message = e instanceof OutOfMemoryError ? "Bellek yetmedi" : e instanceof java.io.IOException && e.getMessage() != null ? e.getMessage() : "Baskı hatası: " + e;
                j.state = FAIL;
            } finally {
                j.blocked = null;
                try { j.src.close(); } catch (Exception ignored) { }
                wl.release();
                synchronized (Jobs.class) { pending--; }
                tell(j);   // KeepAlive iş kalmayınca kendini kapatır
            }
        });
    }
}
