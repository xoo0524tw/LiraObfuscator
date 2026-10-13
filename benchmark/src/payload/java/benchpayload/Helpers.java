package benchpayload;
public final class Helpers {
    private Helpers() {}
    public static long mix(long a, long b) { return ((a ^ b) * 0x5DEECE66DL) ^ (a >>> 19); }
    /** Selected only to activate the native pass for runtime-native mode. */
    public static int marker(int x) { return x + 1; }
}
