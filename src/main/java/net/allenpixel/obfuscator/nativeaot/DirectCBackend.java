package net.allenpixel.obfuscator.nativeaot;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.serialize.Conversion;
import net.allenpixel.obfuscator.nativetool.serialize.Descriptor;
import net.allenpixel.obfuscator.nativetool.serialize.Serializer;
import net.allenpixel.protectir.backend.CompiledMethod;
import net.allenpixel.protectir.backend.IrBackend;
import net.allenpixel.protectir.backend.VerifiedIr;
import net.allenpixel.protectir.model.*;

import java.util.*;

/**
 * Tier 1 Direct Native C11 backend (05-Native-AOT-and-Regions.md & 10-Roadmap S3).
 *
 * Lowers verified SSA IR directly into C11 native functions with:
 * - Zero interpreter dispatch loop and zero per-call heap allocations
 * - Two's-complement unsigned wrapping arithmetic (zero C signed-overflow UB)
 * - Exact JVM float/double bitcast, NaN comparison, and div/rem semantics
 * - Parallel-copy PHI lowering (cycle-safe)
 * - Ordered passive-resolution polymorphic exception dispatch
 * - Per-build lightweight MBA constant encoding & shuffled block layout
 * - Zero plaintext class/method/field/string literals (all resolved via AEAD-encrypted Conversion StrTab)
 * - Bounded local-reference sweeping for looping reference-allocating methods
 */
public final class DirectCBackend implements IrBackend {
    public static final int SCHEMA_VERSION = 1;

    private final Conversion conv;
    private final int defIdx;
    private final long diversificationSeed;

    public DirectCBackend(Conversion conv, int defIdx, long diversificationSeed) {
        this.conv = Objects.requireNonNull(conv, "conv");
        this.defIdx = defIdx;
        this.diversificationSeed = diversificationSeed;
    }

    @Override
    public String backendId() {
        return "direct-native";
    }

