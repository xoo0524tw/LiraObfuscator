package net.allenpixel.protectir.frontend;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.classfile.SignaturePolymorphic;
import net.allenpixel.obfuscator.nativetool.contract.ConversionReport;
import net.allenpixel.obfuscator.nativetool.serialize.Descriptor;
import net.allenpixel.protectir.model.*;

import java.util.*;

/**
 * Frontend translating verified JVM bytecode (ClassFile.Member) into typed SSA IR.
 * Preserves exact original bytecode PCs, ordered exception handlers, category-2 stack
 * manipulation, uninitialized object lifecycles, and monotonic policy provenance.
 */
public final class BytecodeToIr {
    private BytecodeToIr() {}

    public static IrMethod lift(ClassFile cf, ClassFile.Member member) {
        return lift(cf, member, null);
    }

    public static IrMethod lift(ClassFile cf, ClassFile.Member member, PolicyMetadata basePolicy) {
        String owner = cf.className();
        String name = member.name(cf);
        String desc = member.desc(cf);
        String idKey = owner + "#" + name + "#" + desc;
        if ("<init>".equals(name)) {
            throw new CapabilityRejected("native", idKey, "UNSUPPORTED_STRUCTURE", "Constructors (<init>) are unsupported in ProtectIR");
        }
        if (member.code == null || member.code.code == null || member.code.code.length == 0) {
            throw new CapabilityRejected("native", idKey, "NO_BODY", "Method has no Code attribute");
        }
        ClassFile.CodeAttr ca = member.code;
        if (ca.maxStack > 256 || ca.maxLocals > 256) {
            throw new CapabilityRejected("native", idKey, "SLOT_LIMIT", "Method exceeds 256 stack/local slots");
        }
        boolean isStatic = (member.access & ClassFile.ACC_STATIC) != 0;
        String bodyHash = ConversionReport.hash(ca.code);
        MethodIdentity identity = new MethodIdentity(owner, name, desc, member.access, bodyHash);
        PolicyMetadata rootPolicy = basePolicy != null ? basePolicy : PolicyMetadata.defaultPerformance(-1);

        // 1. Decode every bytecode instruction and validate bounds / supported opcodes.
        byte[] code = ca.code;
        Map<Integer, DecodedInsn> insnByPc = new TreeMap<>();
        List<DecodedInsn> allInsns = new ArrayList<>();
        decodeAll(cf, idKey, code, insnByPc, allInsns);

        // 2. Validate exception table entries.
        for (ClassFile.ExcEntry ex : ca.exceptions) {
            if (ex.startPc < 0 || ex.endPc <= ex.startPc || ex.endPc > code.length
                    || !insnByPc.containsKey(ex.startPc) || !insnByPc.containsKey(ex.handlerPc)
                    || (ex.endPc < code.length && !insnByPc.containsKey(ex.endPc))) {
                throw new CapabilityRejected("native", idKey, "INVALID_BYTECODE",
                        "Invalid exception table bounds [" + ex.startPc + "," + ex.endPc + ")->" + ex.handlerPc);
            }
        }

        // 3. Identify block leaders (normal and handler blocks are separated by (pc, isHandler)).
        Set<Integer> normalLeaders = new TreeSet<>();
        Set<Integer> handlerLeaders = new TreeSet<>();
        normalLeaders.add(0);
        for (ClassFile.ExcEntry ex : ca.exceptions) {
            normalLeaders.add(ex.startPc);
            if (ex.endPc < code.length) normalLeaders.add(ex.endPc);
            handlerLeaders.add(ex.handlerPc);
        }
        for (DecodedInsn di : allInsns) {
            if (di.isBranchOrTerm) {
                for (int t : di.branchTargets) {
                    if (!insnByPc.containsKey(t)) {
                        throw new CapabilityRejected("native", idKey, "INVALID_BYTECODE",
                                "Branch target not an instruction boundary: " + t);
                    }
                    normalLeaders.add(t);
                }
                if (di.nextPc < code.length) normalLeaders.add(di.nextPc);
            }
            // Split immediately after any may-throw instruction inside a try range so every
            // exceptional edge exits a block with one exact local-variable snapshot.
            if (di.mayThrow && hasActiveHandler(ca.exceptions, di.pc) && di.nextPc < code.length) {
                normalLeaders.add(di.nextPc);
            }
        }

        // 4. Construct raw CFG block descriptors.
        List<RawBlock> rawBlocks = new ArrayList<>();
        Map<Long, Integer> blockIdMap = new HashMap<>(); // key = (((long)pc) << 1) | (isHandler ? 1 : 0)
        for (int pc : normalLeaders) {
            int bid = rawBlocks.size();
            blockIdMap.put(blockKey(pc, false), bid);
            rawBlocks.add(new RawBlock(bid, pc, false));
        }
        for (int pc : handlerLeaders) {
            int bid = rawBlocks.size();
            blockIdMap.put(blockKey(pc, true), bid);
            rawBlocks.add(new RawBlock(bid, pc, true));
        }
        for (RawBlock rb : rawBlocks) {
            populateRawBlock(rb, insnByPc, normalLeaders, ca.exceptions, blockIdMap, code.length);
            resolveHandlers(rb, cf);
        }

        // 5. Parse method parameters and initialize entry state.
        List<IrType> paramTypes = new ArrayList<>();
        int[] paramKinds = Descriptor.paramKinds(desc);
        for (int pk : paramKinds) paramTypes.add(kindToIrType(pk));
        IrType returnType = IrType.returnTypeOf(desc);

        SlotState entryState = new SlotState(ca.maxLocals, ca.maxStack);
        int localCursor = 0;
        if (!isStatic) {
            entryState.locals[localCursor++] = SlotType.ref(owner);
        }
        for (IrType pt : paramTypes) {
            entryState.locals[localCursor] = SlotType.of(pt);
            localCursor += pt.jvmSlots;
        }
        if (localCursor > ca.maxLocals) {
            throw new CapabilityRejected("native", idKey, "INVALID_BYTECODE", "Parameters exceed maxLocals");
        }

        // 6. Forward worklist dataflow to compute reachable blocks and exact entry types.
        SlotState[] entryStates = new SlotState[rawBlocks.size()];
        boolean[] reachable = new boolean[rawBlocks.size()];
        Deque<Integer> worklist = new ArrayDeque<>();
        int entryBlockId = blockIdMap.get(blockKey(0, false));
        entryStates[entryBlockId] = entryState.copy();
        reachable[entryBlockId] = true;
        worklist.add(entryBlockId);

        while (!worklist.isEmpty()) {
            int bid = worklist.removeFirst();
            RawBlock rb = rawBlocks.get(bid);
            SlotState cur = entryStates[bid].copy();
            for (DecodedInsn di : rb.insns) {
                // Exceptional edge fires BEFORE the instruction commits its result.
                if (di.mayThrow && !rb.handlerEdges.isEmpty()) {
                    for (ExceptionSite.HandlerEdge he : rb.handlerEdges) {
                        SlotState hIn = new SlotState(ca.maxLocals, ca.maxStack);
                        System.arraycopy(cur.locals, 0, hIn.locals, 0, ca.maxLocals);
                        hIn.push(SlotType.ref(he.catchType != null ? he.catchType : "java/lang/Throwable"));
                        if (mergeInto(entryStates, reachable, he.handlerBlockId, hIn, idKey)) {
                            worklist.addLast(he.handlerBlockId);
                        }
                    }
                }
                stepType(cf, di, cur, idKey);
            }
            for (int succ : rb.normalSuccessors) {
                if (mergeInto(entryStates, reachable, succ, cur, idKey)) {
                    worklist.addLast(succ);
                }
            }
        }

        // 7. Remap reachable raw blocks to dense SSA block IDs (0..N-1, entry = 0).
        // If any reachable block jumps back to PC 0 (entryBlockId), insert a zero-predecessor
        // synthetic pre-header Block 0 so PC 0 receives proper entry PHIs for loop variables.
        boolean pc0HasPred = false;
        for (RawBlock rb : rawBlocks) {
            if (!reachable[rb.id]) continue;
            for (int succ : rb.normalSuccessors) {
                if (succ == entryBlockId) { pc0HasPred = true; break; }
            }
            if (pc0HasPred) break;
        }
        int[] oldToNew = new int[rawBlocks.size()];
        Arrays.fill(oldToNew, -1);
        List<RawBlock> liveBlocks = new ArrayList<>();
        if (pc0HasPred) {
            RawBlock preHeader = new RawBlock(-1, 0, false);
            preHeader.normalSuccessors.add(entryBlockId);
            liveBlocks.add(preHeader);
            oldToNew[entryBlockId] = 1;
            liveBlocks.add(rawBlocks.get(entryBlockId));
        } else {
            oldToNew[entryBlockId] = 0;
            liveBlocks.add(rawBlocks.get(entryBlockId));
        }
        for (RawBlock rb : rawBlocks) {
            if (rb.id != entryBlockId && reachable[rb.id]) {
                oldToNew[rb.id] = liveBlocks.size();
                liveBlocks.add(rb);
            }
        }

        // Record unreachable original PCs in deletion ledger (O(N)).
        Set<Integer> livePcs = new HashSet<>(allInsns.size() * 2);
        for (RawBlock rb : liveBlocks) {
            for (DecodedInsn rdi : rb.insns) livePcs.add(rdi.pc);
        }
        List<PolicyMetadata> deletionLedger = new ArrayList<>();
        for (DecodedInsn di : allInsns) {
            if (!livePcs.contains(di.pc)) {
                deletionLedger.add(policyForPc(rootPolicy, di.pc));
            }
        }

        // 8. Allocate SSA Value IDs, parameters, handler exception values, and block entry PHI placeholders.
        int nBlocks = liveBlocks.size();
        IdGen ids = new IdGen();
        List<Value> irParams = new ArrayList<>();
        Value[] entryLocalVals = new Value[ca.maxLocals];
        int pCursor = 0;
        if (!isStatic) {
            Value self = Value.ref(ids.nextVal(), owner, policyForPc(rootPolicy, 0));
            irParams.add(self);
            entryLocalVals[pCursor++] = self;
        }
        for (IrType pt : paramTypes) {
            Value pv = pt == IrType.REF
                    ? Value.ref(ids.nextVal(), "java/lang/Object", policyForPc(rootPolicy, 0))
                    : Value.primitive(ids.nextVal(), pt, policyForPc(rootPolicy, 0));
            irParams.add(pv);
            entryLocalVals[pCursor] = pv;
            pCursor += pt.jvmSlots;
        }

        // For each block > 0, allocate PHI placeholders for live entry locals and entry stack slots.
        PhiSlot[][] localPhis = new PhiSlot[nBlocks][ca.maxLocals];
        PhiSlot[][] stackPhis = new PhiSlot[nBlocks][];
        Value[] handlerExcVals = new Value[nBlocks];

        for (int newId = 0; newId < nBlocks; newId++) {
            if (newId == 0) continue;
            RawBlock rb = liveBlocks.get(newId);
            SlotState st = entryStates[rb.id];
            PolicyMetadata bPol = policyForPc(rootPolicy, rb.entryPc);
            if (rb.isHandler) {
                handlerExcVals[newId] = Value.ref(ids.nextVal(), "java/lang/Throwable", bPol);
            }
            for (int li = 0; li < ca.maxLocals; li++) {
                SlotType lt = st.locals[li];
                if (lt != null) {
                    Value v = makeSlotValue(ids.nextVal(), lt, bPol);
                    localPhis[newId][li] = new PhiSlot(ids.nextInsn(), v, rb.entryPc, bPol);
                }
            }
            if (!rb.isHandler) {
                stackPhis[newId] = new PhiSlot[st.sp];
                for (int si = 0; si < st.sp; si++) {
                    SlotType stype = st.stack[si];
                    Value v = makeSlotValue(ids.nextVal(), stype, bPol);
                    stackPhis[newId][si] = new PhiSlot(ids.nextInsn(), v, rb.entryPc, bPol);
                }
            } else {
                stackPhis[newId] = new PhiSlot[0];
            }
        }

        // 10. Lower each block's bytecode instructions to SSA instructions and record outgoing PHI arguments.
        List<List<Instruction>> blockBodies = new ArrayList<>(nBlocks);
        Instruction[] blockTerms = new Instruction[nBlocks];
        List<List<Integer>> blockNormSuccs = new ArrayList<>(nBlocks);
        List<List<Integer>> blockExcSuccs = new ArrayList<>(nBlocks);

        for (int newId = 0; newId < nBlocks; newId++) {
            RawBlock rb = liveBlocks.get(newId);
            Value[] locals = new Value[ca.maxLocals];
            Deque<Value> stack = new ArrayDeque<>();
            if (newId == 0) {
                System.arraycopy(entryLocalVals, 0, locals, 0, ca.maxLocals);
            } else {
                for (int li = 0; li < ca.maxLocals; li++) {
                    if (localPhis[newId][li] != null) locals[li] = localPhis[newId][li].result;
                }
                if (rb.isHandler) {
                    stack.push(handlerExcVals[newId]);
                } else {
                    for (PhiSlot ps : stackPhis[newId]) stack.push(ps.result);
                }
            }

            List<Instruction> body = new ArrayList<>();
            List<ExceptionSite.HandlerEdge> remappedHandlers = new ArrayList<>();
            LinkedHashSet<Integer> excSuccSet = new LinkedHashSet<>();
            for (ExceptionSite.HandlerEdge he : rb.handlerEdges) {
                int hNew = oldToNew[he.handlerBlockId];
                remappedHandlers.add(new ExceptionSite.HandlerEdge(he.catchType, hNew, he.startPc, he.endPc, he.handlerPc));
                excSuccSet.add(hNew);
            }

            Instruction term = null;
            for (DecodedInsn di : rb.insns) {
                PolicyMetadata pol = policyForPc(rootPolicy, di.pc);
                ExceptionSite exSite = (di.mayThrow && !remappedHandlers.isEmpty())
                        ? new ExceptionSite(di.pc, remappedHandlers) : null;
                if (exSite != null) {
                    // Populate handler local PHIs with state BEFORE this throwing instruction executes.
                    for (int hNew : excSuccSet) {
                        for (int li = 0; li < ca.maxLocals; li++) {
                            PhiSlot lp = localPhis[hNew][li];
                            if (lp != null) lp.addIncoming(newId, locals[li]);
                        }
                    }
                }
                term = emitSsaInsn(cf, di, pol, exSite, ids, locals, stack, body, oldToNew, blockIdMap, idKey);
            }

            if (term == null) {
                // Fall-through to nextPc block.
                int fallOld = rb.normalSuccessors.get(0);
                int fallNew = oldToNew[fallOld];
                int lastPc = rb.insns.isEmpty() ? rb.entryPc : rb.insns.get(rb.insns.size() - 1).pc;
                term = Instruction.builder(ids.nextInsn(), IrOp.GOTO, lastPc, policyForPc(rootPolicy, lastPc))
                        .targets(fallNew).build();
            }

            // Populate normal successor PHIs with exit locals & stack.
            List<Integer> normSuccs = new ArrayList<>();
            LinkedHashSet<Integer> uniqueNormSuccs = new LinkedHashSet<>();
            for (int succOld : rb.normalSuccessors) {
                int succNew = oldToNew[succOld];
                if (uniqueNormSuccs.add(succNew)) normSuccs.add(succNew);
            }
            Value[] stackArr = stackToArray(stack);
            for (int succNew : normSuccs) {
                for (int li = 0; li < ca.maxLocals; li++) {
                    PhiSlot lp = localPhis[succNew][li];
                    if (lp != null) lp.addIncoming(newId, locals[li]);
                }
                PhiSlot[] sPhis = stackPhis[succNew];
                if (sPhis != null) {
                    for (int si = 0; si < sPhis.length; si++) {
                        sPhis[si].addIncoming(newId, stackArr[si]);
                    }
                }
            }

            blockBodies.add(body);
            blockTerms[newId] = term;
            blockNormSuccs.add(normSuccs);
            blockExcSuccs.add(new ArrayList<>(excSuccSet));
        }

        // 11. Materialize PHI instructions and prune dead (unused) PHIs via backwards liveness.
        List<List<Instruction>> blockPhis = new ArrayList<>(nBlocks);
        for (int newId = 0; newId < nBlocks; newId++) {
            List<Instruction> phis = new ArrayList<>();
            if (newId > 0) {
                for (int li = 0; li < ca.maxLocals; li++) {
                    if (localPhis[newId][li] != null) phis.add(localPhis[newId][li].toInstruction());
                }
                if (stackPhis[newId] != null) {
                    for (PhiSlot ps : stackPhis[newId]) phis.add(ps.toInstruction());
                }
            }
            blockPhis.add(phis);
        }
        pruneUnusedPhis(blockPhis, blockBodies, blockTerms);

        // 12. Assemble final immutable BasicBlocks & IrMethod.
        List<BasicBlock> finalBlocks = new ArrayList<>(nBlocks);
        for (int newId = 0; newId < nBlocks; newId++) {
            RawBlock rb = liveBlocks.get(newId);
            finalBlocks.add(new BasicBlock(
                    newId, rb.entryPc, rb.isHandler, handlerExcVals[newId],
                    blockPhis.get(newId), blockBodies.get(newId), blockTerms[newId],
                    blockNormSuccs.get(newId), blockExcSuccs.get(newId)));
        }

        return new IrMethod(identity, isStatic, paramTypes, returnType, irParams,
                finalBlocks, ids.valCount(), deletionLedger);
    }

