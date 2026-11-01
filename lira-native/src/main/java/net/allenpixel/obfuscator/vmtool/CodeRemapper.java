package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.util.ArrayList;
import java.util.List;

/** Walks a Code attribute lifted out of a donor class and rewrites its constant-pool indices
 *  into the target class's numbering. ADR-006 §2.2.
 *
 *  Remapping and validation share one walk. The opcode whitelist means an instruction the stub
 *  emitter has no business producing fails here instead of being stepped over by a guessed
 *  length, which would silently misalign every operand after it.
 *
 *  The rewrite never changes an instruction's size, only operand values. That is what keeps
 *  branch offsets, exception-table PCs and StackMapTable offsets valid without recomputing
 *  them. It is also why a 1-byte ldc whose remapped index would not fit in a byte is a hard
 *  failure rather than a widening: widening shifts every PC that follows. StubEmitter keeps
 *  that case from arising by seeding the donor ClassWriter with the target's constant pool, so
 *  ASM picks ldc versus ldc_w against the real target index. */
final class CodeRemapper {
    private static final int CP1 = 0x100;   // 1-byte cp index at operand offset 1
    private static final int CP2 = 0x200;   // 2-byte cp index at operand offset 1

    /** Instruction length in bytes, opcode included, or-ed with the CP operand flags. Zero
     *  means the opcode is not on the whitelist. */
    private static final int[] TABLE = new int[256];
    /** Why a specific opcode is refused, where "not on the whitelist" is not specific enough. */
    private static final String[] REJECTED = new String[256];

    static {
        range(0x00, 0x0F, 1);            // nop, aconst_null, iconst_*, lconst_*, fconst_*, dconst_*
        TABLE[0x10] = 2;                 // bipush
        TABLE[0x11] = 3;                 // sipush
        TABLE[0x12] = 2 | CP1;           // ldc
        TABLE[0x13] = 3 | CP2;           // ldc_w
        TABLE[0x14] = 3 | CP2;           // ldc2_w
        range(0x15, 0x19, 2);            // iload .. aload
        range(0x1A, 0x35, 1);            // *load_N, *aload
        range(0x36, 0x3A, 2);            // istore .. astore
        range(0x3B, 0x56, 1);            // *store_N, *astore
        range(0x57, 0x5F, 1);            // pop .. swap
        range(0x60, 0x93, 1);            // arithmetic and conversions
        TABLE[0x84] = 3;                 // iinc, the one 3-byte instruction in that block
        range(0x94, 0x98, 1);            // lcmp, fcmpl, fcmpg, dcmpl, dcmpg
        range(0x99, 0xA7, 3);            // if*, goto
        range(0xAC, 0xB1, 1);            // *return
        cp2(0xB2); cp2(0xB3); cp2(0xB4); cp2(0xB5);      // getstatic putstatic getfield putfield
        cp2(0xB6); cp2(0xB7); cp2(0xB8);                 // invokevirtual invokespecial invokestatic
        TABLE[0xB9] = 5 | CP2;           // invokeinterface: index, count, 0
        cp2(0xBB);                       // new
        TABLE[0xBC] = 2;                 // newarray
        cp2(0xBD);                       // anewarray
        TABLE[0xBE] = 1;                 // arraylength
        TABLE[0xBF] = 1;                 // athrow
        cp2(0xC0); cp2(0xC1);            // checkcast instanceof
        TABLE[0xC5] = 4 | CP2;           // multianewarray: index, dimensions
        range(0xC6, 0xC7, 3);            // ifnull ifnonnull
        TABLE[0xC8] = 5;                 // goto_w

        reject(0xA8, "jsr was retired in class file 51.0 and a stub has no subroutine");
        reject(0xA9, "ret was retired together with jsr");
        reject(0xAA, "tableswitch has a variable-length body and a stub contains no switch");
        reject(0xAB, "lookupswitch has a variable-length body and a stub contains no switch");
        reject(0xBA, "invokedynamic needs the donor's BootstrapMethods attribute, which is not "
                + "lifted with the Code attribute; pre-seed the target pool instead");
        reject(0xC2, "monitorenter is refused at selection and must not appear in a stub");
        reject(0xC3, "monitorexit is refused at selection and must not appear in a stub");
        reject(0xC4, "wide has a variable-length body; every stub slot stays below 256 because "
                + "VmRewriter.eligible refuses methods whose maxLocals exceeds 200");
        reject(0xC9, "jsr_w was retired together with jsr");
        reject(0xCA, "breakpoint is reserved for debuggers");
        reject(0xFE, "impdep1 is reserved");
        reject(0xFF, "impdep2 is reserved");
    }

