package diff;

/** wait() requires the calling thread to own the object's real monitor. A lock-table entry
 *  is not ownership, so wait throws IllegalMonitorStateException instead of parking. */
public class MonitorWaitNotify {
    static String waitOnce(Object o) {
        synchronized (o) {
            try {
                o.wait(50);
                return "waited";
            } catch (IllegalMonitorStateException e) {
                return "IllegalMonitorStateException";
            } catch (InterruptedException e) {
                return "interrupted";
            }
        }
    }

    public static void main(String[] args) {
        System.out.println("wait=" + waitOnce(new Object()));
    }
}
