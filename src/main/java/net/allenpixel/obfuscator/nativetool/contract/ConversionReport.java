package net.allenpixel.obfuscator.nativetool.contract;

import net.allenpixel.obfuscator.nativetool.*;
import net.allenpixel.obfuscator.nativetool.classfile.*;
import net.allenpixel.obfuscator.nativetool.rewrite.JarRewriter;
import net.allenpixel.obfuscator.vmtool.VmRewriter;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.jar.*;

/** Actual transformation accounting plus a separate read of the packed candidate. */
public final class ConversionReport {
    public final Map<String,Object> root = new LinkedHashMap<>();
    private final List<Map<String,Object>> methods = new ArrayList<>();
    private final Map<String,String> actual = new LinkedHashMap<>();
    private final Path input, output, report;
    private final Map<String,byte[]> inputClasses = new HashMap<>();
    private Policy policy;
    private boolean ownsReport;
    private JarRewriter nativeStage;
    private VmRewriter.Result vmStage;
    public void nativeStage(JarRewriter stage,VmRewriter.Result vm) { nativeStage = stage; vmStage = vm; }
    public ConversionReport(Path input, Path output, Path report) throws Exception {
        this.input = input; this.output = output; this.report = report;
        root.put("schema", "lira-conversion/2");
        root.put("inputSha256", hash(Files.readAllBytes(input)));
        root.put("input", input.toString()); root.put("output", output.toString());
        root.put("methods", methods); root.put("status", "incomplete");
        root.put("profile", "legacy-validation-unbound");
        root.put("runtimeProtection", "not-evaluated"); root.put("fallback", false);
        try (JarFile jar = new JarFile(input.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry e = entries.nextElement();
                if (e.getName().endsWith(".class")) try (var stream = jar.getInputStream(e)) { inputClasses.put(e.getName(), stream.readAllBytes()); }
            }
        }
    }
    public void policy(Path path) throws Exception {
        policy = Policy.read(path, (String)root.get("inputSha256"));
        root.put("policySha256", hash(Files.readAllBytes(path))); root.put("profile", policy.profile);
    }
    public void profile(Path path) throws Exception {
        Map<String,Object> profile;
        try { profile = ProtectionProfile.read(path); }
        catch (IllegalArgumentException e) { throw new CapabilityRejected("policy","profile","<profile>","PROFILE_SCHEMA_INVALID",e.getMessage()); }
        if (policy == null || !policy.profile.equals(profile.get("policyProfile")))
            throw new CapabilityRejected("policy","profile","<profile>","PROFILE_POLICY_MISMATCH","Protection contract must match bound policy");
        root.put("protectionProfile", profile.get("id")); root.put("protectionProfileVersion", profile.get("version"));
        root.put("protectionProfileSha256", hash(Files.readAllBytes(path))); root.put("profileContractStatus", "passed");
    }
    public void rejection(CapabilityRejected error) {
        String reqMode = (String) root.get("nativeModeRequested");
        String backend = error.backend.equals("vm") ? "java-vm"
                : (error.backend.equals("native-vm") ? "native-vm"
                : (error.backend.equals("direct-native") ? "direct-native"
                : ("direct-required".equals(reqMode) ? "direct-native"
                : ("native-vm-required".equals(reqMode) ? "native-vm" : "legacy-native"))));
        Map<String,Object> target = methods.stream().filter(row -> error.identity.equals(row.get("resolved"))
                && backend.equals(row.get("requestedBackend"))).findFirst().orElse(null);
        if (target == null) { target = row(error.identity,error.identity,backend,false); methods.add(target); }
        markRejected(target,error);
    }
    private static void markRejected(Map<String,Object> row,CapabilityRejected error) {
        if (error.phase.equals("policy")) {
            row.put("policyCompliant",false); row.put("policyReasonCode",error.code);
            if ("rejected".equals(row.get("status")) && Boolean.FALSE.equals(row.get("eligible"))) return;
        }
        if (Boolean.TRUE.equals(row.get("converted"))) {
            row.put("candidateConverted",true); row.put("candidateBackend",row.get("actualBackend"));
        }
        row.put("status","rejected"); row.put("converted",false); row.put("phase",error.phase);
        row.put("actualBackend",null);
        if (error.phase.equals("eligibility")) row.put("eligible",false);
        row.put("reasonCode",error.code);
    }
    public void request(Selection selection, String backend) {
        selection.resolved.forEach((original,resolved) -> {
            methods.removeIf(row -> row.get("requested").equals(original) && row.get("requestedBackend").equals(backend));
            Map<String,Object> row = row(original, resolved, backend, true);
            row.put("resolution", "resolved");
            methods.add(row);
        });
    }
    public void requestFile(Path selection, String backend) throws Exception {
        Set<String> seen = new HashSet<>();
        for (String line : Files.readAllLines(selection)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#") || !seen.add(line)) continue;
            Map<String,Object> row = row(line, line, backend, true);
            row.put("resolution", "pending"); row.put("resolved", null);
            methods.add(row);
        }
    }
    private Map<String,Object> row(String original, String resolved, String backend, boolean explicit) {
        Map<String,Object> row = new LinkedHashMap<>();
        row.put("requested", original); row.put("resolved", resolved); row.put("requestedBackend", backend);
        row.put("selection", explicit ? "explicit" : "discovery");
        row.put("inputBinding","original-input");
        row.put("inputClassSha256", inputClasses.containsKey(resolved.split("#")[0]+".class") ? hash(inputClasses.get(resolved.split("#")[0]+".class")) : null);
        row.put("status", "incomplete"); row.put("eligible", null); row.put("converted", false);
        row.put("actualBackend", null); row.put("reasonCode", null);
        return row;
    }
    public void verify(Path candidate, VmRewriter.Result vm, JarRewriter nativePass) throws Exception {
        Set<String> natives = nativePass == null ? Set.of() : nativePass.converted();
        Set<String> generatedOwners=new LinkedHashSet<>();
        for(String id:natives)generatedOwners.add(id.split("#",2)[0]);
        if(vm!=null)for(String id:vm.stubs.keySet())generatedOwners.add(id.split("#",2)[0]);
        net.allenpixel.obfuscator.nativetool.classfile.BytecodeGuard.verifyCandidate(candidate,generatedOwners);
        if (vm != null) {
            for (String id : vm.stubs.keySet()) if (methods.stream().noneMatch(m -> id.equals(m.get("resolved")) && m.get("requestedBackend").equals("java-vm")))
                methods.add(row(id, id, "java-vm", false));
        }
        Set<String> auto = new HashSet<>();
        if (nativePass != null) for (Map<String,Object> row : nativePass.autoMethods()) auto.add((String)row.get("resolved"));
        String nativeBackendLabel = nativePass == null ? "legacy-native"
                : (nativePass.nativeMode() == net.allenpixel.obfuscator.nativeaot.DirectNativeMode.DIRECT_REQUIRED ? "direct-native"
                : (nativePass.nativeMode() == net.allenpixel.obfuscator.nativeaot.DirectNativeMode.NATIVE_VM_REQUIRED ? "native-vm" : "legacy-native"));
        for (String id : natives) if (methods.stream().noneMatch(m -> id.equals(m.get("resolved"))
                && (m.get("requestedBackend").equals("legacy-native")
                || m.get("requestedBackend").equals("direct-native")
                || m.get("requestedBackend").equals("native-vm")))) {
            String autoBackend = nativePass != null && nativePass.nativeVmMethods().contains(id) ? "native-vm"
                    : (nativePass != null && nativePass.directMethods().contains(id) ? "direct-native" : nativeBackendLabel);
            Map<String,Object> row = row(id,id,autoBackend,false);
            if (auto.contains(id)) row.put("selection","auto-runtime");
            methods.add(row);
        }
        try (JarFile jar = new JarFile(candidate.toFile())) {
            byte[] actualPool = null;
            if (vm != null && !vm.stubs.isEmpty()) {
                JarEntry pool = jar.getJarEntry(vm.poolClass + ".class");
                if (pool == null) throw new IllegalStateException("VM program pool missing");
                try (var stream = jar.getInputStream(pool)) { actualPool = stream.readAllBytes(); }
                verifyPool(vm, actualPool, nativePass);
            }
            for (Map<String,Object> row : methods) {
                if ("rejected".equals(row.get("status")) && !"explicit".equals(row.get("selection"))) continue;
                String resolved = (String)row.get("resolved");
                String[] id = resolved.split("#", -1);
                JarEntry entry = jar.getJarEntry(id[0] + ".class");
                if (entry == null) throw new IllegalStateException("Artifact owner missing: " + resolved);
                byte[] bytes;
                try (var stream = jar.getInputStream(entry)) { bytes = stream.readAllBytes(); }
                ClassFile cf = ClassReader.parse(bytes);
                ClassFile.Member m = cf.findMethod(id[1], id[2]);
                if (m == null) throw new IllegalStateException("Artifact method missing: " + resolved);
                boolean isNative = (m.access & ClassFile.ACC_NATIVE) != 0 && m.code == null
                        && m.attributes.stream().noneMatch(a -> a.name.equals("Code"));
                String backend = (String)row.get("requestedBackend");
                String effectiveBackend = backend;
                if (backend.equals("legacy-native") || backend.equals("direct-native") || backend.equals("native-vm")) {
                    if (!natives.contains(resolved) || !isNative) throw new IllegalStateException("Missing actual Native conversion: " + resolved);
                    boolean isDirect = nativePass != null && nativePass.directMethods().contains(resolved);
                    boolean isNativeVm = nativePass != null && nativePass.nativeVmMethods().contains(resolved);
                    if (backend.equals("direct-native") && !isDirect)
                        throw new IllegalStateException("Missing direct-native lowering: " + resolved);
                    if (backend.equals("native-vm") && !isNativeVm)
                        throw new IllegalStateException("Missing native-vm lowering: " + resolved);
                    effectiveBackend = isNativeVm ? "native-vm" : (isDirect ? "direct-native" : "legacy-native");
                    row.put("evidence", isNativeVm ? "ACC_NATIVE/no-Code/native-vm/registration"
                            : (isDirect ? "ACC_NATIVE/no-Code/direct-c-aot/registration" : "ACC_NATIVE/no-Code/registration"));
                    row.put("originalBodySha256", hash(nativePass.originalBodies().get(resolved)));
                    row.put("serializedBodySha256", hash(nativePass.loweredBodies().get(resolved)));
                    row.put("originalInputClassSha256",row.get("inputClassSha256"));
                    row.put("inputClassSha256",nativePass.inputClassHashes().get(id[0]));
                    row.put("inputBinding","native-pass-input");
                    if (auto.contains(resolved)) origin(row,vm,resolved);
                } else {
                    if (vm == null || !vm.stubs.containsKey(resolved)) throw new IllegalStateException("Missing actual VM conversion: " + resolved);
                    if (!(natives.contains(resolved) && isNative) && (m.code == null || !Arrays.equals(m.code.code, vm.stubs.get(resolved))))
                        throw new IllegalStateException("VM stub mismatch: " + resolved);
                    row.put("codeId", vm.codeIds.get(resolved)); row.put("poolClass", vm.poolClass);
                    row.put("poolSha256", hash(actualPool)); row.put("sourcePoolSha256", hash(vm.poolBytes));
                    row.put("stubSha256", hash(vm.stubs.get(resolved)));
                    row.put("nativeStub", natives.contains(resolved));
                    row.put("evidence", "exact-stub/program-pool/codeId");
                }
                row.put("eligible", true); row.put("converted", true); row.put("status", "converted");
                row.put("actualBackend", effectiveBackend); row.put("artifactClassSha256", hash(bytes));
                // A Native wrapper around a Java VM does not satisfy native-vm policy.
                actual.put((String)row.get("requested"), vm != null && vm.stubs.containsKey(resolved) ? "java-vm" : effectiveBackend);
            }
            if (nativePass != null && nativePass.classRecs().stream().mapToInt(r -> r.natives.size()).sum() != natives.size())
                throw new IllegalStateException("Native registration count mismatch");
            List<Map<String,Object>> bridges = new ArrayList<>();
            if (nativePass != null) bridges.addAll(nativePass.semanticsBridges());
            if (vm != null) bridges.addAll(vm.semanticsBridges);
            for (Map<String,Object> bridge : bridges) {
                String[] id = ((String)bridge.get("bridge")).split("#",-1);
                if (!natives.contains(bridge.get("source")) && (vm == null || !vm.stubs.containsKey(bridge.get("source"))))
                    throw new IllegalStateException("Bridge source was not converted");
                byte[] bytes;
                try (var stream = jar.getInputStream(jar.getJarEntry(id[0]+".class"))) { bytes = stream.readAllBytes(); }
                ClassFile cf = ClassReader.parse(bytes);
                ClassFile.Member helper = cf.findMethod(id[1],id[2]);
                if (helper == null || helper.code == null || (helper.access & ClassFile.ACC_NATIVE) != 0
                        || (helper.access & (ClassFile.ACC_STATIC | 0x1000)) != (ClassFile.ACC_STATIC | 0x1000)
                        || !hash(helper.code.code).equals(bridge.get("codeSha256")))
                    throw new IllegalStateException("JVM semantics bridge mismatch: "+bridge.get("bridge"));
            }
        }
        root.put("nativeSemanticsBridges", nativePass == null ? List.of() : nativePass.semanticsBridges());
        root.put("nativeLoaderContext",nativePass==null ? null : "single-artifact-and-loader/registration-checked");
        root.put("vmSemanticsBridges", vm == null ? List.of() : vm.semanticsBridges);
        root.put("vmResolutionContext", vm == null || vm.stubs.isEmpty() ? null : "original-caller-Lookup/explicit-Pool/ClassValue");
        collectNative(nativePass,vm);
        root.put("autoRuntimeRejected", nativePass == null ? List.of() : nativePass.stats().skipReasons);
        root.put("internalBodyCalls", false); root.put("synchronizedTargetCalls", "JVM-entry-only");
        counts();
        root.put("artifactSha256", hash(Files.readAllBytes(candidate)));
        if (policy != null) {
            if (!policy.profile.equals("legacy-validation") && !root.containsKey("protectionProfileSha256"))
                throw new CapabilityRejected("policy","profile","<profile>","PROFILE_REQUIRED","Protected/critical policy requires a fixed --profile contract");
            policy.verify(actual); root.put("policyStatus", "passed");
        }
        root.put("status", "validated-candidate");
        write();
    }
    private void counts() {
        root.put("requestedCount",methods.stream().filter(m -> m.get("selection").equals("explicit")).count());
        root.put("discoveryCount",methods.stream().filter(m -> m.get("selection").equals("discovery")).count());
        for (String status : List.of("converted","rejected","incomplete"))
            root.put(status+"Count",methods.stream().filter(m -> m.get("status").equals(status)).count());
    }
    private void collectNative(JarRewriter stage,VmRewriter.Result vm) {
        if (vm != null) {
            root.put("vmRuntimeOrigins",vm.runtimeOrigins); root.put("vmProgramPoolClass",vm.poolClass);
            root.put("vmProgramPoolSha256",vm.poolBytes == null ? null : hash(vm.poolBytes));
            root.put("vmRuntimeAbi",vm.runtimeAbi);
            root.put("vmRuntimeFeatures",vm.runtimeFeatures);
            root.put("vmRuntimeGenerator",vm.runtimeGenerator);
            root.put("vmSiteLayout",net.allenpixel.obfuscator.vmrt.RuntimeAbi.SITE_LAYOUT);
            root.put("vmFrameLayout",net.allenpixel.obfuscator.vmrt.RuntimeAbi.FRAME_LAYOUT);
            root.put("vmArenaClearPolicy",net.allenpixel.obfuscator.vmrt.RuntimeAbi.ARENA_CLEAR_POLICY);
            root.put("vmFrameMode",vm.frameMode);
            // "legacy-resolved-handles" keeps the T4 label for the default route; a typed
            // mode reports its own label. vmInvokeModeRequested (set by Main) names the
            // request, this field names what the vm stage actually applied.
            root.put("vmInvokeMode", vm.invokeMode.equals("legacy") ? "legacy-resolved-handles" : vm.invokeMode);
            root.put("vmFieldMode", vm.fieldMode.equals("legacy") ? "legacy-resolved-handles" : vm.fieldMode);
            root.put("vmSites",vm.sites);
            long typed = vm.sites.stream().filter(r -> "typed".equals(r.get("route"))).count();
            long refused = vm.sites.stream().filter(r -> "refused".equals(r.get("route"))).count();
            long legacy = vm.sites.size() - typed - refused;
            long invokes = vm.sites.stream().filter(r -> ((Integer)r.get("opcode")) >= 0xB6).count();
            root.put("vmRequestedSiteCount",vm.sites.size());
            root.put("vmTypedSiteCount",typed);
            root.put("vmLegacySiteCount",legacy);
            root.put("vmRefusedSiteCount",refused);
            root.put("vmInvokeSiteCount",invokes);
            root.put("vmFieldSiteCount",vm.sites.size() - invokes);
            root.put("vmTypedInvokeSiteCount",vm.sites.stream().filter(r -> "typed".equals(r.get("route")) && ((Integer)r.get("opcode")) >= 0xB6).count());
            root.put("vmTypedFieldSiteCount",vm.sites.stream().filter(r -> "typed".equals(r.get("route")) && ((Integer)r.get("opcode")) < 0xB6).count());
        }
        if (stage == null) return;
        root.put("nativeMode", stage.nativeMode().label());
        root.put("nativeDirectMethodCount", stage.directMethods().size());
        root.put("nativeVmMethodCount", stage.nativeVmMethods().size());
        root.put("nativeLegacyMethodCount", stage.converted().size() - stage.directMethods().size() - stage.nativeVmMethods().size());
        root.put("nativePassInputSha256",stage.inputSha256());
        root.put("nativePassInputClasses",stage.inputClassHashes());
        List<Map<String,Object>> rows = new ArrayList<>();
        for (Map<String,Object> original : stage.autoMethods()) {
            Map<String,Object> row = new LinkedHashMap<>(original);
            origin(row,vm,(String)row.get("resolved")); rows.add(row);
        }
        root.put("autoRuntimeMethods",rows);
    }
    private static void origin(Map<String,Object> row,VmRewriter.Result vm,String identity) {
        String[] id = identity.split("#",-1);
        if (vm == null) throw new IllegalStateException("Auto runtime has no VM origin");
        String owner = vm.runtimeOrigins.get(id[0]);
        if (owner == null && id[0].equals(vm.poolClass)) {
            owner = "<generated-program-pool>"; row.put("originKind","generated-program-pool");
        } else if (owner != null) row.put("originKind","injected-runtime");
        else throw new IllegalStateException("Unknown auto runtime origin: "+identity);
        String descriptor = id[2];
        List<String> names = new ArrayList<>(vm.runtimeOrigins.keySet());
        names.sort(Comparator.comparingInt(String::length).reversed());
        for (String name : names) descriptor = descriptor.replace(name,vm.runtimeOrigins.get(name));
        row.put("originIdentity",owner+"#"+id[1]+"#"+descriptor);
    }
    private static void verifyPool(VmRewriter.Result vm, byte[] packed, JarRewriter nativePass) {
        ClassFile before = ClassReader.parse(vm.poolBytes), after = ClassReader.parse(packed);
        if (nativePass != null && nativePass.loaderRenamer() != null) {
            nativePass.loaderRenamer().remapReferences(before);
        }
        for (int i = 1; i < before.cp.size(); i++) {
            Cp a = before.cp.get(i), b = after.cp.get(i);
            if (a == null && b == null) continue;
            if (a == null || b == null || a.tag != b.tag || a.i1 != b.i1 || a.i2 != b.i2 || a.bits != b.bits || !Arrays.equals(a.utf,b.utf))
                throw new IllegalStateException("VM pool constant mismatch");
        }
        for (ClassFile.Member original : before.methods) {
            ClassFile.Member actual = after.findMethod(original.name(before), original.desc(before));
            String id = before.className()+"#"+original.name(before)+"#"+original.desc(before);
            if (actual == null) throw new IllegalStateException("VM pool member missing: "+id);
            byte[] code = actual.code == null ? nativePass == null ? null : nativePass.originalBodies().get(id) : actual.code.code;
            byte[] expected = original.code.code;
            if (code == null || code.length < expected.length || !Arrays.equals(expected, Arrays.copyOfRange(code, code.length-expected.length, code.length))
                    || (!original.name(before).equals("<clinit>") && code.length != expected.length))
                throw new IllegalStateException("VM program pool body mismatch: "+id);
        }
    }
    public void failure(Exception error) throws Exception {
        collectNative(nativeStage,vmStage);
        root.put("status", error instanceof CapabilityRejected ? "rejected" : "failed");
        root.put("failureType", error.getClass().getName()); root.put("failure", error.getMessage());
        if (error instanceof CapabilityRejected) {
            CapabilityRejected e = (CapabilityRejected)error;
            root.put("phase",e.phase); root.put("reasonCode",e.code); root.put("rejectedIdentity",e.identity);
            for (Map<String,Object> row : methods) if (e.identity.equals(row.get("resolved")) || e.identity.equals(row.get("requested")))
                markRejected(row,e);
        }
        for (Map<String,Object> row : methods) if (row.get("status").equals("incomplete"))
            row.put("reasonCode", "pending".equals(row.get("resolution")) ? "UNRESOLVED_SELECTION" : "ABORTED_BY_FAILURE");
        counts();
        write();
    }
    private void write() throws Exception {
        if (ownsReport) Files.writeString(report, Json.write(root)+"\n", StandardOpenOption.TRUNCATE_EXISTING);
        else { Files.writeString(report, Json.write(root)+"\n", StandardOpenOption.CREATE_NEW); ownsReport = true; }
    }
    public static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
