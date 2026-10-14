package diff;

public class ReferenceRoots {
    static Object field = new Object();
    interface Callback { Object apply(Object value); }
    static Object identity(Object x) { return x; }
    static Object roots(Object borrowed, int iterations) {
        Object a = borrowed, b = a;
        Object[] box = new Object[2];
        box[0] = borrowed;
        for (int i = 0; i < iterations; i++) {
            Object tmp = new byte[32];
            box[1] = tmp;
            if (identity(a) != b || box[0] != a || field != identity(field)) throw new AssertionError("alias");
            try {
                if ((i & 31) == 0) throw new IllegalStateException("test");
            } catch (IllegalStateException expected) {
                if (identity(b) != borrowed) throw new AssertionError("handler root");
            }
            identity(tmp); // pop a returned local handle
            if ((i & 1023) == 0) System.gc();
        }
        return b;
    }
    static Object callback(Callback fn, Object value) { return fn.apply(value); }
    static int text(String value) {
        int hash = 0;
        for (int i = 0; i < value.length(); i++) hash = hash * 31 + value.charAt(i);
        return hash;
    }
    public static void main(String[] args) {
        final Object value = new Object();
        System.out.println("root=" + (roots(value, 40000) == value));
        System.out.println("reenter=" + (callback(new Callback() {
            public Object apply(Object v) { return roots(v, 2000); }
        }, value) == value));
        System.out.println("utf16=" + text("\u0000\ud800X\udfff\ud83d\ude00"));
    }
}