    private static void range(int from, int to, int len) { for (int i = from; i <= to; i++) TABLE[i] = len; }
    private static void cp2(int op) { TABLE[op] = 3 | CP2; }
    private static void reject(int op, String why) { REJECTED[op] = why; }

    private CodeRemapper() {}

    /** One decoded instruction. {@code o1} is a cp index when {@link #isCp()}, otherwise a slot
     *  index, an immediate, or a branch offset read unsigned. {@code o2} is the trailing operand of
     *  multianewarray and invokeinterface, or the low half of goto_w's 4-byte offset. */
    static final class Insn {
        final int pc, opcode, o1, o2;
        Insn(int pc, int opcode, int o1, int o2) { this.pc = pc; this.opcode = opcode; this.o1 = o1; this.o2 = o2; }
        int length() { return TABLE[opcode] & 0xFF; }
        boolean isCp() { return (TABLE[opcode] & (CP1 | CP2)) != 0; }
        boolean isBranch() {
            return (opcode >= 0x99 && opcode <= 0xA7) || opcode == 0xC6 || opcode == 0xC7 || opcode == 0xC8;
        }
        int branchTarget() {
            // goto_w carries a signed 4-byte offset split across o1 and o2; reassembling it in int
            // arithmetic reproduces the sign. Every other branch carries a signed 2-byte offset that
            // walk read unsigned, so it needs the narrowing cast.
            if (opcode == 0xC8) return pc + ((o1 << 16) | o2);
            return pc + (short) o1;
        }
    }

    /** Decodes the whole array. Throws on the first opcode that is not on the whitelist, and on
     *  a trailing partial instruction, so a mis-sized table cannot quietly stop short. */
    static List<Insn> walk(byte[] code) {
        List<Insn> out = new ArrayList<>();
        int pc = 0;
        while (pc < code.length) {
            int op = code[pc] & 0xFF;
            int len = TABLE[op] & 0xFF;
            if (len == 0) {
                String why = REJECTED[op];
                throw new IllegalStateException(String.format(
                        "stub bytecode at pc %d contains opcode 0x%02X, which the remapper refuses: %s",
                        pc, op, why != null ? why : "it is not a fixed-length JVM instruction on the stub whitelist"));
            }
            if (pc + len > code.length)
                throw new IllegalStateException(String.format(
                        "stub bytecode ends inside the %d-byte instruction at pc %d (opcode 0x%02X)", len, pc, op));
            int o1 = 0, o2 = 0;
            if ((TABLE[op] & CP1) != 0) o1 = code[pc + 1] & 0xFF;
            else if ((TABLE[op] & CP2) != 0) o1 = u2(code, pc + 1);
            else if (len == 2) o1 = code[pc + 1] & 0xFF;
            else if (len >= 3) o1 = u2(code, pc + 1);
            // The trailing operand is decided separately, because the cp branches above run first and
            // would otherwise leave it at zero. multianewarray's dimension count and invokeinterface's
            // argument count are single bytes; goto_w's 4-byte branch offset spills its low half here.
            if (len == 4) o2 = code[pc + 3] & 0xFF;
            else if (len == 5) o2 = op == 0xC8 ? u2(code, pc + 3) : code[pc + 3] & 0xFF;
            out.add(new Insn(pc, op, o1, o2));
            pc += len;
        }
        return out;
    }

