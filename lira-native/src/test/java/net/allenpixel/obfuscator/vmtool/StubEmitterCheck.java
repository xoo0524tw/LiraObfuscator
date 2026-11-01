package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Structural verification of the stub ASM emits. ADR-006 §3.
 *
 *  The differential matrix proves a converted payload runs. It cannot prove the stub has the shape
 *  the ADR fixes, because a shape defect that still happens to execute — a release inside the
 *  protected region, a result read after the frame is gone, a maxStack ASM guessed at — stays green
 *  until a payload reaches the path that distinguishes it. This check reads the emitted Code
 *  attribute directly, so the properties hold for every stub rather than for the ones a fixture
 *  happened to exercise.
 *
 *  Two assertions are independent recomputations rather than echoes of the emitter. maxStack is
 *  derived here by a fixed-point operand-stack walk over the decoded instructions, which is what
 *  makes the value ASM-computed instead of the hardcoded 8 the legacy emitter used; and the slot
 *  arithmetic is derived from the descriptor by code that does not call the emitter's helpers. If a
 *  future change reintroduces a constant maxStack or shifts a slot, one of the two disagrees.
 *
 *  The corpus is a floor, not a sample. coverageFloor fails if a return kind, a static or instance
 *  shape, a reference parameter, a category-2 parameter or an array return drops out, so the corpus
 *  cannot be quietly narrowed to make a later failure disappear. */
public final class StubEmitterCheck {

    private static final String POOL = "q7/pl";
    private static final long SEED = 20261018L;
    private static int checks;

    /** One stub shape. Descriptor plus static-ness is everything the emitter reads off the member,
     *  so those two fields define the case; the bridge name selects the lookup path. */
    private static final class Case {
        final String id, desc;
        final boolean isStatic;
        final String bridge;      // null drives the MethodHandles.lookup path

        Case(String id, String desc, boolean isStatic, String bridge) {
            this.id = id; this.desc = desc; this.isStatic = isStatic; this.bridge = bridge;
        }

        char ret() { return desc.charAt(desc.indexOf(')') + 1); }
    }

    private static final Case[] CASES = {
            new Case("static-void",      "()V",                                       true,  null),
            new Case("instance-int",     "()I",                                       false, null),
            new Case("static-long-cat2", "(IJ)J",                                     true,  null),
            new Case("instance-double",  "(D)D",                                      false, "lk$0"),
            new Case("static-float",     "(F)F",                                      true,  null),
            new Case("instance-string",  "(Ljava/lang/String;I)Ljava/lang/String;",    false, null),
            new Case("static-arrays",    "([I[[Ljava/lang/Object;)Ljava/util/List;",   true,  "lk$1"),
            new Case("instance-object",  "(Ljava/lang/Object;)Ljava/lang/Object;",     false, null),
            new Case("static-array-ret", "([B)[B",                                    true,  null),
            new Case("every-primitive",  "(ZBCSIJFD)I",                               true,  null),
            new Case("instance-ref-void","(Ljava/lang/String;)V",                     false, null),
            new Case("instance-cat2-int","(J)I",                                      false, "lk$2"),
    };

    public static void main(String[] args) {
        StringBuilder dump = new StringBuilder();
        for (Case c : CASES)
            for (StubEmitter.FrameMode mode : StubEmitter.FrameMode.values())
                dump.append(run(c, mode));

        coverageFloor(Arrays.asList(CASES));
        fromOptionVocabulary();
        mismatchedLiftIsRefused();
        bootstrapMethodsMustSurviveSeeding();

        if (Boolean.getBoolean("lira.stubdump")) System.out.println(dump);
        System.out.println("StubEmitter checks passed: " + checks + " (" + CASES.length
                + " shapes x " + StubEmitter.FrameMode.values().length + " frame modes, plus the"
                + " coverage floor, option vocabulary, lift-mismatch refusals and a target whose"
                + " pool carries an invokedynamic site)");
    }

