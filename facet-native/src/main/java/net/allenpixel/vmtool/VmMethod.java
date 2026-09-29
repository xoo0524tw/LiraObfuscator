package net.allenpixel.vmtool;

import java.util.ArrayList;
import java.util.List;

/** One lifted method: the register-machine program plus everything the CodePool needs. */
public final class VmMethod {
    public static final int C_STRING = 0, C_CLASS = 1, C_METHOD = 2, C_FIELD = 3, C_SWITCH = 4;

    public static final class Const {
        public int kind;
        public String s1, s2, s3;
        public int i1;
        public int[] spec;      // switch payload

        Const(int kind) { this.kind = kind; }
    }

    public String owner, name, desc;
    public boolean isStatic;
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

    public int addConst(Const c) {
        consts.add(c);
        return consts.size() - 1;
    }

    public int addString(String plaintext) {
        Const c = new Const(C_STRING);
        c.s1 = plaintext;
        return addConst(c);
    }

    public int addClass(String internalName) {
        Const c = new Const(C_CLASS);
        c.s1 = internalName;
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
