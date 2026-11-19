package net.allenpixel.obfuscator.vmrt;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The virtual machine interpreter. One big canonical-id switch (JIT friendly), operand
 * decoding inlined per handler, no per-instruction helper calls, no boxing on the hot
 * path. Program opcodes are permuted per build and mapped through {@code rmap} at fetch.
 */
public final class VM {
    private static final ClassValue<java.util.concurrent.atomic.AtomicReference<Context>> CONTEXTS =
            new ClassValue<java.util.concurrent.atomic.AtomicReference<Context>>() {
                protected java.util.concurrent.atomic.AtomicReference<Context> computeValue(Class<?> type) {
                    return new java.util.concurrent.atomic.AtomicReference<Context>();
                }
            };
    private static final Map<Object, ReentrantLock> MONITORS =
            Collections.synchronizedMap(new WeakHashMap<Object, ReentrantLock>());
    private static volatile Object unsafeAlloc;
    private static final MethodHandle ACCESS_CLASS = accessClassHandle();

    private static MethodHandle accessClassHandle() {
        try {
            return MethodHandles.publicLookup().findVirtual(MethodHandles.Lookup.class,
                    "accessClass", MethodType.methodType(Class.class, Class.class));
        } catch (NoSuchMethodException java8) {
            return null;
        } catch (IllegalAccessException impossible) {
            throw new ExceptionInInitializerError(impossible);
        }
    }

    private static void checkClassAccess(Context ctx, Class<?> type) {
        try {
            if (ACCESS_CLASS != null) {
                Class<?> checked = (Class<?>) ACCESS_CLASS.invokeExact(ctx.lookup, type);
            } else {
                // A public lookup has no PRIVATE mode, so it does not inspect
                // enclosing-class metadata across otherwise legal loader boundaries.
                boolean publicType = MethodHandles.publicLookup().in(type).lookupModes() != 0;
                Class<?> caller = ctx.lookup.lookupClass();
                String name = type.getName(), from = caller.getName();
                boolean samePackage = type.getClassLoader() == caller.getClassLoader()
                        && name.substring(0, name.lastIndexOf('.') + 1)
                        .equals(from.substring(0, from.lastIndexOf('.') + 1));
                if (!publicType && !samePackage) throw new IllegalAccessException(type.getName());
            }
        } catch (IllegalAccessException denied) {
            throw new IllegalAccessError(type.getName());
        } catch (Throwable failure) {
            rethrow(failure);
        }
    }

    private VM() {}

