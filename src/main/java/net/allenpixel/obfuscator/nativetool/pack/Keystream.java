package net.allenpixel.obfuscator.nativetool.pack;

/** Stream cipher shared with the C runtime (jnic_interp.c fnj_ks) and the Java loader.
 * The three implementations MUST stay bit-identical. */
public final class Keystream {
    private Keystream() {}

    public static void crypt(byte[] data, int off, int len, byte[] key) {
        int h = 0x811c9dc5;
        for (byte b : key) { h ^= (b & 0xff); h *= 0x01000193; }
        for (int i = 0; i < len; i++) {
            int t = h ^ (i * 0x9e3779b9);
            t *= 0x01000193;
            t ^= t >>> 15;
            t *= 0x85ebca6b;
            t ^= t >>> 13;
            data[off + i] ^= (byte) (t >>> 24);
        }
    }
}
