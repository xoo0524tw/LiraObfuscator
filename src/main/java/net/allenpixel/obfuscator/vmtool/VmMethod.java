package net.allenpixel.obfuscator.vmtool;

import java.util.ArrayList;
import java.util.List;

/** One lifted method: the register-machine program plus everything the CodePool needs. */
public final class VmMethod {
    public static final int C_STRING = 0, C_CLASS = 1, C_METHOD = 2, C_FIELD = 3, C_SWITCH = 4,
            C_PRIMITIVE = 5;

    public static final class Const {
        public int kind;
        public String s1, s2, s3;
        public int i1;
        public int[] spec;      // switch payload
        public boolean bridge;  // R7: generated erased-bridge reference; only
                                // flagged consts are ever retargeted, never by name

        Const(int kind) { this.kind = kind; }
    }

    public String owner, name, desc;
    public boolean isStatic;
    public String inputHash;   // SHA-256 of the input class bytes, for site receipts
    public int[] program;       // plaintext word stream (encrypted at pack time)
    public int[] opcodeWords;   // word positions holding opcodes (for permutation)
    public List<Const> consts = new ArrayList<>();
    public int[] handlers;      // {origStart, origEnd, handlerVpc, catchConst(-1)} flat
    public int[] pcMap;         // vpc -> original bytecode pc
    public int wCount, rCount, excReg;
    public int key;             // per-method stream key
    public int codeId = -1;
    public int[][] paramMap;    // {jvmSlot, kind, regIdx} for the stub
    public final List<String[]> superBridges = new ArrayList<>(); // {owner, name, desc, bridgeName}
    // R6/R10: {origKind, origOwner, origName, origDesc, tempName, erasedDesc, op, cpRefTag,
    //          constIdx, receiverType|pc}. The lifter records the original site pc at
    // index 9; VmRewriter replaces it with the reconstructed verifier receiver type
    // (or null) before the bridges are deduplicated and emitted.
    public final List<String[]> erasedBridges = new ArrayList<>();
    /** One plan per dynamic invoke/field instruction, in original bytecode order. */
    public final List<BridgePlan> sites = new ArrayList<>();

    public int addConst(Const c) {
        consts.add(c);
        return consts.size() - 1;
    }

    public int addString(String plaintext) {
        Const c = new Const(C_STRING);
        c.s1 = plaintext;
        return addConst(c);
    }

    public int addClass(String internalNameOrDescriptor) {
        Const c = new Const(C_CLASS);
        // R5: normalize class constants to descriptor form so the runtime can
        // distinguish a reference (L...;) or array ([...) from a primitive.
        // CONSTANT_Class entries are never bare primitives (primitive class
        // literals compile to getstatic TYPE, arrays use [.. descriptors);
        // the only bare-primitive source is NEWARR's atype, which now uses
        // addPrimitive instead.
        if (internalNameOrDescriptor.startsWith("[")) c.s1 = internalNameOrDescriptor;
        else c.s1 = "L" + internalNameOrDescriptor + ";";
        return addConst(c);
    }

    public int addPrimitive(String primitiveDesc) {
        Const c = new Const(C_PRIMITIVE);
        c.s1 = primitiveDesc;
        return addConst(c);
    }

    public int addMethod(int callKind, String owner, String name, String desc) {
        Const c = new Const(C_METHOD);
        c.i1 = callKind;
        c.s1 = owner;
        c.s2 = name;
        c.s3 = desc;
        return addConst(c);
    }

    public int addField(int fldKind, String owner, String name, String desc) {
        Const c = new Const(C_FIELD);
        c.i1 = fldKind;
        c.s1 = owner;
        c.s2 = name;
        c.s3 = desc;
        return addConst(c);
    }

    public int addSwitch(int[] payload) {
        Const c = new Const(C_SWITCH);
        c.spec = payload;
        return addConst(c);
    }
}
