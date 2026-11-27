package net.allenpixel.obfuscator.core.config;

import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPool;
import net.allenpixel.obfuscator.core.classfile.constpool.ResolvedMethodRefConstant;
import net.allenpixel.obfuscator.core.classfile.insn.ConstantRefInstruction;
import net.allenpixel.obfuscator.core.classfile.insn.Instruction;
import net.allenpixel.obfuscator.core.classfile.insn.SimpleInstruction;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;

import java.util.List;
import java.util.Locale;

/**
 * Dynamic opt-in hardening configuration for the frontend {@code core/} passes:
 * <ul>
 *   <li>Control-flow instruction-count windowing ({@code LIRA_FLOW_MIN_INSTRUCTIONS}, {@code LIRA_FLOW_MAX_INSTRUCTIONS}).</li>
 *   <li>Cross-layer capability envelope coupling ({@code LIRA_NATIVE_ENVELOPE_SEED},
 *       {@code LIRA_NATIVE_ENVELOPE_COUPLE_INDY}, {@code LIRA_NATIVE_ENVELOPE_COUPLE_FLOW})
 *       binding frontend {@code invokedynamic} decryptors and flow opaque predicates to
 *       {@code NativeLoader.capabilityEnvelope()}.</li>
 * </ul>
 * All controls default to disabled so existing {@code .lira} scripts remain 100% backward-compatible.
 */
public final class CoreHardeningConfig {
    public static final String PROP_FLOW_MIN_INSTRUCTIONS = "LIRA_FLOW_MIN_INSTRUCTIONS";
    public static final String PROP_FLOW_MAX_INSTRUCTIONS = "LIRA_FLOW_MAX_INSTRUCTIONS";
    public static final String PROP_NATIVE_ENVELOPE_SEED = "LIRA_NATIVE_ENVELOPE_SEED";
    public static final String PROP_COUPLE_INDY = "LIRA_NATIVE_ENVELOPE_COUPLE_INDY";
    public static final String PROP_COUPLE_FLOW = "LIRA_NATIVE_ENVELOPE_COUPLE_FLOW";

    public static final String NATIVE_LOADER_CLASS = "net/allenpixel/obfuscator/nativeloader/NativeLoader";
    public static final String ENVELOPE_METHOD_NAME = "capabilityEnvelope";
    public static final String ENVELOPE_METHOD_DESC = "()J";

    private final int flowMinInstructions;
    private final int flowMaxInstructions;
    private final Long nativeEnvelopeSeed;
    private final boolean coupleIndyEnvelope;
    private final boolean coupleFlowEnvelope;

    public CoreHardeningConfig(
            int flowMinInstructions,
            int flowMaxInstructions,
            Long nativeEnvelopeSeed,
            boolean coupleIndyEnvelope,
            boolean coupleFlowEnvelope
    ) {
        if (flowMinInstructions < 0) {
            throw new IllegalArgumentException(PROP_FLOW_MIN_INSTRUCTIONS + " must be >= 0: " + flowMinInstructions);
        }
        if (flowMaxInstructions < 0) {
            throw new IllegalArgumentException(PROP_FLOW_MAX_INSTRUCTIONS + " must be >= 0: " + flowMaxInstructions);
        }
        if (flowMaxInstructions > 0 && flowMinInstructions > flowMaxInstructions) {
            throw new IllegalArgumentException(
                    PROP_FLOW_MIN_INSTRUCTIONS + " (" + flowMinInstructions + ") must be <= "
                            + PROP_FLOW_MAX_INSTRUCTIONS + " (" + flowMaxInstructions + ")");
        }
        this.flowMinInstructions = flowMinInstructions;
        this.flowMaxInstructions = flowMaxInstructions;
        this.nativeEnvelopeSeed = nativeEnvelopeSeed;
        this.coupleIndyEnvelope = nativeEnvelopeSeed != null && coupleIndyEnvelope;
        this.coupleFlowEnvelope = nativeEnvelopeSeed != null && coupleFlowEnvelope;
    }

    public static CoreHardeningConfig fromSystemProperties() {
        int min = parseNonNegativeInt(PROP_FLOW_MIN_INSTRUCTIONS, System.getProperty(PROP_FLOW_MIN_INSTRUCTIONS));
        int max = parseNonNegativeInt(PROP_FLOW_MAX_INSTRUCTIONS, System.getProperty(PROP_FLOW_MAX_INSTRUCTIONS));
        String seedRaw = System.getProperty(PROP_NATIVE_ENVELOPE_SEED);
        Long seed = (seedRaw == null || seedRaw.trim().isEmpty()) ? null : parseSeed(seedRaw);
        boolean coupleIndy = parseBooleanDefaultTrue(System.getProperty(PROP_COUPLE_INDY));
        boolean coupleFlow = parseBooleanDefaultTrue(System.getProperty(PROP_COUPLE_FLOW));
        return new CoreHardeningConfig(min, max, seed, coupleIndy, coupleFlow);
    }

