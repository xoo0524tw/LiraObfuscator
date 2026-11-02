package net.allenpixel.obfuscator.vmrt;

/** Immutable conversion-time description of one dynamic invoke or field site.
 *
 *  The site id is the original bytecode PC, so it survives lifting, block shuffling and
 *  stub emission. {@link ProgramState} validates every field against the decrypted
 *  program before the first dispatch; instances are never mutated afterwards. */
public final class SiteSpec {
    public final int siteId;
    public final int opVpc;
    public final int vmOpcode;
    public final int constIndex;
    public final int dstReg;
    public final int dstKind;
    /** The caller-class adapter for a typed invoke/field site, or null for a legacy
     *  site. The name is resolved only on first dispatch, against the original caller's
     *  Lookup, as an exact (Frame)void static. */
    public final String adapterName;
    private final int[] inputs;

    SiteSpec(int siteId, int opVpc, int vmOpcode, int constIndex, int dstReg, int dstKind,
             int[] inputs, String adapterName) {
        this.siteId = siteId;
        this.opVpc = opVpc;
        this.vmOpcode = vmOpcode;
        this.constIndex = constIndex;
        this.dstReg = dstReg;
        this.dstKind = dstKind;
        this.inputs = inputs.clone();
        this.adapterName = adapterName;
    }

    /** Packed register operands in program order: (register << 1) | isPrimitive. */
    public int inputCount() { return inputs.length; }

    public int input(int index) { return inputs[index]; }
}
