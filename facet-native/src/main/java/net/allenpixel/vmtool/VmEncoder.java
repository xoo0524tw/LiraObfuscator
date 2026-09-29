package net.allenpixel.vmtool;

import net.allenpixel.vmrt.Isa;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Opcode permutation, stream encryption and char-pair packing. Mirrors the runtime's
 *  {@code Isa.ks}/{@code Isa.unpack} and string decrypt — bit-identical by construction. */
public final class VmEncoder {
    private static final int CHUNK = 4096;

    private final int[] rawOf = new int[Isa.COUNT];   // canonical -> raw stream value

    public VmEncoder(Random rnd) {
        List<Integer> raws = new ArrayList<>();
        for (int i = 0; i < Isa.MAP; i++) raws.add(i);
        java.util.Collections.shuffle(raws, rnd);
        for (int canon = 0; canon < Isa.COUNT; canon++) rawOf[canon] = raws.get(canon);
    }

    /** The permutation table the runtime installs (raw -> canonical). */
    public int[] rmap() {
        int[] map = new int[Isa.MAP];
        java.util.Arrays.fill(map, Isa.TRAP);
        for (int canon = 0; canon < Isa.COUNT; canon++) map[rawOf[canon]] = canon;
        return map;
    }

    /** Rewrites a plaintext program into its encrypted, permuted word stream.
     *  {@code opcodeWords} lists the word positions holding opcodes (permuted); all other
     *  words are operands and stay numeric. */
    public int[] encode(int[] program, int[] opcodeWords, int key) {
        int[] e = program.clone();
        java.util.Arrays.sort(opcodeWords);
        int oi = 0;
        for (int i = 0; i < e.length; i++) {
            int v = e[i];
            if (oi < opcodeWords.length && opcodeWords[oi] == i) { v = rawOf[v]; oi++; }
            e[i] = v ^ Isa.ks(key, i);
        }
        return e;
    }

    public static String[] pack(int[] values) {
        char[] enc = new char[values.length * 2];
        for (int i = 0; i < values.length; i++) {
            enc[i * 2] = (char) (values[i] >>> 16);
            enc[i * 2 + 1] = (char) values[i];
        }
        int chunks = (enc.length + CHUNK - 1) / CHUNK;
        String[] out = new String[Math.max(1, chunks)];
        for (int i = 0; i < out.length; i++) {
            int from = i * CHUNK;
            int len = Math.min(CHUNK, enc.length - from);
            out[i] = len > 0 ? new String(enc, from, len) : "";
        }
        return out;
    }

    public static int packedLen(int[] values) { return values.length; }

    /** Encrypts a plaintext into the ciphertext the runtime's VM.decrypt expects. */
    public static String encryptString(String plain, int key, int salt) {
        int n = plain.length();
        StringBuilder b = new StringBuilder(n);
        for (int i = 0; i < n; i++) b.append((char) (plain.charAt(i) ^ (Isa.ks(key, i + salt) >>> 16)));
        return b.toString();
    }

    /** Modified-UTF8 size of a ciphertext string (for the CP 64KB guard). */
    public static int utf8Len(String s) {
        int out = 0;
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i);
            out += (c >= 1 && c <= 0x7F) ? 1 : (c <= 0x7FF ? 2 : 3);
        }
        return out;
    }

    public static int[] encryptIntArray(int[] v, int key) {
        int[] e = v.clone();
        for (int i = 0; i < e.length; i++) e[i] ^= Isa.ks(key, i);
        return e;
    }
}
