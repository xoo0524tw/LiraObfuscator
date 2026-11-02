package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import net.allenpixel.obfuscator.vmrt.Isa;
import org.objectweb.asm.MethodVisitor;

import static org.objectweb.asm.Opcodes.*;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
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
                String bodyHash = net.allenpixel.obfuscator.nativetool.contract.ConversionReport.hash(adapter.code.code);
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

            checkFieldAdapters();
            checkProtectedReceivers();
            System.out.println("TypedAdapter check passed: " + added + " invoke adapters plus field/receiver regressions");
        } finally {
            Lifter.PAYLOAD_CLASSES = previousPayload;
            Lifter.INVOKE_TYPED = previousMode;
        }
    }

    private static ClassFile.Member findAdapter(ClassFile cf, String name) {
        for (ClassFile.Member m : cf.methods) if (m.name(cf).equals(name)) return m;
        throw new AssertionError("adapter missing: " + name);
    }

    /** Four real field opcodes, all primitive kinds, references/arrays and volatile flags.
     *  Execute only the generated adapter against a minimal Frame-shaped class; full VM
     *  cache/lifecycle dispatch remains the runtime and differential tests' responsibility. */
    private static void checkFieldAdapters() throws Exception {
        String owner = "cases/Fields";
        String[] descs = {"Z", "B", "C", "S", "I", "J", "F", "D", "Ljava/lang/Object;", "[Ljava/lang/String;"};
        org.objectweb.asm.ClassWriter writer = newClass(owner, "java/lang/Object", ACC_PUBLIC);
        for (int i = 0; i < descs.length; i++) {
            String desc = descs[i];
            org.objectweb.asm.Type type = org.objectweb.asm.Type.getType(desc);
            for (boolean statik : new boolean[]{false, true}) {
                String field = (statik ? "s" : "f") + i;
                writer.visitField(ACC_PUBLIC | ACC_VOLATILE | (statik ? ACC_STATIC : 0), field, desc, null, null).visitEnd();
                String receiver = statik ? "" : "L" + owner + ";";
                MethodVisitor get = method(writer, "get" + field, "(" + receiver + ")" + desc);
                if (!statik) get.visitVarInsn(ALOAD, 0);
                get.visitFieldInsn(statik ? GETSTATIC : GETFIELD, owner, field, desc);
                get.visitInsn(type.getOpcode(IRETURN));
                end(get);
                MethodVisitor put = method(writer, "put" + field, "(" + receiver + desc + ")V");
                if (!statik) put.visitVarInsn(ALOAD, 0);
                put.visitVarInsn(type.getOpcode(ILOAD), statik ? 0 : 1);
                put.visitFieldInsn(statik ? PUTSTATIC : PUTFIELD, owner, field, desc);
                put.visitInsn(RETURN);
                end(put);
            }
        }
        writer.visitEnd();
        ClassFile cf = ClassReader.parse(writer.toByteArray());
        String previous = Lifter.FIELD_TYPED;
        Set<String> previousPayload = Lifter.PAYLOAD_CLASSES;
        try {
            Lifter.FIELD_TYPED = "typed-required";
            Lifter.PAYLOAD_CLASSES = Set.of(owner);
            List<VmMethod> methods = new ArrayList<>();
            for (ClassFile.Member m : cf.methods)
                if (!m.name(cf).startsWith("<")) methods.add(Lifter.lift(cf, m, new Random(19)));
            Renamer ren = new Renamer(new Random(23));
            String frameName = ren.name(VmRewriter.RUNTIME_PREFIX + "Frame");
            if (TypedAdapterEmitter.emit(cf, methods, ren) != 4 * descs.length)
                throw new AssertionError("not all field shapes emitted adapters");
            int maxW = methods.stream().mapToInt(m -> m.wCount).max().orElseThrow();
            int maxR = methods.stream().mapToInt(m -> m.rCount).max().orElseThrow();
            MemoryLoader loader = new MemoryLoader(Map.of(owner, ClassWriter.write(cf), frameName, frameClass(frameName)));
            Class<?> target = loader.loadClass(owner.replace('/', '.'));
            Object receiver = target.getConstructor().newInstance();
            Class<?> frameType = loader.loadClass(frameName.replace('/', '.'));
            Object frame = frameType.getConstructor(int.class, int.class).newInstance(maxW, maxR);
            long[] w = (long[]) frameType.getField("w").get(frame);
            Object[] r = (Object[]) frameType.getField("r").get(frame);
            for (VmMethod vm : methods) {
                BridgePlan plan = vm.sites.get(0);
                assertSingleOperation(cf, plan);
                if (vm.sites.size() != 1 || !plan.field() || !plan.typed())
                    throw new AssertionError("field-only fixture route drifted");
                if (!vm.name.startsWith("put")) continue;
                BridgePlan getter = methods.stream().filter(m -> m.name.equals("get" + plan.targetName))
                        .findFirst().orElseThrow().sites.get(0);
                int kind = Isa.kindOf(plan.targetDesc.charAt(0));
                Object reference = plan.targetDesc.startsWith("[") ? new String[]{"identity"} : new Object();
                long[] values = switch (kind) {
                    case 1 -> new long[]{0, 1};
                    case 2 -> new long[]{Byte.MIN_VALUE, Byte.MAX_VALUE};
                    case 3 -> new long[]{0, 65535};
                    case 4 -> new long[]{Short.MIN_VALUE, Short.MAX_VALUE};
                    case 5 -> new long[]{Integer.MIN_VALUE, Integer.MAX_VALUE};
                    case 6 -> new long[]{Long.MIN_VALUE, Long.MAX_VALUE};
                    case 7 -> new long[]{0, 0x80000000L, 0x7fc00000L, 0x7f800000L, 1};
                    case 8 -> new long[]{0, Long.MIN_VALUE, 0x7ff8000000000000L, 0x7ff0000000000000L, 1};
                    default -> new long[]{0};
                };
                for (long value : values) {
                    setInput(plan, 0, value, reference, w, r);
                    if (plan.hasReceiver()) setInput(plan, 1, 0, receiver, w, r);
                    invokeAdapter(target, plan, frameType, frame);
                    if (getter.hasReceiver()) setInput(getter, 0, 0, receiver, w, r);
                    invokeAdapter(target, getter, frameType, frame);
                    if (kind == 9 ? r[getter.dstReg] != reference
                            : w[getter.dstReg] != (kind == 7 ? (long) (int) value : value))
                        throw new AssertionError("field raw value/identity changed: " + plan.targetDesc);
                }
                if (kind == 9) {
                    setInput(plan, 0, 0, null, w, r);
                    if (plan.hasReceiver()) setInput(plan, 1, 0, receiver, w, r);
                    invokeAdapter(target, plan, frameType, frame);
                    if (getter.hasReceiver()) setInput(getter, 0, 0, receiver, w, r);
                    invokeAdapter(target, getter, frameType, frame);
                    if (r[getter.dstReg] != null) throw new AssertionError("null field value changed");
                }
                if (getter.hasReceiver()) {
                    // Getter failure must leave the destination exactly as it stood on entry.
                    Arrays.fill(w, 0x12345678L);
                    Arrays.fill(r, reference);
                    setInput(getter, 0, 0, null, w, r);
                    long beforeW = getter.dstKind == 9 ? 0 : w[getter.dstReg];
                    Object beforeR = getter.dstKind == 9 ? r[getter.dstReg] : null;
                    expectNullReceiver(target, getter, frameType, frame);
                    if (getter.dstKind == 9 ? r[getter.dstReg] != beforeR : w[getter.dstReg] != beforeW)
                        throw new AssertionError("failed field operation wrote destination");
                }
            }
        } finally {
            Lifter.FIELD_TYPED = previous;
            Lifter.PAYLOAD_CLASSES = previousPayload;
        }
    }

    /** ASM, not javac: the original symbolic owner is deliberately the superclass, exactly
     *  the accepted-input counterexample in the 2026-10-25 review. Also keep same-package
     *  non-subclass access through an inherited owner and an inaccessible inferred subtype. */
    private static void checkProtectedReceivers() throws Exception {
        Map<String, byte[]> originals = new LinkedHashMap<>();
        org.objectweb.asm.ClassWriter base = newClass("base/Base", "java/lang/Object", ACC_PUBLIC);
        base.visitField(ACC_PROTECTED, "field", "I", null, null).visitEnd();
        base.visitField(ACC_PUBLIC, "hidden", "Lsub/Hidden;", null, null).visitEnd();
        MethodVisitor value = base.visitMethod(ACC_PROTECTED, "value", "()I", null, null);
        value.visitCode(); value.visitIntInsn(BIPUSH, 42); value.visitInsn(IRETURN); end(value);
        base.visitEnd(); originals.put("base/Base", base.toByteArray());
        org.objectweb.asm.ClassWriter mid = newClass("other/Mid", "base/Base", ACC_PUBLIC);
        mid.visitEnd(); originals.put("other/Mid", mid.toByteArray());
        org.objectweb.asm.ClassWriter sub = newClass("sub/Sub", "other/Mid", ACC_PUBLIC);
        receiverMethods(sub, "base/Base", "sub/Sub");
        sub.visitEnd(); originals.put("sub/Sub", sub.toByteArray());
        org.objectweb.asm.ClassWriter hidden = newClass("sub/Hidden", "other/Mid", 0);
        MethodVisitor override = hidden.visitMethod(ACC_PUBLIC, "value", "()I", null, null);
        override.visitCode(); override.visitIntInsn(BIPUSH, 43); override.visitInsn(IRETURN); end(override);
        hidden.visitEnd(); originals.put("sub/Hidden", hidden.toByteArray());
        org.objectweb.asm.ClassWriter factory = newClass("sub/Factory", "java/lang/Object", ACC_PUBLIC);
        MethodVisitor make = method(factory, "make", "()Lsub/Hidden;");
        make.visitTypeInsn(NEW, "sub/Hidden"); make.visitInsn(DUP);
        make.visitMethodInsn(INVOKESPECIAL, "sub/Hidden", "<init>", "()V", false);
        make.visitInsn(ARETURN); end(make);
        factory.visitEnd(); originals.put("sub/Factory", factory.toByteArray());
        org.objectweb.asm.ClassWriter peer = newClass("base/Peer", "java/lang/Object", ACC_PUBLIC);
        receiverMethods(peer, "other/Mid", "other/Mid");
        MethodVisitor hiddenPut = method(peer, "putHidden", "(Lbase/Base;Lsub/Hidden;)V");
        hiddenPut.visitVarInsn(ALOAD, 0); hiddenPut.visitVarInsn(ALOAD, 1);
        hiddenPut.visitFieldInsn(PUTFIELD, "base/Base", "hidden", "Lsub/Hidden;");
        hiddenPut.visitInsn(RETURN); end(hiddenPut);
        MethodVisitor hiddenCall = method(peer, "hidden", "()I");
        hiddenCall.visitMethodInsn(INVOKESTATIC, "sub/Factory", "make", "()Lsub/Hidden;", false);
        hiddenCall.visitMethodInsn(INVOKEVIRTUAL, "base/Base", "value", "()I", false);
        hiddenCall.visitInsn(IRETURN); end(hiddenCall);
        peer.visitEnd(); originals.put("base/Peer", peer.toByteArray());

        Path input = Files.createTempFile("typed-protected-receiver-", ".jar");
        String invokeMode = Lifter.INVOKE_TYPED, fieldMode = Lifter.FIELD_TYPED;
        Set<String> payload = Lifter.PAYLOAD_CLASSES;
        Map<String, ClassFile> metadata = Lifter.FIELD_CLASSES;
        try {
            try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(input))) {
                for (var entry : originals.entrySet()) {
                    jar.putNextEntry(new JarEntry(entry.getKey() + ".class"));
                    jar.write(entry.getValue()); jar.closeEntry();
                }
            }
            Lifter.PAYLOAD_CLASSES = originals.keySet();
            Lifter.FIELD_CLASSES = new LinkedHashMap<>();
            for (var entry : originals.entrySet()) Lifter.FIELD_CLASSES.put(entry.getKey(), ClassReader.parse(entry.getValue()));
            // Both optional modes must use the same declaring-aware decision.
            for (String mode : List.of("typed-auto", "typed-required")) {
                Lifter.INVOKE_TYPED = mode;
                Lifter.FIELD_TYPED = mode;
                Map<String, byte[]> generated = new LinkedHashMap<>(originals);
                Map<String, List<VmMethod>> lifted = new LinkedHashMap<>();
                Renamer ren = new Renamer(new Random(29));
                String frameName = ren.name(VmRewriter.RUNTIME_PREFIX + "Frame");
                try (BytecodeGuard.Scope scope = BytecodeGuard.input(input.toString())) {
                    if (BytecodeGuard.declaringAwareReceiver("sub/Sub", "missing/Base", "value", "()I", false) != null)
                        throw new AssertionError("unresolved metadata must return null");
                    for (String owner : List.of("sub/Sub", "base/Peer")) {
                        ClassFile cf = ClassReader.parse(originals.get(owner));
                        List<VmMethod> methods = new ArrayList<>();
                        for (ClassFile.Member source : cf.methods) {
                            if (source.name(cf).startsWith("<")) continue;
                            BytecodeGuard.verify(cf, source, "vm");
                            if (source.name(cf).equals("putHidden")) {
                                // A legal original putfield need not name the hidden value
                                // type in a checkcast. A typed setter would introduce one.
                                try {
                                    VmMethod hiddenSetter = Lifter.lift(cf, source, new Random(31));
                                    if (!mode.equals("typed-auto") || hiddenSetter.sites.size() != 1
                                            || hiddenSetter.sites.get(0).typed()
                                            || !"inaccessible-field-value-type-keeps-legacy".equals(
                                                    hiddenSetter.sites.get(0).routeReason))
                                        throw new AssertionError("hidden field setter lost its legacy boundary");
                                } catch (Lifter.LiftFail refused) {
                                    if (!mode.equals("typed-required")
                                            || !"TYPED_FIELD_REFERENCE_ACCESS".equals(refused.capabilityCode)) throw refused;
                                }
                                continue;
                            }
                            VmMethod vm = Lifter.lift(cf, source, new Random(31));
                            for (BridgePlan p : vm.sites) {
                                if (!p.hasReceiver()) continue;
                                String expected = owner.equals("sub/Sub") ? "sub/Sub" : p.targetOwner;
                                if (!expected.equals(p.receiverType) || !"declaring-aware".equals(p.receiverBasis))
                                    throw new AssertionError("wrong receiver: " + owner + ":" + p.receiverType);
                            }
                            methods.add(vm);
                        }
                        TypedAdapterEmitter.emit(cf, methods, ren);
                        for (VmMethod vm : methods) for (BridgePlan p : vm.sites) assertSingleOperation(cf, p);
                        generated.put(owner, ClassWriter.write(cf));
                        lifted.put(owner, methods);
                    }
                }
                generated.put(frameName, frameClass(frameName));
                MemoryLoader loader = new MemoryLoader(generated);
                Class<?> frameType = loader.loadClass(frameName.replace('/', '.'));
                Class<?> subType = loader.loadClass("sub.Sub");
                Class<?> midType = loader.loadClass("other.Mid");
                Object subObject = subType.getConstructor().newInstance();
                Object midObject = midType.getConstructor().newInstance();
                // Baseline bytecode and newly emitted adapters both must verify and execute.
                if (!Integer.valueOf(42).equals(subType.getMethod("call", subType).invoke(null, subObject)))
                    throw new AssertionError("ASM baseline did not complete");
                for (var entry : lifted.entrySet()) {
                    Class<?> target = loader.loadClass(entry.getKey().replace('/', '.'));
                    Object receiver = entry.getKey().equals("sub/Sub") ? subObject : midObject;
                    for (VmMethod vm : entry.getValue()) {
                        Object frame = frameType.getConstructor(int.class, int.class).newInstance(vm.wCount, vm.rCount);
                        long[] w = (long[]) frameType.getField("w").get(frame);
                        Object[] r = (Object[]) frameType.getField("r").get(frame);
                        for (BridgePlan p : vm.sites) {
                            if (p.hasReceiver() && !vm.name.equals("hidden"))
                                setInput(p, p.opcode == PUTFIELD ? 1 : 0, 0, receiver, w, r);
                            if (p.opcode == PUTFIELD) setInput(p, 0, 77, null, w, r);
                            invokeAdapter(target, p, frameType, frame);
                            if (p.opcode == INVOKEVIRTUAL && w[p.dstReg] != (vm.name.equals("hidden") ? 43 : 42))
                                throw new AssertionError("protected virtual dispatch changed");
                            if (p.hasReceiver()) {
                                setInput(p, p.opcode == PUTFIELD ? 1 : 0, 0, null, w, r);
                                expectNullReceiver(target, p, frameType, frame);
                            }
                        }
                    }
                }
            }
        } finally {
            Lifter.INVOKE_TYPED = invokeMode;
            Lifter.FIELD_TYPED = fieldMode;
            Lifter.PAYLOAD_CLASSES = payload;
            Lifter.FIELD_CLASSES = metadata;
            Files.deleteIfExists(input);
        }
    }

    private static void receiverMethods(org.objectweb.asm.ClassWriter writer, String symbolicOwner, String receiver) {
        MethodVisitor call = method(writer, "call", "(L" + receiver + ";)I");
        call.visitVarInsn(ALOAD, 0);
        call.visitMethodInsn(INVOKEVIRTUAL, symbolicOwner, "value", "()I", false);
        call.visitInsn(IRETURN); end(call);
        MethodVisitor get = method(writer, "get", "(L" + receiver + ";)I");
        get.visitVarInsn(ALOAD, 0); get.visitFieldInsn(GETFIELD, symbolicOwner, "field", "I");
        get.visitInsn(IRETURN); end(get);
        MethodVisitor put = method(writer, "put", "(L" + receiver + ";I)V");
        put.visitVarInsn(ALOAD, 0); put.visitVarInsn(ILOAD, 1);
        put.visitFieldInsn(PUTFIELD, symbolicOwner, "field", "I"); put.visitInsn(RETURN); end(put);
    }

    private static void assertSingleOperation(ClassFile cf, BridgePlan plan) {
        List<Bytecode.Insn> insns = Bytecode.decode(findAdapter(cf, plan.adapterName).code.code).insns;
        int operations = 0, operationPc = -1;
        boolean receiverCast = false;
        for (Bytecode.Insn in : insns) {
            if (in.op == NEW || in.op == NEWARRAY || in.op == ANEWARRAY)
                throw new AssertionError("typed adapter allocated");
            if (in.op == CHECKCAST && plan.hasReceiver() && !receiverCast) {
                String cast = cf.cp.get(cf.cp.get(in.a).i1).utf8Text();
                if (!cast.equals(plan.receiverType)) throw new AssertionError("receiver cast ignored plan: " + cast);
                receiverCast = true;
            }
            if (in.op >= GETSTATIC && in.op <= INVOKEINTERFACE) {
                Cp ref = cf.cp.get(in.a);
                String owner = cf.cp.get(cf.cp.get(ref.i1).i1).utf8Text();
                String name = cf.cp.get(cf.cp.get(ref.i2).i1).utf8Text();
                String desc = cf.cp.get(cf.cp.get(ref.i2).i2).utf8Text();
                if (owner.equals(plan.targetOwner) && name.equals(plan.targetName) && desc.equals(plan.targetDesc)) {
                    if (in.op != plan.opcode || ref.tag != plan.refTag)
                        throw new AssertionError("single operation identity changed");
                    operations++; operationPc = in.pc;
                }
                if (name.equals("valueOf")) throw new AssertionError("typed adapter boxes");
            }
            if ((in.op == LASTORE || in.op == AASTORE) && operationPc < 0)
                throw new AssertionError("destination written before target");
        }
        if (operations != 1 || (plan.hasReceiver() && !receiverCast))
            throw new AssertionError("single-operation adapter shape changed");
    }

    private static void setInput(BridgePlan plan, int input, long word, Object ref, long[] w, Object[] r) {
        int packed = plan.inputPacked[input];
        if ((packed & 1) == 0) r[packed >>> 1] = ref;
        else w[packed >>> 1] = word;
    }

    private static void invokeAdapter(Class<?> caller, BridgePlan plan, Class<?> frameType, Object frame) throws Exception {
        var method = caller.getDeclaredMethod(plan.adapterName, frameType);
        method.setAccessible(true);
        method.invoke(null, frame);
    }

    private static void expectNullReceiver(Class<?> caller, BridgePlan plan, Class<?> frameType, Object frame) throws Exception {
        try {
            invokeAdapter(caller, plan, frameType, frame);
            throw new AssertionError("null receiver accepted");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof NullPointerException)) throw expected;
        }
    }

    private static org.objectweb.asm.ClassWriter newClass(String owner, String parent, int access) {
        var writer = new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
        writer.visit(V1_8, access | ACC_SUPER, owner, null, parent, null);
        MethodVisitor ctor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode(); ctor.visitVarInsn(ALOAD, 0);
        ctor.visitMethodInsn(INVOKESPECIAL, parent, "<init>", "()V", false);
        ctor.visitInsn(RETURN); end(ctor);
        return writer;
    }

    private static MethodVisitor method(org.objectweb.asm.ClassWriter writer, String name, String desc) {
        MethodVisitor method = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, name, desc, null, null);
        method.visitCode();
        return method;
    }

    private static void end(MethodVisitor method) { method.visitMaxs(0, 0); method.visitEnd(); }

    private static byte[] frameClass(String name) {
        var writer = newClass(name, "java/lang/Object", ACC_PUBLIC);
        writer.visitField(ACC_PUBLIC, "w", "[J", null, null).visitEnd();
        writer.visitField(ACC_PUBLIC, "r", "[Ljava/lang/Object;", null, null).visitEnd();
        MethodVisitor ctor = writer.visitMethod(ACC_PUBLIC, "<init>", "(II)V", null, null);
        ctor.visitCode(); ctor.visitVarInsn(ALOAD, 0);
        ctor.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitVarInsn(ALOAD, 0); ctor.visitVarInsn(ILOAD, 1); ctor.visitIntInsn(NEWARRAY, T_LONG);
        ctor.visitFieldInsn(PUTFIELD, name, "w", "[J");
        ctor.visitVarInsn(ALOAD, 0); ctor.visitVarInsn(ILOAD, 2); ctor.visitTypeInsn(ANEWARRAY, "java/lang/Object");
        ctor.visitFieldInsn(PUTFIELD, name, "r", "[Ljava/lang/Object;");
        ctor.visitInsn(RETURN); end(ctor); writer.visitEnd();
        return writer.toByteArray();
    }

    private static final class MemoryLoader extends ClassLoader {
        private final Map<String, byte[]> classes;
        MemoryLoader(Map<String, byte[]> classes) { super(ClassLoader.getPlatformClassLoader()); this.classes = classes; }
        @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = classes.get(name.replace('.', '/'));
            if (bytes == null) throw new ClassNotFoundException(name);
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}
