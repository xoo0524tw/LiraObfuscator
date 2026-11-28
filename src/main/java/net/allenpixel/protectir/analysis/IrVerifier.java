package net.allenpixel.protectir.analysis;

import net.allenpixel.protectir.backend.VerifiedIr;
import net.allenpixel.protectir.model.*;

import java.util.*;

/**
 * Strict SSA IR verifier (02-IR-and-Compiler.md section 4).
 * Checks block structure, terminators, PHI predecessor completeness, operand typing,
 * SSA dominance (via Cooper-Harvey-Kennedy dominator tree), exception-site consistency,
 * and non-downgrading policy provenance.
 */
public final class IrVerifier {
    /** Unforgeable capability seal issued exclusively by IrVerifier. */
    public static final class Seal {
        private Seal() {}
    }
    private static final Seal SEAL = new Seal();

    private IrVerifier() {}

    public static VerifiedIr verify(IrMethod ir) {
        return verify(ir, null);
    }

    public static VerifiedIr verify(IrMethod ir, PolicyMetadata requiredMinimum) {
        Objects.requireNonNull(ir, "ir");
        if (ir.formatVersion != IrMethod.FORMAT_VERSION) {
            throw fail(ir, "Unsupported IR format version: " + ir.formatVersion);
        }
        if (ir.blocks.isEmpty()) {
            throw fail(ir, "IR method has zero basic blocks");
        }
        // Verify parameter list matches descriptor + isStatic.
        List<IrType> descParams = IrType.paramTypesOf(ir.identity.descriptor);
        if (!descParams.equals(ir.paramTypes)) {
            throw fail(ir, "ir.paramTypes does not match descriptor " + ir.identity.descriptor);
        }
        if (IrType.returnTypeOf(ir.identity.descriptor) != ir.returnType) {
            throw fail(ir, "ir.returnType does not match descriptor " + ir.identity.descriptor);
        }
        int expectedParamCount = ir.paramTypes.size() + (ir.isStatic ? 0 : 1);
        if (ir.params.size() != expectedParamCount) {
            throw fail(ir, "ir.params count mismatch: expected " + expectedParamCount + ", got " + ir.params.size());
        }
        int pOff = 0;
        if (!ir.isStatic) {
            if (ir.params.get(0).type != IrType.REF) throw fail(ir, "Receiver param 0 must be REF");
            pOff = 1;
        }
        for (int i = 0; i < ir.paramTypes.size(); i++) {
            if (ir.params.get(pOff + i).type != ir.paramTypes.get(i)) {
                throw fail(ir, "Param " + (pOff + i) + " type mismatch: expected "
                        + ir.paramTypes.get(i) + ", got " + ir.params.get(pOff + i).type);
            }
        }
        for (PolicyMetadata del : ir.deletionLedger) {
            verifyPolicy(ir, del, requiredMinimum, "deletionLedger");
        }

        int n = ir.blocks.size();
        for (int i = 0; i < n; i++) {
            BasicBlock b = ir.blocks.get(i);
            if (b.id != i) throw fail(ir, "Non-dense block id " + b.id + " at index " + i);
            if (!b.terminator.op.isTerminator()) throw fail(ir, "Block " + i + " terminator is not a terminator op");
            if (b.terminator.result != null) throw fail(ir, "Block " + i + " terminator cannot define a value");
            if (i == 0 && b.isHandler) throw fail(ir, "Entry block 0 cannot be an exception handler");
            if (b.isHandler && b.exceptionValue == null) throw fail(ir, "Handler block " + i + " missing exceptionValue");
            if (b.isHandler && b.exceptionValue.type != IrType.REF) throw fail(ir, "Handler block " + i + " exceptionValue must be REF");
            if (!b.isHandler && b.exceptionValue != null) throw fail(ir, "Non-handler block " + i + " has exceptionValue");
        }

        // Build CFG predecessor lists and check successor bounds + bidirectional equivalence.
        List<Set<Integer>> preds = new ArrayList<>(n);
        for (int i = 0; i < n; i++) preds.add(new LinkedHashSet<>());
        // Map (predBlock, handlerBlock) -> min instruction index in predBlock that can throw to handlerBlock.
        Map<Long, Integer> minThrowIdxByEdge = new HashMap<>();
        for (BasicBlock b : ir.blocks) {
            verifyTerminatorTargets(ir, b, n);
            for (int s : b.normalSuccessors) {
                if (s < 0 || s >= n) throw fail(ir, "Invalid normal successor " + s + " in block " + b.id);
                preds.get(s).add(b.id);
            }
            Set<Integer> actualExcHandlers = new LinkedHashSet<>();
            for (int idx = 0; idx < b.instructions.size(); idx++) {
                Instruction insn = b.instructions.get(idx);
                if (insn.exceptionSite != null) {
                    for (ExceptionSite.HandlerEdge he : insn.exceptionSite.handlers) {
                        actualExcHandlers.add(he.handlerBlockId);
                        long edgeKey = (((long) b.id) << 32) | (he.handlerBlockId & 0xFFFFFFFFL);
                        minThrowIdxByEdge.merge(edgeKey, idx, Math::min);
                    }
                }
            }
            if (b.terminator.exceptionSite != null) {
                int termIdx = b.instructions.size();
                for (ExceptionSite.HandlerEdge he : b.terminator.exceptionSite.handlers) {
                    actualExcHandlers.add(he.handlerBlockId);
                    long edgeKey = (((long) b.id) << 32) | (he.handlerBlockId & 0xFFFFFFFFL);
                    minThrowIdxByEdge.merge(edgeKey, termIdx, Math::min);
                }
            }
            for (int s : b.exceptionalSuccessors) {
                if (s < 0 || s >= n) throw fail(ir, "Invalid exceptional successor " + s + " in block " + b.id);
                if (!ir.blocks.get(s).isHandler) throw fail(ir, "Exceptional successor " + s + " is not a handler block");
                if (!actualExcHandlers.contains(s)) {
                    throw fail(ir, "Ghost exceptional successor " + s + " in block " + b.id + " without ExceptionSite");
                }
                preds.get(s).add(b.id);
            }
            for (int h : actualExcHandlers) {
                if (!b.exceptionalSuccessors.contains(h)) {
                    throw fail(ir, "ExceptionSite handler " + h + " missing from block " + b.id + " exceptionalSuccessors");
                }
            }
        }
        if (!preds.get(0).isEmpty()) {
            throw fail(ir, "Entry block 0 cannot have predecessors: " + preds.get(0));
        }

        // Compute immediate dominators via Cooper-Harvey-Kennedy iterative algorithm.
        int[] idom = computeIdoms(ir, preds);
        for (int i = 0; i < n; i++) {
            if (idom[i] == -1) throw fail(ir, "Unreachable block " + i + " remained in verified IR");
        }

        // Collect all value definitions and check uniqueness + policy provenance.
        Map<Integer, DefSite> defs = new HashMap<>();
        Set<Integer> seenInsnIds = new HashSet<>();
        for (Value p : ir.params) {
            recordDef(ir, defs, p, 0, -2);
            verifyPolicy(ir, p.policy, requiredMinimum, "param " + p.id);
        }
        for (BasicBlock b : ir.blocks) {
            if (b.exceptionValue != null) {
                recordDef(ir, defs, b.exceptionValue, b.id, -2);
                verifyPolicy(ir, b.exceptionValue.policy, requiredMinimum, "handlerExc b" + b.id);
            }
            for (Instruction phi : b.phis) {
                if (!seenInsnIds.add(phi.id)) throw fail(ir, "Duplicate instruction id " + phi.id);
                if (phi.op != IrOp.PHI) throw fail(ir, "Non-PHI in phis list of block " + b.id);
                if (phi.result == null) throw fail(ir, "PHI without result in block " + b.id);
                recordDef(ir, defs, phi.result, b.id, -1);
                verifyPolicy(ir, phi.policy, requiredMinimum, "phi " + phi.id);
                verifyPolicy(ir, phi.result.policy, requiredMinimum, "phi result v" + phi.result.id);
            }
            for (int idx = 0; idx < b.instructions.size(); idx++) {
                Instruction insn = b.instructions.get(idx);
                if (!seenInsnIds.add(insn.id)) throw fail(ir, "Duplicate instruction id " + insn.id);
                if (insn.op == IrOp.PHI || insn.op == IrOp.PARAM || insn.op.isTerminator()) {
                    throw fail(ir, "Illegal body op " + insn.op + " in block " + b.id);
                }
                if (insn.result != null) {
                    recordDef(ir, defs, insn.result, b.id, idx);
                    verifyPolicy(ir, insn.result.policy, requiredMinimum, "insn result v" + insn.result.id);
                }
                verifyPolicy(ir, insn.policy, requiredMinimum, "insn " + insn.id);
            }
            if (!seenInsnIds.add(b.terminator.id)) throw fail(ir, "Duplicate instruction id " + b.terminator.id);
            verifyPolicy(ir, b.terminator.policy, requiredMinimum, "term b" + b.id);
        }

        // Verify PHI predecessors, dominance, typing, and exception sites.
        for (BasicBlock b : ir.blocks) {
            Set<Integer> blockPreds = preds.get(b.id);
            for (Instruction phi : b.phis) {
                if (!phi.hasPhiPredBlocks() || phi.phiPredCount() != phi.operands.size()) {
                    throw fail(ir, "PHI " + phi.id + " pred/operand count mismatch");
                }
                Set<Integer> seenPreds = new HashSet<>();
                for (int k = 0; k < phi.phiPredCount(); k++) {
                    int pb = phi.phiPredAt(k);
                    Value op = phi.operands.get(k);
                    if (op == null) throw fail(ir, "Null operand in PHI " + phi.id + " from block " + pb);
                    if (!seenPreds.add(pb)) throw fail(ir, "Duplicate pred " + pb + " in PHI " + phi.id);
                    if (!blockPreds.contains(pb)) throw fail(ir, "PHI " + phi.id + " references non-predecessor " + pb);
                    if (op.type != phi.result.type) {
                        throw fail(ir, "PHI " + phi.id + " type mismatch: expected " + phi.result.type + ", got " + op.type);
                    }
                    checkDominatesBlock(ir, idom, defs, op, pb, b, minThrowIdxByEdge, "PHI " + phi.id);
                }
                if (seenPreds.size() != blockPreds.size()) {
                    throw fail(ir, "PHI " + phi.id + " in block " + b.id + " missing predecessors: expected "
                            + blockPreds + ", got " + seenPreds);
                }
            }
            for (int idx = 0; idx < b.instructions.size(); idx++) {
                Instruction insn = b.instructions.get(idx);
                for (Value op : insn.operands) {
                    checkDominatesInsn(ir, idom, defs, op, b.id, idx, "insn " + insn.id);
                }
                verifyTypes(ir, insn);
                verifyExceptionSite(ir, b, insn);
            }
            Instruction term = b.terminator;
            for (Value op : term.operands) {
                checkDominatesInsn(ir, idom, defs, op, b.id, Integer.MAX_VALUE, "term b" + b.id);
            }
            verifyTypes(ir, term);
            verifyExceptionSite(ir, b, term);
        }

        return new VerifiedIr(ir, ir.irHash, SEAL);
    }

