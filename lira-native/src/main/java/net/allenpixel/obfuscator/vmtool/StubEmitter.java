package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.serialize.Descriptor;
import net.allenpixel.obfuscator.vmrt.Frames;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Builds the virtualization stub as an ASM tree and lifts the resulting Code attribute into the
 *  target class model. ADR-006.
 *
 *  The stub is emitted into a throwaway donor class whose constant pool is a verbatim copy of the
 *  target's, and the donor ClassWriter is seeded from that class file. ASM's symbol table preserves
 *  copied indices, so once every constant the stub needs has been pre-seeded into the target pool,
 *  the donor index of a constant IS its target index. That is what makes CodeRemapper a
 *  length-preserving rewrite: it never has to widen a 1-byte ldc to ldc_w, which would shift every
 *  branch offset, every exception-table PC and every StackMapTable offset in the attribute. The
 *  emitter asserts the donor pool grew by zero entries, so an unseeded constant is a conversion
 *  failure naming the count, not a silently misaligned Code attribute.
 *
 *  Two shapes, selected by frame mode. FRESH allocates a Frame per invocation and has no handler,
 *  which is the semantics P1 was verified against. ARENA leases a Frame from the thread-local arena
 *  and releases it on every exit path through a catch-all handler; it is the shape ADR-005 needs and
 *  the reason a real StackMapTable now has to exist. */
public final class StubEmitter implements Opcodes {

    /** Public because it is a parameter of VmRewriter's public constructor, so the CLI in another
     *  package has to be able to name it. */
    public enum FrameMode {
        FRESH, ARENA;

        /** The accepted vocabulary for {@code --vm-frame-mode}. Kept here rather than in Main so the
         *  option's value set lives next to the stub shape it selects. */
        public static FrameMode fromOption(String v) {
            if ("fresh".equals(v)) return FRESH;
            if ("arena".equals(v)) return ARENA;
            throw new IllegalArgumentException("--vm-frame-mode must be fresh or arena, got: " + v);
        }
    }

    static final class Result {
        final ClassFile.CodeAttr code;
        final int frameSlot, resultSlot, throwSlot, resultWidth;
        final int hierarchyQueries;
        final int seededConstants;
        final FrameMode mode;

        Result(ClassFile.CodeAttr code, int frameSlot, int resultSlot, int throwSlot, int resultWidth,
               int hierarchyQueries, int seededConstants, FrameMode mode) {
            this.code = code;
            this.frameSlot = frameSlot;
            this.resultSlot = resultSlot;
            this.throwSlot = throwSlot;
            this.resultWidth = resultWidth;
            this.hierarchyQueries = hierarchyQueries;
            this.seededConstants = seededConstants;
            this.mode = mode;
        }
    }

    private StubEmitter() {}

