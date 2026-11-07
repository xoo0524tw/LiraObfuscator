package net.allenpixel.obfuscator.vmrt;

/** Versioned contract between a generated CodePool and this interpreter.
 *
 *  MAJOR changes whenever the Frame layout, the Pool interface, the register operand
 *  encoding or the site-table layout changes. A FEATURE_* bit advertises an optional
 *  layout a pool may require; a pool requiring a bit this runtime does not implement is
 *  rejected before any user code executes. GENERATOR is a receipt: a pool and runtime
 *  built by different generators are treated as a mixed pair, never as compatible. */
public final class RuntimeAbi {
    public static final int MAJOR = 1;

    public static final int FEATURE_SITES = 1;
    public static final int FEATURE_TYPED_INVOKE = 1 << 1;   // P2-T5 typed (Frame)void invoke adapters
    public static final int FEATURE_TYPED_FIELD = 1 << 2;    // P2-T6 typed (Frame)void field adapters
    public static final int SUPPORTED = FEATURE_SITES | FEATURE_TYPED_INVOKE | FEATURE_TYPED_FIELD;

    /** Layout versions bound by MAJOR 1. Kept explicit so a change is a deliberate edit. */
    public static final int FRAME_LAYOUT = 1;
    public static final int SITE_LAYOUT = 1;
    public static final int ARENA_CLEAR_POLICY = 1;

    public static final String GENERATOR = "lira-vm/2";

    private RuntimeAbi() {}

    public static void check(int major, int features, String generator) {
        if (major != MAJOR)
            throw new IllegalStateException("lira-vm: unsupported runtime ABI " + major
                    + " (this runtime implements " + MAJOR + ")");
        int unsupported = features & ~SUPPORTED;
        if (unsupported != 0)
            throw new IllegalStateException("lira-vm: pool requires unsupported features 0x"
                    + Integer.toHexString(unsupported));
        if ((features & FEATURE_SITES) == 0)
            throw new IllegalStateException("lira-vm: pool is missing FEATURE_SITES");
        if (!GENERATOR.equals(generator))
            throw new IllegalStateException("lira-vm: mixed pool/runtime generator " + generator
                    + " (expected " + GENERATOR + ")");
    }
}