    public static void run(int codeId, Frame f, Pool p, MethodHandles.Lookup lookup) {
        java.util.concurrent.atomic.AtomicReference<Context> slot = CONTEXTS.get(lookup.lookupClass());
        Context ctx = slot.get();
        if (ctx == null) { slot.compareAndSet(null, new Context(lookup)); ctx = slot.get(); }
        ProgramState program = ctx.program(p, codeId);
        program.checkFrame(f);
        int[] code = program.enter();
        Object[] cp = program.constants();
        int[] pcs = p.pcMap(codeId);
        boolean debug = Boolean.getBoolean("fvm.debug");
        long[] w = f.w;
        Object[] r = f.r;
        int xk = program.opcodeKey;
        int vpc = 0;
        int cur = 0;
        while (!f.returned) {
            cur = vpc;
            if (vpc < 0 || vpc >= code.length)
                throw new IllegalStateException("lira-vm: program counter out of range");
            int op = code[vpc] ^ xk;
            // A damaged typed identity is not a user Throwable and cannot be caught by
            // the protected method's catch-all. Target/linkage exceptions still can be.
            int typedIndex = -1;
            if (op == Isa.TYPED_INVOKE || op == Isa.TYPED_FIELD) {
                if (vpc + 1 >= code.length)
                    throw new IllegalStateException("lira-vm: truncated typed instruction");
                typedIndex = program.dispatchIndex(vpc, op, code[vpc + 1]);
            }
            if (debug) System.err.println("  exec codeId=" + codeId + " vpc=" + vpc + " canon=" + op);
            try {
                switch (op) {
                    case Isa.TRAP: throw new IllegalStateException("corrupt vm program");
                    case Isa.NOP: vpc += 1; break;
                    case Isa.ICONST: w[code[vpc + 1]] = (long) code[vpc + 2]; vpc += 3; break;
                    case Isa.LCONST: w[code[vpc + 1]] = ((long) code[vpc + 3] << 32) | (code[vpc + 2] & 0xffffffffL); vpc += 4; break;
                    case Isa.FCONST: w[code[vpc + 1]] = (long) code[vpc + 2]; vpc += 3; break;
                    case Isa.DCONST: w[code[vpc + 1]] = ((long) code[vpc + 3] << 32) | (code[vpc + 2] & 0xffffffffL); vpc += 4; break;
                    case Isa.ACONST: {
                        int d = code[vpc + 1], i = code[vpc + 2];
                        vpc += 3;
                        if (i < 0) { r[d] = null; break; }
                        Object c = cp[i];
                        if (c instanceof char[]) {
                            c = decrypt(new String((char[]) c), p.key(codeId), i).intern();
                            cp[i] = c;
                        }
                        else if (c instanceof String[]) { c = classForPool(ctx, ((String[]) c)[0]); cp[i] = c; }
                        r[d] = c;
                        break;
                    }
                    case Isa.AMOV: r[code[vpc + 1]] = r[code[vpc + 2]]; vpc += 3; break;
                    case Isa.IMOV: case Isa.LMOV: case Isa.FMOV: case Isa.DMOV:
                        w[code[vpc + 1]] = w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.IADD: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] + (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.ISUB: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] - (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IMUL: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] * (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IDIV: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] / (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IREM: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] % (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IAND: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] & (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IOR: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] | (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.IXOR: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] ^ (int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.ISHL: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] << ((int) w[code[vpc + 3]] & 31)); vpc += 4; break;
                    case Isa.ISHR: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] >> ((int) w[code[vpc + 3]] & 31)); vpc += 4; break;
                    case Isa.IUSHR: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] >>> ((int) w[code[vpc + 3]] & 31)); vpc += 4; break;
                    case Isa.LADD: w[code[vpc + 1]] = w[code[vpc + 2]] + w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LSUB: w[code[vpc + 1]] = w[code[vpc + 2]] - w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LMUL: w[code[vpc + 1]] = w[code[vpc + 2]] * w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LDIV: w[code[vpc + 1]] = w[code[vpc + 2]] / w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LREM: w[code[vpc + 1]] = w[code[vpc + 2]] % w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LAND: w[code[vpc + 1]] = w[code[vpc + 2]] & w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LOR: w[code[vpc + 1]] = w[code[vpc + 2]] | w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LXOR: w[code[vpc + 1]] = w[code[vpc + 2]] ^ w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.LSHL: w[code[vpc + 1]] = w[code[vpc + 2]] << ((int) w[code[vpc + 3]] & 63); vpc += 4; break;
                    case Isa.LSHR: w[code[vpc + 1]] = w[code[vpc + 2]] >> ((int) w[code[vpc + 3]] & 63); vpc += 4; break;
                    case Isa.LUSHR: w[code[vpc + 1]] = w[code[vpc + 2]] >>> ((int) w[code[vpc + 3]] & 63); vpc += 4; break;
                    case Isa.FADD: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(Float.intBitsToFloat((int) w[code[vpc + 2]]) + Float.intBitsToFloat((int) w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.FSUB: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(Float.intBitsToFloat((int) w[code[vpc + 2]]) - Float.intBitsToFloat((int) w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.FMUL: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(Float.intBitsToFloat((int) w[code[vpc + 2]]) * Float.intBitsToFloat((int) w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.FDIV: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(Float.intBitsToFloat((int) w[code[vpc + 2]]) / Float.intBitsToFloat((int) w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.FREM: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(Float.intBitsToFloat((int) w[code[vpc + 2]]) % Float.intBitsToFloat((int) w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.FNEG: w[code[vpc + 1]] = (long) Float.floatToRawIntBits(-Float.intBitsToFloat((int) w[code[vpc + 2]])); vpc += 3; break;
                    case Isa.INEG: w[code[vpc + 1]] = (long) (-(int) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.LNEG: w[code[vpc + 1]] = -w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.DADD: w[code[vpc + 1]] = Double.doubleToRawLongBits(Double.longBitsToDouble(w[code[vpc + 2]]) + Double.longBitsToDouble(w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.DSUB: w[code[vpc + 1]] = Double.doubleToRawLongBits(Double.longBitsToDouble(w[code[vpc + 2]]) - Double.longBitsToDouble(w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.DMUL: w[code[vpc + 1]] = Double.doubleToRawLongBits(Double.longBitsToDouble(w[code[vpc + 2]]) * Double.longBitsToDouble(w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.DDIV: w[code[vpc + 1]] = Double.doubleToRawLongBits(Double.longBitsToDouble(w[code[vpc + 2]]) / Double.longBitsToDouble(w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.DREM: w[code[vpc + 1]] = Double.doubleToRawLongBits(Double.longBitsToDouble(w[code[vpc + 2]]) % Double.longBitsToDouble(w[code[vpc + 3]])); vpc += 4; break;
                    case Isa.DNEG: w[code[vpc + 1]] = Double.doubleToRawLongBits(-Double.longBitsToDouble(w[code[vpc + 2]])); vpc += 3; break;
                    case Isa.LCMP: {
                        long a = w[code[vpc + 2]], b = w[code[vpc + 3]];
                        w[code[vpc + 1]] = a > b ? 1L : (a < b ? -1L : 0L);
                        vpc += 4;
                        break;
                    }
                    case Isa.FCMPG: case Isa.FCMPL: {
                        float a = Float.intBitsToFloat((int) w[code[vpc + 2]]), b = Float.intBitsToFloat((int) w[code[vpc + 3]]);
                        if (a != a || b != b) w[code[vpc + 1]] = op == Isa.FCMPG ? 1L : -1L;
                        else w[code[vpc + 1]] = a > b ? 1L : (a < b ? -1L : 0L);
                        vpc += 4;
                        break;
                    }
                    case Isa.DCMPG: case Isa.DCMPL: {
                        double a = Double.longBitsToDouble(w[code[vpc + 2]]), b = Double.longBitsToDouble(w[code[vpc + 3]]);
                        if (a != a || b != b) w[code[vpc + 1]] = op == Isa.DCMPG ? 1L : -1L;
                        else w[code[vpc + 1]] = a > b ? 1L : (a < b ? -1L : 0L);
                        vpc += 4;
                        break;
                    }
                    case Isa.I2L: w[code[vpc + 1]] = (long) (int) w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.I2F: w[code[vpc + 1]] = (long) Float.floatToRawIntBits((float) (int) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.I2D: w[code[vpc + 1]] = Double.doubleToRawLongBits((double) (int) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.L2I: w[code[vpc + 1]] = (long) (int) w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.L2F: w[code[vpc + 1]] = (long) Float.floatToRawIntBits((float) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.L2D: w[code[vpc + 1]] = Double.doubleToRawLongBits((double) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.F2I: w[code[vpc + 1]] = (long) (int) Float.intBitsToFloat((int) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.F2L: w[code[vpc + 1]] = (long) Float.intBitsToFloat((int) w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.F2D: w[code[vpc + 1]] = Double.doubleToRawLongBits((double) Float.intBitsToFloat((int) w[code[vpc + 2]])); vpc += 3; break;
                    case Isa.D2I: w[code[vpc + 1]] = (long) (int) Double.longBitsToDouble(w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.D2L: w[code[vpc + 1]] = (long) Double.longBitsToDouble(w[code[vpc + 2]]); vpc += 3; break;
                    case Isa.D2F: w[code[vpc + 1]] = (long) Float.floatToRawIntBits((float) Double.longBitsToDouble(w[code[vpc + 2]])); vpc += 3; break;
                    case Isa.I2B: w[code[vpc + 1]] = (long) (byte) (int) w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.I2C: w[code[vpc + 1]] = (long) (char) (int) w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.I2S: w[code[vpc + 1]] = (long) (short) (int) w[code[vpc + 2]]; vpc += 3; break;
                    case Isa.IINC: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 1]] + code[vpc + 2]); vpc += 3; break;
                    // immediate-fold variants: one dispatch replaces constant + operation
                    case Isa.IADD_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] + code[vpc + 3]); vpc += 4; break;
                    case Isa.ISUB_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] - code[vpc + 3]); vpc += 4; break;
                    case Isa.IMUL_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] * code[vpc + 3]); vpc += 4; break;
                    case Isa.IAND_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] & code[vpc + 3]); vpc += 4; break;
                    case Isa.IOR_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] | code[vpc + 3]); vpc += 4; break;
                    case Isa.IXOR_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] ^ code[vpc + 3]); vpc += 4; break;
                    case Isa.ISHL_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] << (code[vpc + 3] & 31)); vpc += 4; break;
                    case Isa.ISHR_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] >> (code[vpc + 3] & 31)); vpc += 4; break;
                    case Isa.IUSHR_I: w[code[vpc + 1]] = (long) ((int) w[code[vpc + 2]] >>> (code[vpc + 3] & 31)); vpc += 4; break;
                    case Isa.LADD_I: w[code[vpc + 1]] = w[code[vpc + 2]] + (((long) code[vpc + 4] << 32) | (code[vpc + 3] & 0xffffffffL)); vpc += 5; break;
                    case Isa.LSUB_I: w[code[vpc + 1]] = w[code[vpc + 2]] - (((long) code[vpc + 4] << 32) | (code[vpc + 3] & 0xffffffffL)); vpc += 5; break;
                    case Isa.IF_IMM_EQ: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] == code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.IF_IMM_NE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] != code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.IF_IMM_LT: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] < code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.IF_IMM_GE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] >= code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.IF_IMM_GT: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] > code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.IF_IMM_LE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] <= code[vpc + 2] ? t : vpc + 4; break; }
                    case Isa.GOTO: vpc = code[vpc + 1]; break;
                    case Isa.IFZ_EQ: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] == 0 ? t : vpc + 3; break; }
                    case Isa.IFZ_NE: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] != 0 ? t : vpc + 3; break; }
                    case Isa.IFZ_LT: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] < 0 ? t : vpc + 3; break; }
                    case Isa.IFZ_GE: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] >= 0 ? t : vpc + 3; break; }
                    case Isa.IFZ_GT: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] > 0 ? t : vpc + 3; break; }
                    case Isa.IFZ_LE: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = (int) w[a] <= 0 ? t : vpc + 3; break; }
                    case Isa.IF_ICMP_EQ: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] == (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ICMP_NE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] != (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ICMP_LT: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] < (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ICMP_GE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] >= (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ICMP_GT: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] > (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ICMP_LE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = (int) w[a] <= (int) w[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ACMP_EQ: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = r[a] == r[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IF_ACMP_NE: { int a = code[vpc + 1], t = code[vpc + 3]; vpc = r[a] != r[code[vpc + 2]] ? t : vpc + 4; break; }
                    case Isa.IFNULL: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = r[a] == null ? t : vpc + 3; break; }
                    case Isa.IFNONNULL: { int a = code[vpc + 1], t = code[vpc + 2]; vpc = r[a] != null ? t : vpc + 3; break; }
                    case Isa.TSWITCH: {
                        int[] sp = (int[]) cp[code[vpc + 2]];
                        int v = (int) w[code[vpc + 1]];
                        vpc = v >= sp[0] && v <= sp[1] ? sp[3 + (v - sp[0])] : sp[2];
                        break;
                    }
                    case Isa.LSWITCH: {
                        int[] sp = (int[]) cp[code[vpc + 2]];
                        int v = (int) w[code[vpc + 1]];
                        int res = sp[0];
                        for (int k = 0; k < sp[1]; k++) {
                            if (sp[2 + 2 * k] == v) { res = sp[3 + 2 * k]; break; }
                        }
                        vpc = res;
                        break;
                    }
                    case Isa.GETF_I: { Object v = fieldGet(ctx, cp, code[vpc + 1], r[code[vpc + 3]]); w[code[vpc + 2]] = unbox(v); vpc += 4; break; }
                    case Isa.GETF_J: { Object v = fieldGet(ctx, cp, code[vpc + 1], r[code[vpc + 3]]); w[code[vpc + 2]] = ((Number) v).longValue(); vpc += 4; break; }
                    case Isa.GETF_F: { Object v = fieldGet(ctx, cp, code[vpc + 1], r[code[vpc + 3]]); w[code[vpc + 2]] = (long) Float.floatToRawIntBits(((Float) v).floatValue()); vpc += 4; break; }
                    case Isa.GETF_D: { Object v = fieldGet(ctx, cp, code[vpc + 1], r[code[vpc + 3]]); w[code[vpc + 2]] = Double.doubleToRawLongBits(((Double) v).doubleValue()); vpc += 4; break; }
                    case Isa.GETF_A: { r[code[vpc + 2]] = fieldGet(ctx, cp, code[vpc + 1], r[code[vpc + 3]]); vpc += 4; break; }
                    case Isa.PUTF_I: fieldPut(ctx, cp, code[vpc + 1], r[code[vpc + 3]], boxPrim(w[code[vpc + 2]], fieldKind(cp, code[vpc + 1]))); vpc += 4; break;
                    case Isa.PUTF_J: fieldPut(ctx, cp, code[vpc + 1], r[code[vpc + 3]], (Object) Long.valueOf(w[code[vpc + 2]])); vpc += 4; break;
                    case Isa.PUTF_F: fieldPut(ctx, cp, code[vpc + 1], r[code[vpc + 3]], (Object) Float.valueOf(Float.intBitsToFloat((int) w[code[vpc + 2]]))); vpc += 4; break;
                    case Isa.PUTF_D: fieldPut(ctx, cp, code[vpc + 1], r[code[vpc + 3]], (Object) Double.valueOf(Double.longBitsToDouble(w[code[vpc + 2]]))); vpc += 4; break;
                    case Isa.PUTF_A: fieldPut(ctx, cp, code[vpc + 1], r[code[vpc + 3]], r[code[vpc + 2]]); vpc += 4; break;
                    case Isa.GETS_I: { Object v = fieldGet(ctx, cp, code[vpc + 1], null); w[code[vpc + 2]] = unbox(v); vpc += 3; break; }
                    case Isa.GETS_J: { Object v = fieldGet(ctx, cp, code[vpc + 1], null); w[code[vpc + 2]] = ((Number) v).longValue(); vpc += 3; break; }
                    case Isa.GETS_F: { Object v = fieldGet(ctx, cp, code[vpc + 1], null); w[code[vpc + 2]] = (long) Float.floatToRawIntBits(((Float) v).floatValue()); vpc += 3; break; }
                    case Isa.GETS_D: { Object v = fieldGet(ctx, cp, code[vpc + 1], null); w[code[vpc + 2]] = Double.doubleToRawLongBits(((Double) v).doubleValue()); vpc += 3; break; }
                    case Isa.GETS_A: { r[code[vpc + 2]] = fieldGet(ctx, cp, code[vpc + 1], null); vpc += 3; break; }
                    case Isa.PUTS_I: fieldPut(ctx, cp, code[vpc + 1], null, boxPrim(w[code[vpc + 2]], fieldKind(cp, code[vpc + 1]))); vpc += 3; break;
                    case Isa.PUTS_J: fieldPut(ctx, cp, code[vpc + 1], null, (Object) Long.valueOf(w[code[vpc + 2]])); vpc += 3; break;
                    case Isa.PUTS_F: fieldPut(ctx, cp, code[vpc + 1], null, (Object) Float.valueOf(Float.intBitsToFloat((int) w[code[vpc + 2]]))); vpc += 3; break;
                    case Isa.PUTS_D: fieldPut(ctx, cp, code[vpc + 1], null, (Object) Double.valueOf(Double.longBitsToDouble(w[code[vpc + 2]]))); vpc += 3; break;
                    case Isa.PUTS_A: fieldPut(ctx, cp, code[vpc + 1], null, r[code[vpc + 2]]); vpc += 3; break;
                    case Isa.INVOKE_V: case Isa.INVOKE_A: case Isa.INVOKE_W: {
                        int base = vpc + 1;
                        int ukind = op == Isa.INVOKE_W ? code[base++] : 0;
                        int i = code[base++];
                        int dst = op == Isa.INVOKE_V ? 0 : code[base++];
                        int n = code[base++];
                        Object[] s = (Object[]) cp[i];
                        MethodHandle mh;
                        int[] pks;
                        Object[] candidate = null;
                        synchronized (s) {
                            mh = s[0] instanceof MethodHandle ? (MethodHandle) s[0] : null;
                            if (mh == null) candidate = s.clone();
                        }
                        if (mh == null) {
                            MethodHandle resolved = resolveCall(ctx, candidate, n);
                            synchronized (s) {
                                if (!(s[0] instanceof MethodHandle)) {
                                    s[4] = candidate[4];
                                    s[0] = resolved;
                                }
                                mh = (MethodHandle) s[0];
                            }
                        }
                        synchronized (s) { pks = (int[]) s[4]; }
                        Object[] args = new Object[n];
                        for (int k = 0; k < n; k++) {
                            int rg = code[base + k];
                            args[k] = (rg & 1) != 0 ? boxPrim(w[rg >>> 1], pks[k]) : r[rg >>> 1];
                        }
                        if (debug) System.err.println("    invoke cp=" + i + " n=" + n + " args=" + java.util.Arrays.toString(args)
                                + " spec=" + s[1] + "." + s[2] + s[3]);
                        Object res = mh.invoke(args);
                        if (op == Isa.INVOKE_A) r[dst] = res;
                        else if (op == Isa.INVOKE_W) w[dst] = unboxKind(res, ukind);
                        vpc = base + n;
                        break;
                    }
                    case Isa.TYPED_INVOKE: case Isa.TYPED_FIELD: {
                        // One original JVM operation in the caller's exact (Frame)void
                        // adapter. Both routes avoid Object[] and primitive boxing; cur
                        // retains the original operation's PC for exception dispatch.
                        vpc += 2;
                        AdapterEntry entry = program.adapter(typedIndex);
                        if (entry == null) entry = program.resolveAdapter(typedIndex, ctx);
                        entry.adapter.invokeExact(f);
                        break;
                    }
                    case Isa.AGET_I: w[code[vpc + 3]] = (long) ((int[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]; vpc += 4; break;
                    case Isa.AGET_B: {
                        Object arr = r[code[vpc + 1]];
                        int idx = (int) w[code[vpc + 2]];
                        w[code[vpc + 3]] = arr instanceof boolean[] ? (((boolean[]) arr)[idx] ? 1L : 0L) : (long) ((byte[]) arr)[idx];
                        vpc += 4;
                        break;
                    }
                    case Isa.AGET_C: w[code[vpc + 3]] = (long) ((char[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]; vpc += 4; break;
                    case Isa.AGET_S: w[code[vpc + 3]] = (long) ((short[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]; vpc += 4; break;
                    case Isa.AGET_J: w[code[vpc + 3]] = ((long[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]; vpc += 4; break;
                    case Isa.AGET_F: w[code[vpc + 3]] = (long) Float.floatToRawIntBits(((float[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]); vpc += 4; break;
                    case Isa.AGET_D: w[code[vpc + 3]] = Double.doubleToRawLongBits(((double[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]); vpc += 4; break;
                    case Isa.AGET_A: r[code[vpc + 3]] = ((Object[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]]; vpc += 4; break;
                    case Isa.APUT_I: ((int[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = (int) w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.APUT_B: {
                        Object arr = r[code[vpc + 1]];
                        int idx = (int) w[code[vpc + 2]], v = (int) w[code[vpc + 3]];
                        if (arr instanceof boolean[]) ((boolean[]) arr)[idx] = (v & 1) != 0;
                        else ((byte[]) arr)[idx] = (byte) v;
                        vpc += 4;
                        break;
                    }
                    case Isa.APUT_C: ((char[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = (char) (int) w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.APUT_S: ((short[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = (short) (int) w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.APUT_J: ((long[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = w[code[vpc + 3]]; vpc += 4; break;
                    case Isa.APUT_F: ((float[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = Float.intBitsToFloat((int) w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.APUT_D: ((double[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = Double.longBitsToDouble(w[code[vpc + 3]]); vpc += 4; break;
                    case Isa.APUT_A: ((Object[]) r[code[vpc + 1]])[(int) w[code[vpc + 2]]] = r[code[vpc + 3]]; vpc += 4; break;
                    case Isa.ALEN: w[code[vpc + 1]] = (long) Array.getLength(r[code[vpc + 2]]); vpc += 3; break;
                    case Isa.NEWARR: r[code[vpc + 1]] = Array.newInstance(classAt(ctx, cp, code[vpc + 3]), (int) w[code[vpc + 2]]); vpc += 4; break;
                    case Isa.MULTINEWARR: {
                        int base = vpc + 3;
                        int d = code[vpc + 1], i = code[vpc + 2], nd = code[base];
                        int[] dims = new int[nd];
                        for (int k = 0; k < nd; k++) dims[k] = (int) w[code[base + 1 + k] >>> 1];
                        // The constant pool entry is the full array class, but newInstance wants
                        // the component type. multianewarray allocates only the leading nd
                        // dimensions, so nd can be less than the array's total dimensionality;
                        // stripping exactly nd levels is correct in both cases.
                        Class<?> comp = classAt(ctx, cp, i);
                        for (int k = 0; k < nd; k++) comp = comp.getComponentType();
                        r[d] = Array.newInstance(comp, dims);
                        vpc = base + 1 + nd;
                        break;
                    }
                    case Isa.NEW: {
                        r[code[vpc + 1]] = allocate(classAt(ctx, cp, code[vpc + 2]));
                        vpc += 3;
                        break;
                    }
                    case Isa.CHECKCAST: {
                        Object o = r[code[vpc + 1]];
                        int cpi = code[vpc + 2];   // read the operand BEFORE advancing vpc
                        vpc += 3;
                        if (o != null) {
                            Class<?> k = classAt(ctx, cp, cpi);
                            if (!k.isInstance(o)) throw new ClassCastException(o.getClass().getName());
                        }
                        break;
                    }
                    case Isa.INSTANCEOF: w[code[vpc + 1]] = r[code[vpc + 2]] != null && classAt(ctx, cp, code[vpc + 3]).isInstance(r[code[vpc + 2]]) ? 1L : 0L; vpc += 4; break;
                    case Isa.MENTER: {
                        ReentrantLock l;
                        synchronized (MONITORS) {
                            l = MONITORS.get(r[code[vpc + 1]]);
                            if (l == null) { l = new ReentrantLock(); MONITORS.put(r[code[vpc + 1]], l); }
                        }
                        l.lock();
                        f.pushMonitor(r[code[vpc + 1]]);
                        vpc += 2;
                        break;
                    }
                    case Isa.MEXIT: {
                        Object o = f.mons[--f.monCount];
                        f.mons[f.monCount] = null;
                        lockFor(o).unlock();
                        vpc += 2;
                        break;
                    }
                    case Isa.ATHROW: {
                        Throwable t = (Throwable) r[code[vpc + 1]];
                        vpc += 2;
                        throw t;
                    }
                    case Isa.RET_I: case Isa.RET_J: case Isa.RET_F: case Isa.RET_D: {
                        // raw bits into the wide return slot — the stub unboxes with zero
                        // allocation (no Integer/Long/Float/Double.valueOf on the hot path)
                        f.retW = w[code[vpc + 1]];
                        f.returned = true;
                        break;
                    }
                    case Isa.RET_A: f.ret = r[code[vpc + 1]]; f.returned = true; break;
                    case Isa.RET_V: f.returned = true; break;
                    default: throw new IllegalStateException("unknown vm opcode " + op);
                }
            } catch (Throwable t) {
                if (f.returned) break;
                Pool pp = p;
                int[] handlers = pp.handlers(codeId);
                int excReg = pp.excReg(codeId);
                int h = handlers.length > 0 ? findHandler(ctx, handlers, pcs[cur], t, cp) : -1;
                if (h < 0) { drain(f); rethrow(t); }
                r[excReg] = t;
                vpc = h;
            }
        }
    }

    private static Class<?> classAt(Context ctx, Object[] cp, int i) {
        Object c = cp[i];
        if (c instanceof Class) return (Class<?>) c;
        if (c instanceof String[]) { Class<?> k = classForPool(ctx, ((String[]) c)[0]); cp[i] = k; return k; }
        throw new IllegalStateException("bad class constant at cp[" + i + "]: "
                + (c == null ? "null" : c.getClass().getName() + " " + c));
    }

    static Class<?> classForPool(Context ctx, String encoded) {
        // R5: pool class constants use descriptor form. C_CLASS emits L...;
        // for references (even single-char names like LI; for class I) or
        // [...] for arrays; C_PRIMITIVE emits a single primitive char for
        // NEWARR. The cache key is the raw encoding, so primitive "I" and
        // reference "LI;" never collide.
        Class<?> k;
        synchronized (ctx.classes) { k = ctx.classes.get(encoded); }
        if (k != null) return k;
        if (encoded.length() == 1) {
            switch (encoded.charAt(0)) {
                case 'I': k = int.class; break;
                case 'J': k = long.class; break;
                case 'F': k = float.class; break;
                case 'D': k = double.class; break;
                case 'Z': k = boolean.class; break;
                case 'B': k = byte.class; break;
                case 'C': k = char.class; break;
                case 'S': k = short.class; break;
                case 'V': k = void.class; break;
                default: throw new IllegalStateException("bad primitive: " + encoded);
            }
        } else if (encoded.startsWith("L") && encoded.endsWith(";")) {
            String dotted = encoded.substring(1, encoded.length() - 1).replace('/', '.');
            try {
                k = Class.forName(dotted, false, ctx.lookup.lookupClass().getClassLoader());
            } catch (ClassNotFoundException e) {
                NoClassDefFoundError err = new NoClassDefFoundError(dotted);
                err.initCause(e);
                throw err;
            }
        } else if (encoded.startsWith("[")) {
            String dotted = encoded.replace('/', '.');
            try {
                k = Class.forName(dotted, false, ctx.lookup.lookupClass().getClassLoader());
            } catch (ClassNotFoundException e) {
                NoClassDefFoundError err = new NoClassDefFoundError(dotted);
                err.initCause(e);
                throw err;
            }
        } else {
            throw new IllegalStateException("bad class constant: " + encoded);
        }
        Class<?> accessible=k;
        while(accessible.isArray())accessible=accessible.getComponentType();
        if(!accessible.isPrimitive()) checkClassAccess(ctx, accessible);
        synchronized (ctx.classes) { ctx.classes.put(encoded, k); }
        return k;
    }

    static Class<?> classForInternal(Context ctx, String internalName) {
        // R5: member owners and reference parameter types are bare internal
        // names (e.g. "I" for default-package class I, "a/b/C" otherwise).
        // They are always references, never primitives, so route through the
        // pool encoding to share the cache without ambiguity.
        return classForPool(ctx, "L" + internalName + ";");
    }

    static String decrypt(String enc, int key, int salt) {
        int n = enc.length();
        char[] out = new char[n];
        for (int i = 0; i < n; i++) out[i] = (char) (enc.charAt(i) ^ (Isa.ks(key, i + salt) >>> 16));
        return new String(out);
    }

    private static int findHandler(Context ctx, int[] h, int origPc, Throwable t, Object[] cp) {
        for (int i = 0; i + 3 < h.length; i += 4) {
            if (origPc >= h[i] && origPc < h[i + 1]) {
                int ci = h[i + 3];
                if (ci < 0) return h[i + 2];
                Object c = cp[ci];
                Class<?> k;
                if (c instanceof Class) k = (Class<?>) c;
                else if (c instanceof String[]) { k = classForPool(ctx, ((String[]) c)[0]); cp[ci] = k; }
                else throw new IllegalStateException("bad catch type");
                if (k.isInstance(t)) return h[i + 2];
            }
        }
        return -1;
    }

    private static void drain(Frame f) {
        while (f.monCount > 0) {
            Object o = f.mons[--f.monCount];
            f.mons[f.monCount] = null;
            try { lockFor(o).unlock(); } catch (Throwable ignored) { }
        }
    }

    private static ReentrantLock lockFor(Object o) {
        ReentrantLock l = MONITORS.get(o);
        if (l == null) throw new IllegalStateException("monitor not held");
        return l;
    }

    @SuppressWarnings("unchecked")
    private static void rethrow(Throwable t) { throwIt(t); }

    private static <T extends Throwable> void throwIt(Throwable t) throws T { throw (T) t; }

    /** Resolve in the original caller's Lookup. The JVM performs recursive interface
     * resolution, maximally-specific default selection, access checks and dispatch. */
    private static MethodHandle resolveCall(Context ctx, Object[] spec, int n) {
        Class<?> owner = classForInternal(ctx, (String) spec[1]);
        String name = (String) spec[2], desc = (String) spec[3];
        int kind = ((Integer) spec[0]).intValue();
        MethodType type = MethodType.fromMethodDescriptorString(desc, ctx.lookup.lookupClass().getClassLoader());
        try {
            if (kind == Isa.CALL_ITF && !owner.isInterface())
                throw new IncompatibleClassChangeError(owner.getName() + " is not an interface");
            if (kind == Isa.CALL_VIRTUAL && owner.isInterface())
                throw new IncompatibleClassChangeError(owner.getName() + " is not a class");
            MethodHandle mh;
            if (kind == Isa.CALL_NEW) mh = ctx.lookup.findConstructor(owner, type);
            else if (kind == Isa.CALL_STATIC) mh = ctx.lookup.findStatic(owner, name, type);
            else if (kind == Isa.CALL_PRIVATE || kind == Isa.CALL_SUPER)
                mh = ctx.lookup.findSpecial(owner, name, type, ctx.lookup.lookupClass());
            else mh = ctx.lookup.findVirtual(owner, name, type);
            int[] pks = paramKinds(desc);
            if (kind != Isa.CALL_NEW && kind != Isa.CALL_STATIC) {
                int[] with = new int[pks.length + 1]; with[0] = 9;
                System.arraycopy(pks, 0, with, 1, pks.length); pks = with;
            }
            spec[4] = pks;
            return mh.asSpreader(Object[].class, n).asType(MethodType.methodType(Object.class, Object[].class));
        } catch (NoSuchMethodException e) {
            NoSuchMethodError error = new NoSuchMethodError(owner.getName() + '.' + name + desc);
            error.initCause(e); throw error;
        } catch (IllegalAccessException e) {
            // Lookup uses a checked access exception for an opcode's static/instance
            // mismatch too. If the accessible opposite-kind member resolves, report ICCE.
            if (kind == Isa.CALL_STATIC || kind == Isa.CALL_VIRTUAL || kind == Isa.CALL_ITF) {
                boolean opposite = false;
                try {
                    if (kind == Isa.CALL_STATIC) ctx.lookup.findVirtual(owner, name, type);
                    else ctx.lookup.findStatic(owner, name, type);
                    opposite = true;
                } catch (ReflectiveOperationException ignored) { }
                if (opposite) throw new IncompatibleClassChangeError(owner.getName() + '.' + name + desc);
            }
            IllegalAccessError error = new IllegalAccessError(e.getMessage()); error.initCause(e); throw error;
        }
    }

    /** Field lookup uses name AND descriptor, with the JVM's interface-before-superclass
     * order. Static handles initialize the actual declaring class/interface on invocation. */
    private static MethodHandle resolveField(Context ctx, Object[] spec, boolean put) {
        Class<?> owner = classForInternal(ctx, (String) spec[1]);
        String name = (String) spec[2], desc = (String) spec[3];
        int kind = ((Integer) spec[0]).intValue();
        boolean stat = kind == Isa.SFLD_GET || kind == Isa.SFLD_PUT;
        Class<?> type = MethodType.fromMethodDescriptorString("()" + desc,
                ctx.lookup.lookupClass().getClassLoader()).returnType();
        try {
            MethodHandle mh = stat
                    ? (put ? ctx.lookup.findStaticSetter(owner, name, type) : ctx.lookup.findStaticGetter(owner, name, type))
                    : (put ? ctx.lookup.findSetter(owner, name, type) : ctx.lookup.findGetter(owner, name, type));
            if (stat) mh = MethodHandles.dropArguments(mh, 0, Object.class);
            return put
                    ? mh.asType(MethodType.methodType(void.class, Object.class, Object.class))
                    : mh.asType(MethodType.methodType(Object.class, Object.class));
        } catch (NoSuchFieldException e) {
            NoSuchFieldError error = new NoSuchFieldError(owner.getName() + '.' + name + ':' + desc);
            error.initCause(e); throw error;
        } catch (IllegalAccessException e) {
            boolean opposite = false;
            try {
                if (stat) ctx.lookup.findGetter(owner, name, type);
                else ctx.lookup.findStaticGetter(owner, name, type);
                opposite = true;
            } catch (ReflectiveOperationException ignored) { }
            if (opposite) throw new IncompatibleClassChangeError(owner.getName() + '.' + name + ':' + desc);
            IllegalAccessError error = new IllegalAccessError(e.getMessage()); error.initCause(e); throw error;
        }
    }

    private static Object fieldGet(Context ctx, Object[] cp, int i, Object recv) throws Throwable {
        Object c = cp[i];
        if (!(c instanceof Object[])) throw new IllegalStateException("bad field constant");
        MethodHandle mh = cachedField(ctx, (Object[]) c, false);
        return mh.invoke(recv);
    }

    private static void fieldPut(Context ctx, Object[] cp, int i, Object recv, Object v) throws Throwable {
        Object c = cp[i];
        if (!(c instanceof Object[])) throw new IllegalStateException("bad field constant");
        MethodHandle mh = cachedField(ctx, (Object[]) c, true);
        mh.invoke(recv, v);
    }

    private static MethodHandle cachedField(Context ctx, Object[] spec, boolean put) {
        Object[] candidate;
        synchronized (spec) {
            if (spec[0] instanceof MethodHandle) return (MethodHandle) spec[0];
            candidate = spec.clone();
        }
        MethodHandle resolved = resolveField(ctx, candidate, put);
        synchronized (spec) {
            if (!(spec[0] instanceof MethodHandle)) spec[0] = resolved;
            return (MethodHandle) spec[0];
        }
    }

    private static int fieldKind(Object[] cp, int i) {
        Object c = cp[i];
        if (c instanceof Object[]) {
            String desc = (String) ((Object[]) c)[3];
            return kindOf(desc.charAt(0));
        }
        throw new IllegalStateException("bad field constant");
    }

    static int kindOf(char c) {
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

    private static long unbox(Object v) {
        if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1L : 0L;
        if (v instanceof Character) return (long) ((Character) v).charValue();
        return ((Number) v).longValue();
    }

    private static long unboxKind(Object v, int kind) {
        if (kind == 7) return (long) Float.floatToRawIntBits(((Float) v).floatValue());
        if (kind == 8) return Double.doubleToRawLongBits(((Double) v).doubleValue());
        return unbox(v);
    }

    private static Object boxPrim(long raw, int kind) {
        switch (kind) {
            case 1: return Boolean.valueOf(raw != 0);
            case 2: return Byte.valueOf((byte) raw);
            case 3: return Character.valueOf((char) raw);
            case 4: return Short.valueOf((short) raw);
            case 5: return Integer.valueOf((int) raw);
            case 6: return Long.valueOf(raw);
            case 7: return Float.valueOf(Float.intBitsToFloat((int) raw));
            case 8: return Double.valueOf(Double.longBitsToDouble(raw));
            default: throw new IllegalStateException("bad kind " + kind);
        }
    }

    private static Class<?>[] paramClasses(Context ctx, String desc) {
        java.util.List<Class<?>> out = new java.util.ArrayList<>();
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            int end;
            String name;
            if (c == 'L') {
                // Reference parameter: bare internal name (may be single-char
                // like "I" for a default-package class I); always a reference.
                end = desc.indexOf(';', i);
                name = desc.substring(i + 1, end);
                out.add(classForInternal(ctx, name));
            } else if (c == '[') {
                end = i;
                while (desc.charAt(end) == '[') end++;
                if (desc.charAt(end) == 'L') end = desc.indexOf(';', end);
                // "[C" and "[Ljava/lang/String;" are already valid Class.forName names
                name = desc.substring(i, end + 1);
                out.add(classForPool(ctx, name));
            } else {
                end = i;
                name = desc.substring(i, end + 1);
                out.add(classForPool(ctx, name));
            }
            i = end + 1;
        }
        return out.toArray(new Class<?>[0]);
    }

    private static int[] paramKinds(String desc) {
        int[] tmp = new int[8];
        int n = 0;
        int i = 1;
        while (desc.charAt(i) != ')') {
            char c = desc.charAt(i);
            if (c == 'L') { tmp = grow(tmp, n); tmp[n++] = 9; i = desc.indexOf(';', i) + 1; }
            else if (c == '[') {
                tmp = grow(tmp, n); tmp[n++] = 9;
                while (desc.charAt(i) == '[') i++;
                i = desc.charAt(i) == 'L' ? desc.indexOf(';', i) + 1 : i + 1;
            } else { tmp = grow(tmp, n); tmp[n++] = kindOf(c); i++; }
        }
        return Arrays.copyOf(tmp, n);
    }

    private static int[] grow(int[] a, int n) { return n == a.length ? Arrays.copyOf(a, n * 2) : a; }

    private static volatile Object[] allocPair;

    /** AllocateInstance without calling any constructor, via reflectively obtained Unsafe
     *  (no compile-time sun.misc reference so --release 8 stays clean). */
    private static Object allocate(Class<?> k) {
        if (k.isInterface() || java.lang.reflect.Modifier.isAbstract(k.getModifiers()))
            throw new InstantiationError(k.getName());
        Object[] p = allocPair;
        if (p == null) { p = allocAccessor(); allocPair = p; }
        try {
            return ((java.lang.reflect.Method) p[1]).invoke(p[0], k);
        } catch (Throwable t) {
            rethrow(t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t);
            return null;
        }
    }

    private static Object[] allocAccessor() {
        try {
            Class<?> u = Class.forName("sun.misc.Unsafe");
            Field f = u.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            Method m = u.getMethod("allocateInstance", Class.class);
            return new Object[]{unsafe, m};
        } catch (Throwable t) {
            IllegalStateException err = new IllegalStateException("lira-vm: Unsafe unavailable");
            err.initCause(t);
            throw err;
        }
    }
}
