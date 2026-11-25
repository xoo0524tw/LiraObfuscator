package net.allenpixel.obfuscator.nativetool.serialize;

import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.SignaturePolymorphic;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-class scanner: walks method bodies, validates opcodes, records verbatim code into the
 * shared {@link Conversion} pools and builds this class's CP remap table
 * (remap[cpIndex] = (kind << 28) | slot). NativeSemantics first lowers initialization-sensitive
 * operations to original-caller JVM helpers; this scanner preserves that lowered bytecode
 * stream and its recomputed branch/switch/handler offsets exactly.
 */
public final class Serializer {
    public static final int K_INT = 1, K_LONG = 2, K_FLOAT = 3, K_DOUBLE = 4,
            K_STRING = 5, K_CLASS = 6, K_FIELD = 7, K_METHOD = 8;

    public static final class MethodRef { public int clsStr, nameStr, descStr, kind, itf; }
    public static final class FieldRef { public int clsStr, nameStr, descStr, kind; }

    public final Conversion conv;
    public final List<Integer> remap = new ArrayList<>();   // dense, sized to the class cp count

    private static final boolean[] ONE_BYTE = new boolean[256];
    static {
        int[] one = {
            0x00,0x01,0x02,0x03,0x04,0x05,0x06,0x07,0x08,0x09,0x0A,0x0B,0x0C,0x0D,0x0E,0x0F,
            0x1A,0x1B,0x1C,0x1D,0x1E,0x1F,0x20,0x21,0x22,0x23,0x24,0x25,0x26,0x27,0x28,0x29,
            0x2A,0x2B,0x2C,0x2D,0x2E,0x2F,0x30,0x31,0x32,0x33,0x34,0x35,
            0x3B,0x3C,0x3D,0x3E,0x3F,0x40,0x41,0x42,0x43,0x44,0x45,0x46,0x47,0x48,0x49,0x4A,
            0x4B,0x4C,0x4D,0x4E,0x4F,0x50,0x51,0x52,0x53,0x54,0x55,0x56,
            0x57,0x58,0x59,0x5A,0x5B,0x5C,0x5D,0x5E,0x5F,
            0x60,0x61,0x62,0x63,0x64,0x65,0x66,0x67,0x68,0x69,0x6A,0x6B,0x6C,0x6D,0x6E,0x6F,
            0x70,0x71,0x72,0x73,0x74,0x75,0x76,0x77,0x78,0x79,0x7A,0x7B,0x7C,0x7D,0x7E,0x7F,
            0x80,0x81,0x82,0x83,
            0x85,0x86,0x87,0x88,0x89,0x8A,0x8B,0x8C,0x8D,0x8E,0x8F,0x90,0x91,0x92,0x93,0x94,
            0x95,0x96,0x97,0x98,
            0xAC,0xAD,0xAE,0xAF,0xB0,0xB1,0xBE,0xBF,0xC2,0xC3
        };
        for (int op : one) ONE_BYTE[op] = true;
    }

    public Serializer(Conversion conv, int cpCount) {
        this.conv = conv;
        for (int i = 0; i < cpCount; i++) remap.add(-1);
    }

    private void put(int cpIndex, int kind, int slot) { remap.set(cpIndex, (kind << 28) | slot); }

    /** Index the NEXT method def will get (call before scan to know the def index). */
    public int nextDefIndex() { return conv.methodDefs.size(); }