    /** Rewrites code operands, exception catch types, nested attribute names and StackMapTable
     *  entries in place. {@code code} must be the model just parsed out of the donor and must not
     *  be shared with anything else, since the arrays are patched where they lie. */
    static void remap(ClassFile target, ClassFile donor, int seedCount, ClassFile.CodeAttr code) {
        for (Insn in : walk(code.code)) {
            if (!in.isCp()) continue;
            int mapped = mapIndex(target, donor, seedCount, in.o1);
            if ((TABLE[in.opcode] & CP1) != 0) {
                if (mapped > 255)
                    throw new IllegalStateException("ldc at pc " + in.pc + " needs cp index " + mapped
                            + ", which does not fit its 1-byte operand. The donor ClassWriter must be seeded"
                            + " with the target constant pool so ASM chooses ldc_w against the real index.");
                code.code[in.pc + 1] = (byte) mapped;
            } else {
                putU2(code.code, in.pc + 1, mapped);
            }
        }
        for (ClassFile.ExcEntry e : code.exceptions)
            if (e.catchType != 0) e.catchType = mapIndex(target, donor, seedCount, e.catchType);
        for (ClassFile.Attr a : code.attributes) {
            a.nameIdx = mapIndex(target, donor, seedCount, a.nameIdx);
            a.name = target.cp.get(a.nameIdx).utf8Text();
            if ("StackMapTable".equals(a.name)) remapStackMap(target, donor, seedCount, a.data);
        }
    }

    /** Donor index to target index. Below the seed boundary the answer is the index itself: the
     *  donor ClassWriter was constructed from a class file whose pool is a verbatim copy of the
     *  target's, and ASM's symbol table preserves copied indices. At or above it the entry is
     *  something ASM appended, so it is translated by content through the target pool's own
     *  deduplicating helpers. Shapes that cannot be rebuilt without attributes the donor did not
     *  carry are refused rather than approximated. */
    static int mapIndex(ClassFile target, ClassFile donor, int seedCount, int donorIndex) {
        if (donorIndex == 0) return 0;
        if (donorIndex < seedCount) return donorIndex;
        if (donorIndex >= donor.cp.size())
            throw new IllegalStateException("donor cp index " + donorIndex + " is outside its pool ("
                    + donor.cp.size() + " entries)");
        Cp e = donor.cp.get(donorIndex);
        if (e == null)
            throw new IllegalStateException("donor cp index " + donorIndex + " is the reserved second slot"
                    + " of a long or double and cannot be the operand of an instruction");
        switch (e.tag) {
            case Cp.UTF8:
                return target.addUtf8Raw(e.utf);
            case Cp.INT: case Cp.FLOAT: case Cp.LONG: case Cp.DOUBLE:
                return target.addConstant(e.tag, e.bits);
            case Cp.CLASS:
                return target.addClassRef(mapIndex(target, donor, seedCount, e.i1));
            case Cp.NAMEANDTYPE:
                return target.addNameAndType(mapIndex(target, donor, seedCount, e.i1),
                        mapIndex(target, donor, seedCount, e.i2));
            case Cp.FIELDREF: case Cp.METHODREF: case Cp.IFACEMETHODREF: {
                int cls = mapIndex(target, donor, seedCount, e.i1);
                int nt = mapIndex(target, donor, seedCount, e.i2);
                Cp nat = donor.cp.get(nt);
                return target.addMemberRef(e.tag, cls,
                        mapIndex(target, donor, seedCount, nat.i1),
                        mapIndex(target, donor, seedCount, nat.i2));
            }
            default:
                throw new IllegalStateException("donor cp index " + donorIndex + " is a tag " + e.tag
                        + " entry the remapper cannot rebuild in the target pool; StubEmitter must"
                        + " pre-seed every constant the stub references");
        }
    }

