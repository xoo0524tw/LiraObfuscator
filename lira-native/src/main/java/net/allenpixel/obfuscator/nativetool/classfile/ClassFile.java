package net.allenpixel.obfuscator.nativetool.classfile;

import java.util.ArrayList;
import java.util.List;

/** Parsed class file model. Everything not understood is kept as raw attribute bytes. */
public final class ClassFile {
    public int minor, major;
    public final List<Cp> cp = new ArrayList<>();       // index 0 is null; long/double leave a null gap slot
    public int access, thisClass, superClass;
    public int[] interfaces = new int[0];
    public final List<Member> fields = new ArrayList<>();
    public final List<Member> methods = new ArrayList<>();
    public final List<Attr> attributes = new ArrayList<>();

    public static final int ACC_PUBLIC = 1, ACC_PRIVATE = 2, ACC_STATIC = 8, ACC_NATIVE = 0x100,
            ACC_ABSTRACT = 0x400, ACC_SYNCHRONIZED = 0x20, ACC_INTERFACE = 0x200, ACC_BRIDGE = 0x40;

    public static final class Attr {
        public int nameIdx;
        public byte[] data;
        public String name;   // resolved convenience; kept in sync by reader/writer
        public Attr(int nameIdx, byte[] data, String name) { this.nameIdx = nameIdx; this.data = data; this.name = name; }
    }

    public static final class ExcEntry { public int startPc, endPc, handlerPc, catchType; }

    public static final class CodeAttr {
        public int maxStack, maxLocals;
        public byte[] code;
        public List<ExcEntry> exceptions = new ArrayList<>();
        public List<Attr> attributes = new ArrayList<>();
    }

    public static final class Member {
        public int access, nameIdx, descIdx;
        public final List<Attr> attributes = new ArrayList<>();
        public CodeAttr code;   // non-null iff a Code attribute was present
        public String name(ClassFile cf) { return cf.cp.get(nameIdx).utf8Text(); }
        public String desc(ClassFile cf) { return cf.cp.get(descIdx).utf8Text(); }
    }

    public String className() {
        Cp e = cp.get(thisClass);
        return e.tag == Cp.CLASS ? cp.get(e.i1).utf8Text() : e.utf8Text();
    }
    public boolean isInterface() { return (access & ACC_INTERFACE) != 0; }

    public Member findMethod(String name, String desc) {
        for (Member m : methods) if (m.name(this).equals(name) && m.desc(this).equals(desc)) return m;
        return null;
    }

    // ---- constant pool editing (append-only, deduplicated) ----

    private void ensureRoot() { if (cp.isEmpty()) cp.add(null); }   // reserve index 0 for fresh models

    private int find(Cp probe) {
        for (int i = 1; i < cp.size(); i++) { Cp e = cp.get(i); if (e != null && probe.sameContentAs(e)) return i; }
        return -1;
    }

    public int addUtf8(String s) { return addUtf8Raw(Cp.stringToModifiedUtf8(s)); }

    public int addUtf8Raw(byte[] raw) {
        ensureRoot();
        Cp probe = Cp.utf8(raw);
        int at = find(probe);
        if (at > 0) return at;
        cp.add(probe);
        return cp.size() - 1;
    }

    public int addConstant(int tag, long bits) {
        ensureRoot();
        Cp probe = Cp.num(tag, bits);
        int at = find(probe);
        if (at > 0) return at;
        cp.add(probe);
        int index = cp.size() - 1;
        // A long or double takes two pool slots. The reserved gap has to be appended after the index
        // is captured, because returning cp.size() - 1 here would hand back the gap slot instead of
        // the constant, and the dedup path above returns the constant's own index. The two paths
        // disagreeing means the same value gets a valid index the second time it is added and an
        // invalid one the first.
        if (tag == Cp.LONG || tag == Cp.DOUBLE) cp.add(null);
        return index;
    }

    public int addClassRef(int nameUtf8Idx) {
        ensureRoot();
        int at = find(Cp.ref(Cp.CLASS, nameUtf8Idx, 0));
        if (at > 0) return at;
        cp.add(Cp.ref(Cp.CLASS, nameUtf8Idx, 0));
        return cp.size() - 1;
    }

    public int addNameAndType(int nameUtf8Idx, int descUtf8Idx) {
        ensureRoot();
        int at = find(Cp.ref(Cp.NAMEANDTYPE, nameUtf8Idx, descUtf8Idx));
        if (at > 0) return at;
        cp.add(Cp.ref(Cp.NAMEANDTYPE, nameUtf8Idx, descUtf8Idx));
        return cp.size() - 1;
    }

    public int addMemberRef(int tag, int classIdx, int nameUtf8Idx, int descUtf8Idx) {
        ensureRoot();
        int nt = addNameAndType(nameUtf8Idx, descUtf8Idx);
        int at = find(Cp.ref(tag, classIdx, nt));
        if (at > 0) return at;
        cp.add(Cp.ref(tag, classIdx, nt));
        return cp.size() - 1;
    }

    /** Resolves the raw name bytes of the class referenced by a CLASS-tag cp index. */
    public byte[] utfOfClass(int classCpIndex) { return cp.get(cp.get(classCpIndex).i1).utf; }

    /** Resolves a class/field/method ref chain to the referenced internal class name. */
    public String refClass(int cpIndex) {
        Cp e = cp.get(cpIndex);
        return cp.get(e.i1).utf8Text();
    }
}
