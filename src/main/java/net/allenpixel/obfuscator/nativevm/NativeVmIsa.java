package net.allenpixel.obfuscator.nativevm;

import java.util.Random;

/**
 * Canonical ISA v1 for the Tier 2 Native Register VM (FNJV).
 *
 * Word 0 layout (little-endian uint32):
 *   bits [7:0]   wireOp (per-build bijection of canonical opcode)
 *   bits [15:8]  sub    (conversion/compare/array/cond/mode sub-opcode)
 *   bits [31:16] d      (destination or primary register index, 0..65535)
 *
 * All words in each method's code stream are XOR-encrypted with a rolling
 * per-method keystream {@link #ks(int, int)} and decrypted on the fly during
 * native dispatch with the runtime integrity delta folded in.
 */
public final class NativeVmIsa {
    public static final int ABI_VERSION = 1;
    public static final byte[] MAGIC = {'F', 'N', 'J', 'V'};

    public static final int NOP = 0;
    public static final int MOV_W = 1;
    public static final int MOV_R = 2;
    public static final int CONST_I32 = 3;
    public static final int CONST_64 = 4;
    public static final int CONST_F32 = 5;
    public static final int CONST_NULL = 6;
    public static final int CONST_STR = 7;
    public static final int CONST_CLS = 8;

    public static final int IADD = 9;
    public static final int ISUB = 10;
    public static final int IMUL = 11;
    public static final int IDIV = 12;
    public static final int IREM = 13;
    public static final int ISHL = 14;
    public static final int ISHR = 15;
    public static final int IUSHR = 16;
    public static final int IAND = 17;
    public static final int IOR = 18;
    public static final int IXOR = 19;
    public static final int INEG = 20;

    public static final int LADD = 21;
    public static final int LSUB = 22;
    public static final int LMUL = 23;
    public static final int LDIV = 24;
    public static final int LREM = 25;
    public static final int LSHL = 26;
    public static final int LSHR = 27;
    public static final int LUSHR = 28;
    public static final int LAND = 29;
    public static final int LOR = 30;
    public static final int LXOR = 31;
    public static final int LNEG = 32;

    public static final int FADD = 33;
    public static final int FSUB = 34;
    public static final int FMUL = 35;
    public static final int FDIV = 36;
    public static final int FREM = 37;
    public static final int FNEG = 38;

    public static final int DADD = 39;
    public static final int DSUB = 40;
    public static final int DMUL = 41;
    public static final int DDIV = 42;
    public static final int DREM = 43;
    public static final int DNEG = 44;

    public static final int CONV = 45;
    public static final int CMP = 46;

    public static final int ARRLEN = 47;
    public static final int NEW_PRIM_ARR = 48;
    public static final int NEW_REF_ARR = 49;
    public static final int MULTI_NEW_ARR = 50;
    public static final int ALOAD = 51;
    public static final int ASTORE = 52;

    public static final int NEW_OBJ = 53;
    public static final int CHECKCAST = 54;
    public static final int INSTANCEOF = 55;
    public static final int GETFIELD = 56;
    public static final int PUTFIELD = 57;
    public static final int CALL = 58;

    public static final int GOTO = 59;
    public static final int IF_ZERO = 60;
    public static final int IF_ICMP = 61;
    public static final int IF_ACMP = 62;
    public static final int IF_NULL = 63;
    public static final int SWITCH = 64;
    public static final int RET_VOID = 65;
    public static final int RET_W = 66;
    public static final int RET_R = 67;
    public static final int THROW = 68;

    // Superinstructions (2-3 fused IR ops)
    public static final int IADD_IMM = 69;
    public static final int ISUB_IMM = 70;
    public static final int IMUL_IMM = 71;
    public static final int IAND_IMM = 72;
    public static final int IOR_IMM = 73;
    public static final int IXOR_IMM = 74;
    public static final int ISHL_IMM = 75;
    public static final int ISHR_IMM = 76;
    public static final int IUSHR_IMM = 77;
    public static final int LADD_IMM = 78;
    public static final int LXOR_IMM = 79;
    public static final int IADD_MUL = 80;
    public static final int IMUL_ADD = 81;
    public static final int IXOR_ADD = 82;
    public static final int IF_ICMP_IMM = 83;
    public static final int IINC_IFLT = 84;

    public static final int OP_COUNT = 85;

    // Sub-opcodes for CONV
    public static final int CONV_I2L = 0, CONV_I2F = 1, CONV_I2D = 2;
    public static final int CONV_L2I = 3, CONV_L2F = 4, CONV_L2D = 5;
    public static final int CONV_F2I = 6, CONV_F2L = 7, CONV_F2D = 8;
    public static final int CONV_D2I = 9, CONV_D2L = 10, CONV_D2F = 11;
    public static final int CONV_I2B = 12, CONV_I2C = 13, CONV_I2S = 14;

    // Sub-opcodes for CMP
    public static final int CMP_LCMP = 0, CMP_FCMPL = 1, CMP_FCMPG = 2, CMP_DCMPL = 3, CMP_DCMPG = 4;

