package net.allenpixel.obfuscator.nativetool.pack;

import net.allenpixel.obfuscator.nativeloader.NativeLoader;
import net.allenpixel.obfuscator.nativetool.gen.CEmitter;
import net.allenpixel.obfuscator.nativetool.serialize.Conversion;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Verifies RFC 8439 ChaCha20-Poly1305 AEAD, NativeLoader tamper rejection, and encrypted DLL string tables. */
public final class AeadPackerCheck {
    private static int checks;

    private static void check(boolean ok, String msg) {
        checks++;
        if (!ok) throw new AssertionError("FAIL: " + msg);
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static byte[] callLoaderUnpack(byte[] blob) throws Throwable {
        Class<?> cls = Class.forName("net.allenpixel.obfuscator.nativeloader.NativeLoader$ChaCha20");
        Method m = cls.getDeclaredMethod("unpack", byte[].class);
        m.setAccessible(true);
        try {
            return (byte[]) m.invoke(null, (Object) blob);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static void expectReject(byte[] blob, String label) {
        try {
            callLoaderUnpack(blob);
            throw new AssertionError("FAIL: expected tamper rejection for " + label);
        } catch (IllegalStateException expected) {
            checks++;
        } catch (Throwable unexpected) {
            throw new AssertionError("FAIL: expected IllegalStateException for " + label + ", got " + unexpected, unexpected);
        }
    }

    public static void main(String[] args) throws Throwable {
        // 1. RFC 8439 Section 2.8.2 ChaCha20-Poly1305 AEAD KAT
        byte[] key = hex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f");
        byte[] nonce = hex("070000004041424344454647");
        byte[] aad = hex("50515253c0c1c2c3c4c5c6c7");
        byte[] plain = ("Ladies and Gentlemen of the class of '99: If I could offer you only one tip "
                + "for the future, sunscreen would be it.").getBytes(StandardCharsets.US_ASCII);
        byte[] expectedTag = hex("1ae10b594f09e26a7e902ecbd0600691");

        byte[] buf = plain.clone();
        byte[] tag = ChaCha20.sealInPlace(buf, 0, buf.length, aad, 0, aad.length, key, nonce);
        check(Arrays.equals(tag, expectedTag), "RFC 8439 2.8.2 AEAD tag matches");
        check(!Arrays.equals(buf, plain), "ciphertext differs from plaintext");

        // Tamper checks on ChaCha20.openInPlace
        byte[] ctTampered = buf.clone();
        ctTampered[0] ^= 1;
        check(!ChaCha20.openInPlace(ctTampered, 0, ctTampered.length, aad, 0, aad.length, tag, 0, key, nonce),
                "openInPlace rejects ciphertext flip");
        check(ctTampered[0] == (byte) (buf[0] ^ 1), "openInPlace does not mutate ciphertext on tag failure");

        byte[] aadTampered = aad.clone();
        aadTampered[3] ^= 0x40;
        byte[] ctCopy = buf.clone();
        check(!ChaCha20.openInPlace(ctCopy, 0, ctCopy.length, aadTampered, 0, aadTampered.length, tag, 0, key, nonce),
                "openInPlace rejects AAD flip");

        byte[] tagTampered = tag.clone();
        tagTampered[15] ^= 0x80;
        ctCopy = buf.clone();
        check(!ChaCha20.openInPlace(ctCopy, 0, ctCopy.length, aad, 0, aad.length, tagTampered, 0, key, nonce),
                "openInPlace rejects tag flip");

        ctCopy = buf.clone();
        check(ChaCha20.openInPlace(ctCopy, 0, ctCopy.length, aad, 0, aad.length, tag, 0, key, nonce),
                "openInPlace accepts authentic ciphertext");
        check(Arrays.equals(ctCopy, plain), "openInPlace restores exact plaintext");

        // 2. BlobPacker.pack -> NativeLoader.unpack roundtrip & tamper rejection
        byte[] samplePayload = new byte[8192];
        for (int i = 0; i < samplePayload.length; i++) samplePayload[i] = (byte) ((i * 31) ^ (i >>> 3));
        byte[] packed = BlobPacker.pack(samplePayload);
        check(packed[0] == 'F' && packed[1] == 'N' && packed[2] == 'J' && packed[3] == '2', "FNJ2 outer magic");
        byte[] unpacked = callLoaderUnpack(packed);
        check(Arrays.equals(unpacked, samplePayload), "NativeLoader.unpack roundtrips FNJ2 payload");

        byte[] emptyPacked = BlobPacker.pack(new byte[0]);
        check(Arrays.equals(callLoaderUnpack(emptyPacked), new byte[0]), "NativeLoader.unpack roundtrips empty payload");

        byte[] legacyMagic = packed.clone();
        legacyMagic[3] = 'L';
        expectReject(legacyMagic, "legacy FNJL magic");

        byte[] flippedMask = packed.clone();
        flippedMask[5] ^= 0x01;
        expectReject(flippedMask, "header mask flip");

        byte[] flippedKey = packed.clone();
        flippedKey[12] ^= 0x10;
        expectReject(flippedKey, "header maskedKey flip");

        byte[] flippedNonce = packed.clone();
        flippedNonce[44] ^= 0x20;
        expectReject(flippedNonce, "header nonce flip");

        byte[] flippedLen = packed.clone();
        flippedLen[55] ^= 0x01;
        expectReject(flippedLen, "header payloadLen flip");

        byte[] flippedCt = packed.clone();
        flippedCt[56] ^= 0x04;
        expectReject(flippedCt, "ciphertext flip");

        byte[] flippedTag = packed.clone();
        flippedTag[flippedTag.length - 1] ^= 0x02;
        expectReject(flippedTag, "tag flip");

        expectReject(Arrays.copyOf(packed, packed.length - 1), "truncated blob");
        expectReject(Arrays.copyOf(packed, packed.length + 1), "trailing byte");

        // 3. In-DLL bytecode & string table AEAD + zero-plaintext CEmitter verification
        Conversion conv = new Conversion();
        int clsIdx = conv.str.add("com/secret/AuthLicense".getBytes(StandardCharsets.UTF_8));
        int nameIdx = conv.str.add("verifyMasterKey".getBytes(StandardCharsets.UTF_8));
        int descIdx = conv.str.add("()V".getBytes(StandardCharsets.UTF_8));
        conv.str.add("TOP_SECRET_MARKER_9911".getBytes(StandardCharsets.UTF_8));
        conv.codeBlobs.add(new byte[]{(byte) 0xB1});
        conv.methodDefs.add(new Integer[]{clsIdx, nameIdx, descIdx, 1, 0, 1, 0, 0, 0, 0});
        CEmitter.ClassRec cr = new CEmitter.ClassRec();
        cr.nameStr = clsIdx;
        cr.remapBase = 0;
        cr.natives.add(new Integer[]{nameIdx, descIdx, 0});

        byte[] codeStream = new byte[]{'F', 'N', 'J', 'C', (byte) 0xB1};
        BlobPacker.SealedBlob sealedCode = BlobPacker.packBytecode(codeStream, 1, key, nonce);
        BlobPacker.SealedBlob sealedStr = BlobPacker.packStrings(conv.str.strings, key, nonce);

        // Verify AAD binding on sealedCode & sealedStr
        byte[] codeOpen = sealedCode.ciphertext.clone();
        byte[] wrongCodeAad = BlobPacker.makeSectionAad('F', 'N', 'J', 'C', codeOpen.length, 2);
        check(!ChaCha20.openInPlace(codeOpen, 0, codeOpen.length, wrongCodeAad, 0, wrongCodeAad.length,
                sealedCode.tag, 0, key, nonce), "packBytecode binds mdefCount in AAD");
        byte[] rightCodeAad = BlobPacker.makeSectionAad('F', 'N', 'J', 'C', codeOpen.length, 1);
        check(ChaCha20.openInPlace(codeOpen, 0, codeOpen.length, rightCodeAad, 0, rightCodeAad.length,
                sealedCode.tag, 0, key, nonce) && Arrays.equals(codeOpen, codeStream),
                "packBytecode opens with matching AAD");

        byte[] strOpen = sealedStr.ciphertext.clone();
        byte[] rightStrAad = BlobPacker.makeSectionAad('F', 'N', 'J', 'S', strOpen.length, conv.str.strings.size());
        check(ChaCha20.openInPlace(strOpen, 0, strOpen.length, rightStrAad, 0, rightStrAad.length,
                sealedStr.tag, 0, key, nonce), "packStrings opens with matching AAD");
        check(strOpen[0] == 'F' && strOpen[1] == 'N' && strOpen[2] == 'J' && strOpen[3] == 'S', "FNJS magic");

        int mask = 0x5A3CA5C3;
        String generatedC = new CEmitter(
                conv, Collections.singletonList(cr),
                sealedCode, BlobPacker.maskKey(key, mask), mask, nonce,
                sealedStr, BlobPacker.maskKey(key, ~mask), ~mask, nonce).emit();
        check(!generatedC.contains("AuthLicense"), "generated C contains no plaintext class name");
        check(!generatedC.contains("verifyMasterKey"), "generated C contains no plaintext method name");
        check(!generatedC.contains("TOP_SECRET_MARKER_9911"), "generated C contains no plaintext string literal");
        check(!generatedC.contains("fnj_strs"), "generated C no longer emits plaintext fnj_strs table");
        check(!generatedC.contains("\"getName\"") && !generatedC.contains("RegisterNatives failed"),
                "generated C delegates registration to fnj_register_target with zero plaintext strings");
        check(generatedC.contains("fnj_register_target("), "generated C calls fnj_register_target");
        check(generatedC.contains("fnj_str_blob"), "generated C emits encrypted fnj_str_blob");
        check(generatedC.contains("fnj_blob_tag"), "generated C emits AEAD fnj_blob_tag");

        System.out.println("AEAD packer checks passed: " + checks);
    }
}
