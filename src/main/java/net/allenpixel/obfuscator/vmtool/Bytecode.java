package net.allenpixel.obfuscator.vmtool;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Decodes a JVM method body into a flat instruction list. Branch/switch targets are kept
 *  as raw pc offsets ({@code a} / {@code targets[]}); the lifter resolves them to indices.
 *  WIDE-prefixed instructions are normalized to their narrow opcode with 16-bit operands. */
public final class Bytecode {

    public static final class Insn {
        public int op, pc, a, b;
        public int[] targets;   // switch: targets[0] = default, then case targets in order

        public boolean isSwitch() { return targets != null; }
    }

    public final List<Insn> insns = new ArrayList<>();
    public final Map<Integer, Integer> pcToIndex = new HashMap<>();
    public final Map<Integer, int[]> lookupPairs = new HashMap<>(); // pc -> {match, target} pairs
    public String unsupported;   // null = ok

    public static Bytecode decode(byte[] code) {
        Bytecode bc = new Bytecode();
        bc.read(code);
        return bc;
    }

    private void read(byte[] c) {
        int i = 0;
        while (i < c.length) {
            int pc = i;
            int op = c[i] & 0xFF;
            i++;
            int implicit = -1;
            // normalize the _0.._3 load/store short forms onto the indexed opcodes
            if (op >= 0x1A && op <= 0x2D) { implicit = (op - 0x1A) & 3; op = 0x15 + ((op - 0x1A) >> 2); }
            else if (op >= 0x3B && op <= 0x4E) { implicit = (op - 0x3B) & 3; op = 0x36 + ((op - 0x3B) >> 2); }
            Insn in = new Insn();
            switch (op) {
                case 0xC4: {                                             // wide
                    int sub = c[i] & 0xFF;
                    i++;
                    if (sub != 0x84 && !ONE_BYTE_VAR[sub]) { unsupported = "bad wide 0x" + Integer.toHexString(sub); return; }
                    in.op = sub;
                    in.a = g2(c, i);
                    if (sub == 0x84) { in.b = (short) g2(c, i + 2); i += 4; }
                    else i += 2;
                    break;
                }
                case 0x10: in.op = op; in.a = (byte) c[i]; i += 1; break;
                case 0x11: in.op = op; in.a = (short) g2(c, i); i += 2; break;
                case 0x12: case 0x13: case 0x14:
                    in.op = op; in.a = op == 0x12 ? (c[i] & 0xFF) : g2(c, i); i += op == 0x12 ? 1 : 2; break;
                case 0x15: case 0x16: case 0x17: case 0x18: case 0x19:
                case 0x36: case 0x37: case 0x38: case 0x39: case 0x3A:
                    in.op = op;
                    in.a = implicit >= 0 ? implicit : c[i] & 0xFF;
                    if (implicit < 0) i += 1;
                    break;
                case 0x84: in.op = op; in.a = c[i] & 0xFF; in.b = (byte) c[i + 1]; i += 2; break;
                case 0x99: case 0x9A: case 0x9B: case 0x9C: case 0x9D: case 0x9E:
                case 0x9F: case 0xA0: case 0xA1: case 0xA2: case 0xA3: case 0xA4:
                case 0xA5: case 0xA6: case 0xA7: case 0xC6: case 0xC7:
                    in.op = op; in.a = (short) g2(c, i); i += 2; break;   // signed branch offsets
                case 0xA8: unsupported = "jsr"; return;
                case 0xA9: unsupported = "ret"; return;
                case 0xC9: unsupported = "jsr_w"; return;
                case 0xAA: {
                    in.op = op;
                    int p = (i + 3) & ~3;
                    in.targets = new int[1 + (in.b - in.a + 1) + 1];
                    // layout: [pad][default][low][high][targets...]
                    in.targets[0] = g4(c, p);
                    in.a = g4(c, p + 4);
                    in.b = g4(c, p + 8);
                    if (in.b < in.a) { unsupported = "bad tableswitch"; return; }
                    int n = in.b - in.a + 1;
                    in.targets = new int[n + 1];
                    in.targets[0] = g4(c, p);
                    for (int k = 0; k < n; k++) in.targets[1 + k] = g4(c, p + 12 + 4 * k);
                    i = p + 12 + n * 4;
                    break;
                }
                case 0xAB: {
                    in.op = op;
                    int p = (i + 3) & ~3;
                    int n = g4(c, p + 4);
                    in.a = n;
                    in.targets = new int[n + 1];
                    in.targets[0] = g4(c, p);
                    int[] pairs = new int[n * 2];
                    for (int k = 0; k < n; k++) {
                        pairs[2 * k] = g4(c, p + 8 + 8 * k);
                        pairs[2 * k + 1] = g4(c, p + 12 + 8 * k);
                        in.targets[1 + k] = pairs[2 * k + 1];
                    }
                    lookupPairs.put(pc, pairs);
                    i = p + 8 + n * 8;
                    break;
                }
                case 0xB2: case 0xB3: case 0xB4: case 0xB5:
                case 0xB6: case 0xB7: case 0xB8:
                    in.op = op; in.a = g2(c, i); i += 2; break;
                case 0xB9: in.op = op; in.a = g2(c, i); i += 4; break;
                case 0xBA: unsupported = "invokedynamic"; return;
                case 0xBB: case 0xBD: case 0xC0: case 0xC1:
                    in.op = op; in.a = g2(c, i); i += 2; break;
                case 0xBC: in.op = op; in.a = c[i] & 0xFF; i += 1; break;
                case 0xC5: in.op = op; in.a = g2(c, i); in.b = c[i + 2] & 0xFF; i += 3; break;
                default:
                    if (!ONE_BYTE[op]) { unsupported = "unsupported opcode 0x" + Integer.toHexString(op); return; }
                    in.op = op;
            }
            in.pc = pc;
            pcToIndex.put(pc, insns.size());
            insns.add(in);
        }
    }