    private static void pruneUnusedPhis(List<List<Instruction>> blockPhis,
                                        List<List<Instruction>> blockBodies,
                                        Instruction[] blockTerms) {
        Set<Integer> used = new HashSet<>();
        for (List<Instruction> body : blockBodies) {
            for (Instruction insn : body) {
                for (Value op : insn.operands) used.add(op.id);
            }
        }
        for (Instruction term : blockTerms) {
            for (Value op : term.operands) used.add(op.id);
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (List<Instruction> phis : blockPhis) {
                for (Instruction phi : phis) {
                    if (used.contains(phi.result.id)) {
                        for (Value op : phi.operands) {
                            if (used.add(op.id)) changed = true;
                        }
                    }
                }
            }
        }
        for (List<Instruction> phis : blockPhis) {
            phis.removeIf(phi -> !used.contains(phi.result.id));
        }
    }

    private static Value[] stackToArray(Deque<Value> stack) {
        Value[] arr = new Value[stack.size()];
        int i = arr.length - 1;
        for (Value v : stack) arr[i--] = v;
        return arr;
    }

    private static Value makeSlotValue(int valId, SlotType st, PolicyMetadata pol) {
        if (st.uninitialized) return Value.uninitRef(valId, st.refType, st.newPc, pol);
        if (st.type == IrType.REF) return Value.ref(valId, st.refType, pol);
        return Value.primitive(valId, st.type, pol);
    }

    private static PolicyMetadata policyForPc(PolicyMetadata root, int pc) {
        Set<Integer> pcs = new TreeSet<>(root.originPcs);
        if (pc >= 0) pcs.add(pc);
        return new PolicyMetadata(pcs, root.policyDomain, root.policyDeps,
                root.minimumProtection, root.allowedBackends, root.obligations);
    }

    private static long blockKey(int pc, boolean isHandler) {
        return (((long) pc) << 1) | (isHandler ? 1L : 0L);
    }

