package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** ADR-006 §3: independent unit tests for CodeRemapper's opcode whitelist and instruction length
 *  table, covering every supported opcode, the {@code wide} prefix, and the out-of-table rejection
 *  path.
 *
 *  The length table below is written out from JVMS 4.7 rather than read back out of CodeRemapper, so
 *  a transcription error in either one surfaces as a disagreement instead of a self-consistent
 *  tautology. That is the whole point: the remapper is length-preserving by design, so one wrong
 *  length desyncs the walk and silently rewrites the operand of some later instruction. Nothing
 *  downstream would notice until the JVM rejected the class, and by then the misaligned bytes are
 *  already recorded in the receipt.
 *
 *  The StackMapTable cases are here for the same reason. The differential corpus only ever produces
 *  the frame shapes its fixtures need, so the frame-type table would otherwise be almost entirely
 *  unexercised, including the 128-246 range JVMS leaves undefined. */
public final class CodeRemapperCheck {

    /** Instruction length in bytes, opcode included, transcribed from JVMS 4.7. Zero marks the
     *  three variable-length instructions whose size depends on their own operands. */
    private static final int[] JVMS_LEN = new int[256];
    /** Fixed-length instructions the remapper refuses on purpose, with the mnemonic its message has
     *  to name so a refusal stays diagnosable. */
    private static final Map<Integer, String> POLICY_REFUSED = new LinkedHashMap<>();
    /** Instructions whose operand is a constant-pool index. */
    private static final boolean[] CARRIES_CP = new boolean[256];
    private static final String UNKNOWN_REASON =
            "it is not a fixed-length JVM instruction on the stub whitelist";

    static {
        Arrays.fill(JVMS_LEN, 0x00, 0x10, 1);   // nop, aconst_null, the iconst/lconst/fconst/dconst families
        JVMS_LEN[0x10] = 2;                     // bipush
        JVMS_LEN[0x11] = 3;                     // sipush
        JVMS_LEN[0x12] = 2;                     // ldc
        JVMS_LEN[0x13] = 3;                     // ldc_w
        JVMS_LEN[0x14] = 3;                     // ldc2_w
        Arrays.fill(JVMS_LEN, 0x15, 0x1A, 2);   // iload .. aload
        Arrays.fill(JVMS_LEN, 0x1A, 0x36, 1);   // *load_N and the eight array loads
        Arrays.fill(JVMS_LEN, 0x36, 0x3B, 2);   // istore .. astore
        Arrays.fill(JVMS_LEN, 0x3B, 0x57, 1);   // *store_N and the eight array stores
        Arrays.fill(JVMS_LEN, 0x57, 0x84, 1);   // stack shuffling and arithmetic
        JVMS_LEN[0x84] = 3;                     // iinc, the only 3-byte instruction in that block
        Arrays.fill(JVMS_LEN, 0x85, 0x99, 1);   // conversions and the comparison family
        Arrays.fill(JVMS_LEN, 0x99, 0xA8, 3);   // if* and goto
        JVMS_LEN[0xA8] = 3;                     // jsr
        JVMS_LEN[0xA9] = 2;                     // ret
        JVMS_LEN[0xAA] = 0;                     // tableswitch, variable
        JVMS_LEN[0xAB] = 0;                     // lookupswitch, variable
        Arrays.fill(JVMS_LEN, 0xAC, 0xB2, 1);   // the six returns
        Arrays.fill(JVMS_LEN, 0xB2, 0xB9, 3);   // field access and the three invokes
        JVMS_LEN[0xB9] = 5;                     // invokeinterface: index, count, 0
        JVMS_LEN[0xBA] = 5;                     // invokedynamic
        JVMS_LEN[0xBB] = 3;                     // new
        JVMS_LEN[0xBC] = 2;                     // newarray
        JVMS_LEN[0xBD] = 3;                     // anewarray
        JVMS_LEN[0xBE] = 1;                     // arraylength
        JVMS_LEN[0xBF] = 1;                     // athrow
        JVMS_LEN[0xC0] = 3;                     // checkcast
        JVMS_LEN[0xC1] = 3;                     // instanceof
        JVMS_LEN[0xC2] = 1;                     // monitorenter
        JVMS_LEN[0xC3] = 1;                     // monitorexit
        JVMS_LEN[0xC4] = 0;                     // wide, variable
        JVMS_LEN[0xC5] = 4;                     // multianewarray: index, dimensions
        JVMS_LEN[0xC6] = 3;                     // ifnull
        JVMS_LEN[0xC7] = 3;                     // ifnonnull
        JVMS_LEN[0xC8] = 5;                     // goto_w
        JVMS_LEN[0xC9] = 5;                     // jsr_w
        JVMS_LEN[0xCA] = 1;                     // breakpoint
        // 0xCB..0xFD are unused by the JVM and stay zero.
        JVMS_LEN[0xFE] = 1;                     // impdep1
        JVMS_LEN[0xFF] = 1;                     // impdep2

        POLICY_REFUSED.put(0xA8, "jsr");
        POLICY_REFUSED.put(0xA9, "ret");
        POLICY_REFUSED.put(0xAA, "tableswitch");
        POLICY_REFUSED.put(0xAB, "lookupswitch");
        POLICY_REFUSED.put(0xBA, "invokedynamic");
        POLICY_REFUSED.put(0xC2, "monitorenter");
        POLICY_REFUSED.put(0xC3, "monitorexit");
        POLICY_REFUSED.put(0xC4, "wide");
        POLICY_REFUSED.put(0xC9, "jsr_w");
        POLICY_REFUSED.put(0xCA, "breakpoint");
        POLICY_REFUSED.put(0xFE, "impdep1");
        POLICY_REFUSED.put(0xFF, "impdep2");

        for (int op : new int[] {0x12, 0x13, 0x14, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8,
                0xB9, 0xBB, 0xBD, 0xC0, 0xC1, 0xC5})
            CARRIES_CP[op] = true;
    }

