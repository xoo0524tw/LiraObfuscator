package net.allenpixel.obfuscator.vmtool;

/** Conversion-time metadata for one dynamic invoke or field instruction.
 *
 *  The identity half is fixed from the input class: the site id is the original bytecode
 *  PC, so it survives lifting, block shuffling and stub emission and can be recovered from
 *  the input class alone. The generated half (const index, program vpc, eventual adapter)
 *  is filled in as the conversion proceeds. Only this tool-side class may use Java 17;
 *  the runtime copy is {@code net.allenpixel.obfuscator.vmrt.SiteSpec}, an immutable layout.
 *
 *  Invoke and field modes independently route eligible sites through their typed opcode.
 *  Both use the original caller's single-operation (Frame)V adapter. */
public final class BridgePlan {
    public static final int ROUTE_LEGACY = 0, ROUTE_TYPED = 1;

    // ---- original identity
    public final String methodOwner, methodName, methodDesc;
    public final int siteId;            // original bytecode PC, unique within the method
    public final int opcode;            // original JVM opcode (0xB2..0xB9)
    public final int refTag;            // original CP reference tag
    public final int callKind;          // Isa.CALL_* or Isa.{S,}FLD_GET/PUT
    public final String targetOwner, targetName, targetDesc;
    public final boolean targetPresent; // owner is java/* or part of the payload

    // ---- register shape, in program operand order
    public final int[] inputPacked;     // (register << 1) | primitive
    public final int[] inputKinds;      // K_A(9) or the primitive kind
    public final int dstReg;            // -1 for void
    public final int dstKind;           // 0 void, 9 reference, 1..8 primitive

    // ---- access decision available at lift time
    public String receiverType;         // null for static sites
    public String receiverBasis;        // static / symbolic-owner / verifier

    // ---- generated half
    public int opWord = -1;             // pre-shuffle opcode word
    public int opVpc = -1;              // post-shuffle program word
    public int constIndex = -1;
    public int vmOpcode = -1;
    public boolean erasedBridge;        // executed through a generated caller helper
    public int route = ROUTE_LEGACY;
    /** Set for every site by the lifter's recordSite: why this site routes typed or legacy
     *  under the configured invoke mode (typed-auto-eligible, erased-bridge-keeps-legacy,
     *  invoke-mode-legacy, ...). */
    public String routeReason = "invoke-mode-legacy";
    public String adapterName, adapterDesc, adapterBodyHash;

    public BridgePlan(String methodOwner, String methodName, String methodDesc,
                      int siteId, int opcode, int refTag, int callKind,
                      String targetOwner, String targetName, String targetDesc,
                      boolean targetPresent, int[] inputPacked, int[] inputKinds,
                      int dstReg, int dstKind, boolean erasedBridge) {
        this.methodOwner = methodOwner;
        this.methodName = methodName;
        this.methodDesc = methodDesc;
        this.siteId = siteId;
        this.opcode = opcode;
        this.refTag = refTag;
        this.callKind = callKind;
        this.targetOwner = targetOwner;
        this.targetName = targetName;
        this.targetDesc = targetDesc;
        this.targetPresent = targetPresent;
        this.inputPacked = inputPacked;
        this.inputKinds = inputKinds;
        this.dstReg = dstReg;
        this.dstKind = dstKind;
        this.erasedBridge = erasedBridge;
        boolean hasReceiver = opcode != 0xB2 && opcode != 0xB3 && opcode != 0xB8;
        this.receiverType = hasReceiver ? targetOwner : null;
        this.receiverBasis = hasReceiver ? "symbolic-owner" : "static";
    }

    /** The original PC is the only site coordinate the report and the runtime share. */
    public int originalPc() { return siteId; }

    public boolean typed() { return route == ROUTE_TYPED; }

    public boolean field() { return opcode >= 0xB2 && opcode <= 0xB5; }

    public boolean hasReceiver() {
        return opcode == 0xB4 || opcode == 0xB5 || opcode == 0xB6 || opcode == 0xB9;
    }

    /** Inferred verifier subtypes can be inaccessible. Only the declaring-aware helper
     *  chooses the cast; null means unavailable metadata, NOT a request to cast caller. */
    void resolveReceiver() {
        if (!hasReceiver()) {
            if (opcode == 0xB7 && !targetName.equals("<init>")) {
                receiverType = methodOwner;
                receiverBasis = "special-caller";
            }
            return;
        }
        String type = net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard.declaringAwareReceiver(
                methodOwner, targetOwner, targetName, targetDesc, field());
        receiverType = type != null ? type : targetOwner;
        receiverBasis = type != null ? "declaring-aware" : "symbolic-owner";
    }
}