    private static boolean hasActiveHandler(List<ClassFile.ExcEntry> exceptions, int pc) {
        for (ClassFile.ExcEntry ex : exceptions) {
            if (pc >= ex.startPc && pc < ex.endPc) return true;
        }
        return false;
    }

    private static void populateRawBlock(RawBlock rb, Map<Integer, DecodedInsn> insnByPc,
                                         Set<Integer> normalLeaders, List<ClassFile.ExcEntry> exceptions,
                                         Map<Long, Integer> blockIdMap, int codeLen) {
        int pc = rb.entryPc;
        boolean first = true;
        while (pc < codeLen) {
            if (!first && normalLeaders.contains(pc)) break;
            first = false;
            DecodedInsn di = insnByPc.get(pc);
            if (di == null) break;
            rb.insns.add(di);
            if (di.isBranchOrTerm) break;
            if (di.mayThrow && hasActiveHandler(exceptions, di.pc)) break;
            pc = di.nextPc;
        }
        // Build ordered active handler edges for this block (all insns share the same try ranges).
        if (!rb.insns.isEmpty()) {
            int samplePc = rb.insns.get(0).pc;
            boolean anyMayThrow = false;
            for (DecodedInsn di : rb.insns) if (di.mayThrow) { anyMayThrow = true; break; }
            if (anyMayThrow) {
                for (ClassFile.ExcEntry ex : exceptions) {
                    if (samplePc >= ex.startPc && samplePc < ex.endPc) {
                        int hBid = blockIdMap.get(blockKey(ex.handlerPc, true));
                        rb.handlerEntries.add(ex);
                        rb.handlerTargetIds.add(hBid);
                    }
                }
            }
            DecodedInsn last = rb.insns.get(rb.insns.size() - 1);
            if (last.isBranchOrTerm) {
                for (int t : last.branchTargets) {
                    rb.normalSuccessors.add(blockIdMap.get(blockKey(t, false)));
                }
                if (last.fallsThrough && last.nextPc < codeLen) {
                    rb.normalSuccessors.add(blockIdMap.get(blockKey(last.nextPc, false)));
                }
            } else if (last.nextPc < codeLen) {
                rb.normalSuccessors.add(blockIdMap.get(blockKey(last.nextPc, false)));
            }
        }
        // Resolve catch type names lazily via cf? Better: pass cf or resolve right here.
    }

    // Overload with cf to populate handlerEdges directly.
    private static void resolveHandlers(RawBlock rb, ClassFile cf) {
        for (int i = 0; i < rb.handlerEntries.size(); i++) {
            ClassFile.ExcEntry ex = rb.handlerEntries.get(i);
            int hBid = rb.handlerTargetIds.get(i);
            String catchType = ex.catchType == 0 ? null : cf.refClass(ex.catchType);
            rb.handlerEdges.add(new ExceptionSite.HandlerEdge(catchType, hBid, ex.startPc, ex.endPc, ex.handlerPc));
        }
    }

    private static boolean mergeInto(SlotState[] entryStates, boolean[] reachable, int targetBid,
                                     SlotState incoming, String idKey) {
        if (!reachable[targetBid]) {
            entryStates[targetBid] = incoming.copy();
            reachable[targetBid] = true;
            return true;
        }
        SlotState cur = entryStates[targetBid];
        if (cur.sp != incoming.sp) {
            throw new CapabilityRejected("native", idKey, "INVALID_BYTECODE",
                    "Stack height mismatch at block " + targetBid + ": " + cur.sp + " vs " + incoming.sp);
        }
        boolean changed = false;
        for (int i = 0; i < cur.sp; i++) {
            SlotType a = cur.stack[i], b = incoming.stack[i];
            if (a.type != b.type) {
                throw new CapabilityRejected("native", idKey, "INVALID_BYTECODE",
                        "Stack type mismatch at block " + targetBid + " slot " + i);
            }
            if (a.uninitialized != b.uninitialized || (a.uninitialized && a.newPc != b.newPc)) {
                throw new CapabilityRejected("native", idKey, "UNSUPPORTED_STRUCTURE",
                        "Uninitialized object merge mismatch on stack at block " + targetBid);
            }
            if (a.type == IrType.REF && !a.uninitialized && !Objects.equals(a.refType, b.refType)
                    && !"java/lang/Object".equals(a.refType)) {
                cur.stack[i] = SlotType.ref("java/lang/Object");
                changed = true;
            }
        }
        for (int i = 0; i < cur.locals.length; i++) {
            SlotType a = cur.locals[i], b = incoming.locals[i];
            if (a == null) continue;
            if (b == null || a.type != b.type || a.uninitialized != b.uninitialized
                    || (a.uninitialized && a.newPc != b.newPc)) {
                cur.locals[i] = null;
                changed = true;
            } else if (a.type == IrType.REF && !a.uninitialized && !Objects.equals(a.refType, b.refType)
                    && !"java/lang/Object".equals(a.refType)) {
                cur.locals[i] = SlotType.ref("java/lang/Object");
                changed = true;
            }
        }
        return changed;
    }

    private static void decodeAll(ClassFile cf, String idKey, byte[] code,
                                  Map<Integer, DecodedInsn> byPc, List<DecodedInsn> out) {
        int pc = 0;
        while (pc < code.length) {
            int raw = code[pc] & 0xFF;
            DecodedInsn di = new DecodedInsn();
            di.pc = pc;
            di.op = raw;
            int size;
            if (raw == 0xC4) { // wide
                if (pc + 2 >= code.length) throw bad(idKey, "Truncated wide at " + pc);
                int sub = code[pc + 1] & 0xFF;
                di.op = sub;
                di.wide = true;
                if (sub == 0x84) {
                    if (pc + 6 > code.length) throw bad(idKey, "Truncated wide iinc");
                    di.arg1 = u2(code, pc + 2);
                    di.arg2 = (short) u2(code, pc + 4);
                    size = 6;
                } else if (sub == 0xA9) {
                    throw new CapabilityRejected("native", idKey, "UNSUPPORTED_STRUCTURE", "ret unsupported");
                } else if ((sub >= 0x15 && sub <= 0x19) || (sub >= 0x36 && sub <= 0x3A)) {
                    if (pc + 4 > code.length) throw bad(idKey, "Truncated wide load/store");
                    di.arg1 = u2(code, pc + 2);
                    size = 4;
                } else {
                    throw bad(idKey, "Invalid wide opcode: " + sub);
                }
            } else {
                switch (raw) {
                    case 0xA8: case 0xC9: case 0xA9:
                        throw new CapabilityRejected("native", idKey, "UNSUPPORTED_STRUCTURE", "jsr/ret unsupported");
                    case 0xBA:
                        throw new CapabilityRejected("native", idKey, "INVOKEDYNAMIC", "invokedynamic unsupported");
                    case 0xC2: case 0xC3:
                        throw new CapabilityRejected("native", idKey, "JVM_MONITOR", "monitorenter/monitorexit unsupported");
                    case 0x10: // bipush
                        requireBytes(code, pc, 2, idKey);
                        di.arg1 = code[pc + 1]; size = 2; break;
                    case 0x11: // sipush
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = (short) u2(code, pc + 1); size = 3; break;
                    case 0x12: // ldc
                        requireBytes(code, pc, 2, idKey);
                        di.arg1 = code[pc + 1] & 0xFF; size = 2;
                        validateLdc(cf, di.arg1, false, idKey);
                        di.mayThrow = isLdcMayThrow(cf, di.arg1);
                        break;
                    case 0x13: case 0x14: // ldc_w / ldc2_w
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = u2(code, pc + 1); size = 3;
                        validateLdc(cf, di.arg1, raw == 0x14, idKey);
                        di.mayThrow = isLdcMayThrow(cf, di.arg1);
                        break;
                    case 0x15: case 0x16: case 0x17: case 0x18: case 0x19:
                    case 0x36: case 0x37: case 0x38: case 0x39: case 0x3A:
                        requireBytes(code, pc, 2, idKey);
                        di.arg1 = code[pc + 1] & 0xFF; size = 2; break;
                    case 0x84: // iinc
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = code[pc + 1] & 0xFF;
                        di.arg2 = code[pc + 2];
                        size = 3; break;
                    case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E:
                    case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4:
                    case 0xA5: case 0xA6: case 0xC6: case 0xC7:
                        requireBytes(code, pc, 3, idKey);
                        di.branchTargets = new int[]{ pc + (short) u2(code, pc + 1) };
                        di.isBranchOrTerm = true;
                        di.fallsThrough = true;
                        size = 3; break;
                    case 0xA7: // goto
                        requireBytes(code, pc, 3, idKey);
                        di.branchTargets = new int[]{ pc + (short) u2(code, pc + 1) };
                        di.isBranchOrTerm = true;
                        size = 3; break;
                    case 0xC8: // goto_w
                        requireBytes(code, pc, 5, idKey);
                        di.branchTargets = new int[]{ pc + s4(code, pc + 1) };
                        di.isBranchOrTerm = true;
                        size = 5; break;
                    case 0xAA: { // tableswitch
                        int p = (pc + 4) & ~3;
                        if (p + 12 > code.length) throw bad(idKey, "Truncated tableswitch");
                        int def = pc + s4(code, p);
                        int low = s4(code, p + 4);
                        int high = s4(code, p + 8);
                        if (high < low || (long) high - low > 65536) throw bad(idKey, "Invalid tableswitch range");
                        int count = high - low + 1;
                        if (p + 12 + count * 4 > code.length) throw bad(idKey, "Truncated tableswitch entries");
                        di.switchKeys = new int[count];
                        di.branchTargets = new int[count + 1];
                        di.branchTargets[0] = def;
                        for (int k = 0; k < count; k++) {
                            di.switchKeys[k] = low + k;
                            di.branchTargets[k + 1] = pc + s4(code, p + 12 + k * 4);
                        }
                        di.isBranchOrTerm = true;
                        size = p + 12 + count * 4 - pc;
                        break;
                    }
                    case 0xAB: { // lookupswitch
                        int p = (pc + 4) & ~3;
                        if (p + 8 > code.length) throw bad(idKey, "Truncated lookupswitch");
                        int def = pc + s4(code, p);
                        int npairs = s4(code, p + 4);
                        if (npairs < 0 || npairs > 65536 || p + 8 + npairs * 8 > code.length)
                            throw bad(idKey, "Invalid lookupswitch npairs");
                        di.switchKeys = new int[npairs];
                        di.branchTargets = new int[npairs + 1];
                        di.branchTargets[0] = def;
                        for (int k = 0; k < npairs; k++) {
                            di.switchKeys[k] = s4(code, p + 8 + k * 8);
                            di.branchTargets[k + 1] = pc + s4(code, p + 12 + k * 8);
                        }
                        di.isBranchOrTerm = true;
                        size = p + 8 + npairs * 8 - pc;
                        break;
                    }
                    case 0xAC: case 0xAD: case 0xAE: case 0xAF: case 0xB0: case 0xB1:
                        di.isBranchOrTerm = true;
                        di.branchTargets = new int[0];
                        size = 1; break;
                    case 0xBF: // athrow
                        di.isBranchOrTerm = true;
                        di.branchTargets = new int[0];
                        di.mayThrow = true;
                        size = 1; break;
                    case 0xB2: case 0xB3: case 0xB4: case 0xB5: // fields
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = u2(code, pc + 1);
                        validateField(cf, di.arg1, idKey);
                        di.mayThrow = true;
                        size = 3; break;
                    case 0xB6: case 0xB7: case 0xB8: // virtual, special, static
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = u2(code, pc + 1);
                        validateCall(cf, di.arg1, idKey);
                        di.mayThrow = true;
                        size = 3; break;
                    case 0xB9: // invokeinterface
                        requireBytes(code, pc, 5, idKey);
                        di.arg1 = u2(code, pc + 1);
                        validateCall(cf, di.arg1, idKey);
                        di.mayThrow = true;
                        size = 5; break;
                    case 0xBB: case 0xBD: case 0xC0: case 0xC1: // new, anewarray, checkcast, instanceof
                        requireBytes(code, pc, 3, idKey);
                        di.arg1 = u2(code, pc + 1);
                        validateClassRef(cf, di.arg1, idKey);
                        di.mayThrow = true;
                        size = 3; break;
                    case 0xBC: // newarray
                        requireBytes(code, pc, 2, idKey);
                        di.arg1 = code[pc + 1] & 0xFF;
                        di.mayThrow = true;
                        size = 2; break;
                    case 0xC5: // multianewarray
                        requireBytes(code, pc, 4, idKey);
                        di.arg1 = u2(code, pc + 1);
                        di.arg2 = code[pc + 3] & 0xFF;
                        validateClassRef(cf, di.arg1, idKey);
                        if (di.arg2 < 1) throw bad(idKey, "Invalid multianewarray dimensions: " + di.arg2);
                        di.mayThrow = true;
                        size = 4; break;
                    case 0x6C: case 0x6D: case 0x70: case 0x71: // idiv, ldiv, irem, lrem
                    case 0x2E: case 0x2F: case 0x30: case 0x31: case 0x32: case 0x33: case 0x34: case 0x35: // *aload
                    case 0x4F: case 0x50: case 0x51: case 0x52: case 0x53: case 0x54: case 0x55: case 0x56: // *astore
                    case 0xBE: // arraylength
                        di.mayThrow = true;
                        size = 1; break;
                    default:
                        size = 1; break;
                }
            }
            if (pc + size > code.length) throw bad(idKey, "Instruction overflows code at " + pc);
            di.nextPc = pc + size;
            byPc.put(pc, di);
            out.add(di);
            pc = di.nextPc;
        }
    }

