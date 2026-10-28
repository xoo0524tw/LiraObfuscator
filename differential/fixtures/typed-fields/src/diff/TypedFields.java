package diff;

public final class TypedFields {
    public static final class Box {
        public boolean z;
        public byte b;
        public char c;
        public short s;
        public int i;
        public long j;
        public float f;
        public double d;
        public Object ref;
        public volatile int signal;
        public final int fixed = 31;
    }
    public static final class Statics {
        public static long wide;
        public static Object reference;
        public static volatile long published;
        static { System.out.println("statics-init"); }
    }
    private static int calls;

    public static void write(Box box, Object marker) {
        box.z = true;
        box.b = (byte) -127;
        box.c = '\uffff';
        box.s = (short) -32000;
        box.i = -12345;
        box.j = 0x123456789abcdef0L;
        box.f = -0.0f;
        box.d = -0.0d;
        box.ref = marker;
        box.signal = 1;
    }
    public static long read(Box box, Object marker) {
        if (!box.z || box.b != -127 || box.c != 65535 || box.s != -32000
                || box.i != -12345 || box.ref != marker || box.signal != 1
                || Float.floatToRawIntBits(box.f) != 0x80000000
                || Double.doubleToRawLongBits(box.d) != 0x8000000000000000L)
            throw new AssertionError("field mismatch");
        return box.j;
    }
    public static Object statics(Object marker) {
        Statics.wide = 0x123456789abcdef0L;
        Statics.reference = marker;
        Statics.published = Statics.wide;
        if (Statics.published != 0x123456789abcdef0L) throw new AssertionError("static mismatch");
        return Statics.reference;
    }
    public static void ordered(Box box) { box.i = fail(); }
    private static int fail() { calls++; throw new ArithmeticException("argument-first"); }

    public static void main(String[] args) {
        Box box = new Box();
        Object marker = new Object();
        write(box, marker);
        if (read(box, marker) != 0x123456789abcdef0L) throw new AssertionError("wide mismatch");
        System.out.println("typed-fields=ok");
        if (statics(marker) != marker) throw new AssertionError("static alias mismatch");
        System.out.println("static-fields=ok");
        try { ordered(null); throw new AssertionError("missing argument failure"); }
        catch (ArithmeticException expected) {
            if (calls != 1) throw new AssertionError("argument repeated");
            System.out.println("argument-before-null");
        }
        try { write(null, marker); throw new AssertionError("missing null failure"); }
        catch (NullPointerException expected) { System.out.println("null-field"); }
    }
}
