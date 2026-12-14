package net.allenpixel.obfuscator.nativetool.rewrite;

import net.allenpixel.obfuscator.nativetool.classfile.Cp;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;
import net.allenpixel.obfuscator.nativetool.serialize.Conversion;
import net.allenpixel.obfuscator.nativetool.serialize.Serializer;
import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard;
import net.allenpixel.obfuscator.nativetool.classfile.MultiReleaseClasses;
import net.allenpixel.obfuscator.nativeaot.DirectCBackend;
import net.allenpixel.obfuscator.nativeaot.DirectNativeMode;
import net.allenpixel.obfuscator.nativevm.NativeVmBackend;
import net.allenpixel.obfuscator.nativevm.NativeVmProgram;
import net.allenpixel.protectir.analysis.IrVerifier;
import net.allenpixel.protectir.backend.CompiledMethod;
import net.allenpixel.protectir.backend.VerifiedIr;
import net.allenpixel.protectir.frontend.BytecodeToIr;
import net.allenpixel.protectir.model.IrMethod;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

/**
 * Reads the input jar, selects and converts methods to ACC_NATIVE, rebuilds clinit
 * (straight-line: ldc_w class; invokestatic NativeLoader.registerNatives0; [invokestatic
 * clinit proxy]; return — no branch targets, so no StackMapTable is needed), and writes
 * the output jar. Loader classes and the native blob are added later by {@link #addToJar}.
 */
public final class JarRewriter {
    public static final String LOADER_PKG = "net/allenpixel/obfuscator/nativeloader";
    private static final int ACC_BRIDGE = 0x0040, ACC_SYNTHETIC = 0x1000;
    private NativeLoaderRenamer loaderRenamer;

    public static final class Stats {
        public int classesScanned, classesConverted, methodsConverted;
        public final List<String> skipReasons = new ArrayList<>();
    }

    private final Conversion conv = new Conversion();
    private final List<CEmitter.ClassRec> classRecs = new ArrayList<>();
    private final Stats stats = new Stats();
    private final java.util.Set<String> selected;
    private final java.util.Set<String> nativeVmSelected = new java.util.LinkedHashSet<>();
    private final java.util.Set<String> skipClasses;   // e.g. lira-vm injected classes
    private final java.util.Set<String> autoAllClasses; // nativize every eligible method of these classes
    private final java.util.Set<String> forceClinitPrefix; // classes needing loader init despite no natives
    private final java.util.Set<String> javaOnlyClasses; // exact injected lifecycle identities, after renaming
    private final java.util.Set<String> converted = new java.util.LinkedHashSet<>();
    private final Map<String,byte[]> originalBodies = new LinkedHashMap<>();
    private final Map<String,byte[]> loweredBodies = new LinkedHashMap<>();
    private final List<Map<String,Object>> semanticsBridges = new ArrayList<>();
    private final Map<String,String> inputClassHashes = new LinkedHashMap<>();
    private final Map<String,Map<String,Object>> autoMethods = new LinkedHashMap<>();
    private final DirectNativeMode nativeMode;
    private final long diversificationSeed;
    private final Map<Integer, String> directFunctions = new LinkedHashMap<>();
    private final java.util.Set<String> directMethods = new java.util.LinkedHashSet<>();
    private final List<NativeVmProgram> nativeVmPrograms = new ArrayList<>();
    private final java.util.Set<String> nativeVmMethods = new java.util.LinkedHashSet<>();
    private String inputSha256;

    public JarRewriter(java.util.Collection<String> selected) { this(selected, java.util.Collections.emptySet()); }

    public JarRewriter(java.util.Collection<String> selected, java.util.Set<String> skipClasses) {
        this(selected, skipClasses, java.util.Collections.emptySet(), java.util.Collections.emptySet());
    }

    public JarRewriter(java.util.Collection<String> selected, java.util.Set<String> skipClasses,
                       java.util.Set<String> autoAllClasses, java.util.Set<String> forceClinitPrefix) {
        this(selected, skipClasses, autoAllClasses, forceClinitPrefix, java.util.Collections.emptySet());
    }

