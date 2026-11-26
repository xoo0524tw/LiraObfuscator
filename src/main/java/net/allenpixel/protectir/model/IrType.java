package net.allenpixel.protectir.model;

/** Typed value categories in the shared protection IR. Category-2 slots are abstracted away. */
public enum IrType {
    VOID(0, "V"),
    I32(1, "I"),
    I64(2, "J"),
    F32(1, "F"),
    F64(2, "D"),
    REF(1, "Ljava/lang/Object;");

    public final int jvmSlots;
    public final String canonicalDesc;

    IrType(int jvmSlots, String canonicalDesc) {
        this.jvmSlots = jvmSlots;
        this.canonicalDesc = canonicalDesc;
    }

    public boolean isWide() {
        return jvmSlots == 2;
    }

    public static IrType fromDescriptorChar(char c) {
        switch (c) {
            case 'V': return VOID;
            case 'Z':
            case 'B':
            case 'C':
            case 'S':
            case 'I': return I32;
            case 'J': return I64;
            case 'F': return F32;
            case 'D': return F64;
            case 'L':
            case '[': return REF;
            default: throw new IllegalArgumentException("Unknown descriptor char: " + c);
        }
    }

    public static IrType fromDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) throw new IllegalArgumentException("Empty descriptor");
        return fromDescriptorChar(desc.charAt(0));
    }

    public static IrType returnTypeOf(String methodDesc) {
        int idx = methodDesc.indexOf(')');
        if (idx < 0 || idx + 1 >= methodDesc.length())
            throw new IllegalArgumentException("Invalid method descriptor: " + methodDesc);
        return fromDescriptorChar(methodDesc.charAt(idx + 1));
    }
}
