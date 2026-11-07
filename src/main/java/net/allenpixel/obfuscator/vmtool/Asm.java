package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.io.ByteArrayOutputStream;

/** Minimal straight-line bytecode emitter for stubs and generated CodePool bodies.
 *  Everything emitted is branch-free, so no StackMapTable is ever needed. */
public final class Asm {
    public static final int NEW = 0xBB, DUP = 0x59, AALOAD = 0x32, AASTORE = 0x53,
            IALOAD = 0x2E, IASTORE = 0x4F, LASTORE = 0x50, LALOAD = 0x2F,
            I2L = 0x85, ARETURN = 0xB0, IRETURN = 0xAC, LRETURN = 0xAD, FRETURN = 0xAE,
            DRETURN = 0xAF, VRETURN = 0xB1, ATHROW = 0xBF, ARRAYBYTE = 0xBE;

    private final ClassFile cf;
    private final ByteArrayOutputStream b = new ByteArrayOutputStream(256);

    public Asm(ClassFile cf) { this.cf = cf; }

    public void op(int o) { b.write(o & 0xFF); }

    public void idx(int v) { b.write((v >> 8) & 0xFF); b.write(v & 0xFF); }

    public void op1(int o, int v) { op(o); b.write(v & 0xFF); }

    public void op2(int o, int v) { op(o); idx(v); }

    /** Pushes an int constant with the narrowest form. */
    public void pushInt(int v) {
        if (v >= -1 && v <= 5) op(0x02 + v + 1);       // iconst_m1..iconst_5
        else if (v >= -128 && v <= 127) op1(0x10, v);  // bipush
        else if (v >= -32768 && v <= 32767) op2(0x11, v);
        else { op(0x13); idx(cf.addConstant(Cp.INT, v & 0xFFFFFFFFL)); }   // ldc_w
    }

    public void pushLong(long v) { op(0x14); idx(cf.addConstant(Cp.LONG, v)); }

    /** ldc of a STRING constant. */
    public void pushString(String s) {
        int utf = cf.addUtf8(s);
        int cp = -1;
        for (int i = 1; i < cf.cp.size(); i++) {
            Cp e = cf.cp.get(i);
            if (e != null && e.tag == Cp.STRING && e.i1 == utf) { cp = i; break; }
        }
        if (cp < 0) { cf.cp.add(Cp.ref(Cp.STRING, utf, 0)); cp = cf.cp.size() - 1; }
        op(0x13);
        idx(cp);
    }

    /** Boxes the int on top of the stack via Integer.valueOf. */
    public void boxInt() {
        invokestatic(cpMethodRef("java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;"));
    }

    public void pushLongBits(long bits) { op(0x14); idx(cf.addConstant(Cp.LONG, bits)); }

    public void aload(int slot) { op(0x19); b.write(slot & 0xFF); }
    public void iload(int slot) { op(0x15); b.write(slot & 0xFF); }
    public void lload(int slot) { op(0x16); b.write(slot & 0xFF); }
    public void fload(int slot) { op(0x17); b.write(slot & 0xFF); }
    public void dload(int slot) { op(0x18); b.write(slot & 0xFF); }

    public void astore(int slot) { op(0x3A); b.write(slot & 0xFF); }

    public void getfield(int cp) { op(0xB4); idx(cp); }
    public void putfield(int cp) { op(0xB5); idx(cp); }
    public void getstatic(int cp) { op(0xB2); idx(cp); }
    public void putstatic(int cp) { op(0xB3); idx(cp); }
    public void invokespecial(int cp) { op(0xB7); idx(cp); }
    public void invokestatic(int cp) { op(0xB8); idx(cp); }
    public void invokevirtual(int cp) { op(0xB6); idx(cp); }
    public void invokeinterface(int cp, int count) { op(0xB9); idx(cp); b.write(count & 0xFF); b.write(0); }
    public void ldcClass(String internal) { int c = cpClass(internal); if (c <= 255) op1(0x12, c); else op2(0x13, c); }
    public void pop() { op(0x57); }
    public void anewarray(int classCp) { op(0xBD); idx(classCp); }
    public void newObject(int classCp) { op(NEW); idx(classCp); }
    public void checkcast(int classCp) { op(0xC0); idx(classCp); }
    public void ldc2(long bits) { op(0x14); idx(cf.addConstant(Cp.LONG, bits)); }
    public void pushFloat(int rawBits) { op(0x13); idx(cf.addConstant(Cp.FLOAT, rawBits & 0xFFFFFFFFL)); }

    public int cpClass(String internal) { return cf.addClassRef(cf.addUtf8(internal)); }

    public int cpMethodRef(String cls, String name, String desc) {
        return cf.addMemberRef(Cp.METHODREF, cpClass(cls), cf.addUtf8(name), cf.addUtf8(desc));
    }

    public int cpFieldRef(String cls, String name, String desc) {
        return cf.addMemberRef(Cp.FIELDREF, cpClass(cls), cf.addUtf8(name), cf.addUtf8(desc));
    }

    public byte[] toByteArray() { return b.toByteArray(); }
}