    /** Emits one shape in one mode and asserts every structural property the ADR fixes. Returns the
     *  disassembly so {@code -Dlira.stubdump} can print it; the assertions run either way. */
    private static String run(Case c, StubEmitter.FrameMode mode) {
        Target t = new Target(c);
        Renamer ren = new Renamer(new Random(SEED));
        List<byte[]> bystandersBefore = snapshotBystanders(t.cf);

        StubEmitter.Result res = StubEmitter.emit(t.cf, t.stub, t.vm, ren, POOL, c.bridge, mode);
        String label = c.id + "/" + mode;
        ClassFile.CodeAttr code = res.code;
        List<CodeRemapper.Insn> insns = CodeRemapper.walk(code.code);

        eq(label + " hierarchy queries", 0, res.hierarchyQueries);
        gt(label + " seeded constants", res.seededConstants, 0);
        eq(label + " mode echoed", mode, res.mode);

        // Slot arithmetic, recomputed from the descriptor without the emitter's helpers.
        int paramSlots = 0;
        for (int k : paramKinds(c.desc)) paramSlots += width(k);
        int frameSlot = paramSlots + (c.isStatic ? 0 : 1);
        int resultWidth = c.ret() == 'V' ? 0 : (c.ret() == 'J' || c.ret() == 'D') ? 2 : 1;
        eq(label + " frameSlot", frameSlot, res.frameSlot);
        eq(label + " resultWidth", resultWidth, res.resultWidth);
        eq(label + " resultSlot", frameSlot + 1, res.resultSlot);
        eq(label + " throwSlot", frameSlot + 1 + resultWidth, res.throwSlot);

        // The two shapes need different local counts, and the difference is the point. ARENA parks
        // the result in a JVM local and keeps the throwable in another, so it can release the frame
        // before returning. FRESH reads the result straight off the frame and has no handler, so
        // both of those slots would be dead space.
        if (mode == StubEmitter.FrameMode.ARENA) {
            eq(label + " maxLocals (frame, result local, throwable local)",
                    frameSlot + resultWidth + 2, code.maxLocals);
            // ADR-006 §2.7: the result is parked in a JVM local before the frame is released, so a
            // released frame is never read afterwards. void has no result local, which is the one
            // case where resultSlot and throwSlot coincide.
            if (resultWidth > 0)
                isTrue(label + " parks the whole result in a local before release",
                        storesToSlot(insns, res.resultSlot, resultWidth));
        } else {
            eq(label + " maxLocals (frame only)", frameSlot + 1, code.maxLocals);
            isTrue(label + " does not park a result it returns straight off the frame",
                    !storesToSlot(insns, res.resultSlot, Math.max(resultWidth, 1)));
        }

        lt(label + " maxLocals stays below the wide prefix bound", code.maxLocals, 256);
        eq(label + " maxStack matches an independent operand-stack walk",
                simulateMaxStack(code.code.length, insns, t.cf, code.exceptions), code.maxStack);
        cpIntegrity(label, code, t.cf, insns);

        if (mode == StubEmitter.FrameMode.FRESH) {
            eq(label + " handler count", 0, code.exceptions.size());
            isTrue(label + " carries no StackMapTable", attrOf(code, "StackMapTable") == null);
        } else {
            eq(label + " handler count", 1, code.exceptions.size());
            ClassFile.ExcEntry h = code.exceptions.get(0);
            eq(label + " catch type", "java/lang/Throwable", classNameOf(t.cf, h.catchType));

            // ADR-006 §2.6: the region opens only once a frame exists to release, so the store of
            // the frame local must precede startPc, and neither release may sit inside it.
            int storePc = pcOfFrameStore(insns, frameSlot);
            isTrue(label + " region opens after the frame store (startPc " + h.startPc
                    + " > store at " + storePc + ")", h.startPc > storePc);
            int releases = 0;
            for (CodeRemapper.Insn in : insns) {
                if (!isRelease(t.cf, in, ren)) continue;
                releases++;
                isTrue(label + " release at pc " + in.pc + " is outside the protected region ["
                                + h.startPc + "," + h.endPc + ")",
                        in.pc < h.startPc || in.pc >= h.endPc);
            }
            eq(label + " release call sites (normal exit and handler)", 2, releases);
            isTrue(label + " region ends no later than the handler", h.endPc <= h.handlerPc);
            // The handler rethrows rather than swallowing, so a payload exception still propagates.
            isTrue(label + " handler rethrows", handlerRethrows(insns, h.handlerPc));

            ClassFile.Attr smt = attrOf(code, "StackMapTable");
            isTrue(label + " carries a StackMapTable", smt != null);
            gt(label + " StackMapTable has entries", u2(smt.data, 0), 0);
        }

        // The ADR's bytecode-inspection requirement, served by the remapper's own disassembler.
        String dis = CodeRemapper.disassemble(code.code, t.cf);
        int decoded = 0;
        for (CodeRemapper.Insn in : insns) decoded += in.length();
        eq(label + " disassembly consumes the whole Code attribute", code.code.length, decoded);
        contains(label + " disassembly shows the pool install", dis, "install$");
        contains(label + " disassembly shows the VM entry", dis, "run");
        if (mode == StubEmitter.FrameMode.ARENA) {
            contains(label + " disassembly shows the lease", dis, "acquire");
            contains(label + " disassembly shows the rethrow", dis, "athrow");
        }

        roundTrip(label, t, res, mode, bystandersBefore);
        return "=== " + label + " ===\n" + StubEmitter.describe(code, t.cf).get(0) + "\n" + dis + "\n";
    }

    /** Writes the class with the stub installed, reads it back, and asserts nothing else moved. */
    private static void roundTrip(String label, Target t, StubEmitter.Result res,
                                  StubEmitter.FrameMode mode, List<byte[]> bystandersBefore) {
        t.stub.code = res.code;
        ensureCodeAttr(t.cf, t.stub);
        byte[] written = ClassWriter.write(t.cf);
        ClassFile back = ClassReader.parse(written);

        ClassFile.Member stubBack = back.findMethod(t.stub.name(t.cf), t.stub.desc(t.cf));
        isTrue(label + " round-trip keeps the stub method", stubBack != null && stubBack.code != null);
        isTrue(label + " round-trip keeps the stub bytecode",
                Arrays.equals(res.code.code, stubBack.code.code));
        eq(label + " round-trip keeps maxStack", res.code.maxStack, stubBack.code.maxStack);
        eq(label + " round-trip keeps maxLocals", res.code.maxLocals, stubBack.code.maxLocals);
        eq(label + " round-trip keeps the handler table size",
                res.code.exceptions.size(), stubBack.code.exceptions.size());
        for (int i = 0; i < res.code.exceptions.size(); i++) {
            ClassFile.ExcEntry a = res.code.exceptions.get(i), b = stubBack.code.exceptions.get(i);
            eq(label + " handler " + i + " startPc", a.startPc, b.startPc);
            eq(label + " handler " + i + " endPc", a.endPc, b.endPc);
            eq(label + " handler " + i + " handlerPc", a.handlerPc, b.handlerPc);
            eq(label + " handler " + i + " catch type",
                    classNameOf(t.cf, a.catchType), classNameOf(back, b.catchType));
        }

        // ADR-006 §2.8: untouched members keep their Code bytes, their nested Code attributes and
        // their non-Code attributes, because ClassWriter re-serializes from the model.
        List<byte[]> bystandersAfter = snapshotBystanders(back);
        eq(label + " bystander method count", bystandersBefore.size(), bystandersAfter.size());
        for (int i = 0; i < bystandersBefore.size(); i++)
            isTrue(label + " bystander " + i + " survives byte for byte",
                    Arrays.equals(bystandersBefore.get(i), bystandersAfter.get(i)));

        // ASM has to read back what the tool wrote. The frame count is what distinguishes the two
        // shapes at the class-file level rather than only at the model level.
        AsmRead r = readWithAsm(written);
        eq(label + " ASM reads every method exactly once", back.methods.size(), r.maxs);
        eq(label + " ASM closes the class once", 1, r.classEnd);
        eq(label + " ASM closes every method once", back.methods.size(), r.methodEnds);
        if (mode == StubEmitter.FrameMode.ARENA)
            gt(label + " ASM decodes at least one frame", r.frames, 0);
        else
            eq(label + " ASM decodes no frames", 0, r.frames);
    }