    private static int checks;

    public static void main(String[] args) {
        lengthTableAgreesWithJvms();
        refusedSetIsExactlyTheDocumentedOne();
        cpOperandClassification();
        operandShapes();
        branchOffsets();
        truncatedInstruction();
        stackMapFrameShapes();
        stackMapObjectIndexIsRemapped();
        stackMapUndefinedFrameTypes();
        stackMapBadTypeInfoTag();
        stackMapTruncatedAndLeftover();
        stackMapUninitializedOffsetIsNotACpIndex();
        exceptionCatchTypeIsRemapped();
        mapIndexRefusals();
        longIndexIsConsistentAcrossInserts();
        ldcCannotWiden();
        System.out.println("CodeRemapper checks passed: " + checks
                + " (all 256 opcodes x length/whitelist/cp, " + POLICY_REFUSED.size()
                + " named policy refusals, StackMapTable frame walk and cp translation)");
    }

    // ---- the length table and the whitelist ----

    private static void lengthTableAgreesWithJvms() {
        List<String> wrong = new ArrayList<>();
        for (int op = 0; op < 256; op++) {
            int expected = JVMS_LEN[op];
            boolean refuse = expected == 0 || POLICY_REFUSED.containsKey(op);
            byte[] code = new byte[refuse ? 1 : expected];
            code[0] = (byte) op;
            try {
                List<CodeRemapper.Insn> insns = CodeRemapper.walk(code);
                if (refuse) {
                    wrong.add(String.format("0x%02X is accepted but must be refused", op));
                } else if (insns.size() != 1) {
                    wrong.add(String.format("0x%02X decoded %d instructions out of a %d-byte body, expected 1",
                            op, insns.size(), expected));
                } else if (insns.get(0).length() != expected) {
                    wrong.add(String.format("0x%02X has length %d, JVMS says %d",
                            op, insns.get(0).length(), expected));
                } else {
                    checks++;
                }
            } catch (IllegalStateException e) {
                if (!refuse)
                    wrong.add(String.format("0x%02X is refused but JVMS gives it a fixed length of %d: %s",
                            op, expected, e.getMessage()));
                else checks++;
            }
        }
        if (!wrong.isEmpty()) throw new AssertionError("length table disagreements:\n  " + String.join("\n  ", wrong));
    }

