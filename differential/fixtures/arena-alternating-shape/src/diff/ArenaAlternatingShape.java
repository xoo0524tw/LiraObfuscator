package diff;

import java.lang.ref.WeakReference;

/** Alternating frame shapes. The wide method writes references high into the frame
 *  and the narrow one is called immediately afterwards, so a release that only
 *  cleared the narrow method's own range would leave the wide method's references
 *  reachable. The garbage check makes that observable: the object handed back must
 *  become collectable once the call has returned. */
public class ArenaAlternatingShape {
    static int wide(Object a, Object b, Object c, Object d, int n) {
        Object[] held = new Object[n];
        for (int i = 0; i < n; i++) held[i] = new byte[64];
        int sum = held.length;
        if (a != null) sum += 1;
        if (b != null) sum += 2;
        if (c != null) sum += 4;
        if (d != null) sum += 8;
        return sum;
    }

    static int narrow(int n) {
        return n * 2;
    }

    static Object allocateGarbage(int n) {
        Object[] held = new Object[n];
        for (int i = 0; i < n; i++) held[i] = new byte[1024];
        return held[0];
    }

    static int mixedShape(long wideValue, Object ref, double frac, int n) {
        Object[] local = new Object[n];
        for (int i = 0; i < n; i++) local[i] = ref;
        int sum = 0;
        for (int i = 0; i < n; i++) if (local[i] == ref) sum++;
        return sum + (int) (wideValue >>> 32) + (int) wideValue + (int) frac;
    }

    public static void main(String[] args) {
        Object a = new Object(), b = new Object(), c = new Object(), d = new Object();
        int checksum = 0;
        for (int i = 0; i < 2000; i++) {
            checksum += wide(a, b, c, d, 8);
            checksum += narrow(i);
            checksum += mixedShape(i * 4294967297L, a, i * 0.5d, 4);
        }
        System.out.println("checksum=" + checksum);

        WeakReference<Object> weak = new WeakReference<Object>(allocateGarbage(64));
        boolean cleared = false;
        for (int attempt = 0; attempt < 100 && !cleared; attempt++) {
            System.gc();
            cleared = weak.get() == null;
        }
        System.out.println("garbageCleared=" + cleared);
        System.out.println("ok");
    }
}
