package net.allenpixel.protectir.model;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Policy provenance attached to every IR value and instruction (02-IR-and-Compiler.md section 4.1).
 * Provenance is monotonic under rewrites: origins and obligations union, minimum protection
 * tightens, and allowed backends intersect.
 */
public final class PolicyMetadata {
    public enum Level {
        PERFORMANCE(0),
        PROTECTED(1),
        CRITICAL(2);

        public final int rank;
        Level(int rank) { this.rank = rank; }
        public static Level stricter(Level a, Level b) { return a.rank >= b.rank ? a : b; }
    }

    public static final Set<String> ALL_BACKENDS = Collections.unmodifiableSet(
            new LinkedHashSet<>(java.util.List.of("direct-native", "legacy-native", "native-vm", "java-vm")));

    public final Set<Integer> originPcs;
    public final String policyDomain;
    public final Set<String> policyDeps;
    public final Level minimumProtection;
    public final Set<String> allowedBackends;
    public final Set<String> obligations;

    public PolicyMetadata(Set<Integer> originPcs, String policyDomain, Set<String> policyDeps,
                          Level minimumProtection, Set<String> allowedBackends, Set<String> obligations) {
        this.originPcs = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(originPcs, "originPcs")));
        this.policyDomain = Objects.requireNonNull(policyDomain, "policyDomain");
        this.policyDeps = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(policyDeps, "policyDeps")));
        this.minimumProtection = Objects.requireNonNull(minimumProtection, "minimumProtection");
        this.allowedBackends = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(allowedBackends, "allowedBackends")));
        this.obligations = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(obligations, "obligations")));
    }

    public static PolicyMetadata forOrigin(int pc, String domain, Level minimum, Set<String> allowedBackends, Set<String> obligations) {
        Set<Integer> pcs = new TreeSet<>();
        if (pc >= 0) pcs.add(pc);
        return new PolicyMetadata(pcs, domain, Set.of(domain), minimum, allowedBackends, obligations);
    }

    public static PolicyMetadata defaultPerformance(int pc) {
        return forOrigin(pc, "default", Level.PERFORMANCE, ALL_BACKENDS, Set.of());
    }

    public boolean sameDomain(PolicyMetadata other) {
        return policyDomain.equals(other.policyDomain);
    }

    /** Combines provenance for a merged or derived instruction/value. */
    public static PolicyMetadata merge(PolicyMetadata a, PolicyMetadata b, boolean requireSameDomain) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        if (requireSameDomain && !a.policyDomain.equals(b.policyDomain)) {
            throw new IllegalStateException("Cross-domain rewrite forbidden in v1: "
                    + a.policyDomain + " vs " + b.policyDomain);
        }
        Set<Integer> pcs = new TreeSet<>(a.originPcs);
        pcs.addAll(b.originPcs);
        Set<String> deps = new TreeSet<>(a.policyDeps);
        deps.addAll(b.policyDeps);
        Level min = Level.stricter(a.minimumProtection, b.minimumProtection);
        Set<String> backends = new LinkedHashSet<>(a.allowedBackends);
        backends.retainAll(b.allowedBackends);
        Set<String> obs = new TreeSet<>(a.obligations);
        obs.addAll(b.obligations);
        String domain = a.policyDomain.equals(b.policyDomain) ? a.policyDomain : (a.policyDomain + "+" + b.policyDomain);
        return new PolicyMetadata(pcs, domain, deps, min, backends, obs);
    }

    public boolean satisfiesMinimum(PolicyMetadata original) {
        if (this.minimumProtection.rank < original.minimumProtection.rank) return false;
        if (!original.allowedBackends.containsAll(this.allowedBackends)) return false;
        if (!this.obligations.containsAll(original.obligations)) return false;
        if (!this.policyDeps.containsAll(original.policyDeps)) return false;
        return true;
    }

    public String canonicalDigestPart() {
        return policyDomain + "|" + minimumProtection.name() + "|" + allowedBackends + "|"
                + obligations + "|" + policyDeps + "|" + originPcs;
    }
}