    /** Rewrites Object_variable_info cp indices inside a StackMapTable body. Uninitialized_variable_info
     *  carries a bytecode offset rather than a cp index and is a PC, which a length-preserving cp
     *  remap does not move. The whole body must be consumed exactly; leftover bytes mean a frame
     *  was decoded wrong and every index after it is suspect. */
    private static void remapStackMap(ClassFile target, ClassFile donor, int seedCount, byte[] data) {
        int p = 2;                       // skip number_of_entries
        int entries = u2(data, 0);
        for (int i = 0; i < entries; i++) {
            if (p >= data.length)
                throw new IllegalStateException("StackMapTable entry " + i + " starts at byte " + p
                        + " of a " + data.length + "-byte attribute");
            int frameType = data[p] & 0xFF;
            if (frameType <= 63) p += 1;                                        // same_frame
            else if (frameType <= 127) { p += 1; p = remapType(target, donor, seedCount, data, p, i); }
            else if (frameType == 247) { p += 3; p = remapType(target, donor, seedCount, data, p, i); }
            else if (frameType >= 248 && frameType <= 250) p += 3;              // chop_frame
            else if (frameType == 251) p += 3;                                  // same_frame_extended
            else if (frameType >= 252 && frameType <= 254) {
                p += 3;
                for (int k = frameType - 251; k > 0; k--) p = remapType(target, donor, seedCount, data, p, i);
            } else if (frameType == 255) {
                p += 3;
                int locals = u2(data, need(data, p, 2, i, "local count")); p += 2;
                for (int k = 0; k < locals; k++) p = remapType(target, donor, seedCount, data, p, i);
                int stack = u2(data, need(data, p, 2, i, "stack count")); p += 2;
                for (int k = 0; k < stack; k++) p = remapType(target, donor, seedCount, data, p, i);
            } else {
                // 128-246 are unassigned by JVMS 4.7.4. Guessing a length for them would desync the
                // walk and silently corrupt every later frame, so they are refused.
                throw new IllegalStateException("StackMapTable entry " + i + " has frame type " + frameType
                        + ", which JVMS 4.7.4 does not define");
            }
        }
        if (p != data.length)
            throw new IllegalStateException("StackMapTable decoded " + p + " of " + data.length
                    + " bytes; the frame walk is out of step with the attribute");
    }

    /** Bounds check for the fixed-width reads inside a frame. Without it a truncated attribute
     *  surfaces as an ArrayIndexOutOfBoundsException, which says nothing about which entry or which
     *  field ran out of bytes. */
    private static int need(byte[] data, int p, int n, int entry, String what) {
        if (p < 0 || p + n > data.length)
            throw new IllegalStateException("StackMapTable entry " + entry + " ends inside its " + what
                    + ": byte " + p + " of " + data.length);
        return p;
    }

    private static int remapType(ClassFile target, ClassFile donor, int seedCount, byte[] data, int p, int entry) {
        need(data, p, 1, entry, "verification_type_info tag");
        int tag = data[p] & 0xFF;
        switch (tag) {
            case 0: case 1: case 2: case 3: case 4: case 5: case 6:
                return p + 1;              // Top, Integer, Float, Long, Double, Null, UninitializedThis
            case 7:                        // Object_variable_info
                need(data, p + 1, 2, entry, "Object_variable_info cp index");
                putU2(data, p + 1, mapIndex(target, donor, seedCount, u2(data, p + 1)));
                return p + 3;
            case 8:                        // Uninitialized_variable_info: a new bytecode offset
                return p + 3;
            default:
                throw new IllegalStateException("verification_type_info tag " + tag + " at StackMapTable"
                        + " offset " + p + " is not defined by JVMS 4.7.4");
        }
    }

    /** Human-readable rendering, for the bytecode inspection ADR-006 §3 asks for. */
    static String disassemble(byte[] code, ClassFile cf) {
        StringBuilder sb = new StringBuilder();
        for (Insn in : walk(code)) {
            sb.append(String.format("%4d  %-16s", in.pc, name(in.opcode)));
            if (in.isCp()) sb.append('#').append(in.o1).append("  ").append(describe(cf, in.o1));
            else if (in.isBranch()) sb.append("-> ").append(in.branchTarget());
            else if (in.length() == 2) sb.append(in.o1);
            else if (in.length() == 3) sb.append(in.o1);
            else if (in.length() >= 4) sb.append(in.o1).append(", ").append(in.o2);
            sb.append('\n');
        }
        return sb.toString();
    }

