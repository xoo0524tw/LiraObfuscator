package net.allenpixel.obfuscator.vmrt;

/**
 * Canonical VM opcode ids — the single source of truth shared by the tool-side lifter/encoder
 * and the runtime interpreter. The program stream stores PERMUTED opcode values; the runtime
 * maps them through the installed permutation table before dispatch.
 *
 * Register file: primitives live in Frame.w (long[], raw bits: int sign-extended, float/double
 * as raw int/long bits); references live in Frame.r. Which array an operand addresses is fixed
 * per opcode — no runtime kind tags.
 */
public final class Isa {
    public static final int TRAP = 0;
    public static final int NOP = 1;
    public static final int ICONST = 2;      // d, imm
    public static final int LCONST = 3;      // d, lo, hi
    public static final int FCONST = 4;      // d, bits
    public static final int DCONST = 5;      // d, lo, hi
    public static final int ACONST = 6;      // d, cp (-1 = null)
    public static final int AMOV = 7;        // d, s
    public static final int IMOV = 8;        // d, s
    public static final int LMOV = 9;        // d, s
    public static final int FMOV = 10;       // d, s
    public static final int DMOV = 11;       // d, s
    public static final int IADD = 12;       // d, a, b
    public static final int ISUB = 13;
    public static final int IMUL = 14;
    public static final int IDIV = 15;
    public static final int IREM = 16;
    public static final int IAND = 17;
    public static final int IOR = 18;
    public static final int IXOR = 19;
    public static final int ISHL = 20;
    public static final int ISHR = 21;
    public static final int IUSHR = 22;
    public static final int LADD = 23;
    public static final int LSUB = 24;
    public static final int LMUL = 25;
    public static final int LDIV = 26;
    public static final int LREM = 27;
    public static final int LAND = 28;
    public static final int LOR = 29;
    public static final int LXOR = 30;
    public static final int LSHL = 31;
    public static final int LSHR = 32;
    public static final int LUSHR = 33;
    public static final int FADD = 34;
    public static final int FSUB = 35;
    public static final int FMUL = 36;
    public static final int FDIV = 37;
    public static final int FREM = 38;
    public static final int FNEG = 39;       // d, a
    public static final int DADD = 40;
    public static final int DSUB = 41;
    public static final int DMUL = 42;
    public static final int DDIV = 43;
    public static final int DREM = 44;
    public static final int DNEG = 45;       // d, a
    public static final int LCMP = 46;       // d, a, b
    public static final int FCMPG = 47;
    public static final int FCMPL = 48;
    public static final int DCMPG = 49;
    public static final int DCMPL = 50;
    public static final int I2L = 51;        // d, a
    public static final int I2F = 52;
    public static final int I2D = 53;
    public static final int L2I = 54;
    public static final int L2F = 55;
    public static final int L2D = 56;
    public static final int F2I = 57;
    public static final int F2L = 58;
    public static final int F2D = 59;
    public static final int D2I = 60;
    public static final int D2L = 61;
    public static final int D2F = 62;
    public static final int I2B = 63;
    public static final int I2C = 64;
    public static final int I2S = 65;
    public static final int IINC = 66;       // d, imm
    public static final int GOTO = 67;       // target vpc
    public static final int IFZ_EQ = 68;     // a, target
    public static final int IFZ_NE = 69;
    public static final int IFZ_LT = 70;
    public static final int IFZ_GE = 71;
    public static final int IFZ_GT = 72;
    public static final int IFZ_LE = 73;
    public static final int IF_ICMP_EQ = 74; // a, b, target
    public static final int IF_ICMP_NE = 75;
    public static final int IF_ICMP_LT = 76;
    public static final int IF_ICMP_GE = 77;
    public static final int IF_ICMP_GT = 78;
    public static final int IF_ICMP_LE = 79;
    public static final int IF_ACMP_EQ = 80; // a, b, target
    public static final int IF_ACMP_NE = 81;
    public static final int IFNULL = 82;     // a, target
    public static final int IFNONNULL = 83;
    public static final int TSWITCH = 84;    // a, cp (spec: low, high, default, targets...)
    public static final int LSWITCH = 85;    // a, cp (spec: default, count, match/target pairs)
    public static final int GETF_I = 86;     // cp, d, o
    public static final int GETF_J = 87;
    public static final int GETF_F = 88;
    public static final int GETF_D = 89;
    public static final int GETF_A = 90;
    public static final int PUTF_I = 91;     // cp, v, o
    public static final int PUTF_J = 92;
    public static final int PUTF_F = 93;
    public static final int PUTF_D = 94;
    public static final int PUTF_A = 95;
    public static final int GETS_I = 96;     // cp, d
    public static final int GETS_J = 97;
    public static final int GETS_F = 98;
    public static final int GETS_D = 99;
    public static final int GETS_A = 100;
    public static final int PUTS_I = 101;    // cp, v
    public static final int PUTS_J = 102;
    public static final int PUTS_F = 103;
    public static final int PUTS_D = 104;
    public static final int PUTS_A = 105;
    public static final int INVOKE_V = 106;  // kind, cp, n, regs... (result discarded)
    public static final int INVOKE_A = 107;  // kind, cp, dst, n, regs...
    public static final int INVOKE_W = 108;  // ukind, cp, dst, n, regs...
    public static final int AGET_I = 109;    // arr, idx, d
    public static final int AGET_B = 110;    // boolean[]/byte[]
    public static final int AGET_C = 111;
    public static final int AGET_S = 112;
    public static final int AGET_J = 113;
    public static final int AGET_F = 114;
    public static final int AGET_D = 115;
    public static final int AGET_A = 116;
    public static final int APUT_I = 117;    // arr, idx, v
    public static final int APUT_B = 118;
    public static final int APUT_C = 119;
    public static final int APUT_S = 120;
    public static final int APUT_J = 121;
    public static final int APUT_F = 122;
    public static final int APUT_D = 123;
    public static final int APUT_A = 124;
    public static final int ALEN = 125;      // d, arr
    public static final int NEWARR = 126;    // d, len, cp
    public static final int MULTINEWARR = 127; // d, cp, ndims, regs...
    public static final int NEW = 128;       // d, cp
    public static final int CHECKCAST = 129; // a, cp
    public static final int INSTANCEOF = 130; // d, a, cp
    public static final int MENTER = 131;    // a
    public static final int MEXIT = 132;     // a
    public static final int ATHROW = 133;    // a
    public static final int RET_I = 134;     // a
    public static final int RET_J = 135;
    public static final int RET_F = 136;
    public static final int RET_D = 137;
    public static final int RET_A = 138;
    public static final int RET_V = 139;
    public static final int INEG = 140;      // d, a
    public static final int LNEG = 141;      // d, a
    // Immediate-fold variants (superinstructions): the register holding the constant is
    // folded away, saving one dispatch + one temp round-trip per fused pair.
    public static final int IADD_I = 142;    // d, a, imm
    public static final int ISUB_I = 143;
    public static final int IMUL_I = 144;
    public static final int IAND_I = 145;
    public static final int IOR_I = 146;
    public static final int IXOR_I = 147;
    public static final int ISHL_I = 148;
    public static final int ISHR_I = 149;
    public static final int IUSHR_I = 150;
    public static final int LADD_I = 151;    // d, a, lo, hi
    public static final int LSUB_I = 152;
    public static final int IF_IMM_EQ = 153; // a, imm, target
    public static final int IF_IMM_NE = 154;
    public static final int IF_IMM_LT = 155;
    public static final int IF_IMM_GE = 156;
    public static final int IF_IMM_GT = 157;
    public static final int IF_IMM_LE = 158;
    /** TYPED_INVOKE siteId — one whole single-operation invoke call executed by a per-site
     *  (Frame)void adapter in the original caller, addressed by site id. P2-T5. */
    public static final int TYPED_INVOKE = 159;
    /** TYPED_FIELD siteId — exact (Frame)void field adapter in the original caller. */
    public static final int TYPED_FIELD = 160;
    public static final int COUNT = 161;

