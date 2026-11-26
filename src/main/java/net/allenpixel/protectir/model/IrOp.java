package net.allenpixel.protectir.model;

/** Typed SSA IR opcodes. */
public enum IrOp {
    // Structural / SSA
    PARAM,
    PHI,
    COPY,

    // Constants
    CONST_I32,
    CONST_I64,
    CONST_F32,
    CONST_F64,
    CONST_NULL,
    CONST_STRING,
    CONST_CLASS,

    // 32-bit integer arithmetic (JVM wrapping semantics)
    IADD, ISUB, IMUL, IDIV, IREM, INEG,
    ISHL, ISHR, IUSHR, IAND, IOR, IXOR,

    // 64-bit integer arithmetic (JVM wrapping semantics)
    LADD, LSUB, LMUL, LDIV, LREM, LNEG,
    LSHL, LSHR, LUSHR, LAND, LOR, LXOR,

    // IEEE 754 float / double arithmetic
    FADD, FSUB, FMUL, FDIV, FREM, FNEG,
    DADD, DSUB, DMUL, DDIV, DREM, DNEG,

    // Primitive conversions
    I2L, I2F, I2D,
    L2I, L2F, L2D,
    F2I, F2L, F2D,
    D2I, D2L, D2F,
    I2B, I2C, I2S,

    // Comparisons
    LCMP, FCMPL, FCMPG, DCMPL, DCMPG,

    // Arrays
    ARRAY_LENGTH,
    NEW_PRIM_ARRAY,
    NEW_REF_ARRAY,
    MULTI_NEW_ARRAY,
    BALOAD, CALOAD, SALOAD, IALOAD, LALOAD, FALOAD, DALOAD, AALOAD,
    BASTORE, CASTORE, SASTORE, IASTORE, LASTORE, FASTORE, DASTORE, AASTORE,

    // Objects & types
    NEW_OBJECT,
    CHECKCAST,
    INSTANCEOF,

    // Fields
    GETSTATIC, PUTSTATIC, GETFIELD, PUTFIELD,

    // Invocations
    INVOKE_VIRTUAL,
    INVOKE_SPECIAL,
    INVOKE_STATIC,
    INVOKE_INTERFACE,

    // Terminators
    GOTO,
    IF_ZERO,
    IF_ICMP,
    IF_ACMP,
    IF_NULL,
    IF_NONNULL,
    SWITCH,
    RETURN_VOID,
    RETURN_VAL,
    THROW;

    public boolean isTerminator() {
        switch (this) {
            case GOTO:
            case IF_ZERO:
            case IF_ICMP:
            case IF_ACMP:
            case IF_NULL:
            case IF_NONNULL:
            case SWITCH:
            case RETURN_VOID:
            case RETURN_VAL:
            case THROW:
                return true;
            default:
                return false;
        }
    }
}
