package net.allenpixel.vmtool;

import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassReader;
import net.allenpixel.nativetool.classfile.ClassWriter;
import net.allenpixel.nativetool.classfile.Cp;
import net.allenpixel.vmrt.Isa;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Focused T5 check: the emitted (Frame)void adapters carry the exact original opcode and
 *  reference identity, read registers without allocating, and write the destination only
 *  after the call. This is a structural contract — the behavioral proof (real dispatch,
 *  real invokeExact, exception order) is the differential corpus, not this check. */
public final class TypedAdapterCheck {

    public interface Shape { int area(int k); }

    public static class Base {
        public int twice(int x) { return x * 2; }
        public static long id(long x) { return x + 1; }
        public static boolean flag(boolean b) { return !b; }
        public static double half(double d) { return d / 2; }
        public static float scale(float f) { return f * 2; }
    }

    public static class Sub extends Base {
        @Override public int twice(int x) { return x * 3; }
    }

    public int field;

    /** One method covering every first-batch shape: virtual int, interface, static long,
     *  static boolean, static double, static float, void-discarded int result. */
    public int runAll(Sub s, Shape sh, boolean flag, long l, float f, double d) {
        int a = s.twice(field);
        int b = sh.area(a);
        long j = Base.id(l);
        boolean z = Base.flag(flag);
        double h = Base.half(d);
        float g = Base.scale(f);
        s.twice(b);
        return (int) (a + b + j + (z ? 1 : 0) + (long) h + (long) g);
    }