    private static void requireBytes(byte[] code, int pc, int size, String idKey) {
        if (pc + size > code.length) throw bad(idKey, "Truncated instruction at pc " + pc);
    }

    private static void validateClassRef(ClassFile cf, int cpIdx, String idKey) {
        if (cpIdx <= 0 || cpIdx >= cf.cp.size() || cf.cp.get(cpIdx) == null || cf.cp.get(cpIdx).tag != Cp.CLASS) {
            throw bad(idKey, "Invalid class CP index: " + cpIdx);
        }
        int utfIdx = cf.cp.get(cpIdx).i1;
        if (utfIdx <= 0 || utfIdx >= cf.cp.size() || cf.cp.get(utfIdx) == null || cf.cp.get(utfIdx).tag != Cp.UTF8) {
            throw bad(idKey, "Invalid class name UTF8 index: " + utfIdx);
        }
    }

    private static void validateField(ClassFile cf, int cpIdx, String idKey) {
        if (cpIdx <= 0 || cpIdx >= cf.cp.size() || cf.cp.get(cpIdx) == null || cf.cp.get(cpIdx).tag != Cp.FIELDREF) {
            throw bad(idKey, "Invalid field CP index: " + cpIdx);
        }
        Cp ref = cf.cp.get(cpIdx);
        validateClassRef(cf, ref.i1, idKey);
        if (ref.i2 <= 0 || ref.i2 >= cf.cp.size() || cf.cp.get(ref.i2) == null || cf.cp.get(ref.i2).tag != Cp.NAMEANDTYPE) {
            throw bad(idKey, "Invalid field NameAndType index: " + ref.i2);
        }
    }

    private static void validateLdc(ClassFile cf, int cpIdx, boolean wide2, String idKey) {
        if (cpIdx <= 0 || cpIdx >= cf.cp.size() || cf.cp.get(cpIdx) == null) {
            throw bad(idKey, "Invalid CP index in ldc: " + cpIdx);
        }
        int tag = cf.cp.get(cpIdx).tag;
        if (wide2) {
            if (tag != Cp.LONG && tag != Cp.DOUBLE)
                throw new CapabilityRejected("native", idKey, "UNSUPPORTED_CONSTANT", "Unsupported ldc2_w tag " + tag);
        } else {
            if (tag != Cp.INT && tag != Cp.FLOAT && tag != Cp.STRING && tag != Cp.CLASS)
                throw new CapabilityRejected("native", idKey, "UNSUPPORTED_CONSTANT", "Unsupported ldc tag " + tag);
        }
    }

    private static boolean isLdcMayThrow(ClassFile cf, int cpIdx) {
        int tag = cf.cp.get(cpIdx).tag;
        return tag == Cp.CLASS || tag == Cp.STRING;
    }

    private static void validateCall(ClassFile cf, int cpIdx, String idKey) {
        if (cpIdx <= 0 || cpIdx >= cf.cp.size() || cf.cp.get(cpIdx) == null)
            throw bad(idKey, "Invalid call CP index: " + cpIdx);
        Cp ref = cf.cp.get(cpIdx);
        if (ref.tag != Cp.METHODREF && ref.tag != Cp.IFACEMETHODREF)
            throw bad(idKey, "Invalid call CP tag: " + ref.tag);
        validateClassRef(cf, ref.i1, idKey);
        if (ref.i2 <= 0 || ref.i2 >= cf.cp.size() || cf.cp.get(ref.i2) == null || cf.cp.get(ref.i2).tag != Cp.NAMEANDTYPE) {
            throw bad(idKey, "Invalid call NameAndType index: " + ref.i2);
        }
        String owner = cf.cp.get(cf.cp.get(ref.i1).i1).utf8Text();
        String name = cf.cp.get(cf.cp.get(ref.i2).i1).utf8Text();
        String desc = cf.cp.get(cf.cp.get(ref.i2).i2).utf8Text();
        if (SignaturePolymorphic.isCall(owner, name)) {
            throw new CapabilityRejected("native", idKey, "SIGNATURE_POLYMORPHIC",
                    "Signature-polymorphic call unsupported: " + owner + "." + name);
        }
        if (BytecodeGuard.isCallerSensitiveCall(owner, name, desc)) {
            throw new CapabilityRejected("native", idKey, "CALLER_SENSITIVE",
                    "Caller-sensitive call unsupported: " + owner + "." + name);
        }
    }

    // ---- Phase A abstract type step ----

