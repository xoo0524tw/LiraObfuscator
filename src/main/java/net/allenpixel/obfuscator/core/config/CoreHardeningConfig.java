package net.allenpixel.obfuscator.core.config;

import net.allenpixel.obfuscator.core.classfile.constpool.ConstantPool;
import net.allenpixel.obfuscator.core.classfile.constpool.ResolvedMethodRefConstant;
import net.allenpixel.obfuscator.core.classfile.insn.ConstantRefInstruction;
import net.allenpixel.obfuscator.core.classfile.insn.Instruction;
import net.allenpixel.obfuscator.core.classfile.insn.SimpleInstruction;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;

import java.util.List;
import java.util.Locale;
import java.util.function.Function;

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
        return fromLookup(CoreHardeningConfig::resolvePropOrEnv);
    }

    static CoreHardeningConfig fromLookup(Function<String, String> lookup) {
        int min = parseNonNegativeInt(PROP_FLOW_MIN_INSTRUCTIONS, lookup.apply(PROP_FLOW_MIN_INSTRUCTIONS));
        int max = parseNonNegativeInt(PROP_FLOW_MAX_INSTRUCTIONS, lookup.apply(PROP_FLOW_MAX_INSTRUCTIONS));
        String seedRaw = lookup.apply(PROP_NATIVE_ENVELOPE_SEED);
        Long seed = (seedRaw == null || seedRaw.trim().isEmpty()) ? null : parseSeed(seedRaw);
        boolean coupleIndy = parseBooleanDefaultTrue(lookup.apply(PROP_COUPLE_INDY));
        boolean coupleFlow = parseBooleanDefaultTrue(lookup.apply(PROP_COUPLE_FLOW));
        return new CoreHardeningConfig(min, max, seed, coupleIndy, coupleFlow);
    }

    private static String resolvePropOrEnv(String key) {
        String prop = System.getProperty(key);
        return prop != null ? prop : System.getenv(key);
    }

    public static long parseSeed(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Envelope seed must not be null");
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Envelope seed must not be empty");
        }
        if (trimmed.startsWith("@")) {
            String pathStr = trimmed.substring(1).trim();
            if (pathStr.isEmpty()) {
                throw new IllegalArgumentException("Envelope seed file path must not be empty");
            }
            try {
                trimmed = java.nio.file.Files.readString(java.nio.file.Paths.get(pathStr), java.nio.charset.StandardCharsets.UTF_8).trim();
            } catch (java.io.IOException ex) {
                throw new IllegalArgumentException("Failed to read envelope seed file: '" + pathStr + "'", ex);
            }
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("Envelope seed file is empty: '" + pathStr + "'");
            }
        }
        try {
            if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                String digits = trimmed.substring(2);
                if (digits.isEmpty() || digits.charAt(0) == '+' || digits.charAt(0) == '-') {
                    throw new IllegalArgumentException("Invalid 64-bit envelope seed: '" + raw + "'");
                }
                return Long.parseUnsignedLong(digits, 16);
            }
            if (trimmed.startsWith("-0x") || trimmed.startsWith("-0X")) {
                String digits = trimmed.substring(3);
                if (digits.isEmpty() || digits.charAt(0) == '+' || digits.charAt(0) == '-') {
                    throw new IllegalArgumentException("Invalid 64-bit envelope seed: '" + raw + "'");
                }
                long mag = Long.parseUnsignedLong(digits, 16);
                if (Long.compareUnsigned(mag, 0x8000000000000000L) > 0) {
                    throw new IllegalArgumentException("Negative hex envelope seed out of signed 64-bit range: '" + raw + "'");
                }
                return -mag;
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

    private static final long MIX_M1 = 0xBF58476D1CE4E5B9L;
    private static final long MIX_M2 = 0x94D049BB133111EBL;

    /**
     * Non-invertible Davies-Meyer 64-bit compression {@code P(x) ^ x} over {@code x = envelope ^ salt},
     * where {@code P} is 2-round SplitMix64. Knowing {@code salt} and {@code expectedHash} reveals
     * no algebraic inverse to recover {@code expectedEnvelope} from bytecode.
     */
    static long oneWayEnvelopeHash(long envelope, long salt) {
        long x = envelope ^ salt;
        long z = (x ^ (x >>> 30)) * MIX_M1;
        z = (z ^ (z >>> 27)) * MIX_M2;
        z = z ^ (z >>> 31);
        return z ^ x;
    }

    private static long deriveSiteSalt(long expectedEnvelope, int cpSize, int insnSize, int tag) {
        long seed = ((long) cpSize * 0x9E3779B97F4A7C15L)
                ^ ((long) insnSize * 0x517CC1B727220A95L)
                ^ ((long) tag * 0xD6E8FEB86659FD93L);
        long salt = oneWayEnvelopeHash(expectedEnvelope ^ 0x243F6A8885A308D3L, seed ^ 0x6A09E667F3BCC908L);
        while (salt == expectedEnvelope || salt == 0L || oneWayEnvelopeHash(expectedEnvelope, salt) == expectedEnvelope) {
            seed += 0x9E3779B97F4A7C15L;
            salt = oneWayEnvelopeHash(salt ^ 0xBB67AE8584CAA73BL, seed);
        }
        return salt;
    }

    /**
     * Emits {@code oneWayEnvelopeHash(NativeLoader.capabilityEnvelope(), salt)} onto the operand stack.
     * Zero branches, zero extra locals, zero StackMapTable changes.
     * Stack effect: {@code [...] -> [..., J]} (peak +7 transient slots).
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void appendOneWayEnvelopeHash(List insns, ConstantPool cp, List pendingCp, long salt) {
        ResolvedMethodRefConstant envRef = cp.getOrAddUnresolvedMethodRef(
                NATIVE_LOADER_CLASS, ENVELOPE_METHOD_NAME, ENVELOPE_METHOD_DESC, pendingCp);
        insns.add(new ConstantRefInstruction(184, envRef));                      // [env] (+2)
        insns.add(Instruction.createLongConstantLoad(salt, cp, pendingCp));      // [env, salt] (+4)
        insns.add(SimpleInstruction.forOpcode(131));                             // lxor -> [x] (+2)
        insns.add(SimpleInstruction.forOpcode(92));                              // dup2 -> [x, x] (+4)
        insns.add(SimpleInstruction.forOpcode(92));                              // dup2 -> [x, x, x] (+6)
        insns.add(Instruction.createIntPush(30));                                // [x, x, x, 30] (+7)
        insns.add(SimpleInstruction.forOpcode(125));                             // lushr -> [x, x, x>>>30] (+6)
        insns.add(SimpleInstruction.forOpcode(131));                             // lxor -> [x, t1] (+4)
        insns.add(Instruction.createLongConstantLoad(MIX_M1, cp, pendingCp));    // [x, t1, M1] (+6)
        insns.add(SimpleInstruction.forOpcode(105));                             // lmul -> [x, t2] (+4)
        insns.add(SimpleInstruction.forOpcode(92));                              // dup2 -> [x, t2, t2] (+6)
        insns.add(Instruction.createIntPush(27));                                // [x, t2, t2, 27] (+7)
        insns.add(SimpleInstruction.forOpcode(125));                             // lushr -> [x, t2, t2>>>27] (+6)
        insns.add(SimpleInstruction.forOpcode(131));                             // lxor -> [x, t3] (+4)
        insns.add(Instruction.createLongConstantLoad(MIX_M2, cp, pendingCp));    // [x, t3, M2] (+6)
        insns.add(SimpleInstruction.forOpcode(105));                             // lmul -> [x, t4] (+4)
        insns.add(SimpleInstruction.forOpcode(92));                              // dup2 -> [x, t4, t4] (+6)
        insns.add(Instruction.createIntPush(31));                                // [x, t4, t4, 31] (+7)
        insns.add(SimpleInstruction.forOpcode(125));                             // lushr -> [x, t4, t4>>>31] (+6)
        insns.add(SimpleInstruction.forOpcode(131));                             // lxor -> [x, P(x)] (+4)
        insns.add(SimpleInstruction.forOpcode(131));                             // lxor -> [P(x) ^ x] (+2)
    }

    /**
     * Mixes {@code (oneWayEnvelopeHash(NativeLoader.capabilityEnvelope(), salt) ^ expectedHash)} into the
     * {@code long} currently on top of the operand stack via XOR. Clean runtime produces delta {@code 0L} (no-op);
     * tampered / agent / offline runtime silently poisons the 64-bit key. Never emits plaintext {@code expectedEnvelope}.
     * Stack effect: {@code [..., J] -> [..., J]} (peak +7 transient slots).
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void appendEnvelopeXorLong(List insns, ConstantPool cp, List pendingCp, long expectedEnvelope) {
        int cpCount = cp.rawEntries.size() + (pendingCp != null ? pendingCp.size() : 0);
        long salt = deriveSiteSalt(expectedEnvelope, cpCount, insns.size(), 0x494E4459);
        long expectedHash = oneWayEnvelopeHash(expectedEnvelope, salt);
        appendOneWayEnvelopeHash(insns, cp, pendingCp, salt);
        insns.add(Instruction.createLongConstantLoad(expectedHash, cp, pendingCp));
        insns.add(SimpleInstruction.forOpcode(131)); // lxor -> hash(env) ^ hash(expected) (0L if clean)
        insns.add(SimpleInstruction.forOpcode(131)); // lxor -> key ^ delta
    }

    /**
     * Pushes a branchless int/boolean opaque-predicate value coupled to {@code NativeLoader.capabilityEnvelope()}
     * via a non-invertible Davies-Meyer hash (never emits plaintext {@code expectedEnvelope}):
     * <ul>
     *   <li>When {@code env == expectedEnvelope}: pushes exact {@code cleanValue}.</li>
     *   <li>When ANY bit of the 64-bit envelope differs: pushes {@code 1} if {@code cleanValue == 0},
     *       or {@code 0} if {@code cleanValue != 0} (100% deterministic predicate inversion).</li>
     * </ul>
     * Zero branches, zero extra locals, zero StackMapTable changes. Peak stack: +7 slots.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void appendEnvelopeSentinelInt(List insns, ConstantPool cp, List pendingCp, long expectedEnvelope, int cleanValue) {
        int cpCount = cp.rawEntries.size() + (pendingCp != null ? pendingCp.size() : 0);
        long salt = deriveSiteSalt(expectedEnvelope, cpCount, insns.size(), cleanValue ^ 0x464C4F57);
        long expectedHash = oneWayEnvelopeHash(expectedEnvelope, salt);
        appendOneWayEnvelopeHash(insns, cp, pendingCp, salt);
        insns.add(Instruction.createLongConstantLoad(expectedHash, cp, pendingCp));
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
