package net.allenpixel.obfuscator.nativetool.pack;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Packs the compiled native library and in-DLL bytecode/string blobs with RFC 8439 ChaCha20-Poly1305 AEAD. */
public final class BlobPacker {
    /** Versioned authenticated resource header magic (replaces unauthenticated FNJL). */
    public static final byte[] RESOURCE_MAGIC = {'F', 'N', 'J', '2'};

    public static final class SealedBlob {
        public final byte[] ciphertext;
        public final byte[] tag;

        public SealedBlob(byte[] ciphertext, byte[] tag) {
            this.ciphertext = ciphertext;
            this.tag = tag;
        }
    }

    private static final SecureRandom RNG = new SecureRandom();

    private BlobPacker() {}

    /** Header (56B, authenticated as AAD):
     *    magic[4]='FNJ2' | mask u32 | maskedKey[32] | nonce[12] | payloadLen u32
     *  Body:
     *    ciphertext[payloadLen] (ChaCha20-encrypted DEFLATE of the lib, counter=1) | tag[16] (Poly1305) */
    public static byte[] pack(byte[] library) {
        byte[] key = new byte[32];
        RNG.nextBytes(key);
        byte[] nonce = new byte[12];
        RNG.nextBytes(nonce);
        int mask = RNG.nextInt();
        byte[] masked = maskKey(key, mask);

        byte[] deflated = deflate(library);

        byte[] header = new byte[56];
        System.arraycopy(RESOURCE_MAGIC, 0, header, 0, 4);
        putU32Be(header, 4, mask);
        System.arraycopy(masked, 0, header, 8, 32);
        System.arraycopy(nonce, 0, header, 40, 12);
        putU32Be(header, 52, deflated.length);

        byte[] tag = ChaCha20.sealInPlace(deflated, 0, deflated.length, header, 0, header.length, key, nonce);

        ByteArrayOutputStream out = new ByteArrayOutputStream(header.length + deflated.length + tag.length);
        out.write(header, 0, header.length);
        out.write(deflated, 0, deflated.length);
        out.write(tag, 0, tag.length);
        return out.toByteArray();
    }

    /** In-DLL bytecode blob: "FNJC" + code stream, ChaCha20-Poly1305 AEAD bound to (magic, len, mdefCount). */
    public static SealedBlob packBytecode(byte[] stream, int mdefCount, byte[] key, byte[] nonce) {
        byte[] data = stream.clone();
        byte[] aad = makeSectionAad('F', 'N', 'J', 'C', data.length, mdefCount);
        byte[] tag = ChaCha20.sealInPlace(data, 0, data.length, aad, 0, aad.length, key, nonce);
        return new SealedBlob(data, tag);
    }

    /** In-DLL string table blob: "FNJS" + NUL-terminated modified UTF-8 strings, ChaCha20-Poly1305 AEAD. */
    public static SealedBlob packStrings(List<byte[]> strings, byte[] key, byte[] nonce) {
        int total = 4;
        for (byte[] s : strings) total += s.length + 1;
        byte[] plain = new byte[total];
        plain[0] = 'F'; plain[1] = 'N'; plain[2] = 'J'; plain[3] = 'S';
        int pos = 4;
        for (byte[] s : strings) {
            System.arraycopy(s, 0, plain, pos, s.length);
            pos += s.length;
            plain[pos++] = 0;
        }
        byte[] aad = makeSectionAad('F', 'N', 'J', 'S', plain.length, strings.size());
        byte[] tag = ChaCha20.sealInPlace(plain, 0, plain.length, aad, 0, aad.length, key, nonce);
        return new SealedBlob(plain, tag);
    }

    public static byte[] maskKey(byte[] key, int mask) {
        byte[] masked = new byte[32];
        for (int i = 0; i < 32; i++) masked[i] = (byte) (key[i] ^ (mask >>> ((i % 4) * 8)));
        return masked;
    }

    public static byte[] makeSectionAad(char c0, char c1, char c2, char c3, int blobLen, int count) {
        byte[] aad = new byte[12];
        aad[0] = (byte) c0; aad[1] = (byte) c1; aad[2] = (byte) c2; aad[3] = (byte) c3;
        putU32Le(aad, 4, blobLen);
        putU32Le(aad, 8, count);
        return aad;
    }

    public static byte[] deflate(byte[] src) {
        Deflater def = new Deflater(Deflater.BEST_COMPRESSION, true);
        def.setInput(src);
        def.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream(src.length / 2 + 64);
        byte[] buf = new byte[8192];
        while (!def.finished()) {
            int n = def.deflate(buf);
            out.write(buf, 0, n);
        }
        def.end();
        return out.toByteArray();
    }

    public static byte[] inflate(byte[] src) throws Exception {
        Inflater inf = new Inflater(true);
        try {
            byte[] padded = java.util.Arrays.copyOf(src, src.length + 1);
            inf.setInput(padded);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(src.length * 2, 64));
            byte[] buf = new byte[8192];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && inf.needsInput()) throw new IllegalStateException("truncated blob");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            inf.end();
        }
    }

    private static void putU32Be(byte[] out, int off, int v) {
        out[off] = (byte) (v >>> 24);
        out[off + 1] = (byte) (v >>> 16);
        out[off + 2] = (byte) (v >>> 8);
        out[off + 3] = (byte) v;
    }

    private static void putU32Le(byte[] out, int off, int v) {
        out[off] = (byte) v;
        out[off + 1] = (byte) (v >>> 8);
        out[off + 2] = (byte) (v >>> 16);
        out[off + 3] = (byte) (v >>> 24);
    }
}
