package tr.yazicim.l3160;

import java.io.Closeable;
import java.io.IOException;

/** İki yönlü bayt hattı (USB bulk uçları). */
interface Pipe extends Closeable {
    interface Watch {
        /** Yazma beklerken yaklaşık yarım saniyede bir çağrılır; iptal için istisna atabilir. */
        void waiting(long stalledMs) throws IOException;
    }
    void write(byte[] b, int off, int len, Watch w) throws IOException;
    /** @return okunan bayt; süre dolarsa 0 */
    int read(byte[] b, int off, int len, int timeoutMs) throws IOException;
    @Override void close();
}
