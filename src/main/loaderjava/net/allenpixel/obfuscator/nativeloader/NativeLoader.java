package net.allenpixel.obfuscator.nativeloader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.Inflater;

/**
 * Runtime loader injected into protected jars. First touch (from a transformed class's
 * clinit calling registerNatives0) unpacks, decrypts and loads the native library, then
 * the JNI export registers that class's natives. Compiled with --release 8.
 */
public final class NativeLoader {
    private static boolean loaded;

    static {
        load0();
    }

    private NativeLoader() {}

    public static void registerNatives0(Class<?> target) {
        if(target.getClassLoader()!=NativeLoader.class.getClassLoader())
            throw new IllegalStateException("NATIVE_LOADER_CONTEXT_MISMATCH: native owners and NativeLoader must share their defining loader");
        java.security.CodeSource runtime=NativeLoader.class.getProtectionDomain().getCodeSource();
        java.security.CodeSource owner=target.getProtectionDomain().getCodeSource();
        if(runtime==null || owner==null || runtime.getLocation()==null || owner.getLocation()==null ||
                !runtime.getLocation().toExternalForm().equals(owner.getLocation().toExternalForm()))
            throw new IllegalStateException("NATIVE_ARTIFACT_CONTEXT_MISMATCH: native owners and NativeLoader must share their artifact origin");
        registerNatives1(target);
    }
    private static native void registerNatives1(Class<?> target);

    /** Called only by a private Java helper in the original constructor caller. */
    public static void checkConstructor(java.lang.invoke.MethodHandles.Lookup caller,Class<?> owner,String descriptor) {
        try {
            java.lang.invoke.MethodType type=java.lang.invoke.MethodType.fromMethodDescriptorString(descriptor,caller.lookupClass().getClassLoader());
            caller.findConstructor(owner,type);
        } catch(NoSuchMethodException e) { throw new NoSuchMethodError(e.getMessage()); }
        catch(IllegalAccessException e) { throw new IllegalAccessError(e.getMessage()); }
    }

