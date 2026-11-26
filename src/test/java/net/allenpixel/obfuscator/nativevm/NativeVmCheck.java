package net.allenpixel.obfuscator.nativevm;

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
import net.allenpixel.protectir.model.IrMethod;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
