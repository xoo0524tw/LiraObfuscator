package net.allenpixel.nativetool.contract;

import net.allenpixel.nativetool.*;
import net.allenpixel.nativetool.classfile.*;
import net.allenpixel.nativetool.rewrite.JarRewriter;
import net.allenpixel.vmtool.VmRewriter;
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
    public ConversionReport(Path input, Path output, Path report) throws Exception {
        this.input = input; this.output = output; this.report = report;
        root.put("schema", "facet-conversion/1");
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
        Map<String,Object> profile = ProtectionProfile.read(path);
        if (policy == null || !policy.profile.equals(profile.get("policyProfile"))) throw new IllegalArgumentException("Protection contract must match bound policy");
        root.put("protectionProfile", profile.get("id")); root.put("protectionProfileVersion", profile.get("version"));
        root.put("protectionProfileSha256", hash(Files.readAllBytes(path))); root.put("profileContractStatus", "passed");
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
        row.put("inputClassSha256", inputClasses.containsKey(resolved.split("#")[0]+".class") ? hash(inputClasses.get(resolved.split("#")[0]+".class")) : null);
        row.put("status", "incomplete"); row.put("eligible", null); row.put("converted", false);
        row.put("actualBackend", null); row.put("reasonCode", null);
        return row;
    }
    public void verify(Path candidate, VmRewriter.Result vm, JarRewriter nativePass) throws Exception {
        Set<String> natives = nativePass == null ? Set.of() : nativePass.converted();
        if (vm != null) {
            for (String id : vm.stubs.keySet()) if (methods.stream().noneMatch(m -> m.get("resolved").equals(id) && m.get("requestedBackend").equals("java-vm")))
                methods.add(row(id, id, "java-vm", false));
        }
        for (String id : natives) if (methods.stream().noneMatch(m -> m.get("resolved").equals(id) && m.get("requestedBackend").equals("legacy-native")))
            methods.add(row(id, id, "legacy-native", false));
        try (JarFile jar = new JarFile(candidate.toFile())) {
            byte[] actualPool = null;
            if (vm != null && !vm.stubs.isEmpty()) {
                JarEntry pool = jar.getJarEntry(vm.poolClass + ".class");
                if (pool == null) throw new IllegalStateException("VM program pool missing");
                try (var stream = jar.getInputStream(pool)) { actualPool = stream.readAllBytes(); }
                verifyPool(vm, actualPool, nativePass);
            }
            for (Map<String,Object> row : methods) {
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
                if (backend.equals("legacy-native")) {
                    if (!natives.contains(resolved) || !isNative) throw new IllegalStateException("Missing actual Native conversion: " + resolved);
                    row.put("evidence", "ACC_NATIVE/no-Code/registration");
                    row.put("originalBodySha256", hash(nativePass.originalBodies().get(resolved)));
                    row.put("serializedBodySha256", hash(nativePass.loweredBodies().get(resolved)));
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
                row.put("actualBackend", backend); row.put("artifactClassSha256", hash(bytes));
                // A Native wrapper around a Java VM does not satisfy native-vm policy.
                actual.put((String)row.get("requested"), vm != null && vm.stubs.containsKey(resolved) ? "java-vm" : backend);
            }
            if (nativePass != null && nativePass.classRecs().stream().mapToInt(r -> r.natives.size()).sum() != natives.size())
                throw new IllegalStateException("Native registration count mismatch");
            if (nativePass != null) for (Map<String,Object> bridge : nativePass.semanticsBridges()) {
                String[] id = ((String)bridge.get("bridge")).split("#",-1);
                if (!natives.contains(bridge.get("source"))) throw new IllegalStateException("Bridge source was not converted");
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
        root.put("vmResolutionContext", vm == null ? null : "original-caller-Lookup/explicit-Pool/ClassValue");
        root.put("autoRuntimeRejected", nativePass == null ? List.of() : nativePass.stats().skipReasons);
        root.put("internalBodyCalls", false); root.put("synchronizedTargetCalls", "JVM-entry-only");
        root.put("requestedCount", methods.stream().filter(m -> m.get("selection").equals("explicit")).count());
        root.put("convertedCount", methods.size());
        root.put("artifactSha256", hash(Files.readAllBytes(candidate)));
        if (policy != null) {
            if (!policy.profile.equals("legacy-validation") && !root.containsKey("protectionProfileSha256"))
                throw new IllegalArgumentException("Protected/critical policy requires a fixed --profile contract");
            policy.verify(actual); root.put("policyStatus", "passed");
        }
        root.put("status", "validated-candidate");
        write();
    }
    private static void verifyPool(VmRewriter.Result vm, byte[] packed, JarRewriter nativePass) {
        ClassFile before = ClassReader.parse(vm.poolBytes), after = ClassReader.parse(packed);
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
        root.put("status", error instanceof CapabilityRejected ? "rejected" : "failed");
        root.put("failureType", error.getClass().getName()); root.put("failure", error.getMessage());
        if (error instanceof CapabilityRejected) {
            CapabilityRejected e = (CapabilityRejected)error;
            for (Map<String,Object> row : methods) if (e.identity.equals(row.get("resolved"))) {
                row.put("status", "rejected"); row.put("eligible", false); row.put("reasonCode", e.code);
            }
        }
        for (Map<String,Object> row : methods) if (row.get("status").equals("incomplete"))
            row.put("reasonCode", "pending".equals(row.get("resolution")) ? "UNRESOLVED_SELECTION" : "ABORTED_BY_FAILURE");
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
