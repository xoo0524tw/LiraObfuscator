package diff;

/** Two distinct objects that are equals() must own two independent monitors. A monitor
 *  table keyed by equals/hashCode hands both threads the same lock and serialises them. */
public class MonitorIdentity {
    static volatile boolean aHolds = false;
    static volatile boolean bDone = false;

    static void holdLock(Object key, long millis) {
        synchronized (key) {
            aHolds = true;
            try { Thread.sleep(millis); } catch (InterruptedException e) { }
            aHolds = false;
        }
    }

    static void tryOther(Object key) {
        synchronized (key) { bDone = true; }
    }

    public static void main(String[] args) throws Exception {
        final Object k1 = new String("shared-key");
        final Object k2 = new String("shared-key");
        System.out.println("distinct=" + (k1 != k2) + " equal=" + k1.equals(k2));
        Thread a = new Thread(new Runnable() { public void run() { holdLock(k1, 1000); } });
        a.start();
        long guard = 0;
        while (!aHolds && guard++ < 5000) Thread.sleep(1);
        if (!aHolds) { System.out.println("harness=a-never-acquired"); return; }
        long t0 = System.currentTimeMillis();
        Thread b = new Thread(new Runnable() { public void run() { tryOther(k2); } });
        b.start();
        b.join(500);
        long elapsed = System.currentTimeMillis() - t0;
        System.out.println("bIndependent=" + (bDone && elapsed < 400));
        a.join();
        b.join(5000);
        System.out.println("bEventually=" + bDone);
    }
}