    /** Walks the code. Returns null on success, otherwise the reason the method is unsupported. */
    public String scan(ClassFile cf, ClassFile.Member m, ClassFile.CodeAttr code) {
        byte[] c = code.code;
        List<Integer[]> localExcs = new ArrayList<>();
        for (ClassFile.ExcEntry e : code.exceptions) {
            int clsStr = -1;
            if (e.catchType != 0) {
                Cp ce = cf.cp.get(e.catchType);
                if (ce.tag != Cp.CLASS) return "bad catch type";
                clsStr = conv.str.add(cf.cp.get(ce.i1).utf);
            }
            localExcs.add(new Integer[]{e.startPc, e.endPc, e.handlerPc, clsStr});
        }
        int i = 0;
        while (i < c.length) {
            int op = c[i] & 0xFF;
            switch (op) {
                case 0x10: i += 2; break;
                case 0x11: i += 3; break;
                case 0x12: { String r = scanLdc(cf, c[i+1] & 0xFF); if (r != null) return r; i += 2; break; }
                case 0x13: { String r = scanLdc(cf, g2(c, i+1)); if (r != null) return r; i += 3; break; }
                case 0x14: { String r = scanLdc2(cf, g2(c, i+1)); if (r != null) return r; i += 3; break; }
                case 0x15: case 0x16: case 0x17: case 0x18: case 0x19:
                case 0x36: case 0x37: case 0x38: case 0x39: case 0x3A: i += 2; break;
                case 0x84: i += 3; break;
                case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E:
                case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4:
                case 0xA5: case 0xA6: case 0xA7: case 0xC6: case 0xC7: i += 3; break;
                case 0xC8: i += 5; break;
                case 0xA8: return "jsr";
                case 0xA9: return "ret";
                case 0xC9: return "jsr_w";
                case 0xAA: {
                    int p = (i + 4) & ~3;
                    int lo = g4(c, p + 4), hi = g4(c, p + 8);
                    if (hi < lo) return "bad tableswitch";
                    i = p + 12 + (hi - lo + 1) * 4;
                    break;
                }
                case 0xAB: {
                    int p = (i + 4) & ~3;
                    int np = g4(c, p + 4);
                    i = p + 8 + np * 8;
                    break;
                }
                case 0xB2: case 0xB3: case 0xB4: case 0xB5: {
                    String r = scanField(cf, g2(c, i+1)); if (r != null) return r;
                    i += 3; break;
                }
                case 0xB6: case 0xB7: case 0xB8: {
                    String r = scanMethod(cf, g2(c, i+1), 0); if (r != null) return r;
                    i += 3; break;
                }
                case 0xB9: {
                    String r = scanMethod(cf, g2(c, i+1), 1); if (r != null) return r;
                    i += 5; break;
                }
                case 0xBA: return "invokedynamic";
                case 0xBB: case 0xBD: case 0xC0: case 0xC1: scanClassRef(cf, g2(c, i+1)); i += 3; break;
                case 0xBC: i += 2; break;
                case 0xC5: scanClassRef(cf, g2(c, i+1)); i += 4; break;
                case 0xC4: i += ((c[i+1] & 0xFF) == 0x84) ? 6 : 4; break;
                default:
                    if (!ONE_BYTE[op]) return "unsupported opcode 0x" + Integer.toHexString(op);
                    i += 1; break;
            }
        }
        int codeBlobIdx = conv.codeBlobs.size();
        conv.codeBlobs.add(c);
        int excOff = conv.exceptions.size();
        conv.exceptions.addAll(localExcs);
        int isStatic = (m.access & ClassFile.ACC_STATIC) != 0 ? 1 : 0;
        conv.methodDefs.add(new Integer[]{ conv.str.add(cf.utfOfClass(cf.thisClass)), conv.str.add(cf.cp.get(m.nameIdx).utf),
                conv.str.add(cf.cp.get(m.descIdx).utf), isStatic, codeBlobIdx, c.length,
                code.maxStack, code.maxLocals, excOff, localExcs.size() });
        return null;
    }

    private void scanClassRef(ClassFile cf, int cpIndex) {
        if (remap.get(cpIndex) != -1) return;
        Cp e = cf.cp.get(cpIndex);
        int s = conv.classes.size();
        conv.classes.add(conv.str.add(cf.cp.get(e.i1).utf));
        put(cpIndex, K_CLASS, s);
    }