    private static void verifyTerminatorTargets(IrMethod ir, BasicBlock b, int n) {
        Instruction t = b.terminator;
        Set<Integer> expected = new LinkedHashSet<>();
        switch (t.op) {
            case GOTO:
                if (!t.hasTargets() || t.targetCount() != 1) throw fail(ir, "GOTO requires 1 target");
                checkTargetInSuccs(ir, b, t.targetAt(0), n);
                expected.add(t.targetAt(0));
                break;
            case IF_ZERO: case IF_ICMP: case IF_ACMP: case IF_NULL: case IF_NONNULL:
                if (!t.hasTargets() || t.targetCount() != 2) throw fail(ir, t.op + " requires 2 targets");
                checkTargetInSuccs(ir, b, t.targetAt(0), n);
                checkTargetInSuccs(ir, b, t.targetAt(1), n);
                expected.add(t.targetAt(0));
                expected.add(t.targetAt(1));
                break;
            case SWITCH:
                if (!t.hasTargets() || !t.hasSwitchKeys() || t.targetCount() != t.switchKeyCount() + 1)
                    throw fail(ir, "SWITCH targets/keys mismatch");
                for (int i = 0; i < t.targetCount(); i++) {
                    int target = t.targetAt(i);
                    checkTargetInSuccs(ir, b, target, n);
                    expected.add(target);
                }
                break;
            case RETURN_VOID: case RETURN_VAL: case THROW:
                if (!b.normalSuccessors.isEmpty()) throw fail(ir, t.op + " block cannot have normal successors");
                break;
            default:
                throw fail(ir, "Unknown terminator " + t.op);
        }
        for (int s : b.normalSuccessors) {
            if (!expected.contains(s)) {
                throw fail(ir, "Ghost normal successor " + s + " in block " + b.id + " not referenced by " + t.op);
            }
        }
    }