    // ---- independent operand-stack simulation ---------------------------------------------

    /** Words an instruction pops and pushes. Built from JVMS 6.5 ranges rather than a per-opcode
     *  list, so a transcription slip shows up as a range disagreement instead of a plausible
     *  number. -1 means "depends on a constant-pool descriptor or an operand", resolved by
     *  pops/pushes below. */
    private static final int[] POP = new int[256], PUSH = new int[256];
    private static final boolean[] ENDS = new boolean[256], NO_FALLTHROUGH = new boolean[256];
    /** Conversion operands do not follow the regular four-type grouping the rest of the opcode
     *  space uses, so the fifteen conversion opcodes get an explicit pair of rows. Indexed by
     *  opcode minus 0x85. */
    private static final int[] CONV_SRC = {1, 1, 1, 2, 2, 2, 1, 1, 1, 2, 2, 2, 1, 1, 1};
    private static final int[] CONV_TGT = {2, 1, 2, 1, 1, 2, 1, 2, 2, 1, 2, 1, 1, 1, 1};

    static {
        Arrays.fill(POP, -1);
        Arrays.fill(PUSH, -1);
        set(0x00, 0, 0);                                     // nop
        set(0x01, 0, 1);                                     // aconst_null
        range(0x02, 0x08, 0, 1);                             // iconst_m1 .. iconst_5
        range(0x09, 0x0A, 0, 2);                             // lconst_*
        range(0x0B, 0x0D, 0, 1);                             // fconst_*
        range(0x0E, 0x0F, 0, 2);                             // dconst_*
        range(0x10, 0x13, 0, 1);                             // bipush sipush ldc ldc_w
        set(0x14, 0, 2);                                     // ldc2_w
        range(0x15, 0x19, 0, -1);                            // typed load, slot byte
        range(0x1A, 0x2D, 0, -1);                            // typed load_N
        range(0x2E, 0x35, 2, -1);                            // typed array load
        range(0x36, 0x3A, -1, 0);                            // typed store, slot byte
        range(0x3B, 0x4E, -1, 0);                            // typed store_N
        range(0x4F, 0x56, -1, 0);                            // typed array store
        set(0x57, 1, 0); set(0x58, 2, 0);                    // pop pop2
        set(0x59, 1, 2);                                     // dup
        set(0x5A, 2, 3); set(0x5B, 3, 4);                    // dup_x1 dup_x2 (category-1 form)
        set(0x5C, 2, 4); set(0x5D, 3, 5); set(0x5E, 4, 6);   // dup2 dup2_x1 dup2_x2
        set(0x5F, 2, 2);                                     // swap
        range(0x60, 0x73, -1, -1);                           // add sub mul div rem, four types
        range(0x74, 0x77, -1, -1);                           // neg, four types
        range(0x78, 0x7D, -1, -1);                           // shl shr ushr, int and long
        range(0x7E, 0x83, -1, -1);                           // and or xor, int and long
        set(0x84, 0, 0);                                     // iinc
        range(0x85, 0x93, -1, -1);                           // conversions
        range(0x94, 0x98, -1, -1);                           // lcmp fcmpl fcmpg dcmpl dcmpg
        range(0x99, 0x9E, 1, 0);                             // if<cond>
        range(0x9F, 0xA6, 2, 0);                             // if_icmp<cond> if_acmp<cond>
        set(0xA7, 0, 0);                                     // goto
        range(0xAC, 0xB1, -1, 0);                            // typed return, void return
        range(0xB2, 0xB5, -1, -1);                           // get/put static/field
        range(0xB6, 0xB9, -1, -1);                           // the four invokes
        set(0xBB, 0, 1);                                     // new
        set(0xBC, 1, 1);                                     // newarray
        set(0xBD, 1, 1);                                     // anewarray
        set(0xBE, 1, 1);                                     // arraylength
        set(0xBF, 1, 0);                                     // athrow
        set(0xC0, 1, 1);                                     // checkcast
        set(0xC1, 1, 1);                                     // instanceof
        set(0xC5, -1, 1);                                    // multianewarray
        range(0xC6, 0xC7, 1, 0);                             // ifnull ifnonnull
        set(0xC8, 0, 0);                                     // goto_w

        for (int op = 0xAC; op <= 0xB1; op++) ENDS[op] = true;
        ENDS[0xBF] = true;
        NO_FALLTHROUGH[0xA7] = true;
        NO_FALLTHROUGH[0xC8] = true;
    }

    private static void set(int op, int pop, int push) { POP[op] = pop; PUSH[op] = push; }
    private static void range(int from, int to, int pop, int push) {
        for (int i = from; i <= to; i++) set(i, pop, push);
    }

    /** Fixed-point walk of the operand stack. Returns the greatest depth any point in the method
     *  reaches, which is what JVMS 4.9.1 requires maxStack to be at least. The handler entry starts
     *  at depth 1 because the JVM pushes the thrown reference there. */
    private static int simulateMaxStack(int codeLength, List<CodeRemapper.Insn> insns, ClassFile cf,
                                        List<ClassFile.ExcEntry> handlers) {
        Map<Integer, CodeRemapper.Insn> at = new HashMap<>();
        for (CodeRemapper.Insn in : insns) at.put(in.pc, in);

        int[] depth = new int[codeLength];
        Arrays.fill(depth, -1);
        ArrayDeque<Integer> work = new ArrayDeque<>();
        depth[0] = 0;
        work.add(0);
        for (ClassFile.ExcEntry h : handlers)
            if (depth[h.handlerPc] < 1) { depth[h.handlerPc] = 1; work.add(h.handlerPc); }

        int max = 0;
        while (!work.isEmpty()) {
            int pc = work.poll();
            int d = depth[pc];
            CodeRemapper.Insn in = at.get(pc);
            if (in == null)
                throw new AssertionError("control flow reached pc " + pc
                        + ", which is not the start of a decoded instruction");
            int pop = pops(in, cf), push = pushes(in, cf);
            if (pop > d)
                throw new AssertionError("operand stack underflow at pc " + pc + " ("
                        + CodeRemapper.name(in.opcode) + "): depth " + d + ", pops " + pop);
            max = Math.max(max, Math.max(d, d - pop + push));
            int next = d - pop + push;
            if (!ENDS[in.opcode] && !NO_FALLTHROUGH[in.opcode])
                push(depth, work, pc + in.length(), next);
            if (in.isBranch()) push(depth, work, in.branchTarget(), next);
        }
        return max;
    }

