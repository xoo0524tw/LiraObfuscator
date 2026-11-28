package net.allenpixel.obfuscator.nativevm;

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
 * Tier 2 Native Register VM backend (04-Native-VM-and-JNI.md & 10-Roadmap S4).
 *
 * Lowers VerifiedIr directly into custom register-machine bytecode executed by
 * the native C11 interpreter (fnj_nvm_exec) with:
 * - Native uint64_t w[] and jobject r[] register banks (zero Java heap frame)
 * - Cycle-safe parallel-copy PHI lowering via reserved scratch registers
 * - Per-build block shuffling, immediate folding, and 2-3 op superinstruction fusion
 * - Ordered passive-resolution polymorphic exception dispatch (with PHI trampolines)
 * - Per-method rolling keystream encryption + per-build opcode permutation in FNJV
 */
public final class NativeVmBackend implements IrBackend {
    public static final int SCHEMA_VERSION = 1;

    private final Conversion conv;
    private final int defIdx;
    private final long diversificationSeed;
    private NativeVmProgram lastProgram;

    public NativeVmBackend(Conversion conv, int defIdx, long diversificationSeed) {
        this.conv = Objects.requireNonNull(conv, "conv");
        this.defIdx = defIdx;
        this.diversificationSeed = diversificationSeed;
    }

    @Override
    public String backendId() {
        return "native-vm";
    }

    public NativeVmProgram lastProgram() {
        return lastProgram;
    }

