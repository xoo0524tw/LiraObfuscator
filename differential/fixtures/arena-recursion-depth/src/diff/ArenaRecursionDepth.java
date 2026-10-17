package diff;

/** Depth boundary for the frame arena: a single frame, the cached-depth budget,
 *  one past it, and a spill depth well beyond it. Mutual recursion gives the two
 *  alternating frames different register shapes, and the wide and reference locals
 *  are read again after the nested call returns, so an inner acquire that
 *  disturbed the outer frame would change the result. */
public class ArenaRecursionDepth {
    static int descend(int depth, int acc) {
        if (depth == 0) return acc;
        return descend(depth - 1, acc + depth);
    }

    static int ping(int depth, int acc) {
        if (depth == 0) return acc;
        long wide = depth * 31L;
        double frac = depth * 1.5d;
        int[] ref = new int[depth & 7];
        for (int i = 0; i < ref.length; i++) ref[i] = depth - i;
        int inner = pong(depth - 1, acc + depth);
        int total = 0;
        for (int i = 0; i < ref.length; i++) total += ref[i];
        return inner + (int) (wide >>> 1) + (int) frac + total;
    }

    static int pong(int depth, int acc) {
        if (depth == 0) return acc;
        return ping(depth - 1, acc ^ depth);
    }

    static int unwind(int depth) {
        if (depth == 0) throw new IllegalStateException("bottom");
        return 1 + unwind(depth - 1);
    }

    public static void main(String[] args) {
        int[] depths = {1, 16, 17, 64};
        for (int i = 0; i < depths.length; i++) {
            int d = depths[i];
            System.out.println("descend" + d + "=" + descend(d, 0));
        }
        for (int i = 0; i < depths.length; i++) {
            int d = depths[i];
            System.out.println("mutual" + d + "=" + ping(d, 0));
        }
        for (int i = 0; i < depths.length; i++) {
            int d = depths[i];
            try {
                System.out.println("unwind" + d + "=" + unwind(d));
            } catch (IllegalStateException e) {
                System.out.println("unwind" + d + "=" + e.getMessage());
            }
        }
        System.out.println("ok");
    }
}