    private static void push(int[] depth, ArrayDeque<Integer> work, int pc, int d) {
        if (pc >= depth.length) return;
        if (depth[pc] < d) { depth[pc] = d; work.add(pc); }
    }

    private static int pops(CodeRemapper.Insn in, ClassFile cf) {
        int op = in.opcode;
        if (POP[op] >= 0) return POP[op];
        if (op >= 0x15 && op <= 0x19) return 0;
        if (op >= 0x1A && op <= 0x2D) return 0;
        if (op >= 0x36 && op <= 0x3A) return typeWidth(op - 0x36);
        if (op >= 0x3B && op <= 0x4E) return typeWidth((op - 0x3B) / 4);
        if (op >= 0x4F && op <= 0x56) return 2 + storeValueWidth(op);
        if (op >= 0x60 && op <= 0x73) return ((op - 0x60) % 4 == 1 || (op - 0x60) % 4 == 3) ? 4 : 2;
        if (op >= 0x74 && op <= 0x77) return (op == 0x75 || op == 0x77) ? 2 : 1;
        if (op >= 0x78 && op <= 0x7D) return (op % 2 == 1) ? 3 : 2;
        if (op >= 0x7E && op <= 0x83) return (op % 2 == 1) ? 4 : 2;
        if (op >= 0x85 && op <= 0x93) return sourceWidth(op);
        if (op >= 0x94 && op <= 0x98) return (op == 0x95 || op == 0x96) ? 2 : 4;
        if (op >= 0xAC && op <= 0xB1) return (op == 0xAD || op == 0xAF) ? 2 : (op == 0xB1 ? 0 : 1);
        if (op == 0xB2) return 0;
        if (op == 0xB3) return width(descOf(cf, in.o1));
        if (op == 0xB4) return 1;
        if (op == 0xB5) return 1 + width(descOf(cf, in.o1));
        if (op == 0xB6 || op == 0xB7 || op == 0xB9) return argsWidth(argsOf(cf, in.o1)) + 1;
        if (op == 0xB8) return argsWidth(argsOf(cf, in.o1));
        if (op == 0xC5) return in.o2;
        throw new AssertionError("no pop rule for opcode 0x" + Integer.toHexString(op)
                + " (" + CodeRemapper.name(op) + ")");
    }

    private static int pushes(CodeRemapper.Insn in, ClassFile cf) {
        int op = in.opcode;
        if (PUSH[op] >= 0 && POP[op] >= 0) return PUSH[op];
        if (op >= 0x15 && op <= 0x19) return typeWidth(op - 0x15);
        if (op >= 0x1A && op <= 0x2D) return typeWidth((op - 0x1A) / 4);
        if (op >= 0x2E && op <= 0x35) return arrayElementWidth(op);
        if (op >= 0x60 && op <= 0x73) return ((op - 0x60) % 4 == 1 || (op - 0x60) % 4 == 3) ? 2 : 1;
        if (op >= 0x74 && op <= 0x77) return (op == 0x75 || op == 0x77) ? 2 : 1;
        if (op >= 0x78 && op <= 0x7D) return (op % 2 == 1) ? 2 : 1;
        if (op >= 0x7E && op <= 0x83) return (op % 2 == 1) ? 2 : 1;
        if (op >= 0x85 && op <= 0x93) return targetWidth(op);
        if (op >= 0x94 && op <= 0x98) return 1;
        if (op >= 0xB2 && op <= 0xB5) return width(descOf(cf, in.o1)) * (op == 0xB2 || op == 0xB4 ? 1 : 0);
        if (op >= 0xB6 && op <= 0xB9) return width(retOf(cf, in.o1));
        if (PUSH[op] >= 0) return PUSH[op];
        throw new AssertionError("no push rule for opcode 0x" + Integer.toHexString(op)
                + " (" + CodeRemapper.name(op) + ")");
    }

    /** 0=i 1=l 2=f 3=d 4=a, the ordering JVMS uses for the typed load/store and array blocks. */
    private static int typeWidth(int typeIndex) { return (typeIndex == 1 || typeIndex == 3) ? 2 : 1; }
    private static int arrayElementWidth(int op) { return (op == 0x2F || op == 0x31) ? 2 : 1; }
    private static int storeValueWidth(int op) { return (op == 0x50 || op == 0x52) ? 2 : 1; }
    private static int sourceWidth(int op) {
        if (op < 0x85 || op > 0x93) throw new AssertionError("not a conversion opcode: " + op);
        return CONV_SRC[op - 0x85];
    }

    private static int targetWidth(int op) {
        if (op < 0x85 || op > 0x93) throw new AssertionError("not a conversion opcode: " + op);
        return CONV_TGT[op - 0x85];
    }

    // ---- descriptor helpers, deliberately independent of nativetool.serialize.Descriptor ----

