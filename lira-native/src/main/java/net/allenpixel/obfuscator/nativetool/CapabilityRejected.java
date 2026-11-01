package net.allenpixel.obfuscator.nativetool;

/** A known unsupported input, distinct from bugs, missing tools and infrastructure errors. */
public final class CapabilityRejected extends IllegalArgumentException {
    public final String phase, backend, identity, code;
    public CapabilityRejected(String backend, String identity, String code, String reason) {
        this("eligibility",backend,identity,code,reason);
    }
    public CapabilityRejected(String phase, String backend, String identity, String code, String reason) {
        super("[capability-reject] phase=" + phase + " backend=" + backend + " code=" + code
                + " identity=" + identity + " reason=" + reason);
        this.phase = phase; this.backend = backend;
        this.identity = identity;
        this.code = code;
    }
    public static String codeFor(String reason) {
        if (reason.contains("signature-polymorphic")) return "SIGNATURE_POLYMORPHIC";
        if (reason.contains("monitor")) return "JVM_MONITOR";
        if (reason.contains("invokedynamic")) return "INVOKEDYNAMIC";
        if (reason.equals("no body")) return "NO_BODY";
        if (reason.equals("initializer")) return "INITIALIZER_UNSUPPORTED";
        if (reason.equals("native/abstract/bridge")) return "INELIGIBLE_MEMBER";
        if (reason.startsWith("too ")) return "METHOD_LIMIT";
        return "UNSUPPORTED_STRUCTURE";
    }
}