    private static void checkTargetInSuccs(IrMethod ir, BasicBlock b, int target, int n) {
        if (target < 0 || target >= n || !b.normalSuccessors.contains(target)) {
            throw fail(ir, "Terminator target " + target + " missing from normalSuccessors of block " + b.id);
        }
    }

    private static void verifyExceptionSite(IrMethod ir, BasicBlock b, Instruction insn) {
        if (insn.exceptionSite != null) {
            if (!insn.mayThrow()) throw fail(ir, "Non-throwing insn " + insn.id + " carries ExceptionSite");
            for (ExceptionSite.HandlerEdge he : insn.exceptionSite.handlers) {
                if (!b.exceptionalSuccessors.contains(he.handlerBlockId)) {
                    throw fail(ir, "ExceptionSite handler " + he.handlerBlockId + " missing from block " + b.id);
                }
            }
        }
    }

    private static void verifyPolicy(IrMethod ir, PolicyMetadata pol, PolicyMetadata req, String where) {
        if (pol == null) throw fail(ir, "Missing PolicyMetadata at " + where);
        if (pol.allowedBackends.isEmpty()) throw fail(ir, "Empty allowedBackends at " + where);
        if (req != null && !pol.satisfiesMinimum(req)) {
            throw fail(ir, "Policy downgrade detected at " + where);
        }
    }