    static Result emit(ClassFile cf, ClassFile.Member m, VmMethod vm, Renamer ren,
                       String poolName, String lookupBridge, FrameMode mode) {
        String name = m.name(cf), desc = m.desc(cf);
        if (!name.equals(vm.name) || !desc.equals(vm.desc))
            throw new IllegalStateException("member " + cf.className() + "#" + name + desc
                    + " was passed with a lifted method for " + vm.name + vm.desc);
        boolean isStatic = (m.access & ACC_STATIC) != 0;
        if (isStatic != vm.isStatic)
            throw new IllegalStateException("stub for " + cf.className() + "#" + vm.name
                    + " disagrees about static-ness: the member access flag says " + isStatic
                    + ", the lifted method says " + vm.isStatic
                    + ". ASM derives the argument size from these, so a mismatch misaligns every slot.");

        String frame = ren.name(VmRewriter.RUNTIME_PREFIX + "Frame");
        String frames = ren.name(VmRewriter.RUNTIME_PREFIX + "Frames");
        String vmt = ren.name(VmRewriter.RUNTIME_PREFIX + "VM");
        String pool = ren.name(VmRewriter.RUNTIME_PREFIX + "Pool");
        String lookupOwner = lookupBridge == null ? "java/lang/invoke/MethodHandles" : cf.className();
        String lookupName = lookupBridge == null ? "lookup" : lookupBridge;
        String lookupDesc = "()Ljava/lang/invoke/MethodHandles$Lookup;";
        String runDesc = "(IL" + frame + ";L" + pool + ";Ljava/lang/invoke/MethodHandles$Lookup;)V";

        int[] pk = Descriptor.paramKinds(desc);
        int paramSlots = 0;
        for (int k : pk) paramSlots += Descriptor.widthOf(k);
        int frameSlot = paramSlots + (isStatic ? 0 : 1);

        char ret = desc.charAt(desc.indexOf(')') + 1);
        // ADR-006 §2.7: the result is transferred to a JVM local before the frame is released, so a
        // released frame is never read afterwards. Widths follow the descriptor.
        int resultWidth = ret == 'V' ? 0 : (ret == 'J' || ret == 'D') ? 2 : 1;
        int resultSlot = frameSlot + 1;
        int throwSlot = frameSlot + 1 + resultWidth;

        String castTarget = null;
        if (ret == 'L' || ret == '[') {
            castTarget = desc.substring(desc.indexOf(')') + 1);
            if (castTarget.startsWith("L") && castTarget.endsWith(";"))
                castTarget = castTarget.substring(1, castTarget.length() - 1);
        }

        Refs refs = new Refs(frame, frames, vmt, pool, poolName, lookupOwner, lookupName, lookupDesc,
                             runDesc, castTarget);
        int before = cf.cp.size();
        seed(cf, vm, mode, refs, ret);
        int seeded = cf.cp.size() - before;
        int seedCount = cf.cp.size();

        MethodNode mn = body(cf, m, vm, mode, refs, ret, frameSlot, resultSlot, throwSlot);
        Donor donor = writeDonor(cf, mn, seedCount);

        ClassFile donorCf = ClassReader.parse(donor.bytes);
        if (donor.cpCount != seedCount) {
            StringBuilder added = new StringBuilder();
            for (int i = seedCount; i < donor.cpCount; i++)
                added.append("\n    [").append(i).append("] ").append(CodeRemapper.describe(donorCf, i));
            throw new IllegalStateException("the donor constant pool grew from " + seedCount + " to "
                    + donor.cpCount + " while emitting the " + mode + " stub for " + cf.className() + "#"
                    + vm.name + ", so ASM appended " + (donor.cpCount - seedCount)
                    + " constant(s) this emitter did not pre-seed:" + added
                    + "\nRemapping them by content is legal but would reintroduce the ldc/ldc_w widening"
                    + " hazard, so seeding is fixed instead.");
        }
        if (donorCf.methods.size() != 1)
            throw new IllegalStateException("donor carries " + donorCf.methods.size() + " methods, expected 1");
        ClassFile.CodeAttr code = donorCf.methods.get(0).code;
        if (code == null)
            throw new IllegalStateException("donor method has no Code attribute");
        CodeRemapper.remap(cf, donorCf, seedCount, code);

        return new Result(code, frameSlot, resultSlot, throwSlot, resultWidth,
                          donor.hierarchy.queries(), seeded, mode);
    }

    /** Everything the stub names, resolved once so seeding and emission cannot drift apart. */
    private static final class Refs {
        final String frame, frames, vmt, pool, poolName;
        final String lookupOwner, lookupName, lookupDesc, runDesc, castTarget;

        Refs(String frame, String frames, String vmt, String pool, String poolName, String lookupOwner,
             String lookupName, String lookupDesc, String runDesc, String castTarget) {
            this.frame = frame; this.frames = frames; this.vmt = vmt; this.pool = pool;
            this.poolName = poolName; this.lookupOwner = lookupOwner; this.lookupName = lookupName;
            this.lookupDesc = lookupDesc; this.runDesc = runDesc; this.castTarget = castTarget;
        }
    }

    // ---- constant pre-seeding -------------------------------------------------------------