    public static long parseSeed(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Envelope seed must not be null");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Envelope seed must not be empty");
        }
        try {
            if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                return Long.parseUnsignedLong(trimmed.substring(2), 16);
            }
            if (trimmed.startsWith("-0x") || trimmed.startsWith("-0X")) {
                return -Long.parseUnsignedLong(trimmed.substring(3), 16);
            }
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid 64-bit envelope seed: '" + raw + "'", ex);
        }
    }

    private static int parseNonNegativeInt(String propName, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return 0;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < 0) {
                throw new IllegalArgumentException(propName + " must be >= 0: " + raw);
            }
            return val;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid integer for " + propName + ": '" + raw + "'", ex);
        }
    }

    private static boolean parseBooleanDefaultTrue(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return true;
        }
        String v = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(v) || "1".equals(v)) {
            return true;
        }
        if ("false".equals(v) || "0".equals(v)) {
            return false;
        }
        throw new IllegalArgumentException("Invalid boolean property value: '" + raw + "'");
    }

    public int flowMinInstructions() {
        return flowMinInstructions;
    }

    public int flowMaxInstructions() {
        return flowMaxInstructions;
    }

    public boolean hasFlowWindow() {
        return flowMinInstructions > 0 || flowMaxInstructions > 0;
    }

    /** Returns true iff a method with {@code instructionCount} JVM instructions falls inside the flow window. */
    public boolean shouldObfuscateFlow(int instructionCount) {
        if (flowMinInstructions > 0 && instructionCount < flowMinInstructions) {
            return false;
        }
        if (flowMaxInstructions > 0 && instructionCount > flowMaxInstructions) {
            return false;
        }
        return true;
    }

    public Long nativeEnvelopeSeed() {
        return nativeEnvelopeSeed;
    }

    public boolean isIndyEnvelopeCoupled() {
        return coupleIndyEnvelope;
    }

    public boolean isFlowEnvelopeCoupled() {
        return coupleFlowEnvelope;
    }

    public long expectedNativeEnvelope() {
        if (nativeEnvelopeSeed == null) {
            throw new IllegalStateException("Native envelope coupling is not enabled");
        }
        return CEmitter.expectedIntegrityTokenForSeed(nativeEnvelopeSeed);
    }

    /**
     * Mixes {@code (NativeLoader.capabilityEnvelope() ^ expectedEnvelope)} into the {@code long}
     * currently on top of the operand stack via XOR. Clean runtime produces delta {@code 0L} (no-op);
     * tampered / agent / offline runtime silently poisons the 64-bit key.
     * Stack effect: {@code [..., J] -> [..., J]} (peak +4 transient slots).
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void appendEnvelopeXorLong(List insns, ConstantPool cp, List pendingCp, long expectedEnvelope) {
        ResolvedMethodRefConstant envRef = cp.getOrAddUnresolvedMethodRef(
                NATIVE_LOADER_CLASS, ENVELOPE_METHOD_NAME, ENVELOPE_METHOD_DESC, pendingCp);
        insns.add(new ConstantRefInstruction(184, envRef));
        insns.add(Instruction.createLongConstantLoad(expectedEnvelope, cp, pendingCp));
        insns.add(SimpleInstruction.forOpcode(131)); // lxor -> env ^ expected (0L if clean)
        insns.add(SimpleInstruction.forOpcode(131)); // lxor -> key ^ delta
    }

    /**
     * Pushes a branchless int/boolean opaque-predicate value coupled to {@code NativeLoader.capabilityEnvelope()}:
     * <ul>
     *   <li>When {@code env == expectedEnvelope}: pushes exact {@code cleanValue}.</li>
     *   <li>When ANY bit of the 64-bit envelope differs: pushes {@code 1} if {@code cleanValue == 0},
     *       or {@code 0} if {@code cleanValue != 0} (100% deterministic predicate inversion).</li>
     * </ul>
     * Zero branches, zero extra locals, zero StackMapTable changes. Peak stack: +4 slots.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void appendEnvelopeSentinelInt(List insns, ConstantPool cp, List pendingCp, long expectedEnvelope, int cleanValue) {
        ResolvedMethodRefConstant envRef = cp.getOrAddUnresolvedMethodRef(
                NATIVE_LOADER_CLASS, ENVELOPE_METHOD_NAME, ENVELOPE_METHOD_DESC, pendingCp);
        insns.add(new ConstantRefInstruction(184, envRef));
        insns.add(Instruction.createLongConstantLoad(expectedEnvelope, cp, pendingCp));
        insns.add(SimpleInstruction.forOpcode(148)); // lcmp: 0 iff equal, -1 or +1 otherwise
        insns.add(SimpleInstruction.forOpcode(4));   // iconst_1
        insns.add(SimpleInstruction.forOpcode(126)); // iand: 0 if clean, 1 if tampered
        if (cleanValue != 0) {
            insns.add(SimpleInstruction.forOpcode(4));   // iconst_1
            insns.add(SimpleInstruction.forOpcode(130)); // ixor: 1 if clean, 0 if tampered
            if (cleanValue != 1) {
                insns.add(Instruction.createIntPush(cleanValue));
                insns.add(SimpleInstruction.forOpcode(104)); // imul: cleanValue if clean, 0 if tampered
            }
        }
    }
}