    public JarRewriter(java.util.Collection<String> selected, java.util.Set<String> skipClasses,
                       java.util.Set<String> autoAllClasses, java.util.Set<String> forceClinitPrefix,
                       java.util.Set<String> javaOnlyClasses) {
        this(selected, skipClasses, autoAllClasses, forceClinitPrefix, javaOnlyClasses, DirectNativeMode.LEGACY, 0L);
    }

    public JarRewriter(java.util.Collection<String> selected, java.util.Set<String> skipClasses,
                       java.util.Set<String> autoAllClasses, java.util.Set<String> forceClinitPrefix,
                       java.util.Set<String> javaOnlyClasses, DirectNativeMode nativeMode, long diversificationSeed) {
        this.selected = new java.util.LinkedHashSet<>(selected);
        this.skipClasses = new java.util.LinkedHashSet<>(skipClasses);
        this.autoAllClasses = new java.util.LinkedHashSet<>(autoAllClasses);
        this.forceClinitPrefix = new java.util.LinkedHashSet<>(forceClinitPrefix);
        this.javaOnlyClasses = new java.util.LinkedHashSet<>(javaOnlyClasses);
        this.nativeMode = nativeMode == null ? DirectNativeMode.LEGACY : nativeMode;
        this.diversificationSeed = diversificationSeed;
    }
    /** Adds explicit Tier 2 Native Register VM selections to co-exist in the same native library. */
    public JarRewriter withNativeVmSelected(java.util.Collection<String> nvmSelected) {
        if (nvmSelected != null) {
            for (String id : nvmSelected) {
                if (this.selected.contains(id)) {
                    throw new CapabilityRejected("selection", "native", id, "SELECTION_CONFLICT",
                            "Method selected in both --select and --native-vm-select: " + id);
                }
                this.nativeVmSelected.add(id);
                this.selected.add(id);
            }
        }
        return this;
    }
    public java.util.Set<String> converted() { return java.util.Collections.unmodifiableSet(converted); }
    public java.util.Set<String> directMethods() { return java.util.Collections.unmodifiableSet(directMethods); }
    public java.util.Set<String> nativeVmMethods() { return java.util.Collections.unmodifiableSet(nativeVmMethods); }
    public List<NativeVmProgram> nativeVmPrograms() { return java.util.Collections.unmodifiableList(nativeVmPrograms); }
    public Map<Integer, String> directFunctions() { return java.util.Collections.unmodifiableMap(directFunctions); }
    public DirectNativeMode nativeMode() { return nativeMode; }
    public Map<String,byte[]> originalBodies() { return java.util.Collections.unmodifiableMap(originalBodies); }
    public Map<String,byte[]> loweredBodies() { return java.util.Collections.unmodifiableMap(loweredBodies); }
    public List<Map<String,Object>> semanticsBridges() { return java.util.Collections.unmodifiableList(semanticsBridges); }
    public Map<String,String> inputClassHashes() { return java.util.Collections.unmodifiableMap(inputClassHashes); }
    public java.util.Collection<Map<String,Object>> autoMethods() { return java.util.Collections.unmodifiableCollection(autoMethods.values()); }
    public String inputSha256() { return inputSha256; }

    public Stats stats() { return stats; }
    public Conversion conversion() { return conv; }
    public List<CEmitter.ClassRec> classRecs() { return classRecs; }

    public void run(String inJar, String outJar) throws Exception {
        try (BytecodeGuard.Scope scope = BytecodeGuard.input(inJar)) { runVerified(inJar, outJar); }
    }
    public JarRewriter withLoaderRenamer(NativeLoaderRenamer renamer) {
        this.loaderRenamer = renamer;
        return this;
    }

    public NativeLoaderRenamer loaderRenamer() {
        return loaderRenamer;
    }