    private static void seed(ClassFile cf, VmMethod vm, FrameMode mode, Refs r, char ret) {
        cf.addUtf8("Code");                       // already present on any member with a body
        if (mode == FrameMode.ARENA) cf.addUtf8("StackMapTable");

        cls(cf, r.frame);
        cls(cf, r.vmt);
        cls(cf, r.pool);
        cls(cf, r.poolName);
        cls(cf, r.lookupOwner);
        cls(cf, "java/lang/invoke/MethodHandles$Lookup");
        member(cf, Cp.METHODREF, r.poolName, "install$", "()V");
        member(cf, Cp.FIELDREF, r.poolName, "INSTANCE", "L" + r.poolName + ";");
        member(cf, Cp.METHODREF, r.lookupOwner, r.lookupName, r.lookupDesc);
        member(cf, Cp.METHODREF, r.vmt, "run", r.runDesc);

        member(cf, Cp.FIELDREF, r.frame, "w", "[J");
        if (hasRefParam(vm)) member(cf, Cp.FIELDREF, r.frame, "r", "[Ljava/lang/Object;");
        if (ret != 'V') member(cf, Cp.FIELDREF, r.frame, ret == 'L' || ret == '[' ? "ret" : "retW",
                               ret == 'L' || ret == '[' ? "Ljava/lang/Object;" : "J");

        if (ret == 'F' || hasParamKind(vm, 7)) {
            cls(cf, "java/lang/Float");
            if (hasParamKind(vm, 7))
                member(cf, Cp.METHODREF, "java/lang/Float", "floatToRawIntBits", "(F)I");
            if (ret == 'F')
                member(cf, Cp.METHODREF, "java/lang/Float", "intBitsToFloat", "(I)F");
        }
        if (ret == 'D' || hasParamKind(vm, 8)) {
            cls(cf, "java/lang/Double");
            if (hasParamKind(vm, 8))
                member(cf, Cp.METHODREF, "java/lang/Double", "doubleToRawLongBits", "(D)J");
            if (ret == 'D')
                member(cf, Cp.METHODREF, "java/lang/Double", "longBitsToDouble", "(J)D");
        }
        if (r.castTarget != null) cls(cf, r.castTarget);
        // The ARENA handler's frame lists every local that is live where the region starts, and the
        // parameters are live there. A reference local costs a Class constant, so each reference
        // parameter type has to be seeded or ASM appends it and the donor pool stops matching the
        // target pool index for index.
        for (String t : refParamTypes(vm.desc)) cls(cf, t);

        if (mode == FrameMode.ARENA) {
            cls(cf, r.frames);
            cls(cf, "java/lang/Throwable");
            member(cf, Cp.METHODREF, r.frames, "acquire", "(III)L" + r.frame + ";");
            member(cf, Cp.METHODREF, r.frames, "release", "(L" + r.frame + ";)V");
        } else {
            member(cf, Cp.METHODREF, r.frame, "<init>", "(II)V");
        }

        push(cf, vm.wCount);
        push(cf, vm.rCount);
        push(cf, vm.codeId);
        for (int[] p : vm.paramMap) push(cf, p[2]);
        if (mode == FrameMode.ARENA) push(cf, Frames.CLEAR_HIGH_WATER);
    }

    private static boolean hasRefParam(VmMethod vm) {
        for (int[] p : vm.paramMap) if (p[1] == VmRewriter.K_A) return true;
        return false;
    }

