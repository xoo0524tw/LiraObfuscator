package net.allenpixel.vmtool;

import net.allenpixel.nativetool.CapabilityRejected;
import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.Cp;
import net.allenpixel.vmrt.Isa;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** P2-T5: emits one static synthetic {@code (Frame)void} adapter per typed invoke site into
 *  the original caller class — the P2 plan §6.2 shape. The adapter inlines the site's
 *  input/destination registers, reads primitives from {@code Frame.w} as raw bits and
 *  references from {@code Frame.r}, performs the exact original opcode through the exact
 *  original reference identity, and writes the result into the destination register only
 *  after the operation succeeds. A target exception propagates unwrapped, so VM.run's
 *  handler lookup still keys on the TYPED_INVOKE word's original PC.
 *
 *  Adapters are emitted with the same {@link Asm} path as erased and super bridges:
 *  straight-line, branch-free, no StackMapTable. The dispatch side is
 *  {@code MethodHandle.invokeExact(frame)} on a handle resolved lazily from the original
 *  caller's Lookup, so the handle's type is exactly {@code (Frame)V} — never Object, and
 *  no per-call Object[] argument array exists anywhere on the route.
 *
 *  Class callers use ACC_PRIVATE, interface callers ACC_PUBLIC — Java 8 interfaces cannot
 *  declare private methods, and this mirrors the visibility the cast and bridge helpers
 *  were verified with. */
final class TypedAdapterEmitter {

    private static final int ACC_SYNTHETIC = 0x1000;
    private static final int ISTORE = 0x36, LSTORE = 0x37, FSTORE = 0x38, DSTORE = 0x39;
    /** Conservative per-site CP growth estimate for the pre-emission capacity gate. Shared
     *  constants (Frame class, w/r field refs, helper method refs, repeated parameter types)
     *  dedup, so the real growth is usually smaller; the post-emission assertion is exact. */
    private static final int CP_ESTIMATE_PER_SITE = 12;
    private static final int CP_LIMIT = 65535;
    private static final int METHOD_LIMIT = 65535;
    private static final int CODE_LENGTH_LIMIT = 65535;

    private TypedAdapterEmitter() {}

    /** Emits one adapter per typed site of this class's converted methods, fills each plan's
     *  generated half, and returns the number of adapters added. Capacity failures reject
     *  the conversion precisely: silently falling back after the program stream already
     *  contains TYPED_INVOKE would leave a pool the runtime cannot dispatch. */
    static int emit(ClassFile cf, List<VmMethod> vms, Renamer ren) {
        String frame = ren.name(VmRewriter.RUNTIME_PREFIX + "Frame");
        Set<String> taken = new HashSet<>();
        for (ClassFile.Member m : cf.methods) taken.add(m.name(cf));
        int added = 0;
        for (VmMethod vm : vms) {
            for (BridgePlan plan : vm.sites) {
                if (!plan.typed()) continue;
                String identity = plan.methodOwner + "#" + plan.methodName + "#" + plan.methodDesc
                        + " site " + plan.siteId;
                checkCapacity(cf, identity);
                String name = uniqueName(taken);
                String desc = "(L" + frame + ";)V";
                byte[] body = emitOne(cf, plan, frame, name, desc);
                if (body.length > CODE_LENGTH_LIMIT)
                    throw new CapabilityRejected("vm", identity, "ADAPTER_CAPACITY",
                            "adapter code exceeds the u2 code_length limit");
                plan.adapterName = name;
                plan.adapterDesc = desc;
                plan.adapterBodyHash = net.allenpixel.nativetool.contract.ConversionReport.hash(body);
                added++;
            }
        }
        if (cf.cp.size() > CP_LIMIT)
            throw new CapabilityRejected("vm", identityOf(vms), "ADAPTER_CAPACITY",
                    "caller constant pool exceeded the u2 limit (" + cf.cp.size() + " entries)");
        return added;
    }

    private static void checkCapacity(ClassFile cf, String identity) {
        if (cf.cp.size() + CP_ESTIMATE_PER_SITE > CP_LIMIT)
            throw new CapabilityRejected("vm", identity, "ADAPTER_CAPACITY",
                    "caller constant pool near the u2 limit (" + cf.cp.size() + " entries)");
        if (cf.methods.size() + 1 > METHOD_LIMIT)
            throw new CapabilityRejected("vm", identity, "ADAPTER_CAPACITY",
                    "caller method count at the u2 limit (" + cf.methods.size() + " methods)");
    }

    private static String identityOf(List<VmMethod> vms) {
        return vms.isEmpty() ? "vm" : vms.get(0).owner;
    }

    /** t$N, unique within the caller class like every other generated member name. */
    private static String uniqueName(Set<String> taken) {
        int n = 0;
        String name;
        do { name = "t$" + n++; } while (taken.contains(name));
        taken.add(name);
        return name;
    }