    private static void verifyTypes(IrMethod ir, Instruction insn) {
        List<Value> ops = insn.operands;
        Value r = insn.result;
        switch (insn.op) {
            case CONST_I32: requireRes(ir, insn, IrType.I32); requireOps(ir, insn, 0); break;
            case CONST_I64: requireRes(ir, insn, IrType.I64); requireOps(ir, insn, 0); break;
            case CONST_F32: requireRes(ir, insn, IrType.F32); requireOps(ir, insn, 0); break;
            case CONST_F64: requireRes(ir, insn, IrType.F64); requireOps(ir, insn, 0); break;
            case CONST_NULL: case CONST_STRING: case CONST_CLASS: case NEW_OBJECT:
                requireRes(ir, insn, IrType.REF); requireOps(ir, insn, 0); break;
            case IADD: case ISUB: case IMUL: case IDIV: case IREM:
            case ISHL: case ISHR: case IUSHR: case IAND: case IOR: case IXOR:
                requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.I32, IrType.I32); break;
            case LADD: case LSUB: case LMUL: case LDIV: case LREM: case LAND: case LOR: case LXOR:
                requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.I64, IrType.I64); break;
            case LSHL: case LSHR: case LUSHR:
                requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.I64, IrType.I32); break;
            case FADD: case FSUB: case FMUL: case FDIV: case FREM:
                requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.F32, IrType.F32); break;
            case DADD: case DSUB: case DMUL: case DDIV: case DREM:
                requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.F64, IrType.F64); break;
            case INEG: case I2B: case I2C: case I2S:
                requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.I32); break;
            case LNEG: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.I64); break;
            case FNEG: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.F32); break;
            case DNEG: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.F64); break;
            case I2L: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.I32); break;
            case I2F: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.I32); break;
            case I2D: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.I32); break;
            case L2I: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.I64); break;
            case L2F: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.I64); break;
            case L2D: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.I64); break;
            case F2I: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.F32); break;
            case F2L: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.F32); break;
            case F2D: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.F32); break;
            case D2I: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.F64); break;
            case D2L: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.F64); break;
            case D2F: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.F64); break;
            case LCMP: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.I64, IrType.I64); break;
            case FCMPL: case FCMPG: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.F32, IrType.F32); break;
            case DCMPL: case DCMPG: requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.F64, IrType.F64); break;
            case ARRAY_LENGTH: case INSTANCEOF:
                requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.REF); break;
            case CHECKCAST: requireRes(ir, insn, IrType.REF); requireOpTypes(ir, insn, IrType.REF); break;
            case NEW_PRIM_ARRAY: case NEW_REF_ARRAY:
                requireRes(ir, insn, IrType.REF); requireOpTypes(ir, insn, IrType.I32); break;
            case MULTI_NEW_ARRAY:
                requireRes(ir, insn, IrType.REF);
                if (insn.intArg < 1 || ops.size() != insn.intArg) {
                    throw fail(ir, "MULTI_NEW_ARRAY dim count mismatch: intArg=" + insn.intArg + ", ops=" + ops.size());
                }
                for (Value op : ops) if (op.type != IrType.I32) throw fail(ir, "MULTI_NEW_ARRAY dim must be I32");
                break;
            case BALOAD: case CALOAD: case SALOAD: case IALOAD:
                requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case LALOAD: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case FALOAD: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case DALOAD: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case AALOAD: requireRes(ir, insn, IrType.REF); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case BASTORE: case CASTORE: case SASTORE: case IASTORE:
                requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.I32); break;
            case LASTORE: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.I64); break;
            case FASTORE: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.F32); break;
            case DASTORE: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.F64); break;
            case AASTORE: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.REF); break;
            case IF_ZERO:
                requireVoidRes(ir, insn);
                if (insn.cond == null) throw fail(ir, "IF_ZERO missing condition");
                requireOpTypes(ir, insn, IrType.I32);
                break;
            case SWITCH:
                requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.I32); break;
            case IF_ICMP:
                requireVoidRes(ir, insn);
                if (insn.cond == null) throw fail(ir, "IF_ICMP missing condition");
                requireOpTypes(ir, insn, IrType.I32, IrType.I32);
                break;
            case IF_ACMP:
                requireVoidRes(ir, insn);
                if (insn.cond != Instruction.Cond.EQ && insn.cond != Instruction.Cond.NE) {
                    throw fail(ir, "IF_ACMP requires EQ or NE condition, got " + insn.cond);
                }
                requireOpTypes(ir, insn, IrType.REF, IrType.REF);
                break;
            case IF_NULL: case IF_NONNULL: case THROW:
                requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF); break;
            case RETURN_VOID:
                requireVoidRes(ir, insn);
                requireOps(ir, insn, 0);
                if (ir.returnType != IrType.VOID) throw fail(ir, "RETURN_VOID in non-void method");
                break;
            case RETURN_VAL:
                requireVoidRes(ir, insn);
                requireOpTypes(ir, insn, ir.returnType); break;
            case GETSTATIC: requireRes(ir, insn, IrType.fromDescriptor(insn.desc)); requireOps(ir, insn, 0); break;
            case PUTSTATIC: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.fromDescriptor(insn.desc)); break;
            case GETFIELD: requireRes(ir, insn, IrType.fromDescriptor(insn.desc)); requireOpTypes(ir, insn, IrType.REF); break;
            case PUTFIELD: requireVoidRes(ir, insn); requireOpTypes(ir, insn, IrType.REF, IrType.fromDescriptor(insn.desc)); break;
            case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE: {
                List<IrType> ptypes = IrType.paramTypesOf(insn.desc);
                boolean hasRecv = insn.op != IrOp.INVOKE_STATIC;
                int expectedOps = ptypes.size() + (hasRecv ? 1 : 0);
                requireOps(ir, insn, expectedOps);
                int idx = 0;
                if (hasRecv) {
                    if (ops.get(0).type != IrType.REF) {
                        throw fail(ir, insn.op + " receiver must be REF, got " + ops.get(0).type);
                    }
                    idx = 1;
                }
                for (int k = 0; k < ptypes.size(); k++) {
                    if (ops.get(idx + k).type != ptypes.get(k)) {
                        throw fail(ir, insn.op + " argument " + k + " expected " + ptypes.get(k)
                                + ", got " + ops.get(idx + k).type);
                    }
                }
                IrType ret = IrType.returnTypeOf(insn.desc);
                if (ret == IrType.VOID) {
                    requireVoidRes(ir, insn);
                } else {
                    requireRes(ir, insn, ret);
                }
                break;
            }
            case COPY:
                if (r == null || ops.size() != 1 || ops.get(0).type != r.type)
                    throw fail(ir, "COPY type mismatch");
                break;
            case GOTO: requireVoidRes(ir, insn); requireOps(ir, insn, 0); break;
            default: throw fail(ir, "Unsupported/unverified IR op: " + insn.op);
        }
    }

    private static void requireVoidRes(IrMethod ir, Instruction insn) {
        if (insn.result != null) {
            throw fail(ir, insn.op + " must not define a result, got " + insn.result);
        }
    }

    private static void requireRes(IrMethod ir, Instruction insn, IrType expected) {
        if (insn.result == null || insn.result.type != expected) {
            throw fail(ir, insn.op + " result mismatch: expected " + expected + ", got " + insn.result);
        }
    }

    private static void requireOps(IrMethod ir, Instruction insn, int count) {
        if (insn.operands.size() != count) {
            throw fail(ir, insn.op + " expected " + count + " operands, got " + insn.operands.size());
        }
    }

    private static void requireOpTypes(IrMethod ir, Instruction insn, IrType... expected) {
        requireOps(ir, insn, expected.length);
        for (int i = 0; i < expected.length; i++) {
            if (insn.operands.get(i).type != expected[i]) {
                throw fail(ir, insn.op + " operand " + i + " expected " + expected[i]
                        + ", got " + insn.operands.get(i).type);
            }
        }
    }

    private static void recordDef(IrMethod ir, Map<Integer, DefSite> defs, Value v, int blockId, int insnIndex) {
        if (defs.put(v.id, new DefSite(v, blockId, insnIndex)) != null) {
            throw fail(ir, "Duplicate SSA definition for value v" + v.id);
        }
    }

    private static DefSite requireDefinition(IrMethod ir, Map<Integer, DefSite> defs, Value operand, String where) {
        DefSite site = defs.get(operand.id);
        if (site == null) throw fail(ir, "Use of undefined value v" + operand.id + " at " + where);

        Value definition = site.value;
        if (operand != definition && (operand.type != definition.type
                || !Objects.equals(operand.refVerifierType, definition.refVerifierType)
                || operand.uninitialized != definition.uninitialized
                || operand.uninitializedNewId != definition.uninitializedNewId
                || !samePolicy(operand.policy, definition.policy))) {
            throw fail(ir, "Operand " + operand + " does not match its SSA definition " + definition + " at " + where);
        }
        return site;
    }

    private static boolean samePolicy(PolicyMetadata a, PolicyMetadata b) {
        return a == b || (a.minimumProtection == b.minimumProtection
                && a.policyDomain.equals(b.policyDomain)
                && a.originPcs.equals(b.originPcs)
                && a.policyDeps.equals(b.policyDeps)
                && a.allowedBackends.equals(b.allowedBackends)
                && a.obligations.equals(b.obligations));
    }

    private static void checkDominatesInsn(IrMethod ir, int[] idom, Map<Integer, DefSite> defs,
                                           Value v, int useBlock, int useIdx, String where) {
        DefSite d = requireDefinition(ir, defs, v, where);
        if (d.blockId == useBlock) {
            if (d.insnIndex >= useIdx) throw fail(ir, "Value v" + v.id + " used before definition at " + where);
            return;
        }
        if (!dominates(idom, d.blockId, useBlock)) {
            throw fail(ir, "Definition of v" + v.id + " in b" + d.blockId + " does not dominate use in b" + useBlock + " (" + where + ")");
        }
    }

    private static void checkDominatesBlock(IrMethod ir, int[] idom, Map<Integer, DefSite> defs,
                                            Value v, int predBlock, BasicBlock targetBlock,
                                            Map<Long, Integer> minThrowIdxByEdge, String where) {
        DefSite d = requireDefinition(ir, defs, v, where);
        if (!dominates(idom, d.blockId, predBlock)) {
            throw fail(ir, "Definition of v" + v.id + " in b" + d.blockId + " does not dominate PHI pred b" + predBlock + " (" + where + ")");
        }
        if (targetBlock.isHandler && d.blockId == predBlock) {
            long edgeKey = (((long) predBlock) << 32) | (targetBlock.id & 0xFFFFFFFFL);
            Integer minThrowIdx = minThrowIdxByEdge.get(edgeKey);
            if (minThrowIdx != null && d.insnIndex >= minThrowIdx) {
                throw fail(ir, "Handler PHI value v" + v.id + " defined at insn " + d.insnIndex
                        + " does not precede throwing insn " + minThrowIdx + " in b" + predBlock + " (" + where + ")");
            }
        }
    }

    private static boolean dominates(int[] idom, int a, int b) {
        int cur = b;
        while (cur != a) {
            if (cur == 0 || cur == -1) return false;
            cur = idom[cur];
        }
        return true;
    }

    private static int[] computeIdoms(IrMethod ir, List<Set<Integer>> preds) {
        int n = ir.blocks.size();
        // Iterative reverse postorder via explicit DFS stack from entry block 0 (stack-safe on large CFGs).
        boolean[] visited = new boolean[n];
        List<Integer> post = new ArrayList<>(n);
        int[] stackNode = new int[n];
        int[] stackNext = new int[n];
        int sp = 0;
        visited[0] = true;
        stackNode[0] = 0;
        stackNext[0] = 0;
        sp = 1;
        while (sp > 0) {
            int cur = stackNode[sp - 1];
            BasicBlock bb = ir.blocks.get(cur);
            int normSize = bb.normalSuccessors.size();
            int total = normSize + bb.exceptionalSuccessors.size();
            int idx = stackNext[sp - 1];
            if (idx < total) {
                stackNext[sp - 1] = idx + 1;
                int succ = idx < normSize ? bb.normalSuccessors.get(idx) : bb.exceptionalSuccessors.get(idx - normSize);
                if (!visited[succ]) {
                    visited[succ] = true;
                    stackNode[sp] = succ;
                    stackNext[sp] = 0;
                    sp++;
                }
            } else {
                sp--;
                post.add(cur);
            }
        }
        Collections.reverse(post);
        int[] rpoNum = new int[n];
        Arrays.fill(rpoNum, -1);
        for (int i = 0; i < post.size(); i++) rpoNum[post.get(i)] = i;

        int[] idom = new int[n];
        Arrays.fill(idom, -1);
        idom[0] = 0;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int b : post) {
                if (b == 0) continue;
                int newIdom = -1;
                for (int p : preds.get(b)) {
                    if (idom[p] != -1) {
                        newIdom = (newIdom == -1) ? p : intersect(idom, rpoNum, p, newIdom);
                    }
                }
                if (newIdom != -1 && idom[b] != newIdom) {
                    idom[b] = newIdom;
                    changed = true;
                }
            }
        }
        return idom;
    }

    private static int intersect(int[] idom, int[] rpoNum, int b1, int b2) {
        int f1 = b1, f2 = b2;
        while (f1 != f2) {
            while (rpoNum[f1] > rpoNum[f2]) f1 = idom[f1];
            while (rpoNum[f2] > rpoNum[f1]) f2 = idom[f2];
        }
        return f1;
    }

    private static IllegalStateException fail(IrMethod ir, String msg) {
        return new IllegalStateException("IR verification failed for " + ir.identity.key() + ": " + msg);
    }

    private record DefSite(Value value, int blockId, int insnIndex) {}
}
