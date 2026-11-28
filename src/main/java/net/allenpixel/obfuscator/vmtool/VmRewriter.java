package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.MultiReleaseClasses;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.ClassWriter;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.classfile.SignaturePolymorphic;
import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import net.allenpixel.obfuscator.nativetool.serialize.Descriptor;
import net.allenpixel.obfuscator.vmrt.Isa;
import net.allenpixel.obfuscator.vmrt.RuntimeAbi;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Virtualization pass: selects methods (exact whitelist and/or annotations), lifts them to
 * the register machine, generates the per-build CodePool class, replaces method bodies with
 * boxing-free stubs, adds super-call bridges, renames and injects the Java 8 runtime.
 */
public final class VmRewriter {
    public static final String RUNTIME_PREFIX = "net/allenpixel/obfuscator/vmrt/";
    public static final String SELF_ANNOTATION = "net.allenpixel.obfuscator.annotation.Virtualize";
    public static final String SELF_VETO = "net.allenpixel.obfuscator.annotation.DoNotVirtualize";
    private static final int ACC_SYNTHETIC = 0x1000;

    public static final class Result {
        public final Set<String> injectedClasses = new LinkedHashSet<>();
        public int methodsVm;
        public final List<String> skipped = new ArrayList<>();
        public final List<String> candidates = new ArrayList<>();
        public String poolClass;
        public byte[] poolBytes;
        public final Map<String,byte[]> stubs = new LinkedHashMap<>();
        public final Map<String,Integer> codeIds = new LinkedHashMap<>();
        public final Map<String,String> runtimeOrigins = new LinkedHashMap<>();
        public final List<Map<String,Object>> semanticsBridges = new ArrayList<>();
        /** Runtime contract actually emitted into the pool. */
        public int runtimeAbi = RuntimeAbi.MAJOR;
        public int runtimeFeatures = RuntimeAbi.FEATURE_SITES;
        public String runtimeGenerator = RuntimeAbi.GENERATOR;
        public String frameMode;
        /** P2-T5 invoke routing actually applied to this conversion. */
        public String invokeMode = "legacy";
        /** Requested field routing applied to this conversion, independently of invoke. */
        public String fieldMode = "legacy";
        /** One receipt row per dynamic invoke/field site, in original bytecode order. */
        public final List<Map<String,Object>> sites = new ArrayList<>();
    }

    /** The accepted vocabulary for {@code --vm-invoke-mode}. legacy keeps every site on the
     *  boxing dispatch; typed-auto routes eligible sites through per-site (Frame)void caller
     *  adapters and leaves the rest legacy with a reason; typed-required also refuses any
     *  conversion that contains an ineligible site. */
    public enum InvokeMode {
        LEGACY, TYPED_AUTO, TYPED_REQUIRED;

        public static InvokeMode fromOption(String v) {
            if ("legacy".equals(v)) return LEGACY;
            if ("typed-auto".equals(v)) return TYPED_AUTO;
            if ("typed-required".equals(v)) return TYPED_REQUIRED;
            throw new IllegalArgumentException(
                    "--vm-invoke-mode must be legacy, typed-auto or typed-required, got: " + v);
        }

        /** The label written to reports and passed to the lifter. */
        public String label() { return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'); }
    }

    /** Field routing is an independent opt-in; legacy remains the default. */
    public enum FieldMode {
        LEGACY, TYPED_AUTO, TYPED_REQUIRED;

        public static FieldMode fromOption(String v) {
            if ("legacy".equals(v)) return LEGACY;
            if ("typed-auto".equals(v)) return TYPED_AUTO;
            if ("typed-required".equals(v)) return TYPED_REQUIRED;
            throw new IllegalArgumentException(
                    "--vm-field-mode must be legacy, typed-auto or typed-required, got: " + v);
        }

        public String label() { return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'); }
    }

    private final Set<String> selected;
    private final String selfAnnoDesc;   // "Lnet/.../Virtualize;" or null
    private final String vetoDesc;
    private final boolean suggestOnly;
    private final long seed;
    private final boolean nativeizeRuntime;
    private final StubEmitter.FrameMode frameMode;
    private final InvokeMode invokeMode;
    private final FieldMode fieldMode;
    private final Set<String> matched = new LinkedHashSet<>();
    private String poolName;
    private java.util.function.Consumer<CapabilityRejected> rejectionObserver = e -> {};
    private boolean coupleNativeEnvelope;
    private long expectedNativeEnvelope;
    public VmRewriter onRejection(java.util.function.Consumer<CapabilityRejected> observer) {
        rejectionObserver = observer; return this;
    }
    public VmRewriter coupleNativeEnvelope(boolean enabled, long expectedEnvelope) {
        this.coupleNativeEnvelope = enabled;
        this.expectedNativeEnvelope = expectedEnvelope;
        return this;
    }

    public VmRewriter(Set<String> selected, String annotationFqcn, boolean suggestOnly, long seed) {
        this(selected, annotationFqcn, suggestOnly, seed, true, true, false);
    }

    public VmRewriter(Set<String> selected, String annotationFqcn, boolean suggestOnly, long seed,
                      boolean shuffleBlocks, boolean foldImmediates, boolean nativeizeRuntime) {
        this(selected, annotationFqcn, suggestOnly, seed, shuffleBlocks, foldImmediates,
                nativeizeRuntime, StubEmitter.FrameMode.FRESH);
    }

    public VmRewriter(Set<String> selected, String annotationFqcn, boolean suggestOnly, long seed,
                      boolean shuffleBlocks, boolean foldImmediates, boolean nativeizeRuntime,
                      StubEmitter.FrameMode frameMode) {
        this(selected, annotationFqcn, suggestOnly, seed, shuffleBlocks, foldImmediates,
                nativeizeRuntime, frameMode, InvokeMode.LEGACY);
    }

    public VmRewriter(Set<String> selected, String annotationFqcn, boolean suggestOnly, long seed,
                      boolean shuffleBlocks, boolean foldImmediates, boolean nativeizeRuntime,
                      StubEmitter.FrameMode frameMode, InvokeMode invokeMode) {
        this(selected, annotationFqcn, suggestOnly, seed, shuffleBlocks, foldImmediates,
                nativeizeRuntime, frameMode, invokeMode, FieldMode.LEGACY);
    }

