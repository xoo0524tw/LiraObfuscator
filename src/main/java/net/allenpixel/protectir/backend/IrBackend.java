package net.allenpixel.protectir.backend;

import net.allenpixel.protectir.model.IrMethod;
import net.allenpixel.protectir.model.PolicyMetadata;

/** Standard backend contract (02-IR-and-Compiler.md section 7). */
public interface IrBackend {
    final class Analysis {
        public final boolean supported;
        public final String reasonCode;
        public final String detail;

        private Analysis(boolean supported, String reasonCode, String detail) {
            this.supported = supported;
            this.reasonCode = reasonCode;
            this.detail = detail;
        }

        public static Analysis ok() { return new Analysis(true, null, null); }
        public static Analysis reject(String code, String detail) { return new Analysis(false, code, detail); }
    }

    String backendId();

    Analysis analyze(IrMethod ir, PolicyMetadata policy);

    CompiledMethod lower(VerifiedIr verified);
}
