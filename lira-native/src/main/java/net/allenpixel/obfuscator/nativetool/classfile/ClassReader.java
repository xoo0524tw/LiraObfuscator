package net.allenpixel.obfuscator.nativetool.classfile;

import java.io.EOFException;
import java.util.ArrayList;
import java.util.List;

/** Minimal, faithful class-file reader. Unknown attributes are preserved as raw bytes. */
public final class ClassReader {
    private final byte[] b;
    private int p;
    private ClassFile cf;

    public ClassReader(byte[] data) { this.b = data; }

    public static ClassFile parse(byte[] data) {
        ClassReader r = new ClassReader(data);
        return r.read();
    }

    private ClassFile read() {
        cf = new ClassFile();
        if ((u4() & 0xFFFFFFFFL) != 0xCAFEBABEL) throw new IllegalStateException("not a class file");
        cf.minor = u2();
        cf.major = u2();
        int n = u2();
        cf.cp.add(null); // index 0
        for (int i = 1; i < n; i++) {
            int tag = u1();
            switch (tag) {
                case Cp.UTF8: cf.cp.add(Cp.utf8(bytes(u2()))); break;
                case Cp.INT: case Cp.FLOAT: cf.cp.add(Cp.num(tag, u4() & 0xFFFFFFFFL)); break;
                case Cp.LONG: case Cp.DOUBLE: {
                    long hi = u4(), lo = u4();
                    cf.cp.add(Cp.num(tag, (hi << 32) | (lo & 0xFFFFFFFFL)));
                    cf.cp.add(null); i++;
                    break;
                }
                case Cp.CLASS: case Cp.STRING: case Cp.METHODTYPE: case Cp.MODULE: case Cp.PACKAGE:
                    cf.cp.add(Cp.ref(tag, u2(), 0)); break;
                case Cp.FIELDREF: case Cp.METHODREF: case Cp.IFACEMETHODREF: case Cp.NAMEANDTYPE:
                case Cp.DYNAMIC: case Cp.INVOKEDYNAMIC:
                    cf.cp.add(Cp.ref(tag, u2(), u2())); break;
                case Cp.METHODHANDLE: cf.cp.add(Cp.ref(tag, u1(), u2())); break;
                default: throw new IllegalStateException("bad cp tag " + tag + " at " + i);
            }
        }
        cf.access = u2();
        cf.thisClass = u2();
        cf.superClass = u2();
        int ni = u2();
        cf.interfaces = new int[ni];
        for (int i = 0; i < ni; i++) cf.interfaces[i] = u2();
        readMembers(cf.fields);
        readMembers(cf.methods);
        readAttrs(cf.attributes);
        return cf;
    }

    private void readMembers(List<ClassFile.Member> out) {
        int n = u2();
        for (int i = 0; i < n; i++) {
            ClassFile.Member m = new ClassFile.Member();
            m.access = u2(); m.nameIdx = u2(); m.descIdx = u2();
            readAttrs(m.attributes, m);
            out.add(m);
        }
    }

    private void readAttrs(List<ClassFile.Attr> out) { readAttrs(out, null); }

    private void readAttrs(List<ClassFile.Attr> out, ClassFile.Member owner) {
        int n = u2();
        for (int i = 0; i < n; i++) {
            int nameIdx = u2();
            int len = u4();
            byte[] data = bytes(len);
            String name = cf.cp.get(nameIdx).utf8Text();
            ClassFile.Attr a = new ClassFile.Attr(nameIdx, data, name);
            if (owner != null && "Code".equals(name) && len >= 8) {
                ClassFile.CodeAttr code = parseCode(data);
                owner.code = code;
            }
            out.add(a);
        }
    }

    private ClassFile.CodeAttr parseCode(byte[] d) {
        ClassFile.CodeAttr c = new ClassFile.CodeAttr();
        int p = 0;
        c.maxStack = g2(d, p); p += 2;
        c.maxLocals = g2(d, p); p += 2;
        int len = g4(d, p); p += 4;
        c.code = new byte[len];
        System.arraycopy(d, p, c.code, 0, len); p += len;
        int ne = g2(d, p); p += 2;
        for (int i = 0; i < ne; i++) {
            ClassFile.ExcEntry e = new ClassFile.ExcEntry();
            e.startPc = g2(d, p); e.endPc = g2(d, p+2); e.handlerPc = g2(d, p+4); e.catchType = g2(d, p+6);
            p += 8;
            c.exceptions.add(e);
        }
        // inner attributes stay raw (relative to p)
        int na = g2(d, p); p += 2;
        for (int i = 0; i < na; i++) {
            int nameIdx = g2(d, p); p += 2;
            int alen = g4(d, p); p += 4;
            byte[] ad = new byte[alen];
            System.arraycopy(d, p, ad, 0, alen); p += alen;
            c.attributes.add(new ClassFile.Attr(nameIdx, ad, cf.cp.get(nameIdx).utf8Text()));
        }
        return c;
    }

    private int u1() { if (p >= b.length) throw new IllegalStateException("truncated class file"); return b[p++] & 0xFF; }
    private int u2() { int v = u1(); return (v << 8) | u1(); }
    private int u4() { long v = u2(); return (int) (((v << 16) | u2()) & 0xFFFFFFFFL); }
    private byte[] bytes(int n) { byte[] r = new byte[n]; System.arraycopy(b, p, r, 0, n); p += n; return r; }
    private static int g2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p+1] & 0xFF); }
    private static int g4(byte[] d, int p) { return ((d[p] & 0xFF) << 24) | ((d[p+1] & 0xFF) << 16) | ((d[p+2] & 0xFF) << 8) | (d[p+3] & 0xFF); }
}
