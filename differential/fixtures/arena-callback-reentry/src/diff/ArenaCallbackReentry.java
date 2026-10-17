package diff;

/** A converted method calls back into Java, and the callback re-enters other
 *  converted methods with different register shapes. Nested acquire and release
 *  must not disturb the outer frame: the outer method's wide and reference locals
 *  are read again after the callback returns. */
public class ArenaCallbackReentry {
    interface Callback {
        int onValue(int value, Object token);
    }

    static Object tokenA = new Object();
    static Object tokenB = new Object();

    static int leaf(int n, Object token) {
        if (token == null) throw new NullPointerException("token");
        long wide = n * 17L;
        double frac = n * 0.25d;
        int[] buf = new int[n & 15];
        for (int i = 0; i < buf.length; i++) buf[i] = i * n;
        int sum = 0;
        for (int i = 0; i < buf.length; i++) sum += buf[i];
        return sum + (int) wide + (int) frac + buf.length;
    }

    static int drive(int depth, Callback cb, int value) {
        Object[] held = new Object[3];
        long wide = depth * 100003L;
        held[0] = Integer.valueOf(value);
        held[1] = Integer.valueOf(cb.onValue(value, tokenA));
        held[2] = Integer.valueOf(cb.onValue(((Integer) held[1]).intValue(), tokenB));
        int total = ((Integer) held[0]).intValue()
                + ((Integer) held[1]).intValue()
                + ((Integer) held[2]).intValue()
                + (int) (wide >>> 1) + held.length;
        if (depth == 0) return total;
        return drive(depth - 1, cb, total & 1023) + total;
    }

    static int applyTwice(Callback cb, int value) {
        return cb.onValue(cb.onValue(value, tokenA), tokenB);
    }

    public static void main(String[] args) {
        final int[] calls = {0};
        Callback cb = new Callback() {
            public int onValue(int value, Object token) {
                calls[0]++;
                return leaf(value & 31, token) + (token == tokenA ? 1 : 2);
            }
        };
        System.out.println("drive=" + drive(5, cb, 3));
        System.out.println("calls=" + calls[0]);
        calls[0] = 0;
        System.out.println("twice=" + applyTwice(cb, 7));
        System.out.println("twiceCalls=" + calls[0]);
        System.out.println("leaf=" + leaf(9, tokenA));
        System.out.println("ok");
    }
}