    private static void stepType(ClassFile cf, DecodedInsn di, SlotState s, String idKey) {
        int op = di.op;
        if (op == 0x00) return; // nop
        if (op == 0x01) { s.push(SlotType.ref("java/lang/Object")); return; }
        if ((op >= 0x02 && op <= 0x08) || op == 0x10 || op == 0x11) { s.push(SlotType.I32); return; }
        if (op == 0x09 || op == 0x0A) { s.push(SlotType.I64); return; }
        if (op >= 0x0B && op <= 0x0D) { s.push(SlotType.F32); return; }
        if (op == 0x0E || op == 0x0F) { s.push(SlotType.F64); return; }
        if (op == 0x12 || op == 0x13 || op == 0x14) {
            int tag = cf.cp.get(di.arg1).tag;
            switch (tag) {
                case Cp.INT: s.push(SlotType.I32); break;
                case Cp.FLOAT: s.push(SlotType.F32); break;
                case Cp.LONG: s.push(SlotType.I64); break;
                case Cp.DOUBLE: s.push(SlotType.F64); break;
                case Cp.STRING: s.push(SlotType.ref("java/lang/String")); break;
                case Cp.CLASS: s.push(SlotType.ref("java/lang/Class")); break;
                default: throw bad(idKey, "Bad ldc tag " + tag);
            }
            return;
        }
        // loads
        if (op >= 0x1A && op <= 0x2D) {
            int idx = (op - 0x1A) & 3;
            SlotType lt = s.locals[idx];
            if (lt == null) throw bad(idKey, "Uninitialized local " + idx + " at pc " + di.pc);
            s.push(lt);
            return;
        }
        if (op >= 0x15 && op <= 0x19) {
            SlotType lt = s.locals[di.arg1];
            if (lt == null) throw bad(idKey, "Uninitialized local " + di.arg1 + " at pc " + di.pc);
            s.push(lt);
            return;
        }
        // stores
        if (op >= 0x3B && op <= 0x4E) {
            int idx = (op - 0x3B) & 3;
            SlotType v = s.pop();
            s.setLocal(idx, v);
            return;
        }
        if (op >= 0x36 && op <= 0x3A) {
            SlotType v = s.pop();
            s.setLocal(di.arg1, v);
            return;
        }
        if (op == 0x84) { // iinc
            if (s.locals[di.arg1] == null || s.locals[di.arg1].type != IrType.I32)
                throw bad(idKey, "iinc non-int local at pc " + di.pc);
            return;
        }
        // array loads
        if (op >= 0x2E && op <= 0x35) {
            s.pop(); s.pop();
            switch (op) {
                case 0x2E: case 0x33: case 0x34: case 0x35: s.push(SlotType.I32); break;
                case 0x2F: s.push(SlotType.I64); break;
                case 0x30: s.push(SlotType.F32); break;
                case 0x31: s.push(SlotType.F64); break;
                case 0x32: s.push(SlotType.ref("java/lang/Object")); break;
            }
            return;
        }
        // array stores
        if (op >= 0x4F && op <= 0x56) {
            s.pop(); s.pop(); s.pop();
            return;
        }
        // stack manipulation
        switch (op) {
            case 0x57: s.pop(); return;
            case 0x58: { SlotType v1 = s.pop(); if (!v1.type.isWide()) s.pop(); return; }
            case 0x59: { SlotType v1 = s.pop(); s.push(v1); s.push(v1); return; }
            case 0x5A: { SlotType v1 = s.pop(), v2 = s.pop(); s.push(v1); s.push(v2); s.push(v1); return; }
            case 0x5B: {
                SlotType v1 = s.pop(), v2 = s.pop();
                if (v2.type.isWide()) { s.push(v1); s.push(v2); s.push(v1); }
                else { SlotType v3 = s.pop(); s.push(v1); s.push(v3); s.push(v2); s.push(v1); }
                return;
            }
            case 0x5C: {
                SlotType v1 = s.pop();
                if (v1.type.isWide()) { s.push(v1); s.push(v1); }
                else { SlotType v2 = s.pop(); s.push(v2); s.push(v1); s.push(v2); s.push(v1); }
                return;
            }
            case 0x5D: {
                SlotType v1 = s.pop();
                if (v1.type.isWide()) { SlotType v2 = s.pop(); s.push(v1); s.push(v2); s.push(v1); }
                else { SlotType v2 = s.pop(), v3 = s.pop(); s.push(v2); s.push(v1); s.push(v3); s.push(v2); s.push(v1); }
                return;
            }
            case 0x5E: {
                SlotType v1 = s.pop();
                if (v1.type.isWide()) {
                    SlotType v2 = s.pop();
                    if (v2.type.isWide()) { s.push(v1); s.push(v2); s.push(v1); }
                    else { SlotType v3 = s.pop(); s.push(v1); s.push(v3); s.push(v2); s.push(v1); }
                } else {
                    SlotType v2 = s.pop(), v3 = s.pop();
                    if (v3.type.isWide()) { s.push(v2); s.push(v1); s.push(v3); s.push(v2); s.push(v1); }
                    else { SlotType v4 = s.pop(); s.push(v2); s.push(v1); s.push(v4); s.push(v3); s.push(v2); s.push(v1); }
                }
                return;
            }
            case 0x5F: { SlotType v1 = s.pop(), v2 = s.pop(); s.push(v1); s.push(v2); return; }
        }
        // binary arithmetic / shifts / bitwise
        if ((op >= 0x60 && op <= 0x73) || (op >= 0x78 && op <= 0x83)) {
            s.pop(); s.pop();
            int mod = op & 3;
            if (op >= 0x78) {
                s.push((op & 1) == 0 ? SlotType.I32 : SlotType.I64);
            } else {
                s.push(mod == 0 ? SlotType.I32 : mod == 1 ? SlotType.I64 : mod == 2 ? SlotType.F32 : SlotType.F64);
            }
            return;
        }
        // unary neg
        if (op >= 0x74 && op <= 0x77) {
            SlotType v = s.pop(); s.push(v); return;
        }
        // conversions
        switch (op) {
            case 0x85: case 0x8C: case 0x8F: s.pop(); s.push(SlotType.I64); return;
            case 0x86: case 0x89: case 0x90: s.pop(); s.push(SlotType.F32); return;
            case 0x87: case 0x8A: case 0x8D: s.pop(); s.push(SlotType.F64); return;
            case 0x88: case 0x8B: case 0x8E: case 0x91: case 0x92: case 0x93: s.pop(); s.push(SlotType.I32); return;
            case 0x94: case 0x95: case 0x96: case 0x97: case 0x98: s.pop(); s.pop(); s.push(SlotType.I32); return;
        }
        // branches / switches / returns / throw
        if ((op >= 0x99 && op <= 0x9E) || op == 0xC6 || op == 0xC7 || op == 0xAA || op == 0xAB) { s.pop(); return; }
        if (op >= 0x9F && op <= 0xA6) { s.pop(); s.pop(); return; }
        if (op == 0xA7 || op == 0xC8 || op == 0xB1) return;
        if ((op >= 0xAC && op <= 0xB0) || op == 0xBF) { s.pop(); return; }
        // fields
        if (op == 0xB2) { // getstatic
            String fd = memberDesc(cf, di.arg1);
            s.push(SlotType.of(IrType.fromDescriptor(fd)));
            return;
        }
        if (op == 0xB3) { s.pop(); return; } // putstatic
        if (op == 0xB4) { // getfield
            s.pop();
            String fd = memberDesc(cf, di.arg1);
            s.push(SlotType.of(IrType.fromDescriptor(fd)));
            return;
        }
        if (op == 0xB5) { s.pop(); s.pop(); return; } // putfield
        // invocations
        if (op == 0xB6 || op == 0xB7 || op == 0xB8 || op == 0xB9) {
            String mname = memberName(cf, di.arg1);
            String mdesc = memberDesc(cf, di.arg1);
            int[] pks = Descriptor.paramKinds(mdesc);
            for (int i = 0; i < pks.length; i++) s.pop();
            if (op != 0xB8) {
                SlotType recv = s.pop();
                if (op == 0xB7 && "<init>".equals(mname) && recv.uninitialized) {
                    int initPc = recv.newPc;
                    String initCls = recv.refType;
                    SlotType initialized = SlotType.ref(initCls);
                    for (int i = 0; i < s.sp; i++) {
                        if (s.stack[i].uninitialized && s.stack[i].newPc == initPc) s.stack[i] = initialized;
                    }
                    for (int i = 0; i < s.locals.length; i++) {
                        if (s.locals[i] != null && s.locals[i].uninitialized && s.locals[i].newPc == initPc)
                            s.locals[i] = initialized;
                    }
                }
            }
            IrType rt = IrType.returnTypeOf(mdesc);
            if (rt != IrType.VOID) s.push(SlotType.of(rt));
            return;
        }
        // object / array creation & checks
        switch (op) {
            case 0xBB: s.push(SlotType.uninit(cf.refClass(di.arg1), di.pc)); return;
            case 0xBC: s.pop(); s.push(SlotType.ref("[prim")); return;
            case 0xBD: {
                s.pop();
                String elem = cf.refClass(di.arg1);
                s.push(SlotType.ref(elem.startsWith("[") ? ("[" + elem) : ("[L" + elem + ";")));
                return;
            }
            case 0xBE: s.pop(); s.push(SlotType.I32); return;
            case 0xC0: s.pop(); s.push(SlotType.ref(cf.refClass(di.arg1))); return;
            case 0xC1: s.pop(); s.push(SlotType.I32); return;
            case 0xC5: {
                for (int i = 0; i < di.arg2; i++) s.pop();
                s.push(SlotType.ref(cf.refClass(di.arg1)));
                return;
            }
            default: throw bad(idKey, "Unhandled opcode 0x" + Integer.toHexString(op) + " at pc " + di.pc);
        }
    }

    // ---- Phase B SSA instruction emission ----

