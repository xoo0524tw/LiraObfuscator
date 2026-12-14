package net.allenpixel.obfuscator.nativeloader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.Inflater;

/**
 * Runtime loader injected into protected jars. First touch (from a transformed class's
 * clinit calling registerNatives0) verifies, decrypts and loads the native library, then
 * the JNI export registers that class's natives. Compiled with --release 8.
 */
public final class NativeLoader {
    private static boolean loaded;
    private static boolean reflective;
    private static volatile long envelope;

    static {
        load0();
    }

    private NativeLoader() {}

    /** Cross-layer capability envelope published once at native init (zero JNI overhead on hot reads). */
    public static long capabilityEnvelope() {
        return envelope;
    }

    public static void registerNatives0(Class<?> target) {
        if (target.getClassLoader() != NativeLoader.class.getClassLoader())
            throw new IllegalStateException("NATIVE_LOADER_CONTEXT_MISMATCH: native owners and NativeLoader must share their defining loader");
        java.security.CodeSource runtime = NativeLoader.class.getProtectionDomain().getCodeSource();
        java.security.CodeSource owner = target.getProtectionDomain().getCodeSource();
        if (runtime == null || owner == null || runtime.getLocation() == null || owner.getLocation() == null ||
                !runtime.getLocation().toExternalForm().equals(owner.getLocation().toExternalForm()))
            throw new IllegalStateException("NATIVE_ARTIFACT_CONTEXT_MISMATCH: native owners and NativeLoader must share their artifact origin");
        if (reflective) reflectRegister(target);
        else registerNatives1(target);
    }
    private static native void registerNatives1(Class<?> target);
    private static native long envelope0();
    private static native boolean reflectLoad(byte[] peBytes);
    private static native void reflectRegister(Class<?> target);
    private static native long reflectEnvelope();

    /** Called only by a private Java helper in the original constructor caller. */
    public static void checkConstructor(java.lang.invoke.MethodHandles.Lookup caller, Class<?> owner, String descriptor) {
        try {
            java.lang.invoke.MethodType type = java.lang.invoke.MethodType.fromMethodDescriptorString(descriptor, caller.lookupClass().getClassLoader());
            caller.findConstructor(owner, type);
        } catch (NoSuchMethodException e) { throw new NoSuchMethodError(e.getMessage()); }
        catch (IllegalAccessException e) { throw new IllegalAccessError(e.getMessage()); }
    }

    private static synchronized void load0() {
        if (loaded) return;
        try {
            String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
            String arch = System.getProperty("os.arch", "").toLowerCase(java.util.Locale.ROOT);
            if (!arch.equals("amd64") && !arch.equals("x86_64"))
                throw new IllegalStateException("Unsupported architecture: " + arch + "; native trial requires x64 JVM");
            boolean isWin = os.contains("win");
            String resPath;
            if (isWin) resPath = "/net/allenpixel/obfuscator/nativeloader/native_x64_windows.bin";
            else if (os.contains("mac") || os.contains("darwin")) resPath = "/net/allenpixel/obfuscator/nativeloader/native_x64_macos.bin";
            else if (os.contains("linux")) resPath = "/net/allenpixel/obfuscator/nativeloader/native_x64_linux.bin";
            else throw new IllegalStateException("Unsupported operating system: " + os);

            byte[] enc = read(resPath);
            byte[] lib = ChaCha20.unpack(enc);
            try {
                if (isWin && !Boolean.getBoolean("lira.native.noReflect") && tryReflectiveLoad(lib)) {
                    reflective = true;
                    envelope = reflectEnvelope();
                    loaded = true;
                    return;
                }

                String ext = isWin ? ".dll" : (os.contains("mac") || os.contains("darwin") ? ".dylib" : ".so");
                loadTempLibrary(lib, ext);
                envelope = envelope0();
                loaded = true;
            } finally {
                java.util.Arrays.fill(lib, (byte) 0);
            }
        } catch (Throwable t) {
            UnsatisfiedLinkError error = new UnsatisfiedLinkError("lira-native: " + t);
            error.initCause(t);
            throw error;
        }
    }

