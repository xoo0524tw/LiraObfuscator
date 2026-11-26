package net.allenpixel.protectir.backend;

import net.allenpixel.protectir.model.MethodIdentity;
import java.util.Objects;

/** Backend lowering output with explicit schema version and provenance. */
public final class CompiledMethod {
    public final MethodIdentity identity;
    public final String backend;
    public final int schemaVersion;
    public final String irHash;
    public final String generatedCode;
    public final int blockCount;
    public final int instructionCount;

    public CompiledMethod(MethodIdentity identity, String backend, int schemaVersion,
                          String irHash, String generatedCode, int blockCount, int instructionCount) {
        this.identity = Objects.requireNonNull(identity, "identity");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.schemaVersion = schemaVersion;
        this.irHash = Objects.requireNonNull(irHash, "irHash");
        this.generatedCode = Objects.requireNonNull(generatedCode, "generatedCode");
        this.blockCount = blockCount;
        this.instructionCount = instructionCount;
    }
}