    @Override
    public Analysis analyze(IrMethod ir, PolicyMetadata policy) {
        if (ir.blocks.isEmpty()) return Analysis.reject("EMPTY_IR", "IR has no blocks");
        if (policy != null && !policy.allowedBackends.contains("native-vm")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "native-vm disallowed by policy");
        }
        if (defIdx < 0 || defIdx > NativeVmIsa.MAX_DEF_IDX) {
            return Analysis.reject("NVM_ABI_LIMIT", "defIdx exceeds FNJV ABI limit: " + defIdx);
        }
        if (ir.params.size() > NativeVmIsa.MAX_PARAMS) {
            return Analysis.reject("NVM_ABI_LIMIT", "parameter count exceeds FNJV ABI limit: " + ir.params.size());
        }
        int wNeeded = 1; // +1 wScratch
        int rNeeded = 2; // +1 rScratch, +1 excInReg
        for (Value v : collectAllValues(ir)) {
            if (v.type == IrType.REF) rNeeded++;
            else wNeeded++;
        }
        if (wNeeded > NativeVmIsa.MAX_REGS || rNeeded > NativeVmIsa.MAX_REGS) {
            return Analysis.reject("NVM_ABI_LIMIT", "register count exceeds FNJV ABI limit: w=" + wNeeded + " r=" + rNeeded);
        }
        for (Value p : ir.params) {
            if (p != null && p.policy != null && !p.policy.allowedBackends.contains("native-vm")) {
                return Analysis.reject("POLICY_BACKEND_MISMATCH", "parameter v" + p.id + " disallows native-vm");
            }
        }
        for (BasicBlock b : ir.blocks) {
            if (b.exceptionValue != null && b.exceptionValue.policy != null
                    && !b.exceptionValue.policy.allowedBackends.contains("native-vm")) {
                return Analysis.reject("POLICY_BACKEND_MISMATCH", "handler exception v" + b.exceptionValue.id + " disallows native-vm");
            }
            for (Instruction phi : b.phis) {
                Analysis r = checkInsnPolicy(phi);
                if (r != null) return r;
            }
            for (Instruction insn : b.instructions) {
                Analysis r = checkInsnPolicy(insn);
                if (r != null) return r;
                if (insn.op == IrOp.MULTI_NEW_ARRAY
                        && (insn.operands.isEmpty() || insn.operands.size() > NativeVmIsa.MAX_MULTI_DIMS)) {
                    return Analysis.reject("NVM_ABI_LIMIT", "multianewarray dims exceed FNJV ABI limit");
                }
                if ((insn.op == IrOp.INVOKE_STATIC || insn.op == IrOp.INVOKE_VIRTUAL
                        || insn.op == IrOp.INVOKE_SPECIAL || insn.op == IrOp.INVOKE_INTERFACE)
                        && Descriptor.paramKinds(insn.desc).length > NativeVmIsa.MAX_CALL_ARGS) {
                    return Analysis.reject("NVM_ABI_LIMIT", "call arg count exceeds FNJV ABI limit");
                }
            }
            if (b.terminator != null) {
                Analysis r = checkInsnPolicy(b.terminator);
                if (r != null) return r;
                if (b.terminator.op == IrOp.SWITCH
                        && b.terminator.hasSwitchKeys() && b.terminator.switchKeyCount() > NativeVmIsa.MAX_SWITCH_CASES) {
                    return Analysis.reject("NVM_ABI_LIMIT", "switch case count exceeds FNJV ABI limit");
                }
            }
        }
        return Analysis.ok();
    }

    private static Analysis checkInsnPolicy(Instruction insn) {
        if (insn.policy != null && !insn.policy.allowedBackends.contains("native-vm")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "instruction " + insn.op + " disallows native-vm");
        }
        if (insn.result != null && insn.result.policy != null
                && !insn.result.policy.allowedBackends.contains("native-vm")) {
            return Analysis.reject("POLICY_BACKEND_MISMATCH", "result of " + insn.op + " disallows native-vm");
        }
        return null;
    }

    @Override
    public CompiledMethod lower(VerifiedIr verified) {
        NativeVmProgram program = compileProgram(verified);
        this.lastProgram = program;
        String stub = emitJniEntryStub(program);
        return new CompiledMethod(verified.method.identity, backendId(), SCHEMA_VERSION,
                verified.method.irHash, stub, program.blockCount, program.instructionCount);
    }

    public NativeVmProgram compileProgram(VerifiedIr verified) {
        IrMethod ir = verified.method;
        String idStr = ir.identity.toString();
        Analysis analysis = analyze(ir, null);
        if (!analysis.supported) {
            throw new CapabilityRejected("lowering", backendId(), idStr,
                    analysis.reasonCode, analysis.detail);
        }
        int callerStrIdx = conv.str.add(Cp.stringToModifiedUtf8(ir.identity.owner));
        String desc = ir.identity.descriptor;
        int retKind = Descriptor.sortOf(desc, 1);
        int[] descParamKinds = Descriptor.paramKinds(desc);

        // Assign deterministic register indices: primitive values -> w[], REF values -> r[].
        Map<Integer, Integer> wReg = new HashMap<>();
        Map<Integer, Integer> rReg = new HashMap<>();
        int nextW = 0, nextR = 0;
        for (Value v : collectAllValues(ir)) {
            if (v.type == IrType.REF) rReg.put(v.id, nextR++);
            else wReg.put(v.id, nextW++);
        }
        // Reserve 1 scratch register in each bank for cycle-breaking parallel PHI copies,
        // plus 1 dedicated exception-staging register so self-catching handler PHI copies
        // read the prior exceptionValue before the new exception overwrites it.
        int wScratch = nextW++;
        int rScratch = nextR++;
        int excInReg = nextR++;
        if (nextW > NativeVmIsa.MAX_REGS || nextR > NativeVmIsa.MAX_REGS) {
            throw new CapabilityRejected("lowering", backendId(), idStr, "NVM_ABI_LIMIT",
                    "Native VM register count exceeds ABI limit: w=" + nextW + " r=" + nextR);
        }

        // Bind incoming parameters (including receiver 'this' for instance methods).
        int totalParams = ir.params.size();
        if (totalParams > NativeVmIsa.MAX_PARAMS) {
            throw new CapabilityRejected("lowering", backendId(), idStr, "NVM_ABI_LIMIT",
                    "Native VM param count exceeds ABI limit: " + totalParams);
        }
        int[] paramRegs = new int[totalParams];
        int[] paramKinds = new int[totalParams];
        int pIdx = 0;
        if (!ir.isStatic) {
            paramRegs[pIdx] = rReg.get(ir.params.get(pIdx).id);
            paramKinds[pIdx] = 9;
            pIdx++;
        }
        for (int k = 0; k < descParamKinds.length; k++) {
            Value pv = ir.params.get(pIdx);
            paramRegs[pIdx] = pv.type == IrType.REF ? rReg.get(pv.id) : wReg.get(pv.id);
            paramKinds[pIdx] = descParamKinds[k];
            pIdx++;
        }

        // Inspect JNI/ref-sweep requirements (including exceptional back-edges).
        boolean needsJniFrame = false;
        boolean hasRefAlloc = false;
        boolean hasLoop = false;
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
        boolean useSweep = needsJniFrame && hasRefAlloc && hasLoop && nextR > 2;

        int flags = 0;
        if (ir.isStatic) flags |= NativeVmIsa.FLAG_IS_STATIC;
        if (needsJniFrame) flags |= NativeVmIsa.FLAG_NEEDS_JNI_FRAME;
        if (useSweep) flags |= NativeVmIsa.FLAG_USE_SWEEP;

        // Deterministic per-method RNG for block shuffling and rolling stream key.
        Random rng = new Random(diversificationSeed ^ (defIdx * 0x9E3779B97F4A7C15L) ^ ir.irHash.hashCode());
        int methodKey;
        do { methodKey = rng.nextInt(); } while (methodKey == 0);

        // Compute single-use counts per Value across the whole method for safe intra-block superinstruction fusion.
        Map<Integer, Integer> useCounts = computeUseCounts(ir);

        // Shuffle non-entry block order to break linear CFG signatures.
        List<Integer> blockOrder = new ArrayList<>(ir.blocks.size());
        blockOrder.add(0);
        if (ir.blocks.size() > 1) {
            List<Integer> rest = new ArrayList<>(ir.blocks.size() - 1);
            for (int i = 1; i < ir.blocks.size(); i++) rest.add(i);
            Collections.shuffle(rest, rng);
            blockOrder.addAll(rest);
        }

        Emitter em = new Emitter(ir, wReg, rReg, wScratch, rScratch, excInReg);
        int fusedCount = 0;

        for (int bid : blockOrder) {
            BasicBlock b = ir.blocks.get(bid);
            em.markBlock(bid);
            fusedCount += emitBlock(em, ir, b, useCounts);
        }
        em.emitTrampolines();
        em.patchFixups();

        int[] codeArr = em.toCodeArray();
        long[] c64Arr = em.toConst64Array();
        NativeVmProgram.HandlerEntry[] hArr = em.toHandlers();
        if (codeArr.length == 0 || codeArr.length > NativeVmIsa.MAX_CODE_WORDS) {
            throw new CapabilityRejected("lowering", backendId(), idStr, "NVM_ABI_LIMIT",
                    "Native VM code length exceeds ABI limit: " + codeArr.length);
        }
        if (c64Arr.length > NativeVmIsa.MAX_CONST64) {
            throw new CapabilityRejected("lowering", backendId(), idStr, "NVM_ABI_LIMIT",
                    "Native VM const64 count exceeds ABI limit: " + c64Arr.length);
        }
        if (hArr.length > NativeVmIsa.MAX_HANDLERS) {
            throw new CapabilityRejected("lowering", backendId(), idStr, "NVM_ABI_LIMIT",
                    "Native VM handler count exceeds ABI limit: " + hArr.length);
        }

        return new NativeVmProgram(
                defIdx, ir.identity, ir.irHash, callerStrIdx, retKind, flags,
                nextW, nextR, methodKey, paramRegs, paramKinds,
                codeArr, em.toOpcodeOffsets(), c64Arr,
                hArr, ir.blocks.size(), em.instructionCount, fusedCount
        );
    }

    private int emitBlock(Emitter em, IrMethod ir, BasicBlock b, Map<Integer, Integer> useCounts) {
        int fused = 0;
        List<Instruction> insns = b.instructions;
        int n = insns.size();

        // Map single-use CONST_I32 / CONST_I64 in this block that can be folded into a consumer in this block.
        Map<Integer, Integer> foldableI32 = new HashMap<>();
        Map<Integer, Integer> foldableI64Small = new HashMap<>();
        Set<Integer> consumedByFusion = new HashSet<>();

        // Pre-scan single-use constants inside this block.
        for (int i = 0; i < n; i++) {
            Instruction in = insns.get(i);
            if (in.result != null && useCounts.getOrDefault(in.result.id, 0) == 1) {
                if (in.op == IrOp.CONST_I32) {
                    foldableI32.put(in.result.id, in.intArg);
                } else if (in.op == IrOp.CONST_I64) {
                    long lv = in.longArg;
                    if (lv >= Integer.MIN_VALUE && lv <= Integer.MAX_VALUE) {
                        foldableI64Small.put(in.result.id, (int) lv);
                    }
                }
            }
        }

        // Pre-scan 2-op arithmetic chains (a+b)*c, (a*b)+c, (a^b)+c where intermediate has useCount==1 and is adjacent.
        // Skip instructions already fused as the tail of a preceding pair so 3+ op chains never drop the first op.
        Map<Integer, Instruction> prevFusableArith = new HashMap<>();
        for (int i = 0; i < n - 1; i++) {
            if (prevFusableArith.containsKey(i)) continue;
            Instruction cur = insns.get(i);
            Instruction next = insns.get(i + 1);
            if (cur.result == null || useCounts.getOrDefault(cur.result.id, 0) != 1) continue;
            if (cur.op == IrOp.IADD && next.op == IrOp.IMUL
                    && (next.operands.get(0).id == cur.result.id || next.operands.get(1).id == cur.result.id)) {
                prevFusableArith.put(i + 1, cur);
                consumedByFusion.add(cur.result.id);
            } else if (cur.op == IrOp.IMUL && next.op == IrOp.IADD
                    && (next.operands.get(0).id == cur.result.id || next.operands.get(1).id == cur.result.id)) {
                prevFusableArith.put(i + 1, cur);
                consumedByFusion.add(cur.result.id);
            } else if (cur.op == IrOp.IXOR && next.op == IrOp.IADD
                    && (next.operands.get(0).id == cur.result.id || next.operands.get(1).id == cur.result.id)) {
                prevFusableArith.put(i + 1, cur);
                consumedByFusion.add(cur.result.id);
            }
        }

        // Decide which foldable constants will actually be folded into an instruction or terminator in this block.
        Map<Integer, Integer> foldedIntoInsn = new HashMap<>(); // insn index -> imm32
        Map<Integer, Integer> foldedOtherOp = new HashMap<>();  // insn index -> non-const operand value id
        Set<Integer> foldedConstValIds = new HashSet<>();
        for (int i = 0; i < n; i++) {
            Instruction in = insns.get(i);
            if (in.result != null && consumedByFusion.contains(in.result.id)) continue;
            if (prevFusableArith.containsKey(i)) continue;
            if (tryFoldImmOp(in, foldableI32, foldableI64Small, foldedIntoInsn, foldedOtherOp, foldedConstValIds, i)) {
                // recorded
            }
        }

        // Also check IF_ICMP terminator folding with a foldable I32 constant.
        Instruction term = b.terminator;
        boolean termFoldedIcmpImm = false;
        int termFoldedRegVal = -1;
        int termFoldedImm = 0;
        int termFoldedCond = 0;
        if (term.op == IrOp.IF_ICMP) {
            Value lhs = term.operands.get(0);
            Value rhs = term.operands.get(1);
            if (foldableI32.containsKey(rhs.id) && !foldedConstValIds.contains(rhs.id)) {
                termFoldedIcmpImm = true;
                termFoldedRegVal = lhs.id;
                termFoldedImm = foldableI32.get(rhs.id);
                termFoldedCond = condCode(term.cond);
                foldedConstValIds.add(rhs.id);
            } else if (foldableI32.containsKey(lhs.id) && !foldedConstValIds.contains(lhs.id)) {
                termFoldedIcmpImm = true;
                termFoldedRegVal = rhs.id;
                termFoldedImm = foldableI32.get(lhs.id);
                termFoldedCond = flipCondCode(condCode(term.cond));
                foldedConstValIds.add(lhs.id);
            }
        }

        // Check if last instruction is IADD_IMM feeding directly into IF_ICMP(LT) with no PHI copies on taken edge.
        boolean fuseIincIflt = false;
        int iincTargetValId = -1;
        int iincSrcValId = -1;
        int iincImm = 0;
        int iincBoundValId = -1;
        if (!termFoldedIcmpImm && n > 0 && term.op == IrOp.IF_ICMP && term.cond == Instruction.Cond.LT
                && !hasPhiCopies(ir, b.id, term.targetAt(0))) {
            int lastIdx = n - 1;
            Instruction last = insns.get(lastIdx);
            if (last.op == IrOp.IADD && foldedIntoInsn.containsKey(lastIdx)
                    && term.operands.get(0).id == last.result.id) {
                fuseIincIflt = true;
                iincTargetValId = last.result.id;
                iincSrcValId = foldedOtherOp.get(lastIdx);
                iincImm = foldedIntoInsn.get(lastIdx);
                iincBoundValId = term.operands.get(1).id;
            }
        }

        for (int i = 0; i < n; i++) {
            Instruction in = insns.get(i);
            if (in.result != null && foldedConstValIds.contains(in.result.id)) continue;
            if (in.result != null && consumedByFusion.contains(in.result.id)) continue;
            if (fuseIincIflt && i == n - 1) continue;

            if (prevFusableArith.containsKey(i)) {
                Instruction first = prevFusableArith.get(i);
                int cValId = in.operands.get(0).id == first.result.id
                        ? in.operands.get(1).id : in.operands.get(0).id;
                int superOp = (first.op == IrOp.IADD && in.op == IrOp.IMUL) ? NativeVmIsa.IADD_MUL
                        : (first.op == IrOp.IMUL && in.op == IrOp.IADD) ? NativeVmIsa.IMUL_ADD
                        : NativeVmIsa.IXOR_ADD;
                em.emit3(superOp, 0, em.w(in.result),
                        NativeVmIsa.packPair(em.w(first.operands.get(0)), em.w(first.operands.get(1))),
                        em.wById(cValId), null, b.id);
                fused++;
                continue;
            }

            if (foldedIntoInsn.containsKey(i)) {
                int imm = foldedIntoInsn.get(i);
                int srcValId = foldedOtherOp.get(i);
                int superOp = superImmOp(in.op);
                em.emit3(superOp, 0, em.w(in.result), em.wById(srcValId), imm, null, b.id);
                fused++;
                continue;
            }

            emitSingleInstruction(em, b, in);
        }

        if (fuseIincIflt) {
            em.emitIincIflt(em.wById(iincTargetValId), em.wById(iincSrcValId), em.wById(iincBoundValId),
                    iincImm, b.id, term.targetAt(0), term.targetAt(1));
            fused++;
            return fused;
        }
        if (termFoldedIcmpImm) {
            em.emitIfIcmpImm(termFoldedCond, em.wById(termFoldedRegVal), termFoldedImm,
                    b.id, term.targetAt(0), term.targetAt(1));
            fused++;
            return fused;
        }
        emitTerminator(em, ir, b, term);
        return fused;
    }

    private static boolean tryFoldImmOp(Instruction in, Map<Integer, Integer> i32Map, Map<Integer, Integer> i64Map,
                                        Map<Integer, Integer> outImm, Map<Integer, Integer> outOther,
                                        Set<Integer> foldedConstValIds, int idx) {
        if (in.operands.size() != 2) return false;
        Value a = in.operands.get(0);
        Value b = in.operands.get(1);
        switch (in.op) {
            case IADD: case IMUL: case IAND: case IOR: case IXOR:
                if (i32Map.containsKey(b.id) && !foldedConstValIds.contains(b.id)) {
                    outImm.put(idx, i32Map.get(b.id));
                    outOther.put(idx, a.id);
                    foldedConstValIds.add(b.id);
                    return true;
                }
                if (i32Map.containsKey(a.id) && !foldedConstValIds.contains(a.id)) {
                    outImm.put(idx, i32Map.get(a.id));
                    outOther.put(idx, b.id);
                    foldedConstValIds.add(a.id);
                    return true;
                }
                return false;
            case ISUB: case ISHL: case ISHR: case IUSHR:
                if (i32Map.containsKey(b.id) && !foldedConstValIds.contains(b.id)) {
                    outImm.put(idx, i32Map.get(b.id));
                    outOther.put(idx, a.id);
                    foldedConstValIds.add(b.id);
                    return true;
                }
                return false;
            case LADD: case LXOR:
                if (i64Map.containsKey(b.id) && !foldedConstValIds.contains(b.id)) {
                    outImm.put(idx, i64Map.get(b.id));
                    outOther.put(idx, a.id);
                    foldedConstValIds.add(b.id);
                    return true;
                }
                if (i64Map.containsKey(a.id) && !foldedConstValIds.contains(a.id)) {
                    outImm.put(idx, i64Map.get(a.id));
                    outOther.put(idx, b.id);
                    foldedConstValIds.add(a.id);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    private static int superImmOp(IrOp op) {
        switch (op) {
            case IADD: return NativeVmIsa.IADD_IMM;
            case ISUB: return NativeVmIsa.ISUB_IMM;
            case IMUL: return NativeVmIsa.IMUL_IMM;
            case IAND: return NativeVmIsa.IAND_IMM;
            case IOR:  return NativeVmIsa.IOR_IMM;
            case IXOR: return NativeVmIsa.IXOR_IMM;
            case ISHL: return NativeVmIsa.ISHL_IMM;
            case ISHR: return NativeVmIsa.ISHR_IMM;
            case IUSHR: return NativeVmIsa.IUSHR_IMM;
            case LADD: return NativeVmIsa.LADD_IMM;
            case LXOR: return NativeVmIsa.LXOR_IMM;
            default: throw new IllegalStateException("No immediate superop for " + op);
        }
    }

    private void emitSingleInstruction(Emitter em, BasicBlock b, Instruction in) {
        List<Value> ops = in.operands;
        ExceptionSite ex = in.exceptionSite;
        switch (in.op) {
            case COPY:
                if (in.result.type == IrType.REF) em.emit2(NativeVmIsa.MOV_R, 0, em.r(in.result), em.r(ops.get(0)), null, b.id);
                else em.emit2(NativeVmIsa.MOV_W, 0, em.w(in.result), em.w(ops.get(0)), null, b.id);
                break;
            case CONST_I32:
                em.emit2(NativeVmIsa.CONST_I32, 0, em.w(in.result), in.intArg, null, b.id);
                break;
            case CONST_I64:
                em.emit2(NativeVmIsa.CONST_64, 0, em.w(in.result), em.addConst64(in.longArg), null, b.id);
                break;
            case CONST_F32:
                em.emit2(NativeVmIsa.CONST_F32, 0, em.w(in.result), in.intArg, null, b.id);
                break;
            case CONST_F64:
                em.emit2(NativeVmIsa.CONST_64, 0, em.w(in.result), em.addConst64(in.longArg), null, b.id);
                break;
            case CONST_NULL:
                em.emit1(NativeVmIsa.CONST_NULL, 0, em.r(in.result), null, b.id);
                break;
            case CONST_STRING:
                em.emit2(NativeVmIsa.CONST_STR, 0, em.r(in.result), conv.str.add(in.rawUtf8Copy()), ex, b.id);
                break;
            case CONST_CLASS:
                em.emit2(NativeVmIsa.CONST_CLS, 0, em.r(in.result), conv.str.add(Cp.stringToModifiedUtf8(in.owner)), ex, b.id);
                break;

            case IADD: em.emitBinW(NativeVmIsa.IADD, in, null, b.id); break;
            case ISUB: em.emitBinW(NativeVmIsa.ISUB, in, null, b.id); break;
            case IMUL: em.emitBinW(NativeVmIsa.IMUL, in, null, b.id); break;
            case IDIV: em.emitBinW(NativeVmIsa.IDIV, in, ex, b.id); break;
            case IREM: em.emitBinW(NativeVmIsa.IREM, in, ex, b.id); break;
            case ISHL: em.emitBinW(NativeVmIsa.ISHL, in, null, b.id); break;
            case ISHR: em.emitBinW(NativeVmIsa.ISHR, in, null, b.id); break;
            case IUSHR: em.emitBinW(NativeVmIsa.IUSHR, in, null, b.id); break;
            case IAND: em.emitBinW(NativeVmIsa.IAND, in, null, b.id); break;
            case IOR:  em.emitBinW(NativeVmIsa.IOR, in, null, b.id); break;
            case IXOR: em.emitBinW(NativeVmIsa.IXOR, in, null, b.id); break;
            case INEG: em.emit2(NativeVmIsa.INEG, 0, em.w(in.result), em.w(ops.get(0)), null, b.id); break;

            case LADD: em.emitBinW(NativeVmIsa.LADD, in, null, b.id); break;
            case LSUB: em.emitBinW(NativeVmIsa.LSUB, in, null, b.id); break;
            case LMUL: em.emitBinW(NativeVmIsa.LMUL, in, null, b.id); break;
            case LDIV: em.emitBinW(NativeVmIsa.LDIV, in, ex, b.id); break;
            case LREM: em.emitBinW(NativeVmIsa.LREM, in, ex, b.id); break;
            case LSHL: em.emitBinW(NativeVmIsa.LSHL, in, null, b.id); break;
            case LSHR: em.emitBinW(NativeVmIsa.LSHR, in, null, b.id); break;
            case LUSHR: em.emitBinW(NativeVmIsa.LUSHR, in, null, b.id); break;
            case LAND: em.emitBinW(NativeVmIsa.LAND, in, null, b.id); break;
            case LOR:  em.emitBinW(NativeVmIsa.LOR, in, null, b.id); break;
            case LXOR: em.emitBinW(NativeVmIsa.LXOR, in, null, b.id); break;
            case LNEG: em.emit2(NativeVmIsa.LNEG, 0, em.w(in.result), em.w(ops.get(0)), null, b.id); break;

            case FADD: em.emitBinW(NativeVmIsa.FADD, in, null, b.id); break;
            case FSUB: em.emitBinW(NativeVmIsa.FSUB, in, null, b.id); break;
            case FMUL: em.emitBinW(NativeVmIsa.FMUL, in, null, b.id); break;
            case FDIV: em.emitBinW(NativeVmIsa.FDIV, in, null, b.id); break;
            case FREM: em.emitBinW(NativeVmIsa.FREM, in, null, b.id); break;
            case FNEG: em.emit2(NativeVmIsa.FNEG, 0, em.w(in.result), em.w(ops.get(0)), null, b.id); break;

            case DADD: em.emitBinW(NativeVmIsa.DADD, in, null, b.id); break;
            case DSUB: em.emitBinW(NativeVmIsa.DSUB, in, null, b.id); break;
            case DMUL: em.emitBinW(NativeVmIsa.DMUL, in, null, b.id); break;
            case DDIV: em.emitBinW(NativeVmIsa.DDIV, in, null, b.id); break;
            case DREM: em.emitBinW(NativeVmIsa.DREM, in, null, b.id); break;
            case DNEG: em.emit2(NativeVmIsa.DNEG, 0, em.w(in.result), em.w(ops.get(0)), null, b.id); break;

            case I2L: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2L, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case I2F: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2F, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case I2D: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2D, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case L2I: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_L2I, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case L2F: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_L2F, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case L2D: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_L2D, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case F2I: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_F2I, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case F2L: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_F2L, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case F2D: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_F2D, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case D2I: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_D2I, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case D2L: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_D2L, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case D2F: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_D2F, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case I2B: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2B, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case I2C: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2C, em.w(in.result), em.w(ops.get(0)), null, b.id); break;
            case I2S: em.emit2(NativeVmIsa.CONV, NativeVmIsa.CONV_I2S, em.w(in.result), em.w(ops.get(0)), null, b.id); break;

            case LCMP:  em.emit2(NativeVmIsa.CMP, NativeVmIsa.CMP_LCMP,  em.w(in.result), NativeVmIsa.packPair(em.w(ops.get(0)), em.w(ops.get(1))), null, b.id); break;
            case FCMPL: em.emit2(NativeVmIsa.CMP, NativeVmIsa.CMP_FCMPL, em.w(in.result), NativeVmIsa.packPair(em.w(ops.get(0)), em.w(ops.get(1))), null, b.id); break;
            case FCMPG: em.emit2(NativeVmIsa.CMP, NativeVmIsa.CMP_FCMPG, em.w(in.result), NativeVmIsa.packPair(em.w(ops.get(0)), em.w(ops.get(1))), null, b.id); break;
            case DCMPL: em.emit2(NativeVmIsa.CMP, NativeVmIsa.CMP_DCMPL, em.w(in.result), NativeVmIsa.packPair(em.w(ops.get(0)), em.w(ops.get(1))), null, b.id); break;
            case DCMPG: em.emit2(NativeVmIsa.CMP, NativeVmIsa.CMP_DCMPG, em.w(in.result), NativeVmIsa.packPair(em.w(ops.get(0)), em.w(ops.get(1))), null, b.id); break;

            case ARRAY_LENGTH:
                em.emit2(NativeVmIsa.ARRLEN, 0, em.w(in.result), em.r(ops.get(0)), ex, b.id);
                break;
            case NEW_PRIM_ARRAY:
                em.emit2(NativeVmIsa.NEW_PRIM_ARR, in.intArg, em.r(in.result), em.w(ops.get(0)), ex, b.id);
                break;
            case NEW_REF_ARRAY:
                em.emit3(NativeVmIsa.NEW_REF_ARR, 0, em.r(in.result), em.w(ops.get(0)),
                        conv.str.add(Cp.stringToModifiedUtf8(in.owner)), ex, b.id);
                break;
            case MULTI_NEW_ARRAY: {
                int ndims = ops.size();
                int[] extra = new int[1 + ndims];
                extra[0] = conv.str.add(Cp.stringToModifiedUtf8(in.owner));
                for (int k = 0; k < ndims; k++) extra[1 + k] = em.w(ops.get(k));
                em.emitVar(NativeVmIsa.MULTI_NEW_ARR, ndims, em.r(in.result), extra, ex, b.id);
                break;
            }
            case BALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_B, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case CALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_C, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case SALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_S, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case IALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_I, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case LALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_J, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case FALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_F, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case DALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_D, em.w(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case AALOAD: em.emit2(NativeVmIsa.ALOAD, NativeVmIsa.ARR_A, em.r(in.result), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;

            case BASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_B, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case CASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_C, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case SASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_S, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case IASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_I, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case LASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_J, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case FASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_F, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case DASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_D, em.w(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;
            case AASTORE: em.emit2(NativeVmIsa.ASTORE, NativeVmIsa.ARR_A, em.r(ops.get(2)), NativeVmIsa.packPair(em.r(ops.get(0)), em.w(ops.get(1))), ex, b.id); break;

            case NEW_OBJECT:
                em.emit2(NativeVmIsa.NEW_OBJ, 0, em.r(in.result), conv.str.add(Cp.stringToModifiedUtf8(in.owner)), ex, b.id);
                break;
            case CHECKCAST:
                em.emit3(NativeVmIsa.CHECKCAST, 0, em.r(in.result), em.r(ops.get(0)),
                        conv.str.add(Cp.stringToModifiedUtf8(in.owner)), ex, b.id);
                break;
            case INSTANCEOF:
                em.emit3(NativeVmIsa.INSTANCEOF, 0, em.w(in.result), em.r(ops.get(0)),
                        conv.str.add(Cp.stringToModifiedUtf8(in.owner)), ex, b.id);
                break;

            case GETSTATIC:
            case GETFIELD: {
                boolean isStatic = in.op == IrOp.GETSTATIC;
                int fslot = registerField(in.owner, in.name, in.desc);
                int fsort = Descriptor.sortOf(in.desc, 0);
                int sub = (isStatic ? 1 : 0) | ((fsort & 0xF) << 1);
                int dst = fsort == 9 ? em.r(in.result) : em.w(in.result);
                int objR = isStatic ? 0 : em.r(ops.get(0));
                em.emit3(NativeVmIsa.GETFIELD, sub, dst, objR, fslot, ex, b.id);
                break;
            }
            case PUTSTATIC:
            case PUTFIELD: {
                boolean isStatic = in.op == IrOp.PUTSTATIC;
                int fslot = registerField(in.owner, in.name, in.desc);
                int fsort = Descriptor.sortOf(in.desc, 0);
                int sub = (isStatic ? 1 : 0) | ((fsort & 0xF) << 1);
                Value val = isStatic ? ops.get(0) : ops.get(1);
                int valReg = fsort == 9 ? em.r(val) : em.w(val);
                int objR = isStatic ? 0 : em.r(ops.get(0));
                em.emit3(NativeVmIsa.PUTFIELD, sub, valReg, objR, fslot, ex, b.id);
                break;
            }
            case INVOKE_STATIC:
            case INVOKE_VIRTUAL:
            case INVOKE_SPECIAL:
            case INVOKE_INTERFACE: {
                /* fnj_aot_call mode: 0=virtual/interface, 1=nonvirtual(special), 2=static */
                int mode = in.op == IrOp.INVOKE_STATIC ? 2 : (in.op == IrOp.INVOKE_SPECIAL ? 1 : 0);
                int mslot = registerMethod(in.owner, in.name, in.desc, in.isInterface);
                int[] pk = Descriptor.paramKinds(in.desc);
                int rsort = Descriptor.sortOf(in.desc, 1);
                int sub = (mode & 3) | ((rsort & 0xF) << 2);
                int dst = in.result == null ? 0 : (rsort == 9 ? em.r(in.result) : em.w(in.result));
                int selfR = mode == 2 ? 0 : em.r(ops.get(0));
                int argOff = mode == 2 ? 0 : 1;
                int[] extra = new int[2 + pk.length];
                extra[0] = mslot;
                extra[1] = NativeVmIsa.packPair(pk.length, selfR);
                for (int k = 0; k < pk.length; k++) {
                    Value av = ops.get(argOff + k);
                    int areg = pk[k] == 9 ? em.r(av) : em.w(av);
                    extra[2 + k] = NativeVmIsa.packPair(areg, pk[k]);
                }
                em.emitVar(NativeVmIsa.CALL, sub, dst, extra, ex, b.id);
                break;
            }
            default:
                throw new IllegalStateException("Unsupported IR instruction in NativeVmBackend: " + in.op);
        }
    }

    private void emitTerminator(Emitter em, IrMethod ir, BasicBlock b, Instruction term) {
        List<Value> ops = term.operands;
        switch (term.op) {
            case GOTO:
                em.emitPhiCopies(b.id, term.targetAt(0));
                em.emitGotoBlock(term.targetAt(0));
                break;
            case IF_ZERO:
                em.emitCondBranch(NativeVmIsa.IF_ZERO, condCode(term.cond), em.w(ops.get(0)), -1,
                        b.id, term.targetAt(0), term.targetAt(1));
                break;
            case IF_ICMP:
                em.emitCondBranch(NativeVmIsa.IF_ICMP, condCode(term.cond), em.w(ops.get(0)), em.w(ops.get(1)),
                        b.id, term.targetAt(0), term.targetAt(1));
                break;
            case IF_ACMP:
                em.emitCondBranch(NativeVmIsa.IF_ACMP, term.cond == Instruction.Cond.NE ? 1 : 0,
                        em.r(ops.get(0)), em.r(ops.get(1)), b.id, term.targetAt(0), term.targetAt(1));
                break;
            case IF_NULL:
                em.emitCondBranch(NativeVmIsa.IF_NULL, 0, em.r(ops.get(0)), -1, b.id, term.targetAt(0), term.targetAt(1));
                break;
            case IF_NONNULL:
                em.emitCondBranch(NativeVmIsa.IF_NULL, 1, em.r(ops.get(0)), -1, b.id, term.targetAt(0), term.targetAt(1));
                break;
            case SWITCH:
                em.emitSwitch(em.w(ops.get(0)), term.switchKeysCopy(), term.targetsCopy(), b.id);
                break;
            case RETURN_VOID:
                em.emit1(NativeVmIsa.RET_VOID, 0, 0, null, b.id);
                break;
            case RETURN_VAL: {
                Value rv = ops.get(0);
                if (rv.type == IrType.REF) em.emit1(NativeVmIsa.RET_R, 0, em.r(rv), null, b.id);
                else em.emit1(NativeVmIsa.RET_W, 0, em.w(rv), null, b.id);
                break;
            }
            case THROW:
                em.emit1(NativeVmIsa.THROW, 0, em.r(ops.get(0)), term.exceptionSite, b.id);
                break;
            default:
                throw new IllegalStateException("Unsupported terminator in NativeVmBackend: " + term.op);
        }
    }

    /** Thin typed JNI entry stub forwarding directly to fnj_nvm_exec(env, defIdx, th, av). */
    private String emitJniEntryStub(NativeVmProgram prog) {
        boolean isStatic = (prog.flags & NativeVmIsa.FLAG_IS_STATIC) != 0;
        int[] descParams = Descriptor.paramKinds(prog.identity.descriptor);
        String ret = retCType(prog.retKind);
        StringBuilder sb = new StringBuilder(512);
        sb.append("static ").append(ret).append(" JNICALL fnj_fn_").append(prog.defIdx)
          .append("(JNIEnv* env, ").append(isStatic ? "jclass" : "jobject").append(" th");
        for (int k = 0; k < descParams.length; k++) {
            sb.append(", ").append(Descriptor.cParamType(descParams[k])).append(" a").append(k);
        }
        sb.append(") {\n    jvalue av[").append(Math.max(descParams.length, 1)).append("];\n");
        for (int k = 0; k < descParams.length; k++) {
            int pk = descParams[k];
            String acc = pk == 6 ? ".j" : pk == 7 ? ".f" : pk == 8 ? ".d" : pk == 9 ? ".l" : ".i";
            String cast = pk == 6 ? "(jlong)" : pk == 9 ? "(jobject)" : "";
            sb.append("    av[").append(k).append("]").append(acc).append(" = ").append(cast).append("a").append(k).append(";\n");
        }
        sb.append("    fnj_result r = fnj_nvm_exec(env, ").append(prog.defIdx).append(", th, av);\n");
        sb.append("    (void)r.threw;\n");
        switch (prog.retKind) {
            case 0: sb.append("}\n"); break;
            case 1: sb.append("    return (jboolean)(r.v.i & 1);\n}\n"); break;
            case 2: sb.append("    return (jbyte)r.v.i;\n}\n"); break;
            case 3: sb.append("    return (jchar)r.v.i;\n}\n"); break;
            case 4: sb.append("    return (jshort)r.v.i;\n}\n"); break;
            case 5: sb.append("    return r.v.i;\n}\n"); break;
            case 6: sb.append("    return r.v.j;\n}\n"); break;
            case 7: sb.append("    return r.v.f;\n}\n"); break;
            case 8: sb.append("    return r.v.d;\n}\n"); break;
            default: sb.append("    return r.v.l;\n}\n"); break;
        }
        return sb.toString();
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

    private int registerMethod(String owner, String name, String desc, boolean itf) {
        int clsStr = conv.str.add(Cp.stringToModifiedUtf8(owner));
        int nameStr = conv.str.add(Cp.stringToModifiedUtf8(name));
        int descStr = conv.str.add(Cp.stringToModifiedUtf8(desc));
        int kind = Descriptor.sortOf(desc, 1);
        int itfFlag = itf ? 1 : 0;
        for (int i = 0; i < conv.methods.size(); i++) {
            Serializer.MethodRef m = conv.methods.get(i);
            if (m.clsStr == clsStr && m.nameStr == nameStr && m.descStr == descStr && m.kind == kind && m.itf == itfFlag) return i;
        }
        Serializer.MethodRef mr = new Serializer.MethodRef();
        mr.clsStr = clsStr; mr.nameStr = nameStr; mr.descStr = descStr; mr.kind = kind; mr.itf = itfFlag;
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

    private static Map<Integer, Integer> computeUseCounts(IrMethod ir) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (BasicBlock b : ir.blocks) {
            for (Instruction phi : b.phis) {
                for (Value v : phi.operands) counts.merge(v.id, 1, Integer::sum);
            }
            for (Instruction insn : b.instructions) {
                for (Value v : insn.operands) counts.merge(v.id, 1, Integer::sum);
            }
            if (b.terminator != null) {
                for (Value v : b.terminator.operands) counts.merge(v.id, 1, Integer::sum);
            }
        }
        return counts;
    }

    private static boolean hasPhiCopies(IrMethod ir, int fromBlockId, int toBlockId) {
        BasicBlock target = ir.blocks.get(toBlockId);
        for (Instruction phi : target.phis) {
            for (int k = 0; k < phi.phiPredCount(); k++) {
                if (phi.phiPredAt(k) == fromBlockId) {
                    if (phi.operands.get(k).id != phi.result.id) return true;
                    break;
                }
            }
        }
        return false;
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
            case CONST_STRING: case CONST_CLASS:
            case NEW_PRIM_ARRAY: case NEW_REF_ARRAY: case MULTI_NEW_ARRAY:
            case AALOAD: case NEW_OBJECT:
                return true;
            case GETSTATIC: case GETFIELD:
                return insn.result != null && insn.result.type == IrType.REF;
            case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE:
                return insn.result != null && insn.result.type == IrType.REF;
            default:
                return false;
        }
    }

    private static int condCode(Instruction.Cond c) {
        switch (c) {
            case EQ: return NativeVmIsa.COND_EQ;
            case NE: return NativeVmIsa.COND_NE;
            case LT: return NativeVmIsa.COND_LT;
            case GE: return NativeVmIsa.COND_GE;
            case GT: return NativeVmIsa.COND_GT;
            case LE: return NativeVmIsa.COND_LE;
            default: throw new IllegalStateException("Unknown cond: " + c);
        }
    }

    private static int flipCondCode(int c) {
        switch (c) {
            case NativeVmIsa.COND_EQ: return NativeVmIsa.COND_EQ;
            case NativeVmIsa.COND_NE: return NativeVmIsa.COND_NE;
            case NativeVmIsa.COND_LT: return NativeVmIsa.COND_GT;
            case NativeVmIsa.COND_GE: return NativeVmIsa.COND_LE;
            case NativeVmIsa.COND_GT: return NativeVmIsa.COND_LT;
            case NativeVmIsa.COND_LE: return NativeVmIsa.COND_GE;
            default: throw new IllegalStateException("Unknown cond: " + c);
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

    /** Accumulates raw instructions, patchable branch fixups, PHI edge trampolines, and handlers. */
    private final class Emitter {
        final IrMethod ir;
        final Map<Integer, Integer> wReg;
        final Map<Integer, Integer> rReg;
        final int wScratch;
        final int rScratch;
        final int excInReg;

        final List<Integer> words = new ArrayList<>(256);
        final List<Integer> opOffsets = new ArrayList<>(128);
        final List<Long> const64 = new ArrayList<>();
        final Map<Long, Integer> const64Map = new HashMap<>();
        final Map<Integer, Integer> blockPc = new HashMap<>();
        final List<int[]> blockFixups = new ArrayList<>();      // {wordIndex, targetBlockId}
        final List<int[]> trampFixups = new ArrayList<>();      // {wordIndex, trampolineIndex}
        final List<int[]> trampDefs = new ArrayList<>();        // {fromBlockId, toBlockId}
        final Map<Long, Integer> trampDedup = new HashMap<>();
        final List<Integer> trampPc = new ArrayList<>();
        final List<int[]> excTrampDefs = new ArrayList<>();     // {fromBlockId, handlerBlockId}
        final Map<Long, Integer> excTrampDedup = new HashMap<>();
        final List<Integer> excTrampPc = new ArrayList<>();
        final List<PendingHandler> pendingHandlers = new ArrayList<>();
        int instructionCount = 0;

        Emitter(IrMethod ir, Map<Integer, Integer> wReg, Map<Integer, Integer> rReg,
                int wScratch, int rScratch, int excInReg) {
            this.ir = ir;
            this.wReg = wReg;
            this.rReg = rReg;
            this.wScratch = wScratch;
            this.rScratch = rScratch;
            this.excInReg = excInReg;
        }

        int w(Value v) { return wReg.get(v.id); }
        int wById(int id) { return wReg.get(id); }
        int r(Value v) { return rReg.get(v.id); }

        int addConst64(long bits) {
            Integer idx = const64Map.get(bits);
            if (idx != null) return idx;
            int n = const64.size();
            const64.add(bits);
            const64Map.put(bits, n);
            return n;
        }

        void markBlock(int bid) {
            blockPc.put(bid, words.size());
        }

        void recordFault(int startPc, int endPc, ExceptionSite ex, int fromBlockId) {
            if (ex == null || !ex.hasHandlers()) return;
            for (ExceptionSite.HandlerEdge he : ex.handlers) {
                int catchIdx = he.catchType == null ? -1 : conv.str.add(Cp.stringToModifiedUtf8(he.catchType));
                BasicBlock hb = ir.blocks.get(he.handlerBlockId);
                boolean needsPhi = hasPhiCopies(ir, fromBlockId, hb.id);
                int excReg = needsPhi ? excInReg : r(hb.exceptionValue);
                int excTrampIdx = needsPhi ? getOrAddExcTrampoline(fromBlockId, hb.id) : -1;
                pendingHandlers.add(new PendingHandler(startPc, endPc, hb.id, excTrampIdx, catchIdx, excReg));
            }
        }

        int getOrAddTrampoline(int fromBlockId, int toBlockId) {
            long key = (((long) fromBlockId) << 32) | (toBlockId & 0xFFFFFFFFL);
            Integer existing = trampDedup.get(key);
            if (existing != null) return existing;
            int idx = trampDefs.size();
            trampDefs.add(new int[]{fromBlockId, toBlockId});
            trampDedup.put(key, idx);
            return idx;
        }

        int getOrAddExcTrampoline(int fromBlockId, int handlerBlockId) {
            long key = (((long) fromBlockId) << 32) | (handlerBlockId & 0xFFFFFFFFL);
            Integer existing = excTrampDedup.get(key);
            if (existing != null) return existing;
            int idx = excTrampDefs.size();
            excTrampDefs.add(new int[]{fromBlockId, handlerBlockId});
            excTrampDedup.put(key, idx);
            return idx;
        }

        void emit1(int op, int sub, int d, ExceptionSite ex, int fromBlockId) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(op, sub, d));
            instructionCount++;
            recordFault(pc, words.size(), ex, fromBlockId);
        }

        void emit2(int op, int sub, int d, int w1, ExceptionSite ex, int fromBlockId) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(op, sub, d));
            words.add(w1);
            instructionCount++;
            recordFault(pc, words.size(), ex, fromBlockId);
        }

        void emit3(int op, int sub, int d, int w1, int w2, ExceptionSite ex, int fromBlockId) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(op, sub, d));
            words.add(w1);
            words.add(w2);
            instructionCount++;
            recordFault(pc, words.size(), ex, fromBlockId);
        }

        void emitVar(int op, int sub, int d, int[] extra, ExceptionSite ex, int fromBlockId) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(op, sub, d));
            for (int w : extra) words.add(w);
            instructionCount++;
            recordFault(pc, words.size(), ex, fromBlockId);
        }

        void emitBinW(int op, Instruction in, ExceptionSite ex, int fromBlockId) {
            emit2(op, 0, w(in.result), NativeVmIsa.packPair(w(in.operands.get(0)), w(in.operands.get(1))), ex, fromBlockId);
        }

        void emitGotoBlock(int targetBlockId) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(NativeVmIsa.GOTO, 0, 0));
            blockFixups.add(new int[]{words.size(), targetBlockId});
            words.add(0);
            instructionCount++;
        }

        void emitCondBranch(int op, int sub, int regA, int regB, int fromBlockId, int trueTarget, int falseTarget) {
            boolean trueNeedsPhi = hasPhiCopies(ir, fromBlockId, trueTarget);
            int trampIdx = trueNeedsPhi ? getOrAddTrampoline(fromBlockId, trueTarget) : -1;
            int pc = words.size();
            opOffsets.add(pc);
            if (op == NativeVmIsa.IF_ZERO || op == NativeVmIsa.IF_NULL) {
                words.add(NativeVmIsa.packW0(op, sub, regA));
                if (trampIdx >= 0) trampFixups.add(new int[]{words.size(), trampIdx});
                else blockFixups.add(new int[]{words.size(), trueTarget});
                words.add(0);
            } else {
                words.add(NativeVmIsa.packW0(op, sub, 0));
                words.add(NativeVmIsa.packPair(regA, regB));
                if (trampIdx >= 0) trampFixups.add(new int[]{words.size(), trampIdx});
                else blockFixups.add(new int[]{words.size(), trueTarget});
                words.add(0);
            }
            instructionCount++;
            emitPhiCopies(fromBlockId, falseTarget);
            emitGotoBlock(falseTarget);
        }

        void emitIfIcmpImm(int cond, int regA, int imm32, int fromBlockId, int trueTarget, int falseTarget) {
            int trampIdx = hasPhiCopies(ir, fromBlockId, trueTarget) ? getOrAddTrampoline(fromBlockId, trueTarget) : -1;
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(NativeVmIsa.IF_ICMP_IMM, cond, regA));
            words.add(imm32);
            if (trampIdx >= 0) trampFixups.add(new int[]{words.size(), trampIdx});
            else blockFixups.add(new int[]{words.size(), trueTarget});
            words.add(0);
            instructionCount++;
            emitPhiCopies(fromBlockId, falseTarget);
            emitGotoBlock(falseTarget);
        }

        void emitIincIflt(int dstW, int srcW, int boundW, int imm32, int fromBlockId, int trueTarget, int falseTarget) {
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(NativeVmIsa.IINC_IFLT, 0, dstW));
            words.add(NativeVmIsa.packPair(srcW, boundW));
            words.add(imm32);
            blockFixups.add(new int[]{words.size(), trueTarget});
            words.add(0);
            instructionCount++;
            emitPhiCopies(fromBlockId, falseTarget);
            emitGotoBlock(falseTarget);
        }

        void emitSwitch(int keyW, int[] switchKeys, int[] targets, int fromBlockId) {
            // Sort cases by ascending key for O(log n) binary search in C.
            int nCases = switchKeys.length;
            Integer[] order = new Integer[nCases];
            for (int i = 0; i < nCases; i++) order[i] = i;
            Arrays.sort(order, Comparator.comparingInt(idx -> switchKeys[idx]));

            int defTarget = targets[0];
            int defTramp = hasPhiCopies(ir, fromBlockId, defTarget) ? getOrAddTrampoline(fromBlockId, defTarget) : -1;
            int pc = words.size();
            opOffsets.add(pc);
            words.add(NativeVmIsa.packW0(NativeVmIsa.SWITCH, 0, keyW));
            if (defTramp >= 0) trampFixups.add(new int[]{words.size(), defTramp});
            else blockFixups.add(new int[]{words.size(), defTarget});
            words.add(0); // defaultPc
            words.add(nCases);
            for (int i = 0; i < nCases; i++) {
                int orig = order[i];
                words.add(switchKeys[orig]);
                int tgt = targets[orig + 1];
                int tTramp = hasPhiCopies(ir, fromBlockId, tgt) ? getOrAddTrampoline(fromBlockId, tgt) : -1;
                if (tTramp >= 0) trampFixups.add(new int[]{words.size(), tTramp});
                else blockFixups.add(new int[]{words.size(), tgt});
                words.add(0);
            }
            instructionCount++;
        }

        /** Cycle-safe parallel copy using reserved wScratch / rScratch registers. */
        void emitPhiCopies(int fromBlockId, int toBlockId) {
            BasicBlock target = ir.blocks.get(toBlockId);
            if (target.phis.isEmpty()) return;
            List<int[]> wMoves = new ArrayList<>();
            List<int[]> rMoves = new ArrayList<>();
            for (Instruction phi : target.phis) {
                for (int k = 0; k < phi.phiPredCount(); k++) {
                    if (phi.phiPredAt(k) == fromBlockId) {
                        Value src = phi.operands.get(k);
                        if (src.id != phi.result.id) {
                            if (phi.result.type == IrType.REF) rMoves.add(new int[]{r(phi.result), r(src)});
                            else wMoves.add(new int[]{w(phi.result), w(src)});
                        }
                        break;
                    }
                }
            }
            emitParallelMoves(wMoves, NativeVmIsa.MOV_W, wScratch);
            emitParallelMoves(rMoves, NativeVmIsa.MOV_R, rScratch);
        }

        private void emitParallelMoves(List<int[]> moves, int movOp, int scratch) {
            List<int[]> pending = new ArrayList<>(moves);
            while (!pending.isEmpty()) {
                int ready = -1;
                for (int i = 0; i < pending.size(); i++) {
                    int dst = pending.get(i)[0];
                    boolean usedAsSrc = false;
                    for (int j = 0; j < pending.size(); j++) {
                        if (i != j && pending.get(j)[1] == dst) { usedAsSrc = true; break; }
                    }
                    if (!usedAsSrc) { ready = i; break; }
                }
                if (ready >= 0) {
                    int[] mv = pending.remove(ready);
                    if (mv[0] != mv[1]) emit2(movOp, 0, mv[0], mv[1], null, -1);
                } else {
                    // Break cycle via scratch register.
                    int[] first = pending.get(0);
                    int saved = first[1];
                    emit2(movOp, 0, scratch, saved, null, -1);
                    for (int[] mv : pending) {
                        if (mv[1] == saved) mv[1] = scratch;
                    }
                }
            }
        }

        void emitTrampolines() {
            for (int[] def : trampDefs) {
                trampPc.add(words.size());
                emitPhiCopies(def[0], def[1]);
                emitGotoBlock(def[1]);
            }
            for (int[] def : excTrampDefs) {
                excTrampPc.add(words.size());
                emitPhiCopies(def[0], def[1]);
                BasicBlock hb = ir.blocks.get(def[1]);
                emit2(NativeVmIsa.MOV_R, 0, r(hb.exceptionValue), excInReg, null, -1);
                emitGotoBlock(def[1]);
            }
        }

        void patchFixups() {
            for (int[] f : blockFixups) {
                Integer pc = blockPc.get(f[1]);
                if (pc == null) throw new IllegalStateException("Missing block pc for B" + f[1]);
                words.set(f[0], pc);
            }
            for (int[] f : trampFixups) {
                words.set(f[0], trampPc.get(f[1]));
            }
        }

        int[] toCodeArray() {
            int[] arr = new int[words.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = words.get(i);
            return arr;
        }

        int[] toOpcodeOffsets() {
            int[] arr = new int[opOffsets.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = opOffsets.get(i);
            return arr;
        }

        long[] toConst64Array() {
            long[] arr = new long[const64.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = const64.get(i);
            return arr;
        }

        NativeVmProgram.HandlerEntry[] toHandlers() {
            NativeVmProgram.HandlerEntry[] out = new NativeVmProgram.HandlerEntry[pendingHandlers.size()];
            for (int i = 0; i < out.length; i++) {
                PendingHandler ph = pendingHandlers.get(i);
                int hPc = ph.trampIdx >= 0 ? excTrampPc.get(ph.trampIdx) : blockPc.get(ph.handlerBlockId);
                out[i] = new NativeVmProgram.HandlerEntry(ph.startPc, ph.endPc, hPc, ph.catchStrIdx, ph.excReg);
            }
            return out;
        }
    }

    private static final class PendingHandler {
        final int startPc, endPc, handlerBlockId, trampIdx, catchStrIdx, excReg;
        PendingHandler(int startPc, int endPc, int handlerBlockId, int trampIdx, int catchStrIdx, int excReg) {
            this.startPc = startPc;
            this.endPc = endPc;
            this.handlerBlockId = handlerBlockId;
            this.trampIdx = trampIdx;
            this.catchStrIdx = catchStrIdx;
            this.excReg = excReg;
        }
    }
}
