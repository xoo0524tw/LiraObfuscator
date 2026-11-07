package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.vmrt.Isa;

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
        public int branch(int n) {
            try {
                switch (n) {
                    case 1: field = n; break;
                    case 100: sfield = n; break;
                    default: field = field / n;
                }
                return field;
            } catch (ArithmeticException failure) {
                field = 17;
                return field;
            }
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
                        && !"field-mode-legacy".equals(p.routeReason))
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
                        // Invoke mode must not enable the independent field mode.
                        if (p.typed() || !"field-mode-legacy".equals(p.routeReason))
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
                if (mask != (net.allenpixel.obfuscator.vmrt.RuntimeAbi.FEATURE_SITES
                        | net.allenpixel.obfuscator.vmrt.RuntimeAbi.FEATURE_TYPED_INVOKE))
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
            checkFieldModes(cf, method, fixture);
            System.out.println("BridgePlan check passed: invoke/field mode isolation and required refusals");
        } finally {
            Lifter.PAYLOAD_CLASSES = previousPayload;
        }
    }

    private static void checkFieldModes(ClassFile cf, ClassFile.Member method, String fixture) {
        String invoke = Lifter.INVOKE_TYPED, field = Lifter.FIELD_TYPED;
        Set<String> payload = Lifter.PAYLOAD_CLASSES;
        try {
            for (VmRewriter.FieldMode mode : VmRewriter.FieldMode.values())
                if (VmRewriter.FieldMode.fromOption(mode.label()) != mode)
                    throw new AssertionError("field option round trip");
            try {
                VmRewriter.FieldMode.fromOption("typed");
                throw new AssertionError("unknown field option accepted");
            } catch (IllegalArgumentException expected) {
                if (!expected.getMessage().contains("--vm-field-mode")) throw expected;
            }
            Lifter.INVOKE_TYPED = "legacy";
            Lifter.FIELD_TYPED = "typed-auto";
            VmMethod fields = Lifter.lift(cf, method, new Random(1));
            int count = 0;
            for (BridgePlan site : fields.sites) {
                if (site.field() && !site.erasedBridge) {
                    if (!site.typed() || site.vmOpcode != Isa.TYPED_FIELD
                            || fields.program[site.opVpc + 1] != site.originalPc())
                        throw new AssertionError("eligible field not typed at " + site.siteId);
                    if (site.opcode == 0xB5 && !Arrays.equals(site.inputKinds, new int[]{5, 9}))
                        throw new AssertionError("typed putfield lost direct value/receiver order");
                    count++;
                } else if (site.typed()) throw new AssertionError("field mode enabled invoke/erased site");
            }
            if (count != 3) throw new AssertionError("typed field count " + count);
            int fieldMask = net.allenpixel.obfuscator.vmrt.RuntimeAbi.FEATURE_SITES
                    | net.allenpixel.obfuscator.vmrt.RuntimeAbi.FEATURE_TYPED_FIELD;
            if (CodePoolGen.featureMask(List.of(fields)) != fieldMask)
                throw new AssertionError("field-only mask must not advertise typed invoke");
            Lifter.INVOKE_TYPED = "typed-auto";
            VmMethod mixed = Lifter.lift(cf, method, new Random(3));
            if (CodePoolGen.featureMask(List.of(mixed)) != (fieldMask
                    | net.allenpixel.obfuscator.vmrt.RuntimeAbi.FEATURE_TYPED_INVOKE))
                throw new AssertionError("mixed mask dropped a feature");
            Lifter.INVOKE_TYPED = "legacy";
            Lifter.FIELD_TYPED = "typed-required";
            checkFieldLayout(cf);
            expectFieldRefusal(cf, method, "TYPED_FIELD_ERASED_BRIDGE");

            // Known owner without member metadata cannot authorize a helper setter.
            Lifter.PAYLOAD_CLASSES = Set.of(fixture, Target.class.getName().replace('.', '/'));
            expectFieldRefusal(cf, method, "TYPED_FIELD_METADATA_UNAVAILABLE");

            // Final writes keep the pre-existing legacy boundary; no new helper may move
            // a write out of its original legal initializer, even for old class versions.
            for (String name : List.of("field", "sfield")) {
                ClassFile.Member own = cf.fields.stream().filter(f -> f.name(cf).equals(name)).findFirst().orElseThrow();
                int access = own.access;
                try {
                    own.access |= org.objectweb.asm.Opcodes.ACC_FINAL;
                    Lifter.FIELD_TYPED = "typed-auto";
                    VmMethod auto = Lifter.lift(cf, method, new Random(5));
                    for (BridgePlan p : auto.sites)
                        if ((p.opcode == 0xB3 || p.opcode == 0xB5) && p.targetOwner.equals(fixture)
                                && p.targetName.equals(name)
                                && (p.typed() || !p.routeReason.equals("final-field-write-keeps-legacy")))
                            throw new AssertionError("final setter acquired a typed adapter");
                    Lifter.FIELD_TYPED = "typed-required";
                    expectFieldRefusal(cf, method, "TYPED_FIELD_FINAL_WRITE");
                } finally {
                    own.access = access;
                }
            }
        } finally {
            Lifter.PAYLOAD_CLASSES = payload;
            Lifter.INVOKE_TYPED = invoke;
            Lifter.FIELD_TYPED = field;
        }
    }

    private static void checkFieldLayout(ClassFile cf) {
        ClassFile.Member branch = cf.findMethod("branch", "(I)I");
        boolean shuffle = Lifter.SHUFFLE_BLOCKS;
        try {
            for (boolean enabled : new boolean[]{false, true}) {
                Lifter.SHUFFLE_BLOCKS = enabled;
                for (int seed = 0; seed < 10; seed++) {
                    VmMethod vm = Lifter.lift(cf, branch, new Random(seed));
                    VmEncoder encoder = new VmEncoder(new Random(seed));
                    int[] masked = encoder.permute(vm.program, vm.opcodeWords);
                    Set<Integer> starts = new HashSet<>();
                    for (int at : vm.opcodeWords) starts.add(at);
                    int[] row = CodePoolGen.siteRow(vm);
                    for (int i = 0; i < vm.sites.size(); i++) {
                        BridgePlan p = vm.sites.get(i);
                        if (!p.typed() || p.vmOpcode != Isa.TYPED_FIELD || !starts.contains(p.opVpc)
                                || (masked[p.opVpc] ^ encoder.xorKey()) != Isa.TYPED_FIELD
                                || masked[p.opVpc + 1] != p.siteId
                                || vm.pcMap[p.opVpc] != p.siteId || vm.pcMap[p.opVpc + 1] != p.siteId
                                || row[1 + i * 8] != p.siteId || row[2 + i * 8] != p.opVpc)
                            throw new AssertionError("typed field pc/word/site mapping drifted at seed " + seed);
                    }
                    for (int h = 0; h < vm.handlers.length; h += 4)
                        if (!starts.contains(vm.handlers[h + 2]))
                            throw new AssertionError("handler points inside typed instruction");
                }
            }
        } finally {
            Lifter.SHUFFLE_BLOCKS = shuffle;
        }
    }

    private static void expectFieldRefusal(ClassFile cf, ClassFile.Member method, String code) {
        try {
            Lifter.lift(cf, method, new Random(2));
            throw new AssertionError("typed-required field accepted " + code);
        } catch (Lifter.LiftFail rejected) {
            if (!code.equals(rejected.capabilityCode))
                throw new AssertionError("wrong field capability: " + rejected.capabilityCode, rejected);
        }
    }
}