    /** Invoke kinds (spec[0] before resolution). */
    public static final int CALL_STATIC = 0, CALL_VIRTUAL = 1, CALL_ITF = 2,
            CALL_PRIVATE = 3, CALL_SUPER = 4, CALL_NEW = 5;
    /** Field spec kinds. */
    public static final int FLD_GET = 100, FLD_PUT = 101, SFLD_GET = 102, SFLD_PUT = 103;

    /** Keystream shared with the tool-side encoder; must stay bit-identical. */
    public static int ks(int h, int i) {
        int t = h ^ (i * (int) 0x9e3779b9);
        t *= 0x01000193;
        t ^= t >>> 15;
        t *= 0x85ebca6b;
        t ^= t >>> 13;
        return t;
    }

    /** Order-sensitive stream checksum shared with the tool-side encoder. */
    public static int streamSum(int[] a) {
        int h = 0x811c9dc5;
        for (int i = 0; i < a.length; i++) {
            h ^= a[i];
            h *= 0x01000193;
            h ^= h >>> 13;
        }
        return h;
    }

    /** Descriptor kind codes: 0=V 1=Z 2=B 3=C 4=S 5=I 6=J 7=F 8=D, 9=reference. */
    public static int kindOf(char c) {
        switch (c) {
            case 'Z': return 1;
            case 'B': return 2;
            case 'C': return 3;
            case 'S': return 4;
            case 'I': return 5;
            case 'J': return 6;
            case 'F': return 7;
            case 'D': return 8;
            default: return 9;
        }
    }

    /** Decrypts an int stream packed as char pairs in chunked strings. */
    public static int[] unpack(String[] chunks, int len, int key) {
        int[] out = new int[len];
        int idx = 0;
        for (String ch : chunks) {
            int m = ch.length();
            for (int j = 0; j < m; j += 2) {
                int v = (ch.charAt(j) << 16) | ch.charAt(j + 1);
                out[idx] = v ^ ks(key, idx);
                idx++;
            }
        }
        if (idx != len) throw new IllegalStateException("vm stream truncated");
        return out;
    }

    private Isa() {}
}
