package diff;

/** Wrap-around and saturation boundaries from 07 section 2 row "primitive". The C
 *  interpreter performs these with signed jint/jlong operators, where overflow is undefined
 *  behaviour in ISO C; the JVM defines it as two's-complement wrap. */
public class OverflowWrap {
    static int iadd(int a, int b) { return a + b; }
    static int isub(int a, int b) { return a - b; }
    static int imul(int a, int b) { return a * b; }
    static int ineg(int a) { return -a; }
    static long ladd(long a, long b) { return a + b; }
    static long lsub(long a, long b) { return a - b; }
    static long lmul(long a, long b) { return a * b; }
    static long lneg(long a) { return -a; }
    static int idiv(int a, int b) { return a / b; }
    static int irem(int a, int b) { return a % b; }
    static long ldiv(long a, long b) { return a / b; }
    static long lrem(long a, long b) { return a % b; }
    static int ishl(int a, int s) { return a << s; }
    static int ishr(int a, int s) { return a >> s; }
    static int iushr(int a, int s) { return a >>> s; }
    static long lshl(long a, int s) { return a << s; }
    static long lshr(long a, int s) { return a >> s; }
    static long lushr(long a, int s) { return a >>> s; }
    static int d2i(double d) { return (int) d; }
    static long d2l(double d) { return (long) d; }
    static int f2i(float f) { return (int) f; }
    static long f2l(float f) { return (long) f; }
    static int i2b(int a) { return (byte) a; }
    static int i2c(int a) { return (char) a; }
    static int i2s(int a) { return (short) a; }

    public static void main(String[] argv) {
        int mx = Integer.MAX_VALUE, mn = Integer.MIN_VALUE;
        long lmx = Long.MAX_VALUE, lmn = Long.MIN_VALUE;
        System.out.println("iadd=" + iadd(mx, 1) + "," + iadd(mn, -1));
        System.out.println("isub=" + isub(mn, 1) + "," + isub(mx, -1));
        System.out.println("imul=" + imul(mx, 2) + "," + imul(mn, -1) + "," + imul(1 << 16, 1 << 16));
        System.out.println("ineg=" + ineg(mn) + "," + ineg(mx));
        System.out.println("ladd=" + ladd(lmx, 1L) + "," + ladd(lmn, -1L));
        System.out.println("lsub=" + lsub(lmn, 1L) + "," + lsub(lmx, -1L));
        System.out.println("lmul=" + lmul(lmx, 2L) + "," + lmul(lmn, -1L));
        System.out.println("lneg=" + lneg(lmn));
        System.out.println("idiv=" + idiv(mn, -1) + "," + idiv(mx, -1) + "," + idiv(7, 2) + "," + idiv(-7, 2));
        System.out.println("irem=" + irem(mn, -1) + "," + irem(7, 2) + "," + irem(-7, 2));
        System.out.println("ldiv=" + ldiv(lmn, -1L) + "," + ldiv(7L, 2L) + "," + ldiv(-7L, 2L));
        System.out.println("lrem=" + lrem(lmn, -1L) + "," + lrem(7L, 2L) + "," + lrem(-7L, 2L));
        for (int s = -2; s <= 34; s += 12) {
            System.out.println("ishift" + s + "=" + ishl(mx, s) + "," + ishr(mn, s) + "," + iushr(mn, s));
        }
        for (int s = -2; s <= 66; s += 17) {
            System.out.println("lshift" + s + "=" + lshl(lmx, s) + "," + lshr(lmn, s) + "," + lushr(lmn, s));
        }
        System.out.println("d2i=" + d2i(2147483647.0) + "," + d2i(2147483648.0) + "," + d2i(-2147483648.0)
                + "," + d2i(-2147483649.0) + "," + d2i(Double.NaN)
                + "," + d2i(Double.POSITIVE_INFINITY) + "," + d2i(Double.NEGATIVE_INFINITY)
                + "," + d2i(2147483646.7));
        System.out.println("d2l=" + d2l(9.223372036854776E18) + "," + d2l(-9.223372036854776E18)
                + "," + d2l(Double.NaN) + "," + d2l(Double.POSITIVE_INFINITY));
        System.out.println("f2i=" + f2i(2147483647.0f) + "," + f2i(Float.NaN) + "," + f2i(-2147483649.0f));
        System.out.println("f2l=" + f2l(9.223372E18f) + "," + f2l(Float.NaN));
        System.out.println("narrow=" + i2b(128) + "," + i2b(-129) + "," + i2c(-1) + "," + i2c(65536)
                + "," + i2s(32768) + "," + i2s(-32769));
        try {
            System.out.println("div0=" + idiv(1, 0));
        } catch (ArithmeticException e) {
            System.out.println("div0=ArithmeticException:" + e.getMessage());
        }
        try {
            System.out.println("rem0=" + lrem(1L, 0L));
        } catch (ArithmeticException e) {
            System.out.println("rem0=ArithmeticException:" + e.getMessage());
        }
    }
}
