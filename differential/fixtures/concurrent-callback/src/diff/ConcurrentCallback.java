package diff;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public class ConcurrentCallback {
    public static class Box { volatile Object ref; volatile long number; }
    interface Callback { int apply(int x); }
    static int work(Box b, Callback callback, int n) {
        int sum = 0;
        for (int i = 0; i < n; i++) {
            b.ref = new String("abc");
            b.number = i;
            sum += callback.apply(b.ref.toString().length()) + (int)b.number;
        }
        return sum;
    }
    static int nested(int x) { return x * 2; }
    public static void main(String[] args) throws Exception {
        final int[] sums = new int[6];
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final CountDownLatch start = new CountDownLatch(1);
        Thread[] threads = new Thread[sums.length];
        for (int i = 0; i < threads.length; i++) {
            final int index = i;
            threads[i] = new Thread(new Runnable() { public void run() {
                try {
                    start.await();
                    sums[index] = work(new Box(), new Callback() { public int apply(int x) { return nested(x); } }, 4000);
                } catch (Throwable t) { failure.compareAndSet(null, t); }
            }});
            threads[i].start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        if (failure.get() != null) throw new AssertionError(failure.get());
        for (int value : sums) System.out.println("sum=" + value);
    }
}