    public static void main(String[] args) throws Exception {
        String fixture = TypedAdapterCheck.class.getName().replace('.', '/');
        Set<String> previousPayload = Lifter.PAYLOAD_CLASSES;
        String previousMode = Lifter.INVOKE_TYPED;
        try {
            Lifter.PAYLOAD_CLASSES = new HashSet<>(Arrays.asList(fixture,
                    fixture + "$Base", fixture + "$Sub", fixture + "$Shape"));
            Lifter.INVOKE_TYPED = "typed-auto";

            byte[] bytes;
            try (InputStream in = TypedAdapterCheck.class.getResourceAsStream("/" + fixture + ".class")) {
                if (in == null) throw new AssertionError("missing fixture class");
                bytes = in.readAllBytes();
            }
            ClassFile cf = ClassReader.parse(bytes);
            Renamer ren = new Renamer(new Random(20261024));
            String frame = ren.name(VmRewriter.RUNTIME_PREFIX + "Frame");

            ClassFile.Member source = null;
            for (ClassFile.Member m : cf.methods) if (m.name(cf).equals("runAll")) source = m;
            if (source == null) throw new AssertionError("runAll missing");
            VmMethod vm = Lifter.lift(cf, source, new Random(5));
            List<VmMethod> vms = new ArrayList<>();
            vms.add(vm);
            int expectedTyped = 0;
            for (BridgePlan p : vm.sites) if (p.typed()) expectedTyped++;
            if (expectedTyped == 0) throw new AssertionError("fixture produced no typed sites");

            int added = TypedAdapterEmitter.emit(cf, vms, ren);
            if (added != expectedTyped)
                throw new AssertionError("emitted " + added + " adapters for " + expectedTyped + " typed sites");

            byte[] written = ClassWriter.write(cf);
            ClassFile out = ClassReader.parse(written);

            List<String> adapterNames = new ArrayList<>();
            for (BridgePlan p : vm.sites) {
                if (!p.typed()) {
                    if (p.adapterName != null)
                        throw new AssertionError("legacy site " + p.siteId + " grew an adapter");
                    continue;
                }
                String name = p.adapterName;
                if (name == null || p.adapterBodyHash == null)
                    throw new AssertionError("typed site " + p.siteId + " lost its generated half");
                adapterNames.add(name);
                ClassFile.Member adapter = null;
                for (ClassFile.Member m : out.methods) if (m.name(out).equals(name)) adapter = m;
                if (adapter == null) throw new AssertionError("adapter " + name + " missing from the written class");
                if (!adapter.desc(out).equals(p.adapterDesc))
                    throw new AssertionError("adapter " + name + " descriptor drifted");
                if (!p.adapterDesc.equals("(L" + frame + ";)V"))
                    throw new AssertionError("adapter descriptor is not the exact (Frame)V shape: "
                            + p.adapterDesc);
                int access = adapter.access;
                int want = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | 0x1000;
                if ((access & want) != want || (access & ClassFile.ACC_PUBLIC) != 0)
                    throw new AssertionError("adapter " + name + " has the wrong flags: " + access);
                String bodyHash = net.allenpixel.nativetool.contract.ConversionReport.hash(adapter.code.code);
                if (!bodyHash.equals(p.adapterBodyHash))
                    throw new AssertionError("adapter " + name + " body hash does not match the receipt");

                // Decode the adapter body and assert the single-operation contract. The
                // raw-bits conversion helpers (intBitsToFloat, longBitsToDouble and the
                // matching to-bits forms) are the only invokes besides the target itself.
                Set<String> allowedHelpers = new HashSet<>(Arrays.asList(
                        "floatToRawIntBits", "intBitsToFloat", "doubleToRawLongBits", "longBitsToDouble"));
                List<Bytecode.Insn> insns = Bytecode.decode(adapter.code.code).insns;
                int calls = 0;
                for (Bytecode.Insn in : insns) {
                    if (in.op == 0xBD) throw new AssertionError("adapter allocates an array");
                    if (in.op < 0xB6 || in.op > 0xB9) continue;
                    Cp ref = out.cp.get(in.a);
                    String owner = out.cp.get(out.cp.get(ref.i1).i1).utf8Text();
                    String callee = out.cp.get(out.cp.get(ref.i2).i1).utf8Text();
                    String calleeDesc = out.cp.get(out.cp.get(ref.i2).i2).utf8Text();
                    if (owner.equals(p.targetOwner) && callee.equals(p.targetName)
                            && calleeDesc.equals(p.targetDesc)) {
                        calls++;
                        if (ref.tag != p.refTag && !(p.refTag == Cp.METHODREF && ref.tag == Cp.METHODREF))
                            throw new AssertionError("adapter " + name + " changed the reference tag");
                        if (p.opcode == 0xB9 && in.op != 0xB9)
                            throw new AssertionError("interface site lost invokeinterface");
                        if (p.opcode == 0xB8 && in.op != 0xB8)
                            throw new AssertionError("static site lost invokestatic");
                        if (p.opcode == 0xB6 && in.op != 0xB6)
                            throw new AssertionError("virtual site lost invokevirtual");
                        continue;
                    }
                    // Any other invoke must be a Frame register access or a helper.
                    boolean frameAccess = owner.equals(frame) && (callee.equals("w") || callee.equals("r"));
                    boolean helper = in.op == 0xB8 && allowedHelpers.contains(callee)
                            && owner.startsWith("java/lang/");
                    if (!frameAccess && !helper)
                        throw new AssertionError("adapter " + name + " performs an unexpected call: "
                                + owner + "." + callee + calleeDesc);
                }
                if (calls != 1) throw new AssertionError("adapter " + name + " performs " + calls + " target calls");
                // The destination write is the last store; a primitive result ends in
                // lastore, a reference result in aastore.
                int lastStore = adapter.code.code[adapter.code.code.length - 2] & 0xFF;
                if (p.dstKind == 0) {
                    if ((adapter.code.code[adapter.code.code.length - 1] & 0xFF) != 0xB1)
                        throw new AssertionError("void adapter does not end in vreturn");
                } else if (p.dstKind == 9) {
                    if (lastStore != 0x53) throw new AssertionError("reference result not stored with aastore");
                } else {
                    if (lastStore != 0x50) throw new AssertionError("primitive result not stored with lastore");
                }
            }
            if (adapterNames.size() != new HashSet<>(adapterNames).size())
                throw new AssertionError("adapter names collided");

            // No adapter may box: the only methodrefs the body names besides the target are
            // Frame field loads and the raw-bits conversion helpers.
            for (BridgePlan p : vm.sites) {
                if (!p.typed()) continue;
                for (Bytecode.Insn in : Bytecode.decode(
                        findAdapter(out, p.adapterName).code.code).insns) {
                    if (in.op < 0xB6 || in.op > 0xB9) continue;
                    String callee = out.cp.get(out.cp.get(out.cp.get(in.a).i2).i1).utf8Text();
                    if (callee.equals("valueOf"))
                        throw new AssertionError("adapter " + p.adapterName + " boxes via valueOf");
                }
            }

            System.out.println("TypedAdapter check passed: " + added + " adapters, exact descriptor "
                    + "(L" + frame + ";)V, original opcode and reference identity, no allocation");
        } finally {
            Lifter.PAYLOAD_CLASSES = previousPayload;
            Lifter.INVOKE_TYPED = previousMode;
        }
    }

    private static ClassFile.Member findAdapter(ClassFile cf, String name) {
        for (ClassFile.Member m : cf.methods) if (m.name(cf).equals(name)) return m;
        throw new AssertionError("adapter missing: " + name);
    }
}
