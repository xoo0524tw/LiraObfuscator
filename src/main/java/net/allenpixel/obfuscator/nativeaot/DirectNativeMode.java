package net.allenpixel.obfuscator.nativeaot;

/**
 * Execution backend selection for the native protection stage (--native-mode).
 * Mirrors VmRewriter.InvokeMode / FieldMode fail-closed semantics.
 */
public enum DirectNativeMode {
    LEGACY("legacy"),
    DIRECT_AUTO("direct-auto"),
    DIRECT_REQUIRED("direct-required"),
    NATIVE_VM_AUTO("native-vm-auto"),
    NATIVE_VM_REQUIRED("native-vm-required");

    private final String label;

    DirectNativeMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isDirect() {
        return this == DIRECT_AUTO || this == DIRECT_REQUIRED;
    }

    public boolean isNativeVm() {
        return this == NATIVE_VM_AUTO || this == NATIVE_VM_REQUIRED;
    }

    public boolean isRequired() {
        return this == DIRECT_REQUIRED || this == NATIVE_VM_REQUIRED;
    }

    public static DirectNativeMode fromOption(String value) {
        if ("legacy".equals(value)) return LEGACY;
        if ("direct-auto".equals(value)) return DIRECT_AUTO;
        if ("direct-required".equals(value)) return DIRECT_REQUIRED;
        if ("native-vm-auto".equals(value)) return NATIVE_VM_AUTO;
        if ("native-vm-required".equals(value)) return NATIVE_VM_REQUIRED;
        throw new IllegalArgumentException(
                "--native-mode must be legacy, direct-auto, direct-required, native-vm-auto or native-vm-required: " + value);
    }
}
