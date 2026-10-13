package diff;

/** Same object locked twice in one frame, and a throw out of a locked region: the monitor
 *  must still be released so a later acquirer is not blocked. */
public class MonitorReentrant {
    static volatile boolean released = false;

    static int nested(Object o) {
        synchronized (o) {
            synchronized (o) {
                return 2;
            }
        }
    }

    static int throwInside(Object o) {
        synchronized (o) {
            if (o != null) throw new IllegalStateException("inside");
            return 0;
        }
    }

    static void acquireLater(final Object o) {
        synchronized (o) { released = true; }
    }

    public static void main(String[] args) throws Exception {
        Object o = new Object();
        System.out.println("nested=" + nested(o));
        try {
            throwInside(o);
            System.out.println("throw=no-exception");
        } catch (IllegalStateException e) {
            System.out.println("throw=" + e.getMessage());
        }
        final Object key = o;
        Thread t = new Thread(new Runnable() { public void run() { acquireLater(key); } });
        t.start();
        t.join(500);
        System.out.println("monitorReleased=" + released);
        t.join(5000);
        System.out.println("final=" + released);
    }
}