    private static Instruction emitSsaInsn(ClassFile cf, DecodedInsn di, PolicyMetadata pol,
                                           ExceptionSite exSite, IdGen ids, Value[] locals,
                                           Deque<Value> stack, List<Instruction> body,
                                           int[] oldToNew, Map<Long, Integer> blockIdMap, String idKey) {
        int op = di.op;
        if (op == 0x00) return null; // nop
        if (op == 0x01) { // aconst_null
            Value v = Value.ref(ids.nextVal(), "java/lang/Object", pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_NULL, di.pc, pol).result(v).build());
            stack.push(v); return null;
        }
        if ((op >= 0x02 && op <= 0x08) || op == 0x10 || op == 0x11) {
            int val = (op <= 0x08) ? (op - 0x03) : di.arg1;
            Value v = Value.primitive(ids.nextVal(), IrType.I32, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_I32, di.pc, pol).result(v).intArg(val).build());
            stack.push(v); return null;
        }
        if (op == 0x09 || op == 0x0A) {
            long val = (op == 0x09) ? 0L : 1L;
            Value v = Value.primitive(ids.nextVal(), IrType.I64, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_I64, di.pc, pol).result(v).longArg(val).build());
            stack.push(v); return null;
        }
        if (op >= 0x0B && op <= 0x0D) {
            float fv = op == 0x0B ? 0.0f : op == 0x0C ? 1.0f : 2.0f;
            Value v = Value.primitive(ids.nextVal(), IrType.F32, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_F32, di.pc, pol)
                    .result(v).intArg(Float.floatToRawIntBits(fv)).build());
            stack.push(v); return null;
        }
        if (op == 0x0E || op == 0x0F) {
            double dv = op == 0x0E ? 0.0 : 1.0;
            Value v = Value.primitive(ids.nextVal(), IrType.F64, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_F64, di.pc, pol)
                    .result(v).longArg(Double.doubleToRawLongBits(dv)).build());
            stack.push(v); return null;
        }
        if (op == 0x12 || op == 0x13 || op == 0x14) {
            Cp c = cf.cp.get(di.arg1);
            switch (c.tag) {
                case Cp.INT: {
                    Value v = Value.primitive(ids.nextVal(), IrType.I32, pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_I32, di.pc, pol)
                            .result(v).intArg((int) c.bits).build());
                    stack.push(v); return null;
                }
                case Cp.FLOAT: {
                    Value v = Value.primitive(ids.nextVal(), IrType.F32, pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_F32, di.pc, pol)
                            .result(v).intArg((int) c.bits).build());
                    stack.push(v); return null;
                }
                case Cp.LONG: {
                    Value v = Value.primitive(ids.nextVal(), IrType.I64, pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_I64, di.pc, pol)
                            .result(v).longArg(c.bits).build());
                    stack.push(v); return null;
                }
                case Cp.DOUBLE: {
                    Value v = Value.primitive(ids.nextVal(), IrType.F64, pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_F64, di.pc, pol)
                            .result(v).longArg(c.bits).build());
                    stack.push(v); return null;
                }
                case Cp.STRING: {
                    Value v = Value.ref(ids.nextVal(), "java/lang/String", pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_STRING, di.pc, pol)
                            .result(v).rawUtf8(cf.cp.get(c.i1).utf)
                            .effect(Effect.ALLOCATION, Effect.MAY_THROW).exceptionSite(exSite).build());
                    stack.push(v); return null;
                }
                case Cp.CLASS: {
                    Value v = Value.ref(ids.nextVal(), "java/lang/Class", pol);
                    body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_CLASS, di.pc, pol)
                            .result(v).typeOwner(cf.cp.get(c.i1).utf8Text())
                            .effect(Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                    stack.push(v); return null;
                }
                default: throw bad(idKey, "Bad ldc tag " + c.tag);
            }
        }
        // loads
        if (op >= 0x1A && op <= 0x2D) {
            int idx = (op - 0x1A) & 3;
            stack.push(locals[idx]); return null;
        }
        if (op >= 0x15 && op <= 0x19) {
            stack.push(locals[di.arg1]); return null;
        }
        // stores (JVMS 4.10.2.2: writing idx invalidates any wide value occupying [idx-1, idx])
        if (op >= 0x3B && op <= 0x4E) {
            int idx = (op - 0x3B) & 3;
            Value v = stack.pop();
            if (idx > 0 && locals[idx - 1] != null && locals[idx - 1].type.isWide()) locals[idx - 1] = null;
            locals[idx] = v;
            if (v.type.isWide() && idx + 1 < locals.length) locals[idx + 1] = null;
            return null;
        }
        if (op >= 0x36 && op <= 0x3A) {
            Value v = stack.pop();
            if (di.arg1 > 0 && locals[di.arg1 - 1] != null && locals[di.arg1 - 1].type.isWide()) locals[di.arg1 - 1] = null;
            locals[di.arg1] = v;
            if (v.type.isWide() && di.arg1 + 1 < locals.length) locals[di.arg1 + 1] = null;
            return null;
        }
        if (op == 0x84) { // iinc
            Value delta = Value.primitive(ids.nextVal(), IrType.I32, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.CONST_I32, di.pc, pol).result(delta).intArg(di.arg2).build());
            Value res = Value.primitive(ids.nextVal(), IrType.I32, pol);
            body.add(Instruction.builder(ids.nextInsn(), IrOp.IADD, di.pc, pol).result(res).operands(locals[di.arg1], delta).build());
            locals[di.arg1] = res;
            return null;
        }
        // stack manipulation (pure SSA value routing)
        switch (op) {
            case 0x57: stack.pop(); return null;
            case 0x58: { Value v1 = stack.pop(); if (!v1.type.isWide()) stack.pop(); return null; }
            case 0x59: { Value v1 = stack.pop(); stack.push(v1); stack.push(v1); return null; }
            case 0x5A: { Value v1 = stack.pop(), v2 = stack.pop(); stack.push(v1); stack.push(v2); stack.push(v1); return null; }
            case 0x5B: {
                Value v1 = stack.pop(), v2 = stack.pop();
                if (v2.type.isWide()) { stack.push(v1); stack.push(v2); stack.push(v1); }
                else { Value v3 = stack.pop(); stack.push(v1); stack.push(v3); stack.push(v2); stack.push(v1); }
                return null;
            }
            case 0x5C: {
                Value v1 = stack.pop();
                if (v1.type.isWide()) { stack.push(v1); stack.push(v1); }
                else { Value v2 = stack.pop(); stack.push(v2); stack.push(v1); stack.push(v2); stack.push(v1); }
                return null;
            }
            case 0x5D: {
                Value v1 = stack.pop();
                if (v1.type.isWide()) { Value v2 = stack.pop(); stack.push(v1); stack.push(v2); stack.push(v1); }
                else { Value v2 = stack.pop(), v3 = stack.pop(); stack.push(v2); stack.push(v1); stack.push(v3); stack.push(v2); stack.push(v1); }
                return null;
            }
            case 0x5E: {
                Value v1 = stack.pop();
                if (v1.type.isWide()) {
                    Value v2 = stack.pop();
                    if (v2.type.isWide()) { stack.push(v1); stack.push(v2); stack.push(v1); }
                    else { Value v3 = stack.pop(); stack.push(v1); stack.push(v3); stack.push(v2); stack.push(v1); }
                } else {
                    Value v2 = stack.pop(), v3 = stack.pop();
                    if (v3.type.isWide()) { stack.push(v2); stack.push(v1); stack.push(v3); stack.push(v2); stack.push(v1); }
                    else { Value v4 = stack.pop(); stack.push(v2); stack.push(v1); stack.push(v4); stack.push(v3); stack.push(v2); stack.push(v1); }
                }
                return null;
            }
            case 0x5F: { Value v1 = stack.pop(), v2 = stack.pop(); stack.push(v1); stack.push(v2); return null; }
        }
        // array loads
        if (op >= 0x2E && op <= 0x35) {
            Value idx = stack.pop(), arr = stack.pop();
            IrOp iop; IrType rt;
            switch (op) {
                case 0x2E: iop = IrOp.IALOAD; rt = IrType.I32; break;
                case 0x2F: iop = IrOp.LALOAD; rt = IrType.I64; break;
                case 0x30: iop = IrOp.FALOAD; rt = IrType.F32; break;
                case 0x31: iop = IrOp.DALOAD; rt = IrType.F64; break;
                case 0x32: iop = IrOp.AALOAD; rt = IrType.REF; break;
                case 0x33: iop = IrOp.BALOAD; rt = IrType.I32; break;
                case 0x34: iop = IrOp.CALOAD; rt = IrType.I32; break;
                default:   iop = IrOp.SALOAD; rt = IrType.I32; break;
            }
            Value res = rt == IrType.REF ? Value.ref(ids.nextVal(), "java/lang/Object", pol)
                    : Value.primitive(ids.nextVal(), rt, pol);
            body.add(Instruction.builder(ids.nextInsn(), iop, di.pc, pol)
                    .result(res).operands(arr, idx).effect(Effect.HEAP_READ, Effect.MAY_THROW)
                    .exceptionSite(exSite).build());
            stack.push(res); return null;
        }
        // array stores
        if (op >= 0x4F && op <= 0x56) {
            Value val = stack.pop(), idx = stack.pop(), arr = stack.pop();
            IrOp iop;
            switch (op) {
                case 0x4F: iop = IrOp.IASTORE; break;
                case 0x50: iop = IrOp.LASTORE; break;
                case 0x51: iop = IrOp.FASTORE; break;
                case 0x52: iop = IrOp.DASTORE; break;
                case 0x53: iop = IrOp.AASTORE; break;
                case 0x54: iop = IrOp.BASTORE; break;
                case 0x55: iop = IrOp.CASTORE; break;
                default:   iop = IrOp.SASTORE; break;
            }
            body.add(Instruction.builder(ids.nextInsn(), iop, di.pc, pol)
                    .operands(arr, idx, val).effect(Effect.HEAP_WRITE, Effect.MAY_THROW)
                    .exceptionSite(exSite).build());
            return null;
        }
        // arithmetic / bitwise / shifts
        if ((op >= 0x60 && op <= 0x73) || (op >= 0x78 && op <= 0x83)) {
            Value b = stack.pop(), a = stack.pop();
            IrOp iop = mapBinOp(op);
            IrType rt = binResultType(iop);
            Value res = Value.primitive(ids.nextVal(), rt, pol);
            Instruction.Builder ib = Instruction.builder(ids.nextInsn(), iop, di.pc, pol).result(res).operands(a, b);
            if (di.mayThrow) ib.effect(Effect.MAY_THROW).exceptionSite(exSite);
            body.add(ib.build());
            stack.push(res); return null;
        }
        if (op >= 0x74 && op <= 0x77) {
            Value a = stack.pop();
            IrOp iop = op == 0x74 ? IrOp.INEG : op == 0x75 ? IrOp.LNEG : op == 0x76 ? IrOp.FNEG : IrOp.DNEG;
            Value res = Value.primitive(ids.nextVal(), a.type, pol);
            body.add(Instruction.builder(ids.nextInsn(), iop, di.pc, pol).result(res).operands(a).build());
            stack.push(res); return null;
        }
        // conversions
        if (op >= 0x85 && op <= 0x93) {
            Value a = stack.pop();
            IrOp iop = mapConvOp(op);
            IrType rt = convResultType(iop);
            Value res = Value.primitive(ids.nextVal(), rt, pol);
            body.add(Instruction.builder(ids.nextInsn(), iop, di.pc, pol).result(res).operands(a).build());
            stack.push(res); return null;
        }
        // comparisons
        if (op >= 0x94 && op <= 0x98) {
            Value b = stack.pop(), a = stack.pop();
            IrOp iop = op == 0x94 ? IrOp.LCMP : op == 0x95 ? IrOp.FCMPL : op == 0x96 ? IrOp.FCMPG
                    : op == 0x97 ? IrOp.DCMPL : IrOp.DCMPG;
            Value res = Value.primitive(ids.nextVal(), IrType.I32, pol);
            body.add(Instruction.builder(ids.nextInsn(), iop, di.pc, pol).result(res).operands(a, b).build());
            stack.push(res); return null;
        }
        // branches & terminators
        if (op >= 0x99 && op <= 0x9E) {
            Value a = stack.pop();
            int tTrue = oldToNew[blockIdMap.get(blockKey(di.branchTargets[0], false))];
            int tFalse = oldToNew[blockIdMap.get(blockKey(di.nextPc, false))];
            return Instruction.builder(ids.nextInsn(), IrOp.IF_ZERO, di.pc, pol)
                    .operands(a).cond(condOf(op - 0x99)).targets(tTrue, tFalse).build();
        }
        if (op >= 0x9F && op <= 0xA4) {
            Value b = stack.pop(), a = stack.pop();
            int tTrue = oldToNew[blockIdMap.get(blockKey(di.branchTargets[0], false))];
            int tFalse = oldToNew[blockIdMap.get(blockKey(di.nextPc, false))];
            return Instruction.builder(ids.nextInsn(), IrOp.IF_ICMP, di.pc, pol)
                    .operands(a, b).cond(condOf(op - 0x9F)).targets(tTrue, tFalse).build();
        }
        if (op == 0xA5 || op == 0xA6) {
            Value b = stack.pop(), a = stack.pop();
            int tTrue = oldToNew[blockIdMap.get(blockKey(di.branchTargets[0], false))];
            int tFalse = oldToNew[blockIdMap.get(blockKey(di.nextPc, false))];
            return Instruction.builder(ids.nextInsn(), IrOp.IF_ACMP, di.pc, pol)
                    .operands(a, b).cond(op == 0xA5 ? Instruction.Cond.EQ : Instruction.Cond.NE)
                    .targets(tTrue, tFalse).build();
        }
        if (op == 0xC6 || op == 0xC7) {
            Value a = stack.pop();
            int tTrue = oldToNew[blockIdMap.get(blockKey(di.branchTargets[0], false))];
            int tFalse = oldToNew[blockIdMap.get(blockKey(di.nextPc, false))];
            return Instruction.builder(ids.nextInsn(), op == 0xC6 ? IrOp.IF_NULL : IrOp.IF_NONNULL, di.pc, pol)
                    .operands(a).targets(tTrue, tFalse).build();
        }
        if (op == 0xA7 || op == 0xC8) {
            int target = oldToNew[blockIdMap.get(blockKey(di.branchTargets[0], false))];
            return Instruction.builder(ids.nextInsn(), IrOp.GOTO, di.pc, pol).targets(target).build();
        }
        if (op == 0xAA || op == 0xAB) {
            Value key = stack.pop();
            int[] ts = new int[di.branchTargets.length];
            for (int i = 0; i < ts.length; i++) ts[i] = oldToNew[blockIdMap.get(blockKey(di.branchTargets[i], false))];
            return Instruction.builder(ids.nextInsn(), IrOp.SWITCH, di.pc, pol)
                    .operands(key).switchKeys(di.switchKeys).targets(ts).build();
        }
        if (op == 0xB1) {
            return Instruction.builder(ids.nextInsn(), IrOp.RETURN_VOID, di.pc, pol).build();
        }
        if (op >= 0xAC && op <= 0xB0) {
            Value v = stack.pop();
            return Instruction.builder(ids.nextInsn(), IrOp.RETURN_VAL, di.pc, pol).operands(v).build();
        }
        if (op == 0xBF) {
            Value ex = stack.pop();
            return Instruction.builder(ids.nextInsn(), IrOp.THROW, di.pc, pol)
                    .operands(ex).effect(Effect.MAY_THROW).exceptionSite(exSite).build();
        }
        // fields
        if (op == 0xB2 || op == 0xB3 || op == 0xB4 || op == 0xB5) {
            String fOwner = memberOwner(cf, di.arg1);
            String fName = memberName(cf, di.arg1);
            String fDesc = memberDesc(cf, di.arg1);
            if (op == 0xB2) {
                IrType ft = IrType.fromDescriptor(fDesc);
                Value res = ft == IrType.REF ? Value.ref(ids.nextVal(), fDesc, pol) : Value.primitive(ids.nextVal(), ft, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.GETSTATIC, di.pc, pol)
                        .result(res).member(fOwner, fName, fDesc, false)
                        .effect(Effect.HEAP_READ, Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res);
            } else if (op == 0xB3) {
                Value val = stack.pop();
                body.add(Instruction.builder(ids.nextInsn(), IrOp.PUTSTATIC, di.pc, pol)
                        .operands(val).member(fOwner, fName, fDesc, false)
                        .effect(Effect.HEAP_WRITE, Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
            } else if (op == 0xB4) {
                Value recv = stack.pop();
                IrType ft = IrType.fromDescriptor(fDesc);
                Value res = ft == IrType.REF ? Value.ref(ids.nextVal(), fDesc, pol) : Value.primitive(ids.nextVal(), ft, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.GETFIELD, di.pc, pol)
                        .result(res).operands(recv).member(fOwner, fName, fDesc, false)
                        .effect(Effect.HEAP_READ, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res);
            } else {
                Value val = stack.pop(), recv = stack.pop();
                body.add(Instruction.builder(ids.nextInsn(), IrOp.PUTFIELD, di.pc, pol)
                        .operands(recv, val).member(fOwner, fName, fDesc, false)
                        .effect(Effect.HEAP_WRITE, Effect.MAY_THROW).exceptionSite(exSite).build());
            }
            return null;
        }
        // invocations
        if (op == 0xB6 || op == 0xB7 || op == 0xB8 || op == 0xB9) {
            String mOwner = memberOwner(cf, di.arg1);
            String mName = memberName(cf, di.arg1);
            String mDesc = memberDesc(cf, di.arg1);
            boolean itf = cf.cp.get(di.arg1).tag == Cp.IFACEMETHODREF;
            int[] pks = Descriptor.paramKinds(mDesc);
            Value[] args = new Value[pks.length + (op == 0xB8 ? 0 : 1)];
            for (int i = pks.length - 1; i >= 0; i--) args[i + (op == 0xB8 ? 0 : 1)] = stack.pop();
            if (op != 0xB8) args[0] = stack.pop();
            IrType rt = IrType.returnTypeOf(mDesc);
            Value res = rt == IrType.VOID ? null
                    : (rt == IrType.REF ? Value.ref(ids.nextVal(), "java/lang/Object", pol)
                    : Value.primitive(ids.nextVal(), rt, pol));
            IrOp iop = op == 0xB6 ? IrOp.INVOKE_VIRTUAL : op == 0xB7 ? IrOp.INVOKE_SPECIAL
                    : op == 0xB8 ? IrOp.INVOKE_STATIC : IrOp.INVOKE_INTERFACE;
            Instruction.Builder ib = Instruction.builder(ids.nextInsn(), iop, di.pc, pol)
                    .operands(args).member(mOwner, mName, mDesc, itf)
                    .effect(Effect.JAVA_CALLBACK, Effect.HEAP_READ, Effect.HEAP_WRITE, Effect.CLASS_INIT, Effect.MAY_THROW)
                    .exceptionSite(exSite);
            if (res != null) ib.result(res);
            body.add(ib.build());
            if (res != null) stack.push(res);
            return null;
        }
        // objects & arrays
        switch (op) {
            case 0xBB: { // new
                String cls = cf.refClass(di.arg1);
                int insnId = ids.nextInsn();
                Value res = Value.uninitRef(ids.nextVal(), cls, di.pc, pol);
                body.add(Instruction.builder(insnId, IrOp.NEW_OBJECT, di.pc, pol)
                        .result(res).typeOwner(cls)
                        .effect(Effect.ALLOCATION, Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xBC: { // newarray
                Value count = stack.pop();
                Value res = Value.ref(ids.nextVal(), "[prim", pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.NEW_PRIM_ARRAY, di.pc, pol)
                        .result(res).operands(count).intArg(di.arg1)
                        .effect(Effect.ALLOCATION, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xBD: { // anewarray
                Value count = stack.pop();
                String cls = cf.refClass(di.arg1);
                String arrDesc = cls.startsWith("[") ? ("[" + cls) : ("[L" + cls + ";");
                Value res = Value.ref(ids.nextVal(), arrDesc, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.NEW_REF_ARRAY, di.pc, pol)
                        .result(res).operands(count).typeOwner(cls)
                        .effect(Effect.ALLOCATION, Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xBE: { // arraylength
                Value arr = stack.pop();
                Value res = Value.primitive(ids.nextVal(), IrType.I32, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.ARRAY_LENGTH, di.pc, pol)
                        .result(res).operands(arr).effect(Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xC0: { // checkcast
                Value obj = stack.pop();
                String cls = cf.refClass(di.arg1);
                Value res = Value.ref(ids.nextVal(), cls, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.CHECKCAST, di.pc, pol)
                        .result(res).operands(obj).typeOwner(cls)
                        .effect(Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xC1: { // instanceof
                Value obj = stack.pop();
                String cls = cf.refClass(di.arg1);
                Value res = Value.primitive(ids.nextVal(), IrType.I32, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.INSTANCEOF, di.pc, pol)
                        .result(res).operands(obj).typeOwner(cls)
                        .effect(Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            case 0xC5: { // multianewarray
                Value[] dims = new Value[di.arg2];
                for (int i = di.arg2 - 1; i >= 0; i--) dims[i] = stack.pop();
                String cls = cf.refClass(di.arg1);
                Value res = Value.ref(ids.nextVal(), cls, pol);
                body.add(Instruction.builder(ids.nextInsn(), IrOp.MULTI_NEW_ARRAY, di.pc, pol)
                        .result(res).operands(dims).typeOwner(cls).intArg(di.arg2)
                        .effect(Effect.ALLOCATION, Effect.CLASS_INIT, Effect.MAY_THROW).exceptionSite(exSite).build());
                stack.push(res); return null;
            }
            default:
                throw bad(idKey, "Unhandled emit opcode 0x" + Integer.toHexString(op));
        }
    }

    private static IrOp mapBinOp(int op) {
        switch (op) {
            case 0x60: return IrOp.IADD; case 0x61: return IrOp.LADD; case 0x62: return IrOp.FADD; case 0x63: return IrOp.DADD;
            case 0x64: return IrOp.ISUB; case 0x65: return IrOp.LSUB; case 0x66: return IrOp.FSUB; case 0x67: return IrOp.DSUB;
            case 0x68: return IrOp.IMUL; case 0x69: return IrOp.LMUL; case 0x6A: return IrOp.FMUL; case 0x6B: return IrOp.DMUL;
            case 0x6C: return IrOp.IDIV; case 0x6D: return IrOp.LDIV; case 0x6E: return IrOp.FDIV; case 0x6F: return IrOp.DDIV;
            case 0x70: return IrOp.IREM; case 0x71: return IrOp.LREM; case 0x72: return IrOp.FREM; case 0x73: return IrOp.DREM;
            case 0x78: return IrOp.ISHL; case 0x79: return IrOp.LSHL;
            case 0x7A: return IrOp.ISHR; case 0x7B: return IrOp.LSHR;
            case 0x7C: return IrOp.IUSHR; case 0x7D: return IrOp.LUSHR;
            case 0x7E: return IrOp.IAND; case 0x7F: return IrOp.LAND;
            case 0x80: return IrOp.IOR;  case 0x81: return IrOp.LOR;
            case 0x82: return IrOp.IXOR; case 0x83: return IrOp.LXOR;
            default: throw new IllegalArgumentException("Not a binop: " + op);
        }
    }

    private static IrType binResultType(IrOp op) {
        switch (op) {
            case IADD: case ISUB: case IMUL: case IDIV: case IREM: case ISHL: case ISHR: case IUSHR: case IAND: case IOR: case IXOR: return IrType.I32;
            case LADD: case LSUB: case LMUL: case LDIV: case LREM: case LSHL: case LSHR: case LUSHR: case LAND: case LOR: case LXOR: return IrType.I64;
            case FADD: case FSUB: case FMUL: case FDIV: case FREM: return IrType.F32;
            default: return IrType.F64;
        }
    }

    private static IrOp mapConvOp(int op) {
        switch (op) {
            case 0x85: return IrOp.I2L; case 0x86: return IrOp.I2F; case 0x87: return IrOp.I2D;
            case 0x88: return IrOp.L2I; case 0x89: return IrOp.L2F; case 0x8A: return IrOp.L2D;
            case 0x8B: return IrOp.F2I; case 0x8C: return IrOp.F2L; case 0x8D: return IrOp.F2D;
            case 0x8E: return IrOp.D2I; case 0x8F: return IrOp.D2L; case 0x90: return IrOp.D2F;
            case 0x91: return IrOp.I2B; case 0x92: return IrOp.I2C; case 0x93: return IrOp.I2S;
            default: throw new IllegalArgumentException("Not a conv op: " + op);
        }
    }

    private static IrType convResultType(IrOp op) {
        switch (op) {
            case I2L: case F2L: case D2L: return IrType.I64;
            case I2F: case L2F: case D2F: return IrType.F32;
            case I2D: case L2D: case F2D: return IrType.F64;
            default: return IrType.I32;
        }
    }

    private static Instruction.Cond condOf(int idx) {
        switch (idx) {
            case 0: return Instruction.Cond.EQ;
            case 1: return Instruction.Cond.NE;
            case 2: return Instruction.Cond.LT;
            case 3: return Instruction.Cond.GE;
            case 4: return Instruction.Cond.GT;
            default: return Instruction.Cond.LE;
        }
    }

    private static IrType kindToIrType(int kind) {
        switch (kind) {
            case 0: return IrType.VOID;
            case 1: case 2: case 3: case 4: case 5: return IrType.I32;
            case 6: return IrType.I64;
            case 7: return IrType.F32;
            case 8: return IrType.F64;
            default: return IrType.REF;
        }
    }

    private static String memberOwner(ClassFile cf, int cpIdx) {
        Cp ref = cf.cp.get(cpIdx);
        return cf.cp.get(cf.cp.get(ref.i1).i1).utf8Text();
    }

    private static String memberName(ClassFile cf, int cpIdx) {
        Cp ref = cf.cp.get(cpIdx);
        return cf.cp.get(cf.cp.get(ref.i2).i1).utf8Text();
    }

    private static String memberDesc(ClassFile cf, int cpIdx) {
        Cp ref = cf.cp.get(cpIdx);
        return cf.cp.get(cf.cp.get(ref.i2).i2).utf8Text();
    }

    private static int u2(byte[] c, int p) { return ((c[p] & 0xFF) << 8) | (c[p + 1] & 0xFF); }
    private static int s4(byte[] c, int p) {
        return ((c[p] & 0xFF) << 24) | ((c[p + 1] & 0xFF) << 16) | ((c[p + 2] & 0xFF) << 8) | (c[p + 3] & 0xFF);
    }

    private static CapabilityRejected bad(String idKey, String msg) {
        return new CapabilityRejected("native", idKey, "INVALID_BYTECODE", msg);
    }

    private static final class DecodedInsn {
        int pc, nextPc, op, arg1, arg2;
        boolean wide, isBranchOrTerm, fallsThrough, mayThrow;
        int[] branchTargets = new int[0];
        int[] switchKeys;
    }

    private static final class RawBlock {
        final int id, entryPc;
        final boolean isHandler;
        final List<DecodedInsn> insns = new ArrayList<>();
        final List<Integer> normalSuccessors = new ArrayList<>();
        final List<ClassFile.ExcEntry> handlerEntries = new ArrayList<>();
        final List<Integer> handlerTargetIds = new ArrayList<>();
        final List<ExceptionSite.HandlerEdge> handlerEdges = new ArrayList<>();

        RawBlock(int id, int entryPc, boolean isHandler) {
            this.id = id; this.entryPc = entryPc; this.isHandler = isHandler;
        }
    }

    private static final class SlotType {
        static final SlotType I32 = new SlotType(IrType.I32, null, false, -1);
        static final SlotType I64 = new SlotType(IrType.I64, null, false, -1);
        static final SlotType F32 = new SlotType(IrType.F32, null, false, -1);
        static final SlotType F64 = new SlotType(IrType.F64, null, false, -1);

        final IrType type;
        final String refType;
        final boolean uninitialized;
        final int newPc;

        SlotType(IrType type, String refType, boolean uninitialized, int newPc) {
            this.type = type; this.refType = refType; this.uninitialized = uninitialized; this.newPc = newPc;
        }

        static SlotType ref(String cls) { return new SlotType(IrType.REF, cls, false, -1); }
        static SlotType uninit(String cls, int newPc) { return new SlotType(IrType.REF, cls, true, newPc); }
        static SlotType of(IrType t) {
            switch (t) {
                case I32: return I32; case I64: return I64; case F32: return F32; case F64: return F64;
                default: return ref("java/lang/Object");
            }
        }
    }

    private static final class SlotState {
        final SlotType[] locals;
        final SlotType[] stack;
        int sp;

        SlotState(int maxLocals, int maxStack) {
            this.locals = new SlotType[maxLocals];
            this.stack = new SlotType[maxStack + 4];
        }

        void push(SlotType t) { stack[sp++] = t; }
        SlotType pop() { return stack[--sp]; }
        void setLocal(int idx, SlotType t) {
            if (idx > 0 && locals[idx - 1] != null && locals[idx - 1].type.isWide()) locals[idx - 1] = null;
            locals[idx] = t;
            if (t.type.isWide() && idx + 1 < locals.length) locals[idx + 1] = null;
        }

        SlotState copy() {
            SlotState c = new SlotState(locals.length, Math.max(0, stack.length - 4));
            System.arraycopy(locals, 0, c.locals, 0, locals.length);
            System.arraycopy(stack, 0, c.stack, 0, sp);
            c.sp = sp;
            return c;
        }
    }

    private static final class PhiSlot {
        final int insnId;
        final Value result;
        final int pc;
        final PolicyMetadata policy;
        final Map<Integer, Value> incoming = new LinkedHashMap<>();

        PhiSlot(int insnId, Value result, int pc, PolicyMetadata policy) {
            this.insnId = insnId; this.result = result; this.pc = pc; this.policy = policy;
        }

        void addIncoming(int predBlock, Value v) {
            incoming.putIfAbsent(predBlock, v);
        }

        Instruction toInstruction() {
            int[] preds = new int[incoming.size()];
            List<Value> vals = new ArrayList<>(incoming.size());
            int i = 0;
            for (Map.Entry<Integer, Value> e : incoming.entrySet()) {
                preds[i++] = e.getKey();
                vals.add(e.getValue());
            }
            return Instruction.builder(insnId, IrOp.PHI, pc, policy)
                    .result(result).operands(vals).phiPreds(preds).build();
        }
    }

    private static final class IdGen {
        private int valId, insnId;
        int nextVal() { return valId++; }
        int nextInsn() { return insnId++; }
        int valCount() { return valId; }
    }
}