    private static synchronized void load0() {
        if (loaded) return;
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            String arch = System.getProperty("os.arch", "").toLowerCase();
            if (!arch.equals("amd64") && !arch.equals("x86_64"))
                throw new IllegalStateException("Unsupported architecture: " + arch + "; native trial requires x64 JVM");
            String res;
            if (os.contains("win")) res = "native_x64_windows.bin";
            else if (os.contains("mac") || os.contains("darwin")) res = "native_x64_macos.bin";
            else if (os.contains("linux")) res = "native_x64_linux.bin";
            else throw new IllegalStateException("Unsupported operating system: " + os);

            byte[] enc = read("/net/allenpixel/obfuscator/nativeloader/" + res);
            byte[] lib = unpack(enc);

            String ext = os.contains("win") ? ".dll" : (os.contains("mac") || os.contains("darwin") ? ".dylib" : ".so");
            final File f = File.createTempFile("fnj", ext);
            f.deleteOnExit();
            try (FileOutputStream fo = new FileOutputStream(f)) {
                fo.write(lib);
            }
            System.load(f.getAbsolutePath());
            if (!f.delete()) {
                // best effort; Windows locks loaded DLLs until process exit
            }
            loaded = true;
        } catch (Throwable t) {
            UnsatisfiedLinkError error = new UnsatisfiedLinkError("lira-native: " + t);
            error.initCause(t);
            throw error;
        }
    }

    private static byte[] read(String path) throws Exception {
        try (InputStream in = NativeLoader.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("resource missing: " + path);
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static final int MAX_UNPACKED_BYTES = 128 * 1024 * 1024;

    /** Header: magic[4]='FNJL' | mask u32 | maskedKey[32] | nonce[12] | payloadLen u32 | payload. */
    private static byte[] unpack(byte[] b) throws Exception {
        if (b.length < 56 || b[0] != 'F' || b[1] != 'N' || b[2] != 'J' || b[3] != 'L')
            throw new IllegalStateException("bad blob");
        int mask = u32(b, 4);
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) (b[8 + i] ^ (mask >> ((i % 4) * 8)));
        byte[] nonce = new byte[12];
        System.arraycopy(b, 40, nonce, 0, 12);
        int len = u32(b, 52);
        if (len < 0 || 56 + (long) len > b.length) throw new IllegalStateException("bad blob length");
        byte[] payload = new byte[len];
        System.arraycopy(b, 56, payload, 0, len);
        ChaCha20.crypt(payload, 0, len, key, nonce);
        Inflater inf = new Inflater(true);
        try {
            inf.setInput(payload);
            int initialCap = (int) Math.min(Math.max((long) len * 2L, 64L), 1024L * 1024L);
            ByteArrayOutputStream out = new ByteArrayOutputStream(initialCap);
            byte[] buf = new byte[8192];
            int total = 0;
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && inf.needsInput()) throw new IllegalStateException("truncated blob");
                total += n;
                if (total > MAX_UNPACKED_BYTES) throw new IllegalStateException("unpacked blob exceeds limit");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            inf.end();
        }
    }

    private static int u32(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    /** Bit-identical mirror of ChaCha20 in jnic_interp.c and the tool (RFC 8439). */
    private static final class ChaCha20 {
        private static int rotl(int x, int n) {
            return (x << n) | (x >>> (32 - n));
        }

        private static void quarterRound(int[] s, int a, int b, int c, int d) {
            s[a] += s[b]; s[d] = rotl(s[d] ^ s[a], 16);
            s[c] += s[d]; s[b] = rotl(s[b] ^ s[c], 12);
            s[a] += s[b]; s[d] = rotl(s[d] ^ s[a], 8);
            s[c] += s[d]; s[b] = rotl(s[b] ^ s[c], 7);
        }

        private static void chacha20Block(int[] out, int[] in) {
            System.arraycopy(in, 0, out, 0, 16);
            for (int i = 0; i < 10; i++) {
                quarterRound(out, 0, 4, 8, 12);
                quarterRound(out, 1, 5, 9, 13);
                quarterRound(out, 2, 6, 10, 14);
                quarterRound(out, 3, 7, 11, 15);
                quarterRound(out, 0, 5, 10, 15);
                quarterRound(out, 1, 6, 11, 12);
                quarterRound(out, 2, 7, 8, 13);
                quarterRound(out, 3, 4, 9, 14);
            }
            for (int i = 0; i < 16; i++) out[i] += in[i];
        }

        static void crypt(byte[] data, int off, int len, byte[] key, byte[] nonce) {
            int[] state = new int[16];
            state[0] = 0x61707865; state[1] = 0x3320646e; state[2] = 0x79622d32; state[3] = 0x6b206574;

            for (int i = 0; i < 8; i++) {
                state[4 + i] = (key[i * 4] & 0xff) | ((key[i * 4 + 1] & 0xff) << 8) |
                               ((key[i * 4 + 2] & 0xff) << 16) | ((key[i * 4 + 3] & 0xff) << 24);
            }

            state[12] = 0;
            for (int i = 0; i < 3; i++) {
                state[13 + i] = (nonce[i * 4] & 0xff) | ((nonce[i * 4 + 1] & 0xff) << 8) |
                                ((nonce[i * 4 + 2] & 0xff) << 16) | ((nonce[i * 4 + 3] & 0xff) << 24);
            }

            int[] block = new int[16];
            byte[] keystream = new byte[64];
            int pos = 0;

            while (pos < len) {
                chacha20Block(block, state);
                for (int i = 0; i < 16; i++) {
                    keystream[i * 4] = (byte) block[i];
                    keystream[i * 4 + 1] = (byte) (block[i] >>> 8);
                    keystream[i * 4 + 2] = (byte) (block[i] >>> 16);
                    keystream[i * 4 + 3] = (byte) (block[i] >>> 24);
                }

                int take = Math.min(64, len - pos);
                for (int i = 0; i < take; i++) {
                    data[off + pos + i] ^= keystream[i];
                }

                pos += 64;
                state[12]++;
            }
        }
    }
}
