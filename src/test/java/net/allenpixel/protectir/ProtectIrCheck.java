package net.allenpixel.protectir;

import net.allenpixel.obfuscator.nativetool.CapabilityRejected;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.protectir.analysis.IrVerifier;
import net.allenpixel.protectir.backend.VerifiedIr;
import net.allenpixel.protectir.frontend.BytecodeToIr;
import net.allenpixel.protectir.model.*;

import java.io.InputStream;
import java.util.*;

/** Unit and counterexample checks for shared SSA IR frontend, verifier, and policy provenance. */
public final class ProtectIrCheck {
    private static int checks;

    // Sample methods compiled by javac to exercise CFG, loops, switches, try/catch, arrays, new/<init>, wide stack ops.
    public static int loopAndSwitch(int n) {
        int acc = 0;
        for (int i = 0; i < n; i++) {
            switch (i & 3) {
                case 0: acc += i * 3; break;
                case 1: acc ^= (i << 2); break;
                case 2: acc -= i; break;
                default: acc += (i >>> 1); break;
            }
        }
        return acc;
    }

    public static long wideMathAndFloat(int a, long b, float f, double d) {
        long x = (long) a + b * 31L;
        double y = (double) f + d * 2.5;
        return x ^ Double.doubleToRawLongBits(y);
    }

    public static int tryCatchFinally(int[] arr, int idx, int div) {
        int res = 7;
        try {
            int v = arr[idx];
            res = v / div;
        } catch (ArithmeticException e) {
            res = -1;
        } catch (ArrayIndexOutOfBoundsException e) {
            res = -2;
        } catch (NullPointerException e) {
            res = -3;
        } finally {
            res += 100;
        }
        return res;
    }

