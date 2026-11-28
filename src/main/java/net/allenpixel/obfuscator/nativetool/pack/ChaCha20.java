package net.allenpixel.obfuscator.nativetool.pack;

/** ChaCha20-Poly1305 AEAD (RFC 8439) for native library and bytecode/string encryption.
 *  MUST stay bit-identical with NativeLoader$ChaCha20 (Java 8) and jnic_interp.c (C11). */
public final class ChaCha20 {
    public static final int TAG_LEN = 16;

    private ChaCha20() {}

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
        if (key.length != 32) throw new IllegalArgumentException("key must be 32 bytes");
        if (nonce.length != 12) throw new IllegalArgumentException("nonce must be 12 bytes");
        int[] state = new int[16];
        state[0] = 0x61707865;
        state[1] = 0x3320646e;
        state[2] = 0x79622d32;
        state[3] = 0x6b206574;
        for (int i = 0; i < 8; i++) state[4 + i] = le32(key, i * 4);
        state[12] = counter;
        for (int i = 0; i < 3; i++) state[13 + i] = le32(nonce, i * 4);
        return state;
    }

    /** Encrypt/decrypt data in-place using RFC 8439 ChaCha20 with specified initial block counter. */
    public static void crypt(byte[] data, int off, int len, byte[] key, byte[] nonce, int counter) {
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

    /** Encrypt/decrypt with initial counter 1 (RFC 8439 §2.4). */
    public static void crypt(byte[] data, int off, int len, byte[] key, byte[] nonce) {
        crypt(data, off, len, key, nonce, 1);
    }

    /** RFC 8439 §2.6 one-time Poly1305 key (first 32 bytes of ChaCha20 block 0). */
    private static byte[] poly1305KeyGen(byte[] key, byte[] nonce) {
        int[] state = initState(key, nonce, 0);
        int[] block = new int[16];
        chacha20Block(block, state);
        byte[] otk = new byte[32];
        for (int i = 0; i < 8; i++) putLe32(otk, i * 4, block[i]);
        return otk;
    }

    /** RFC 8439 §2.5 Poly1305 MAC over AAD || pad16 || ciphertext || pad16 || le64(|AAD|) || le64(|ct|). */
    public static byte[] poly1305AeadTag(byte[] otk, byte[] aad, int aadOff, int aadLen,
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

    /** RFC 8439 AEAD seal: encrypts data in-place (counter=1) and returns 16-byte Poly1305 tag. */
    public static byte[] sealInPlace(byte[] data, int off, int len,
                                     byte[] aad, int aadOff, int aadLen,
                                     byte[] key, byte[] nonce) {
        byte[] otk = poly1305KeyGen(key, nonce);
        crypt(data, off, len, key, nonce, 1);
        return poly1305AeadTag(otk, aad, aadOff, aadLen, data, off, len);
    }

    /** RFC 8439 AEAD open: verifies tag in constant time BEFORE decrypting in-place. */
    public static boolean openInPlace(byte[] data, int off, int len,
                                      byte[] aad, int aadOff, int aadLen,
                                      byte[] tag, int tagOff,
                                      byte[] key, byte[] nonce) {
        byte[] otk = poly1305KeyGen(key, nonce);
        byte[] expected = poly1305AeadTag(otk, aad, aadOff, aadLen, data, off, len);
        int diff = 0;
        for (int i = 0; i < TAG_LEN; i++) diff |= (expected[i] ^ tag[tagOff + i]) & 0xff;
        if (diff != 0) return false;
        crypt(data, off, len, key, nonce, 1);
        return true;
    }
}
