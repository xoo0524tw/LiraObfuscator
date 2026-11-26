package net.allenpixel.obfuscator.nativetool.contract;

import java.nio.file.Path;
import java.util.*;
import net.allenpixel.obfuscator.nativetool.CapabilityRejected;

/** Original-input method/region contract. No IR provenance claims are made by this schema. */
public final class Policy {
    public static final Set<String> BACKENDS = Set.of("java-vm", "legacy-native", "direct-native", "native-vm");
    public final String profile;
    public final Map<String,Set<String>> allowed = new LinkedHashMap<>();
    public final Map<String,Set<String>> regions = new LinkedHashMap<>();
    private Policy(String profile) { this.profile = profile; }

    public static Policy read(Path path, String inputHash) throws Exception {
        try { return parse(path,inputHash); }
        catch (CapabilityRejected e) { throw e; }
        catch (IllegalArgumentException e) { throw rejected("<policy>","POLICY_SCHEMA_INVALID",e.getMessage()); }
    }
    private static Policy parse(Path path,String inputHash) throws Exception {
        Map<String,Object> root = Json.object(Json.read(path), "schema", "inputSha256", "profile", "regions");
        if (!"lira-policy/1".equals(root.get("schema"))) throw new IllegalArgumentException("Unknown policy schema");
        if (!inputHash.equals(Json.string(root.get("inputSha256")))) throw rejected("<policy>","POLICY_INPUT_MISMATCH","Policy input hash mismatch");
        String profile = Json.string(root.get("profile"));
        if (!Set.of("legacy-validation", "protected", "critical").contains(profile)) throw new IllegalArgumentException("Unknown profile");
        Policy policy = new Policy(profile);
        Set<String> ids = new HashSet<>();
        for (Object r : Json.array(root.get("regions"))) {
            Map<String,Object> region = Json.object(r, "id", "methods", "minimum", "allowedBackends");
            String id = Json.string(region.get("id"));
            if (!ids.add(id)) throw new IllegalArgumentException("Duplicate region: " + id);
            String minimum = Json.string(region.get("minimum"));
            Set<String> accepts;
            switch (minimum) {
                case "java-vm": accepts = Set.of("java-vm", "native-vm"); break;
                case "native": accepts = Set.of("legacy-native", "direct-native", "native-vm"); break;
                case "direct-native": accepts = Set.of("direct-native", "native-vm"); break;
                case "native-vm": accepts = Set.of("native-vm"); break;
                default: throw new IllegalArgumentException("Unknown minimum: " + minimum);
            }
            Set<String> backends = new LinkedHashSet<>();
            for (Object b : Json.array(region.get("allowedBackends"))) {
                String name = Json.string(b);
                if (!BACKENDS.contains(name) || !backends.add(name)) throw new IllegalArgumentException("Unknown/duplicate backend: " + name);
            }
            backends.retainAll(accepts);
            if (profile.equals("critical")) backends.retainAll(Set.of("native-vm"));
            Set<String> methods = new HashSet<>();
            for (Object m : Json.array(region.get("methods"))) {
                String identity = Json.string(m);
                identity(identity);
                if (!methods.add(identity)) throw new IllegalArgumentException("Duplicate method in region: " + identity);
                policy.allowed.computeIfAbsent(identity, k -> new LinkedHashSet<>(BACKENDS)).retainAll(backends);
                policy.regions.computeIfAbsent(identity, k -> new LinkedHashSet<>()).add(id);
                if (policy.allowed.get(identity).isEmpty()) throw rejected(identity,"POLICY_CONFLICT","Conflicting requirements: " + identity);
            }
            if (methods.isEmpty()) throw new IllegalArgumentException("Empty region");
        }
        if (policy.allowed.isEmpty()) throw new IllegalArgumentException("Empty policy");
        return policy;
    }
    public void verify(Map<String,String> actual) {
        for (Map.Entry<String,Set<String>> e : allowed.entrySet()) {
            if (!e.getValue().contains(actual.get(e.getKey())))
                throw rejected(e.getKey(),actual.containsKey(e.getKey()) ? "POLICY_BACKEND_MISMATCH" : "POLICY_MISSING_COVERAGE",
                        "Policy coverage/backend violation: " + e.getKey() + " requires " + e.getValue() + ", actual=" + actual.get(e.getKey()));
        }
    }
    private static CapabilityRejected rejected(String identity,String code,String reason) {
        return new CapabilityRejected("policy","policy",identity,code,reason);
    }
    public static void identity(String identity) {
        String[] p = identity.split("#", -1);
        if (p.length != 3 || !p[0].matches("[A-Za-z0-9_$/]+") || p[1].isEmpty() || p[1].matches(".*[\\s*?].*"))
            throw new IllegalArgumentException("Exact method identity required: " + identity);
        String descriptor = p[2];
        try {
            if (descriptor.charAt(0) != '(') throw new IllegalArgumentException();
            int cursor = 1, slots = 0;
            while (descriptor.charAt(cursor) != ')') {
                char first = descriptor.charAt(cursor);
                cursor = typeEnd(descriptor, cursor, false);
                slots += first == 'J' || first == 'D' ? 2 : 1;
            }
            if (slots > 255 || typeEnd(descriptor, cursor+1, true) != descriptor.length()) throw new IllegalArgumentException();
        } catch (RuntimeException e) { throw new IllegalArgumentException("Invalid method descriptor: " + identity, e); }
    }
    private static int typeEnd(String desc, int cursor, boolean allowVoid) {
        int dimensions = 0;
        while (desc.charAt(cursor) == '[') { cursor++; if (++dimensions > 255) throw new IllegalArgumentException(); }
        char kind = desc.charAt(cursor++);
        if (kind == 'V') { if (!allowVoid || dimensions != 0) throw new IllegalArgumentException(); return cursor; }
        if ("ZBCSIJFD".indexOf(kind) >= 0) return cursor;
        if (kind != 'L') throw new IllegalArgumentException();
        int end = desc.indexOf(';', cursor);
        if (end < cursor || !desc.substring(cursor,end).matches("[A-Za-z0-9_$/]+")) throw new IllegalArgumentException();
        return end+1;
    }
}
