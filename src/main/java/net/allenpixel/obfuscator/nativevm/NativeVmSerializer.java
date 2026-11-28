package net.allenpixel.obfuscator.nativevm;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.pack.BlobPacker;
import net.allenpixel.obfuscator.nativetool.pack.ChaCha20;

import java.io.ByteArrayOutputStream;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Serializes Tier 2 Native Register VM programs into the versioned, little-endian
 * FNJV ABI v1 binary format, applying:
 * - Per-build 256-entry opcode bijection (invPerm embedded inside the AEAD payload)
 * - Per-method rolling XOR keystream on every code word
 * - RFC 8439 ChaCha20-Poly1305 AEAD outer authentication
 *
 * Binary layout (all integers little-endian):
 *   Header (272 bytes):
 *     magic[4]       = "FNJV"
 *     u32 version    = 1
 *     u32 progCount  = N
 *     u32 opMask     = per-build extra mask XORed with invPerm entries
 *     u8  invPerm[256] (each byte XORed with (opMask + i) & 0xFF)
 *   Repeated progCount times:
 *     u32 defIdx
 *     u32 callerStrIdx
 *     u32 retKind
 *     u32 flags
 *     u32 wCount
 *     u32 rCount
 *     u32 methodKey
 *     u32 paramCount
 *     u32 codeWords
 *     u32 const64Count
 *     u32 handlerCount
 *     u32 paramSpecs[paramCount]   : (reg << 16) | (kind & 0xFFFF)
 *     u32 encCode[codeWords]       : permuted + rolling-keystream encrypted
 *     u64 const64[const64Count]    : XORed with rolling 64-bit mask derived from methodKey
 *     Handler[handlerCount]        : {u32 startPc, u32 endPc, u32 handlerPc, i32 catchStrIdx, u32 excReg}
 */
public final class NativeVmSerializer {
    private NativeVmSerializer() {}

    public static byte[] serialize(Collection<NativeVmProgram> programs, long buildSeed) {
        if (programs.size() > NativeVmIsa.MAX_PROGS) {
            throw new CapabilityRejected("serialize", "native-vm", "<fnjv>", "NVM_ABI_LIMIT",
                    "FNJV program count exceeds ABI limit: " + programs.size());
        }
        Set<Integer> seenDefs = new HashSet<>();
        for (NativeVmProgram p : programs) {
            String id = p.identity != null ? p.identity.toString() : ("def#" + p.defIdx);
            if (p.defIdx < 0 || p.defIdx > NativeVmIsa.MAX_DEF_IDX) {
                throw new CapabilityRejected("serialize", "native-vm", id, "NVM_ABI_LIMIT", "defIdx out of ABI range: " + p.defIdx);
            }
            if (!seenDefs.add(p.defIdx)) {
                throw new CapabilityRejected("serialize", "native-vm", id, "NVM_ABI_LIMIT", "duplicate defIdx: " + p.defIdx);
            }
            if (p.wCount <= 0 || p.wCount > NativeVmIsa.MAX_REGS || p.rCount <= 0 || p.rCount > NativeVmIsa.MAX_REGS) {
                throw new CapabilityRejected("serialize", "native-vm", id, "NVM_ABI_LIMIT", "register count exceeds ABI limit");
            }
            if (p.paramRegs.length > NativeVmIsa.MAX_PARAMS
                    || p.rawCode.length == 0 || p.rawCode.length > NativeVmIsa.MAX_CODE_WORDS
                    || p.const64.length > NativeVmIsa.MAX_CONST64
                    || p.handlers.length > NativeVmIsa.MAX_HANDLERS) {
                throw new CapabilityRejected("serialize", "native-vm", id, "NVM_ABI_LIMIT", "FNJV program section exceeds ABI limit");
            }
        }
        byte[] perm = NativeVmIsa.buildPermutation(buildSeed);
        byte[] invPerm = NativeVmIsa.invertPermutation(perm);
        int opMask = (int) ((buildSeed ^ (buildSeed >>> 32)) * 0x9E3779B9L) | 1;

        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(512, programs.size() * 256));
        out.write(NativeVmIsa.MAGIC, 0, 4);
        putU32(out, NativeVmIsa.ABI_VERSION);
        putU32(out, programs.size());
        putU32(out, opMask);
        for (int i = 0; i < 256; i++) {
            out.write((invPerm[i] ^ ((opMask + i * 31) & 0xFF)) & 0xFF);
        }

        for (NativeVmProgram p : programs) {
            putU32(out, p.defIdx);
            putU32(out, p.callerStrIdx);
            putU32(out, p.retKind);
            putU32(out, p.flags);
            putU32(out, p.wCount);
            putU32(out, p.rCount);
            putU32(out, p.methodKey);
            putU32(out, p.paramRegs.length);
            putU32(out, p.rawCode.length);
            putU32(out, p.const64.length);
            putU32(out, p.handlers.length);

            for (int i = 0; i < p.paramRegs.length; i++) {
                putU32(out, ((p.paramRegs[i] & 0xFFFF) << 16) | (p.paramKinds[i] & 0xFFFF));
            }

            // Permute opcode byte at every instruction boundary, then apply rolling keystream.
            int[] enc = p.rawCode.clone();
            for (int off : p.opcodeWordOffsets) {
                int w0 = enc[off];
                int canonical = w0 & 0xFF;
                int wire = perm[canonical] & 0xFF;
                enc[off] = (w0 & ~0xFF) | wire;
            }
            for (int pc = 0; pc < enc.length; pc++) {
                putU32(out, enc[pc] ^ NativeVmIsa.ks(p.methodKey, pc));
            }

            for (int i = 0; i < p.const64.length; i++) {
                long km = (((long) NativeVmIsa.ks(p.methodKey ^ 0x517CC1B7, i * 2)) << 32)
                        | (NativeVmIsa.ks(p.methodKey ^ 0x517CC1B7, i * 2 + 1) & 0xFFFFFFFFL);
                putU64(out, p.const64[i] ^ km);
            }

            for (NativeVmProgram.HandlerEntry h : p.handlers) {
                putU32(out, h.startPc);
                putU32(out, h.endPc);
                putU32(out, h.handlerPc);
                putU32(out, h.catchStrIdx);
                putU32(out, h.excReg);
            }
        }
        return out.toByteArray();
    }

    /** Seals serialized FNJV bytes with ChaCha20-Poly1305 AEAD bound to ('FNJV', len, progCount). */
    public static BlobPacker.SealedBlob pack(byte[] plainFnjv, int progCount, byte[] key, byte[] nonce) {
        byte[] data = plainFnjv.clone();
        byte[] aad = BlobPacker.makeSectionAad('F', 'N', 'J', 'V', data.length, progCount);
        byte[] tag = ChaCha20.sealInPlace(data, 0, data.length, aad, 0, aad.length, key, nonce);
        return new BlobPacker.SealedBlob(data, tag);
    }

    private static void putU32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
    }

    private static void putU64(ByteArrayOutputStream out, long v) {
        putU32(out, (int) v);
        putU32(out, (int) (v >>> 32));
    }
}
