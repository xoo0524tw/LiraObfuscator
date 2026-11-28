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

    public static int gcdLoopAtPc0(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    public static int doWhileAtPc0(int x) {
        do {
            x = (x * 3) + 1;
        } while (x < 100);
        return x;
    }

    public static Class<?> callerSensitiveCall() throws ClassNotFoundException {
        return Class.forName("java.lang.String");
    }

    public static void main(String[] args) throws Exception {
        byte[] selfBytes;
        try (InputStream in = ProtectIrCheck.class.getResourceAsStream("ProtectIrCheck.class")) {
            if (in == null) throw new AssertionError("Cannot locate ProtectIrCheck.class");
            selfBytes = in.readAllBytes();
        }
        ClassFile cf = ClassReader.parse(selfBytes);

        // 1. Lift and verify all supported sample methods (including PC-0 back-edge loops).
        PolicyMetadata perfPol = PolicyMetadata.defaultPerformance(0);
        for (String[] sig : new String[][]{
                {"loopAndSwitch", "(I)I"},
                {"wideMathAndFloat", "(IJFD)J"},
                {"tryCatchFinally", "([III)I"},
                {"newObjectAndArray", "(I)Ljava/lang/String;"},
                {"gcdLoopAtPc0", "(II)I"},
                {"doWhileAtPc0", "(I)I"}
        }) {
            ClassFile.Member m = cf.findMethod(sig[0], sig[1]);
            if (m == null) throw new AssertionError("Missing method " + sig[0]);
            IrMethod ir = BytecodeToIr.lift(cf, m, perfPol);
            VerifiedIr verified = IrVerifier.verify(ir, perfPol);
            if (!verified.verifiedHash.equals(ir.irHash)) throw new AssertionError("Hash mismatch");
            if (ir.blocks.isEmpty()) throw new AssertionError("Empty blocks for " + sig[0]);
            checks++;
        }

        // Verify PC-0 loops receive a synthetic zero-predecessor entry block (C1).
        IrMethod gcdIr = BytecodeToIr.lift(cf, cf.findMethod("gcdLoopAtPc0", "(II)I"), perfPol);
        for (BasicBlock blk : gcdIr.blocks) {
            if (blk.normalSuccessors.contains(0) || blk.exceptionalSuccessors.contains(0)) {
                throw new AssertionError("Entry block 0 must have zero predecessors");
            }
        }
        checks++;

        // Verify caller-sensitive call fails closed with CALLER_SENSITIVE.
        try {
            BytecodeToIr.lift(cf, cf.findMethod("callerSensitiveCall", "()Ljava/lang/Class;"), perfPol);
            throw new AssertionError("Expected caller-sensitive rejection");
        } catch (CapabilityRejected expected) {
            if (!"CALLER_SENSITIVE".equals(expected.code)) throw new AssertionError("Wrong code: " + expected.code);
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

        // 5. Verifier rejects entry block 0 with incoming edge (C1).
        BasicBlock loopB0 = new BasicBlock(0, 0, false, null, List.of(), List.of(),
                Instruction.builder(0, IrOp.GOTO, 0, perfPol).targets(0).build(), List.of(0), List.of());
        IrMethod badEntry = new IrMethod(new MethodIdentity("test/Bad", "e", "()V", 9, "0".repeat(64)),
                true, List.of(), IrType.VOID, List.of(), List.of(loopB0), 0, List.of());
        try {
            IrVerifier.verify(badEntry);
            throw new AssertionError("Expected entry predecessor rejection");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("Entry block 0")) throw expected;
            checks++;
        }

        // 6. Verifier rejects handler PHI operand defined AT/AFTER a throwing instruction (H7).
        Value exVal = Value.ref(1, "java/lang/Throwable", perfPol);
        Value postDef = Value.primitive(2, IrType.I32, perfPol);
        Value phiRes = Value.primitive(3, IrType.I32, perfPol);
        ExceptionSite site = new ExceptionSite(0, List.of(new ExceptionSite.HandlerEdge(null, 1, 0, 2, 5)));
        BasicBlock tryBlk = new BasicBlock(0, 0, false, null, List.of(), List.of(
                Instruction.builder(0, IrOp.IDIV, 0, perfPol).operands(p0, p0).result(Value.primitive(4, IrType.I32, perfPol)).effect(Effect.MAY_THROW).exceptionSite(site).build(),
                Instruction.builder(1, IrOp.CONST_I32, 1, perfPol).result(postDef).intArg(99).build()),
                Instruction.builder(2, IrOp.RETURN_VAL, 2, perfPol).operands(postDef).build(),
                List.of(), List.of(1));
        BasicBlock catchBlk = new BasicBlock(1, 5, true, exVal,
                List.of(Instruction.builder(3, IrOp.PHI, 5, perfPol).result(phiRes).operands(postDef).phiPreds(new int[]{0}).build()),
                List.of(),
                Instruction.builder(4, IrOp.RETURN_VAL, 6, perfPol).operands(phiRes).build(),
                List.of(), List.of());
        IrMethod badHandlerPhi = new IrMethod(new MethodIdentity("test/Bad", "h", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(p0), List.of(tryBlk, catchBlk), 5, List.of());
        try {
            IrVerifier.verify(badHandlerPhi);
            throw new AssertionError("Expected post-throw handler PHI rejection");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains("does not precede throwing")) throw expected;
            checks++;
        }

        // 7. Verifier rejects IrOp.PARAM in block body and bad INVOKE_STATIC arg counts.
        BasicBlock paramBodyBlk = new BasicBlock(0, 0, false, null, List.of(),
                List.of(Instruction.builder(0, IrOp.PARAM, 0, perfPol).result(v1).build()),
                Instruction.builder(1, IrOp.RETURN_VAL, 1, perfPol).operands(v1).build(), List.of(), List.of());
        IrMethod badParamBody = new IrMethod(new MethodIdentity("test/Bad", "p", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(p0), List.of(paramBodyBlk), 2, List.of());
        try {
            IrVerifier.verify(badParamBody);
            throw new AssertionError("Expected PARAM in body rejection");
        } catch (IllegalStateException expected) {
            checks++;
        }

        BasicBlock badCallBlk = new BasicBlock(0, 0, false, null, List.of(),
                List.of(Instruction.builder(0, IrOp.INVOKE_STATIC, 0, perfPol)
                        .member("java/lang/Math", "max", "(II)I", false).operands(p0).result(v1).build()),
                Instruction.builder(1, IrOp.RETURN_VAL, 1, perfPol).operands(v1).build(), List.of(), List.of());
        IrMethod badCall = new IrMethod(new MethodIdentity("test/Bad", "c", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(p0), List.of(badCallBlk), 2, List.of());
        try {
            IrVerifier.verify(badCall);
            throw new AssertionError("Expected bad INVOKE_STATIC arg count rejection");
        } catch (IllegalStateException expected) {
            checks++;
        }

        // 8. IrMethod.irHash must reflect rawUtf8 string contents (M6).
        Value s1 = Value.ref(0, "java/lang/String", perfPol);
        BasicBlock strBlkA = new BasicBlock(0, 0, false, null, List.of(),
                List.of(Instruction.builder(0, IrOp.CONST_STRING, 0, perfPol).result(s1).rawUtf8("alpha".getBytes()).build()),
                Instruction.builder(1, IrOp.RETURN_VAL, 1, perfPol).operands(s1).build(), List.of(), List.of());
        BasicBlock strBlkB = new BasicBlock(0, 0, false, null, List.of(),
                List.of(Instruction.builder(0, IrOp.CONST_STRING, 0, perfPol).result(s1).rawUtf8("bravo".getBytes()).build()),
                Instruction.builder(1, IrOp.RETURN_VAL, 1, perfPol).operands(s1).build(), List.of(), List.of());
        IrMethod irStrA = new IrMethod(new MethodIdentity("test/S", "m", "()Ljava/lang/String;", 9, "0".repeat(64)),
                true, List.of(), IrType.REF, List.of(), List.of(strBlkA), 1, List.of());
        IrMethod irStrB = new IrMethod(new MethodIdentity("test/S", "m", "()Ljava/lang/String;", 9, "0".repeat(64)),
                true, List.of(), IrType.REF, List.of(), List.of(strBlkB), 1, List.of());
        if (irStrA.irHash.equals(irStrB.irHash)) throw new AssertionError("irHash did not cover rawUtf8 string content");
        checks++;

        // 9. VerifiedIr / Instruction immutability: mutating returned copies does not alter verified IR or hash.
        VerifiedIr vStrA = IrVerifier.verify(irStrA);
        byte[] utfCopy = vStrA.method.blocks.get(0).instructions.get(0).rawUtf8Copy();
        utfCopy[0] ^= (byte) 0xFF;
        if (vStrA.method.blocks.get(0).instructions.get(0).rawUtf8Copy()[0] != (byte) 'a') {
            throw new AssertionError("Mutating rawUtf8Copy corrupted verified Instruction");
        }
        BasicBlock swBlk = new BasicBlock(0, 0, false, null, List.of(), List.of(),
                Instruction.builder(0, IrOp.SWITCH, 0, perfPol).operands(p0).switchKeys(new int[]{1}).targets(1, 1).build(),
                List.of(1), List.of());
        BasicBlock swEnd = new BasicBlock(1, 4, false, null, List.of(), List.of(),
                Instruction.builder(1, IrOp.RETURN_VAL, 4, perfPol).operands(p0).build(), List.of(), List.of());
        VerifiedIr vSw = IrVerifier.verify(new IrMethod(new MethodIdentity("test/Sw", "m", "(I)I", 9, "0".repeat(64)),
                true, List.of(IrType.I32), IrType.I32, List.of(p0), List.of(swBlk, swEnd), 1, List.of()));
        int[] tCopy = vSw.method.blocks.get(0).terminator.targetsCopy();
        int[] kCopy = vSw.method.blocks.get(0).terminator.switchKeysCopy();
        tCopy[0] = 99;
        kCopy[0] = 999;
        if (vSw.method.blocks.get(0).terminator.targetAt(0) != 1 || vSw.method.blocks.get(0).terminator.switchKeyAt(0) != 1) {
            throw new AssertionError("Mutating targetsCopy/switchKeysCopy corrupted verified Instruction");
        }
        checks++;

        checkOperandDefinitions(perfPol);
        System.out.println("ProtectIR checks passed: " + checks);
    }

    private static void checkOperandDefinitions(PolicyMetadata policy) {
        Value param = Value.ref(0, "java/lang/String", policy);
        PolicyMetadata equivalentPolicy = new PolicyMetadata(policy.originPcs, policy.policyDomain,
                policy.policyDeps, policy.minimumProtection, policy.allowedBackends, policy.obligations);
        IrVerifier.verify(returnOperand(param, Value.ref(0, "java/lang/String", equivalentPolicy)));
        checks++;

        for (Value mismatched : List.of(
                Value.primitive(0, IrType.I32, policy),
                Value.ref(0, "java/lang/Object", policy),
                Value.uninitRef(0, "java/lang/String", 1, policy),
                Value.ref(0, "java/lang/String", PolicyMetadata.defaultPerformance(10)))) {
            try {
                IrVerifier.verify(returnOperand(param, mismatched));
                throw new AssertionError("Expected operand definition mismatch for " + mismatched);
            } catch (IllegalStateException expected) {
                if (!expected.getMessage().contains("does not match its SSA definition")) throw expected;
                checks++;
            }
        }
    }

    private static IrMethod returnOperand(Value param, Value operand) {
        String desc = operand.type == IrType.I32 ? "(Ljava/lang/String;)I" : "(Ljava/lang/String;)Ljava/lang/String;";
        Instruction ret = Instruction.builder(0, IrOp.RETURN_VAL, 0, param.policy).operands(operand).build();
        BasicBlock block = new BasicBlock(0, 0, false, null, List.of(), List.of(), ret, List.of(), List.of());
        return new IrMethod(new MethodIdentity("test/Operands", "m", desc, 9, "0".repeat(64)),
                true, List.of(IrType.REF), operand.type, List.of(param), List.of(block), 1, List.of());
    }
}
