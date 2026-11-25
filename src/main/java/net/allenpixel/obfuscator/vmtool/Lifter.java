package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.vmrt.Isa;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JVM stack bytecode → register machine. Pass 1 walks the CFG recording the value-kind
 * shape at every instruction (join consistency validated). Pass 2 emits register code:
 * stack depth d maps to a canonical temp register T(d, kind), local slots keep dedicated
 * registers, loads alias without copying, and block edges materialize values into the
 * target's canonical temps. Exception handlers enter with the throwable in a fixed
 * reference register. GOTO is 0xA7, ifnull/ifnonnull are 0xC6/0xC7.
 */
public final class Lifter {
    static final String CONSTRUCTOR_ALIAS_UNSUPPORTED = "VM_CONSTRUCTOR_ALIAS_UNSUPPORTED";

    public static final class LiftFail extends RuntimeException {
        public final String capabilityCode;
        public LiftFail(String why) { this(null, why); }
        public LiftFail(String capabilityCode, String why) {
            super(why);
            this.capabilityCode = capabilityCode;
        }
    }

    private static final int K_A = 9;
    private static final int GOTO = 0xA7, IFNULL = 0xC6, IFNONNULL = 0xC7, ATHROW = 0xBF;

    private final ClassFile cf;
    private final ClassFile.CodeAttr code;
    private final Bytecode bc;
    private final VmMethod out = new VmMethod();
    private final boolean isStatic;
    private final int maxLocals;
    private final java.util.Random random;

    private final int[] localWReg;      // per slot: primitive register (raw bits), -1 unused
    private final int[] localRReg;      // per slot: reference register, -1 unused
    private int nPrimLocals, nRefLocals;

    private int maxDepth;
    private int wTempBase, rTempBase, excReg;

    private final List<Integer> outWords = new ArrayList<>();
    private final List<Integer> wordPc = new ArrayList<>();
    private final List<int[]> branchFixups = new ArrayList<>();    // {wordIdx, insnIdx}
    private final List<int[]> switchFixups = new ArrayList<>();    // {specSlotRef, slot} via holder
    private final List<Object[]> switchPatches = new ArrayList<>(); // {int[] spec, int slot}

    private final int[] shapeDepth;
    private final int[][] shapeKinds;
    private final Set<Integer> blockStarts = new HashSet<>();

    private int depth;
    private int[] sregs, skinds;
    private int curPc;
    private int[] vpcTable;

    public static boolean SHUFFLE_BLOCKS = true;   // set by VmRewriter from the CLI flags
    public static boolean FOLD_IMMEDIATES = true;  // set by VmRewriter from the CLI flags
    /** P2-T5 invoke routing, set per conversion run by VmRewriter and always restored.
     *  "legacy" keeps every site on the boxing dispatch; "typed-auto" sends eligible sites
     *  through per-site (Frame)void caller adapters; "typed-required" also refuses any
     *  conversion containing an ineligible site. */
    static String INVOKE_TYPED = "legacy";
    static String FIELD_TYPED = "legacy";
    /** Original payload metadata, scoped to one rewrite; absent metadata never authorizes
     *  a typed setter. Values are classfiles, not initialized Java classes. */
    static Map<String, ClassFile> FIELD_CLASSES = Map.of();

    public static VmMethod lift(ClassFile cf, ClassFile.Member m) {
        return lift(cf, m, new java.util.Random());
    }

    public static VmMethod lift(ClassFile cf, ClassFile.Member m, java.util.Random random) {
        return new Lifter(cf, m, random).run();
    }

    /** R6: payload-internal names for optional-dependency detection. Set by
     *  VmRewriter before lifting; null means "no info, keep legacy direct". */
    public static Set<String> PAYLOAD_CLASSES = null;

    static boolean isPresentRef(String internalName) {
        if (internalName.startsWith("java/")) return true;
        Set<String> p = PAYLOAD_CLASSES;
        if (p == null) return true;
        return p.contains(internalName);
    }

