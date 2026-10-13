package benchpayload;
public final class ImmediateKernel {
    private ImmediateKernel() {}
    public static int immediates(int value, int rounds) {
        for (int i = 0; i < rounds; i++) {
            value = (value * 31 + 17) ^ (value >>> 5);
            value = (value << 3) - 11;
            if ((value & 31) == 5) value += 13;
        }
        return value;
    }
}