    private static void refusedSetIsExactlyTheDocumentedOne() {
        List<String> wrong = new ArrayList<>();
        for (int op = 0; op < 256; op++) {
            if (JVMS_LEN[op] > 0 && !POLICY_REFUSED.containsKey(op)) continue;
            String message;
            try {
                CodeRemapper.walk(new byte[] {(byte) op});
                continue;   // lengthTableAgreesWithJvms already failed on this
            } catch (IllegalStateException e) {
                message = e.getMessage();
            }
            if (!message.contains(String.format("opcode 0x%02X", op)))
                wrong.add(String.format("0x%02X refusal does not name its own opcode: %s", op, message));
            String mnemonic = POLICY_REFUSED.get(op);
            if (mnemonic != null) {
                // A deliberate refusal has to say which instruction it is and why. "Not on the
                // whitelist" for monitorenter would hide that the refusal is a policy decision.
                if (!message.contains(mnemonic))
                    wrong.add(String.format("0x%02X refusal does not name %s: %s", op, mnemonic, message));
            } else if (!message.contains(UNKNOWN_REASON)) {
                wrong.add(String.format("0x%02X is unassigned by the JVM but got a specific reason: %s", op, message));
            }
            checks++;
        }
        if (!wrong.isEmpty()) throw new AssertionError("refusal message problems:\n  " + String.join("\n  ", wrong));
    }

    private static void cpOperandClassification() {
        List<String> wrong = new ArrayList<>();
        for (int op = 0; op < 256; op++) {
            if (JVMS_LEN[op] == 0 || POLICY_REFUSED.containsKey(op)) continue;
            byte[] code = new byte[JVMS_LEN[op]];
            code[0] = (byte) op;
            boolean actual = CodeRemapper.walk(code).get(0).isCp();
            if (actual != CARRIES_CP[op])
                wrong.add(String.format("0x%02X %s a cp operand", op, actual ? "claims" : "does not claim"));
            checks++;
        }
        if (!wrong.isEmpty()) throw new AssertionError("cp classification disagreements:\n  " + String.join("\n  ", wrong));
    }

    private static void operandShapes() {
        // ldc is the only 1-byte cp operand. If the table said CP2, walk would report a truncated
        // instruction here instead of decoding the operand.
        eq("ldc operand", 42, CodeRemapper.walk(new byte[] {0x12, 42}).get(0).o1);
        eq("ldc_w operand", 0x1234, CodeRemapper.walk(new byte[] {0x13, 0x12, 0x34}).get(0).o1);
        CodeRemapper.Insn itf = CodeRemapper.walk(new byte[] {(byte) 0xB9, 0x01, 0x02, 3, 0}).get(0);
        eq("invokeinterface index", 0x0102, itf.o1);
        eq("invokeinterface count", 3, itf.o2);
        CodeRemapper.Insn mana = CodeRemapper.walk(new byte[] {(byte) 0xC5, 0x00, 0x09, 2}).get(0);
        eq("multianewarray index", 9, mana.o1);
        eq("multianewarray dimensions", 2, mana.o2);
        // The slot operand of the wide store family is one byte, which is what keeps a stub's locals
        // addressable without the wide prefix the remapper refuses.
        eq("astore slot", 200, CodeRemapper.walk(new byte[] {0x3A, (byte) 200}).get(0).o1);
        eq("iinc length", 3, CodeRemapper.walk(new byte[] {(byte) 0x84, 1, (byte) 0xFF}).get(0).length());
    }

    private static void branchOffsets() {
        eq("goto backward", -5, CodeRemapper.walk(new byte[] {(byte) 0xA7, (byte) 0xFF, (byte) 0xFB}).get(0).branchTarget());
        eq("goto forward", 8, CodeRemapper.walk(new byte[] {(byte) 0xA7, 0x00, 0x08}).get(0).branchTarget());
        eq("ifnull backward", -1, CodeRemapper.walk(new byte[] {(byte) 0xC6, (byte) 0xFF, (byte) 0xFF}).get(0).branchTarget());
        // goto_w's offset is a signed 4 bytes. Reading only the high half, or reading it unsigned,
        // renders a target the disassembly evidence would then assert against.
        eq("goto_w backward", -70000,
                CodeRemapper.walk(new byte[] {(byte) 0xC8, (byte) 0xFF, (byte) 0xFE, (byte) 0xEE, (byte) 0x90}).get(0).branchTarget());
        eq("goto_w forward", 70000,
                CodeRemapper.walk(new byte[] {(byte) 0xC8, 0x00, 0x01, 0x11, 0x70}).get(0).branchTarget());
        CodeRemapper.Insn atPc = CodeRemapper.walk(new byte[] {0x00, 0x00, (byte) 0xA7, (byte) 0xFF, (byte) 0xFE}).get(2);
        eq("branch target is pc-relative", 0, atPc.branchTarget());
    }