    @Override
    public Analysis analyze(IrMethod ir, PolicyMetadata policy) {
        if (ir.blocks.isEmpty()) return Analysis.reject("EMPTY_IR", "IR has no blocks");
        if (policy != null && !policy.allowedBackends.contains("direct-native")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "direct-native disallowed by policy");
        }
        for (Value p : ir.params) {
            if (p != null && p.policy != null && !p.policy.allowedBackends.contains("direct-native")) {
                return Analysis.reject("POLICY_BACKEND_MISMATCH", "parameter v" + p.id + " disallows direct-native");
            }
        }
        for (BasicBlock b : ir.blocks) {
            if (b.exceptionValue != null && b.exceptionValue.policy != null
                    && !b.exceptionValue.policy.allowedBackends.contains("direct-native")) {
                return Analysis.reject("POLICY_BACKEND_MISMATCH", "handler exception v" + b.exceptionValue.id + " disallows direct-native");
            }
            for (Instruction phi : b.phis) {
                Analysis r = checkInsnPolicy(phi);
                if (r != null) return r;
            }
            for (Instruction insn : b.instructions) {
                Analysis r = checkInsnPolicy(insn);
                if (r != null) return r;
            }
            if (b.terminator != null) {
                Analysis r = checkInsnPolicy(b.terminator);
                if (r != null) return r;
            }
        }
        return Analysis.ok();
    }

    private static Analysis checkInsnPolicy(Instruction insn) {
        if (insn.policy != null && !insn.policy.allowedBackends.contains("direct-native")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "instruction " + insn.op + " disallows direct-native");
        }
        if (insn.result != null && insn.result.policy != null
                && !insn.result.policy.allowedBackends.contains("direct-native")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "result of " + insn.op + " disallows direct-native");
        }
        return null;
    }

    @Override
    public CompiledMethod lower(VerifiedIr verified) {
        IrMethod ir = verified.method;
        Analysis analysis = analyze(ir, null);
        if (!analysis.supported) {
            throw new CapabilityRejected("lowering", backendId(), ir.identity.toString(),
                    analysis.reasonCode, analysis.detail);
        }
        int callerStrIdx = conv.str.add(Cp.stringToModifiedUtf8(ir.identity.owner));
        String desc = ir.identity.descriptor;
        int retKind = Descriptor.sortOf(desc, 1);
        int[] paramKinds = Descriptor.paramKinds(desc);

        // Determine if this method performs JNI/object operations or contains loops with ref allocation.
        boolean needsJniFrame = false;
        boolean hasRefAlloc = false;
        boolean hasLoop = false;
        List<Value> allValues = collectAllValues(ir);
        List<Value> refValues = new ArrayList<>();
        for (Value v : allValues) {
            if (v.type == IrType.REF) refValues.add(v);
        }
        for (BasicBlock b : ir.blocks) {
            for (int succ : b.normalSuccessors) if (succ <= b.id) hasLoop = true;
            for (int succ : b.exceptionalSuccessors) if (succ <= b.id) hasLoop = true;
            if (!b.exceptionalSuccessors.isEmpty()) { needsJniFrame = true; hasRefAlloc = true; }
            for (Instruction insn : b.instructions) {
                if (usesJni(insn.op)) needsJniFrame = true;
                if (allocatesLocalRef(insn)) hasRefAlloc = true;
            }
            if (b.terminator.op == IrOp.THROW || b.terminator.op == IrOp.IF_ACMP) needsJniFrame = true;
        }
        boolean useSweep = needsJniFrame && hasRefAlloc && hasLoop && !refValues.isEmpty();

        // Deterministic per-method RNG for MBA constants and block layout diversification.
        Random rng = new Random(diversificationSeed ^ (defIdx * 0x9E3779B97F4A7C15L) ^ ir.irHash.hashCode());

        StringBuilder sb = new StringBuilder(4096);
        sb.append("static ").append(retCType(retKind)).append(" JNICALL fnj_fn_").append(defIdx)
          .append("(JNIEnv* env, ").append(ir.isStatic ? "jclass" : "jobject").append(" th");
        for (int k = 0; k < paramKinds.length; k++) {
            sb.append(", ").append(Descriptor.cParamType(paramKinds[k])).append(" a").append(k);
        }
        sb.append(") {\n");
        sb.append("    (void)env; (void)th;\n");

        // Declare typed SSA locals.
        for (Value v : allValues) {
            sb.append("    ").append(cTypeOf(v.type)).append(" v").append(v.id)
              .append(" = ").append(zeroOf(v.type)).append(";\n");
        }
        // Lightweight MBA runtime zero (loaded once per invocation from L1-cached atomic).
        boolean usesMba = hasNonTrivialIntConst(ir);
        if (usesMba) {
            sb.append("    const uint32_t fnj_mz = fnj_aot_mba_zero();\n");
        }

        // Bind incoming JNI parameters with exact sub-int narrowing/sign-extension.
        int pIdx = 0;
        if (!ir.isStatic) {
            sb.append("    v").append(ir.params.get(pIdx++).id).append(" = th;\n");
        }
        for (int k = 0; k < paramKinds.length; k++) {
            Value pv = ir.params.get(pIdx++);
            sb.append("    v").append(pv.id).append(" = ").append(paramConvert("a" + k, paramKinds[k])).append(";\n");
        }

        // Optional local frame, TLS context suspension (prevents child-frame refs leaking into parent legacy ctx),
        // and dynamic ref-sweep tracker (0 overhead for pure compute methods).
        if (needsJniFrame) {
            sb.append("    if (fnj_aot_push_frame(env, 512) != 0) ").append(rawZeroReturn(retKind)).append("\n");
            sb.append("    void* fnj_prev_ctx_ = fnj_ctx_suspend();\n");
        }
        if (useSweep) {
            sb.append("    fnj_ref_tracker fnj_trk_; fnj_trk_init(&fnj_trk_);\n");
            sb.append("    jobject* fnj_live_refs[").append(refValues.size()).append("] = {");
            for (int i = 0; i < refValues.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append("&v").append(refValues.get(i).id);
            }
            sb.append("};\n");
        }

        // Shuffle non-entry block physical layout to disrupt linear CFG decompilation.
        List<Integer> blockOrder = new ArrayList<>(ir.blocks.size());
        blockOrder.add(0);
        if (ir.blocks.size() > 1) {
            List<Integer> rest = new ArrayList<>(ir.blocks.size() - 1);
            for (int i = 1; i < ir.blocks.size(); i++) rest.add(i);
            Collections.shuffle(rest, rng);
            blockOrder.addAll(rest);
        }

        int totalInsns = 0;
        for (int bid : blockOrder) {
            BasicBlock b = ir.blocks.get(bid);
            sb.append("L_b").append(b.id).append(":;\n");
            for (Instruction insn : b.instructions) {
                totalInsns++;
                emitInstruction(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep, rng);
            }
            totalInsns++;
            emitTerminator(sb, ir, b, b.terminator, callerStrIdx, retKind, needsJniFrame, useSweep);
        }

        if (needsJniFrame) {
            sb.append("L_exc_ret:;\n");
            sb.append("    fnj_aot_pop_frame(env, NULL);\n");
            sb.append("    fnj_ctx_restore(fnj_prev_ctx_);\n");
            if (useSweep) sb.append("    fnj_trk_free(&fnj_trk_);\n");
            sb.append("    ").append(rawZeroReturn(retKind)).append("\n");
        }
        sb.append("}\n");

        return new CompiledMethod(ir.identity, backendId(), SCHEMA_VERSION, ir.irHash,
                sb.toString(), ir.blocks.size(), totalInsns);
    }

    private void emitInstruction(StringBuilder sb, IrMethod ir, BasicBlock b, Instruction insn,
                                 int callerStrIdx, int retKind, boolean needsJniFrame, boolean useSweep, Random rng) {
        Value r = insn.result;
        List<Value> ops = insn.operands;
        String dst = r != null ? ("v" + r.id) : null;
        switch (insn.op) {
            case CONST_I32: {
                sb.append("    ").append(dst).append(" = ").append(encodeIntConst(insn.intArg, rng)).append(";\n");
                break;
            }
            case CONST_I64: {
                sb.append("    ").append(dst).append(" = ").append(encodeLongConst(insn.longArg, rng)).append(";\n");
                break;
            }
            case CONST_F32:
                sb.append("    ").append(dst).append(" = fnj_bits_to_f32(")
                  .append(Integer.toUnsignedString(insn.intArg)).append("u);\n");
                break;
            case CONST_F64:
                sb.append("    ").append(dst).append(" = fnj_bits_to_f64(")
                  .append(Long.toUnsignedString(insn.longArg)).append("ULL);\n");
                break;
            case CONST_NULL:
                sb.append("    ").append(dst).append(" = NULL;\n");
                break;
            case CONST_STRING: {
                int sIdx = conv.str.add(insn.rawUtf8Copy());
                sb.append("    ").append(dst).append(" = (jobject)fnj_aot_str(env, ").append(sIdx).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            }
            case CONST_CLASS: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    ").append(dst).append(" = fnj_aot_cls(env, ").append(sIdx).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                emitOwnRef(sb, dst, useSweep);
                break;
            }
            case COPY:
                sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(";\n");
                break;

            // 32-bit wrapping arithmetic (C11 UB-free)
            case IADD: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" + (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case ISUB: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" - (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case IMUL: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" * (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case INEG: sb.append("    ").append(dst).append(" = (jint)(0u - (uint32_t)v").append(ops.get(0).id).append(");\n"); break;
            case ISHL: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" << ((uint32_t)v").append(ops.get(1).id).append(" & 31u));\n"); break;
            case IUSHR: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" >> ((uint32_t)v").append(ops.get(1).id).append(" & 31u));\n"); break;
            case ISHR: sb.append("    ").append(dst).append(" = fnj_aot_ishr(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n"); break;
            case IAND: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" & (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case IOR:  sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" | (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case IXOR: sb.append("    ").append(dst).append(" = (jint)((uint32_t)v").append(ops.get(0).id).append(" ^ (uint32_t)v").append(ops.get(1).id).append(");\n"); break;
            case IDIV:
                sb.append("    if (v").append(ops.get(1).id).append(" == 0) { fnj_aot_throw_arith(env); ");
                emitThrowJump(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                sb.append(" }\n    ").append(dst).append(" = fnj_aot_idiv(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n");
                break;
            case IREM:
                sb.append("    if (v").append(ops.get(1).id).append(" == 0) { fnj_aot_throw_arith(env); ");
                emitThrowJump(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                sb.append(" }\n    ").append(dst).append(" = fnj_aot_irem(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n");
                break;

            // 64-bit wrapping arithmetic
            case LADD: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" + (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LSUB: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" - (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LMUL: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" * (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LNEG: sb.append("    ").append(dst).append(" = (jlong)(0ULL - (uint64_t)v").append(ops.get(0).id).append(");\n"); break;
            case LSHL: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" << ((uint32_t)v").append(ops.get(1).id).append(" & 63u));\n"); break;
            case LUSHR: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" >> ((uint32_t)v").append(ops.get(1).id).append(" & 63u));\n"); break;
            case LSHR: sb.append("    ").append(dst).append(" = fnj_aot_lshr(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n"); break;
            case LAND: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" & (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LOR:  sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" | (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LXOR: sb.append("    ").append(dst).append(" = (jlong)((uint64_t)v").append(ops.get(0).id).append(" ^ (uint64_t)v").append(ops.get(1).id).append(");\n"); break;
            case LDIV:
                sb.append("    if (v").append(ops.get(1).id).append(" == 0) { fnj_aot_throw_arith(env); ");
                emitThrowJump(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                sb.append(" }\n    ").append(dst).append(" = fnj_aot_ldiv(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n");
                break;
            case LREM:
                sb.append("    if (v").append(ops.get(1).id).append(" == 0) { fnj_aot_throw_arith(env); ");
                emitThrowJump(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                sb.append(" }\n    ").append(dst).append(" = fnj_aot_lrem(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n");
                break;

            // Floating point
            case FADD: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" + v").append(ops.get(1).id).append(";\n"); break;
            case FSUB: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" - v").append(ops.get(1).id).append(";\n"); break;
            case FMUL: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" * v").append(ops.get(1).id).append(";\n"); break;
            case FDIV: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" / v").append(ops.get(1).id).append(";\n"); break;
            case FREM: sb.append("    ").append(dst).append(" = fnj_aot_frem(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n"); break;
            case FNEG: sb.append("    ").append(dst).append(" = -v").append(ops.get(0).id).append(";\n"); break;
            case DADD: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" + v").append(ops.get(1).id).append(";\n"); break;
            case DSUB: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" - v").append(ops.get(1).id).append(";\n"); break;
            case DMUL: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" * v").append(ops.get(1).id).append(";\n"); break;
            case DDIV: sb.append("    ").append(dst).append(" = v").append(ops.get(0).id).append(" / v").append(ops.get(1).id).append(";\n"); break;
            case DREM: sb.append("    ").append(dst).append(" = fnj_aot_drem(v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n"); break;
            case DNEG: sb.append("    ").append(dst).append(" = -v").append(ops.get(0).id).append(";\n"); break;

            // Conversions & comparisons
            case I2L: sb.append("    ").append(dst).append(" = (jlong)v").append(ops.get(0).id).append(";\n"); break;
            case I2F: sb.append("    ").append(dst).append(" = (jfloat)v").append(ops.get(0).id).append(";\n"); break;
            case I2D: sb.append("    ").append(dst).append(" = (jdouble)v").append(ops.get(0).id).append(";\n"); break;
            case L2I: sb.append("    ").append(dst).append(" = (jint)v").append(ops.get(0).id).append(";\n"); break;
            case L2F: sb.append("    ").append(dst).append(" = (jfloat)v").append(ops.get(0).id).append(";\n"); break;
            case L2D: sb.append("    ").append(dst).append(" = (jdouble)v").append(ops.get(0).id).append(";\n"); break;
            case F2I: sb.append("    ").append(dst).append(" = fnj_aot_f2i(v").append(ops.get(0).id).append(");\n"); break;
            case F2L: sb.append("    ").append(dst).append(" = fnj_aot_f2l(v").append(ops.get(0).id).append(");\n"); break;
            case F2D: sb.append("    ").append(dst).append(" = (jdouble)v").append(ops.get(0).id).append(";\n"); break;
            case D2I: sb.append("    ").append(dst).append(" = fnj_aot_d2i(v").append(ops.get(0).id).append(");\n"); break;
            case D2L: sb.append("    ").append(dst).append(" = fnj_aot_d2l(v").append(ops.get(0).id).append(");\n"); break;
            case D2F: sb.append("    ").append(dst).append(" = (jfloat)v").append(ops.get(0).id).append(";\n"); break;
            case I2B: sb.append("    ").append(dst).append(" = (jint)(jbyte)v").append(ops.get(0).id).append(";\n"); break;
            case I2C: sb.append("    ").append(dst).append(" = (jint)(jchar)v").append(ops.get(0).id).append(";\n"); break;
            case I2S: sb.append("    ").append(dst).append(" = (jint)(jshort)v").append(ops.get(0).id).append(";\n"); break;
            case LCMP:
                sb.append("    ").append(dst).append(" = (v").append(ops.get(0).id).append(" > v").append(ops.get(1).id)
                  .append(") ? 1 : ((v").append(ops.get(0).id).append(" < v").append(ops.get(1).id).append(") ? -1 : 0);\n");
                break;
            case FCMPL: case DCMPL:
                sb.append("    ").append(dst).append(" = (v").append(ops.get(0).id).append(" > v").append(ops.get(1).id)
                  .append(") ? 1 : ((v").append(ops.get(0).id).append(" == v").append(ops.get(1).id).append(") ? 0 : -1);\n");
                break;
            case FCMPG: case DCMPG:
                sb.append("    ").append(dst).append(" = (v").append(ops.get(0).id).append(" < v").append(ops.get(1).id)
                  .append(") ? -1 : ((v").append(ops.get(0).id).append(" == v").append(ops.get(1).id).append(") ? 0 : 1);\n");
                break;

            // Arrays
            case ARRAY_LENGTH:
                sb.append("    ").append(dst).append(" = fnj_aot_arrlen(env, v").append(ops.get(0).id).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            case NEW_PRIM_ARRAY:
                sb.append("    ").append(dst).append(" = fnj_aot_new_prim_arr(env, ").append(insn.intArg)
                  .append(", v").append(ops.get(0).id).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                emitOwnRef(sb, dst, useSweep);
                break;
            case NEW_REF_ARRAY: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    ").append(dst).append(" = fnj_aot_new_ref_arr(env, ").append(sIdx)
                  .append(", v").append(ops.get(0).id).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                emitOwnRef(sb, dst, useSweep);
                break;
            }
            case MULTI_NEW_ARRAY: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    { jint md_[").append(ops.size()).append("] = {");
                for (int i = 0; i < ops.size(); i++) sb.append(i > 0 ? "," : "").append("v").append(ops.get(i).id);
                sb.append("}; ").append(dst).append(" = fnj_aot_multi_new_arr(env, ").append(sIdx)
                  .append(", ").append(ops.size()).append(", md_); }\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                emitOwnRef(sb, dst, useSweep);
                break;
            }
            case BALOAD: case CALOAD: case SALOAD: case IALOAD: case LALOAD: case FALOAD: case DALOAD: case AALOAD: {
                String fn = "fnj_aot_" + insn.op.name().toLowerCase(Locale.ROOT);
                sb.append("    ").append(dst).append(" = ").append(fn).append("(env, v")
                  .append(ops.get(0).id).append(", v").append(ops.get(1).id).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                if (insn.op == IrOp.AALOAD) emitOwnRef(sb, dst, useSweep);
                break;
            }
            case BASTORE: case CASTORE: case SASTORE: case IASTORE: case LASTORE: case FASTORE: case DASTORE: case AASTORE: {
                String fn = "fnj_aot_" + insn.op.name().toLowerCase(Locale.ROOT);
                sb.append("    ").append(fn).append("(env, v").append(ops.get(0).id)
                  .append(", v").append(ops.get(1).id).append(", v").append(ops.get(2).id).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            }

            // Objects & type checks
            case NEW_OBJECT: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    ").append(dst).append(" = fnj_aot_new_obj(env, ").append(sIdx)
                  .append(", ").append(callerStrIdx).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                emitOwnRef(sb, dst, useSweep);
                break;
            }
            case CHECKCAST: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    ").append(dst).append(" = fnj_aot_checkcast(env, v").append(ops.get(0).id)
                  .append(", ").append(sIdx).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            }
            case INSTANCEOF: {
                int sIdx = conv.str.add(Cp.stringToModifiedUtf8(insn.owner));
                sb.append("    ").append(dst).append(" = fnj_aot_instanceof(env, v").append(ops.get(0).id)
                  .append(", ").append(sIdx).append(");\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            }

            // Fields (shared deduplicated Conversion.fields & encrypted StrTab)
            case GETSTATIC: case GETFIELD: {
                int fslot = registerField(insn.owner, insn.name, insn.desc);
                int isSt = insn.op == IrOp.GETSTATIC ? 1 : 0;
                String objExpr = isSt == 1 ? "NULL" : ("v" + ops.get(0).id);
                sb.append("    { fnj_slot fr_ = fnj_aot_getfield(env, ").append(fslot).append(", ")
                  .append(objExpr).append(", ").append(isSt).append("); ")
                  .append(dst).append(" = fr_").append(slotMemberOf(r.type)).append("; }\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                if (r.type == IrType.REF) emitOwnRef(sb, dst, useSweep);
                break;
            }
            case PUTSTATIC: case PUTFIELD: {
                int fslot = registerField(insn.owner, insn.name, insn.desc);
                int isSt = insn.op == IrOp.PUTSTATIC ? 1 : 0;
                String objExpr = isSt == 1 ? "NULL" : ("v" + ops.get(0).id);
                Value val = isSt == 1 ? ops.get(0) : ops.get(1);
                sb.append("    { fnj_slot fv_; fv_.j = 0; fv_").append(slotMemberOf(val.type))
                  .append(" = v").append(val.id).append("; fnj_aot_putfield(env, ").append(fslot)
                  .append(", ").append(objExpr).append(", fv_, ").append(isSt).append("); }\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                break;
            }

            // Invocations (shared deduplicated Conversion.methods & encrypted StrTab)
            case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE: {
                int mslot = registerMethod(insn.owner, insn.name, insn.desc, insn.isInterface ? 1 : 0);
                int mode = insn.op == IrOp.INVOKE_STATIC ? 2 : (insn.op == IrOp.INVOKE_SPECIAL ? 1 : 0);
                int[] pks = Descriptor.paramKinds(insn.desc);
                int argOffset = mode == 2 ? 0 : 1;
                sb.append("    {\n");
                if (pks.length > 0) {
                    sb.append("        jvalue ca_[").append(pks.length).append("];\n");
                    for (int k = 0; k < pks.length; k++) {
                        Value av = ops.get(argOffset + k);
                        sb.append("        ca_[").append(k).append("]").append(jvalueAssign(pks[k], "v" + av.id)).append(";\n");
                    }
                }
                String selfExpr = mode == 2 ? "NULL" : ("v" + ops.get(0).id);
                String argsExpr = pks.length > 0 ? "ca_" : "NULL";
                sb.append("        fnj_slot cr_ = fnj_aot_call(env, ").append(mslot).append(", ")
                  .append(selfExpr).append(", ").append(mode).append(", ").append(argsExpr).append(");\n");
                if (r != null) {
                    sb.append("        ").append(dst).append(" = cr_").append(slotMemberOf(r.type)).append(";\n");
                }
                sb.append("    }\n");
                emitExcCheck(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
                if (r != null && r.type == IrType.REF) emitOwnRef(sb, dst, useSweep);
                break;
            }
            default:
                throw new IllegalStateException("Unsupported IR instruction in DirectCBackend: " + insn.op);
        }
    }

    private void emitTerminator(StringBuilder sb, IrMethod ir, BasicBlock b, Instruction term,
                                int callerStrIdx, int retKind, boolean needsJniFrame, boolean useSweep) {
        List<Value> ops = term.operands;
        switch (term.op) {
            case GOTO:
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "    ");
                break;
            case IF_ZERO:
                sb.append("    if (v").append(ops.get(0).id).append(" ").append(condOp(term.cond)).append(" 0) {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "        ");
                sb.append("    } else {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(1), "        ");
                sb.append("    }\n");
                break;
            case IF_ICMP:
                sb.append("    if (v").append(ops.get(0).id).append(" ").append(condOp(term.cond))
                  .append(" v").append(ops.get(1).id).append(") {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "        ");
                sb.append("    } else {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(1), "        ");
                sb.append("    }\n");
                break;
            case IF_ACMP:
                sb.append("    if (").append(term.cond == Instruction.Cond.NE ? "!" : "")
                  .append("fnj_aot_is_same_obj(env, v").append(ops.get(0).id).append(", v").append(ops.get(1).id).append(")) {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "        ");
                sb.append("    } else {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(1), "        ");
                sb.append("    }\n");
                break;
            case IF_NULL:
                sb.append("    if (v").append(ops.get(0).id).append(" == NULL) {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "        ");
                sb.append("    } else {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(1), "        ");
                sb.append("    }\n");
                break;
            case IF_NONNULL:
                sb.append("    if (v").append(ops.get(0).id).append(" != NULL) {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "        ");
                sb.append("    } else {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(1), "        ");
                sb.append("    }\n");
                break;
            case SWITCH:
                sb.append("    switch (v").append(ops.get(0).id).append(") {\n");
                for (int i = 0; i < term.switchKeyCount(); i++) {
                    sb.append("        case ").append(intLiteral(term.switchKeyAt(i))).append(": {\n");
                    emitJumpTo(sb, ir, b.id, term.targetAt(i + 1), "            ");
                    sb.append("        }\n");
                }
                sb.append("        default: {\n");
                emitJumpTo(sb, ir, b.id, term.targetAt(0), "            ");
                sb.append("        }\n");
                sb.append("    }\n");
                break;
            case RETURN_VOID:
                if (needsJniFrame) {
                    sb.append("    fnj_aot_pop_frame(env, NULL);\n");
                    sb.append("    fnj_ctx_restore(fnj_prev_ctx_);\n");
                    if (useSweep) sb.append("    fnj_trk_free(&fnj_trk_);\n");
                }
                sb.append("    return;\n");
                break;
            case RETURN_VAL: {
                String expr = returnConvert("v" + ops.get(0).id, retKind);
                if (needsJniFrame) {
                    if (retKind == 9) {
                        sb.append("    { jobject rv_ = fnj_aot_pop_frame(env, ").append(expr)
                          .append("); fnj_ctx_restore(fnj_prev_ctx_);");
                        if (useSweep) sb.append(" fnj_trk_free(&fnj_trk_);");
                        sb.append(" return rv_; }\n");
                    } else {
                        sb.append("    { ").append(retCType(retKind)).append(" rv_ = ").append(expr)
                          .append("; fnj_aot_pop_frame(env, NULL); fnj_ctx_restore(fnj_prev_ctx_);");
                        if (useSweep) sb.append(" fnj_trk_free(&fnj_trk_);");
                        sb.append(" return rv_; }\n");
                    }
                } else {
                    sb.append("    return ").append(expr).append(";\n");
                }
                break;
            }
            case THROW:
                sb.append("    fnj_aot_throw_obj(env, v").append(ops.get(0).id).append(");\n");
                sb.append("    ");
                emitThrowJump(sb, ir, b, term, callerStrIdx, retKind, needsJniFrame, useSweep);
                sb.append("\n");
                break;
            default:
                throw new IllegalStateException("Unsupported terminator: " + term.op);
        }
    }

    private void emitExcCheck(StringBuilder sb, IrMethod ir, BasicBlock b, Instruction insn,
                              int callerStrIdx, int retKind, boolean needsJniFrame, boolean useSweep) {
        sb.append("    if (fnj_aot_exc_check(env)) { ");
        emitThrowJump(sb, ir, b, insn, callerStrIdx, retKind, needsJniFrame, useSweep);
        sb.append(" }\n");
    }

    private void emitThrowJump(StringBuilder sb, IrMethod ir, BasicBlock b, Instruction insn,
                               int callerStrIdx, int retKind, boolean needsJniFrame, boolean useSweep) {
        ExceptionSite site = insn.exceptionSite;
        if (site == null || !site.hasHandlers()) {
            if (needsJniFrame) sb.append("goto L_exc_ret;");
            else sb.append(rawZeroReturn(retKind));
            return;
        }
        sb.append("{\n        jobject ex_ = fnj_aot_exc_take(env);\n");
        if (useSweep) {
            sb.append("        if (ex_ && fnj_trk_own_slots(env, &fnj_trk_, ex_, fnj_live_refs, (jint)(sizeof(fnj_live_refs)/sizeof(fnj_live_refs[0]))) != 0) goto L_exc_ret;\n");
        }
        for (ExceptionSite.HandlerEdge he : site.handlers) {
            int catchIdx = he.catchType == null ? -1 : conv.str.add(Cp.stringToModifiedUtf8(he.catchType));
            BasicBlock hb = ir.blocks.get(he.handlerBlockId);
            sb.append("        { jint cm_ = fnj_aot_catch_match(env, ex_, ").append(catchIdx)
              .append(", ").append(callerStrIdx).append(");\n");
            sb.append("          if (cm_ < 0) goto L_exc_ret;\n");
            sb.append("          if (cm_ > 0) {\n");
            emitPhiCopies(sb, ir, b.id, hb.id, "              ");
            sb.append("              v").append(hb.exceptionValue.id).append(" = ex_;\n");
            sb.append("              goto L_b").append(hb.id).append(";\n");
            sb.append("          } }\n");
        }
        sb.append("        fnj_aot_rethrow(env, ex_); goto L_exc_ret;\n    }");
    }

    private void emitJumpTo(StringBuilder sb, IrMethod ir, int fromBlockId, int toBlockId, String indent) {
        emitPhiCopies(sb, ir, fromBlockId, toBlockId, indent);
        sb.append(indent).append("goto L_b").append(toBlockId).append(";\n");
    }

    /** Cycle-safe parallel copy for all PHI nodes in toBlock along incoming edge fromBlock -> toBlock. */
    private void emitPhiCopies(StringBuilder sb, IrMethod ir, int fromBlockId, int toBlockId, String indent) {
        BasicBlock target = ir.blocks.get(toBlockId);
        if (target.phis.isEmpty()) return;
        List<Value> dsts = new ArrayList<>();
        List<Value> srcs = new ArrayList<>();
        for (Instruction phi : target.phis) {
            for (int k = 0; k < phi.phiPredCount(); k++) {
                if (phi.phiPredAt(k) == fromBlockId) {
                    Value src = phi.operands.get(k);
                    if (src.id != phi.result.id) {
                        dsts.add(phi.result);
                        srcs.add(src);
                    }
                    break;
                }
            }
        }
        if (dsts.isEmpty()) return;
        if (dsts.size() == 1) {
            sb.append(indent).append("v").append(dsts.get(0).id).append(" = v").append(srcs.get(0).id).append(";\n");
            return;
        }
        sb.append(indent).append("{\n");
        for (int i = 0; i < srcs.size(); i++) {
            sb.append(indent).append("    ").append(cTypeOf(srcs.get(i).type)).append(" pt_").append(i)
              .append(" = v").append(srcs.get(i).id).append(";\n");
        }
        for (int i = 0; i < dsts.size(); i++) {
            sb.append(indent).append("    v").append(dsts.get(i).id).append(" = pt_").append(i).append(";\n");
        }
        sb.append(indent).append("}\n");
    }

    private void emitOwnRef(StringBuilder sb, String varExpr, boolean useSweep) {
        if (!useSweep) return;
        sb.append("    if (").append(varExpr)
          .append(" && fnj_trk_own_slots(env, &fnj_trk_, ").append(varExpr)
          .append(", fnj_live_refs, (jint)(sizeof(fnj_live_refs)/sizeof(fnj_live_refs[0]))) != 0) goto L_exc_ret;\n");
    }

    /** Lightweight per-site MBA encoding for non-trivial 32-bit constants.
     *  Sandwiches opaque runtime zero {@code fnj_mz} between non-associative operations
     *  ({@code +}/{@code ^} or {@code ^}/{@code -}) so -O2/-O3/-Os cannot constant-fold enc & k1 back to val. */
    private String encodeIntConst(int val, Random rng) {
        if (val >= -1 && val <= 1) return Integer.toString(val);
        int k1 = rng.nextInt() | 1;
        int k2 = rng.nextInt() | 1;
        switch (rng.nextInt(3)) {
            case 0: {
                int enc = val ^ k1;
                return "(jint)(((uint32_t)" + Integer.toUnsignedString(enc) + "u + (fnj_mz & "
                        + Integer.toUnsignedString(k2) + "u)) ^ (uint32_t)" + Integer.toUnsignedString(k1) + "u)";
            }
            case 1: {
                int enc = val + k1;
                return "(jint)(((uint32_t)" + Integer.toUnsignedString(enc) + "u ^ (fnj_mz & "
                        + Integer.toUnsignedString(k2) + "u)) - (uint32_t)" + Integer.toUnsignedString(k1) + "u)";
            }
            default: {
                int k3 = rng.nextInt() | 1;
                int enc = (val ^ k1) + k2;
                return "(jint)((((uint32_t)" + Integer.toUnsignedString(enc) + "u ^ (fnj_mz & "
                        + Integer.toUnsignedString(k3) + "u)) - (uint32_t)" + Integer.toUnsignedString(k2)
                        + "u) ^ (uint32_t)" + Integer.toUnsignedString(k1) + "u)";
            }
        }
    }

    private String encodeLongConst(long val, Random rng) {
        if (val >= -1L && val <= 1L) return val + "LL";
        long k1 = rng.nextLong() | 0x0000000100000001L;
        long k2 = rng.nextLong() | 0x0000000100000001L;
        long enc = val ^ k1;
        return "(jlong)(((uint64_t)" + Long.toUnsignedString(enc)
                + "ULL + ((((uint64_t)fnj_mz << 32) | (uint64_t)fnj_mz) & "
                + Long.toUnsignedString(k2) + "ULL)) ^ (uint64_t)" + Long.toUnsignedString(k1) + "ULL)";
    }

    private static boolean hasNonTrivialIntConst(IrMethod ir) {
        for (BasicBlock b : ir.blocks) {
            for (Instruction insn : b.instructions) {
                if (insn.op == IrOp.CONST_I32 && (insn.intArg < -1 || insn.intArg > 1)) return true;
                if (insn.op == IrOp.CONST_I64 && (insn.longArg < -1L || insn.longArg > 1L)) return true;
            }
        }
        return false;
    }

    private int registerField(String owner, String name, String desc) {
        int clsStr = conv.str.add(Cp.stringToModifiedUtf8(owner));
        int nameStr = conv.str.add(Cp.stringToModifiedUtf8(name));
        int descStr = conv.str.add(Cp.stringToModifiedUtf8(desc));
        int kind = Descriptor.sortOf(desc, 0);
        for (int i = 0; i < conv.fields.size(); i++) {
            Serializer.FieldRef f = conv.fields.get(i);
            if (f.clsStr == clsStr && f.nameStr == nameStr && f.descStr == descStr && f.kind == kind) return i;
        }
        Serializer.FieldRef fr = new Serializer.FieldRef();
        fr.clsStr = clsStr; fr.nameStr = nameStr; fr.descStr = descStr; fr.kind = kind;
        conv.fields.add(fr);
        return conv.fields.size() - 1;
    }

    private int registerMethod(String owner, String name, String desc, int itf) {
        int clsStr = conv.str.add(Cp.stringToModifiedUtf8(owner));
        int nameStr = conv.str.add(Cp.stringToModifiedUtf8(name));
        int descStr = conv.str.add(Cp.stringToModifiedUtf8(desc));
        int kind = Descriptor.sortOf(desc, 1);
        for (int i = 0; i < conv.methods.size(); i++) {
            Serializer.MethodRef m = conv.methods.get(i);
            if (m.clsStr == clsStr && m.nameStr == nameStr && m.descStr == descStr && m.kind == kind && m.itf == itf) return i;
        }
        Serializer.MethodRef mr = new Serializer.MethodRef();
        mr.clsStr = clsStr; mr.nameStr = nameStr; mr.descStr = descStr; mr.kind = kind; mr.itf = itf;
        conv.methods.add(mr);
        return conv.methods.size() - 1;
    }

    private static List<Value> collectAllValues(IrMethod ir) {
        Map<Integer, Value> map = new TreeMap<>();
        for (Value p : ir.params) map.put(p.id, p);
        for (BasicBlock b : ir.blocks) {
            if (b.exceptionValue != null) map.put(b.exceptionValue.id, b.exceptionValue);
            for (Instruction phi : b.phis) if (phi.result != null) map.put(phi.result.id, phi.result);
            for (Instruction insn : b.instructions) if (insn.result != null) map.put(insn.result.id, insn.result);
        }
        return new ArrayList<>(map.values());
    }

    private static boolean usesJni(IrOp op) {
        switch (op) {
            case CONST_STRING: case CONST_CLASS:
            case ARRAY_LENGTH: case NEW_PRIM_ARRAY: case NEW_REF_ARRAY: case MULTI_NEW_ARRAY:
            case BALOAD: case CALOAD: case SALOAD: case IALOAD: case LALOAD: case FALOAD: case DALOAD: case AALOAD:
            case BASTORE: case CASTORE: case SASTORE: case IASTORE: case LASTORE: case FASTORE: case DASTORE: case AASTORE:
            case NEW_OBJECT: case CHECKCAST: case INSTANCEOF:
            case GETSTATIC: case PUTSTATIC: case GETFIELD: case PUTFIELD:
            case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE:
                return true;
            default:
                return false;
        }
    }

    private static boolean allocatesLocalRef(Instruction insn) {
        switch (insn.op) {
            case CONST_CLASS: case NEW_OBJECT: case NEW_PRIM_ARRAY: case NEW_REF_ARRAY: case MULTI_NEW_ARRAY:
            case AALOAD:
                return true;
            case GETSTATIC: case GETFIELD: case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE:
                return insn.result != null && insn.result.type == IrType.REF;
            default:
                return false;
        }
    }

    private static String cTypeOf(IrType t) {
        switch (t) {
            case I32: return "jint";
            case I64: return "jlong";
            case F32: return "jfloat";
            case F64: return "jdouble";
            case REF: return "jobject";
            default: throw new IllegalArgumentException("VOID has no C local type");
        }
    }

    private static String zeroOf(IrType t) {
        switch (t) {
            case I32: return "0";
            case I64: return "0LL";
            case F32: return "0.0f";
            case F64: return "0.0";
            case REF: return "NULL";
            default: return "0";
        }
    }

    private static String slotMemberOf(IrType t) {
        switch (t) {
            case I32: return ".i";
            case I64: return ".j";
            case F32: return ".f";
            case F64: return ".d";
            case REF: return ".l";
            default: throw new IllegalArgumentException("VOID");
        }
    }

    private static String jvalueAssign(int kind, String expr) {
        switch (kind) {
            case 1: return ".z = (jboolean)(" + expr + " & 1)";
            case 2: return ".b = (jbyte)" + expr;
            case 3: return ".c = (jchar)" + expr;
            case 4: return ".s = (jshort)" + expr;
            case 5: return ".i = " + expr;
            case 6: return ".j = " + expr;
            case 7: return ".f = " + expr;
            case 8: return ".d = " + expr;
            default: return ".l = " + expr;
        }
    }

    private static String paramConvert(String arg, int kind) {
        switch (kind) {
            case 1: return "(jint)(" + arg + " & 1)";
            case 2: return "(jint)(jbyte)" + arg;
            case 3: return "(jint)(jchar)" + arg;
            case 4: return "(jint)(jshort)" + arg;
            default: return arg;
        }
    }

    private static String returnConvert(String expr, int retKind) {
        switch (retKind) {
            case 1: return "(jboolean)(" + expr + " & 1)";
            case 2: return "(jbyte)" + expr;
            case 3: return "(jchar)" + expr;
            case 4: return "(jshort)" + expr;
            default: return expr;
        }
    }

    private static String retCType(int retKind) {
        switch (retKind) {
            case 1: return "jboolean";
            case 2: return "jbyte";
            case 3: return "jchar";
            case 4: return "jshort";
            case 5: return "jint";
            case 6: return "jlong";
            case 7: return "jfloat";
            case 8: return "jdouble";
            case 9: return "jobject";
            default: return "void";
        }
    }

    private static String rawZeroReturn(int retKind) {
        switch (retKind) {
            case 0: return "return;";
            case 7: return "return 0.0f;";
            case 8: return "return 0.0;";
            case 9: return "return NULL;";
            default: return "return 0;";
        }
    }

    private static String condOp(Instruction.Cond c) {
        switch (c) {
            case EQ: return "==";
            case NE: return "!=";
            case LT: return "<";
            case GE: return ">=";
            case GT: return ">";
            case LE: return "<=";
            default: throw new IllegalArgumentException("Unknown cond: " + c);
        }
    }

    private static String intLiteral(int v) {
        return v == Integer.MIN_VALUE ? "(-2147483647 - 1)" : Integer.toString(v);
    }
}