    private static int g2(byte[] d, int p) { return ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }
    private static int g4(byte[] d, int p) { return ((d[p] & 0xFF) << 24) | ((d[p + 1] & 0xFF) << 16) | ((d[p + 2] & 0xFF) << 8) | (d[p + 3] & 0xFF); }

    private static final boolean[] ONE_BYTE_VAR = new boolean[256];
    static {
        for (int op = 0x15; op <= 0x19; op++) ONE_BYTE_VAR[op] = true;
        for (int op = 0x36; op <= 0x3A; op++) ONE_BYTE_VAR[op] = true;
        ONE_BYTE_VAR[0x84] = true;
    }

    static final boolean[] ONE_BYTE = new boolean[256];
    static {
        int[] one = {
            0x00,0x01,0x02,0x03,0x04,0x05,0x06,0x07,0x08,0x09,0x0A,0x0B,0x0C,0x0D,0x0E,0x0F,
            0x1A,0x1B,0x1C,0x1D,0x1E,0x1F,0x20,0x21,0x22,0x23,0x24,0x25,0x26,0x27,0x28,0x29,
            0x2A,0x2B,0x2C,0x2D,0x2E,0x2F,0x30,0x31,0x32,0x33,0x34,0x35,
            0x3B,0x3C,0x3D,0x3E,0x3F,0x40,0x41,0x42,0x43,0x44,0x45,0x46,0x47,0x48,0x49,0x4A,
            0x4B,0x4C,0x4D,0x4E,0x4F,0x50,0x51,0x52,0x53,0x54,0x55,0x56,
            0x57,0x58,0x59,0x5A,0x5B,0x5C,0x5D,0x5E,0x5F,
            0x60,0x61,0x62,0x63,0x64,0x65,0x66,0x67,0x68,0x69,0x6A,0x6B,0x6C,0x6D,0x6E,0x6F,
            0x70,0x71,0x72,0x73,0x74,0x75,0x76,0x77,0x78,0x79,0x7A,0x7B,0x7C,0x7D,0x7E,0x7F,
            0x80,0x81,0x82,0x83,
            0x85,0x86,0x87,0x88,0x89,0x8A,0x8B,0x8C,0x8D,0x8E,0x8F,0x90,0x91,0x92,0x93,0x94,
            0x95,0x96,0x97,0x98,
            0xAC,0xAD,0xAE,0xAF,0xB0,0xB1,0xBE,0xBF,0xC2,0xC3
        };
        for (int op : one) ONE_BYTE[op] = true;
    }
}
