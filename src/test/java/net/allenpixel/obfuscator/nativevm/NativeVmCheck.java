package net.allenpixel.obfuscator.nativevm;

import net.allenpixel.obfuscator.nativeaot.DirectCBackend;
import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;
import net.allenpixel.obfuscator.nativetool.pack.BlobPacker;
import net.allenpixel.obfuscator.nativetool.pack.BuildSeed;
import net.allenpixel.obfuscator.nativetool.pack.ChaCha20;
import net.allenpixel.obfuscator.nativetool.serialize.Conversion;
import net.allenpixel.obfuscator.vmtool.CodePoolGen;
import net.allenpixel.obfuscator.vmtool.Renamer;
import net.allenpixel.obfuscator.vmtool.VmEncoder;
import net.allenpixel.protectir.analysis.IrVerifier;
import net.allenpixel.protectir.backend.CompiledMethod;
import net.allenpixel.protectir.backend.VerifiedIr;
import net.allenpixel.protectir.frontend.BytecodeToIr;
import net.allenpixel.protectir.model.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.Random;

/** Unit contract check for Tier 2 Native Register VM (FNJV), superinstructions, AEAD sealing, and CodePool hardening. */
public final class NativeVmCheck {
    private static int checks = 0;

    static int sampleLoop(int n) {
        int acc = 0;
        for (int i = 0; i < n; i++) {
            int t = (i + 3) * (i ^ 7) + 11;
            acc = (acc ^ t) + i;
        }
        return acc;
    }

    static int sampleSwitchAndTry(int x) {
        try {
            switch (x) {
                case -10: return 100 / x;
                case 0: return 100 / x;
                case 42: return (x * 3) + 5;
                default: return x ^ 0x5A5A;
            }
        } catch (ArithmeticException e) {
            return -999;
        }
    }

    static int threeOpChain(int a, int b, int c, int d) {
        return (((a + b) * c) + d) ^ (((a * b) + c) * d);
    }

    static long mbaConstProbe(int x, long y) {
        return ((long) (x ^ 0x13572468) + (y ^ 0x246813579BDF0246L));
    }