    private static byte[] emitOne(ClassFile cf, BridgePlan plan, String frame, String name, String desc) {
        List<String> params = splitParams(plan.targetDesc);
        boolean hasRecv = plan.callKind != Isa.CALL_STATIC;
        Asm a = new Asm(cf);
        int paramSlots = 0;
        for (String p : params) paramSlots += slotWidth(p);
        int frameCls = a.cpClass(frame);
        int frameW = cf.addMemberRef(Cp.FIELDREF, frameCls, cf.addUtf8("w"), cf.addUtf8("[J"));
        int frameR = cf.addMemberRef(Cp.FIELDREF, frameCls, cf.addUtf8("r"), cf.addUtf8("[Ljava/lang/Object;"));

        // ---- inputs, in program operand order (receiver first for instance calls) ----
        int firstParam = hasRecv ? 1 : 0;
        for (int k = 0; k < plan.inputPacked.length; k++) {
            int packed = plan.inputPacked[k];
            int reg = packed >>> 1;
            boolean primitive = (packed & 1) != 0;
            if (!primitive) {
                a.aload(0);
                a.getfield(frameR);
                a.pushInt(reg);
                a.op(Asm.AALOAD);
                // The original verifier proved this value assignable to the symbolic owner /
                // parameter type, so the cast re-states what the JVM checked, never narrows it.
                String type = k < firstParam ? plan.targetOwner : internalOf(params.get(k - firstParam));
                a.checkcast(a.cpClass(type));
            } else {
                a.aload(0);
                a.getfield(frameW);
                a.pushInt(reg);
                a.op(Asm.LALOAD);
                emitRegisterValue(a, plan.inputKinds[k]);
            }
        }

        // ---- the single operation, through the exact original opcode and reference tag ----
        int tag = plan.refTag == Cp.IFACEMETHODREF ? Cp.IFACEMETHODREF : Cp.METHODREF;
        int ref = cf.addMemberRef(tag, a.cpClass(plan.targetOwner),
                cf.addUtf8(plan.targetName), cf.addUtf8(plan.targetDesc));
        if (plan.callKind == Isa.CALL_STATIC) a.invokestatic(ref);
        else if (plan.callKind == Isa.CALL_ITF) a.invokeinterface(ref, 1 + paramSlots);
        else a.invokevirtual(ref);

        // ---- result: parked in a JVM local first, then written into the frame register ----
        if (plan.dstKind == 0) {
            a.op(Asm.VRETURN);
        } else if (plan.dstKind == 9) {
            a.astore(1);
            a.aload(0);
            a.getfield(frameR);
            a.pushInt(plan.dstReg);
            a.aload(1);
            a.op(Asm.AASTORE);
            a.op(Asm.VRETURN);
        } else {
            switch (plan.dstKind) {
                case 1: case 2: case 3: case 4: case 5:
                    a.op1(ISTORE, 1);
                    a.aload(0); a.getfield(frameW); a.pushInt(plan.dstReg);
                    a.op1(0x15, 1);                    // iload 1
                    a.op(Asm.I2L);
                    a.op(Asm.LASTORE);
                    break;
                case 6:
                    a.op1(LSTORE, 1);
                    a.aload(0); a.getfield(frameW); a.pushInt(plan.dstReg);
                    a.lload(1);
                    a.op(Asm.LASTORE);
                    break;
                case 7:
                    a.op1(FSTORE, 1);
                    a.aload(0); a.getfield(frameW); a.pushInt(plan.dstReg);
                    a.fload(1);
                    a.invokestatic(a.cpMethodRef("java/lang/Float", "floatToRawIntBits", "(F)I"));
                    a.op(Asm.I2L);
                    a.op(Asm.LASTORE);
                    break;
                case 8:
                    a.op1(DSTORE, 1);
                    a.aload(0); a.getfield(frameW); a.pushInt(plan.dstReg);
                    a.dload(1);
                    a.invokestatic(a.cpMethodRef("java/lang/Double", "doubleToRawLongBits", "(D)J"));
                    a.op(Asm.LASTORE);
                    break;
                default:
                    throw new IllegalStateException("bad destination kind " + plan.dstKind
                            + " at site " + plan.siteId);
            }
            a.op(Asm.VRETURN);
        }

        ClassFile.Member m = new ClassFile.Member();
        m.access = (cf.isInterface() ? ClassFile.ACC_PUBLIC : ClassFile.ACC_PRIVATE)
                | ClassFile.ACC_STATIC | ACC_SYNTHETIC;
        m.nameIdx = cf.addUtf8(name);
        m.descIdx = cf.addUtf8(desc);
        ClassFile.CodeAttr code = new ClassFile.CodeAttr();
        // Slot 0 is the frame; the result parks at slot 1 (wide values occupy 1..2).
        code.maxLocals = 1 + (plan.dstKind == 6 || plan.dstKind == 8 ? 2 : plan.dstKind == 0 ? 0 : 1);
        // Worst input load is 5 (f, array, index, 2-slot long); a call holds receiver+params.
        code.maxStack = Math.max(5, paramSlots + (hasRecv ? 1 : 0) + 2);
        code.code = a.toByteArray();
        m.code = code;
        m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
        cf.methods.add(m);
        return code.code;
    }

    /** Converts the raw-bits long on top of the stack into the JVM value a call parameter of
     *  {@code kind} expects, mirroring the stub's parameter and VM's unboxKind conversions. */
    private static void emitRegisterValue(Asm a, int kind) {
        switch (kind) {
            case 1: case 2: case 3: case 4: case 5:
                a.op(0x88);   // l2i: laload left a long; int-kind params want the int back
                break;
            case 6:
                break;        // the long IS the raw value
            case 7:
                a.op(0x88);   // l2i
                a.invokestatic(a.cpMethodRef("java/lang/Float", "intBitsToFloat", "(I)F"));
                break;
            case 8:
                a.invokestatic(a.cpMethodRef("java/lang/Double", "longBitsToDouble", "(J)D"));
                break;
            default:
                throw new IllegalStateException("bad input kind " + kind);
        }
    }

    private static String internalOf(String fieldType) {
        if (fieldType.charAt(0) == 'L') return fieldType.substring(1, fieldType.length() - 1);
        return fieldType;
    }

    private static int slotWidth(String type) {
        return type.equals("J") || type.equals("D") ? 2 : 1;
    }

    private static List<String> splitParams(String desc) {
        return VmRewriter.splitParams(desc);
    }
}
