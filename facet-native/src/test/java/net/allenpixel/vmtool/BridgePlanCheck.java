package net.allenpixel.vmtool;

import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassReader;
import net.allenpixel.vmrt.Isa;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Focused T4 check: every dynamic invoke/field instruction gets exactly one BridgePlan
 *  whose site id is the original bytecode PC, and the generated half agrees with the
 *  lifted program. Erased-bridge and direct routes are both exercised. */
public final class BridgePlanCheck {
    public static final class Target {
        public int value;
        public int twice(int x) { return x * 2; }
    }

    public static final class Fixture {
        public int field;
        public static long sfield;
        public int run(Target t, String s) {
            int a = t.twice(field);
            sfield = a + s.length();
            field = a;
            t.value = a;
            return a + t.value;
        }
    }

    public static void main(String[] args) throws Exception {
        String fixture = Fixture.class.getName().replace('.', '/');
        Set<String> previousPayload = Lifter.PAYLOAD_CLASSES;
        try {
            // Target is deliberately outside the payload: its call and field access must
            // take the erased bridge, while Fixture/String sites stay direct.
            Lifter.PAYLOAD_CLASSES = new HashSet<String>(Arrays.asList(fixture));
            ClassFile cf;
            try (InputStream in = BridgePlanCheck.class.getResourceAsStream("/" + fixture + ".class")) {
                if (in == null) throw new AssertionError("missing fixture class");
                cf = ClassReader.parse(in.readAllBytes());
            }
            ClassFile.Member method = null;
            for (ClassFile.Member m : cf.methods) if (m.name(cf).equals("run")) method = m;
            if (method == null) throw new AssertionError("fixture method missing");

            List<Integer> dynamicPcs = new ArrayList<Integer>();
            for (Bytecode.Insn in : Bytecode.decode(method.code.code).insns)
                if (in.op >= 0xB2 && in.op <= 0xB9) dynamicPcs.add(in.pc);

            VmMethod first = Lifter.lift(cf, method, new Random(20261023));
            if (first.sites.size() != dynamicPcs.size())
                throw new AssertionError("site count " + first.sites.size() + " != dynamic instructions " + dynamicPcs.size());
            Set<Integer> seen = new HashSet<Integer>();
            int erased = 0;
            int direct = 0;
            int erasedPuts = 0;
            int directPuts = 0;
            for (int i = 0; i < first.sites.size(); i++) {
                BridgePlan p = first.sites.get(i);
                if (p.siteId != dynamicPcs.get(i))
                    throw new AssertionError("site " + i + " pc " + p.siteId + " != " + dynamicPcs.get(i));
                if (!seen.add(p.siteId)) throw new AssertionError("duplicate site pc " + p.siteId);
                if (p.opVpc < 0 || p.opVpc >= first.program.length)
                    throw new AssertionError("site " + p.siteId + " has no program word");
                if (first.program[p.opVpc] != p.vmOpcode)
                    throw new AssertionError("site " + p.siteId + " opcode mismatch");
                if (p.constIndex < 0 || p.constIndex >= first.consts.size())
                    throw new AssertionError("site " + p.siteId + " constant out of range");
                if (p.dstKind == 0) {
                    if (p.dstReg != -1) throw new AssertionError("void site " + p.siteId + " has a destination");
                } else {
                    int limit = p.dstKind == 9 ? first.rCount : first.wCount;
                    if (p.dstReg < 0 || p.dstReg >= limit)
                        throw new AssertionError("site " + p.siteId + " destination " + p.dstReg + " outside " + limit);
                }
                for (int k = 0; k < p.inputPacked.length; k++) {
                    int packed = p.inputPacked[k];
                    int limit = (packed & 1) != 0 ? first.wCount : first.rCount;
                    if ((packed >>> 1) >= limit)
                        throw new AssertionError("site " + p.siteId + " input register outside " + limit);
                    if (p.inputKinds[k] == 9 && (packed & 1) != 0)
                        throw new AssertionError("reference input marked primitive");
                }
                if (p.opcode == 0xB5) {
                    // Direct PUTF_* emits (value, receiver). The erased bridge's descriptor is
                    // (Object, field)V, so its INVOKE_V operands are (receiver, value) and the
                    // site table must record exactly what the program stream executes.
                    int[] kinds = p.erasedBridge ? new int[]{9, 5} : new int[]{5, 9};
                    if (!Arrays.equals(p.inputKinds, kinds))
                        throw new AssertionError("site " + p.siteId + " putfield kinds "
                                + Arrays.toString(p.inputKinds) + " != " + Arrays.toString(kinds));
                    // INVOKE_V operands are packed; the direct PUTF_* word carries plain
                    // register indices because the opcode already fixes both kinds.
                    int base = p.opVpc + (p.erasedBridge ? 3 : 2);
                    int vWord = p.erasedBridge ? p.inputPacked[0] : (p.inputPacked[0] >>> 1);
                    int oWord = p.erasedBridge ? p.inputPacked[1] : (p.inputPacked[1] >>> 1);
                    if (first.program[base] != vWord || first.program[base + 1] != oWord)
                        throw new AssertionError("site " + p.siteId + " erased=" + p.erasedBridge
                                + " opVpc=" + p.opVpc + " cp=" + p.constIndex + " dst=" + p.dstReg + "/" + p.dstKind
                                + " words=" + Arrays.toString(Arrays.copyOfRange(first.program, p.opVpc,
                                Math.min(first.program.length, p.opVpc + 6)))
                                + " packed=" + Arrays.toString(p.inputPacked)
                                + " kinds=" + Arrays.toString(p.inputKinds));
                    if (p.erasedBridge) erasedPuts++;
                    else directPuts++;
                }
                if (p.erasedBridge) erased++;
                else direct++;
                // T4 asserted the placeholder; T5's lifter writes the mode-based reason for
                // every site, so the vocabulary is now explicit and finite.
                if (!p.typed() && !"invoke-mode-legacy".equals(p.routeReason)
                        && !"erased-bridge-keeps-legacy".equals(p.routeReason)
                        && !"special-or-constructor-keeps-legacy".equals(p.routeReason)
                        && !"typed-field-t6-reserved".equals(p.routeReason))
                    throw new AssertionError("legacy site " + p.siteId + " lost its route reason: "
                            + p.routeReason);
            }
            if (erased != 3 || direct != 4)
                throw new AssertionError("expected 3 erased and 4 direct sites, got " + erased + "/" + direct);
            if (erasedPuts != 1 || directPuts != 1)
                throw new AssertionError("expected one erased and one direct putfield, got "
                        + erasedPuts + "/" + directPuts);

            // The fixture must survive a differently seeded layout with the same stable
            // identity, only the program word moving.
            VmMethod second = Lifter.lift(cf, method, new Random(7));
            if (second.sites.size() != first.sites.size())
                throw new AssertionError("seeded lifting changed the site count");
            for (int i = 0; i < first.sites.size(); i++) {
                BridgePlan a = first.sites.get(i), b = second.sites.get(i);
                if (a.siteId != b.siteId || a.opcode != b.opcode || !a.targetName.equals(b.targetName))
                    throw new AssertionError("site identity changed across seeds at " + a.siteId);
                if (second.program[b.opVpc] != b.vmOpcode)
                    throw new AssertionError("seeded site opcode mismatch at " + b.siteId);
            }
            System.out.println("BridgePlan check passed: " + first.sites.size() + " sites ("
                    + erased + " erased, " + direct + " direct)");

            // ---- T5: typed routing under typed-auto and typed-required ----
            String previousMode = Lifter.INVOKE_TYPED;
            try {
                Lifter.INVOKE_TYPED = "typed-auto";
                VmMethod auto = Lifter.lift(cf, method, new Random(20261023));
                int typedCount = 0;
                for (BridgePlan p : auto.sites) {
                    if (p.erasedBridge) {
                        if (p.typed() || p.vmOpcode == Isa.TYPED_INVOKE)
                            throw new AssertionError("erased site " + p.siteId + " left the legacy route");
                        if (!"erased-bridge-keeps-legacy".equals(p.routeReason))
                            throw new AssertionError("erased site " + p.siteId + " lost its reason");
                        continue;
                    }
                    if (p.opcode <= 0xB5) {
                        // Field sites stay legacy until T6.
                        if (p.typed() || !"typed-field-t6-reserved".equals(p.routeReason))
                            throw new AssertionError("field site " + p.siteId + " took the typed route");
                        continue;
                    }
                    // The only non-erased invoke site here is the direct String.length call.
                    if (!p.typed() || p.vmOpcode != Isa.TYPED_INVOKE)
                        throw new AssertionError("eligible site " + p.siteId + " stayed legacy");
                    if (auto.program[p.opVpc] != Isa.TYPED_INVOKE)
                        throw new AssertionError("typed site " + p.siteId + " opcode word mismatch");
                    if (auto.program[p.opVpc + 1] != p.siteId)
                        throw new AssertionError("typed site " + p.siteId + " operand is not the original PC");
                    if (!"typed-auto-eligible".equals(p.routeReason))
                        throw new AssertionError("typed site " + p.siteId + " lost its reason");
                    if (p.dstKind == 0 ? p.dstReg != -1
                            : (p.dstReg < 0 || p.dstReg >= (p.dstKind == 9 ? auto.rCount : auto.wCount)))
                        throw new AssertionError("typed site " + p.siteId + " destination invalid");
                    typedCount++;
                }
                if (typedCount != 1)
                    throw new AssertionError("expected exactly 1 typed site, got " + typedCount);

                // The pool feature mask follows the routes actually present; the conversion
                // report must record the same mask (the stale-initializer defect this guards).
                int mask = CodePoolGen.featureMask(java.util.Collections.singletonList(auto));
                if (mask != (net.allenpixel.vmrt.RuntimeAbi.FEATURE_SITES
                        | net.allenpixel.vmrt.RuntimeAbi.FEATURE_TYPED_INVOKE))
                    throw new AssertionError("typed fixture feature mask " + mask);

                Lifter.INVOKE_TYPED = "typed-required";
                try {
                    Lifter.lift(cf, method, new Random(20261023));
                    throw new AssertionError("typed-required accepted ineligible sites");
                } catch (Lifter.LiftFail failure) {
                    if (!failure.getMessage().startsWith("typed-required:"))
                        throw new AssertionError("typed-required failed for the wrong reason", failure);
                }
            } finally {
                Lifter.INVOKE_TYPED = previousMode;
            }
            System.out.println("BridgePlan check passed: typed-auto routing and typed-required refusal");
        } finally {
            Lifter.PAYLOAD_CLASSES = previousPayload;
        }
    }
}
