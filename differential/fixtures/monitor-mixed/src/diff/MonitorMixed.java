package diff;

/** Only vmHold is converted; javaHold stays ordinary Java. Both synchronise on KEY, so the
 *  two must be mutually exclusive. An emulated lock is invisible to the JVM monitor. */
public class MonitorMixed {
    static final Object KEY = new Object();
    static volatile boolean vmInside = false;
    static volatile boolean javaAcquired = false;

    static void vmHold(long millis) {
        synchronized (KEY) {
            vmInside = true;
            try { Thread.sleep(millis); } catch (InterruptedException e) { }
            vmInside = false;
        }
    }

    static void javaHold() {
        synchronized (KEY) { javaAcquired = true; }
    }

    public static void main(String[] args) throws Exception {
        Thread a = new Thread(new Runnable() { public void run() { vmHold(1000); } });
        a.start();
        long guard = 0;
        while (!vmInside && guard++ < 5000) Thread.sleep(1);
        if (!vmInside) { System.out.println("harness=vm-never-entered"); return; }
        Thread b = new Thread(new Runnable() { public void run() { javaHold(); } });
        b.start();
        b.join(400);
        System.out.println("javaBlocked=" + (!javaAcquired));
        a.join();
        b.join(5000);
        System.out.println("javaEventually=" + javaAcquired);
    }
}