    private static void truncatedInstruction() {
        expect("a 3-byte invokestatic cut to 2 bytes",
                "ends inside the 3-byte instruction at pc 0", new byte[] {(byte) 0xB8, 0x00});
        expect("a 5-byte invokeinterface cut to 4 bytes",
                "ends inside the 5-byte instruction at pc 0", new byte[] {(byte) 0xB9, 0x00, 0x01, 0x02});
        expect("a 5-byte goto_w cut to 3 bytes",
                "ends inside the 5-byte instruction at pc 0", new byte[] {(byte) 0xC8, 0x00, 0x01});
        expect("a trailing partial instruction after a valid one",
                "ends inside the 2-byte instruction at pc 1", new byte[] {0x00, 0x3A});
        checks += 4;
    }

    // ---- StackMapTable ----

    private static void stackMapFrameShapes() {
        // Every frame type JVMS defines has to be consumed exactly. remapStackMap fails if the walk
        // ends anywhere but the last byte, so "no exception" is the assertion.
        List<String> labels = new ArrayList<>();
        List<byte[]> bodies = new ArrayList<>();
        for (int ft = 0; ft <= 63; ft += 21) { labels.add("same_frame " + ft); bodies.add(frame(ft)); }
        for (int tag = 0; tag <= 8; tag++) {
            labels.add("same_locals_1_stack tag " + tag);
            // Tags 0-6 carry no operand. Object_variable_info carries a cp index and
            // Uninitialized_variable_info a bytecode offset, so those two are three bytes.
            bodies.add(tag <= 6 ? frame(64 + tag, tag) : frame(64 + tag, tag, 0, 3));
        }
        labels.add("same_locals_1_stack_frame_extended");
        bodies.add(frame(247, 0, 10, 7, 0, 3));
        for (int ft = 248; ft <= 250; ft++) { labels.add("chop_frame " + ft); bodies.add(frame(ft, 0, 10)); }
        labels.add("same_frame_extended");
        bodies.add(frame(251, 0, 10));
        for (int ft = 252; ft <= 254; ft++) {
            labels.add("append_frame " + ft);
            int appended = ft - 251;
            byte[] b = new byte[5 + appended];
            putU2(b, 0, 1);
            b[2] = (byte) ft;
            putU2(b, 3, 10);
            for (int k = 0; k < appended; k++) b[5 + k] = 1;   // Integer_variable_info, one byte
            bodies.add(b);
        }
        labels.add("full_frame");
        bodies.add(new byte[] {0, 1, (byte) 255, 0, 10, 0, 2, 7, 0, 3, 1, 0, 1, 4});

        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < bodies.size(); i++) {
            try {
                remapFrames(bodies.get(i));
                checks++;
            } catch (RuntimeException e) {
                wrong.add(labels.get(i) + ": " + e.getMessage());
            }
        }
        if (!wrong.isEmpty()) throw new AssertionError("frame shapes refused:\n  " + String.join("\n  ", wrong));
    }

    private static void stackMapObjectIndexIsRemapped() {
        // The pass-through cases above all use an index below the seed boundary, so they would still
        // pass if remapStackMap never translated anything. This one uses a Class constant the donor
        // gained after the seed, which is exactly what an unseeded ASM handler frame produces.
        Pools p = new Pools();
        // Pad the target so the translated index cannot land on the same number as the donor's by
        // coincidence, which is what happens when the two prefixes are the same length.
        p.target.addUtf8("padding so the translated index cannot coincide");
        int appended = p.donorOnlyClass("java/lang/Object");
        byte[] body = frame(64, 7, appended >> 8, appended & 0xFF);
        int before = p.target.cp.size();
        remapFrames(p, body);
        int mapped = u2(body, 4);
        if (mapped == appended)
            throw new AssertionError("the donor index " + appended + " was left in the frame verbatim");
        if (p.target.cp.get(mapped).tag != Cp.CLASS || !"java/lang/Object".equals(p.target.refClass(mapped)))
            throw new AssertionError("frame cp index remapped to " + mapped + ", which is "
                    + CodeRemapper.describe(p.target, mapped));
        eq("an index below the seed boundary stays put", p.throwableClass,
                CodeRemapper.mapIndex(p.target, p.donor, p.seedCount, p.throwableClass));
        eq("translating one frame Class appends its Utf8 and the Class", before + 2, p.target.cp.size());
    }

    private static void stackMapUndefinedFrameTypes() {
        // 128-246 are unassigned by JVMS 4.7.4. Guessing a length desyncs the walk and corrupts
        // every later frame, so the whole range has to be refused rather than stepped over.
        List<String> wrong = new ArrayList<>();
        for (int ft = 128; ft <= 246; ft++) {
            try {
                remapFrames(frame(ft, 0, 10));
                wrong.add("frame type " + ft + " was accepted");
            } catch (IllegalStateException e) {
                if (!e.getMessage().contains("which JVMS 4.7.4 does not define"))
                    wrong.add("frame type " + ft + ": " + e.getMessage());
                else checks++;
            }
        }
        if (!wrong.isEmpty()) throw new AssertionError("undefined frame types:\n  " + String.join("\n  ", wrong));
    }

    private static void stackMapBadTypeInfoTag() {
        for (int tag : new int[] {9, 10, 200, 255}) {
            expectFrame("verification_type_info tag " + tag,
                    "verification_type_info tag " + tag, frame(64, tag, 0, 3));
            checks++;
        }
    }

    private static void stackMapTruncatedAndLeftover() {
        expectFrame("one entry declared but no frame bytes",
                "entry 0 starts at byte 2 of a 2-byte attribute", new byte[] {0, 1});
        expectFrame("zero entries declared but a stray trailing byte",
                "decoded 2 of 3 bytes", new byte[] {0, 0, 0});
        expectFrame("two entries declared but only one present",
                "entry 1 starts at byte 3 of a 3-byte attribute", new byte[] {0, 2, 0});
        expectFrame("a full_frame that stops inside its stack count",
                "entry 0 ends inside its stack count", new byte[] {0, 1, (byte) 255, 0, 10, 0, 1, 7, 0, 3, 0});
        expectFrame("an Object_variable_info whose cp index is cut in half",
                "entry 0 ends inside its Object_variable_info cp index", frame(64, 7, 0));
        checks += 5;
    }

    private static void stackMapUninitializedOffsetIsNotACpIndex() {
        // Tag 8 carries a bytecode offset. Read as a cp index, 4096 is outside any pool the stub
        // donor has, so a remapper that confused the two would fail here instead of passing a
        // relocated offset through as if it were still pointing at the same instruction.
        byte[] body = frame(64, (byte) 8, 0x10, 0x00);
        remapFrames(body);
        eq("uninitialized offset preserved", 0x1000, u2(body, 4));
    }

    private static void exceptionCatchTypeIsRemapped() {
        Pools p = new Pools();
        int appended = p.donorOnlyClass("java/lang/Object");
        ClassFile.CodeAttr code = new ClassFile.CodeAttr();
        code.maxStack = 1;
        code.maxLocals = 1;
        code.code = new byte[] {(byte) 0xB1};
        code.exceptions.add(handler(p.throwableClass));   // below the seed boundary
        code.exceptions.add(handler(appended));            // appended to the donor only
        code.exceptions.add(handler(0));                   // catch-all
        int before = p.target.cp.size();
        CodeRemapper.remap(p.target, p.donor, p.seedCount, code);
        eq("an index below the seed boundary is unchanged", p.throwableClass, code.exceptions.get(0).catchType);
        eq("a catch-all handler keeps index 0", 0, code.exceptions.get(2).catchType);
        int translated = code.exceptions.get(1).catchType;
        if (translated < before)
            throw new AssertionError("donor index " + appended + " was passed through as a target index");
        if (p.target.cp.get(translated).tag != Cp.CLASS
                || !"java/lang/Object".equals(p.target.refClass(translated)))
            throw new AssertionError("catch type remapped to target index " + translated + ", which is "
                    + CodeRemapper.describe(p.target, translated));
        eq("translating one Class constant appends its Utf8 and the Class", before + 2, p.target.cp.size());
    }

    private static ClassFile.ExcEntry handler(int catchType) {
        ClassFile.ExcEntry e = new ClassFile.ExcEntry();
        e.startPc = 0; e.endPc = 1; e.handlerPc = 1; e.catchType = catchType;
        return e;
    }

    // ---- mapIndex ----

    private static void mapIndexRefusals() {
        Pools p = new Pools();
        eq("index 0 means no entry", 0, CodeRemapper.mapIndex(p.target, p.donor, p.seedCount, 0));
        eq("an index below the seed boundary maps to itself", p.throwableClass,
                CodeRemapper.mapIndex(p.target, p.donor, p.seedCount, p.throwableClass));
        expectIndex(p, p.donor.cp.size() + 40, "outside its pool");
        expectIndex(p, p.longGapSlot(), "reserved second slot");
        expectIndex(p, p.donorOnlyString(), "cannot rebuild in the target pool");
        checks += 5;
    }

    private static void longIndexIsConsistentAcrossInserts() {
        // mapIndex translates an INT/FLOAT/LONG/DOUBLE by handing the bits to ClassFile.addConstant,
        // so the index it gets back ends up in an instruction operand. addConstant used to reserve a
        // long's second pool slot before computing its return value, so the first insert of a value
        // returned the gap slot while a repeat returned the constant. An ldc2_w built from the first
        // answer points at a null pool entry and the JVM rejects the class.
        ClassFile cf = new ClassFile();
        long bits = 0x1122334455667788L;
        int first = cf.addConstant(Cp.LONG, bits);
        eq("a repeated long constant dedups", first, cf.addConstant(Cp.LONG, bits));
        if (cf.cp.get(first) == null || cf.cp.get(first).tag != Cp.LONG)
            throw new AssertionError("addConstant returned index " + first + ", which is not the LONG entry");
        if (cf.cp.get(first + 1) != null)
            throw new AssertionError("the long's reserved second slot at " + (first + 1) + " is not a gap");
        int d = cf.addConstant(Cp.DOUBLE, Double.doubleToRawLongBits(1.5));
        if (cf.cp.get(d) == null || cf.cp.get(d).tag != Cp.DOUBLE)
            throw new AssertionError("addConstant returned index " + d + ", which is not the DOUBLE entry");
        int i = cf.addConstant(Cp.INT, 7L);
        if (cf.cp.get(i) == null || cf.cp.get(i).tag != Cp.INT)
            throw new AssertionError("addConstant returned index " + i + ", which is not the INT entry");
        if (i + 1 < cf.cp.size() && cf.cp.get(i + 1) == null)
            throw new AssertionError("a single-slot INT reserved a gap at " + (i + 1));
        checks += 3;
    }

    private static void ldcCannotWiden() {
        // Widening ldc to ldc_w would shift every following pc, so a 1-byte operand that does not fit
        // is a hard failure. The target pool is padded so the same content lands above 255.
        ClassFile target = new ClassFile();
        for (int i = 0; i < 300; i++) target.addUtf8("pad" + i);
        int needleInTarget = target.addUtf8("needle");
        ClassFile donor = new ClassFile();
        int needleInDonor = donor.addUtf8("needle");
        if (needleInTarget <= 255) throw new AssertionError("test fixture failed to push the index past 255");

        ClassFile.CodeAttr wide = new ClassFile.CodeAttr();
        wide.code = new byte[] {0x13, (byte) (needleInDonor >> 8), (byte) needleInDonor};
        wide.maxStack = 1; wide.maxLocals = 1;
        CodeRemapper.remap(target, donor, 1, wide);
        eq("ldc_w takes the translated index", needleInTarget, u2(wide.code, 1));

        ClassFile.CodeAttr narrow = new ClassFile.CodeAttr();
        narrow.code = new byte[] {0x12, (byte) needleInDonor};
        narrow.maxStack = 1; narrow.maxLocals = 1;
        expect("an ldc that would need a target index above 255",
                "does not fit its 1-byte operand", target, donor, 1, narrow);
        checks += 2;
    }

    // ---- helpers ----

    /** A target/donor pair sharing a pool prefix, so {@code seedCount} is the prefix length and
     *  every index below it maps to itself. Anything appended to the donor only stands in for a
     *  constant ASM added that StubEmitter forgot to pre-seed. */
    private static final class Pools {
        final ClassFile target = new ClassFile();
        final ClassFile donor = new ClassFile();
        final int stackMapTableUtf8;
        final int throwableClass;
        final int seedCount;

        Pools() {
            stackMapTableUtf8 = target.addUtf8("StackMapTable");
            throwableClass = target.addClassRef(target.addUtf8("java/lang/Throwable"));
            donor.addUtf8("StackMapTable");
            donor.addClassRef(donor.addUtf8("java/lang/Throwable"));
            seedCount = donor.cp.size();
        }

        int donorOnlyClass(String internalName) { return donor.addClassRef(donor.addUtf8(internalName)); }

        int donorOnlyString() {
            int utf8 = donor.addUtf8("a string constant");
            donor.cp.add(Cp.ref(Cp.STRING, utf8, 0));
            return donor.cp.size() - 1;
        }

        int longGapSlot() {
            int at = donor.addConstant(Cp.LONG, 1L);
            return at + 1;   // the reserved null slot a long leaves behind
        }
    }

    /** Runs a StackMapTable body through remap against a throwaway pool pair. */
    private static void remapFrames(byte[] body) {
        remapFrames(new Pools(), body);
    }

    private static void remapFrames(Pools p, byte[] body) {
        ClassFile.CodeAttr code = new ClassFile.CodeAttr();
        code.maxStack = 1;
        code.maxLocals = 1;
        code.code = new byte[] {(byte) 0xB1};
        code.attributes.add(new ClassFile.Attr(p.stackMapTableUtf8, body, "StackMapTable"));
        CodeRemapper.remap(p.target, p.donor, p.seedCount, code);
        if (!"StackMapTable".equals(code.attributes.get(0).name))
            throw new AssertionError("the attribute name did not survive remapping: " + code.attributes.get(0).name);
    }

    private static byte[] frame(int... bytes) {
        byte[] b = new byte[bytes.length + 2];
        putU2(b, 0, 1);
        for (int i = 0; i < bytes.length; i++) b[i + 2] = (byte) bytes[i];
        return b;
    }

    private static void expect(String what, String fragment, byte[] code) {
        try {
            CodeRemapper.walk(code);
        } catch (IllegalStateException e) {
            if (!e.getMessage().contains(fragment))
                throw new AssertionError(what + ": expected a message containing \"" + fragment + "\", got: " + e.getMessage());
            return;
        }
        throw new AssertionError(what + ": expected a refusal, but the bytecode was accepted");
    }

    private static void expectFrame(String what, String fragment, byte[] stackMapBody) {
        try {
            remapFrames(stackMapBody);
        } catch (IllegalStateException e) {
            if (!e.getMessage().contains(fragment))
                throw new AssertionError(what + ": expected a message containing \"" + fragment + "\", got: " + e.getMessage());
            return;
        }
        throw new AssertionError(what + ": expected a refusal, but the frame was accepted");
    }

    private static void expect(String what, String fragment, ClassFile target, ClassFile donor,
                              int seedCount, ClassFile.CodeAttr code) {
        try {
            CodeRemapper.remap(target, donor, seedCount, code);
        } catch (IllegalStateException e) {
            if (!e.getMessage().contains(fragment))
                throw new AssertionError(what + ": expected a message containing \"" + fragment + "\", got: " + e.getMessage());
            return;
        }
        throw new AssertionError(what + ": expected a refusal, but the remap succeeded");
    }

    private static void expectIndex(Pools p, int donorIndex, String fragment) {
        try {
            CodeRemapper.mapIndex(p.target, p.donor, p.seedCount, donorIndex);
        } catch (IllegalStateException e) {
            if (!e.getMessage().contains(fragment))
                throw new AssertionError("donor index " + donorIndex + ": expected a message containing \""
                        + fragment + "\", got: " + e.getMessage());
            return;
        }
        throw new AssertionError("donor index " + donorIndex + ": expected a refusal");
    }

    private static void eq(String what, int expected, int actual) {
        if (expected != actual) throw new AssertionError(what + ": expected " + expected + ", got " + actual);
        checks++;
    }

    private static int u2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }
    private static void putU2(byte[] d, int p, int v) { d[p] = (byte) (v >> 8); d[p + 1] = (byte) v; }
}
