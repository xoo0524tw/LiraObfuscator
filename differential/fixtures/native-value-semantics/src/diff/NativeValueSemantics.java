package diff;

import java.util.concurrent.CountDownLatch;

public final class NativeValueSemantics {
    static String literal() { return "lira-native-value-semantics"; }
    static long divide(long left, long right) { return left / right; }
    static int marker() { return 42; }

    public static void main(String[] args) throws InterruptedException {
        String[] values = new String[8];
        Thread[] threads = new Thread[values.length];
        CountDownLatch start = new CountDownLatch(1);
        for (int i = 0; i < values.length; i++) {
            final int index = i;
            threads[i] = new Thread(() -> {
                try {
                    start.await();
                    values[index] = literal();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            threads[i].start();
        }
        start.countDown();
        boolean same = true;
        for (int i = 0; i < threads.length; i++) {
            threads[i].join();
            String value = values[i];
            same &= value != null && value == "lira-native-value-semantics" && value == value.intern();
        }
        System.out.println("literal=" + same);
        System.out.println("divide=" + divide(Long.MIN_VALUE, -1L) + "," + divide(-7L, 2L));
        try {
            divide(1L, 0L);
            throw new AssertionError("division by zero returned");
        } catch (ArithmeticException expected) {
            System.out.println("divide-zero");
        }
        System.out.println("marker=" + marker());
    }
}
