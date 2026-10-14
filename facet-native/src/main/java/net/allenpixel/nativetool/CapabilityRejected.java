package net.allenpixel.nativetool;

/** A known unsupported input, distinct from bugs, missing tools and infrastructure errors. */
public final class CapabilityRejected extends IllegalArgumentException {
    public final String backend, identity, code;
    public CapabilityRejected(String backend, String identity, String code, String reason) {
        super("[capability-reject] phase=eligibility backend=" + backend + " code=" + code
                + " identity=" + identity + " reason=" + reason);
        this.backend = backend;
        this.identity = identity;
        this.code = code;
    }
    public static String codeFor(String reason) {
        if (reason.contains("signature-polymorphic")) return "SIGNATURE_POLYMORPHIC";
        if (reason.contains("monitor")) return "JVM_MONITOR";
        if (reason.contains("invokedynamic")) return "INVOKEDYNAMIC";
        return "UNSUPPORTED_STRUCTURE";
    }
}
