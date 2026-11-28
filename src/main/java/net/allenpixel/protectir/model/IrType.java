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
        if (methodDesc == null) throw new IllegalArgumentException("Null method descriptor");
        int idx = methodDesc.indexOf(')');
        if (idx < 0 || idx + 1 >= methodDesc.length())
            throw new IllegalArgumentException("Invalid method descriptor: " + methodDesc);
        return fromDescriptorChar(methodDesc.charAt(idx + 1));
    }

    public static java.util.List<IrType> paramTypesOf(String methodDesc) {
        if (methodDesc == null || methodDesc.isEmpty() || methodDesc.charAt(0) != '(')
            throw new IllegalArgumentException("Invalid method descriptor: " + methodDesc);
        int end = methodDesc.indexOf(')');
        if (end < 1) throw new IllegalArgumentException("Invalid method descriptor: " + methodDesc);
        java.util.List<IrType> out = new java.util.ArrayList<>();
        int i = 1;
        while (i < end) {
            char c = methodDesc.charAt(i);
            if (c == 'L') {
                int semi = methodDesc.indexOf(';', i + 1);
                if (semi < 0 || semi >= end) throw new IllegalArgumentException("Invalid object param in: " + methodDesc);
                out.add(REF);
                i = semi + 1;
            } else if (c == '[') {
                while (i < end && methodDesc.charAt(i) == '[') i++;
                if (i >= end) throw new IllegalArgumentException("Invalid array param in: " + methodDesc);
                if (methodDesc.charAt(i) == 'L') {
                    int semi = methodDesc.indexOf(';', i + 1);
                    if (semi < 0 || semi >= end) throw new IllegalArgumentException("Invalid array object param in: " + methodDesc);
                    i = semi + 1;
                } else {
                    fromDescriptorChar(methodDesc.charAt(i));
                    i++;
                }
                out.add(REF);
            } else {
                IrType pt = fromDescriptorChar(c);
                if (pt == VOID) throw new IllegalArgumentException("VOID parameter in: " + methodDesc);
                out.add(pt);
                i++;
            }
        }
        return out;
    }
}