    public static void main(String[] args) throws Exception {
        ClassFile cf = loadSelf();
        ClassFile.Member loopM = cf.findMethod("sampleLoop", "(I)I");
        ClassFile.Member swM = cf.findMethod("sampleSwitchAndTry", "(I)I");
        check(loopM != null && swM != null, "sample methods present");

        // 1. Lift -> Verify -> NativeVmBackend lowering with superinstruction fusion
        Conversion conv = new Conversion();
        IrMethod irLoop = BytecodeToIr.lift(cf, loopM);
        VerifiedIr vLoop = IrVerifier.verify(irLoop);
        NativeVmBackend b1 = new NativeVmBackend(conv, 0, 0x1122334455667788L);
        CompiledMethod c1 = b1.lower(vLoop);
        NativeVmProgram p1 = b1.lastProgram();
        check("native-vm".equals(c1.backend), "backend is native-vm");
        check(c1.generatedCode.contains("fnj_nvm_exec(env, 0, th, av)"), "stub calls fnj_nvm_exec");
        check(p1.fusedSuperinsns > 0, "superinstruction fusion fired on loop (" + p1.fusedSuperinsns + ")");
        check((p1.flags & NativeVmIsa.FLAG_NEEDS_JNI_FRAME) == 0, "pure arithmetic loop skips JNI local frame");

        IrMethod irSw = BytecodeToIr.lift(cf, swM);
        VerifiedIr vSw = IrVerifier.verify(irSw);
        NativeVmBackend b2 = new NativeVmBackend(conv, 1, 0x1122334455667788L);
        CompiledMethod c2 = b2.lower(vSw);
        NativeVmProgram p2 = b2.lastProgram();
        check(p2.handlers.length > 0, "try/catch emits native-vm handlers");
        check((p2.flags & NativeVmIsa.FLAG_NEEDS_JNI_FRAME) != 0, "try/catch enables JNI frame");

        // 2. Per-build permutation bijection and cross-build diversification
        byte[] permA = NativeVmIsa.buildPermutation(1001L);
        byte[] invA = NativeVmIsa.invertPermutation(permA);
        for (int op = 0; op < NativeVmIsa.OP_COUNT; op++) {
            int wire = permA[op] & 0xFF;
            check((invA[wire] & 0xFF) == op, "permutation bijection holds for op " + op);
        }
        byte[] fnjvA = NativeVmSerializer.serialize(List.of(p1, p2), 1001L);
        byte[] fnjvB = NativeVmSerializer.serialize(List.of(p1, p2), 2002L);
        check(fnjvA.length == fnjvB.length && fnjvA.length > 272, "FNJV size consistent");
        check(!Arrays.equals(fnjvA, fnjvB), "different build seeds produce distinct FNJV opcode tables and streams");

        // 3. AEAD sealing + tamper rejection
        byte[] seed = BuildSeed.generate();
        byte[] key = BuildSeed.deriveKey(seed, "lira-native-vm-v1");
        byte[] nonce = new byte[12];
        new Random(7L).nextBytes(nonce);
        BlobPacker.SealedBlob sealed = NativeVmSerializer.pack(fnjvA, 2, key, nonce);
        check(!Arrays.equals(sealed.ciphertext, fnjvA), "FNJV payload encrypted");
        byte[] aad = BlobPacker.makeSectionAad('F', 'N', 'J', 'V', fnjvA.length, 2);
        byte[] openBuf = sealed.ciphertext.clone();
        check(ChaCha20.openInPlace(openBuf, 0, openBuf.length, aad, 0, aad.length, sealed.tag, 0, key, nonce),
                "FNJV AEAD opens cleanly");
        check(Arrays.equals(openBuf, fnjvA), "FNJV AEAD plaintext matches exact serialized bytes");
        byte[] tampered = sealed.ciphertext.clone();
        tampered[30] ^= 0x01;
        check(!ChaCha20.openInPlace(tampered, 0, tampered.length, aad, 0, aad.length, sealed.tag, 0, key, nonce),
                "FNJV AEAD rejects 1-bit tamper");

        // 4. Expected integrity token stability & non-triviality
        long tok1 = CEmitter.expectedIntegrityToken(0x11111111, 0x22222222, 0x33333333);
        long tok2 = CEmitter.expectedIntegrityToken(0x11111111, 0x22222222, 0x33333334);
        check(tok1 != 0L && tok1 != tok2, "integrity token reacts to every key mask");

        // 5. CodePool fingerprint hardening: no static WCOUNTS/CHECKSUMS/CODE/CONSTS field names
        Random rnd = new Random(42L);
        Renamer ren = new Renamer(rnd);
        VmEncoder enc = new VmEncoder(rnd);
        byte[] poolBytes = CodePoolGen.generate("p/Q", Collections.emptyList(), ren, enc, rnd, true, tok1);
        String poolLatin = new String(poolBytes, StandardCharsets.ISO_8859_1);
        for (String forbidden : new String[]{"WCOUNTS", "RCOUNTS", "CHECKSUMS", "EXCREG", "PCMAPS", "HANDLERS", "ADPTS"}) {
            check(!poolLatin.contains(forbidden), "CodePool omits static fingerprint field: " + forbidden);
        }

        // 6. C2 regression: 3-op chained arithmetic must emit BOTH the fused op and the trailing op (never drop first op)
        ClassFile.Member chainM = cf.findMethod("threeOpChain", "(IIII)I");
        check(chainM != null, "threeOpChain method present");
        IrMethod irChain = BytecodeToIr.lift(cf, chainM);
        VerifiedIr vChain = IrVerifier.verify(irChain);
        NativeVmBackend bChain = new NativeVmBackend(conv, 2, 0x9988776655443322L);
        bChain.lower(vChain);
        NativeVmProgram pChain = bChain.lastProgram();
        int iaddMulCount = 0, imulAddCount = 0, iaddCount = 0, imulCount = 0;
        for (int off : pChain.opcodeWordOffsets) {
            int op = pChain.rawCode[off] & 0xFF;
            if (op == NativeVmIsa.IADD_MUL) iaddMulCount++;
            if (op == NativeVmIsa.IMUL_ADD) imulAddCount++;
            if (op == NativeVmIsa.IADD) iaddCount++;
            if (op == NativeVmIsa.IMUL) imulCount++;
        }
        check(iaddMulCount == 1 && iaddCount >= 1, "C2: ((a+b)*c)+d emits both IADD_MUL and trailing IADD");
        check(imulAddCount == 1 && imulCount >= 1, "C2: ((a*b)+c)*d emits both IMUL_ADD and trailing IMUL");

        // 7. H1 regression: DirectCBackend MBA encoding sandwiches fnj_mz inside non-associative ops (no plaintext literal)
        ClassFile.Member mbaM = cf.findMethod("mbaConstProbe", "(IJ)J");
        check(mbaM != null, "mbaConstProbe method present");
        CompiledMethod mbaC = new DirectCBackend(conv, 3, 0xCAFEBABE12345678L)
                .lower(IrVerifier.verify(BytecodeToIr.lift(cf, mbaM)));
        check(!mbaC.generatedCode.contains("324478056") && !mbaC.generatedCode.contains("2623368889488573000"),
                "H1: plaintext 32-bit/64-bit constants do not appear literally in DirectC output");
        check(mbaC.generatedCode.contains("fnj_mz") && mbaC.generatedCode.contains("(uint64_t)fnj_mz << 32"),
                "H1: 32-bit and 64-bit MBA expressions sandwich full-width opaque fnj_mz");

        // 8. M5 regression: NativeVmSerializer rejects duplicate defIdx with NVM_ABI_LIMIT
        boolean dupRejected = false;
        try {
            NativeVmSerializer.serialize(List.of(p1, p1), 1001L);
        } catch (CapabilityRejected expected) {
            dupRejected = "NVM_ABI_LIMIT".equals(expected.code);
        }
        check(dupRejected, "M5: NativeVmSerializer rejects duplicate defIdx with NVM_ABI_LIMIT");

        // 9. Backend policy enforcement on analyze() AND lower() across void insns, PHIs, and terminators.
        PolicyMetadata jvmOnly = PolicyMetadata.forOrigin(0, "vm-only", PolicyMetadata.Level.PROTECTED, Set.of("java-vm"), Set.of());
        PolicyMetadata allPol = PolicyMetadata.defaultPerformance(0);
        Value vp0 = Value.primitive(0, IrType.I32, allPol);
        // Case A: void PUTSTATIC carrying java-vm-only policy (no result value!)
        BasicBlock voidPolBlk = new BasicBlock(0, 0, false, null, List.of(),
                List.of(Instruction.builder(0, IrOp.PUTSTATIC, 0, jvmOnly)
                        .member("test/P", "f", "I", false).operands(vp0).effect(Effect.HEAP_WRITE, Effect.MAY_THROW).build()),
                Instruction.builder(1, IrOp.RETURN_VOID, 3, allPol).build(), List.of(), List.of());
        VerifiedIr vVoidPol = IrVerifier.verify(new IrMethod(new MethodIdentity("test/P", "s", "(I)V", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.VOID, List.of(vp0), List.of(voidPolBlk), 1, List.of()));
        DirectCBackend dcPol = new DirectCBackend(new Conversion(), 0, 1L);
        NativeVmBackend nvmPol = new NativeVmBackend(new Conversion(), 0, 1L);
        check(!dcPol.analyze(vVoidPol.method, null).supported, "DirectC analyze() rejects java-vm-only void insn");
        check(!nvmPol.analyze(vVoidPol.method, null).supported, "NativeVM analyze() rejects java-vm-only void insn");
        boolean dcLowerRej = false, nvmLowerRej = false;
        try { dcPol.lower(vVoidPol); } catch (CapabilityRejected expected) { dcLowerRej = "POLICY_BACKEND_MISMATCH".equals(expected.code); }
        try { nvmPol.lower(vVoidPol); } catch (CapabilityRejected expected) { nvmLowerRej = "POLICY_BACKEND_MISMATCH".equals(expected.code); }
        check(dcLowerRej && nvmLowerRej, "DirectC.lower() and NativeVm.lower() enforce backend policy fail-closed");

        // Case B: terminator carrying java-vm-only policy
        BasicBlock termPolBlk = new BasicBlock(0, 0, false, null, List.of(), List.of(),
                Instruction.builder(0, IrOp.RETURN_VAL, 0, jvmOnly).operands(vp0).build(), List.of(), List.of());
        VerifiedIr vTermPol = IrVerifier.verify(new IrMethod(new MethodIdentity("test/P", "t", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(vp0), List.of(termPolBlk), 1, List.of()));
        check(!dcPol.analyze(vTermPol.method, null).supported && !nvmPol.analyze(vTermPol.method, null).supported,
                "analyze() rejects java-vm-only terminator policy");
        boolean dcTermRej = false, nvmTermRej = false;
        try { dcPol.lower(vTermPol); } catch (CapabilityRejected expected) { dcTermRej = "POLICY_BACKEND_MISMATCH".equals(expected.code); }
        try { nvmPol.lower(vTermPol); } catch (CapabilityRejected expected) { nvmTermRej = "POLICY_BACKEND_MISMATCH".equals(expected.code); }
        check(dcTermRej && nvmTermRej, "lower() rejects java-vm-only terminator policy");

        System.out.println("NativeVmCheck passed: " + checks + " checks (loop fusedSuperinsns=" + p1.fusedSuperinsns + ")");
    }

    private static ClassFile loadSelf() throws Exception {
        String res = "/" + NativeVmCheck.class.getName().replace('.', '/') + ".class";
        try (InputStream in = NativeVmCheck.class.getResourceAsStream(res)) {
            if (in == null) throw new AssertionError("missing self class");
            return ClassReader.parse(in.readAllBytes());
        }
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError("NativeVmCheck failed: " + msg);
        checks++;
    }
}
