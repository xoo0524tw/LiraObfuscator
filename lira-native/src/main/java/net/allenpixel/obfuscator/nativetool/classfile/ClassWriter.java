package net.allenpixel.obfuscator.nativetool.classfile;

import java.io.ByteArrayOutputStream;
import java.util.List;

/** Faithful class-file writer. Code attributes are re-serialized from the parsed model
 *  (so edits are picked up); all other attributes are copied raw. */
public final class ClassWriter {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);

    public static byte[] write(ClassFile cf) { return new ClassWriter().emit(cf); }

    private byte[] emit(ClassFile cf) {
        u4(0xCAFEBABEL);
        u2(cf.minor); u2(cf.major);
        u2(cf.cp.size()); // count = last index + 1
        for (int i = 1; i < cf.cp.size(); i++) {
            Cp e = cf.cp.get(i);
            if (e == null) continue;   // second (gap) slot of a long/double pair
            u1(e.tag);
            switch (e.tag) {
                case Cp.UTF8: u2(e.utf.length); bytes(e.utf); break;
                case Cp.INT: case Cp.FLOAT: u4(e.bits & 0xFFFFFFFFL); break;
                case Cp.LONG: case Cp.DOUBLE:
                    u4((e.bits >> 32) & 0xFFFFFFFFL);   // high bytes first per JVMS
                    u4(e.bits & 0xFFFFFFFFL);
                    break;
                case Cp.CLASS: case Cp.STRING: case Cp.METHODTYPE: case Cp.MODULE: case Cp.PACKAGE: u2(e.i1); break;
                case Cp.FIELDREF: case Cp.METHODREF: case Cp.IFACEMETHODREF: case Cp.NAMEANDTYPE:
                case Cp.DYNAMIC: case Cp.INVOKEDYNAMIC: u2(e.i1); u2(e.i2); break;
                case Cp.METHODHANDLE: u1(e.i1); u2(e.i2); break;
                default: throw new IllegalStateException("bad tag " + e.tag);
            }
        }
        u2(cf.access); u2(cf.thisClass); u2(cf.superClass);
        u2(cf.interfaces.length);
        for (int i : cf.interfaces) u2(i);
        writeMembers(cf.fields, cf);
        writeMembers(cf.methods, cf);
        writeAttrs(cf.attributes, null);
        return out.toByteArray();
    }

    private void writeMembers(List<ClassFile.Member> members, ClassFile cf) {
        u2(members.size());
        for (ClassFile.Member m : members) {
            u2(m.access); u2(m.nameIdx); u2(m.descIdx);
            writeAttrs(m.attributes, m);
        }
    }

    private void writeAttrs(List<ClassFile.Attr> attrs, ClassFile.Member owner) {
        u2(attrs.size());
        for (ClassFile.Attr a : attrs) {
            u2(a.nameIdx);
            if (owner != null && "Code".equals(a.name) && owner.code != null) {
                byte[] data = serializeCode(owner.code);
                u4(data.length); bytes(data);
            } else {
                u4(a.data.length); bytes(a.data);
            }
        }
    }

    private byte[] serializeCode(ClassFile.CodeAttr c) {
        ByteArrayOutputStream b = new ByteArrayOutputStream(c.code.length + 64);
        p2(b, c.maxStack); p2(b, c.maxLocals);
        p4(b, c.code.length); bytesInto(b, c.code);
        p2(b, c.exceptions.size());
        for (ClassFile.ExcEntry e : c.exceptions) { p2(b, e.startPc); p2(b, e.endPc); p2(b, e.handlerPc); p2(b, e.catchType); }
        p2(b, c.attributes.size());
        for (ClassFile.Attr a : c.attributes) { p2(b, a.nameIdx); p4(b, a.data.length); bytesInto(b, a.data); }
        return b.toByteArray();
    }

    private void u1(int v) { out.write(v & 0xFF); }
    private void u2(int v) { out.write((v >> 8) & 0xFF); out.write(v & 0xFF); }
    private void u4(long v) { u2((int) ((v >> 16) & 0xFFFF)); u2((int) (v & 0xFFFF)); }
    private void bytes(byte[] d) { out.write(d, 0, d.length); }
    private void bytesInto(ByteArrayOutputStream b, byte[] d) { b.write(d, 0, d.length); }
    private void p2(ByteArrayOutputStream b, int v) { b.write((v >> 8) & 0xFF); b.write(v & 0xFF); }
    private void p4(ByteArrayOutputStream b, int v) { p2(b, (v >> 16) & 0xFFFF); p2(b, v & 0xFFFF); }
}
