package net.allenpixel.obfuscator.nativetool.pack;

/** ChaCha20 stream cipher (RFC 8439) for native bytecode encryption.
 *  MUST stay bit-identical with C runtime (jnic_interp.c fnj_chacha20). */
public final class ChaCha20 {
    private ChaCha20() {}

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

    /** Encrypt/decrypt data in-place. key MUST be 32 bytes, nonce 12 bytes. */
    public static void crypt(byte[] data, int off, int len, byte[] key, byte[] nonce) {
        if (key.length != 32) throw new IllegalArgumentException("key must be 32 bytes");
        if (nonce.length != 12) throw new IllegalArgumentException("nonce must be 12 bytes");

        int[] state = new int[16];
        state[0] = 0x61707865; // "expa"
        state[1] = 0x3320646e; // "nd 3"
        state[2] = 0x79622d32; // "2-by"
        state[3] = 0x6b206574; // "te k"

        for (int i = 0; i < 8; i++) {
            state[4 + i] = (key[i * 4] & 0xff) | ((key[i * 4 + 1] & 0xff) << 8) |
                           ((key[i * 4 + 2] & 0xff) << 16) | ((key[i * 4 + 3] & 0xff) << 24);
        }

        state[12] = 0; // counter starts at 0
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
            state[12]++; // increment counter
        }
    }
}