    public VmRewriter(Set<String> selected, String annotationFqcn, boolean suggestOnly, long seed,
                      boolean shuffleBlocks, boolean foldImmediates, boolean nativeizeRuntime,
                      StubEmitter.FrameMode frameMode, InvokeMode invokeMode, FieldMode fieldMode) {
        this.selected = new LinkedHashSet<>(selected);
        this.selfAnnoDesc = annotationFqcn != null ? descOf(annotationFqcn) : null;
        this.vetoDesc = descOf(SELF_VETO);
        this.suggestOnly = suggestOnly;
        this.seed = seed;
        Lifter.SHUFFLE_BLOCKS = shuffleBlocks;
        Lifter.FOLD_IMMEDIATES = foldImmediates;
        this.nativeizeRuntime = nativeizeRuntime;
        // Default-off per P2 §16: frame reuse changes the stub's shape and must be opt-in until it
        // has passed the same matrix the legacy path passed.
        this.frameMode = frameMode;
        // Same rule for the typed route (P2 §10): the defaults stay legacy until T5 has its
        // own qualification; typed-auto/typed-required are explicit opt-ins.
        this.invokeMode = invokeMode;
        this.fieldMode = fieldMode;
    }

    private static String descOf(String fqcn) { return "L" + fqcn.replace('.', '/') + ";"; }

