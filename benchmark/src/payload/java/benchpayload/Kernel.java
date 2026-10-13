package benchpayload;

/** Only the methods in methods.txt are transformed. Harness and Helpers stay Java. */
public final class Kernel {
    private Kernel() {}

    public static long tiny(long a, int b) {
        long r = a ^ ((long) b << 13);
        r *= 0x5DEECE66DL;
        r += (a >> 7) ^ ((long) b >>> 3);
        return r ^ (r >>> 32);
    }

    public static long loop(long seed, int rounds) {
        long r = seed;
        for (int i = 0; i < rounds; i++) {
            r ^= (long) i << 13;
            r *= 0x5DEECE66DL;
            r += (seed >> 7) ^ (r >>> 3);
            r ^= r >>> 32;
        }
        return r;
    }

    public static long invoke(long a, long b) {
        return Helpers.mix(Helpers.mix(a, b), a ^ b);
    }

    public static long array(int[] values, int salt) {
        long s = salt;
        for (int i = 0; i < values.length; i++) s += (long) values[i] * (i + 1);
        return s ^ (s >>> 17);
    }

    public static String strings(String input, int key) {
        char[] chars = input.toCharArray();
        for (int i = 0; i < chars.length; i++) chars[i] ^= key + i * 31;
        return new String(chars);
    }

    public static boolean authorization(String token, long nonce, int expected) {
        long hash = nonce ^ 0x6A09E667F3BCC909L;
        for (int i = 0; i < token.length(); i++) {
            hash = (hash ^ token.charAt(i)) * 0x100000001B3L;
            hash ^= hash >>> 29;
        }
        return (int) (hash ^ (hash >>> 32)) == expected;
    }

    public static int exceptions(int numerator, int divisor) {
        try { return numerator / divisor; }
        catch (ArithmeticException e) { return numerator ^ 0x5A5A5A5A; }
    }
}