    // Sub-opcodes for ALOAD / ASTORE
    public static final int ARR_B = 0, ARR_C = 1, ARR_S = 2, ARR_I = 3, ARR_J = 4, ARR_F = 5, ARR_D = 6, ARR_A = 7;

    // Sub-opcodes for conditions
    public static final int COND_EQ = 0, COND_NE = 1, COND_LT = 2, COND_GE = 3, COND_GT = 4, COND_LE = 5;

    // Flags stored in method header
    public static final int FLAG_IS_STATIC = 1;
    public static final int FLAG_NEEDS_JNI_FRAME = 1 << 1;
    public static final int FLAG_USE_SWEEP = 1 << 2;

    // FNJV ABI v1 hard ceilings (must match jnic_interp.c fnj_nvm_load_buffer)
    public static final int MAX_PROGS = 65536;
    public static final int MAX_REGS = 4096;
    public static final int MAX_PARAMS = 256;
    public static final int MAX_CODE_WORDS = 1048576;
    public static final int MAX_CONST64 = 65536;
    public static final int MAX_HANDLERS = 65536;
    public static final int MAX_DEF_IDX = 1048576;
    public static final int MAX_SWITCH_CASES = 65536;
    public static final int MAX_CALL_ARGS = 256;
    public static final int MAX_MULTI_DIMS = 255;

    private NativeVmIsa() {}

    /** Bit-identical rolling keystream shared with C runtime fnj_nvm_ks(). */
    public static int ks(int methodKey, int pc) {
        int t = methodKey ^ (pc * 0x9E3779B9);
        t *= 0x01000193;
        t ^= (t >>> 15);
        t *= 0x85EBCA6B;
        t ^= (t >>> 13);
        return t;
    }

    /** Generates a full 256-entry bijection perm[canonicalOp] -> wireOp for one build. */
    public static byte[] buildPermutation(long seed) {
        byte[] perm = new byte[256];
        for (int i = 0; i < 256; i++) perm[i] = (byte) i;
        Random rng = new Random(seed ^ 0x464E4A565045524DL);
        for (int i = 255; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            byte tmp = perm[i];
            perm[i] = perm[j];
            perm[j] = tmp;
        }
        return perm;
    }

    /** Computes inverse table inv[wireOp & 0xFF] -> canonicalOp (0xFF for unused slots). */
    public static byte[] invertPermutation(byte[] perm) {
        byte[] inv = new byte[256];
        java.util.Arrays.fill(inv, (byte) 0xFF);
        for (int op = 0; op < OP_COUNT; op++) {
            inv[perm[op] & 0xFF] = (byte) op;
        }
        return inv;
    }

    /** Packs word 0 with canonical opcode before per-build permutation & rolling encryption. */
    public static int packW0(int op, int sub, int d) {
        return (op & 0xFF) | ((sub & 0xFF) << 8) | ((d & 0xFFFF) << 16);
    }

    public static int packPair(int a, int b) {
        return (a & 0xFFFF) | ((b & 0xFFFF) << 16);
    }

    /** Fixed word length for non-variable instructions; -1 for variable-length opcodes. */
    public static int fixedWordLength(int op) {
        switch (op) {
            case NOP:
            case CONST_NULL:
            case RET_VOID:
            case RET_W:
            case RET_R:
            case THROW:
                return 1;
            case MOV_W:
            case MOV_R:
            case CONST_I32:
            case CONST_64:
            case CONST_F32:
            case CONST_STR:
            case CONST_CLS:
            case IADD: case ISUB: case IMUL: case IDIV: case IREM:
            case ISHL: case ISHR: case IUSHR: case IAND: case IOR: case IXOR: case INEG:
            case LADD: case LSUB: case LMUL: case LDIV: case LREM:
            case LSHL: case LSHR: case LUSHR: case LAND: case LOR: case LXOR: case LNEG:
            case FADD: case FSUB: case FMUL: case FDIV: case FREM: case FNEG:
            case DADD: case DSUB: case DMUL: case DDIV: case DREM: case DNEG:
            case CONV:
            case CMP:
            case ARRLEN:
            case NEW_PRIM_ARR:
            case ALOAD:
            case ASTORE:
            case NEW_OBJ:
            case GOTO:
            case IF_ZERO:
            case IF_NULL:
                return 2;
            case NEW_REF_ARR:
            case CHECKCAST:
            case INSTANCEOF:
            case GETFIELD:
            case PUTFIELD:
            case IF_ICMP:
            case IF_ACMP:
            case IADD_IMM: case ISUB_IMM: case IMUL_IMM:
            case IAND_IMM: case IOR_IMM: case IXOR_IMM:
            case ISHL_IMM: case ISHR_IMM: case IUSHR_IMM:
            case LADD_IMM: case LXOR_IMM:
            case IADD_MUL: case IMUL_ADD: case IXOR_ADD:
            case IF_ICMP_IMM:
                return 3;
            case IINC_IFLT:
                return 4;
            case MULTI_NEW_ARR:
            case CALL:
            case SWITCH:
                return -1;
            default:
                throw new IllegalArgumentException("Unknown NativeVmIsa opcode: " + op);
        }
    }
}