    private String scanLdc(ClassFile cf, int cpIndex) {
        if (remap.get(cpIndex) != -1) return null;
        Cp e = cf.cp.get(cpIndex);
        switch (e.tag) {
            case Cp.INT: { int s = conv.ints.size(); conv.ints.add((int) e.bits); put(cpIndex, K_INT, s); break; }
            case Cp.FLOAT: { int s = conv.floats.size(); conv.floats.add((int) e.bits); put(cpIndex, K_FLOAT, s); break; }
            case Cp.STRING: { int s = conv.str.add(cf.cp.get(e.i1).utf); put(cpIndex, K_STRING, s); break; }
            case Cp.CLASS: { int s = conv.classes.size(); conv.classes.add(conv.str.add(cf.cp.get(e.i1).utf)); put(cpIndex, K_CLASS, s); break; }
            default: return "ldc of unsupported constant tag " + e.tag;
        }
        return null;
    }

    private String scanLdc2(ClassFile cf, int cpIndex) {
        if (remap.get(cpIndex) != -1) return null;
        Cp e = cf.cp.get(cpIndex);
        switch (e.tag) {
            case Cp.LONG: { int s = conv.longs.size(); conv.longs.add(e.bits); put(cpIndex, K_LONG, s); break; }
            case Cp.DOUBLE: { int s = conv.doubles.size(); conv.doubles.add(e.bits); put(cpIndex, K_DOUBLE, s); break; }
            default: return "ldc2_w of unsupported constant tag " + e.tag;
        }
        return null;
    }

    private String scanField(ClassFile cf, int cpIndex) {
        if (remap.get(cpIndex) != -1) return null;
        Cp e = cf.cp.get(cpIndex);
        if (e.tag != Cp.FIELDREF) return "bad field ref";
        Cp nt = cf.cp.get(e.i2);
        FieldRef fr = new FieldRef();
        fr.clsStr = conv.str.add(cf.utfOfClass(e.i1));
        fr.nameStr = conv.str.add(cf.cp.get(nt.i1).utf);
        fr.descStr = conv.str.add(cf.cp.get(nt.i2).utf);
        fr.kind = Descriptor.sortOf(cf.cp.get(nt.i2).utf8Text(), 0);
        conv.fields.add(fr);
        put(cpIndex, K_FIELD, conv.fields.size() - 1);
        return null;
    }

    private String scanMethod(ClassFile cf, int cpIndex, int itf) {
        if (remap.get(cpIndex) != -1) return null;
        Cp e = cf.cp.get(cpIndex);
        if (e.tag != Cp.METHODREF && e.tag != Cp.IFACEMETHODREF) return "bad method ref";
        Cp nt = cf.cp.get(e.i2);
        String owner = cf.cp.get(cf.cp.get(e.i1).i1).utf8Text();
        String mname = cf.cp.get(nt.i1).utf8Text();
        // Rejected here rather than at run time: the interpreter resolves through JNI
        // GetMethodID(owner, name, callSiteDescriptor), which signature-polymorphic methods
        // cannot satisfy. JarRewriter.process turns this reason into a hard error for an
        // explicit selection and a skip under auto selection.
        if (SignaturePolymorphic.isCall(owner, mname)) return SignaturePolymorphic.reason(owner, mname);
        MethodRef mr = new MethodRef();
        mr.clsStr = conv.str.add(cf.utfOfClass(e.i1));
        mr.nameStr = conv.str.add(cf.cp.get(nt.i1).utf);
        mr.descStr = conv.str.add(cf.cp.get(nt.i2).utf);
        mr.kind = Descriptor.sortOf(cf.cp.get(nt.i2).utf8Text(), 1);
        mr.itf = itf;
        conv.methods.add(mr);
        put(cpIndex, K_METHOD, conv.methods.size() - 1);
        return null;
    }

    private static int g2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p+1] & 0xFF); }
    private static int g4(byte[] d, int p) { return ((d[p] & 0xFF) << 24) | ((d[p+1] & 0xFF) << 16) | ((d[p+2] & 0xFF) << 8) | (d[p+3] & 0xFF); }
}
