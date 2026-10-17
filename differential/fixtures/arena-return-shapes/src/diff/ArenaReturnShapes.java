package diff;

/** Every return descriptor the stub must move into a JVM local before the frame is
 *  released: void, the four narrow integer kinds, int, float, long, double,
 *  reference and array. The long case uses a value above 2^53 so a truncated or
 *  boxed round trip cannot silently produce the same digits. */
public class ArenaReturnShapes {
    static int sink;

    static void retVoid(int n) { sink = n * 3; }
    static boolean retZ(boolean b, int n) { sink = n; return !b; }
    static byte retB(byte b, int n) { sink = n; return (byte) (b + 1); }
    static char retC(char c, int n) { sink = n; return (char) (c + 1); }
    static short retS(short s, int n) { sink = n; return (short) (s + 1); }
    static int retI(int i, int n) { sink = n; return i + 1; }
    static float retF(float f, int n) { sink = n; return f + 0.5f; }
    static long retJ(long j, int n) { sink = n; return j + 1L; }
    static double retD(double d, int n) { sink = n; return d + 0.25d; }
    static Object retRef(Object o, int n) { sink = n; return o; }
    static int[] retArray(int[] a, int n) { sink = n; return a; }
    static long retWide(long j, double d, Object o) { return j + (long) d + (o == null ? 0 : 1); }
    static String retString(String s, int n) { sink = n; return s + "!"; }

    public static void main(String[] args) {
        Object token = new Object();
        int[] array = {1, 2, 3};
        retVoid(7);
        System.out.println("void=" + sink);
        System.out.println("Z=" + retZ(true, 1));
        System.out.println("B=" + retB((byte) 41, 2));
        System.out.println("C=" + retC((char) 65, 3));
        System.out.println("S=" + retS((short) 4095, 4));
        System.out.println("I=" + retI(41, 5));
        System.out.println("F=" + retF(1.25f, 6));
        System.out.println("J=" + retJ(9007199254740993L, 7));
        System.out.println("D=" + retD(0.5d, 8));
        System.out.println("ref=" + (retRef(token, 9) == token));
        System.out.println("array=" + (retArray(array, 10) == array) + ":" + array.length);
        System.out.println("wide=" + retWide(1000L, 2.75d, token));
        System.out.println("wideNull=" + retWide(1000L, 2.75d, null));
        System.out.println("string=" + retString("s", 11));
        System.out.println("sinkSequence=" + sink);
        System.out.println("ok");
    }
}
