package net.allenpixel.obfuscator.nativetool.contract;

import java.nio.file.Path;
import java.util.*;

/** Precommitted evaluation budget and oracle. Validation is not a protection assessment. */
public final class ProtectionProfile {
    public static Map<String,Object> read(Path path) throws Exception {
        Map<String,Object> p = Json.object(Json.read(path), "schema", "id", "version", "policyProfile", "tools", "toolsUsed",
                "trainingSeeds", "holdoutSeeds", "wallSeconds", "cpuSeconds", "humanMinutes", "oracle", "failureCriteria", "status");
        if (!"lira-protection-profile/1".equals(p.get("schema"))) throw new IllegalArgumentException("Unknown protection schema");
        Json.string(p.get("id"));
        positive(p.get("version")); positive(p.get("wallSeconds")); positive(p.get("cpuSeconds")); positive(p.get("humanMinutes"));
        if (!Set.of("legacy-validation", "protected", "critical").contains(Json.string(p.get("policyProfile")))) throw new IllegalArgumentException("Unknown policy profile");
        if (!"not-evaluated".equals(p.get("status"))) throw new IllegalArgumentException("A contract cannot assert protection passed");
        Set<String> tools = new HashSet<>();
        for (Object item : Json.array(p.get("tools"))) {
            Map<String,Object> t = Json.object(item, "id", "version", "sha256", "capabilities");
            if (!tools.add(Json.string(t.get("id")))) throw new IllegalArgumentException("Duplicate tool");
            Json.string(t.get("version")); sha(t.get("sha256"));
            if (Json.array(t.get("capabilities")).isEmpty()) throw new IllegalArgumentException("Missing tool capability");
            for (Object capability : Json.array(t.get("capabilities")))
                if (!Set.of("java-bytecode", "jar-unpack", "native-disassembly", "dynamic-trace", "memory-dump", "decoder-reuse").contains(Json.string(capability)))
                    throw new IllegalArgumentException("Unknown tool capability");
        }
        Set<String> used = new HashSet<>();
        for (Object id : Json.array(p.get("toolsUsed")))
            if (!tools.contains(Json.string(id)) || !used.add((String)id)) throw new IllegalArgumentException("Undeclared/duplicate tool used");
        if (used.isEmpty()) throw new IllegalArgumentException("Empty tool set");
        Set<Long> training = seeds(p.get("trainingSeeds")), holdout = seeds(p.get("holdoutSeeds"));
        if (training.isEmpty() || holdout.size() < 2 || training.size() + holdout.size() < 10 || !Collections.disjoint(training, holdout))
            throw new IllegalArgumentException("Incomplete or overlapping holdout");
        Map<String,Object> oracle = Json.object(p.get("oracle"), "id", "sha256", "success");
        Json.string(oracle.get("id")); sha(oracle.get("sha256"));
        if (!"independent-reconstruction-passes-heldout-corpus".equals(oracle.get("success"))) throw new IllegalArgumentException("Unknown reconstruction oracle");
        Set<String> criteria = new HashSet<>();
        for (Object c : Json.array(p.get("failureCriteria")))
            if (!criteria.add(Json.string(c))) throw new IllegalArgumentException("Duplicate criterion");
        if (!criteria.equals(Set.of("missing-requested-coverage", "policy-downgrade", "accepted-invalid-input", "accepted-tamper", "holdout-reconstruction-within-budget", "infrastructure-is-inconclusive")))
            throw new IllegalArgumentException("Missing/unknown failure criteria");
        return p;
    }
    private static void positive(Object n) { if (!(n instanceof Long) || (Long)n <= 0) throw new IllegalArgumentException("Positive integer required"); }
    private static void sha(Object s) { if (!Json.string(s).matches("[0-9a-f]{64}")) throw new IllegalArgumentException("SHA-256 required"); }
    private static Set<Long> seeds(Object value) {
        Set<Long> out = new HashSet<>();
        for (Object item : Json.array(value)) if (!(item instanceof Long) || !out.add((Long)item)) throw new IllegalArgumentException("Invalid/duplicate seed");
        return out;
    }
}
