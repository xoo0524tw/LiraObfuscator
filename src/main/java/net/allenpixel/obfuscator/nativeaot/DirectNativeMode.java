package net.allenpixel.obfuscator.nativeaot;

/**
 * Execution backend selection for the native protection stage (--native-mode).
 * Mirrors VmRewriter.InvokeMode / FieldMode fail-closed semantics.
 */
public enum DirectNativeMode {
    LEGACY("legacy"),
    DIRECT_AUTO("direct-auto"),
    DIRECT_REQUIRED("direct-required");

    private final String label;

    DirectNativeMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static DirectNativeMode fromOption(String value) {
        if ("legacy".equals(value)) return LEGACY;
        if ("direct-auto".equals(value)) return DIRECT_AUTO;
        if ("direct-required".equals(value)) return DIRECT_REQUIRED;
        throw new IllegalArgumentException("--native-mode must be legacy, direct-auto or direct-required: " + value);
    }
}