    private static boolean tryReflectiveLoad(byte[] corePe) throws Exception {
        byte[] bootEnc = readOptional("/net/allenpixel/obfuscator/nativeloader/native_x64_windows_boot.bin");
        if (bootEnc == null) return false;
        // Fail closed on AEAD tampering/corruption of the reflective bootstrap instead of silently downgrading.
        byte[] bootDll = ChaCha20.unpack(bootEnc);
        try {
            loadTempLibrary(bootDll, ".dll");
            return reflectLoad(corePe);
        } catch (Throwable ignored) {
            return false;
        } finally {
            java.util.Arrays.fill(bootDll, (byte) 0);
        }
    }

    private static void loadTempLibrary(byte[] bytes, String ext) throws Exception {
        long entropy = System.nanoTime() ^ ((long) System.identityHashCode(bytes) << 32) ^ Thread.currentThread().getId();
        String prefix = "rt" + Long.toHexString(entropy & 0xFFFFFFFFL);
        String customTmp = System.getProperty("lira.native.tmpDir");
        java.nio.file.Path dirPath = null;
        if (customTmp != null && !customTmp.trim().isEmpty()) {
            dirPath = java.nio.file.Paths.get(customTmp.trim());
            java.nio.file.Files.createDirectories(dirPath);
            if (!java.nio.file.Files.isDirectory(dirPath)) {
                throw new IllegalStateException("Cannot create lira.native.tmpDir: " + dirPath);
            }
        }
        java.nio.file.Path p;
        if (File.separatorChar == '/') {
            java.util.Set<java.nio.file.attribute.PosixFilePermission> ownerOnly =
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwx------");
            java.nio.file.attribute.FileAttribute<java.util.Set<java.nio.file.attribute.PosixFilePermission>> attr =
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(ownerOnly);
            java.nio.file.Path base = (dirPath != null)
                    ? dirPath
                    : java.nio.file.Paths.get(System.getProperty("java.io.tmpdir", "/tmp"));
            if (base.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                p = java.nio.file.Files.createTempFile(base, prefix, ext, attr);
                try {
                    java.nio.file.Files.setPosixFilePermissions(p, ownerOnly);
                    if (!ownerOnly.equals(java.nio.file.Files.getPosixFilePermissions(p))) {
                        throw new java.io.IOException("Failed to enforce owner-only permissions on temp library");
                    }
                } catch (Throwable t) {
                    try { java.nio.file.Files.deleteIfExists(p); } catch (Throwable ignored) {}
                    throw t;
                }
            } else {
                p = java.nio.file.Files.createTempFile(base, prefix, ext);
                File fCheck = p.toFile();
                boolean ok = fCheck.setReadable(false, false)
                        && fCheck.setWritable(false, false)
                        && fCheck.setExecutable(false, false)
                        && fCheck.setReadable(true, true)
                        && fCheck.setWritable(true, true)
                        && fCheck.setExecutable(true, true);
                if (!ok) {
                    try { java.nio.file.Files.deleteIfExists(p); } catch (Throwable ignored) {}
                    throw new java.io.IOException("Failed to enforce owner-only permissions on temp library");
                }
            }
        } else {
            p = (dirPath != null)
                    ? java.nio.file.Files.createTempFile(dirPath, prefix, ext)
                    : java.nio.file.Files.createTempFile(prefix, ext);
        }
        final File f = p.toFile();
        f.deleteOnExit();
        try {
            try (FileOutputStream fo = new FileOutputStream(f)) {
                fo.write(bytes);
            }
            System.load(f.getAbsolutePath());
        } catch (Throwable t) {
            try { java.nio.file.Files.deleteIfExists(p); } catch (Throwable ignored) {}
            throw t;
        }
        if (!f.delete()) {
            // best effort; Windows locks loaded DLLs until process exit
        }
    }

