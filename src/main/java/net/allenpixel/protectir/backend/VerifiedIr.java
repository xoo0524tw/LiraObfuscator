package net.allenpixel.protectir.backend;

import net.allenpixel.protectir.analysis.IrVerifier;
import net.allenpixel.protectir.model.IrMethod;
import java.util.Objects;

/**
 * Witness wrapper issued exclusively by IrVerifier once an IrMethod passes all structural,
 * typing, dominance, exception-site, and policy-preservation invariants.
 */
public final class VerifiedIr {
    public final IrMethod method;
    public final String verifiedHash;

    public VerifiedIr(IrMethod method, String verifiedHash, IrVerifier.Seal seal) {
        Objects.requireNonNull(seal, "VerifiedIr may only be issued by IrVerifier");
        this.method = Objects.requireNonNull(method, "method");
        this.verifiedHash = Objects.requireNonNull(verifiedHash, "verifiedHash");
        if (!method.irHash.equals(verifiedHash)) {
            throw new IllegalArgumentException("IR hash mismatch in VerifiedIr");
        }
    }
}