    /** True if owner, or any param/return reference in desc, is outside the
     *  payload (and not java/*): the call needs an erased caller bridge so
     *  the runtime never eagerly loads the missing type. */
    static boolean needsMethodBridge(String owner, String desc) {
        if (!isPresentRef(owner)) return true;
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == 'L') {
                int e = desc.indexOf(';', i);
                if (!isPresentRef(desc.substring(i + 1, e))) return true;
                i = e + 1;
            } else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') j++;
                if (desc.charAt(j) == 'L') {
                    int e = desc.indexOf(';', j);
                    if (!isPresentRef(desc.substring(j + 1, e))) return true;
                    i = e + 1;
                } else i = j + 1;
            } else i++;
        }
        char r = desc.charAt(desc.indexOf(')') + 1);
        if (r == 'L') {
            int e = desc.indexOf(';', desc.indexOf(')') + 1);
            if (!isPresentRef(desc.substring(desc.indexOf(')') + 2, e))) return true;
        } else if (r == '[') {
            int j = desc.indexOf(')') + 1;
            while (desc.charAt(j) == '[') j++;
            if (desc.charAt(j) == 'L') {
                int e = desc.indexOf(';', j);
                if (!isPresentRef(desc.substring(j + 1, e))) return true;
            }
        }
        return false;
    }

    static boolean needsFieldBridge(String owner, String fieldDesc) {
        if (!isPresentRef(owner)) return true;
        return needsTypeBridge(fieldDesc);
    }

    static boolean needsTypeBridge(String fieldDesc) {
        char c = fieldDesc.charAt(0);
        if (c == 'L') {
            int e = fieldDesc.indexOf(';');
            return !isPresentRef(fieldDesc.substring(1, e));
        } else if (c == '[') {
            int j = 0;
            while (fieldDesc.charAt(j) == '[') j++;
            if (fieldDesc.charAt(j) == 'L') {
                int e = fieldDesc.indexOf(';', j);
                return !isPresentRef(fieldDesc.substring(j + 1, e));
            }
        }
        return false;
    }

    /** Erase missing reference types to Object (1:1 arity/kind preserving).
     *  Present refs, primitives and array shapes stay; only the missing
     *  component becomes java/lang/Object. */
    static String eraseRef(String internalName) {
        return isPresentRef(internalName) ? internalName : "java/lang/Object";
    }

    static String eraseFieldDesc(String fieldDesc) {
        char c = fieldDesc.charAt(0);
        if (c == 'L') {
            int e = fieldDesc.indexOf(';');
            return "L" + eraseRef(fieldDesc.substring(1, e)) + ";";
        } else if (c == '[') {
            StringBuilder b = new StringBuilder();
            int j = 0;
            while (fieldDesc.charAt(j) == '[') { b.append('['); j++; }
            if (fieldDesc.charAt(j) == 'L') {
                int e = fieldDesc.indexOf(';', j);
                b.append('L').append(eraseRef(fieldDesc.substring(j + 1, e))).append(';');
            } else b.append(fieldDesc.charAt(j));
            return b.toString();
        }
        return fieldDesc;
    }

    static String erasedMethodDesc(String desc) {
        return "(" + erasedParams(desc) + ")" + erasedReturn(desc);
    }

    static String erasedParams(String desc) {
        StringBuilder b = new StringBuilder();
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == 'L') {
                int e = desc.indexOf(';', i);
                b.append('L').append(eraseRef(desc.substring(i + 1, e))).append(';');
                i = e + 1;
            } else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') j++;
                if (desc.charAt(j) == 'L') {
                    int e = desc.indexOf(';', j);
                    while (i < j) { b.append('['); i++; }
                    b.append('L').append(eraseRef(desc.substring(j + 1, e))).append(';');
                    i = e + 1;
                } else {
                    b.append(desc.substring(i, j + 1));
                    i = j + 1;
                }
            } else { b.append(c); i++; }
        }
        return b.toString();
    }

    static String erasedReturn(String desc) {
        int r = desc.indexOf(')') + 1;
        char rc = desc.charAt(r);
        if (rc == 'L') {
            int e = desc.indexOf(';', r);
            return "L" + eraseRef(desc.substring(r + 1, e)) + ";";
        } else if (rc == '[') {
            int j = r;
            while (desc.charAt(j) == '[') j++;
            if (desc.charAt(j) == 'L') {
                int e = desc.indexOf(';', j);
                StringBuilder b = new StringBuilder();
                while (r < j) { b.append('['); r++; }
                b.append('L').append(eraseRef(desc.substring(j + 1, e))).append(';');
                return b.toString();
            } else return desc.substring(r, j + 1);
        } else return String.valueOf(rc);
    }

    private Lifter(ClassFile cf, ClassFile.Member m, java.util.Random random) {
        this.random = random;
        this.cf = cf;
        this.code = m.code;
        this.isStatic = (m.access & ClassFile.ACC_STATIC) != 0;
        this.out.owner = cf.className();
        this.out.name = m.name(cf);
        this.out.desc = m.desc(cf);
        this.out.isStatic = isStatic;
        this.bc = Bytecode.decode(code.code);
        if (bc.unsupported != null) throw new LiftFail(bc.unsupported);
        this.maxLocals = code.maxLocals;
        this.localWReg = new int[maxLocals];
        this.localRReg = new int[maxLocals];
        Arrays.fill(localWReg, -1);
        Arrays.fill(localRReg, -1);
        this.shapeDepth = new int[bc.insns.size()];
        this.shapeKinds = new int[bc.insns.size()][];
    }

    private VmMethod run() {
        for (ClassFile.ExcEntry e : code.exceptions) handlerStartsCached.add(pcToIdx(e.handlerPc));
        assignLocals();
        shapePass();
        // Per-method register-number mutation: shifting the temp bases changes every
        // register index the program references, breaking cross-method pattern correlation.
        wTempBase = nPrimLocals + random.nextInt(8);
        rTempBase = nRefLocals + random.nextInt(8);
        excReg = rTempBase + maxDepth;
        vpcTable = new int[bc.insns.size()];
        Arrays.fill(vpcTable, -1);
        regPass();
        patch();
        return out;
    }

    // ---------------------------------------------------------------- locals

    private void assignLocals() {
        // A slot may serve different type families in disjoint lifetimes (javac reuses
        // freed slots freely — an int loop variable at slot N, a reference at the same N
        // later). The verifier guarantees no value ever flows across the kind switch, so
        // each family gets its OWN register per slot and the two never interact.
        boolean[] slotW = new boolean[maxLocals], slotR = new boolean[maxLocals];
        int slot = isStatic ? 0 : 1;
        int[] pk = paramKinds(out.desc);
        for (int kind : pk) {
            if (slot >= maxLocals) throw new LiftFail("param slot overflow");
            if (kind == K_A) slotR[slot] = true;
            else slotW[slot] = true;   // boolean/byte/char/short live in int slots too
            slot += (kind == 6 || kind == 8) ? 2 : 1;
        }
        if (!isStatic) {
            if (maxLocals < 1) throw new LiftFail("no receiver slot");
            slotR[0] = true;
        }
        for (Bytecode.Insn in : bc.insns) {
            switch (in.op) {
                case 0x15: case 0x16: case 0x17: case 0x18:      // iload/lload/fload/dload
                case 0x36: case 0x37: case 0x38: case 0x39:      // istore/lstore/fstore/dstore
                case 0x84: slotW[in.a] = true; break;            // iinc
                case 0x19: case 0x3A: slotR[in.a] = true; break; // aload/astore
                default: break;
            }
        }
        List<int[]> params = new ArrayList<>();
        if (!isStatic) params.add(new int[]{0, K_A, 0});
        slot = isStatic ? 0 : 1;
        for (int kind : pk) {
            params.add(new int[]{slot, kind, -1});
            slot += (kind == 6 || kind == 8) ? 2 : 1;
        }
        for (int s = 0; s < maxLocals; s++) {
            if (slotW[s]) localWReg[s] = nPrimLocals++;
            if (slotR[s]) localRReg[s] = nRefLocals++;
        }
        for (int[] p : params) p[2] = p[1] == K_A ? localRReg[p[0]] : localWReg[p[0]];
        out.paramMap = params.toArray(new int[0][]);
    }

    // ---------------------------------------------------------------- shape pass

    private void shapePass() {
        for (ClassFile.ExcEntry e : code.exceptions) blockStarts.add(pcToIdx(e.handlerPc));
        blockStarts.add(0);
        Deque<Object[]> queue = new ArrayDeque<>();   // {insnIdx, kinds, depth}
        queue.add(new Object[]{0, new int[0], 0});
        for (ClassFile.ExcEntry e : code.exceptions)
            queue.add(new Object[]{pcToIdx(e.handlerPc), new int[]{K_A}, 1});
        while (!queue.isEmpty()) {
            Object[] item = queue.poll();
            int idx = (Integer) item[0];
            int[] kinds = (int[]) item[1];
            int d = (Integer) item[2];
            if (shapeKinds[idx] != null) {
                if (shapeDepth[idx] != d || !Arrays.equals(shapeKinds[idx], kinds))
                    throw new LiftFail("inconsistent stack shape at pc " + bc.insns.get(idx).pc);
                continue;
            }
            shapeKinds[idx] = kinds;
            shapeDepth[idx] = d;
            Bytecode.Insn in = bc.insns.get(idx);
            int[] sk = Arrays.copyOf(kinds, code.maxStack + 8);
            int kd = applyShape(in, sk, d);
            if (kd < 0) throw new LiftFail("stack type error at pc " + in.pc + " op=0x"
                    + Integer.toHexString(in.op) + " inKinds=" + Arrays.toString(kinds));
            if (kd > maxDepth) maxDepth = kd;

            int op = in.op;
            if (op == ATHROW || (op >= 0xAC && op <= 0xB1)) continue;
            if (op == GOTO) {
                int t = pcToIdx(in.pc + in.a);
                blockStarts.add(t);
                queue.add(new Object[]{t, tail(sk, kd), kd});
                continue;
            }
            if (in.isSwitch()) {
                for (int k = 0; k < in.targets.length; k++) {
                    int t = pcToIdx(in.pc + in.targets[k]);
                    blockStarts.add(t);
                    queue.add(new Object[]{t, tail(sk, kd), kd});
                }
                continue;
            }
            boolean conditional = (op >= 0x99 && op <= 0xA6) || op == IFNULL || op == IFNONNULL;
            if (conditional) {
                int t = pcToIdx(in.pc + in.a);
                blockStarts.add(t);
                queue.add(new Object[]{t, tail(sk, kd), kd});
            }
            if (idx + 1 >= bc.insns.size()) continue;
            int next = idx + 1;
            if (handlerStartsCached.contains(next))
                throw new LiftFail("normal flow into handler at pc " + bc.insns.get(next).pc);
            queue.add(new Object[]{next, tail(sk, kd), kd});
        }
    }

    private int applyShape(Bytecode.Insn in, int[] sk, int kd) {
        switch (in.op) {
            case 0x00: return kd;
            case 0x01: sk[kd] = K_A; return kd + 1;
            case 0x02: case 0x03: case 0x04: case 0x05: case 0x06: case 0x07: case 0x08:
            case 0x10: case 0x11: sk[kd] = 5; return kd + 1;
            case 0x09: case 0x0A: sk[kd] = 6; return kd + 1;
            case 0x0B: case 0x0C: case 0x0D: sk[kd] = 7; return kd + 1;
            case 0x0E: case 0x0F: sk[kd] = 8; return kd + 1;
            case 0x12: case 0x13: sk[kd] = ldcKind(in.a); return kd + 1;
            case 0x14: sk[kd] = ldc2Kind(in.a); return kd + 1;
            case 0x15: sk[kd] = 5; return kd + 1;
            case 0x16: sk[kd] = 6; return kd + 1;
            case 0x17: sk[kd] = 7; return kd + 1;
            case 0x18: sk[kd] = 8; return kd + 1;
            case 0x19: sk[kd] = K_A; return kd + 1;
            case 0x2E: case 0x33: case 0x34: case 0x35:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, K_A); sk[kd] = 5; return kd + 1;
            case 0x2F:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, K_A); sk[kd] = 6; return kd + 1;
            case 0x30:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, K_A); sk[kd] = 7; return kd + 1;
            case 0x31:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, K_A); sk[kd] = 8; return kd + 1;
            case 0x32:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, K_A); sk[kd] = K_A; return kd + 1;
            case 0x36: return pop(sk, kd, 5);
            case 0x84: return kd;   // iinc touches a local, not the stack
            case 0x37: return pop(sk, kd, 6);
            case 0x38: return pop(sk, kd, 7);
            case 0x39: return pop(sk, kd, 8);
            case 0x3A: return pop(sk, kd, K_A);
            case 0x4F: case 0x54: case 0x55: case 0x56:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, 5); return pop(sk, kd, K_A);
            case 0x50:
                kd = pop(sk, kd, 6); kd = pop(sk, kd, 5); return pop(sk, kd, K_A);
            case 0x51:
                kd = pop(sk, kd, 7); kd = pop(sk, kd, 5); return pop(sk, kd, K_A);
            case 0x52:
                kd = pop(sk, kd, 8); kd = pop(sk, kd, 5); return pop(sk, kd, K_A);
            case 0x53:
                kd = pop(sk, kd, K_A); kd = pop(sk, kd, 5); return pop(sk, kd, K_A);
            case 0x57: return popCat1(sk, kd);
            case 0x58: {
                if (kd <= 0) return -1;
                int t = sk[kd - 1];
                if (t == 6 || t == 8) return kd - 1;
                kd = popCat1(sk, kd);
                if (kd < 0) return kd;
                return popCat1(sk, kd);
            }
            case 0x59: return dupGeneric(sk, kd, 1, 0);
            case 0x5A: return dupGeneric(sk, kd, 1, 1);
            case 0x5B: return dupGeneric(sk, kd, 1, 2);
            case 0x5C: return dupGeneric(sk, kd, 2, 0);
            case 0x5D: return dupGeneric(sk, kd, 2, 1);
            case 0x5E: return dupGeneric(sk, kd, 2, 2);
            case 0x5F: { int t = sk[kd - 1]; sk[kd - 1] = sk[kd - 2]; sk[kd - 2] = t; return kd; }
            case 0x60: case 0x64: case 0x68: case 0x6C: case 0x70:
            case 0x78: case 0x7A: case 0x7C: case 0x7E: case 0x80: case 0x82:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, 5); sk[kd] = 5; return kd + 1;
            case 0x61: case 0x65: case 0x69: case 0x6D: case 0x71:
            case 0x7F: case 0x81: case 0x83:
                kd = pop(sk, kd, 6); kd = pop(sk, kd, 6); sk[kd] = 6; return kd + 1;
            case 0x79: case 0x7B: case 0x7D:
                kd = pop(sk, kd, 5); kd = pop(sk, kd, 6); sk[kd] = 6; return kd + 1;
            case 0x62: case 0x66: case 0x6A: case 0x6E: case 0x72:
                kd = pop(sk, kd, 7); kd = pop(sk, kd, 7); sk[kd] = 7; return kd + 1;
            case 0x63: case 0x67: case 0x6B: case 0x6F: case 0x73:
                kd = pop(sk, kd, 8); kd = pop(sk, kd, 8); sk[kd] = 8; return kd + 1;
            case 0x74: kd = pop(sk, kd, 5); sk[kd] = 5; return kd + 1;
            case 0x75: kd = pop(sk, kd, 6); sk[kd] = 6; return kd + 1;
            case 0x76: kd = pop(sk, kd, 7); sk[kd] = 7; return kd + 1;
            case 0x77: kd = pop(sk, kd, 8); sk[kd] = 8; return kd + 1;
            case 0x85: return conv(sk, kd, 5, 6);
            case 0x86: return conv(sk, kd, 5, 7);
            case 0x87: return conv(sk, kd, 5, 8);
            case 0x88: return conv(sk, kd, 6, 5);
            case 0x89: return conv(sk, kd, 6, 7);
            case 0x8A: return conv(sk, kd, 6, 8);
            case 0x8B: return conv(sk, kd, 7, 5);
            case 0x8C: return conv(sk, kd, 7, 6);
            case 0x8D: return conv(sk, kd, 7, 8);
            case 0x8E: return conv(sk, kd, 8, 5);
            case 0x8F: return conv(sk, kd, 8, 6);
            case 0x90: return conv(sk, kd, 8, 7);
            case 0x91: case 0x92: case 0x93: return conv(sk, kd, 5, 5);
            case 0x94: kd = pop(sk, kd, 6); kd = pop(sk, kd, 6); sk[kd] = 5; return kd + 1;
            case 0x95: case 0x96: kd = pop(sk, kd, 7); kd = pop(sk, kd, 7); sk[kd] = 5; return kd + 1;
            case 0x97: case 0x98: kd = pop(sk, kd, 8); kd = pop(sk, kd, 8); sk[kd] = 5; return kd + 1;
            case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E:
                return pop(sk, kd, 5);
            case 0xAC: return pop(sk, kd, 5);
            case 0xAD: return pop(sk, kd, 6);
            case 0xAE: return pop(sk, kd, 7);
            case 0xAF: return pop(sk, kd, 8);
            case 0xB0: return pop(sk, kd, K_A);
            case 0xB1: return kd;
            case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4:
                kd = pop(sk, kd, 5); return pop(sk, kd, 5);
            case 0xA5: case 0xA6:
                kd = pop(sk, kd, K_A); return pop(sk, kd, K_A);
            case GOTO: return kd;
            case IFNULL: case IFNONNULL: return pop(sk, kd, K_A);
            case 0xAA: case 0xAB: return pop(sk, kd, 5);
            case 0xB2: sk[kd] = fieldKind(in.a); return kd + 1;
            case 0xB3: return pop(sk, kd, fieldKind(in.a));
            case 0xB4: kd = pop(sk, kd, K_A); sk[kd] = fieldKind(in.a); return kd + 1;
            case 0xB5: kd = pop(sk, kd, fieldKind(in.a)); return pop(sk, kd, K_A);
            case 0xB6: case 0xB7: case 0xB8: case 0xB9: return invokeShape(in, sk, kd);
            case 0xBB: sk[kd] = K_A; return kd + 1;
            case 0xBC: case 0xBD: kd = pop(sk, kd, 5); sk[kd] = K_A; return kd + 1;
            case 0xBE: kd = pop(sk, kd, K_A); sk[kd] = 5; return kd + 1;
            case ATHROW: return pop(sk, kd, K_A);
            case 0xC0: kd = pop(sk, kd, K_A); sk[kd] = K_A; return kd + 1;
            case 0xC1: kd = pop(sk, kd, K_A); sk[kd] = 5; return kd + 1;
            case 0xC2: case 0xC3: return pop(sk, kd, K_A);
            case 0xC5: {
                for (int i = 0; i < in.b; i++) kd = pop(sk, kd, 5);
                sk[kd] = K_A;
                return kd + 1;
            }
            default: throw new LiftFail("shape: unhandled opcode 0x" + Integer.toHexString(in.op));
        }
    }

    /** Generic dup family on a kind array. copySlots/anchorSlots are JVM SLOT counts. */
    private static int dupGeneric(int[] sk, int kd, int copySlots, int anchorSlots) {
        int e = entriesFor(sk, kd, copySlots, 0);
        int[] copy = new int[e];
        for (int i = 0; i < e; i++) copy[i] = sk[kd - e + i];
        if (anchorSlots == 0) {
            for (int i = 0; i < e; i++) { sk[kd + i] = copy[i]; }
            return kd + e;
        }
        int ae = entriesFor(sk, kd, anchorSlots, e);
        int at = kd - e - ae;
        for (int i = kd + e - 1; i >= at + e; i--) sk[i] = sk[i - e];
        for (int i = 0; i < e; i++) sk[at + i] = copy[i];
        return kd + e;
    }

    /** Entry count covering `slots` slots, counted from kd-1-offset downwards. */
    private static int entriesFor(int[] sk, int kd, int slots, int offset) {
        int e = 0, s = 0;
        while (s < slots) {
            int k = sk[kd - 1 - e - offset];
            s += (k == 6 || k == 8) ? 2 : 1;
            e++;
        }
        return e;
    }

    private int conv(int[] sk, int kd, int from, int to) {
        kd = pop(sk, kd, from);
        sk[kd] = to;
        return kd + 1;
    }

    private int invokeShape(Bytecode.Insn in, int[] sk, int kd) {
        String desc = methodDesc(in.a);
        int[] pk = paramKinds(desc);
        for (int i = pk.length - 1; i >= 0; i--) kd = pop(sk, kd, pk[i]);
        // JVM stack model: invokespecial <init> consumes the dup'd receiver like any
        // instance call (the register pass models the net effect differently, but block
        // starts agree in both models)
        if (in.op != 0xB8) kd = pop(sk, kd, K_A);
        char ret = desc.charAt(desc.indexOf(')') + 1);
        if (ret != 'V') {
            sk[kd] = retKind(ret);
            return kd + 1;
        }
        return kd;
    }

    private static int retKind(char ret) {
        switch (ret) {
            case 'V': return 0;
            case 'J': return 6;
            case 'F': return 7;
            case 'D': return 8;
            default: return (ret == 'L' || ret == '[') ? K_A : 5;
        }
    }

    private static int pop(int[] sk, int kd, int expect) {
        if (kd <= 0) return -1;
        if (!kindMatches(sk[kd - 1], expect)) return -1;
        return kd - 1;
    }

    /** pop and the two-category-1 form of pop2 discard any category-1 value, which is the
     *  int family, float, or a reference. Demanding kind 5 here rejected every method that
     *  discards a reference- or float-returning call, and the tool only logged a skip. */
    private static int popCat1(int[] sk, int kd) {
        if (kd <= 0) return -1;
        int t = sk[kd - 1];
        if (!((t >= 1 && t <= 5) || t == 7 || t == K_A)) return -1;
        return kd - 1;
    }

    private static boolean kindMatches(int have, int want) {
        if (have == want) return true;
        return have >= 1 && have <= 5 && want >= 1 && want <= 5;   // int family is interchangeable
    }

    private static int[] tail(int[] sk, int kd) { return Arrays.copyOf(sk, kd); }

    // ---------------------------------------------------------------- reg pass

    private void regPass() {
        sregs = new int[maxDepth + 8];
        skinds = new int[maxDepth + 8];
        workQueue = new ArrayDeque<>();
        workQueued = new HashSet<>();
        workQueue.add(0);
        workQueued.add(0);
        for (ClassFile.ExcEntry e : code.exceptions) {
            int h = pcToIdx(e.handlerPc);
            if (workQueued.add(h)) workQueue.add(h);
        }
        while (!workQueue.isEmpty()) {
            processBlock(workQueue.poll());
        }
    }

    private Deque<Integer> workQueue;
    private Set<Integer> workQueued;

    private void schedule(int insnIdx) {
        if (vpcTable[insnIdx] < 0 && workQueued.add(insnIdx)) workQueue.add(insnIdx);
    }

    static final boolean DEBUG = Boolean.getBoolean("fvm.debug");

    private final Map<Integer, Integer> blockVpc = new HashMap<>();
    private final Map<Integer, String> uninitializedRegisters = new HashMap<>();
    private int synthBlockSeq;
    private boolean needSwitchScratch;

    private void processBlock(int idx) {
        uninitializedRegisters.clear();
        foldWord = -1;
        if (DEBUG) System.err.println("BLOCK idx=" + idx + " pc=" + bc.insns.get(idx).pc
                + " entryDepth=" + shapeDepth[idx] + " kinds=" + Arrays.toString(shapeKinds[idx]));
        // the block's entry word — first emitting insn may come later, but nothing is
        // emitted in between, so the size at entry IS the entry vpc
        blockVpc.put(idx, outWords.size());
        boolean handler = handlerStartsCached.contains(idx);
        if (handler) {
            depth = 1;
            sregs[0] = excReg;
            skinds[0] = K_A;
        } else {
            depth = shapeDepth[idx];
            for (int i = 0; i < depth; i++) {
                sregs[i] = T(i, shapeKinds[idx][i]);
                skinds[i] = shapeKinds[idx][i];
            }
        }
        while (true) {
            Bytecode.Insn in = bc.insns.get(idx);
            curPc = in.pc;
            if (DEBUG) System.err.println("  insn idx=" + idx + " pc=" + in.pc + " op=0x" + Integer.toHexString(in.op)
                    + " depth=" + depth + " top=" + (depth > 0 ? skinds[depth - 1] : -1));
            if (vpcTable[idx] >= 0) return;    // safety; shouldn't happen mid-block
            vpcTable[idx] = outWords.size();
            boolean terminate = applyReg(in);
            if (terminate) return;
            checkUninitializedStack();
            idx++;
            if (idx >= bc.insns.size()) return;
            if (handlerStartsCached.contains(idx))
                throw new LiftFail("normal flow into handler at pc " + bc.insns.get(idx).pc);
            if (blockStarts.contains(idx)) { emitGotoWithMoves(idx); return; }
        }
    }

    private final Set<Integer> handlerStartsCached = new HashSet<>();

    /** Emits one instruction. Returns true if the block terminated. */
    private boolean applyReg(Bytecode.Insn in) {
        if (in.op >= 0xB2 && in.op <= 0xB5 && emitTypedField(in)) return false;
        switch (in.op) {
            case 0x00: return false;
            case 0x01: emit(Isa.ACONST, T(depth, K_A), -1); pushNew(K_A); return false;
            case 0x02: case 0x03: case 0x04: case 0x05: case 0x06: case 0x07: case 0x08: {
                int imm = in.op - 0x03;
                emit(Isa.ICONST, T(depth, 5), imm); pushNew(5);
                markFold(sregs[depth - 1], imm, 0, 5);
                return false;
            }
            case 0x10: case 0x11:
                emit(Isa.ICONST, T(depth, 5), in.a); pushNew(5);
                markFold(sregs[depth - 1], in.a, 0, 5);
                return false;
            case 0x09: case 0x0A: {
                int lo = in.op == 0x0A ? 1 : 0;
                emit(Isa.LCONST, T(depth, 6), lo, 0); pushNew(6);
                markFold(sregs[depth - 1], lo, 0, 6);
                return false;
            }
            case 0x0B: case 0x0C: case 0x0D:
                emit(Isa.FCONST, T(depth, 7), Float.floatToRawIntBits(in.op - 0x0B)); pushNew(7); return false;
            case 0x0E: case 0x0F: {
                long bits = Double.doubleToRawLongBits(in.op == 0x0F ? 1.0d : 0.0d);
                emit(Isa.DCONST, T(depth, 8), (int) bits, (int) (bits >>> 32));
                pushNew(8);
                return false;
            }
            case 0x12: case 0x13: {
                int kind = ldcKind(in.a);
                if (kind == 5) {
                    int imm = cpBits32(in.a);
                    emit(Isa.ICONST, T(depth, 5), imm);
                    pushNew(5);
                    markFold(sregs[depth - 1], imm, 0, 5);
                    return false;
                }
                if (kind == 7) emit(Isa.FCONST, T(depth, 7), cpBits32(in.a));
                else emit(Isa.ACONST, T(depth, K_A), ldcConst(in.a));
                pushNew(kind);
                return false;
            }
            case 0x14: {
                int kind = ldc2Kind(in.a);
                long bits = cf.cp.get(in.a).bits;
                emit(kind == 6 ? Isa.LCONST : Isa.DCONST, T(depth, kind), (int) bits, (int) (bits >>> 32));
                pushNew(kind);
                if (kind == 6) markFold(sregs[depth - 1], (int) bits, (int) (bits >>> 32), 6);
                return false;
            }
            case 0x15: pushLocal(5, in.a); return false;
            case 0x16: pushLocal(6, in.a); return false;
            case 0x17: pushLocal(7, in.a); return false;
            case 0x18: pushLocal(8, in.a); return false;
            case 0x19: pushLocal(K_A, in.a); return false;
            case 0x36: storeLocal(5, in.a); return false;
            case 0x37: storeLocal(6, in.a); return false;
            case 0x38: storeLocal(7, in.a); return false;
            case 0x39: storeLocal(8, in.a); return false;
            case 0x3A: storeLocal(K_A, in.a); return false;
            case 0x84: killAliases(regForSlot(5, in.a)); emit(Isa.IINC, regForSlot(5, in.a), in.b); return false;
            case 0x2E: aloadReg(Isa.AGET_I, 5); return false;
            case 0x2F: aloadReg(Isa.AGET_J, 6); return false;
            case 0x30: aloadReg(Isa.AGET_F, 7); return false;
            case 0x31: aloadReg(Isa.AGET_D, 8); return false;
            case 0x32: aloadReg(Isa.AGET_A, K_A); return false;
            case 0x33: aloadReg(Isa.AGET_B, 5); return false;
            case 0x34: aloadReg(Isa.AGET_C, 5); return false;
            case 0x35: aloadReg(Isa.AGET_S, 5); return false;
            case 0x4F: astoreReg(Isa.APUT_I, 5); return false;
            case 0x50: astoreReg(Isa.APUT_J, 6); return false;
            case 0x51: astoreReg(Isa.APUT_F, 7); return false;
            case 0x52: astoreReg(Isa.APUT_D, 8); return false;
            case 0x53: astoreReg(Isa.APUT_A, K_A); return false;
            case 0x54: astoreReg(Isa.APUT_B, 5); return false;
            case 0x55: astoreReg(Isa.APUT_C, 5); return false;
            case 0x56: astoreReg(Isa.APUT_S, 5); return false;
            case 0x57: foldWord = -1; depth--; return false;
            case 0x58: {
                foldWord = -1;
                if (skinds[depth - 1] == 6 || skinds[depth - 1] == 8) depth--;
                else depth -= 2;
                return false;
            }
            case 0x59: return dupReg(1, 0);
            case 0x5A: return dupReg(1, 1);
            case 0x5B: return dupReg(1, 2);
            case 0x5C: return dupReg(2, 0);
            case 0x5D: return dupReg(2, 1);
            case 0x5E: return dupReg(2, 2);
            case 0x5F: {
                int tr = sregs[depth - 1], tk = skinds[depth - 1];
                sregs[depth - 1] = sregs[depth - 2]; skinds[depth - 1] = skinds[depth - 2];
                sregs[depth - 2] = tr; skinds[depth - 2] = tk;
                ensureStackOrder();
                return false;
            }
            case 0x60: case 0x64: case 0x68: case 0x6C: case 0x70:
            case 0x78: case 0x7A: case 0x7C: case 0x7E: case 0x80: case 0x82:
                return binop(in.op, 5);
            case 0x61: case 0x65: case 0x69: case 0x6D: case 0x71:
            case 0x79: case 0x7B: case 0x7D: case 0x7F: case 0x81: case 0x83:
                return binop(in.op, 6);
            case 0x62: case 0x66: case 0x6A: case 0x6E: case 0x72:
                return binop(in.op, 7);
            case 0x63: case 0x67: case 0x6B: case 0x6F: case 0x73:
                return binop(in.op, 8);
            case 0x74: return unop(Isa.INEG, 5);
            case 0x75: return unop(Isa.LNEG, 6);
            case 0x76: return unop(Isa.FNEG, 7);
            case 0x77: return unop(Isa.DNEG, 8);
            case 0x94: return cmpOp(Isa.LCMP, 6);
            case 0x95: return cmpOp(Isa.FCMPL, 7);
            case 0x96: return cmpOp(Isa.FCMPG, 7);
            case 0x97: return cmpOp(Isa.DCMPL, 8);
            case 0x98: return cmpOp(Isa.DCMPG, 8);
            case 0x85: return convReg(Isa.I2L, 6);
            case 0x86: return convReg(Isa.I2F, 7);
            case 0x87: return convReg(Isa.I2D, 8);
            case 0x88: return convReg(Isa.L2I, 5);
            case 0x89: return convReg(Isa.L2F, 7);
            case 0x8A: return convReg(Isa.L2D, 8);
            case 0x8B: return convReg(Isa.F2I, 5);
            case 0x8C: return convReg(Isa.F2L, 6);
            case 0x8D: return convReg(Isa.F2D, 8);
            case 0x8E: return convReg(Isa.D2I, 5);
            case 0x8F: return convReg(Isa.D2L, 6);
            case 0x90: return convReg(Isa.D2F, 7);
            case 0x91: return convReg(Isa.I2B, 5);
            case 0x92: return convReg(Isa.I2C, 5);
            case 0x93: return convReg(Isa.I2S, 5);
            case 0x99: return branch1(Isa.IFZ_EQ, in, 5);
            case 0x9A: return branch1(Isa.IFZ_NE, in, 5);
            case 0x9B: return branch1(Isa.IFZ_LT, in, 5);
            case 0x9C: return branch1(Isa.IFZ_GE, in, 5);
            case 0x9D: return branch1(Isa.IFZ_GT, in, 5);
            case 0x9E: return branch1(Isa.IFZ_LE, in, 5);
            case 0x9F: return branch2(Isa.IF_ICMP_EQ, in, 5);
            case 0xA0: return branch2(Isa.IF_ICMP_NE, in, 5);
            case 0xA1: return branch2(Isa.IF_ICMP_LT, in, 5);
            case 0xA2: return branch2(Isa.IF_ICMP_GE, in, 5);
            case 0xA3: return branch2(Isa.IF_ICMP_GT, in, 5);
            case 0xA4: return branch2(Isa.IF_ICMP_LE, in, 5);
            case 0xA5: return branch2(Isa.IF_ACMP_EQ, in, K_A);
            case 0xA6: return branch2(Isa.IF_ACMP_NE, in, K_A);
            case IFNULL: return branch1(Isa.IFNULL, in, K_A);
            case IFNONNULL: return branch1(Isa.IFNONNULL, in, K_A);
            case GOTO: {
                int t = pcToIdx(in.pc + in.a);
                emitJoinMoves(t);
                emit(Isa.GOTO, t);
                branchFixups.add(new int[]{outWords.size() - 1, t});
                schedule(t);
                return true;
            }
            case 0xAA: case 0xAB: return switchOp(in);
            case 0xB2: {
                int kind = fieldKind(in.a);
                String owner = refClass(in.a), name = fieldName(in.a), fdesc = fieldDesc(in.a);
                int refTag = cf.cp.get(in.a).tag;
                int opWord = outWords.size();
                if (needsFieldBridge(owner, fdesc)) {
                    String erased = "()" + eraseFieldDesc(fdesc);
                    String temp = "c$" + out.erasedBridges.size();
                    int cpIdx = out.addMethod(Isa.CALL_STATIC, out.owner, temp, erased);
                    out.consts.get(cpIdx).bridge = true;
                    out.erasedBridges.add(new String[]{String.valueOf(Isa.SFLD_GET), owner, name, fdesc, temp, erased, "getstatic",
                            "0", String.valueOf(cpIdx), String.valueOf(in.pc)});
                    int retK = retKind(erased.charAt(erased.indexOf(')') + 1));
                    int dst = T(depth, retK);
                    List<Integer> ops = new ArrayList<>();
                    if (retK >= 1 && retK <= 8) ops.add(retK);
                    ops.add(cpIdx); ops.add(dst); ops.add(0);
                    int op = retK == 0 ? Isa.INVOKE_V : retK == K_A ? Isa.INVOKE_A : Isa.INVOKE_W;
                    int[] arr = new int[ops.size()];
                    for (int i = 0; i < arr.length; i++) arr[i] = ops.get(i);
                    emit(op, arr);
                    recordSite(in, refTag, Isa.SFLD_GET, owner, name, fdesc, new int[0], new int[0],
                            dst, retK, cpIdx, op, true, opWord, false, "erased-bridge-keeps-legacy");
                    pushNew(retK);
                    return false;
                }
                int dst = T(depth, kind);
                int cpIdx = out.addField(Isa.SFLD_GET, owner, name, fdesc);
                emit(getsOp(kind), cpIdx, dst);
                recordSite(in, refTag, Isa.SFLD_GET, owner, name, fdesc, new int[0], new int[0],
                        dst, kind, cpIdx, getsOp(kind), false, opWord, false, "field-mode-legacy");
                pushNew(kind);
                return false;
            }
            case 0xB3: {
                int kind = fieldKind(in.a);
                String owner = refClass(in.a), name = fieldName(in.a), fdesc = fieldDesc(in.a);
                int refTag = cf.cp.get(in.a).tag;
                int v = takeTop(kind);
                int opWord = outWords.size();
                int[] inPacked = new int[]{(v << 1) | (kind == K_A ? 0 : 1)};
                int[] inKinds = new int[]{kind};
                if (needsFieldBridge(owner, fdesc)) {
                    String erased = "(" + eraseFieldDesc(fdesc) + ")V";
                    String temp = "c$" + out.erasedBridges.size();
                    int cpIdx = out.addMethod(Isa.CALL_STATIC, out.owner, temp, erased);
                    out.consts.get(cpIdx).bridge = true;
                    out.erasedBridges.add(new String[]{String.valueOf(Isa.SFLD_PUT), owner, name, fdesc, temp, erased, "putstatic",
                            "0", String.valueOf(cpIdx), String.valueOf(in.pc)});
                    emit(Isa.INVOKE_V, cpIdx, 1, inPacked[0]);
                    recordSite(in, refTag, Isa.SFLD_PUT, owner, name, fdesc, inPacked, inKinds,
                            -1, 0, cpIdx, Isa.INVOKE_V, true, opWord, false, "erased-bridge-keeps-legacy");
                    return false;
                }
                int cpIdx = out.addField(Isa.SFLD_PUT, owner, name, fdesc);
                emit(putsOp(kind), cpIdx, v);
                recordSite(in, refTag, Isa.SFLD_PUT, owner, name, fdesc, inPacked, inKinds,
                        -1, 0, cpIdx, putsOp(kind), false, opWord, false, "field-mode-legacy");
                return false;
            }
            case 0xB4: {
                int kind = fieldKind(in.a);
                String owner = refClass(in.a), name = fieldName(in.a), fdesc = fieldDesc(in.a);
                int refTag = cf.cp.get(in.a).tag;
                int o = takeTop(K_A);
                int opWord = outWords.size();
                int[] inPacked = new int[]{o << 1};
                int[] inKinds = new int[]{K_A};
                if (needsFieldBridge(owner, fdesc)) {
                    String erased = "(Ljava/lang/Object;)" + eraseFieldDesc(fdesc);
                    String temp = "c$" + out.erasedBridges.size();
                    int cpIdx = out.addMethod(Isa.CALL_STATIC, out.owner, temp, erased);
                    out.consts.get(cpIdx).bridge = true;
                    out.erasedBridges.add(new String[]{String.valueOf(Isa.FLD_GET), owner, name, fdesc, temp, erased, "getfield",
                            "0", String.valueOf(cpIdx), String.valueOf(in.pc)});
                    int retK = retKind(erased.charAt(erased.indexOf(')') + 1));
                    int dst = T(depth, retK);
                    List<Integer> ops = new ArrayList<>();
                    if (retK >= 1 && retK <= 8) ops.add(retK);
                    ops.add(cpIdx); ops.add(dst); ops.add(1); ops.add(inPacked[0]);
                    int op = retK == 0 ? Isa.INVOKE_V : retK == K_A ? Isa.INVOKE_A : Isa.INVOKE_W;
                    int[] arr = new int[ops.size()];
                    for (int i = 0; i < arr.length; i++) arr[i] = ops.get(i);
                    emit(op, arr);
                    recordSite(in, refTag, Isa.FLD_GET, owner, name, fdesc, inPacked, inKinds,
                            dst, retK, cpIdx, op, true, opWord, false, "erased-bridge-keeps-legacy");
                    sregs[depth] = dst;
                    skinds[depth] = retK;
                    depth++;
                    return false;
                }
                int dst = T(depth, kind);
                int cpIdx = out.addField(Isa.FLD_GET, owner, name, fdesc);
                emit(getfOp(kind), cpIdx, dst, o);
                recordSite(in, refTag, Isa.FLD_GET, owner, name, fdesc, inPacked, inKinds,
                        dst, kind, cpIdx, getfOp(kind), false, opWord, false, "field-mode-legacy");
                sregs[depth] = dst;
                skinds[depth] = kind;
                depth++;
                return false;
            }
            case 0xB5: {
                int kind = fieldKind(in.a);
                String owner = refClass(in.a), name = fieldName(in.a), fdesc = fieldDesc(in.a);
                int refTag = cf.cp.get(in.a).tag;
                int v = takeTop(kind);
                int o = takeTop(K_A);
                int opWord = outWords.size();
                int[] inPacked = new int[]{(v << 1) | (kind == K_A ? 0 : 1), o << 1};
                int[] inKinds = new int[]{kind, K_A};
                if (needsFieldBridge(owner, fdesc)) {
                    String erased = "(Ljava/lang/Object;" + eraseFieldDesc(fdesc) + ")V";
                    String temp = "c$" + out.erasedBridges.size();
                    int cpIdx = out.addMethod(Isa.CALL_STATIC, out.owner, temp, erased);
                    out.consts.get(cpIdx).bridge = true;
                    out.erasedBridges.add(new String[]{String.valueOf(Isa.FLD_PUT), owner, name, fdesc, temp, erased, "putfield",
                            "0", String.valueOf(cpIdx), String.valueOf(in.pc)});
                    // The erased bridge descriptor is (Object, field)V, so the call's operand
                    // order is receiver then value, unlike the direct PUTF_* encoding.
                    emit(Isa.INVOKE_V, cpIdx, 2, inPacked[1], inPacked[0]);
                    recordSite(in, refTag, Isa.FLD_PUT, owner, name, fdesc,
                            new int[]{inPacked[1], inPacked[0]}, new int[]{K_A, kind},
                            -1, 0, cpIdx, Isa.INVOKE_V, true, opWord, false, "erased-bridge-keeps-legacy");
                    return false;
                }
                int cpIdx = out.addField(Isa.FLD_PUT, owner, name, fdesc);
                emit(putfOp(kind), cpIdx, v, o);
                recordSite(in, refTag, Isa.FLD_PUT, owner, name, fdesc, inPacked, inKinds,
                        -1, 0, cpIdx, putfOp(kind), false, opWord, false, "field-mode-legacy");
                return false;
            }
            case 0xB6: case 0xB7: case 0xB8: case 0xB9: return invokeOp(in);
            case 0xBB: {
                int dst = T(depth, K_A);
                emit(Isa.NEW, dst, out.addClass(classRef(in.a)));
                uninitializedRegisters.put(dst, classRef(in.a));
                pushNew(K_A);
                return false;
            }
            case 0xBC: {
                int len = takeTop(5);
                int dst = T(depth, K_A);
                emit(Isa.NEWARR, dst, len, out.addPrimitive(atypeDesc(in.a)));
                sregs[depth] = dst;
                skinds[depth] = K_A;
                depth++;
                return false;
            }
            case 0xBD: {
                int len = takeTop(5);
                int dst = T(depth, K_A);
                emit(Isa.NEWARR, dst, len, out.addClass(classRef(in.a)));
                sregs[depth] = dst;
                skinds[depth] = K_A;
                depth++;
                return false;
            }
            case 0xBE: {
                int a = takeTop(K_A);
                int dst = T(depth, 5);
                emit(Isa.ALEN, dst, a);
                sregs[depth] = dst;
                skinds[depth] = 5;
                depth++;
                return false;
            }
            case ATHROW: {
                int o = takeTop(K_A);
                emit(Isa.ATHROW, o);
                return true;
            }
            case 0xC0: {
                int o = sregs[depth - 1];
                emit(Isa.CHECKCAST, o, out.addClass(classRef(in.a)));
                return false;
            }
            case 0xC1: {
                int o = takeTop(K_A);
                int dst = T(depth, 5);
                emit(Isa.INSTANCEOF, dst, o, out.addClass(classRef(in.a)));
                sregs[depth] = dst;
                skinds[depth] = 5;
                depth++;
                return false;
            }
            case 0xC2: { int o = takeTop(K_A); emit(Isa.MENTER, o); return false; }
            case 0xC3: { int o = takeTop(K_A); emit(Isa.MEXIT, o); return false; }
            case 0xC5: {
                int nd = in.b;
                int[] regs = new int[nd];
                for (int k = nd - 1; k >= 0; k--) regs[k] = takeTop(5);
                int dst = T(depth, K_A);
                int[] ops = new int[3 + nd];
                ops[0] = dst;
                ops[1] = out.addClass(classRef(in.a));
                ops[2] = nd;
                for (int k = 0; k < nd; k++) ops[3 + k] = (regs[k] << 1) | 1;
                emit(Isa.MULTINEWARR, ops);
                pushNew(K_A);
                return false;
            }
            case 0xAC: return retReg(Isa.RET_I, 5);
            case 0xAD: return retReg(Isa.RET_J, 6);
            case 0xAE: return retReg(Isa.RET_F, 7);
            case 0xAF: return retReg(Isa.RET_D, 8);
            case 0xB0: return retReg(Isa.RET_A, K_A);
            case 0xB1: emit(Isa.RET_V); return true;
            default: throw new LiftFail("reg: unhandled opcode 0x" + Integer.toHexString(in.op));
        }
    }

    // ---------------------------------------------------------------- reg helpers

    private int T(int d, int kind) { return kind == K_A ? rTempBase + d : wTempBase + d; }

    private void pushNew(int kind) {
        sregs[depth] = T(depth, kind);
        skinds[depth] = kind;
        depth++;
    }

    /** The register a slot's local lives in for the given kind family — int-family and
     *  reference uses of one slot get independent registers (javac reuses freed slots
     *  across type switches; the verifier forbids any cross-kind value flow). */
    private int regForSlot(int kind, int slot) {
        int reg = kind == K_A ? localRReg[slot] : localWReg[slot];
        if (reg < 0) throw new LiftFail("local slot " + slot + " never assigned for kind " + kind);
        return reg;
    }

    private void pushLocal(int kind, int slot) {
        sregs[depth] = regForSlot(kind, slot);
        skinds[depth] = kind;
        depth++;
    }

    private void storeLocal(int kind, int slot) {
        int v = takeTop(kind);
        int reg = regForSlot(kind, slot);
        killAliases(reg);
        emitMove(kind, reg, v);
    }

    private int takeTop(int expect) {
        if (depth <= 0) throw new LiftFail("stack underflow at pc " + curPc);
        int have = skinds[depth - 1];
        if (!kindMatches(have, expect)) throw new LiftFail("stack kind mismatch: want " + expect + " got " + have + " at pc " + curPc);
        depth--;
        return sregs[depth];
    }

    private void killAliases(int reg) {
        for (int dd = 0; dd < depth; dd++) {
            if (sregs[dd] == reg) {
                int k = skinds[dd];
                emitMove(k, T(dd, k), reg);
                sregs[dd] = T(dd, k);
            }
        }
    }

    private void emitMove(int kind, int dst, int src) {
        if (dst == src) return;
        if (kind == K_A && uninitializedRegisters.containsKey(src))
            throw unsupportedConstructorAlias("uninitialized reference copied to another register");
        int op;
        switch (kind) {
            case 6: op = Isa.LMOV; break;
            case 7: op = Isa.FMOV; break;
            case 8: op = Isa.DMOV; break;
            case K_A: op = Isa.AMOV; break;
            default: op = Isa.IMOV;
        }
        emit(op, dst, src);
    }

    private LiftFail unsupportedConstructorAlias(String reason) {
        return new LiftFail(CONSTRUCTOR_ALIAS_UNSUPPORTED, reason + " at bytecode pc " + curPc);
    }

    private void checkUninitializedStack() {
        if (uninitializedRegisters.isEmpty()) return;
        // A register deeper than any one of its aliases could be overwritten by a push.
        var entries = uninitializedRegisters.keySet().iterator();
        while (entries.hasNext()) {
            int register = entries.next();
            boolean live = false;
            for (int i = 0; i < depth; i++) {
                if (skinds[i] != K_A || sregs[i] != register) continue;
                if (register > T(i, K_A))
                    throw unsupportedConstructorAlias("stack rearrangement exposes an uninitialized register to reuse");
                live = true;
            }
            if (!live) entries.remove();
        }
    }

    private boolean retReg(int op, int kind) {
        int v = takeTop(kind);
        emit(op, v);
        return true;
    }

    private boolean binop(int jvmOp, int kind) {
        // long shifts take an int shift amount on top
        boolean shiftInt = kind == 6 && (jvmOp == 0x79 || jvmOp == 0x7B || jvmOp == 0x7D);
        int b = takeTop(shiftInt ? 5 : kind);
        int a = takeTop(kind);
        int dst = T(depth, kind);
        int immOp = FOLD_IMMEDIATES ? foldImmBinOp(jvmOp, kind) : -1;
        if (immOp >= 0 && foldWord >= 0 && foldKind == kind && !isOnStack(foldDst, kind)) {
            if (b == foldDst && a != foldDst) {
                truncateFold();
                if (kind == 6) emit(immOp, dst, a, foldLo, foldHi);
                else emit(immOp, dst, a, foldLo);
                sregs[depth] = dst;
                skinds[depth] = kind;
                depth++;
                return false;
            }
            if (a == foldDst && b != foldDst && commutativeImm(jvmOp)) {
                truncateFold();
                if (kind == 6) emit(immOp, dst, b, foldLo, foldHi);
                else emit(immOp, dst, b, foldLo);
                sregs[depth] = dst;
                skinds[depth] = kind;
                depth++;
                return false;
            }
        }
        emit(arithOp(jvmOp, kind), dst, a, b);
        sregs[depth] = dst;
        skinds[depth] = kind;
        depth++;
        return false;
    }

    private static int foldImmBinOp(int jvmOp, int kind) {
        if (kind == 5) {
            switch (jvmOp) {
                case 0x60: return Isa.IADD_I;
                case 0x64: return Isa.ISUB_I;
                case 0x68: return Isa.IMUL_I;
                case 0x7E: return Isa.IAND_I;
                case 0x80: return Isa.IOR_I;
                case 0x82: return Isa.IXOR_I;
                case 0x78: return Isa.ISHL_I;
                case 0x7A: return Isa.ISHR_I;
                case 0x7C: return Isa.IUSHR_I;
                default: return -1;
            }
        }
        if (kind == 6) {
            switch (jvmOp) {
                case 0x61: return Isa.LADD_I;
                case 0x65: return Isa.LSUB_I;
                default: return -1;
            }
        }
        return -1;
    }

    private static boolean commutativeImm(int jvmOp) {
        switch (jvmOp) {
            case 0x60: case 0x68: case 0x7E: case 0x80: case 0x82:   // iadd imul iand ior ixor
            case 0x61:                                               // ladd
                return true;
            default: return false;
        }
    }

    private static int arithOp(int jvmOp, int kind) {
        switch (jvmOp) {
            case 0x60: return Isa.IADD;
            case 0x64: return Isa.ISUB;
            case 0x68: return Isa.IMUL;
            case 0x6C: return Isa.IDIV;
            case 0x70: return Isa.IREM;
            case 0x78: return Isa.ISHL;
            case 0x7A: return Isa.ISHR;
            case 0x7C: return Isa.IUSHR;
            case 0x7E: return Isa.IAND;
            case 0x80: return Isa.IOR;
            case 0x82: return Isa.IXOR;
            case 0x61: return Isa.LADD;
            case 0x65: return Isa.LSUB;
            case 0x69: return Isa.LMUL;
            case 0x6D: return Isa.LDIV;
            case 0x71: return Isa.LREM;
            case 0x79: return Isa.LSHL;
            case 0x7B: return Isa.LSHR;
            case 0x7D: return Isa.LUSHR;
            case 0x7F: return Isa.LAND;
            case 0x81: return Isa.LOR;
            case 0x83: return Isa.LXOR;
            case 0x62: return Isa.FADD;
            case 0x66: return Isa.FSUB;
            case 0x6A: return Isa.FMUL;
            case 0x6E: return Isa.FDIV;
            case 0x72: return Isa.FREM;
            case 0x63: return Isa.DADD;
            case 0x67: return Isa.DSUB;
            case 0x6B: return Isa.DMUL;
            case 0x6F: return Isa.DDIV;
            case 0x73: return Isa.DREM;
            default: throw new LiftFail("arith 0x" + Integer.toHexString(jvmOp));
        }
    }

    private boolean unop(int vmOp, int kind) {
        int a = takeTop(kind);
        int dst = T(depth, kind);
        emit(vmOp, dst, a);
        sregs[depth] = dst;
        skinds[depth] = kind;
        depth++;
        return false;
    }

    private boolean cmpOp(int vmOp, int kind) {
        int b = takeTop(kind);
        int a = takeTop(kind);
        int dst = T(depth, 5);
        emit(vmOp, dst, a, b);
        sregs[depth] = dst;
        skinds[depth] = 5;
        depth++;
        return false;
    }

    private boolean convReg(int vmOp, int toKind) {
        int a = takeTopAny();
        int dst = T(depth, toKind);   // depth already decremented: dest sits at the popped slot
        emit(vmOp, dst, a);
        sregs[depth] = dst;
        skinds[depth] = toKind;
        depth++;
        return false;
    }

    private int takeTopAny() { depth--; return sregs[depth]; }

    private boolean branch1(int vmOp, Bytecode.Insn in, int kind) {
        int a = takeTop(kind);
        int target = pcToIdx(in.pc + in.a);
        checkUninitializedEdge();
        if (!needsJoinMoves(target)) {
            emit(vmOp, a, target);
            branchFixups.add(new int[]{outWords.size() - 1, target});
        } else {
            int skipBlock = -(++synthBlockSeq);
            emit(invertBranch(vmOp), a, skipBlock);
            branchFixups.add(new int[]{outWords.size() - 1, skipBlock});
            emitJoinMoves(target);
            emit(Isa.GOTO, target);
            branchFixups.add(new int[]{outWords.size() - 1, target});
            blockVpc.put(skipBlock, outWords.size());
        }
        schedule(target);
        return false;   // fallthrough continues
    }

    private boolean branch2(int vmOp, Bytecode.Insn in, int kind) {
        int b = takeTop(kind);
        int a = takeTop(kind);
        int target = pcToIdx(in.pc + in.a);
        if (kind == 5 && FOLD_IMMEDIATES && foldWord >= 0 && foldKind == 5 && !isOnStack(foldDst, 5)) {
            int immOp = -1, areg = 0;
            if (b == foldDst && a != foldDst) { immOp = ifImm(vmOp, false); areg = a; }
            else if (a == foldDst && b != foldDst) { immOp = ifImm(vmOp, true); areg = b; }
            if (immOp >= 0) {
                truncateFold();
                checkUninitializedEdge();
                if (!needsJoinMoves(target)) {
                    emit(immOp, areg, foldLo, target);
                    branchFixups.add(new int[]{outWords.size() - 1, target});
                } else {
                    int skipBlock = -(++synthBlockSeq);
                    emit(invertBranch(immOp), areg, foldLo, skipBlock);
                    branchFixups.add(new int[]{outWords.size() - 1, skipBlock});
                    emitJoinMoves(target);
                    emit(Isa.GOTO, target);
                    branchFixups.add(new int[]{outWords.size() - 1, target});
                    blockVpc.put(skipBlock, outWords.size());
                }
                schedule(target);
                return false;
            }
        }
        checkUninitializedEdge();
        if (!needsJoinMoves(target)) {
            emit(vmOp, a, b, target);
            branchFixups.add(new int[]{outWords.size() - 1, target});
        } else {
            int skipBlock = -(++synthBlockSeq);
            emit(invertBranch(vmOp), a, b, skipBlock);
            branchFixups.add(new int[]{outWords.size() - 1, skipBlock});
            emitJoinMoves(target);
            emit(Isa.GOTO, target);
            branchFixups.add(new int[]{outWords.size() - 1, target});
            blockVpc.put(skipBlock, outWords.size());
        }
        schedule(target);
        return false;
    }

    private boolean isOnStack(int reg, int kind) {
        boolean ref = kind == K_A;
        for (int i = 0; i < depth; i++) {
            if ((skinds[i] == K_A) == ref && sregs[i] == reg) return true;
        }
        return false;
    }

    private static int invertBranch(int vmOp) {
        switch (vmOp) {
            case Isa.IFZ_EQ: return Isa.IFZ_NE;
            case Isa.IFZ_NE: return Isa.IFZ_EQ;
            case Isa.IFZ_LT: return Isa.IFZ_GE;
            case Isa.IFZ_GE: return Isa.IFZ_LT;
            case Isa.IFZ_GT: return Isa.IFZ_LE;
            case Isa.IFZ_LE: return Isa.IFZ_GT;
            case Isa.IF_ICMP_EQ: return Isa.IF_ICMP_NE;
            case Isa.IF_ICMP_NE: return Isa.IF_ICMP_EQ;
            case Isa.IF_ICMP_LT: return Isa.IF_ICMP_GE;
            case Isa.IF_ICMP_GE: return Isa.IF_ICMP_LT;
            case Isa.IF_ICMP_GT: return Isa.IF_ICMP_LE;
            case Isa.IF_ICMP_LE: return Isa.IF_ICMP_GT;
            case Isa.IF_ACMP_EQ: return Isa.IF_ACMP_NE;
            case Isa.IF_ACMP_NE: return Isa.IF_ACMP_EQ;
            case Isa.IFNULL: return Isa.IFNONNULL;
            case Isa.IFNONNULL: return Isa.IFNULL;
            case Isa.IF_IMM_EQ: return Isa.IF_IMM_NE;
            case Isa.IF_IMM_NE: return Isa.IF_IMM_EQ;
            case Isa.IF_IMM_LT: return Isa.IF_IMM_GE;
            case Isa.IF_IMM_GE: return Isa.IF_IMM_LT;
            case Isa.IF_IMM_GT: return Isa.IF_IMM_LE;
            case Isa.IF_IMM_LE: return Isa.IF_IMM_GT;
            default: throw new LiftFail("cannot invert branch opcode " + vmOp);
        }
    }

    private static int ifImm(int vmOp, boolean swapped) {
        switch (vmOp) {
            case Isa.IF_ICMP_EQ: return Isa.IF_IMM_EQ;
            case Isa.IF_ICMP_NE: return Isa.IF_IMM_NE;
            case Isa.IF_ICMP_LT: return swapped ? Isa.IF_IMM_GT : Isa.IF_IMM_LT;
            case Isa.IF_ICMP_GE: return swapped ? Isa.IF_IMM_LE : Isa.IF_IMM_GE;
            case Isa.IF_ICMP_GT: return swapped ? Isa.IF_IMM_LT : Isa.IF_IMM_GT;
            case Isa.IF_ICMP_LE: return swapped ? Isa.IF_IMM_GE : Isa.IF_IMM_LE;
            default: return -1;
        }
    }

    private void aloadReg(int vmOp, int kind) {
        int idx = takeTop(5);
        int arr = takeTop(K_A);
        int dst = T(depth, kind);
        emit(vmOp, arr, idx, dst);
        pushNew(kind);
    }

    private void astoreReg(int vmOp, int kind) {
        int v = takeTop(kind);
        int idx = takeTop(5);
        int arr = takeTop(K_A);
        emit(vmOp, arr, idx, v);
    }

    private boolean dupReg(int copySlots, int anchorSlots) {
        foldWord = -1;
        int e = entriesFor(skinds, depth, copySlots, 0);
        int[] cr = new int[e], ck = new int[e];
        for (int i = 0; i < e; i++) { cr[i] = sregs[depth - e + i]; ck[i] = skinds[depth - e + i]; }
        if (anchorSlots == 0) {
            for (int i = 0; i < e; i++) { sregs[depth + i] = cr[i]; skinds[depth + i] = ck[i]; }
            depth += e;
            return false;
        }
        int ae = entriesFor(skinds, depth, anchorSlots, e);
        int at = depth - e - ae;
        for (int i = depth + e - 1; i >= at + e; i--) { sregs[i] = sregs[i - e]; skinds[i] = skinds[i - e]; }
        for (int i = 0; i < e; i++) { sregs[at + i] = cr[i]; skinds[at + i] = ck[i]; }
        depth += e;
        ensureStackOrder();
        return false;
    }

    private boolean switchOp(Bytecode.Insn in) {
        int v = takeTop(5);
        int[] spec;
        if (in.op == 0xAA) {
            int n = in.targets.length - 1;
            spec = new int[3 + n];
            spec[0] = in.a;
            spec[1] = in.b;
            spec[2] = pcToIdx(in.pc + in.targets[0]);
            for (int k = 0; k < n; k++) spec[3 + k] = pcToIdx(in.pc + in.targets[1 + k]);
            for (int k = 2; k < spec.length; k++) switchPatches.add(new Object[]{spec, k});
        } else {
            int n = in.a;
            int[] pairs = bc.lookupPairs.get(in.pc);
            spec = new int[2 + n * 2];
            spec[0] = pcToIdx(in.pc + in.targets[0]);
            spec[1] = n;
            for (int k = 0; k < n; k++) {
                spec[2 + 2 * k] = pairs[2 * k];
                spec[3 + 2 * k] = pcToIdx(in.pc + in.targets[1 + k]);
            }
            switchPatches.add(new Object[]{spec, 0});
            for (int k = 0; k < n; k++) switchPatches.add(new Object[]{spec, 3 + 2 * k});
        }
        int cpIdx = out.addSwitch(spec);
        // all switch targets share the same post-pop entry depth
        int defTarget = pcToIdx(in.pc + in.targets[0]);
        if (needsJoinMoves(defTarget)) {
            int targetDepth = shapeDepth[defTarget];
            boolean overwritten = false;
            int remapped = -1;
            for (int dd = 0; dd < targetDepth; dd++) {
                if (skinds[dd] != K_A && sregs[dd] != T(dd, skinds[dd]) && T(dd, skinds[dd]) == v) overwritten = true;
                if (skinds[dd] != K_A && sregs[dd] == v) remapped = T(dd, skinds[dd]);
            }
            if (overwritten) {
                if (remapped >= 0) {
                    emitJoinMoves(defTarget);
                    v = remapped;
                } else {
                    int swScratch = wTempBase + maxDepth + 1;
                    needSwitchScratch = true;
                    emitMove(5, swScratch, v);
                    emitJoinMoves(defTarget);
                    v = swScratch;
                }
            } else {
                emitJoinMoves(defTarget);
            }
        } else {
            checkUninitializedEdge();
        }
        emit(in.op == 0xAA ? Isa.TSWITCH : Isa.LSWITCH, v, cpIdx);
        for (int k = 0; k < in.targets.length; k++) schedule(pcToIdx(in.pc + in.targets[k]));
        return true;
    }

    /** Typed fields retain direct field site operand order (putfield: value, receiver).
     *  The adapter loads these registers in JVM operand order before the real opcode. */
    private boolean emitTypedField(Bytecode.Insn in) {
        if (FIELD_TYPED.equals("legacy")) return false;
        String reason = fieldLegacyReason(in);
        if (reason != null) {
            if (FIELD_TYPED.equals("typed-required")) {
                String code = switch (reason) {
                    case "erased-bridge-keeps-legacy" -> "TYPED_FIELD_ERASED_BRIDGE";
                    case "final-field-write-keeps-legacy" -> "TYPED_FIELD_FINAL_WRITE";
                    case "inaccessible-field-value-type-keeps-legacy" -> "TYPED_FIELD_REFERENCE_ACCESS";
                    default -> "TYPED_FIELD_METADATA_UNAVAILABLE";
                };
                throw new LiftFail(code, "typed-required: field pc " + in.pc + " "
                        + refClass(in.a) + "." + fieldName(in.a) + ":" + fieldDesc(in.a) + " " + reason);
            }
            return false;
        }
        boolean setter = in.op == 0xB3 || in.op == 0xB5;
        boolean instance = in.op == 0xB4 || in.op == 0xB5;
        int kind = fieldKind(in.a);
        int value = setter ? takeTop(kind) : -1;
        int receiver = instance ? takeTop(K_A) : -1;
        int[] inputs = new int[(instance ? 1 : 0) + (setter ? 1 : 0)];
        int[] kinds = new int[inputs.length];
        if (setter) {
            inputs[0] = (value << 1) | (kind == K_A ? 0 : 1);
            kinds[0] = kind;
        }
        if (instance) {
            int at = setter ? 1 : 0;
            inputs[at] = receiver << 1;
            kinds[at] = K_A;
        }
        int callKind = instance ? (setter ? Isa.FLD_PUT : Isa.FLD_GET)
                : (setter ? Isa.SFLD_PUT : Isa.SFLD_GET);
        int dst = setter ? -1 : T(depth, kind);
        int cpIdx = out.addField(callKind, refClass(in.a), fieldName(in.a), fieldDesc(in.a));
        int opWord = outWords.size();
        emit(Isa.TYPED_FIELD, in.pc);
        recordSite(in, cf.cp.get(in.a).tag, callKind, refClass(in.a), fieldName(in.a), fieldDesc(in.a),
                inputs, kinds, dst, setter ? 0 : kind, cpIdx, Isa.TYPED_FIELD, false, opWord,
                true, "typed-auto-eligible");
        if (!setter) pushNew(kind);
        return true;
    }

    private String fieldLegacyReason(Bytecode.Insn in) {
        String owner = refClass(in.a), name = fieldName(in.a), desc = fieldDesc(in.a);
        if (needsFieldBridge(owner, desc)) return "erased-bridge-keeps-legacy";
        if (in.op == 0xB3 || in.op == 0xB5) {
            FieldLookup field = findField(owner, name, desc, new HashSet<>());
            if (!field.complete || field.access == null) return "field-metadata-unavailable-keeps-legacy";
            // Moving a final write into any static adapter changes its legal initializer
            // boundary (including pre-Java-9 classfiles). Never generate that setter.
            if ((field.access & org.objectweb.asm.Opcodes.ACC_FINAL) != 0) return "final-field-write-keeps-legacy";
            // A valid putfield can carry an inaccessible descriptor type without an
            // explicit checkcast. Reconstructing that value from Object would add an
            // access error, so keep the qualified legacy path rather than cast hidden.
            int at = 0;
            while (desc.charAt(at) == '[') at++;
            if (desc.charAt(at) == 'L') {
                String type = desc.substring(at + 1, desc.length() - 1);
                ClassFile valueType = fieldClass(type);
                if (valueType == null) return "field-metadata-unavailable-keeps-legacy";
                boolean samePayloadPackage = !type.startsWith("java/")
                        && packageOf(type).equals(packageOf(out.owner));
                if ((valueType.access & ClassFile.ACC_PUBLIC) == 0 && !samePayloadPackage)
                    return "inaccessible-field-value-type-keeps-legacy";
            }
        }
        return null;
    }

    private static String packageOf(String name) {
        int slash = name.lastIndexOf('/');
        return slash < 0 ? "" : name.substring(0, slash);
    }

    private record FieldLookup(boolean complete, Integer access) {}
    private static final FieldLookup FIELD_UNKNOWN = new FieldLookup(false, null);
    private static final FieldLookup FIELD_MISSING = new FieldLookup(true, null);
    private final Map<String, ClassFile> platformFieldClasses = new HashMap<>();

    /** JVMS field resolution: declaration, direct superinterfaces recursively, superclass.
     *  Unknown interface metadata cannot be skipped in favor of a non-final superclass field. */
    private FieldLookup findField(String owner, String name, String desc, Set<String> seen) {
        if (!seen.add(owner)) return FIELD_MISSING;
        ClassFile metadata = fieldClass(owner);
        if (metadata == null) return FIELD_UNKNOWN;
        for (ClassFile.Member field : metadata.fields)
            if (field.name(metadata).equals(name) && field.desc(metadata).equals(desc))
                return new FieldLookup(true, field.access);
        for (int iface : metadata.interfaces) {
            String parent = metadata.cp.get(metadata.cp.get(iface).i1).utf8Text();
            FieldLookup result = findField(parent, name, desc, seen);
            if (!result.complete || result.access != null) return result;
        }
        if (metadata.superClass == 0) return FIELD_MISSING;
        String parent = metadata.cp.get(metadata.cp.get(metadata.superClass).i1).utf8Text();
        return findField(parent, name, desc, seen);
    }

    private ClassFile fieldClass(String owner) {
        ClassFile metadata = owner.equals(cf.className()) ? cf : FIELD_CLASSES.get(owner);
        if (metadata == null && owner.startsWith("java/")) {
            metadata = platformFieldClasses.get(owner);
            if (metadata == null) {
                try (var input = ClassLoader.getPlatformClassLoader().getResourceAsStream(owner + ".class")) {
                    if (input == null) return null;
                    metadata = net.allenpixel.obfuscator.nativetool.classfile.ClassReader.parse(input.readAllBytes());
                    platformFieldClasses.put(owner, metadata);
                } catch (java.io.IOException | RuntimeException unavailable) {
                    return null;
                }
            }
        }
        return metadata;
    }

    private boolean invokeOp(Bytecode.Insn in) {
        String desc = methodDesc(in.a);
        int[] pk = paramKinds(desc);
        boolean isInit = "<init>".equals(methodName(in.a));
        int kind;
        if (in.op == 0xB8) kind = Isa.CALL_STATIC;
        else if (in.op == 0xB9) kind = Isa.CALL_ITF;
        else if (isInit) kind = Isa.CALL_NEW;
        else if (in.op == 0xB7) kind = refClass(in.a).equals(out.owner) ? Isa.CALL_PRIVATE : Isa.CALL_SUPER;
        else kind = Isa.CALL_VIRTUAL;

        int nParams = pk.length;
        int[] argRegs = new int[nParams];
        int[] argKinds = new int[nParams];
        for (int k = nParams - 1; k >= 0; k--) {
            argKinds[k] = skinds[depth - 1];
            argRegs[k] = takeTopAny();
        }
        // Every instance call (including <init>) consumes its receiver on the JVM stack;
        // the register model nets out the same way as the shape pass.
        boolean hasRecv = in.op != 0xB8;
        int recv = hasRecv ? takeTop(K_A) : -1;
        if (kind == Isa.CALL_NEW && !refClass(in.a).equals(uninitializedRegisters.remove(recv)))
            throw unsupportedConstructorAlias("constructor receiver has no matching allocation in this block");
        // The constructor MethodHandle takes only the parameters: it builds and returns
        // its own instance, and the handler writes that back into the receiver register
        // (the Unsafe-allocated shell's slot), so the receiver is not an MH argument.
        int n = nParams + (hasRecv && kind != Isa.CALL_NEW ? 1 : 0);

        char retCh = desc.charAt(desc.indexOf(')') + 1);
        int retKind = retKind(retCh);

        if (kind == Isa.CALL_NEW) retKind = K_A;

        int cpIdx;
        int constKind;
        boolean erasedBridge;
        int refTag = cf.cp.get(in.a).tag;
        if (needsMethodBridge(refClass(in.a), desc)) {
            erasedBridge = true;
            // R6 first: an erased bridge also preserves super dispatch (the
            // bridge body uses invokespecial) while staying lazy.
            String origOwner = refClass(in.a), origName = methodName(in.a);
            String erased;
            if (kind == Isa.CALL_NEW) {
                erased = "(" + erasedParams(desc) + ")Ljava/lang/Object;";
            } else if (hasRecv) {
                erased = "(Ljava/lang/Object;" + erasedParams(desc) + ")" + erasedReturn(desc);
            } else {
                erased = erasedMethodDesc(desc);
            }
            String temp = "c$" + out.erasedBridges.size();
            cpIdx = out.addMethod(Isa.CALL_STATIC, out.owner, temp, erased);
            out.consts.get(cpIdx).bridge = true;
            out.erasedBridges.add(new String[]{String.valueOf(kind), origOwner, origName, desc, temp, erased, "method",
                    String.valueOf(refTag), String.valueOf(cpIdx), String.valueOf(in.pc)});
            constKind = Isa.CALL_STATIC;
        } else if (kind == Isa.CALL_SUPER) {
            erasedBridge = false;
            String bridge = "v$" + out.superBridges.size();
            out.superBridges.add(new String[]{refClass(in.a), methodName(in.a), desc, bridge,
                    cf.cp.get(in.a).tag == Cp.IFACEMETHODREF ? "interface" : "class"});
            cpIdx = out.addMethod(kind, out.owner, bridge, desc);
            constKind = kind;
        } else {
            erasedBridge = false;
            cpIdx = out.addMethod(kind, refClass(in.a), methodName(in.a), desc);
            constKind = kind;
        }

        List<Integer> ops = new ArrayList<>();
        if (retKind >= 1 && retKind <= 8) ops.add(retKind);   // ukind (W)
        ops.add(cpIdx);
        int dst = retKind == 0 ? -1 : kind == Isa.CALL_NEW ? recv : T(depth, retKind);
        if (retKind != 0) ops.add(dst);
        ops.add(n);
        int[] inPacked = new int[n];
        int[] inKinds = new int[n];
        int ip = 0;
        if (hasRecv && kind != Isa.CALL_NEW) {
            ops.add(recv << 1);
            inPacked[ip] = recv << 1;
            inKinds[ip] = K_A;
            ip++;
        }
        for (int k = 0; k < nParams; k++) {
            int packed = argKinds[k] == K_A ? (argRegs[k] << 1) : ((argRegs[k] << 1) | 1);
            ops.add(packed);
            inPacked[ip] = packed;
            inKinds[ip] = argKinds[k];
            ip++;
        }
        if (ip != n) throw new LiftFail("invoke site register count mismatch");

        // P2-T5 route: virtual/interface/static non-erased sites can execute through a
        // per-site (Frame)void adapter in the original caller. Constructors, super/private
        // calls and erased bridges keep the legacy route — their P1-verified helper
        // identities and laziness are the point of those paths, not boxing overhead.
        boolean typedEligible = !erasedBridge
                && (kind == Isa.CALL_STATIC || kind == Isa.CALL_VIRTUAL || kind == Isa.CALL_ITF);
        if (INVOKE_TYPED.equals("typed-required") && !typedEligible)
            throw new LiftFail("TYPED_INVOKE_UNSUPPORTED", "typed-required: pc " + in.pc + " (" + callKindName(kind) + " "
                    + refClass(in.a) + "." + methodName(in.a) + desc + ") cannot take the typed route");
        boolean typed = !INVOKE_TYPED.equals("legacy") && typedEligible;
        String routeReason = typed ? "typed-auto-eligible"
                : !INVOKE_TYPED.equals("legacy")
                ? (erasedBridge ? "erased-bridge-keeps-legacy" : "special-or-constructor-keeps-legacy")
                : "invoke-mode-legacy";
        int op = typed ? Isa.TYPED_INVOKE
                : retKind == 0 ? Isa.INVOKE_V : retKind == K_A ? Isa.INVOKE_A : Isa.INVOKE_W;
        int opWord = outWords.size();
        if (typed) {
            // The operand is the original PC, the same id the site table and the adapter
            // receipt use; the whole single-operation call lives in the adapter body.
            emit(op, in.pc);
        } else {
            int[] arr = new int[ops.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = ops.get(i);
            emit(op, arr);
        }
        recordSite(in, refTag, kind, refClass(in.a), methodName(in.a), desc, inPacked, inKinds,
                dst, retKind, cpIdx, op, erasedBridge, opWord, typed, routeReason);
        if (retKind != 0 && kind != Isa.CALL_NEW) pushNew(retKind);
        return false;
    }

    private static String callKindName(int kind) {
        switch (kind) {
            case Isa.CALL_STATIC: return "static";
            case Isa.CALL_VIRTUAL: return "virtual";
            case Isa.CALL_ITF: return "interface";
            case Isa.CALL_PRIVATE: return "private";
            case Isa.CALL_SUPER: return "super";
            case Isa.CALL_NEW: return "constructor";
            default: return "kind" + kind;
        }
    }

    // ---------------------------------------------------------------- edges & patches

    private void checkUninitializedEdge() {
        for (int i = 0; i < depth; i++) {
            if (skinds[i] == K_A && uninitializedRegisters.containsKey(sregs[i]))
                throw unsupportedConstructorAlias("uninitialized reference crosses a basic block boundary");
        }
    }

    private boolean needsJoinMoves(int target) {
        int targetDepth = shapeDepth[target];
        if (targetDepth > depth) throw new LiftFail("edge depth underflow at pc " + curPc);
        for (int dd = 0; dd < targetDepth; dd++) {
            if (sregs[dd] != T(dd, skinds[dd])) return true;
        }
        return false;
    }

    /** Preserves the invariant that no temp register above depth is live in sregs[0..depth-1].
     *  swap / dup_x* can move a higher temp T(j) below slot j; materializing the stack into
     *  canonical T(0..depth-1) prevents subsequent pushes from clobbering live stack values. */
    private void ensureStackOrder() {
        boolean violated = false;
        for (int dd = 0; dd < depth; dd++) {
            int k = skinds[dd];
            int base = k == K_A ? rTempBase : wTempBase;
            if (sregs[dd] >= base && sregs[dd] > T(dd, k)) { violated = true; break; }
        }
        if (!violated) return;
        int[] mdst = new int[depth], msrc = new int[depth], mk = new int[depth];
        int n = 0;
        for (int dd = 0; dd < depth; dd++) {
            int k = skinds[dd];
            if (sregs[dd] != T(dd, k)) { mdst[n] = T(dd, k); msrc[n] = sregs[dd]; mk[n] = k; n++; }
        }
        emitParallelMoves(mdst, msrc, mk, n);
        for (int dd = 0; dd < depth; dd++) sregs[dd] = T(dd, skinds[dd]);
    }

    /** Materializes the current stack values into the target block's canonical entry temps.
     *  Parallel-move cycles (swap-shaped edges) are broken one cycle at a time with one scratch slot. */
    private void emitJoinMoves(int target) {
        checkUninitializedEdge();
        int targetDepth = shapeDepth[target];
        if (targetDepth > depth) throw new LiftFail("edge depth underflow at pc " + curPc);
        int[] mdst = new int[targetDepth], msrc = new int[targetDepth], mk = new int[targetDepth];
        int n = 0;
        for (int dd = 0; dd < targetDepth; dd++) {
            int k = skinds[dd];
            if (sregs[dd] != T(dd, k)) { mdst[n] = T(dd, k); msrc[n] = sregs[dd]; mk[n] = k; n++; }
        }
        emitParallelMoves(mdst, msrc, mk, n);
    }

    private void emitParallelMoves(int[] mdst, int[] msrc, int[] mk, int n) {
        boolean[] done = new boolean[n];
        int remaining = n;
        while (remaining > 0) {
            boolean progressed = false;
            for (int i = 0; i < n; i++) {
                if (done[i]) continue;
                boolean dstIsSrc = false;
                boolean refBank = mk[i] == K_A;
                for (int j = 0; j < n; j++) {
                    if (!done[j] && i != j && msrc[j] == mdst[i] && (mk[j] == K_A) == refBank) {
                        dstIsSrc = true;
                        break;
                    }
                }
                if (!dstIsSrc) {
                    emitMove(mk[i], mdst[i], msrc[i]);
                    done[i] = true;
                    remaining--;
                    progressed = true;
                }
            }
            if (!progressed) {
                for (int i = 0; i < n; i++) {
                    if (!done[i]) {
                        boolean refBank = mk[i] == K_A;
                        int scratch = refBank ? rTempBase + maxDepth + 1 : wTempBase + maxDepth;
                        int saved = msrc[i];
                        emitMove(mk[i], scratch, saved);
                        for (int j = 0; j < n; j++) {
                            if (!done[j] && msrc[j] == saved && (mk[j] == K_A) == refBank) msrc[j] = scratch;
                        }
                        break;
                    }
                }
            }
        }
    }

    private void emitGotoWithMoves(int target) {
        emitJoinMoves(target);
        emit(Isa.GOTO, target);
        branchFixups.add(new int[]{outWords.size() - 1, target});
        schedule(target);
    }

    private void shuffleRanges(java.util.Random rnd) {
        // Blocks are contiguous word ranges and every block end carries explicit control
        // flow, so physical order is free to permute — zero runtime cost, layout no longer
        // mirrors source order. The method's entry block stays at word 0 (the interpreter
        // always enters at vpc 0); everything else is Fisher-Yates shuffled.
        java.util.TreeSet<Integer> starts = new java.util.TreeSet<>(blockVpc.values());
        int m = starts.size();
        int[] s = new int[m];
        int si = 0;
        for (int v : starts) s[si++] = v;
        int n = outWords.size();
        Integer[] order = new Integer[m];
        for (int i = 0; i < m; i++) order[i] = i;
        // s[0] == 0 is the entry block: pin it, shuffle the rest
        java.util.Collections.shuffle(Arrays.asList(order).subList(1, m), rnd);
        int[] wordRemap = new int[n];
        HashMap<Integer, Integer> vpcRemap = new HashMap<>();
        List<Integer> newWords = new ArrayList<>(n), newWordPc = new ArrayList<>(n), newOpc = new ArrayList<>(opcodeAt.size());
        int pos = 0;
        for (int k = 0; k < m; k++) {
            int bi = order[k];
            int from = s[bi], to = bi + 1 < m ? s[bi + 1] : n;
            vpcRemap.put(s[bi], pos);
            for (int w = from; w < to; w++) {
                wordRemap[w] = pos;
                newWords.add(outWords.get(w));
                newWordPc.add(wordPc.get(w));
                pos++;
            }
        }
        for (int w : opcodeAt) newOpc.add(wordRemap[w]);
        opcodeAt.clear();
        opcodeAt.addAll(newOpc);
        outWords.clear();
        outWords.addAll(newWords);
        wordPc.clear();
        wordPc.addAll(newWordPc);
        for (int[] f : branchFixups) {
            f[0] = wordRemap[f[0]];
            Integer nv = vpcRemap.get(outWords.get(f[0]));
            if (nv == null) throw new LiftFail("shuffle lost branch target");
            outWords.set(f[0], nv);
        }
        for (Object[] p : switchPatches) {
            int[] spec = (int[]) p[0];
            int slot = (Integer) p[1];
            Integer nv = vpcRemap.get(spec[slot]);
            if (nv == null) throw new LiftFail("shuffle lost switch target");
            spec[slot] = nv;
        }
        for (Map.Entry<Integer, Integer> e : blockVpc.entrySet()) e.setValue(vpcRemap.get(e.getValue()));
        for (BridgePlan p : out.sites) {
            if (p.opWord < 0 || p.opWord >= n) throw new LiftFail("site opcode word out of range");
            p.opVpc = wordRemap[p.opWord];
        }
    }

    private void patch() {
        // branch targets and handlers are always block starts; their entry word was
        // recorded when the block was emitted (a block whose first insn emits nothing
        // still owns the next emitted word, so outWords.size() at entry is exact)
        for (int[] f : branchFixups) {
            Integer t = blockVpc.get(f[1]);
            if (t == null) throw new LiftFail("branch target is not a block start (insn " + f[1] + ")");
            if (DEBUG) System.err.println("  fixup word=" + f[0] + " -> insn " + f[1]
                    + (f[1] >= 0 ? " (pc " + bc.insns.get(f[1]).pc + ")" : " (synth)") + " vpc=" + t);
            outWords.set(f[0], t);
        }
        for (Object[] p : switchPatches) {
            int[] spec = (int[]) p[0];
            int slot = (Integer) p[1];
            Integer target = blockVpc.get(spec[slot]);
            if (target == null) throw new LiftFail("switch target is not a block start");
            spec[slot] = target;
        }
        if (SHUFFLE_BLOCKS && blockVpc.size() > 1) shuffleRanges(random);
        else for (BridgePlan p : out.sites) p.opVpc = p.opWord;
        int[] program = new int[outWords.size()];
        for (int i = 0; i < program.length; i++) program[i] = outWords.get(i);
        out.program = program;
        int[] opw = new int[opcodeAt.size()];
        for (int i = 0; i < opw.length; i++) opw[i] = opcodeAt.get(i);
        out.opcodeWords = opw;
        out.pcMap = new int[program.length];
        for (int i = 0; i < program.length; i++) out.pcMap[i] = wordPc.get(i);
        // Emission follows the CFG worklist (handlers can precede their try body), so the
        // site list is re-sorted to the original bytecode order the runtime table promises.
        out.sites.sort((a, b) -> Integer.compare(a.siteId, b.siteId));
        int previousSite = -1;
        for (BridgePlan p : out.sites) {
            if (p.opVpc < 0 || p.opVpc >= program.length)
                throw new LiftFail("site opcode word out of range at pc " + p.siteId);
            if (p.siteId <= previousSite) throw new LiftFail("duplicate site pc " + p.siteId);
            previousSite = p.siteId;
            if (program[p.opVpc] != p.vmOpcode)
                throw new LiftFail("site opcode mismatch at pc " + p.siteId);
            if (p.constIndex < 0 || p.constIndex >= out.consts.size())
                throw new LiftFail("site constant missing at pc " + p.siteId);
            if (p.typed() && (p.vmOpcode != (p.field() ? Isa.TYPED_FIELD : Isa.TYPED_INVOKE)
                    || p.opVpc + 1 >= program.length || program[p.opVpc + 1] != p.siteId
                    || out.pcMap[p.opVpc] != p.siteId || out.pcMap[p.opVpc + 1] != p.siteId))
                throw new LiftFail("typed site identity mismatch at pc " + p.siteId);
        }
        out.wCount = wTempBase + maxDepth + (needSwitchScratch ? 2 : 1);   // +1 join-move scratch (+1 switch scratch if needed)
        out.rCount = rTempBase + maxDepth + 2;   // excReg + join-move scratch
        out.excReg = excReg;
        if (DEBUG) {
            System.err.println("LIFT " + out.owner + "#" + out.name + " w=" + out.wCount + " r=" + out.rCount
                    + " exc=" + excReg + " maxDepth=" + maxDepth + " primLocals=" + nPrimLocals + " refLocals=" + nRefLocals);
            StringBuilder sb = new StringBuilder();
            for (int v : out.program) sb.append(v).append(' ');
            System.err.println("  prog: " + sb);
            StringBuilder ow = new StringBuilder();
            for (int v : out.opcodeWords) ow.append(v).append(' ');
            System.err.println("  opwords: " + ow);
        }
        List<ClassFile.ExcEntry> ex = code.exceptions;
        int[] h = new int[ex.size() * 4];
        for (int i = 0; i < ex.size(); i++) {
            ClassFile.ExcEntry e = ex.get(i);
            h[4 * i] = e.startPc;
            h[4 * i + 1] = e.endPc;
            h[4 * i + 2] = blockVpc.get(pcToIdx(e.handlerPc));
            h[4 * i + 3] = e.catchType == 0 ? -1 : out.addClass(catchDesc(e.catchType));
        }
        out.handlers = h;
    }

    // ---------------------------------------------------------------- sites

    /** Records one dynamic site. siteId is the original PC, which is unique within a method
     *  and survives block shuffling; opWord is remapped to opVpc during the final layout. */
    private void recordSite(Bytecode.Insn in, int refTag, int callKind, String owner, String name,
                            String desc, int[] inPacked, int[] inKinds, int dstReg, int dstKind,
                            int constIndex, int vmOpcode, boolean erasedBridge, int opWord,
                            boolean typedRoute, String routeReason) {
        BridgePlan plan = new BridgePlan(out.owner, out.name, out.desc, in.pc, in.op, refTag, callKind,
                owner, name, desc, isPresentRef(owner), inPacked, inKinds,
                dstReg, dstKind, erasedBridge);
        plan.opWord = opWord;
        plan.constIndex = constIndex;
        plan.vmOpcode = vmOpcode;
        if (typedRoute) plan.route = BridgePlan.ROUTE_TYPED;
        plan.routeReason = routeReason;
        if (plan.field() && !typedRoute) {
            plan.routeReason = FIELD_TYPED.equals("legacy")
                    ? (erasedBridge ? "erased-bridge-keeps-legacy" : "field-mode-legacy")
                    : fieldLegacyReason(in);
            if (plan.routeReason == null) throw new LiftFail("field route lost its fallback reason at pc " + in.pc);
        }
        plan.resolveReceiver();
        out.sites.add(plan);
    }

    // ---------------------------------------------------------------- emit

    private void emit(int op, int... ops) {
        foldWord = -1;   // any emit invalidates the constant-folding window
        opcodeAt.add(outWords.size());   // every emit() writes exactly one opcode word first
        outWords.add(op);
        wordPc.add(curPc);
        for (int v : ops) { outWords.add(v); wordPc.add(curPc); }
    }

    private final List<Integer> opcodeAt = new ArrayList<>();

    // constant-folding window: the last emitted instruction was a constant load whose
    // destination temp is still unconsumed — a following binop/compare fuses with it
    private int foldWord = -1, foldDst, foldLo, foldHi, foldKind;

    private void markFold(int dst, int lo, int hi, int kind) {
        foldWord = opcodeAt.get(opcodeAt.size() - 1);
        foldDst = dst;
        foldLo = lo;
        foldHi = hi;
        foldKind = kind;
    }

    /** Removes the folded constant instruction (its words are the stream tail). */
    private void truncateFold() {
        int words = foldKind == 6 ? 4 : 3;
        for (int i = 0; i < words; i++) {
            outWords.remove(outWords.size() - 1);
            wordPc.remove(wordPc.size() - 1);
        }
        opcodeAt.remove(opcodeAt.size() - 1);
        foldWord = -1;
    }

    // ---------------------------------------------------------------- cp lookups

    private int ldcKind(int cpIdx) {
        Cp e = cf.cp.get(cpIdx);
        switch (e.tag) {
            case Cp.INT: return 5;
            case Cp.FLOAT: return 7;
            case Cp.STRING: case Cp.CLASS: return K_A;
            default: throw new LiftFail("bad ldc tag " + e.tag);
        }
    }

    private int ldc2Kind(int cpIdx) {
        Cp e = cf.cp.get(cpIdx);
        if (e.tag == Cp.LONG) return 6;
        if (e.tag == Cp.DOUBLE) return 8;
        throw new LiftFail("bad ldc2 tag " + e.tag);
    }

    private int cpBits32(int cpIdx) { return (int) cf.cp.get(cpIdx).bits; }

    private int ldcConst(int cpIdx) {
        Cp e = cf.cp.get(cpIdx);
        if (e.tag == Cp.STRING) return out.addString(cf.cp.get(e.i1).utf8Text());
        if (e.tag == Cp.CLASS) return out.addClass(cf.cp.get(e.i1).utf8Text());
        throw new LiftFail("bad ldc const");
    }

    private String classRef(int cpIdx) {
        Cp e = cf.cp.get(cpIdx);
        if (e.tag != Cp.CLASS) throw new LiftFail("bad class ref");
        return cf.cp.get(e.i1).utf8Text();
    }

    private String refClass(int cpIdx) {
        // METHODREF/FIELDREF -> CLASS -> UTF8
        return cf.cp.get(cf.cp.get(cf.cp.get(cpIdx).i1).i1).utf8Text();
    }

    private String methodName(int cpIdx) {
        return cf.cp.get(cf.cp.get(cf.cp.get(cpIdx).i2).i1).utf8Text();
    }

    private String methodDesc(int cpIdx) {
        return cf.cp.get(cf.cp.get(cf.cp.get(cpIdx).i2).i2).utf8Text();
    }

    private String fieldName(int cpIdx) { return methodName(cpIdx); }
    private String fieldDesc(int cpIdx) { return methodDesc(cpIdx); }

    private int fieldKind(int cpIdx) { return Isa.kindOf(fieldDesc(cpIdx).charAt(0)); }

    private static int getsOp(int kind) {
        switch (kind) {
            case 6: return Isa.GETS_J;
            case 7: return Isa.GETS_F;
            case 8: return Isa.GETS_D;
            case K_A: return Isa.GETS_A;
            default: return Isa.GETS_I;
        }
    }

    private static int putsOp(int kind) {
        switch (kind) {
            case 6: return Isa.PUTS_J;
            case 7: return Isa.PUTS_F;
            case 8: return Isa.PUTS_D;
            case K_A: return Isa.PUTS_A;
            default: return Isa.PUTS_I;
        }
    }

    private static int getfOp(int kind) {
        switch (kind) {
            case 6: return Isa.GETF_J;
            case 7: return Isa.GETF_F;
            case 8: return Isa.GETF_D;
            case K_A: return Isa.GETF_A;
            default: return Isa.GETF_I;
        }
    }

    private static int putfOp(int kind) {
        switch (kind) {
            case 6: return Isa.PUTF_J;
            case 7: return Isa.PUTF_F;
            case 8: return Isa.PUTF_D;
            case K_A: return Isa.PUTF_A;
            default: return Isa.PUTF_I;
        }
    }

    private static String atypeDesc(int atype) {
        switch (atype) {
            case 4: return "Z";
            case 5: return "C";
            case 6: return "F";
            case 7: return "D";
            case 8: return "B";
            case 9: return "S";
            case 10: return "I";
            case 11: return "J";
            default: throw new LiftFail("bad atype " + atype);
        }
    }

    private String catchDesc(int cpIdx) { return classRef(cpIdx); }

    private static int[] paramKinds(String desc) {
        List<Integer> out = new ArrayList<>();
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == 'L') { out.add(K_A); i = desc.indexOf(';', i) + 1; }
            else if (c == '[') {
                out.add(K_A);
                while (desc.charAt(i) == '[') i++;
                i = desc.charAt(i) == 'L' ? desc.indexOf(';', i) + 1 : i + 1;
            } else { out.add(Isa.kindOf(c)); i++; }
        }
        int[] r = new int[out.size()];
        for (int k = 0; k < r.length; k++) r[k] = out.get(k);
        return r;
    }

    private int pcToIdx(int pc) {
        Integer idx = bc.pcToIndex.get(pc);
        if (idx == null) throw new LiftFail("branch to invalid pc " + pc);
        return idx;
    }
}
