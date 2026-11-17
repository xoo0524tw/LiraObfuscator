package net.allenpixel.obfuscator.nativetool.pack;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Packs the compiled native library into the encrypted resource the loader reads. */
public final class BlobPacker {
    public static final byte[] RESOURCE_MAGIC = {'F', 'N', 'J', 'L'};

    private BlobPacker() {}

    /** Header layout: magic[4] | mask u32 | maskedKey[32] | nonce[12] | len u32 | payload (ChaCha20-encrypted DEFLATE of the lib). */
    public static byte[] pack(byte[] library) {
        SecureRandom rng = new SecureRandom();
        byte[] key = new byte[32];
        rng.nextBytes(key);
        byte[] nonce = new byte[12];
        rng.nextBytes(nonce);
        int mask = rng.nextInt();
        byte[] masked = new byte[32];
        for (int i = 0; i < 32; i++) masked[i] = (byte) (key[i] ^ (mask >> ((i % 4) * 8)));

        byte[] deflated = deflate(library);
        ChaCha20.crypt(deflated, 0, deflated.length, key, nonce);

        ByteArrayOutputStream out = new ByteArrayOutputStream(deflated.length + 64);
        out.write(RESOURCE_MAGIC, 0, 4);
        writeU32(out, mask);
        out.write(masked, 0, 32);
        out.write(nonce, 0, 12);
        writeU32(out, deflated.length);
        out.write(deflated, 0, deflated.length);
        return out.toByteArray();
    }

    /** In-DLL bytecode blob: magic "FNJC" prepended to the code stream, ChaCha20-encrypted with derived key. */
    public static byte[] packBytecode(byte[] stream, byte[] key, byte[] nonce) {
        byte[] data = new byte[stream.length];
        System.arraycopy(stream, 0, data, 0, stream.length);
        ChaCha20.crypt(data, 0, data.length, key, nonce);
        return data;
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
        inf.setInput(src);
        ByteArrayOutputStream out = new ByteArrayOutputStream(src.length * 2);
        byte[] buf = new byte[8192];
        while (!inf.finished()) {
            int n = inf.inflate(buf);
            if (n == 0 && inf.needsInput()) throw new IllegalStateException("truncated blob");
            out.write(buf, 0, n);
        }
        inf.end();
        return out.toByteArray();
    }

    private static void writeU32(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }
}