    public static String newObjectAndArray(int n) {
        StringBuilder sb = new StringBuilder(16);
        int[] xs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = i * i;
            sb.append(xs[i]).append(',');
        }
        return sb.toString();
    }

    public static int synchronizedMonitor(Object lock) {
        synchronized (lock) {
            return lock.hashCode();
        }
    }

    public static void main(String[] args) throws Exception {
        byte[] selfBytes;
        try (InputStream in = ProtectIrCheck.class.getResourceAsStream("ProtectIrCheck.class")) {
            if (in == null) throw new AssertionError("Cannot locate ProtectIrCheck.class");
            selfBytes = in.readAllBytes();
        }
        ClassFile cf = ClassReader.parse(selfBytes);

        // 1. Lift and verify all supported sample methods.
        PolicyMetadata perfPol = PolicyMetadata.defaultPerformance(0);
        for (String[] sig : new String[][]{
                {"loopAndSwitch", "(I)I"},
                {"wideMathAndFloat", "(IJFD)J"},
                {"tryCatchFinally", "([III)I"},
                {"newObjectAndArray", "(I)Ljava/lang/String;"}
        }) {
            ClassFile.Member m = cf.findMethod(sig[0], sig[1]);
            if (m == null) throw new AssertionError("Missing method " + sig[0]);
            IrMethod ir = BytecodeToIr.lift(cf, m, perfPol);
            VerifiedIr verified = IrVerifier.verify(ir, perfPol);
            if (!verified.verifiedHash.equals(ir.irHash)) throw new AssertionError("Hash mismatch");
            if (ir.blocks.isEmpty()) throw new AssertionError("Empty blocks for " + sig[0]);
            checks++;
        }

        // Verify tryCatchFinally actually generated handler blocks and ExceptionSites.
        IrMethod tcIr = BytecodeToIr.lift(cf, cf.findMethod("tryCatchFinally", "([III)I"), perfPol);
        long handlerCount = tcIr.blocks.stream().filter(b -> b.isHandler).count();
        if (handlerCount < 3) throw new AssertionError("Expected >=3 handler blocks, got " + handlerCount);
        boolean sawExSite = tcIr.blocks.stream().flatMap(b -> b.instructions.stream()).anyMatch(i -> i.exceptionSite != null);
        if (!sawExSite) throw new AssertionError("Expected ExceptionSite in tryCatchFinally");
        checks++;

        // 2. Monitor method must fail closed with JVM_MONITOR.
        try {
            BytecodeToIr.lift(cf, cf.findMethod("synchronizedMonitor", "(Ljava/lang/Object;)I"), perfPol);
            throw new AssertionError("Expected monitor rejection");
        } catch (CapabilityRejected expected) {
            if (!"JVM_MONITOR".equals(expected.code)) throw new AssertionError("Wrong code: " + expected.code);
            checks++;
        }

        // 3. Policy provenance monotonicity and cross-domain rejection checks.
        PolicyMetadata domA = PolicyMetadata.forOrigin(10, "regionA", PolicyMetadata.Level.PROTECTED,
                Set.of("direct-native", "native-vm"), Set.of("aead"));
        PolicyMetadata domA2 = PolicyMetadata.forOrigin(20, "regionA", PolicyMetadata.Level.CRITICAL,
                Set.of("native-vm"), Set.of("no-plaintext"));
        PolicyMetadata merged = PolicyMetadata.merge(domA, domA2, true);
        if (merged.minimumProtection != PolicyMetadata.Level.CRITICAL) throw new AssertionError("Minimum did not tighten");
        if (!merged.allowedBackends.equals(Set.of("native-vm"))) throw new AssertionError("Backends did not intersect");
        if (!merged.originPcs.equals(Set.of(10, 20))) throw new AssertionError("Origins did not union");
        if (!merged.obligations.equals(Set.of("aead", "no-plaintext"))) throw new AssertionError("Obligations did not union");
        checks++;

        PolicyMetadata domB = PolicyMetadata.forOrigin(30, "regionB", PolicyMetadata.Level.PERFORMANCE,
                Set.of("direct-native"), Set.of());
        try {
            PolicyMetadata.merge(domA, domB, true);
            throw new AssertionError("Expected cross-domain rejection");
        } catch (IllegalStateException expected) {
            checks++;
        }

        // 4. Verifier must reject policy downgrade and dominance violations.
        PolicyMetadata strictCrit = PolicyMetadata.forOrigin(0, "default", PolicyMetadata.Level.CRITICAL,
                Set.of("native-vm"), Set.of("strict"));
        try {
            IrVerifier.verify(tcIr, strictCrit);
            throw new AssertionError("Expected policy downgrade rejection");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("Policy downgrade")) throw expected;
            checks++;
        }

        // Dominance counterexample: block 2 uses value defined only in sibling block 1.
        Value p0 = Value.primitive(0, IrType.I32, perfPol);
        Value v1 = Value.primitive(1, IrType.I32, perfPol);
        BasicBlock b0 = new BasicBlock(0, 0, false, null, List.of(), List.of(),
                Instruction.builder(0, IrOp.IF_ZERO, 0, perfPol).operands(p0).cond(Instruction.Cond.EQ).targets(1, 2).build(),
                List.of(1, 2), List.of());
        BasicBlock b1 = new BasicBlock(1, 3, false, null, List.of(),
                List.of(Instruction.builder(1, IrOp.CONST_I32, 3, perfPol).result(v1).intArg(42).build()),
                Instruction.builder(2, IrOp.RETURN_VAL, 4, perfPol).operands(v1).build(),
                List.of(), List.of());
        BasicBlock b2 = new BasicBlock(2, 5, false, null, List.of(), List.of(),
                Instruction.builder(3, IrOp.RETURN_VAL, 5, perfPol).operands(v1).build(),
                List.of(), List.of());
        IrMethod badDom = new IrMethod(new MethodIdentity("test/Bad", "m", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(p0), List.of(b0, b1, b2), 2, List.of());
        try {
            IrVerifier.verify(badDom);
            throw new AssertionError("Expected dominance failure");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("does not dominate")) throw expected;
            checks++;
        }

        System.out.println("ProtectIR checks passed: " + checks);
    }
}