    private static List<Integer> paramKinds(String desc) {
        List<Integer> out = new ArrayList<>();
        int end = desc.indexOf(')');
        for (int i = 1; i < end; ) {
            char c = desc.charAt(i);
            if (c == 'L') { out.add(9); i = desc.indexOf(';', i) + 1; }
            else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') j++;
                j = desc.charAt(j) == 'L' ? desc.indexOf(';', j) + 1 : j + 1;
                out.add(9);
                i = j;
            } else { out.add(kind(c)); i++; }
        }
        return out;
    }

    private static int kind(char c) {
        switch (c) {
            case 'Z': return 1; case 'B': return 2; case 'C': return 3; case 'S': return 4;
            case 'I': return 5; case 'J': return 6; case 'F': return 7; case 'D': return 8;
            default: throw new AssertionError("not a primitive descriptor char: " + c);
        }
    }

    private static int width(int kind) { return (kind == 6 || kind == 8) ? 2 : 1; }

    /** Operand-stack words a full descriptor's return type occupies; 0 for void. */
    private static int width(String desc) {
        if (desc.isEmpty() || desc.charAt(0) == 'V') return 0;
        char c = desc.charAt(0);
        if (c == 'J' || c == 'D') return 2;
        return 1;
    }

    /** Operand-stack words an argument list occupies. Not the same question as {@link #width(String)}:
     *  an argument list is a sequence and has to be summed, so reading only its first character
     *  undercounts every call site with more than one parameter and the error accumulates into every
     *  later depth. */
    private static int argsWidth(String args) {
        int total = 0;
        for (int i = 0; i < args.length(); ) {
            char c = args.charAt(i);
            if (c == 'L') { total++; i = args.indexOf(';', i) + 1; }
            else if (c == '[') {
                int j = i;
                while (args.charAt(j) == '[') j++;
                i = args.charAt(j) == 'L' ? args.indexOf(';', j) + 1 : j + 1;
                total++;
            } else { total += width(kind(c)); i++; }
        }
        return total;
    }

    private static String argsOf(ClassFile cf, int memberRef) {
        String d = descOf(cf, memberRef);
        return d.substring(1, d.indexOf(')'));
    }

    private static String retOf(ClassFile cf, int memberRef) {
        String d = descOf(cf, memberRef);
        return d.substring(d.indexOf(')') + 1);
    }

    private static String descOf(ClassFile cf, int memberRef) {
        Cp e = cf.cp.get(memberRef);
        Cp nat = cf.cp.get(e.i2);
        return cf.cp.get(nat.i2).utf8Text();
    }

    // ---- constant pool, instruction and attribute inspection -------------------------------

    private static void cpIntegrity(String label, ClassFile.CodeAttr code, ClassFile cf,
                                    List<CodeRemapper.Insn> insns) {
        for (CodeRemapper.Insn in : insns) {
            if (!in.isCp()) continue;
            isTrue(label + " cp index " + in.o1 + " at pc " + in.pc + " is inside the target pool",
                    in.o1 > 0 && in.o1 < cf.cp.size());
            isTrue(label + " cp index " + in.o1 + " at pc " + in.pc + " is not a long/double gap slot",
                    cf.cp.get(in.o1) != null);
            // A 1-byte ldc operand that the remap could not have represented would already have
            // thrown inside CodeRemapper; asserting the bound here pins that it did not widen.
            if (in.opcode == 0x12)
                lt(label + " ldc at pc " + in.pc + " still fits its 1-byte operand", in.o1, 256);
        }
        for (ClassFile.ExcEntry h : code.exceptions) {
            if (h.catchType == 0) continue;
            isTrue(label + " catch type index " + h.catchType + " is inside the target pool",
                    h.catchType > 0 && h.catchType < cf.cp.size());
            isTrue(label + " catch type index " + h.catchType + " is not a gap slot",
                    cf.cp.get(h.catchType) != null);
            eq(label + " catch type index " + h.catchType + " is a Class constant",
                    Cp.CLASS, cf.cp.get(h.catchType).tag);
        }
    }

    private static ClassFile.Attr attrOf(ClassFile.CodeAttr code, String name) {
        for (ClassFile.Attr a : code.attributes) if (name.equals(a.name)) return a;
        return null;
    }

    private static String classNameOf(ClassFile cf, int classIndex) {
        Cp e = cf.cp.get(classIndex);
        return e.tag == Cp.CLASS ? cf.cp.get(e.i1).utf8Text() : "<not a Class constant, tag " + e.tag + ">";
    }

    private static boolean isRelease(ClassFile cf, CodeRemapper.Insn in, Renamer ren) {
        if (in.opcode != 0xB8) return false;
        Cp e = cf.cp.get(in.o1);
        if (e.tag != Cp.METHODREF) return false;
        Cp nat = cf.cp.get(e.i2);
        String owner = cf.cp.get(cf.cp.get(e.i1).i1).utf8Text();
        return owner.equals(ren.name(VmRewriter.RUNTIME_PREFIX + "Frames"))
                && cf.cp.get(nat.i1).utf8Text().equals("release");
    }

    private static int pcOfFrameStore(List<CodeRemapper.Insn> insns, int frameSlot) {
        for (CodeRemapper.Insn in : insns) {
            if (in.opcode == 0x3A && in.o1 == frameSlot) return in.pc;               // astore
            if (in.opcode >= 0x4B && in.opcode <= 0x4E && in.opcode - 0x4B == frameSlot)
                return in.pc;                                                        // astore_N
        }
        throw new AssertionError("no astore of the frame local " + frameSlot + " in the stub");
    }

    /** True if some store writes the whole result local: the wide kinds need the matching lstore or
     *  dstore, since storing one word of a two-word local leaves the second half stale. */
    private static boolean storesToSlot(List<CodeRemapper.Insn> insns, int slot, int resultWidth) {
        for (CodeRemapper.Insn in : insns) {
            int op = in.opcode, stored = -1, w = 0;
            if (op >= 0x36 && op <= 0x3A) { stored = in.o1; w = typeWidth(op - 0x36); }
            // The compact form encodes the type in the upper pair of bits and the slot in the lower
            // pair, so the slot is the remainder, not the whole distance from istore_0.
            else if (op >= 0x3B && op <= 0x4E) { stored = (op - 0x3B) % 4; w = typeWidth((op - 0x3B) / 4); }
            if (stored == slot && w == resultWidth) return true;
        }
        return false;
    }

    /** The first instruction that ends control flow at or after the handler must be athrow, so the
     *  handler rethrows rather than swallowing or falling into the normal exit. Scanning for any
     *  athrow further along would also match the one in a later block and prove nothing. */
    private static boolean handlerRethrows(List<CodeRemapper.Insn> insns, int handlerPc) {
        for (CodeRemapper.Insn in : insns)
            if (in.pc >= handlerPc && ENDS[in.opcode]) return in.opcode == 0xBF;
        return false;
    }

    /** Serializes each non-stub method's Code bytes, handler names, nested attributes and non-Code
     *  member attributes into one blob, so "survives byte for byte" is a single comparison. Catch
     *  types are recorded by name rather than by index: the stub seeds the pool, and an index would
     *  compare equal only by construction rather than by meaning. */
    private static List<byte[]> snapshotBystanders(ClassFile cf) {
        List<byte[]> out = new ArrayList<>();
        for (ClassFile.Member m : cf.methods) {
            if (m.code == null || m.name(cf).equals("stub")) continue;
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            b.write(m.access >> 8); b.write(m.access);
            b.write(m.code.maxStack >> 8); b.write(m.code.maxStack);
            b.write(m.code.maxLocals >> 8); b.write(m.code.maxLocals);
            b.write(m.code.code.length >> 8); b.write(m.code.code.length);
            b.write(m.code.code, 0, m.code.code.length);
            for (ClassFile.ExcEntry e : m.code.exceptions) {
                b.write(e.startPc >> 8); b.write(e.startPc);
                b.write(e.endPc >> 8); b.write(e.endPc);
                b.write(e.handlerPc >> 8); b.write(e.handlerPc);
                write(b, e.catchType == 0 ? "any" : classNameOf(cf, e.catchType));
            }
            for (ClassFile.Attr a : m.code.attributes) writeAttr(b, a);
            for (ClassFile.Attr a : m.attributes) if (!"Code".equals(a.name)) writeAttr(b, a);
            out.add(b.toByteArray());
        }
        return out;
    }

    private static void writeAttr(java.io.ByteArrayOutputStream b, ClassFile.Attr a) {
        write(b, a.name);
        b.write(a.data.length >> 8); b.write(a.data.length);
        b.write(a.data, 0, a.data.length);
    }

    private static void write(java.io.ByteArrayOutputStream b, String s) {
        byte[] n = s.getBytes(StandardCharsets.UTF_8);
        b.write(n.length >> 8); b.write(n.length);
        b.write(n, 0, n.length);
    }

    private static void ensureCodeAttr(ClassFile cf, ClassFile.Member m) {
        for (ClassFile.Attr a : m.attributes) if ("Code".equals(a.name)) return;
        m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
    }

    // ---- ASM readability -------------------------------------------------------------------

    private static final class AsmRead { int frames, maxs, methodEnds, classEnd; }

    private static AsmRead readWithAsm(byte[] cls) {
        AsmRead r = new AsmRead();
        new org.objectweb.asm.ClassReader(cls).accept(new org.objectweb.asm.ClassVisitor(
                org.objectweb.asm.Opcodes.ASM9) {
            @Override
            public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String desc,
                                                              String sig, String[] ex) {
                return new org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9) {
                    @Override public void visitFrame(int type, int nLocal, Object[] local,
                                                     int nStack, Object[] stack) { r.frames++; }
                    @Override public void visitMaxs(int maxStack, int maxLocals) { r.maxs++; }
                    @Override public void visitEnd() { r.methodEnds++; }
                };
            }
            @Override public void visitEnd() { r.classEnd++; }
        }, 0);
        return r;
    }

    // ---- option vocabulary and refusal paths -----------------------------------------------

    private static void fromOptionVocabulary() {
        eq("fromOption(fresh)", StubEmitter.FrameMode.FRESH, StubEmitter.FrameMode.fromOption("fresh"));
        eq("fromOption(arena)", StubEmitter.FrameMode.ARENA, StubEmitter.FrameMode.fromOption("arena"));
        for (String bad : new String[]{"", "FRESH", "Arena", "reuse", "none"}) {
            String msg = null;
            try { StubEmitter.FrameMode.fromOption(bad); }
            catch (IllegalArgumentException e) { msg = e.getMessage(); }
            isTrue("fromOption(" + bad + ") is refused", msg != null);
            contains("fromOption(" + bad + ") names the accepted values", msg, "fresh or arena");
        }
    }

    /** A lifted method that is not the member being replaced would silently emit a stub with the
     *  wrong slots, so both mismatches the emitter guards are exercised. */
    private static void mismatchedLiftIsRefused() {
        Case c = new Case("mismatch", "(IJ)J", true, null);

        Target byName = new Target(c);
        byName.vm.name = "other";
        contains("a lifted method with the wrong name is refused",
                refuse(() -> StubEmitter.emit(byName.cf, byName.stub, byName.vm,
                        new Renamer(new Random(1L)), POOL, null, StubEmitter.FrameMode.FRESH)),
                "was passed with a lifted method for");

        Target byDesc = new Target(c);
        byDesc.vm.desc = "([B)[B";
        contains("a lifted method with the wrong descriptor is refused",
                refuse(() -> StubEmitter.emit(byDesc.cf, byDesc.stub, byDesc.vm,
                        new Renamer(new Random(1L)), POOL, null, StubEmitter.FrameMode.FRESH)),
                "was passed with a lifted method for");

        Target byStatic = new Target(c);
        byStatic.vm.isStatic = false;
        contains("a lifted method that disagrees about static-ness is refused",
                refuse(() -> StubEmitter.emit(byStatic.cf, byStatic.stub, byStatic.vm,
                        new Renamer(new Random(1L)), POOL, null, StubEmitter.FrameMode.FRESH)),
                "disagrees about static-ness");
    }

    /** A class whose pool carries an invokedynamic site. JVMS 4.7.23 makes BootstrapMethods
     *  mandatory in exactly that case and ASM's ClassReader enforces it, so the donor seed has to
     *  carry the attribute or emit fails on a class that has nothing wrong with it. This one is a
     *  caught regression rather than a precaution: report.Subject in the contract corpus converts
     *  one method and is refused on three others, one of them INVOKEDYNAMIC, and gradle's
     *  verifyReportContracts failed on it while the synthetic corpus above stayed green because
     *  none of its targets had a bootstrap method. */
    private static void bootstrapMethodsMustSurviveSeeding() {
        Case c = CASES[0];
        for (StubEmitter.FrameMode mode : StubEmitter.FrameMode.values()) {
            String label = "bootstrap-methods/" + mode;
            Target t = new Target(c, true);
            byte[] before = attrData(t.cf, "BootstrapMethods");
            isTrue(label + " target really does carry BootstrapMethods", before != null);

            StubEmitter.Result res = StubEmitter.emit(t.cf, t.stub, t.vm,
                    new Renamer(new Random(SEED)), POOL, c.bridge, mode);
            eq(label + " hierarchy queries", 0, res.hierarchyQueries);
            isTrue(label + " leaves BootstrapMethods byte-identical on the target",
                    Arrays.equals(before, attrData(t.cf, "BootstrapMethods")));

            t.stub.code = res.code;
            byte[] written = ClassWriter.write(t.cf);
            // Reading the product back with ASM is the assertion that matters. The pool still
            // carries the invokedynamic entry, so a class that lost BootstrapMethods on the way
            // through cannot be constructed as a ClassReader at all, let alone visited.
            eq(label + " ASM reads every method of the written class",
                    t.cf.methods.size(), readWithAsm(written).maxs);
            ClassFile back = ClassReader.parse(written);
            isTrue(label + " BootstrapMethods survives the round trip",
                    Arrays.equals(before, attrData(back, "BootstrapMethods")));
        }
    }

    private static byte[] attrData(ClassFile cf, String name) {
        for (ClassFile.Attr a : cf.attributes) if (name.equals(a.name)) return a.data;
        return null;
    }

    private interface Throwing { void run(); }

    private static String refuse(Throwing r) {
        try { r.run(); } catch (IllegalStateException e) { return e.getMessage(); }
        throw new AssertionError("expected an IllegalStateException and none was thrown");
    }

    /** The corpus is a floor. Dropping a shape to make a failure go away has to fail here instead,
     *  naming the dimension that went missing. */
    private static void coverageFloor(List<Case> cases) {
        Map<String, Integer> returns = new LinkedHashMap<>();
        int statics = 0, instances = 0, refParams = 0, cat2Params = 0, arrayReturns = 0, bridges = 0;
        for (Case c : cases) {
            returns.merge(String.valueOf(c.ret()), 1, Integer::sum);
            if (c.isStatic) statics++; else instances++;
            if (c.bridge != null) bridges++;
            if (c.ret() == '[') arrayReturns++;
            for (int k : paramKinds(c.desc)) {
                if (k == 9) refParams++;
                if (k == 6 || k == 8) cat2Params++;
            }
        }
        for (String want : new String[]{"V", "I", "J", "F", "D", "L", "["})
            isTrue("the corpus covers return kind " + want, returns.containsKey(want));
        gt("the corpus covers static members", statics, 0);
        gt("the corpus covers instance members", instances, 0);
        gt("the corpus covers reference parameters", refParams, 0);
        gt("the corpus covers category-2 parameters", cat2Params, 0);
        gt("the corpus covers array returns", arrayReturns, 0);
        gt("the corpus covers a synthetic lookup bridge", bridges, 0);
        isTrue("the corpus also covers the plain MethodHandles.lookup path", bridges < cases.size());
    }

    // ---- assertions ------------------------------------------------------------------------

    private static void eq(String what, Object want, Object got) {
        checks++;
        if (want == null ? got != null : !want.equals(got))
            throw new AssertionError(what + ": expected " + want + ", got " + got);
    }

    private static void gt(String what, int got, int floor) {
        checks++;
        if (got <= floor) throw new AssertionError(what + ": expected above " + floor + ", got " + got);
    }

    private static void lt(String what, int got, int ceiling) {
        checks++;
        if (got >= ceiling)
            throw new AssertionError(what + ": expected below " + ceiling + ", got " + got);
    }

    private static void isTrue(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what + ": expected true");
    }

    private static void contains(String what, String hay, String needle) {
        checks++;
        if (hay == null || !hay.contains(needle))
            throw new AssertionError(what + ": expected to find " + needle + " in:\n" + hay);
    }

    private static int u2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }

    private StubEmitterCheck() {}

    // ---- synthetic target -------------------------------------------------------------------

    /** A minimal but real class: the member being stubbed, plus a bystander method whose Code
     *  carries a valid LineNumberTable and an attribute no reader knows, and whose member list
     *  carries a non-Code attribute. The bystander is what proves the round trip stays faithful to
     *  everything the stub did not touch. */
    private static final class Target {
        final ClassFile cf;
        final ClassFile.Member stub;
        final VmMethod vm;

        Target(Case c) { this(c, false); }

        Target(Case c, boolean withBootstrapMethods) {
            ClassFile f = new ClassFile();
            f.major = 52;
            f.minor = 0;
            f.access = 0x0021;                       // ACC_PUBLIC | ACC_SUPER
            f.thisClass = f.addClassRef(f.addUtf8("diff/Subject"));
            f.superClass = f.addClassRef(f.addUtf8("java/lang/Object"));

            ClassFile.Member stub = new ClassFile.Member();
            stub.access = ClassFile.ACC_PUBLIC | (c.isStatic ? ClassFile.ACC_STATIC : 0);
            stub.nameIdx = f.addUtf8("stub");
            stub.descIdx = f.addUtf8(c.desc);
            stub.code = placeholderBody();
            stub.attributes.add(new ClassFile.Attr(f.addUtf8("Code"), new byte[0], "Code"));
            f.methods.add(stub);

            ClassFile.Member bystander = new ClassFile.Member();
            bystander.access = ClassFile.ACC_STATIC | ClassFile.ACC_PRIVATE;
            bystander.nameIdx = f.addUtf8("bystander");
            bystander.descIdx = f.addUtf8("()I");
            bystander.code = new ClassFile.CodeAttr();
            bystander.code.maxStack = 2;
            bystander.code.maxLocals = 1;
            // iconst_1; ireturn — a body ASM can decode, so its survival is a real comparison
            bystander.code.code = new byte[]{0x04, (byte) 0xAC};
            ClassFile.ExcEntry guard = new ClassFile.ExcEntry();
            guard.startPc = 0; guard.endPc = 1; guard.handlerPc = 1;
            guard.catchType = f.addClassRef(f.addUtf8("java/lang/RuntimeException"));
            bystander.code.exceptions.add(guard);
            bystander.code.attributes.add(new ClassFile.Attr(f.addUtf8("LineNumberTable"),
                    new byte[]{0, 1, 0, 0, 0, 42}, "LineNumberTable"));     // one entry, line 42
            bystander.code.attributes.add(new ClassFile.Attr(f.addUtf8("LiraOpaque"),
                    new byte[]{(byte) 0xDE, (byte) 0xAD, 0x00, (byte) 0xBE, (byte) 0xEF},
                    "LiraOpaque"));
            bystander.attributes.add(new ClassFile.Attr(f.addUtf8("Code"), new byte[0], "Code"));
            bystander.attributes.add(new ClassFile.Attr(f.addUtf8("Deprecated"), new byte[0],
                    "Deprecated"));
            f.methods.add(bystander);

            if (withBootstrapMethods) addLambdaShape(f);

            this.cf = ClassReader.parse(ClassWriter.write(f));
            this.stub = this.cf.findMethod("stub", c.desc);
            if (this.stub == null) throw new AssertionError("synthetic target lost its stub member");
            this.vm = liftOf(c);
        }

        /** A body the emitter replaces. Non-empty so the placeholder is visibly replaced rather
         *  than compared against itself. */
        private static ClassFile.CodeAttr placeholderBody() {
            ClassFile.CodeAttr a = new ClassFile.CodeAttr();
            a.maxStack = 1;
            a.maxLocals = 1;
            a.code = new byte[]{0x01, (byte) 0xB0};      // aconst_null; areturn
            return a;
        }

        /** An invokedynamic site in the pool plus the BootstrapMethods attribute JVMS 4.7.23
         *  requires alongside it. A real payload class mixes methods that convert with methods
         *  refused as INVOKEDYNAMIC, so the class being stubbed routinely carries both even though
         *  the stub itself contains neither. The attribute is class-level, which is precisely where
         *  a donor seed that copies the pool and nothing else drops it, and ASM's ClassReader
         *  refuses to read a pool with an invokedynamic entry and no BootstrapMethods. Nothing here
         *  has to be reachable from a body: ASM scans the pool in its constructor, before any code.
         *  The three bootstrap arguments are the ones LambdaMetafactory.metafactory takes, so the
         *  entry is walked rather than merely stepped over. */
        private static void addLambdaShape(ClassFile f) {
            int metafactoryRef = f.addMemberRef(Cp.METHODREF,
                    f.addClassRef(f.addUtf8("java/lang/invoke/LambdaMetafactory")),
                    f.addUtf8("metafactory"),
                    f.addUtf8("(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;"
                            + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;"
                            + "Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)"
                            + "Ljava/lang/invoke/CallSite;"));
            int implRef = f.addMemberRef(Cp.METHODREF, f.addClassRef(f.addUtf8("diff/Subject")),
                    f.addUtf8("lambda$supplier$0"), f.addUtf8("()I"));

            int metafactoryHandle = addHandle(f, metafactoryRef);
            int implHandle = addHandle(f, implRef);
            int samType = addMethodType(f, "()Ljava/util/function/IntSupplier;");
            int instantiatedType = addMethodType(f, "()I");
            f.cp.add(Cp.ref(Cp.INVOKEDYNAMIC, 0, f.addNameAndType(f.addUtf8("get"),
                    f.addUtf8("()Ljava/util/function/IntSupplier;"))));

            // num_bootstrap_methods, then one entry: bootstrap_method_ref, num_bootstrap_arguments,
            // and the three arguments in metafactory's own order.
            byte[] bootstrap = new byte[12];
            bootstrap[1] = 1;
            putU2(bootstrap, 2, metafactoryHandle);
            putU2(bootstrap, 4, 3);
            putU2(bootstrap, 6, samType);
            putU2(bootstrap, 8, implHandle);
            putU2(bootstrap, 10, instantiatedType);
            f.attributes.add(new ClassFile.Attr(f.addUtf8("BootstrapMethods"), bootstrap,
                    "BootstrapMethods"));
        }

        /** Appended straight to the pool rather than through a deduplicating helper, because the
         *  point is the index the entry lands on, not whether an equal one already exists. */
        private static int addHandle(ClassFile f, int refIndex) {
            int at = f.cp.size();
            f.cp.add(Cp.ref(Cp.METHODHANDLE, 6, refIndex));      // REF_invokeStatic
            return at;
        }

        private static int addMethodType(ClassFile f, String desc) {
            int descIndex = f.addUtf8(desc);                     // resolved first: it may append
            int at = f.cp.size();
            f.cp.add(Cp.ref(Cp.METHODTYPE, descIndex, 0));
            return at;
        }

        private static void putU2(byte[] d, int p, int v) {
            d[p] = (byte) (v >> 8); d[p + 1] = (byte) v;
        }

        private static VmMethod liftOf(Case c) {
            VmMethod vm = new VmMethod();
            vm.owner = "diff/Subject";
            vm.name = "stub";
            vm.desc = c.desc;
            vm.isStatic = c.isStatic;
            vm.program = new int[]{0};
            vm.opcodeWords = new int[]{0};
            vm.handlers = new int[0];
            vm.pcMap = new int[]{0};
            vm.key = 12345;
            vm.codeId = 7;
            vm.excReg = 0;
            List<int[]> map = new ArrayList<>();
            int slot = c.isStatic ? 0 : 1;
            int reg = 0;
            for (int k : paramKinds(c.desc)) {
                map.add(new int[]{slot, k, reg++});
                slot += width(k);
            }
            vm.paramMap = map.toArray(new int[0][]);
            vm.wCount = 40;
            vm.rCount = 9;
            return vm;
        }
    }
}