    private static byte[] readOptional(String path) throws Exception {
        try (InputStream in = NativeLoader.class.getResourceAsStream(path)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static byte[] read(String path) throws Exception {
        byte[] data = readOptional(path);
        if (data == null) throw new IllegalStateException("resource missing: " + path);
        return data;
    }

    /** Bit-identical Java 8 mirror of RFC 8439 ChaCha20-Poly1305 in ChaCha20.java and jnic_interp.c. */
    static final class ChaCha20 {
        private static final int HEADER_LEN = 56;
        private static final int TAG_LEN = 16;
        private static final int MAX_UNPACKED_BYTES = 128 * 1024 * 1024;

        /** Header (56B AAD): magic[4]='FNJ2' | mask u32 | maskedKey[32] | nonce[12] | payloadLen u32
         *  Body: ciphertext[payloadLen] | poly1305Tag[16]. */
        static byte[] unpack(byte[] b) throws Exception {
            if (b == null || b.length < HEADER_LEN + TAG_LEN
                    || b[0] != 'F' || b[1] != 'N' || b[2] != 'J' || b[3] != '2')
                throw new IllegalStateException("bad blob header");
            int mask = u32(b, 4);
            byte[] key = new byte[32];
            byte[] nonce = new byte[12];
            int len = u32(b, 52);
            if (len < 0 || HEADER_LEN + (long) len + TAG_LEN != b.length)
                throw new IllegalStateException("bad blob length");
            byte[] payload = new byte[len + 1];
            try {
                for (int i = 0; i < 32; i++) key[i] = (byte) (b[8 + i] ^ (mask >>> ((i % 4) * 8)));
                System.arraycopy(b, 40, nonce, 0, 12);
                System.arraycopy(b, HEADER_LEN, payload, 0, len);
                if (!openInPlace(payload, 0, len, b, 0, HEADER_LEN, b, HEADER_LEN + len, key, nonce))
                    throw new IllegalStateException("blob authentication failed");
                Inflater inf = new Inflater(true);
                try {
                    // zlib nowrap=true requires one trailing dummy byte to signal stream completion on empty/byte-aligned streams.
                    inf.setInput(payload, 0, len + 1);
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
            } finally {
                java.util.Arrays.fill(key, (byte) 0);
                java.util.Arrays.fill(nonce, (byte) 0);
                java.util.Arrays.fill(payload, (byte) 0);
            }
        }

        private static int u32(byte[] b, int p) {
            return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
        }

        private static int rotl(int x, int n) {
            return (x << n) | (x >>> (32 - n));
        }

        private static int le32(byte[] b, int off) {
            return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8)
                    | ((b[off + 2] & 0xff) << 16) | ((b[off + 3] & 0xff) << 24);
        }

        private static void putLe32(byte[] b, int off, int v) {
            b[off] = (byte) v;
            b[off + 1] = (byte) (v >>> 8);
            b[off + 2] = (byte) (v >>> 16);
            b[off + 3] = (byte) (v >>> 24);
        }

        private static void putLe64(byte[] b, int off, long v) {
            putLe32(b, off, (int) v);
            putLe32(b, off + 4, (int) (v >>> 32));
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

        private static int[] initState(byte[] key, byte[] nonce, int counter) {
            int[] state = new int[16];
            state[0] = 0x61707865; state[1] = 0x3320646e; state[2] = 0x79622d32; state[3] = 0x6b206574;
            for (int i = 0; i < 8; i++) state[4 + i] = le32(key, i * 4);
            state[12] = counter;
            for (int i = 0; i < 3; i++) state[13 + i] = le32(nonce, i * 4);
            return state;
        }

        static void crypt(byte[] data, int off, int len, byte[] key, byte[] nonce, int counter) {
            int[] state = initState(key, nonce, counter);
            int[] block = new int[16];
            byte[] keystream = new byte[64];
            int pos = 0;
            while (pos < len) {
                chacha20Block(block, state);
                for (int i = 0; i < 16; i++) putLe32(keystream, i * 4, block[i]);
                int take = Math.min(64, len - pos);
                for (int i = 0; i < take; i++) data[off + pos + i] ^= keystream[i];
                pos += take;
                state[12]++;
            }
        }

        private static byte[] poly1305AeadTag(byte[] otk, byte[] aad, int aadOff, int aadLen,
                                              byte[] ct, int ctOff, int ctLen) {
            int t0 = le32(otk, 0), t1 = le32(otk, 4), t2 = le32(otk, 8), t3 = le32(otk, 12);
            long r0 = t0 & 0x03ffffffL;
            long r1 = ((t0 >>> 26) | (t1 << 6)) & 0x03ffff03L;
            long r2 = ((t1 >>> 20) | (t2 << 12)) & 0x03ffc0ffL;
            long r3 = ((t2 >>> 14) | (t3 << 18)) & 0x03f03fffL;
            long r4 = (t3 >>> 8) & 0x000fffffL;
            long s1 = r1 * 5L, s2 = r2 * 5L, s3 = r3 * 5L, s4 = r4 * 5L;
            long[] h = new long[5];

            polyUpdatePadded(h, aad, aadOff, aadLen, r0, r1, r2, r3, r4, s1, s2, s3, s4);
            polyUpdatePadded(h, ct, ctOff, ctLen, r0, r1, r2, r3, r4, s1, s2, s3, s4);
            byte[] lens = new byte[16];
            putLe64(lens, 0, aadLen & 0xffffffffL);
            putLe64(lens, 8, ctLen & 0xffffffffL);
            polyBlock(h, lens, 0, r0, r1, r2, r3, r4, s1, s2, s3, s4);

            long h0 = h[0], h1 = h[1], h2 = h[2], h3 = h[3], h4 = h[4];
            long c;
            c = h1 >>> 26; h1 &= 0x3ffffffL; h2 += c;
            c = h2 >>> 26; h2 &= 0x3ffffffL; h3 += c;
            c = h3 >>> 26; h3 &= 0x3ffffffL; h4 += c;
            c = h4 >>> 26; h4 &= 0x3ffffffL; h0 += c * 5L;
            c = h0 >>> 26; h0 &= 0x3ffffffL; h1 += c;

            long g0 = h0 + 5L; c = g0 >>> 26; g0 &= 0x3ffffffL;
            long g1 = h1 + c;  c = g1 >>> 26; g1 &= 0x3ffffffL;
            long g2 = h2 + c;  c = g2 >>> 26; g2 &= 0x3ffffffL;
            long g3 = h3 + c;  c = g3 >>> 26; g3 &= 0x3ffffffL;
            long g4 = h4 + c - (1L << 26);

            long mask = (g4 >>> 63) - 1L;
            h0 = (h0 & ~mask) | (g0 & mask);
            h1 = (h1 & ~mask) | (g1 & mask);
            h2 = (h2 & ~mask) | (g2 & mask);
            h3 = (h3 & ~mask) | (g3 & mask);
            h4 = (h4 & ~mask) | (g4 & mask);

            long w0 = (h0 | (h1 << 26)) & 0xffffffffL;
            long w1 = ((h1 >>> 6) | (h2 << 20)) & 0xffffffffL;
            long w2 = ((h2 >>> 12) | (h3 << 14)) & 0xffffffffL;
            long w3 = ((h3 >>> 18) | (h4 << 8)) & 0xffffffffL;

            long f = w0 + (le32(otk, 16) & 0xffffffffL); w0 = f & 0xffffffffL;
            f = w1 + (le32(otk, 20) & 0xffffffffL) + (f >>> 32); w1 = f & 0xffffffffL;
            f = w2 + (le32(otk, 24) & 0xffffffffL) + (f >>> 32); w2 = f & 0xffffffffL;
            f = w3 + (le32(otk, 28) & 0xffffffffL) + (f >>> 32); w3 = f & 0xffffffffL;

            byte[] tag = new byte[16];
            putLe32(tag, 0, (int) w0);
            putLe32(tag, 4, (int) w1);
            putLe32(tag, 8, (int) w2);
            putLe32(tag, 12, (int) w3);
            return tag;
        }

        private static void polyUpdatePadded(long[] h, byte[] data, int off, int len,
                                             long r0, long r1, long r2, long r3, long r4,
                                             long s1, long s2, long s3, long s4) {
            int pos = 0;
            while (len - pos >= 16) {
                polyBlock(h, data, off + pos, r0, r1, r2, r3, r4, s1, s2, s3, s4);
                pos += 16;
            }
            int rem = len - pos;
            if (rem > 0) {
                byte[] pad = new byte[16];
                System.arraycopy(data, off + pos, pad, 0, rem);
                polyBlock(h, pad, 0, r0, r1, r2, r3, r4, s1, s2, s3, s4);
            }
        }

        private static void polyBlock(long[] h, byte[] m, int off,
                                      long r0, long r1, long r2, long r3, long r4,
                                      long s1, long s2, long s3, long s4) {
            long h0 = h[0] + (le32(m, off) & 0x03ffffffL);
            long h1 = h[1] + ((le32(m, off + 3) >>> 2) & 0x03ffffffL);
            long h2 = h[2] + ((le32(m, off + 6) >>> 4) & 0x03ffffffL);
            long h3 = h[3] + ((le32(m, off + 9) >>> 6) & 0x03ffffffL);
            long h4 = h[4] + ((le32(m, off + 12) >>> 8) & 0x00ffffffL) + (1L << 24);

            long d0 = h0 * r0 + h1 * s4 + h2 * s3 + h3 * s2 + h4 * s1;
            long d1 = h0 * r1 + h1 * r0 + h2 * s4 + h3 * s3 + h4 * s2;
            long d2 = h0 * r2 + h1 * r1 + h2 * r0 + h3 * s4 + h4 * s3;
            long d3 = h0 * r3 + h1 * r2 + h2 * r1 + h3 * r0 + h4 * s4;
            long d4 = h0 * r4 + h1 * r3 + h2 * r2 + h3 * r1 + h4 * r0;

            long c;
            c = d0 >>> 26; h0 = d0 & 0x3ffffffL; d1 += c;
            c = d1 >>> 26; h1 = d1 & 0x3ffffffL; d2 += c;
            c = d2 >>> 26; h2 = d2 & 0x3ffffffL; d3 += c;
            c = d3 >>> 26; h3 = d3 & 0x3ffffffL; d4 += c;
            c = d4 >>> 26; h4 = d4 & 0x3ffffffL; h0 += c * 5L;
            c = h0 >>> 26; h0 &= 0x3ffffffL;     h1 += c;
            h[0] = h0; h[1] = h1; h[2] = h2; h[3] = h3; h[4] = h4;
        }

        static boolean openInPlace(byte[] data, int off, int len,
                                   byte[] aad, int aadOff, int aadLen,
                                   byte[] tag, int tagOff,
                                   byte[] key, byte[] nonce) {
            int[] state = initState(key, nonce, 0);
            int[] block = new int[16];
            chacha20Block(block, state);
            byte[] otk = new byte[32];
            for (int i = 0; i < 8; i++) putLe32(otk, i * 4, block[i]);
            byte[] expected = poly1305AeadTag(otk, aad, aadOff, aadLen, data, off, len);
            int diff = 0;
            for (int i = 0; i < TAG_LEN; i++) diff |= (expected[i] ^ tag[tagOff + i]) & 0xff;
            if (diff != 0) return false;
            crypt(data, off, len, key, nonce, 1);
            return true;
        }
    }
}
