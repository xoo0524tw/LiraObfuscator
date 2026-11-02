package net.allenpixel.obfuscator.vmtool;

/** Immediate values are signed; local and constant-pool indices remain unsigned. */
public final class BytecodeCheck {
    public static void main(String[] args) {
        int checks = 0;
        for (int value = Short.MIN_VALUE; value <= Short.MAX_VALUE; value++) {
            Bytecode push = Bytecode.decode(new byte[]{0x11, (byte) (value >> 8), (byte) value, (byte) 0xAC});
            require(push.unsupported == null && push.insns.size() == 2
                    && push.insns.get(0).a == value && push.insns.get(1).pc == 3, "sipush " + value);
            Bytecode inc = Bytecode.decode(new byte[]{(byte) 0xC4, (byte) 0x84,
                    (byte) 0x9C, 0x40, (byte) (value >> 8), (byte) value, (byte) 0xB1});
            require(inc.unsupported == null && inc.insns.get(0).a == 40000
                    && inc.insns.get(0).b == value && inc.insns.get(1).pc == 6, "wide iinc " + value);
            checks += 2;
        }
        for (int value = Byte.MIN_VALUE; value <= Byte.MAX_VALUE; value++) {
            Bytecode push = Bytecode.decode(new byte[]{0x10, (byte) value, (byte) 0xAC});
            require(push.insns.get(0).a == value, "bipush " + value);
            checks++;
        }
        Bytecode cp = Bytecode.decode(new byte[]{0x13, (byte) 0x9C, 0x40, (byte) 0xB0});
        require(cp.insns.get(0).a == 40000, "ldc_w index must remain unsigned");
        System.out.println("Bytecode immediate checks passed: " + (checks + 1));
    }
    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