    public Result run(String inJar, String outJar) throws Exception {
        try (BytecodeGuard.Scope scope = BytecodeGuard.input(inJar)) { return runVerified(inJar, outJar); }
    }
    private Result runVerified(String inJar, String outJar) throws Exception {
        Random rnd = new Random(seed);
        Renamer ren = new Renamer(rnd);
        poolName = ren.pkg + "/" + randIdent(rnd, 4, 10);
        Result result = new Result();
        result.poolClass = poolName;
        result.frameMode = frameMode.name().toLowerCase(java.util.Locale.ROOT);
        result.invokeMode = invokeMode.label();
        result.fieldMode = fieldMode.label();
        // R6: payload-internal names gate erased caller bridges. A call/field
        // whose owner or descriptor references outside the payload (and not
        // java/*) gets a same-arity erased bridge so the runtime never
        // eagerly loads the missing type.
        Set<String> payloadClasses = new LinkedHashSet<>();
        Map<String, ClassFile> fieldClasses = new LinkedHashMap<>();
        MultiReleaseClasses multiRelease;
        try (JarFile pf = new JarFile(inJar)) {
            multiRelease = new MultiReleaseClasses(pf);
            multiRelease.verifySelection(selected, "vm");
            Enumeration<JarEntry> pen = pf.entries();
            while (pen.hasMoreElements()) {
                JarEntry pe = pen.nextElement();
                String pn = pe.getName();
                if (pn.endsWith(".class") && !pe.isDirectory() && !MultiReleaseClasses.isVersionPath(pn)) {
                    String internal = pn.substring(0, pn.length() - ".class".length());
                    payloadClasses.add(internal);
                    // Read classfile metadata only: never reflect over field types or run clinit.
                    if (fieldMode != FieldMode.LEGACY) {
                        try (InputStream input = pf.getInputStream(pe)) {
                            fieldClasses.put(internal, ClassReader.parse(readAll(input)));
                        }
                    }
                }
            }
        }
        Set<String> previousPayload = Lifter.PAYLOAD_CLASSES;
        Map<String, ClassFile> previousFieldClasses = Lifter.FIELD_CLASSES;
        String previousInvoke = Lifter.INVOKE_TYPED, previousField = Lifter.FIELD_TYPED;
        Lifter.PAYLOAD_CLASSES = payloadClasses;
        Lifter.FIELD_CLASSES = fieldClasses;
        Lifter.INVOKE_TYPED = invokeMode.label();
        Lifter.FIELD_TYPED = fieldMode.label();
        try {
        Map<String, byte[]> outEntries = new LinkedHashMap<>();
        Map<String, ClassFile> owners = new LinkedHashMap<>();
        Map<String, List<VmMethod>> perOwner = new LinkedHashMap<>();
        List<VmMethod> all = new ArrayList<>();
        // An explicitly requested method that cannot be virtualized is a hard failure, not a
        // log line. The tool otherwise exits 0 with a partially protected jar, which is
        // indistinguishable from success for a caller that only checks the exit code.
        // Annotation-driven selection stays a skip: it is a discovery filter, not a request.
        List<CapabilityRejected> explicitRejected = new ArrayList<>();
        Set<String> versionedRejections = new LinkedHashSet<>();

        try (JarFile jf = new JarFile(inJar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                if (je.isDirectory()) { outEntries.put(je.getName(), new byte[0]); continue; }
                byte[] data = readAll(jf.getInputStream(je));
                String n = je.getName();
                if (n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA"))) continue;
                if (n.endsWith(".class") && (!MultiReleaseClasses.isVersionPath(n)
                        || multiRelease.isActiveEntry(n))) {
                    ClassFile cf = ClassReader.parse(data);
                    boolean versioned = multiRelease.hasVersion(cf.className()) || multiRelease.isActiveEntry(n);
                    if (suggestOnly) {
                        if (!versioned) suggest(cf, result.candidates);
                    } else {
                        List<VmMethod> vms = new ArrayList<>();
                        List<ClassFile.Member> castHelpers = new ArrayList<>();
                        boolean classAnno = selfAnnoDesc != null && hasAnnotation(cf, cf.attributes, selfAnnoDesc);
                        boolean classVeto = hasAnnotation(cf, cf.attributes, vetoDesc);
                        for (ClassFile.Member m : cf.methods) {
                            String identity = cf.className() + "#" + m.name(cf) + "#" + m.desc(cf);
                            boolean mVeto = hasAnnotation(cf, m.attributes, vetoDesc);
                            boolean byList = selected.contains(identity);
                            if (byList) matched.add(identity);
                            boolean byAnno = !classVeto && !mVeto
                                    && selfAnnoDesc != null
                                    && (classAnno || hasAnnotation(cf, m.attributes, selfAnnoDesc));
                            if (Boolean.getBoolean("fvm.debug"))
                                System.err.println("  select " + identity + " byList=" + byList + " byAnno=" + byAnno
                                        + " mVeto=" + mVeto + " classAnno=" + classAnno);
                            if (!byList && !byAnno) continue;
                            if (versioned) {
                                if (versionedRejections.add(identity)) {
                                    CapabilityRejected rejected = MultiReleaseClasses.rejection("vm", identity);
                                    result.skipped.add(identity + ": " + rejected.getMessage());
                                    rejectionObserver.accept(rejected);
                                    if (byList) explicitRejected.add(rejected);
                                }
                                continue;
                            }
                            try { BytecodeGuard.verify(cf, m, "vm"); }
                            catch (CapabilityRejected e) {
                                result.skipped.add(identity + ": " + e.getMessage()); rejectionObserver.accept(e);
                                if (byList) explicitRejected.add(e);
                                continue;
                            }
                            String why = eligible(cf, m);
                            if (why != null) {
                                result.skipped.add(identity + ": " + why);
                                CapabilityRejected rejection = new CapabilityRejected("vm", identity, CapabilityRejected.codeFor(why), why);
                                rejectionObserver.accept(rejection);
                                if (byList) explicitRejected.add(rejection);
                                continue;
                            }
                            byte[] originalCode = m.code.code;
                            m.code.code = originalCode.clone();
                            int originalHelperCount = castHelpers.size();
                            try {
                                List<Map<String,Object>> bridges = lowerCheckedCasts(cf,m,castHelpers);
                                VmMethod vm = Lifter.lift(cf, m, new Random(rnd.nextLong()));
                                vm.inputHash = sha256Hex(data);
                                attachReceiverTypes(cf, m, vm);
                                result.semanticsBridges.addAll(bridges);
                                vms.add(vm);
                                all.add(vm);
                            } catch (Lifter.LiftFail e) {
                                m.code.code = originalCode;
                                castHelpers.subList(originalHelperCount, castHelpers.size()).clear();
                                result.skipped.add(identity + ": " + e.getMessage());
                                CapabilityRejected rejection = new CapabilityRejected("vm", identity,
                                        e.capabilityCode != null ? e.capabilityCode : CapabilityRejected.codeFor(e.getMessage()), e.getMessage());
                                rejectionObserver.accept(rejection);
                                // Required site coverage is binding for annotation selection too.
                                if (byList || (e.capabilityCode != null
                                        && !Lifter.CONSTRUCTOR_ALIAS_UNSUPPORTED.equals(e.capabilityCode)))
                                    explicitRejected.add(rejection);
                            } catch (RuntimeException e) {
                                throw new IllegalStateException("VM internal error on " + identity, e);
                            }
                        }
                        cf.methods.addAll(castHelpers);
                        if (!vms.isEmpty()) {
                            owners.put(cf.className(), cf);
                            perOwner.put(cf.className(), vms);
                        }
                    }
                }
                outEntries.put(n, data);
            }
        }
        if (suggestOnly) return result;
        // whitelist entries that matched no method must fail loudly — a silent skip hides
        // typos and wrong inner-class names (binary names use $, e.g. Foo$Bar)
        Set<String> unmatched = new LinkedHashSet<>(selected);
        unmatched.removeAll(matched);
        if (!unmatched.isEmpty())
            throw new CapabilityRejected("selection","vm",unmatched.iterator().next(),"SELECTION_UNMATCHED",
                    "Unmatched vm selections (inner classes use $ in binary names): " + unmatched);
        if (!explicitRejected.isEmpty())
            throw explicitRejected.get(0);
        if (all.isEmpty()) {
            // nothing selected: write the input through unchanged — no CodePool, no VM
            // runtime, no dead-weight fingerprint classes in the output
            System.out.println("[lira-vm] nothing virtualized; output is the input, unchanged");
            try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(outJar))) {
                for (Map.Entry<String, byte[]> e : outEntries.entrySet()) {
                    jos.putNextEntry(new JarEntry(e.getKey()));
                    jos.write(e.getValue());
                    jos.closeEntry();
                }
            }
            return result;
        }

        for (int i = 0; i < all.size(); i++) {
            all.get(i).codeId = i;
            all.get(i).key = rnd.nextInt();
        }

        for (Map.Entry<String, ClassFile> e : owners.entrySet()) {
            ClassFile cf = e.getValue();
            String lookupBridge = addLookupBridge(cf);
            for (VmMethod vm : perOwner.get(e.getKey())) {
                ClassFile.Member target = findMethod(cf, vm);
                replaceWithStub(cf, target, vm, ren, lookupBridge);
                String identity = vm.owner + "#" + vm.name + "#" + vm.desc;
                result.stubs.put(identity, target.code.code.clone());
                result.codeIds.put(identity, vm.codeId);
                result.methodsVm++;
            }
            addBridges(cf, perOwner.get(e.getKey()));
            result.semanticsBridges.addAll(addErasedBridges(cf, perOwner.get(e.getKey())));
            // Typed adapters come last so their t$N names cannot collide with the bridge
            // helpers; a typed site's adapter body carries the exact original opcode, so the
            // bridge passes above stay byte-identical whether the site routes typed or legacy.
            int typedAdapters = TypedAdapterEmitter.emit(cf, perOwner.get(e.getKey()), ren);
            if (typedAdapters > 0)
                System.out.println("[lira-vm] typed adapters " + typedAdapters + " in " + e.getKey());
            outEntries.put(e.getKey() + ".class", ClassWriter.write(cf));
        }

        for (VmMethod vm : all) collectSites(result, vm);
        VmEncoder enc = new VmEncoder(rnd);
        result.poolBytes = CodePoolGen.generate(poolName, all, ren, enc, rnd, coupleNativeEnvelope, expectedNativeEnvelope);
        // The report names the features the generated pool actually requires, not the
        // Result's initializer: a typed conversion must record FEATURE_TYPED_INVOKE, and
        // the capability checker treats a stale 1 as a false statement in the evidence.
        result.runtimeFeatures = CodePoolGen.featureMask(all);
        outEntries.put(poolName + ".class", result.poolBytes);

        Map<String, byte[]> runtime = runtimeClasses();
        for (Map.Entry<String, byte[]> e : runtime.entrySet()) {
            String internal = e.getKey().substring(0, e.getKey().length() - ".class".length());
            String newName = ren.name(internal);
            outEntries.put(newName + ".class", ren.rename(e.getValue()));
            result.injectedClasses.add(newName);
            result.runtimeOrigins.put(newName, internal);
        }
        result.injectedClasses.add(poolName);

        java.time.LocalDateTime fixedTime = java.time.LocalDateTime.of(2020, 1, 1, 0, 0, 0);
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(outJar))) {
            for (Map.Entry<String, byte[]> e : outEntries.entrySet()) {
                JarEntry je = new JarEntry(e.getKey());
                je.setTimeLocal(fixedTime);
                jos.putNextEntry(je);
                jos.write(e.getValue());
                jos.closeEntry();
            }
        }
        return result;
        } finally {
            Lifter.PAYLOAD_CLASSES = previousPayload;
            Lifter.FIELD_CLASSES = previousFieldClasses;
            Lifter.INVOKE_TYPED = previousInvoke;
            Lifter.FIELD_TYPED = previousField;
        }
    }

    private static ClassFile.Member findMethod(ClassFile cf, VmMethod vm) {
        ClassFile.Member m = cf.findMethod(vm.name, vm.desc);
        if (m == null) throw new IllegalStateException("method vanished: " + vm.owner + "#" + vm.name);
        return m;
    }

    // ---------------------------------------------------------------- selection

    private void suggest(ClassFile cf, List<String> candidates) {
        boolean classAnno = selfAnnoDesc != null && hasAnnotation(cf, cf.attributes, selfAnnoDesc);
        if (selfAnnoDesc != null && !classAnno) {
            boolean any = false;
            for (ClassFile.Member m : cf.methods) if (hasAnnotation(cf, m.attributes, selfAnnoDesc)) any = true;
            if (!any) return;
        }
        for (ClassFile.Member m : cf.methods) {
            if (eligible(cf, m) != null) continue;
            if (selfAnnoDesc != null && !classAnno && !hasAnnotation(cf, m.attributes, selfAnnoDesc)) continue;
            candidates.add(cf.className() + "#" + m.name(cf) + "#" + m.desc(cf)
                    + " (" + m.code.code.length + " code bytes)");
        }
    }

    private static String eligible(ClassFile cf, ClassFile.Member m) {
        if (m.code == null) return "no body";
        String n = m.name(cf);
        if (n.equals("<init>") || n.equals("<clinit>")) return "initializer";
        int a = m.access;
        if ((a & (ClassFile.ACC_NATIVE | ClassFile.ACC_ABSTRACT | ClassFile.ACC_BRIDGE)) != 0) return "native/abstract/bridge";
        if (m.code.maxStack > 200 || m.code.maxLocals > 200) return "too large";
        if (m.code.code.length > 12000) return "too many instructions";
        // ADR-003 S5: the VM emulates monitors with a WeakHashMap<Object,ReentrantLock>. That
        // keys on equals/hashCode rather than identity, does not exclude a plain Java
        // synchronized block on the same object, and makes Object.wait/notify throw
        // IllegalMonitorStateException. None of the three is fixable from pure Java, so the
        // capability belongs to the native backend, which uses real JNI monitors.
        // ADR-003 S9: signature-polymorphic calls are refused by both backends, so there is no
        // alternative to point at; the method has to stay bytecode.
        return bodyReason(cf, m);
    }

    private static final String MONITOR_REASON =
            "uses monitors; the VM backend's lock emulation is not JVM-equivalent, use the native backend";

    /** Both body-level gates in one decode pass. Decoding instead of scanning raw bytes matters
     *  here: a monitorenter opcode or a methodref index can appear inside another instruction's
     *  operands, and a byte scan would reject a method that never touches a monitor. */
    private static String bodyReason(ClassFile cf, ClassFile.Member m) {
        if ((m.access & ClassFile.ACC_SYNCHRONIZED) != 0) return MONITOR_REASON;
        for (Bytecode.Insn in : Bytecode.decode(m.code.code).insns) {
            if (in.op == 0xC2 || in.op == 0xC3) return MONITOR_REASON;
            if (in.op < 0xB6 || in.op > 0xB9) continue;
            Cp ref = cf.cp.get(in.a);
            if (ref.tag != Cp.METHODREF && ref.tag != Cp.IFACEMETHODREF) continue;
            Cp nt = cf.cp.get(ref.i2);
            String owner = cf.cp.get(cf.cp.get(ref.i1).i1).utf8Text();
            String name = cf.cp.get(nt.i1).utf8Text();
            if (SignaturePolymorphic.isCall(owner, name)) return SignaturePolymorphic.reason(owner, name);
        }
        return null;
    }

    // ---------------------------------------------------------------- stubs & bridges

    /** Execute checkcast in the original caller so access checks and JVM-generated
     * ClassCastException messages survive. A same-width static call preserves every
     * original PC, handler and StackMapTable entry, including skipped Java methods. */
    private static List<Map<String,Object>> lowerCheckedCasts(ClassFile cf,ClassFile.Member source,List<ClassFile.Member> helpers) {
        List<Map<String,Object>> records = new ArrayList<>();
        for (Bytecode.Insn in : Bytecode.decode(source.code.code).insns) {
            if (in.op != 0xc0) continue;
            String target = cf.cp.get(cf.cp.get(in.a).i1).utf8Text();
            String descriptor = "(Ljava/lang/Object;)" + (target.startsWith("[") ? target : "L"+target+";");
            String name = "__fvm_cast$"+helpers.size();
            while (hasMethodName(cf,helpers,name)) name += "$";
            ClassFile.Member helper = new ClassFile.Member();
            helper.access = (cf.isInterface() ? ClassFile.ACC_PUBLIC : ClassFile.ACC_PRIVATE) | ClassFile.ACC_STATIC | ACC_SYNTHETIC;
            helper.nameIdx = cf.addUtf8(name); helper.descIdx = cf.addUtf8(descriptor);
            helper.code = new ClassFile.CodeAttr(); helper.code.maxStack=1; helper.code.maxLocals=1;
            helper.code.code = new byte[]{0x2a,(byte)0xc0,(byte)(in.a>>>8),(byte)in.a,(byte)0xb0};
            helper.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"),new byte[0],"Code")); helpers.add(helper);
            int ref = cf.addMemberRef(cf.isInterface() ? Cp.IFACEMETHODREF : Cp.METHODREF,cf.thisClass,helper.nameIdx,helper.descIdx);
            source.code.code[in.pc]=(byte)0xb8;source.code.code[in.pc+1]=(byte)(ref>>>8);source.code.code[in.pc+2]=(byte)ref;
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("source",cf.className()+"#"+source.name(cf)+"#"+source.desc(cf));row.put("pc",in.pc);row.put("opcode",0xc0);
            row.put("bridge",cf.className()+"#"+name+"#"+descriptor);row.put("execution","java-original-caller-single-op");
            row.put("codeSha256",net.allenpixel.obfuscator.nativetool.contract.ConversionReport.hash(helper.code.code));records.add(row);
        }
        return records;
    }
    private static boolean hasMethodName(ClassFile cf,List<ClassFile.Member> pending,String name) {
        for (ClassFile.Member m:cf.methods)if(m.name(cf).equals(name))return true;
        for (ClassFile.Member m:pending)if(m.name(cf).equals(name))return true;
        return false;
    }

    /** Choose an existing, accessible class reference satisfying the member's
     * protected constraint. Inferred subtypes are not necessarily accessible to
     * this caller, even when they are verifier-assignable to the symbolic owner.
     * Replace the temporary site PC with the final cast before bridge deduplication. */
    private static void attachReceiverTypes(ClassFile cf, ClassFile.Member m, VmMethod vm) {
        // Lifter resolves every applicable invoke/field plan, not just erased sites.
        // Reuse that exact decision when replacing an erased bridge's temporary PC.
        for (String[] b : vm.erasedBridges) {
            if (!carriesReceiver(b)) continue;
            int siteId = Integer.parseInt(b[9]);
            BridgePlan site = vm.sites.stream().filter(p -> p.siteId == siteId).findFirst()
                    .orElseThrow(() -> new IllegalStateException("missing receiver site " + siteId));
            b[9] = site.receiverType;
        }
    }

    /** Erased bridge records that cast a receiver before the original opcode.
     *  Super/private calls keep their R9 caller receiver; constructors and static
     *  members have no receiver to re-establish. */
    private static boolean carriesReceiver(String[] b) {
        if (b[6].equals("getfield") || b[6].equals("putfield")) return true;
        if (!b[6].equals("method")) return false;
        int kind = Integer.parseInt(b[0]);
        return kind == Isa.CALL_VIRTUAL || kind == Isa.CALL_ITF;
    }

    private String addLookupBridge(ClassFile cf) {
        // Java 8 interfaces cannot have private methods. Their stubs stay Java (the
        // Native pass rejects interface owners), so lookup can execute directly there.
        if (cf.isInterface()) return null;
        String name = "v$lookup";
        Set<String> taken = new LinkedHashSet<>();
        for (ClassFile.Member m : cf.methods) taken.add(m.name(cf));
        while (taken.contains(name)) name += "$";
        String fieldName = "v$lkp";
        Set<String> takenFields = new LinkedHashSet<>();
        for (ClassFile.Member f : cf.fields) takenFields.add(f.name(cf));
        while (takenFields.contains(fieldName)) fieldName += "$";

        String lookupInternal = "java/lang/invoke/MethodHandles$Lookup";
        String lookupDesc = "L" + lookupInternal + ";";
        ClassFile.Member field = new ClassFile.Member();
        field.nameIdx = cf.addUtf8(fieldName);
        field.descIdx = cf.addUtf8(lookupDesc);
        field.access = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | 0x0040 | 0x1000; // VOLATILE | SYNTHETIC
        cf.fields.add(field);

        int fieldRef = cf.addMemberRef(Cp.FIELDREF, cf.thisClass, field.nameIdx, field.descIdx);
        int lookupCls = cf.addClassRef(cf.addUtf8(lookupInternal));
        Asm a = new Asm(cf);
        // 0: getstatic v$lkp  3: dup  4: ifnonnull +11 (->15)  7: pop
        // 8: invokestatic MethodHandles.lookup()  11: dup  12: putstatic v$lkp  15: areturn
        a.getstatic(fieldRef);
        a.op(Asm.DUP);
        a.op2(0xC7, 11); // ifnonnull +11 -> pc 15
        a.pop();
        a.invokestatic(a.cpMethodRef("java/lang/invoke/MethodHandles", "lookup", "()" + lookupDesc));
        a.op(Asm.DUP);
        a.putstatic(fieldRef);
        a.op(Asm.ARETURN);

        ClassFile.Member method = new ClassFile.Member();
        method.nameIdx = cf.addUtf8(name);
        method.descIdx = cf.addUtf8("()" + lookupDesc);
        method.access = ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ACC_SYNTHETIC;
        method.code = new ClassFile.CodeAttr();
        method.code.maxStack = 2;
        method.code.maxLocals = 0;
        method.code.code = a.toByteArray();
        if (cf.major >= 50) {
            // StackMapTable: 1 entry, same_locals_1_stack_item_frame (64 + 15 = 79), ITEM_Object(lookupCls)
            byte[] smt = new byte[]{
                0, 1,
                (byte) (64 + 15),
                7, (byte) ((lookupCls >> 8) & 0xFF), (byte) (lookupCls & 0xFF)
            };
            method.code.attributes.add(new ClassFile.Attr(cf.addUtf8("StackMapTable"), smt, "StackMapTable"));
        }
        method.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
        cf.methods.add(method);
        return name;
    }

    private void replaceWithStub(ClassFile cf, ClassFile.Member m, VmMethod vm, Renamer ren, String lookupBridge) {
        StubEmitter.Result res = StubEmitter.emit(cf, m, vm, ren, poolName, lookupBridge, frameMode);
        // ADR-006 §2.4: the receipt records the bytes actually assigned to m.code, so the caller
        // clones target.code.code after this returns and keeps feeding stubSha256 and codeId from it.
        m.code = res.code;
        // ClassWriter re-serializes Code from the model whenever an attribute is named "Code", so
        // the stale Attr.data is never read; the entry only has to exist for the attribute to be
        // written at all.
        boolean hasCodeAttr = false;
        for (ClassFile.Attr at : m.attributes) if ("Code".equals(at.name)) hasCodeAttr = true;
        if (!hasCodeAttr) m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
    }

    private void addBridges(ClassFile cf, List<VmMethod> vms) {
        // One bridge per distinct super target, named uniquely within the class. Lifter numbers
        // bridges per VmMethod, so the first super call in every converted method is "v$0";
        // keying the installed set on name+desc silently dropped the second bridge and left its
        // program calling the first method's target. Keying on the target alone is not enough
        // either, because two methods with the same name and descriptor are a ClassFormatError.
        Set<String> taken = new LinkedHashSet<>();
        for (ClassFile.Member m : cf.methods) taken.add(m.name(cf));
        Map<String, String[]> bridgeByTarget = new LinkedHashMap<>();
        int counter = 0;
        for (VmMethod vm : vms) {
            Map<String, String> names = new LinkedHashMap<>();
            for (String[] b : vm.superBridges) {
                String target = b[0] + "#" + b[1] + "#" + b[2];
                String previous = b[3];
                String[] first = bridgeByTarget.get(target);
                if (first == null) {
                    String name;
                    do { name = "v$" + counter++; } while (taken.contains(name));
                    taken.add(name);
                    b[3] = name;
                    bridgeByTarget.put(target, b);
                } else {
                    b[3] = first[3];
                }
                names.put(previous + "#" + b[2], b[3]);
            }
            // Resolve every constant exactly once against its original per-method name.
            // A final name can equal another bridge's old name (v$0 -> v$1 -> v$2).
            for (VmMethod.Const c : vm.consts) {
                if (c.kind != VmMethod.C_METHOD || c.i1 != Isa.CALL_SUPER) continue;
                String name = names.get(c.s2 + "#" + c.s3);
                if (name == null) throw new IllegalStateException("Missing super bridge: " + c.s2 + c.s3);
                c.s2 = name;
            }
        }
        for (String[] b : bridgeByTarget.values()) {
            int[] pk = Descriptor.paramKinds(b[2]);
            Asm a = new Asm(cf);
            int slot = 1;
            a.aload(0);
            for (int k : pk) {
                if (k == K_A) a.aload(slot);
                else if (k == 6) a.lload(slot);
                else if (k == 7) a.fload(slot);
                else if (k == 8) a.dload(slot);
                else a.iload(slot);
                slot += (k == 6 || k == 8) ? 2 : 1;
            }
            a.invokespecial(cf.addMemberRef(b.length > 4 && b[4].equals("interface") ? Cp.IFACEMETHODREF : Cp.METHODREF,
                    a.cpClass(b[0]), cf.addUtf8(b[1]), cf.addUtf8(b[2])));
            char ret = b[2].charAt(b[2].indexOf(')') + 1);
            switch (ret) {
                case 'V': a.op(Asm.VRETURN); break;
                case 'J': a.op(Asm.LRETURN); break;
                case 'F': a.op(Asm.FRETURN); break;
                case 'D': a.op(Asm.DRETURN); break;
                case 'L': case '[': a.op(Asm.ARETURN); break;
                default: a.op(Asm.IRETURN);
            }
            ClassFile.Member m = new ClassFile.Member();
            m.access = (cf.isInterface() ? ClassFile.ACC_PUBLIC : ClassFile.ACC_PRIVATE) | ACC_SYNTHETIC;
            m.nameIdx = cf.addUtf8(b[3]);
            m.descIdx = cf.addUtf8(b[2]);
            ClassFile.CodeAttr code = new ClassFile.CodeAttr();
            code.maxStack = slot + 2;
            code.maxLocals = slot;
            code.code = a.toByteArray();
            m.code = code;
            m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
            cf.methods.add(m);
        }
    }

    /** Descriptor kind for a reference. Package scope because StubEmitter encodes the same
     *  paramMap and must agree on which entries go to Frame.r rather than Frame.w. */
    static final int K_A = 9;

    /** Descriptor parameter split; package scope because TypedAdapterEmitter reuses the
     *  same parsing for adapter checkcast targets. */
    static List<String> splitParams(String desc) {
        List<String> out = new ArrayList<>();
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == 'L') { int e = desc.indexOf(';', i); out.add(desc.substring(i, e + 1)); i = e + 1; }
            else if (c == '[') {
                int j = i;
                while (desc.charAt(j) == '[') j++;
                if (desc.charAt(j) == 'L') { int e = desc.indexOf(';', j); out.add(desc.substring(i, e + 1)); i = e + 1; }
                else { out.add(desc.substring(i, j + 1)); i = j + 1; }
            } else { out.add(String.valueOf(c)); i++; }
        }
        return out;
    }

    private static String returnType(String desc) { return desc.substring(desc.indexOf(')') + 1); }

    private static int slotWidth(String type) {
        return type.equals("J") || type.equals("D") ? 2 : 1;
    }

    private static String internalOf(String fieldType) {
        if (fieldType.charAt(0) == 'L') return fieldType.substring(1, fieldType.length() - 1);
        return fieldType;
    }

    private static void emitLoad(Asm a, String type, int slot) {
        char c = type.charAt(0);
        if (c == 'L' || c == '[') a.aload(slot);
        else if (c == 'J') a.lload(slot);
        else if (c == 'F') a.fload(slot);
        else if (c == 'D') a.dload(slot);
        else a.iload(slot);
    }

    private static void emitReturn(Asm a, String type) {
        char c = type.charAt(0);
        if (c == 'V') a.op(Asm.VRETURN);
        else if (c == 'J') a.op(Asm.LRETURN);
        else if (c == 'F') a.op(Asm.FRETURN);
        else if (c == 'D') a.op(Asm.DRETURN);
        else if (c == 'L' || c == '[') a.op(Asm.ARETURN);
        else a.op(Asm.IRETURN);
    }

    /** Super/private invocation retains its caller constraint. Other sites use
     * the declaring-aware decision made before bridge deduplication. */
    private static String receiverCast(ClassFile cf, int origKind, String origOwner,
                                       String origName, String origDesc, String receiver, boolean field) {
        if (origKind == Isa.CALL_PRIVATE || origKind == Isa.CALL_SUPER) return cf.className();
        return receiver != null ? receiver : origOwner;
    }

    private static String emitErasedBridge(ClassFile cf, String[] b) {
        int origKind = Integer.parseInt(b[0]);
        String origOwner = b[1], origName = b[2], origDesc = b[3];
        String name = b[4], erasedDesc = b[5], op = b[6];
        // R8: original CP reference tag travels with the bridge metadata, so
        // an InterfaceMethodref call keeps its interface identity without
        // loading the (possibly missing) dependency to decide.
        boolean isIfaceRef = b.length > 7 && Integer.parseInt(b[7]) == Cp.IFACEMETHODREF;
        // Declaring-aware receiver selected by attachReceiverTypes;
        // null means it was unobtainable and the declaring-member fallback decides.
        String verifierRecv = b.length > 8 ? b[8] : null;
        Asm a = new Asm(cf);
        List<String> eParams = splitParams(erasedDesc);
        String eRet = returnType(erasedDesc);
        int slot = 0;
        if (op.equals("method")) {
            List<String> oParams = splitParams(origDesc);
            if (origKind == Isa.CALL_NEW) {
                a.newObject(a.cpClass(origOwner));
                a.op(Asm.DUP);
                for (int k = 0; k < oParams.size(); k++) {
                    emitLoad(a, eParams.get(k), slot);
                    slot += slotWidth(eParams.get(k));
                    String ot = oParams.get(k);
                    if (ot.charAt(0) == 'L' || ot.charAt(0) == '[') {
                        String oi = internalOf(ot);
                        if (!oi.equals(internalOf(eParams.get(k)))) a.checkcast(a.cpClass(oi));
                    }
                }
                a.invokespecial(cf.addMemberRef(Cp.METHODREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
                a.op(Asm.ARETURN);
            } else {
                boolean hasRecv = origKind != Isa.CALL_STATIC;
                if (hasRecv) {
                    a.aload(slot++);
                    a.checkcast(a.cpClass(receiverCast(cf, origKind, origOwner, origName, origDesc, verifierRecv, false)));
                }
                for (int k = 0; k < oParams.size(); k++) {
                    String et = eParams.get(hasRecv ? k + 1 : k);
                    emitLoad(a, et, slot);
                    slot += slotWidth(et);
                    String ot = oParams.get(k);
                    if ((ot.charAt(0) == 'L' || ot.charAt(0) == '[') && !ot.equals(et))
                        a.checkcast(a.cpClass(internalOf(ot)));
                }
                if (origKind == Isa.CALL_STATIC) {
                    int ref = cf.addMemberRef(isIfaceRef ? Cp.IFACEMETHODREF : Cp.METHODREF,
                            a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc));
                    a.invokestatic(ref);
                } else if (origKind == Isa.CALL_ITF) {
                    int slots = 1;
                    for (String t : oParams) slots += slotWidth(t);
                    a.invokeinterface(cf.addMemberRef(Cp.IFACEMETHODREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)), slots);
                } else if (origKind == Isa.CALL_VIRTUAL) {
                    a.invokevirtual(cf.addMemberRef(Cp.METHODREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
                } else {
                    int ref = cf.addMemberRef(isIfaceRef ? Cp.IFACEMETHODREF : Cp.METHODREF,
                            a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc));
                    a.invokespecial(ref);
                }
                emitReturn(a, eRet);
            }
        } else if (op.equals("getstatic")) {
            a.getstatic(cf.addMemberRef(Cp.FIELDREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
            emitReturn(a, eRet);
        } else if (op.equals("putstatic")) {
            emitLoad(a, eParams.get(0), 0);
            String ot = splitParams("(" + origDesc + ")V").get(0);
            if ((ot.charAt(0) == 'L' || ot.charAt(0) == '[') && !ot.equals(eParams.get(0)))
                a.checkcast(a.cpClass(internalOf(ot)));
            a.putstatic(cf.addMemberRef(Cp.FIELDREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
            a.op(Asm.VRETURN);
        } else if (op.equals("getfield")) {
            a.ldcClass(origOwner);
            a.pop();
            a.aload(0);
            // R10: reproduce the original verifier receiver so protected and
            // verifier checks see the exact original access context.
            a.checkcast(a.cpClass(receiverCast(cf, origKind, origOwner, origName, origDesc, verifierRecv, true)));
            a.getfield(cf.addMemberRef(Cp.FIELDREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
            emitReturn(a, eRet);
        } else if (op.equals("putfield")) {
            a.ldcClass(origOwner);
            a.pop();
            a.aload(0);
            a.checkcast(a.cpClass(receiverCast(cf, origKind, origOwner, origName, origDesc, verifierRecv, true)));
            emitLoad(a, eParams.get(1), 1);
            String ot = splitParams("(" + origDesc + ")V").get(0);
            if ((ot.charAt(0) == 'L' || ot.charAt(0) == '[') && !ot.equals(eParams.get(1)))
                a.checkcast(a.cpClass(internalOf(ot)));
            a.putfield(cf.addMemberRef(Cp.FIELDREF, a.cpClass(origOwner), cf.addUtf8(origName), cf.addUtf8(origDesc)));
            a.op(Asm.VRETURN);
        } else throw new IllegalStateException("bad bridge op " + op);
        ClassFile.Member m = new ClassFile.Member();
        m.access = (cf.isInterface() ? ClassFile.ACC_PUBLIC : ClassFile.ACC_PRIVATE)
                | ClassFile.ACC_STATIC | ACC_SYNTHETIC;
        m.nameIdx = cf.addUtf8(name);
        m.descIdx = cf.addUtf8(erasedDesc);
        ClassFile.CodeAttr code = new ClassFile.CodeAttr();
        int locals = 0;
        for (String t : eParams) locals += slotWidth(t);
        code.maxStack = locals + 4;
        code.maxLocals = locals;
        code.code = a.toByteArray();
        m.code = code;
        m.attributes.add(new ClassFile.Attr(cf.addUtf8("Code"), new byte[0], "Code"));
        cf.methods.add(m);
        return net.allenpixel.obfuscator.nativetool.contract.ConversionReport.hash(code.code);
    }

    /** R6: erased caller bridges for optional dependencies. Each distinct
     *  (kind, owner, name, desc, ref tag, receiver type) gets one static bridge in
     *  the caller with missing refs erased to Object (same arity/kind family). The
     *  bridge body performs the exact opcode, so resolution stays lazy like plain
     *  JVM and the VM's MethodType never eagerly loads the missing type. */
    private List<Map<String, Object>> addErasedBridges(ClassFile cf, List<VmMethod> vms) {
        // R7: retarget by recorded const index, never by name scan: a user
        // method literally named c$0 must never be touched. R8: the original
        // CP reference tag is part of the identity, so an InterfaceMethodref
        // call keeps its interface identity in the helper body. R10: the
        // reconstructed receiver type is part of the identity too, so two
        // sites sharing a target but not a verifier receiver shape get their
        // own bridge instead of one shared (and for one of them wrong) cast.
        Set<String> taken = new LinkedHashSet<>();
        for (ClassFile.Member m : cf.methods) taken.add(m.name(cf));
        Map<String, String[]> byTarget = new LinkedHashMap<>();
        Map<String, List<String>> users = new LinkedHashMap<>();
        int counter = 0;
        for (VmMethod vm : vms) {
            String vmId = vm.owner + "#" + vm.name + "#" + vm.desc;
            for (String[] b : vm.erasedBridges) {
                String key = b[0] + "|" + b[1] + "#" + b[2] + "#" + b[3] + "#" + b[7]
                        + "#" + (b[9] == null ? "" : b[9]);
                String[] first = byTarget.get(key);
                int cpIdx = Integer.parseInt(b[8]);
                VmMethod.Const c = vm.consts.get(cpIdx);
                if (first == null) {
                    String name;
                    do { name = "b$" + counter++; } while (taken.contains(name));
                    taken.add(name);
                    String[] rec = new String[]{b[0], b[1], b[2], b[3], name, b[5], b[6], b[7], b[9]};
                    byTarget.put(key, rec);
                    users.put(key, new ArrayList<>(List.of(vmId)));
                    c.s2 = name;
                } else {
                    c.s2 = first[4];
                    List<String> u = users.get(key);
                    if (!u.contains(vmId)) u.add(vmId);
                }
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, String[]> e : byTarget.entrySet()) {
            String[] b = e.getValue();
            String codeHash = emitErasedBridge(cf, b);
            String bridgeId = cf.className() + "#" + b[4] + "#" + b[5];
            for (String user : users.get(e.getKey())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("source", user);
                row.put("bridge", bridgeId);
                row.put("execution", "java-original-caller-erased-bridge");
                row.put("codeSha256", codeHash);
                rows.add(row);
            }
        }
        return rows;
    }

    // ---------------------------------------------------------------- annotations

    static boolean hasAnnotation(ClassFile cf, List<ClassFile.Attr> attrs, String desc) {
        for (ClassFile.Attr a : attrs) {
            if (!"RuntimeVisibleAnnotations".equals(a.name) && !"RuntimeInvisibleAnnotations".equals(a.name)) continue;
            if (annotationsContain(cf, a.data, desc)) return true;
        }
        return false;
    }

    private static boolean annotationsContain(ClassFile cf, byte[] d, String desc) {
        try {
            int p = 0;
            int count = g2(d, p); p += 2;
            for (int i = 0; i < count; i++) {
                int typeIdx = g2(d, p); p += 2;
                Cp t = cf.cp.get(typeIdx);
                // type_index is a CONSTANT_Class entry
                String type = (t.tag == Cp.CLASS ? cf.cp.get(t.i1) : t).utf8Text();
                int pairs = g2(d, p); p += 2;
                for (int k = 0; k < pairs; k++) {
                    p += 2;
                    p = skipElementValue(d, p);
                    if (p < 0) return false;
                }
                if (type.equals(desc)) return true;
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    private static int skipElementValue(byte[] d, int p) {
        if (p >= d.length) return -1;
        char tag = (char) (d[p] & 0xFF);
        p++;
        switch (tag) {
            case 'B': case 'C': case 'D': case 'F': case 'I': case 'J': case 'S': case 'Z': case 's': case 'c':
                return p + 2;
            case 'e': return p + 4;
            case '@': return skipAnnotation(d, p);
            case '[': {
                int n = g2(d, p); p += 2;
                for (int i = 0; i < n; i++) { p = skipElementValue(d, p); if (p < 0) return -1; }
                return p;
            }
            default: return -1;
        }
    }

    private static int skipAnnotation(byte[] d, int p) {
        p += 2;
        int pairs = g2(d, p); p += 2;
        for (int i = 0; i < pairs; i++) {
            p += 2;
            p = skipElementValue(d, p);
            if (p < 0) return -1;
        }
        return p;
    }

    private static int g2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }

    // ---------------------------------------------------------------- resources

    static Map<String, byte[]> runtimeClasses() throws Exception {
        Map<String, byte[]> out = new LinkedHashMap<>();
        java.io.File self = new java.io.File(VmRewriter.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (JarFile jar = new JarFile(self)) {
            Enumeration<JarEntry> en = jar.entries();
            String prefix = "vmrt/loader-classes/";
            while (en.hasMoreElements()) {
                JarEntry e = en.nextElement();
                if (e.getName().startsWith(prefix) && e.getName().endsWith(".class")) {
                    try (InputStream in = jar.getInputStream(e)) {
                        out.put(e.getName().substring(prefix.length()), readAll(in));
                    }
                }
            }
        }
        for (String need : new String[]{"net/allenpixel/obfuscator/vmrt/VM.class", "net/allenpixel/obfuscator/vmrt/Frame.class",
                "net/allenpixel/obfuscator/vmrt/Pool.class", "net/allenpixel/obfuscator/vmrt/Isa.class",
                "net/allenpixel/obfuscator/vmrt/FrameArena.class", "net/allenpixel/obfuscator/vmrt/Frames.class",
                "net/allenpixel/obfuscator/vmrt/RuntimeAbi.class", "net/allenpixel/obfuscator/vmrt/SiteSpec.class",
                "net/allenpixel/obfuscator/vmrt/AdapterEntry.class", "net/allenpixel/obfuscator/vmrt/ProgramState.class"}) {
            if (!out.containsKey(need)) throw new IllegalStateException("missing runtime resource: " + need);
        }
        return out;
    }

    /** One receipt per dynamic site: stable identity from the input class plus the
     *  generated half the runtime will validate. Legacy routing is explicit, not implied. */
    private static void collectSites(Result result, VmMethod vm) {
        String method = vm.owner + "#" + vm.name + "#" + vm.desc;
        for (BridgePlan p : vm.sites) {
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("method", method);
            row.put("inputClassSha256", vm.inputHash);
            row.put("siteId", p.siteId);
            row.put("originalPc", p.originalPc());
            row.put("opcode", p.opcode);
            row.put("refTag", p.refTag);
            row.put("callKind", p.callKind);
            row.put("opVpc", p.opVpc);
            row.put("vmOpcode", p.vmOpcode);
            row.put("constIndex", p.constIndex);
            row.put("targetOwner", p.targetOwner);
            row.put("targetName", p.targetName);
            row.put("targetDesc", p.targetDesc);
            row.put("targetPresent", p.targetPresent);
            row.put("receiverType", p.receiverType);
            row.put("receiverBasis", p.receiverBasis);
            row.put("route", p.typed() ? "typed" : "legacy");
            row.put("routeReason", p.routeReason);
            row.put("adapterName", p.adapterName);
            row.put("adapterDesc", p.adapterDesc);
            row.put("adapterBodyHash", p.adapterBodyHash);
            row.put("erasedBridge", p.erasedBridge);
            row.put("dstReg", p.dstReg);
            row.put("dstKind", p.dstKind);
            List<Map<String,Object>> inputs = new ArrayList<>();
            for (int k = 0; k < p.inputPacked.length; k++) {
                Map<String,Object> in = new LinkedHashMap<>();
                in.put("register", p.inputPacked[k] >>> 1);
                in.put("kind", p.inputKinds[k]);
                inputs.add(in);
            }
            row.put("inputs", inputs);
            result.sites.add(row);
        }
    }

    private static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder b = new StringBuilder(digest.length * 2);
            for (byte x : digest) b.append(String.format("%02x", x & 0xFF));
            return b.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private static String randIdent(Random rnd, int min, int max) {
        int len = min + rnd.nextInt(max - min + 1);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < len; i++) {
            int c = rnd.nextInt(26);
            b.append((char) ('a' + c));
        }
        return b.toString();
    }
}