    /** The Class-constant name of every reference parameter: an internal name for {@code L...;},
     *  the full array descriptor otherwise, which is what a frame's Object_variable_info carries.
     *  Primitives are described by a fixed tag and cost no constant, so they are skipped. */
    private static List<String> refParamTypes(String desc) {
        List<String> out = new ArrayList<>();
        int end = desc.indexOf(')');
        for (int i = 1; i < end; ) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi < 0) throw new IllegalStateException("unterminated object type in " + desc);
                out.add(desc.substring(i + 1, semi));
                i = semi + 1;
            } else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') j++;
                if (desc.charAt(j) == 'L') j = desc.indexOf(';', j) + 1;
                else j++;
                out.add(desc.substring(i, j));
                i = j;
            } else i++;
        }
        return out;
    }

    private static boolean hasParamKind(VmMethod vm, int kind) {
        for (int[] p : vm.paramMap) if (p[1] == kind) return true;
        return false;
    }

    /** Mirrors the narrowing in push(InsnList, int), so an INT constant is seeded exactly when the
     *  emitted instruction will reference one. */
    private static void push(ClassFile cf, int v) {
        if (v < Short.MIN_VALUE || v > Short.MAX_VALUE) cf.addConstant(Cp.INT, v & 0xFFFFFFFFL);
    }

    private static int cls(ClassFile cf, String internal) {
        return cf.addClassRef(cf.addUtf8(internal));
    }

    private static int member(ClassFile cf, int tag, String owner, String name, String desc) {
        return cf.addMemberRef(tag, cls(cf, owner), cf.addUtf8(name), cf.addUtf8(desc));
    }

    // ---- tree construction ---------------------------------------------------------------

    private static MethodNode body(ClassFile cf, ClassFile.Member m, VmMethod vm, FrameMode mode,
                                   Refs r, char ret, int frameSlot, int resultSlot, int throwSlot) {
        MethodNode mn = new MethodNode(ASM9, m.access & ~(ACC_ABSTRACT | ACC_NATIVE),
                                       m.name(cf), m.desc(cf), null, null);
        InsnList il = mn.instructions;

        LabelNode tryStart = new LabelNode();
        LabelNode tryEnd = new LabelNode();
        LabelNode handler = new LabelNode();
        LabelNode done = new LabelNode();

        // install$ runs before any frame exists, so a failure here has nothing to release.
        il.add(new MethodInsnNode(INVOKESTATIC, r.poolName, "install$", "()V", false));

        if (mode == FrameMode.ARENA) {
            // acquire stays outside the protected region for the same reason: if it throws, no frame
            // was leased. ADR-006 §2.6.
            push(il, vm.wCount);
            push(il, vm.rCount);
            push(il, Frames.CLEAR_HIGH_WATER);
            il.add(new MethodInsnNode(INVOKESTATIC, r.frames, "acquire", "(III)L" + r.frame + ";", false));
            il.add(new VarInsnNode(ASTORE, frameSlot));
            il.add(tryStart);
        } else {
            il.add(new TypeInsnNode(NEW, r.frame));
            il.add(new InsnNode(DUP));
            push(il, vm.wCount);
            push(il, vm.rCount);
            il.add(new MethodInsnNode(INVOKESPECIAL, r.frame, "<init>", "(II)V", false));
            il.add(new VarInsnNode(ASTORE, frameSlot));
        }

        for (int[] p : vm.paramMap) {
            int jvmSlot = p[0], kind = p[1], reg = p[2];
            il.add(new VarInsnNode(ALOAD, frameSlot));
            if (kind == VmRewriter.K_A) {
                il.add(new FieldInsnNode(GETFIELD, r.frame, "r", "[Ljava/lang/Object;"));
                push(il, reg);
                il.add(new VarInsnNode(ALOAD, jvmSlot));
                il.add(new InsnNode(AASTORE));
            } else {
                il.add(new FieldInsnNode(GETFIELD, r.frame, "w", "[J"));
                push(il, reg);
                if (kind == 6) {
                    il.add(new VarInsnNode(LLOAD, jvmSlot));
                } else if (kind == 7) {
                    il.add(new VarInsnNode(FLOAD, jvmSlot));
                    il.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Float", "floatToRawIntBits",
                                              "(F)I", false));
                    il.add(new InsnNode(I2L));
                } else if (kind == 8) {
                    il.add(new VarInsnNode(DLOAD, jvmSlot));
                    il.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Double", "doubleToRawLongBits",
                                              "(D)J", false));
                } else {
                    il.add(new VarInsnNode(ILOAD, jvmSlot));
                    il.add(new InsnNode(I2L));
                }
                il.add(new InsnNode(LASTORE));
            }
        }

        push(il, vm.codeId);
        il.add(new VarInsnNode(ALOAD, frameSlot));
        il.add(new FieldInsnNode(GETSTATIC, r.poolName, "INSTANCE", "L" + r.poolName + ";"));
        // The synthetic Java helper stays Java even when this stub is nativeized.
        il.add(new MethodInsnNode(INVOKESTATIC, r.lookupOwner, r.lookupName, r.lookupDesc, false));
        il.add(new MethodInsnNode(INVOKESTATIC, r.vmt, "run", r.runDesc, false));

        if (mode == FrameMode.FRESH) {
            readResult(il, frameSlot, r, ret, -1);
            return mn;
        }

        readResult(il, frameSlot, r, ret, resultSlot);
        il.add(tryEnd);
        il.add(new JumpInsnNode(GOTO, done));

        mn.tryCatchBlocks.add(new TryCatchBlockNode(tryStart, tryEnd, handler, "java/lang/Throwable"));
        il.add(handler);
        il.add(new VarInsnNode(ASTORE, throwSlot));
        // Both releases sit outside the protected region, so neither can re-enter the handler and
        // double-release. ADR-006 §2.6.
        release(il, frameSlot, r);
        il.add(new VarInsnNode(ALOAD, throwSlot));
        il.add(new InsnNode(ATHROW));

        il.add(done);
        release(il, frameSlot, r);
        returnResult(il, ret, resultSlot);
        return mn;
    }

    private static void release(InsnList il, int frameSlot, Refs r) {
        il.add(new VarInsnNode(ALOAD, frameSlot));
        il.add(new MethodInsnNode(INVOKESTATIC, r.frames, "release", "(L" + r.frame + ";)V", false));
    }

    /** Reads the frame's result and either returns it directly (slot &lt; 0) or parks it in a JVM
     *  local first, which is what lets the arena shape release the frame before returning. */
    private static void readResult(InsnList il, int frameSlot, Refs r, char ret, int slot) {
        if (ret == 'V') {
            if (slot < 0) il.add(new InsnNode(RETURN));
            return;
        }
        il.add(new VarInsnNode(ALOAD, frameSlot));
        switch (ret) {
            case 'J':
                il.add(new FieldInsnNode(GETFIELD, r.frame, "retW", "J"));
                if (slot < 0) il.add(new InsnNode(LRETURN));
                else il.add(new VarInsnNode(LSTORE, slot));
                break;
            case 'F':
                il.add(new FieldInsnNode(GETFIELD, r.frame, "retW", "J"));
                il.add(new InsnNode(L2I));
                il.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Float", "intBitsToFloat", "(I)F", false));
                if (slot < 0) il.add(new InsnNode(FRETURN));
                else il.add(new VarInsnNode(FSTORE, slot));
                break;
            case 'D':
                il.add(new FieldInsnNode(GETFIELD, r.frame, "retW", "J"));
                il.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Double", "longBitsToDouble", "(J)D", false));
                if (slot < 0) il.add(new InsnNode(DRETURN));
                else il.add(new VarInsnNode(DSTORE, slot));
                break;
            case 'L': case '[':
                il.add(new FieldInsnNode(GETFIELD, r.frame, "ret", "Ljava/lang/Object;"));
                il.add(new TypeInsnNode(CHECKCAST, r.castTarget));
                if (slot < 0) il.add(new InsnNode(ARETURN));
                else il.add(new VarInsnNode(ASTORE, slot));
                break;
            default:
                il.add(new FieldInsnNode(GETFIELD, r.frame, "retW", "J"));
                il.add(new InsnNode(L2I));
                if (slot < 0) il.add(new InsnNode(IRETURN));
                else il.add(new VarInsnNode(ISTORE, slot));
        }
    }

    private static void returnResult(InsnList il, char ret, int slot) {
        switch (ret) {
            case 'V': il.add(new InsnNode(RETURN)); break;
            case 'J': il.add(new VarInsnNode(LLOAD, slot)); il.add(new InsnNode(LRETURN)); break;
            case 'F': il.add(new VarInsnNode(FLOAD, slot)); il.add(new InsnNode(FRETURN)); break;
            case 'D': il.add(new VarInsnNode(DLOAD, slot)); il.add(new InsnNode(DRETURN)); break;
            case 'L': case '[': il.add(new VarInsnNode(ALOAD, slot)); il.add(new InsnNode(ARETURN)); break;
            default: il.add(new VarInsnNode(ILOAD, slot)); il.add(new InsnNode(IRETURN));
        }
    }

    /** Same narrowing as Asm.pushInt. ASM's visitLdcInsn does not narrow, so an int constant left
     *  to it would serialize as ldc_w and disagree with what push(ClassFile, int) seeded. */
    private static void push(InsnList il, int v) {
        if (v >= -1 && v <= 5) il.add(new InsnNode(ICONST_M1 + v + 1));
        else if (v >= Byte.MIN_VALUE && v <= Byte.MAX_VALUE) il.add(new IntInsnNode(BIPUSH, v));
        else if (v >= Short.MIN_VALUE && v <= Short.MAX_VALUE) il.add(new IntInsnNode(SIPUSH, v));
        else il.add(new LdcInsnNode(v));
    }

    // ---- donor class assembly -----------------------------------------------------------

    private static final class Donor {
        final byte[] bytes;
        final int cpCount;
        final StubHierarchy hierarchy;
        Donor(byte[] bytes, int cpCount, StubHierarchy hierarchy) {
            this.bytes = bytes; this.cpCount = cpCount; this.hierarchy = hierarchy;
        }
    }

    private static Donor writeDonor(ClassFile cf, MethodNode mn, int seedCount) {
        ClassFile seedCf = new ClassFile();
        seedCf.minor = cf.minor;
        seedCf.major = cf.major;
        seedCf.cp.addAll(cf.cp);              // index-for-index, long/double gap slots included
        seedCf.access = ACC_PUBLIC | ACC_SUPER;
        seedCf.thisClass = cf.thisClass;      // the target's own name, already in the pool
        seedCf.superClass = cf.superClass;    // likewise, so neither appends an entry
        seedCf.interfaces = new int[0];
        // JVMS 4.7.23 makes BootstrapMethods mandatory whenever the pool holds an invokedynamic or
        // dynamic entry, and ASM's ClassReader enforces that in its constructor. A payload class
        // routinely has both, because methods refused as INVOKEDYNAMIC leave their site in the pool
        // while a sibling method still converts. Copying the pool without the attribute therefore
        // produces a seed ASM refuses to read. Nothing else here has the same conditional-presence
        // rule, so this is the only class attribute the seed needs.
        for (ClassFile.Attr a : cf.attributes)
            if ("BootstrapMethods".equals(a.name)) seedCf.attributes.add(a);
        byte[] seedBytes = ClassWriter.write(seedCf);

        // The donor ASM writes back carries the whole seeded pool but no BootstrapMethods attribute,
        // since nothing visits one. That leaves the donor itself short of the 4.7.23 invariant. It is
        // safe because emit hands those bytes only to our own ClassReader, which does not check it,
        // and the donor never reaches the product. Reading the donor with ASM would need the
        // attribute re-emitted here.
        org.objectweb.asm.ClassReader cr = new org.objectweb.asm.ClassReader(seedBytes);
        StubHierarchy cw = new StubHierarchy(cr, org.objectweb.asm.ClassWriter.COMPUTE_FRAMES);
        String superName = cf.superClass == 0 ? null : cf.refClass(cf.superClass);
        cw.visit(cf.major, ACC_PUBLIC | ACC_SUPER, cf.className(), null, superName, null);
        MethodVisitor mv = cw.visitMethod(mn.access, mn.name, mn.desc, null, null);
        mn.accept(mv);
        // accept() already drove visitMaxs and visitEnd; repeating either makes COMPUTE_FRAMES
        // derive the StackMapTable twice and corrupt every offset after the first frame.
        cw.visitEnd();
        byte[] bytes = cw.toByteArray();
        int cpCount = ((bytes[8] & 0xFF) << 8) | (bytes[9] & 0xFF);
        return new Donor(bytes, cpCount, cw);
    }

    /** Diagnostics for the emitter's own tests; not used on the conversion path. */
    static List<String> describe(ClassFile.CodeAttr code, ClassFile cf) {
        List<String> out = new ArrayList<>();
        out.add("maxStack=" + code.maxStack + " maxLocals=" + code.maxLocals
                + " code=" + code.code.length + "B");
        for (ClassFile.ExcEntry e : code.exceptions)
            out.add("handler " + e.startPc + ".." + e.endPc + " -> " + e.handlerPc
                    + " catch " + (e.catchType == 0 ? "any"
                                   : cf.cp.get(cf.cp.get(e.catchType).i1).utf8Text()));
        for (ClassFile.Attr a : code.attributes)
            out.add("attr " + a.name + " " + a.data.length + "B");
        return out;
    }
}
