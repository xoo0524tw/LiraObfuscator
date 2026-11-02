package net.allenpixel.obfuscator.nativetool.pack;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Packs the compiled native library into the encrypted resource the loader reads. */
public final class BlobPacker {
    public static final byte[] RESOURCE_MAGIC = {'F', 'N', 'J', 'L'};

    private BlobPacker() {}

    /** Header layout: magic[4] | mask u32 | maskedKey[32] | payload (keystream-encrypted DEFLATE of the lib). */
    public static byte[] pack(byte[] library) {
        SecureRandom rng = new SecureRandom();
        byte[] key = new byte[32];
        rng.nextBytes(key);
        int mask = rng.nextInt();
        byte[] masked = new byte[32];
        for (int i = 0; i < 32; i++) masked[i] = (byte) (key[i] ^ (mask >> ((i % 4) * 8)));

        byte[] deflated = deflate(library);
        Keystream.crypt(deflated, 0, deflated.length, key);

        ByteArrayOutputStream out = new ByteArrayOutputStream(deflated.length + 64);
        out.write(RESOURCE_MAGIC, 0, 4);
        writeU32(out, mask);
        out.write(masked, 0, 32);
        writeU32(out, deflated.length);
        out.write(deflated, 0, deflated.length);
        return out.toByteArray();
    }

    /** In-DLL bytecode blob: magic "FNJC" prepended to the code stream, keystream-encrypted with key2. */
    public static byte[] packBytecode(byte[] stream, byte[] key) {
        byte[] data = new byte[stream.length];
        System.arraycopy(stream, 0, data, 0, stream.length);
        Keystream.crypt(data, 0, data.length, key);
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