    private void runVerified(String inJar, String outJar) throws Exception {
        inputSha256 = net.allenpixel.obfuscator.nativetool.contract.ConversionReport.hash(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(inJar)));
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (JarFile jf = new JarFile(inJar)) {
            MultiReleaseClasses multiRelease = new MultiReleaseClasses(jf);
            multiRelease.verifySelection(selected, "native");
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                if (je.isDirectory()) { out.put(je.getName(), new byte[0]); continue; }
                byte[] data = readAll(jf.getInputStream(je));
                String n = je.getName();
                if (n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA"))) continue;
                if (n.endsWith(".class") && !n.startsWith(LOADER_PKG + "/")
                        && !MultiReleaseClasses.isVersionPath(n)) {
                    ClassFile cf = ClassReader.parse(data);
                    inputClassHashes.put(cf.className(),net.allenpixel.obfuscator.nativetool.contract.ConversionReport.hash(data));
                    stats.classesScanned++;
                    boolean remapped = loaderRenamer != null && loaderRenamer.remapReferences(cf);
                    CEmitter.ClassRec rec = multiRelease.hasVersion(cf.className()) ? null : process(cf);
                    if (rec != null && loaderRenamer != null) {
                        remapped |= loaderRenamer.remapReferences(cf);
                    }
                    if (rec != null || remapped) {
                        if (rec != null) stats.classesConverted++;
                        data = net.allenpixel.obfuscator.nativetool.classfile.ClassWriter.write(cf);
                    }
                }
                out.put(n, data);
            }
        }
        java.util.Set<String> missing = new java.util.LinkedHashSet<>(selected); missing.removeAll(converted);
        if (!missing.isEmpty()) throw new CapabilityRejected("selection","native",missing.iterator().next(),"SELECTION_UNMATCHED","Unconverted selections: " + missing);
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(outJar))) {
            for (Map.Entry<String, byte[]> e : out.entrySet()) {
                jos.putNextEntry(new JarEntry(e.getKey()));
                jos.write(e.getValue());
                jos.closeEntry();
            }
        }
    }

    /** Adds post-compile artifacts (loader classes and the packed native blob) into the jar. */
    public static void addToJar(String jar, Map<String, byte[]> extra) throws Exception {
        Map<String, byte[]> all = new LinkedHashMap<>();
        try (JarFile jf = new JarFile(jar)) {
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry je = en.nextElement();
                if (!je.isDirectory()) all.put(je.getName(), readAll(jf.getInputStream(je)));
            }
        }
        all.putAll(extra);
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jar))) {
            for (Map.Entry<String, byte[]> e : all.entrySet()) {
                jos.putNextEntry(new JarEntry(e.getKey()));
                jos.write(e.getValue());
                jos.closeEntry();
            }
        }
    }

    private CEmitter.ClassRec process(ClassFile cf) throws Exception {
        String name = cf.className();
        if (skipClasses.contains(name) && !autoAllClasses.contains(name) && !javaOnlyClasses.contains(name)) return null;
        boolean auto = autoAllClasses.contains(name);
        if (!auto && selected.stream().noneMatch(s -> s.startsWith(name + "#"))) return null;
        if (auto) for (ClassFile.Member m : cf.methods) {
            String identity = name + "#" + m.name(cf) + "#" + m.desc(cf);
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("resolved",identity); row.put("inputClassSha256",inputClassHashes.get(name));
            row.put("inputBinding","native-pass-input"); row.put("status","incomplete"); row.put("eligible",null);
            row.put("converted",false); row.put("reasonCode","ABORTED_BY_FAILURE");
            autoMethods.put(identity,row);
        }
        // Lifecycle helpers must not acquire another fixed-size C interpreter frame.
        // Reject explicit requests before lowering or writing any candidate bytes.
        if (javaOnlyClasses.contains(name)) {
            String explicit = selected.stream().filter(s -> s.startsWith(name + "#")).findFirst().orElse(null);
            if (explicit != null) throw new CapabilityRejected("native", explicit, "JAVA_ONLY_FRAME_LIFECYCLE",
                    "arena lifecycle requires JVM execution: " + explicit);
            for (ClassFile.Member m : cf.methods) {
                String identity = name + "#" + m.name(cf) + "#" + m.desc(cf);
                String reason = eligible(cf,m) ? "JAVA_ONLY_FRAME_LIFECYCLE" : "INELIGIBLE_MEMBER";
                stats.skipReasons.add(identity + ": " + reason);
                autoState(identity,false,reason);
            }
            return null;
        }
        // Runtime auto-selection also contains Pool, a Java interface. Interfaces
        // have no eligible native bodies; preserve them while retaining explicit
        // selection diagnostics instead of aborting the whole runtime conversion.
        if (cf.isInterface() && auto && selected.stream().noneMatch(s -> s.startsWith(name + "#"))) {
            for (ClassFile.Member m : cf.methods) autoState(name+"#"+m.name(cf)+"#"+m.desc(cf),false,"UNSUPPORTED_OWNER");
            return null;
        }
        if (cf.isInterface() || name.startsWith(LOADER_PKG)) throw new CapabilityRejected("native",selected.stream().filter(s -> s.startsWith(name+"#")).findFirst().orElse(name),"UNSUPPORTED_OWNER","Unsupported native owner: " + name);
        java.util.Set<String> supported = new java.util.LinkedHashSet<>();
        Map<String,byte[]> sourceBodies = new LinkedHashMap<>();
        boolean strictAuto = auto && nativeMode.isRequired();
        for (ClassFile.Member m : cf.methods) {
            String identity = name + "#" + m.name(cf) + "#" + m.desc(cf);
            if ((!auto && !selected.contains(identity)) || !eligible(cf,m)) continue;
            try { BytecodeGuard.verify(cf,m,"native"); }
            catch (CapabilityRejected e) { if (selected.contains(identity)) throw e; else continue; }
            if (strictAuto && !selected.contains(identity)) {
                if (canLowerStrictIr(cf, m, nativeMode.isNativeVm())) {
                    supported.add(identity); sourceBodies.put(identity, m.code.code.clone());
                }
            } else if (new Serializer(new Conversion(),cf.cp.size()).scan(cf,m,m.code) == null) {
                supported.add(identity); sourceBodies.put(identity,m.code.code.clone());
            }
        }
        byte[] preLowerBytes = strictAuto && !supported.isEmpty()
                ? net.allenpixel.obfuscator.nativetool.classfile.ClassWriter.write(cf) : null;
        List<Map<String,Object>> bridges = NativeSemantics.lower(cf, supported);
        if (strictAuto && preLowerBytes != null) {
            java.util.Set<String> pruned = new java.util.LinkedHashSet<>();
            for (ClassFile.Member m : cf.methods) {
                String identity = name + "#" + m.name(cf) + "#" + m.desc(cf);
                if (!supported.contains(identity) || selected.contains(identity)) continue;
                if (!canLowerStrictIr(cf, m, nativeMode.isNativeVm())) pruned.add(identity);
            }
            if (!pruned.isEmpty()) {
                supported.removeAll(pruned);
                ClassFile restored = ClassReader.parse(preLowerBytes);
                cf.cp.clear(); cf.cp.addAll(restored.cp);
                cf.methods.clear(); cf.methods.addAll(restored.methods);
                cf.thisClass = restored.thisClass; cf.superClass = restored.superClass; cf.interfaces = restored.interfaces;
                bridges = NativeSemantics.lower(cf, supported);
            }
        }
        semanticsBridges.addAll(bridges);
        Serializer ser = new Serializer(conv, cf.cp.size());
        CEmitter.ClassRec rec = new CEmitter.ClassRec();
        rec.nameStr = conv.str.add(cf.utfOfClass(cf.thisClass));
        for (ClassFile.Member m : cf.methods) {
            String identity = name + "#" + m.name(cf) + "#" + m.desc(cf);
            if (!auto && !selected.contains(identity)) continue;
            if (!eligible(cf, m)) {
                if (selected.contains(identity)) throw new CapabilityRejected("native",identity,"INELIGIBLE_MEMBER","Ineligible selection: " + identity);
                stats.skipReasons.add(identity + ": INELIGIBLE_MEMBER");
                autoState(identity,false,"INELIGIBLE_MEMBER");
                continue;
            }
            int def = ser.nextDefIndex();
            try { BytecodeGuard.verify(cf, m, "native"); }
            catch (CapabilityRejected e) {
                if (selected.contains(identity)) throw e;
                stats.skipReasons.add(identity + ": " + e.code + ": " + e.getMessage());
                autoState(identity,false,e.code);
                continue;
            }
            boolean loweredViaIr = false;
            boolean forceNativeVm = nativeVmSelected.contains(identity);
            if (forceNativeVm || nativeMode != DirectNativeMode.LEGACY) {
                boolean useNativeVm = forceNativeVm || nativeMode.isNativeVm();
                boolean strictIr = forceNativeVm || nativeMode.isRequired();
                try {
                    IrMethod ir = BytecodeToIr.lift(cf, m);
                    VerifiedIr verified = IrVerifier.verify(ir);
                    CompiledMethod compiled;
                    if (useNativeVm) {
                        NativeVmBackend vmBackend = new NativeVmBackend(conv, def, diversificationSeed);
                        compiled = vmBackend.lower(verified);
                        nativeVmPrograms.add(vmBackend.lastProgram());
                        nativeVmMethods.add(identity);
                    } else {
                        DirectCBackend backend = new DirectCBackend(conv, def, diversificationSeed);
                        compiled = backend.lower(verified);
                        directMethods.add(identity);
                    }
                    int emptyBlobIdx = conv.codeBlobs.size();
                    conv.codeBlobs.add(new byte[0]);
                    int isStaticFlag = (m.access & ClassFile.ACC_STATIC) != 0 ? 1 : 0;
                    conv.methodDefs.add(new Integer[]{
                            conv.str.add(cf.utfOfClass(cf.thisClass)),
                            conv.str.add(cf.cp.get(m.nameIdx).utf),
                            conv.str.add(cf.cp.get(m.descIdx).utf),
                            isStaticFlag, emptyBlobIdx, 0, 0, 0, 0, 0
                    });
                    directFunctions.put(def, compiled.generatedCode);
                    loweredViaIr = true;
                } catch (CapabilityRejected e) {
                    if (strictIr) {
                        if (selected.contains(identity)) throw e;
                        stats.skipReasons.add(identity + ": " + e.code + ": " + e.getMessage());
                        autoState(identity, false, e.code);
                        continue;
                    }
                } catch (RuntimeException e) {
                    if (strictIr) {
                        String code = useNativeVm ? "NATIVE_VM_UNSUPPORTED" : "DIRECT_NATIVE_UNSUPPORTED";
                        if (selected.contains(identity)) {
                            throw new CapabilityRejected("native", identity, code, e.getMessage());
                        }
                        stats.skipReasons.add(identity + ": " + code + ": " + e.getMessage());
                        autoState(identity, false, code);
                        continue;
                    }
                }
            }
            if (!loweredViaIr) {
                String reason = ser.scan(cf, m, m.code);
                if (reason != null) {
                    if (selected.contains(identity)) throw new CapabilityRejected("native", identity, CapabilityRejected.codeFor(reason), reason);
                    stats.skipReasons.add(identity + ": " + CapabilityRejected.codeFor(reason) + ": " + reason);
                    autoState(identity,false,CapabilityRejected.codeFor(reason));
                    continue;
                }
            }
            Integer[] d = conv.methodDefs.get(def);
            rec.natives.add(new Integer[]{d[1], d[2], def});
            originalBodies.put(identity, sourceBodies.getOrDefault(identity,m.code.code).clone());
            loweredBodies.put(identity, m.code.code.clone());
            stripCode(m);
            if (!converted.add(identity)) throw new IllegalArgumentException("Duplicate selected method: " + identity);
            stats.methodsConverted++;
            autoState(identity,true,null);
        }
        if (rec.natives.isEmpty()) {
            if (forceClinitPrefix.contains(name)) {
                // no natives of its own, but its clinit calls native VM runtime methods —
                // the loader must initialize first
                ClassFile.Member clinit = findClinit(cf);
                if (clinit == null) throw new IllegalArgumentException("force-clinit target missing: " + name);
                ClinitPrefix.insert(clinit.code, cf.thisClass, registerLoaderRef(cf));
            }
            return null;
        }
        rec.remapBase = conv.remaps.size();
        conv.remaps.addAll(ser.remap);
        ClassFile.Member clinit = findClinit(cf);
        if (clinit == null) {
            clinit = new ClassFile.Member(); clinit.access = ClassFile.ACC_STATIC;
            clinit.nameIdx = cf.addUtf8("<clinit>"); clinit.descIdx = cf.addUtf8("()V");
            cf.methods.add(clinit);
            rebuildClinit(cf, clinit, registerLoaderRef(cf), -1);
        } else {
            if (clinit.code == null) throw new IllegalArgumentException("clinit missing Code: " + name);
            ClinitPrefix.insert(clinit.code, cf.thisClass, registerLoaderRef(cf));
        }
        classRecs.add(rec);
        return rec;
    }
    private void autoState(String identity,boolean converted,String reason) {
        Map<String,Object> row = autoMethods.get(identity);
        if (row == null) return; // generated semantics helpers are not original auto candidates
        row.put("status",converted ? "converted" : "rejected"); row.put("eligible",converted);
        row.put("converted",converted); row.put("reasonCode",reason);
    }

    private void rebuildClinit(ClassFile cf, ClassFile.Member clinit, int mref, int proxyRef) {
        ByteArrayOutputStream code = new ByteArrayOutputStream(12);
        code.write(0x13); code.write((cf.thisClass >> 8) & 0xFF); code.write(cf.thisClass & 0xFF);
        code.write(0xB8); code.write((mref >> 8) & 0xFF); code.write(mref & 0xFF);
        if (proxyRef > 0) { code.write(0xB8); code.write((proxyRef >> 8) & 0xFF); code.write(proxyRef & 0xFF); }
        code.write(0xB1);
        ClassFile.CodeAttr c = new ClassFile.CodeAttr();
        c.maxStack = 2;
        c.maxLocals = 0;
        c.code = code.toByteArray();
        clinit.code = c;
        int codeName = cf.addUtf8("Code");
        clinit.attributes.clear();
        clinit.attributes.add(new ClassFile.Attr(codeName, new byte[0], "Code"));
    }

    private boolean eligible(ClassFile cf, ClassFile.Member m) {
        if (m.code == null) return false;
        String n = m.name(cf);
        if (n.equals("<init>") || n.equals("<clinit>")) return false;
        int a = m.access;
        if ((a & (ClassFile.ACC_NATIVE | ClassFile.ACC_ABSTRACT | ACC_BRIDGE | ACC_SYNTHETIC)) != 0) return false;
        if (m.code.maxStack > 254 || m.code.maxLocals > 254) return false;
        return true;
    }

    private boolean canLowerStrictIr(ClassFile cf, ClassFile.Member m, boolean useNativeVm) {
        try {
            IrMethod ir = BytecodeToIr.lift(cf, m);
            VerifiedIr verified = IrVerifier.verify(ir);
            if (useNativeVm) {
                new NativeVmBackend(new Conversion(), 0, diversificationSeed).lower(verified);
            } else {
                DirectCBackend backend = new DirectCBackend(new Conversion(), 0, diversificationSeed);
                if (!backend.analyze(verified.method, null).supported) return false;
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private ClassFile.Member findClinit(ClassFile cf) {
        for (ClassFile.Member m : cf.methods) if (m.name(cf).equals("<clinit>")) return m;
        return null;
    }

    private int registerLoaderRef(ClassFile cf) {
        String loaderCls = loaderRenamer != null ? loaderRenamer.loaderClass : CEmitter.LOADER_CLASS;
        String regMethod = loaderRenamer != null ? loaderRenamer.mRegisterNatives0 : "registerNatives0";
        int cls = cf.addClassRef(cf.addUtf8(loaderCls));
        return cf.addMemberRef(Cp.METHODREF, cls, cf.addUtf8(regMethod), cf.addUtf8("(Ljava/lang/Class;)V"));
    }

    private static void stripCode(ClassFile.Member m) {
        m.access |= ClassFile.ACC_NATIVE;
        m.attributes.removeIf(a -> "Code".equals(a.name));
        m.code = null;
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }
}
