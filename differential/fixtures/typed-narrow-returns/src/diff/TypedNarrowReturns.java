package diff;

public final class TypedNarrowReturns {
    public static boolean bool(boolean value) { return value; }
    public static byte byteValue(int value) { return (byte) value; }
    public static char charValue(int value) { return (char) value; }
    public static short shortValue(int value) { return (short) value; }
    public static int wide(int value) { return value - 12345; }

    public static int probe(boolean flag, int value) {
        return (bool(flag) ? 1 : 0) + byteValue(value) + charValue(value)
                + shortValue(value) + "AZ".charAt(value & 1);
    }

    public static void main(String[] args) {
        int[] values = {0, 127, 128, 255, 32767, 32768, 65535, -1, -32769,
                Integer.MIN_VALUE, Integer.MAX_VALUE};
        long sum = 0;
        for (int value : values) {
            if (wide(value) != value - 12345) throw new AssertionError("signed wide iinc");
            for (boolean flag : new boolean[]{false, true}) {
                int expected = (flag ? 1 : 0) + (byte) value + (char) value
                        + (short) value + "AZ".charAt(value & 1);
                int actual = probe(flag, value);
                if (actual != expected) throw new AssertionError(value + ":" + actual + ":" + expected);
                sum += actual;
            }
        }
        System.out.println("narrow-checksum=" + sum);
        System.out.println("typed-narrow-returns=ok");
    }
}
