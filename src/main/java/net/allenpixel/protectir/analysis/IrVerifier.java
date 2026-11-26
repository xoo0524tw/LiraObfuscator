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
        int n = ir.blocks.size();
        for (int i = 0; i < n; i++) {
            BasicBlock b = ir.blocks.get(i);
            if (b.id != i) throw fail(ir, "Non-dense block id " + b.id + " at index " + i);
            if (!b.terminator.op.isTerminator()) throw fail(ir, "Block " + i + " terminator is not a terminator op");
            if (i == 0 && b.isHandler) throw fail(ir, "Entry block 0 cannot be an exception handler");
            if (b.isHandler && b.exceptionValue == null) throw fail(ir, "Handler block " + i + " missing exceptionValue");
            if (!b.isHandler && b.exceptionValue != null) throw fail(ir, "Non-handler block " + i + " has exceptionValue");
        }

        // Build CFG predecessor lists and check successor bounds.
        List<Set<Integer>> preds = new ArrayList<>(n);
        for (int i = 0; i < n; i++) preds.add(new LinkedHashSet<>());
        for (BasicBlock b : ir.blocks) {
            verifyTerminatorTargets(ir, b, n);
            for (int s : b.normalSuccessors) {
                if (s < 0 || s >= n) throw fail(ir, "Invalid normal successor " + s + " in block " + b.id);
                preds.get(s).add(b.id);
            }
            for (int s : b.exceptionalSuccessors) {
                if (s < 0 || s >= n) throw fail(ir, "Invalid exceptional successor " + s + " in block " + b.id);
                if (!ir.blocks.get(s).isHandler) throw fail(ir, "Exceptional successor " + s + " is not a handler block");
                preds.get(s).add(b.id);
            }
        }

        // Compute immediate dominators via Cooper-Harvey-Kennedy iterative algorithm.
        int[] idom = computeIdoms(ir, preds);
        for (int i = 0; i < n; i++) {
            if (idom[i] == -1) throw fail(ir, "Unreachable block " + i + " remained in verified IR");
        }

        // Collect all value definitions and check uniqueness + policy provenance.
        Map<Integer, DefSite> defs = new HashMap<>();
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
                if (phi.op != IrOp.PHI) throw fail(ir, "Non-PHI in phis list of block " + b.id);
                if (phi.result == null) throw fail(ir, "PHI without result in block " + b.id);
                recordDef(ir, defs, phi.result, b.id, -1);
                verifyPolicy(ir, phi.policy, requiredMinimum, "phi " + phi.id);
            }
            for (int idx = 0; idx < b.instructions.size(); idx++) {
                Instruction insn = b.instructions.get(idx);
                if (insn.op == IrOp.PHI || insn.op.isTerminator()) {
                    throw fail(ir, "Illegal body op " + insn.op + " in block " + b.id);
                }
                if (insn.result != null) recordDef(ir, defs, insn.result, b.id, idx);
                verifyPolicy(ir, insn.policy, requiredMinimum, "insn " + insn.id);
            }
            verifyPolicy(ir, b.terminator.policy, requiredMinimum, "term b" + b.id);
        }

        // Verify PHI predecessors, dominance, typing, and exception sites.
        for (BasicBlock b : ir.blocks) {
            Set<Integer> blockPreds = preds.get(b.id);
            for (Instruction phi : b.phis) {
                if (phi.phiPredBlocks == null || phi.phiPredBlocks.length != phi.operands.size()) {
                    throw fail(ir, "PHI " + phi.id + " pred/operand count mismatch");
                }
                Set<Integer> seenPreds = new HashSet<>();
                for (int k = 0; k < phi.phiPredBlocks.length; k++) {
                    int pb = phi.phiPredBlocks[k];
                    Value op = phi.operands.get(k);
                    if (op == null) throw fail(ir, "Null operand in PHI " + phi.id + " from block " + pb);
                    if (!seenPreds.add(pb)) throw fail(ir, "Duplicate pred " + pb + " in PHI " + phi.id);
                    if (!blockPreds.contains(pb)) throw fail(ir, "PHI " + phi.id + " references non-predecessor " + pb);
                    if (op.type != phi.result.type) {
                        throw fail(ir, "PHI " + phi.id + " type mismatch: expected " + phi.result.type + ", got " + op.type);
                    }
                    checkDominatesBlock(ir, idom, defs, op, pb, "PHI " + phi.id);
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

        return new VerifiedIr(ir, ir.irHash);
    }

    private static void verifyTerminatorTargets(IrMethod ir, BasicBlock b, int n) {
        Instruction t = b.terminator;
        switch (t.op) {
            case GOTO:
                if (t.targets == null || t.targets.length != 1) throw fail(ir, "GOTO requires 1 target");
                checkTargetInSuccs(ir, b, t.targets[0], n);
                break;
            case IF_ZERO: case IF_ICMP: case IF_ACMP: case IF_NULL: case IF_NONNULL:
                if (t.targets == null || t.targets.length != 2) throw fail(ir, t.op + " requires 2 targets");
                checkTargetInSuccs(ir, b, t.targets[0], n);
                checkTargetInSuccs(ir, b, t.targets[1], n);
                break;
            case SWITCH:
                if (t.targets == null || t.switchKeys == null || t.targets.length != t.switchKeys.length + 1)
                    throw fail(ir, "SWITCH targets/keys mismatch");
                for (int target : t.targets) checkTargetInSuccs(ir, b, target, n);
                break;
            case RETURN_VOID: case RETURN_VAL: case THROW:
                if (!b.normalSuccessors.isEmpty()) throw fail(ir, t.op + " block cannot have normal successors");
                break;
            default:
                throw fail(ir, "Unknown terminator " + t.op);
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
                for (Value op : ops) if (op.type != IrType.I32) throw fail(ir, "MULTI_NEW_ARRAY dim must be I32");
                break;
            case BALOAD: case CALOAD: case SALOAD: case IALOAD:
                requireRes(ir, insn, IrType.I32); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case LALOAD: requireRes(ir, insn, IrType.I64); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case FALOAD: requireRes(ir, insn, IrType.F32); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case DALOAD: requireRes(ir, insn, IrType.F64); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case AALOAD: requireRes(ir, insn, IrType.REF); requireOpTypes(ir, insn, IrType.REF, IrType.I32); break;
            case BASTORE: case CASTORE: case SASTORE: case IASTORE:
                requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.I32); break;
            case LASTORE: requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.I64); break;
            case FASTORE: requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.F32); break;
            case DASTORE: requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.F64); break;
            case AASTORE: requireOpTypes(ir, insn, IrType.REF, IrType.I32, IrType.REF); break;
            case IF_ZERO: case SWITCH: requireOpTypes(ir, insn, IrType.I32); break;
            case IF_ICMP: requireOpTypes(ir, insn, IrType.I32, IrType.I32); break;
            case IF_ACMP: requireOpTypes(ir, insn, IrType.REF, IrType.REF); break;
            case IF_NULL: case IF_NONNULL: case THROW: requireOpTypes(ir, insn, IrType.REF); break;
            case RETURN_VOID:
                requireOps(ir, insn, 0);
                if (ir.returnType != IrType.VOID) throw fail(ir, "RETURN_VOID in non-void method");
                break;
            case RETURN_VAL:
                requireOpTypes(ir, insn, ir.returnType); break;
            case GETSTATIC: requireRes(ir, insn, IrType.fromDescriptor(insn.desc)); requireOps(ir, insn, 0); break;
            case PUTSTATIC: requireOpTypes(ir, insn, IrType.fromDescriptor(insn.desc)); break;
            case GETFIELD: requireRes(ir, insn, IrType.fromDescriptor(insn.desc)); requireOpTypes(ir, insn, IrType.REF); break;
            case PUTFIELD: requireOpTypes(ir, insn, IrType.REF, IrType.fromDescriptor(insn.desc)); break;
            case INVOKE_VIRTUAL: case INVOKE_SPECIAL: case INVOKE_STATIC: case INVOKE_INTERFACE: {
                IrType ret = IrType.returnTypeOf(insn.desc);
                if (ret == IrType.VOID) {
                    if (r != null) throw fail(ir, "Void invoke has non-null result");
                } else {
                    requireRes(ir, insn, ret);
                }
                break;
            }
            case COPY:
                if (r == null || ops.size() != 1 || ops.get(0).type != r.type)
                    throw fail(ir, "COPY type mismatch");
                break;
            case GOTO: requireOps(ir, insn, 0); break;
            default: break;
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
        if (defs.put(v.id, new DefSite(blockId, insnIndex)) != null) {
            throw fail(ir, "Duplicate SSA definition for value v" + v.id);
        }
    }

    private static void checkDominatesInsn(IrMethod ir, int[] idom, Map<Integer, DefSite> defs,
                                           Value v, int useBlock, int useIdx, String where) {
        DefSite d = defs.get(v.id);
        if (d == null) throw fail(ir, "Use of undefined value v" + v.id + " at " + where);
        if (d.blockId == useBlock) {
            if (d.insnIndex >= useIdx) throw fail(ir, "Value v" + v.id + " used before definition at " + where);
            return;
        }
        if (!dominates(idom, d.blockId, useBlock)) {
            throw fail(ir, "Definition of v" + v.id + " in b" + d.blockId + " does not dominate use in b" + useBlock + " (" + where + ")");
        }
    }

    private static void checkDominatesBlock(IrMethod ir, int[] idom, Map<Integer, DefSite> defs,
                                            Value v, int predBlock, String where) {
        DefSite d = defs.get(v.id);
        if (d == null) throw fail(ir, "PHI uses undefined value v" + v.id + " at " + where);
        if (!dominates(idom, d.blockId, predBlock)) {
            throw fail(ir, "Definition of v" + v.id + " in b" + d.blockId + " does not dominate PHI pred b" + predBlock + " (" + where + ")");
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
        // Reverse postorder via DFS from entry block 0.
        boolean[] visited = new boolean[n];
        List<Integer> post = new ArrayList<>(n);
        dfs(ir, 0, visited, post);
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

    private static void dfs(IrMethod ir, int b, boolean[] visited, List<Integer> post) {
        if (visited[b]) return;
        visited[b] = true;
        BasicBlock bb = ir.blocks.get(b);
        for (int s : bb.normalSuccessors) dfs(ir, s, visited, post);
        for (int s : bb.exceptionalSuccessors) dfs(ir, s, visited, post);
        post.add(b);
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

    private static final class DefSite {
        final int blockId, insnIndex;
        DefSite(int blockId, int insnIndex) { this.blockId = blockId; this.insnIndex = insnIndex; }
    }
}