    static String describe(ClassFile cf, int index) {
        if (index <= 0 || index >= cf.cp.size()) return "<cp index out of range>";
        Cp e = cf.cp.get(index);
        if (e == null) return "<reserved long/double slot>";
        switch (e.tag) {
            case Cp.UTF8: return "Utf8 " + e.utf8Text();
            case Cp.INT: return "Integer " + (int) e.bits;
            case Cp.FLOAT: return "Float " + Float.intBitsToFloat((int) e.bits);
            case Cp.LONG: return "Long " + e.bits;
            case Cp.DOUBLE: return "Double " + Double.longBitsToDouble(e.bits);
            case Cp.CLASS: return "Class " + cf.cp.get(e.i1).utf8Text();
            case Cp.STRING: return "String " + cf.cp.get(e.i1).utf8Text();
            case Cp.FIELDREF: case Cp.METHODREF: case Cp.IFACEMETHODREF: {
                Cp nat = cf.cp.get(e.i2);
                return (e.tag == Cp.FIELDREF ? "Fieldref " : e.tag == Cp.METHODREF ? "Methodref " : "InterfaceMethodref ")
                        + cf.cp.get(cf.cp.get(e.i1).i1).utf8Text() + '.'
                        + cf.cp.get(nat.i1).utf8Text() + ':' + cf.cp.get(nat.i2).utf8Text();
            }
            case Cp.NAMEANDTYPE: return "NameAndType " + cf.cp.get(e.i1).utf8Text() + ':' + cf.cp.get(e.i2).utf8Text();
            default: return "tag " + e.tag;
        }
    }

    private static final String[] LOAD_STORE = {"i", "l", "f", "d", "a"};

    static String name(int op) {
        if (op >= 0x02 && op <= 0x08) return "iconst_" + (op - 3);
        if (op >= 0x09 && op <= 0x0A) return "lconst_" + (op - 0x09);
        if (op >= 0x0B && op <= 0x0D) return "fconst_" + (op - 0x0B);
        if (op >= 0x0E && op <= 0x0F) return "dconst_" + (op - 0x0E);
        if (op >= 0x1A && op <= 0x2D) return LOAD_STORE[(op - 0x1A) / 4] + "load_" + ((op - 0x1A) % 4);
        if (op >= 0x3B && op <= 0x4E) return LOAD_STORE[(op - 0x3B) / 4] + "store_" + ((op - 0x3B) % 4);
        switch (op) {
            case 0x00: return "nop";
            case 0x01: return "aconst_null";
            case 0x10: return "bipush";
            case 0x11: return "sipush";
            case 0x12: return "ldc";
            case 0x13: return "ldc_w";
            case 0x14: return "ldc2_w";
            case 0x15: return "iload";
            case 0x16: return "lload";
            case 0x17: return "fload";
            case 0x18: return "dload";
            case 0x19: return "aload";
            case 0x2E: return "iaload";
            case 0x2F: return "laload";
            case 0x32: return "aaload";
            case 0x36: return "istore";
            case 0x37: return "lstore";
            case 0x38: return "fstore";
            case 0x39: return "dstore";
            case 0x3A: return "astore";
            case 0x4F: return "iastore";
            case 0x50: return "lastore";
            case 0x53: return "aastore";
            case 0x57: return "pop";
            case 0x58: return "pop2";
            case 0x59: return "dup";
            case 0x84: return "iinc";
            case 0x85: return "i2l";
            case 0x88: return "l2i";
            case 0x99: return "ifeq";
            case 0x9A: return "ifne";
            case 0xA7: return "goto";
            case 0xAC: return "ireturn";
            case 0xAD: return "lreturn";
            case 0xAE: return "freturn";
            case 0xAF: return "dreturn";
            case 0xB0: return "areturn";
            case 0xB1: return "return";
            case 0xB2: return "getstatic";
            case 0xB3: return "putstatic";
            case 0xB4: return "getfield";
            case 0xB5: return "putfield";
            case 0xB6: return "invokevirtual";
            case 0xB7: return "invokespecial";
            case 0xB8: return "invokestatic";
            case 0xB9: return "invokeinterface";
            case 0xBB: return "new";
            case 0xBC: return "newarray";
            case 0xBD: return "anewarray";
            case 0xBE: return "arraylength";
            case 0xBF: return "athrow";
            case 0xC0: return "checkcast";
            case 0xC1: return "instanceof";
            case 0xC5: return "multianewarray";
            case 0xC6: return "ifnull";
            case 0xC7: return "ifnonnull";
            case 0xC8: return "goto_w";
            default: return String.format("op_%02X", op);
        }
    }

    private static int u2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }
    private static void putU2(byte[] d, int p, int v) { d[p] = (byte) (v >> 8); d[p + 1] = (byte) v; }
}
