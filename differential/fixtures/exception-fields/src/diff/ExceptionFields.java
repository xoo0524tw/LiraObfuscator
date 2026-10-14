package diff;

public class ExceptionFields {
    static volatile int effect;
    volatile long wide;
    Object ref;
    static int side(int value) { effect = effect * 10 + value; return value; }
    static int order() {
        effect = 0;
        try { int[] a = null; return a[side(1)] + side(2); }
        catch (NullPointerException expected) { return effect; }
        finally { effect = effect * 10 + 3; }
    }
    static int nested(int value) {
        try {
            try { return side(4) / value; }
            catch (IllegalArgumentException wrong) { return 100; }
            finally { side(5); }
        } catch (ArithmeticException expected) { side(6); return 7; }
        finally { side(8); }
    }
    static long fields(ExceptionFields a, Object value) {
        a.wide = 0x123456789abcdef0L;
        a.ref = value;
        if (a.ref != value) throw new AssertionError();
        return a.wide;
    }
    public static void main(String[] args) {
        System.out.println("order=" + order() + ":" + effect);
        effect = 0;
        System.out.println("nested=" + nested(0) + ":" + effect);
        effect = 0;
        System.out.println("normal=" + nested(2) + ":" + effect);
        System.out.println("fields=" + fields(new ExceptionFields(), new Object()));
    }
}
