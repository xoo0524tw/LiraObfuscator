package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.vmrt.Isa;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Opcode masking, stream encryption and char-pair packing. Mirrors the runtime's
 *  {@code Isa.ks}/{@code Isa.unpack} and string decrypt — bit-identical by construction.
 *  Opcode words are XOR-masked per build (a bijection over the whole int space — no
 *  permutation table for a reverse engineer to lift, and one XOR instead of an array
 *  load per instruction at runtime). */
public final class VmEncoder {
    private static final int CHUNK = 4096;

    private final int xorKey;

    public VmEncoder(Random rnd) {
        int k;
        do { k = rnd.nextInt(); } while (k == 0);
        xorKey = k;
    }

    public int xorKey() { return xorKey; }

    /** Applies only the opcode masking (no keystream) — used for the integrity checksum. */
    public int[] permute(int[] program, int[] opcodeWords) {
        int[] p = program.clone();
        java.util.Arrays.sort(opcodeWords);
        int oi = 0;
        for (int i = 0; i < p.length; i++) {
            int v = p[i];
            if (oi < opcodeWords.length && opcodeWords[oi] == i) { v ^= xorKey; oi++; }
            p[i] = v;
        }
        return p;
    }

    /** Rewrites a plaintext program into its encrypted, masked word stream.
     *  {@code opcodeWords} lists the word positions holding opcodes; all other words are
     *  operands and stay numeric. */
    public int[] encode(int[] program, int[] opcodeWords, int key) {
        int[] e = permute(program, opcodeWords);
        for (int i = 0; i < e.length; i++) e[i] ^= Isa.ks(key, i);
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
