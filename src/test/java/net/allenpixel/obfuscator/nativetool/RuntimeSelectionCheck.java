package net.allenpixel.obfuscator.nativetool;

import net.allenpixel.obfuscator.nativetool.rewrite.JarRewriter;
import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.vmtool.Lifter;
import net.allenpixel.obfuscator.vmtool.VmMethod;
import net.allenpixel.obfuscator.vmtool.VmRewriter;
import net.allenpixel.obfuscator.vmtool.StubEmitter;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;

/** Regression: auto-selected Pool interfaces must remain Java; explicit errors remain. */
public final class RuntimeSelectionCheck {
    public interface PoolFixture { int code(int id); }
    public static final class OwnerFixture {
        public static int marker(int x) { return x + 1; }
        public static int branch(int x) { for (int i=0;i<5;i++) x = (x & 1) == 0 ? x + i : x - i; return x; }
    }
    public static void main(String[] args) throws Exception {
        String pool = PoolFixture.class.getName().replace('.', '/');
        String owner = OwnerFixture.class.getName().replace('.', '/');
        Path dir = Files.createTempDirectory("lira-runtime-selection-");
        Path input = dir.resolve("input.jar"), output = dir.resolve("output.jar");
        try {
            try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(input))) {
                for (String cls : Arrays.asList(pool, owner)) {
                    jar.putNextEntry(new JarEntry(cls + ".class"));
                    try (InputStream in = RuntimeSelectionCheck.class.getResourceAsStream("/" + cls + ".class")) {
                        jar.write(in.readAllBytes());
                    }
                    jar.closeEntry();
                }
            }
            String marker = owner + "#marker#(I)I";
            JarRewriter auto = new JarRewriter(Collections.singleton(marker), Collections.emptySet(),
                    new HashSet<>(Arrays.asList(pool, owner)), Collections.emptySet());
            auto.run(input.toString(), output.toString());
            if (auto.stats().methodsConverted != 2 || !auto.converted().contains(marker)) throw new AssertionError("marker not converted");
            try (JarFile jar = new JarFile(output.toFile())) {
                if (jar.getEntry(pool + ".class") == null) throw new AssertionError("interface lost");
            }
            // Excluded helpers keep their exact Java bodies and expose a per-method reason.
            JarRewriter bounded = new JarRewriter(Collections.emptySet(), Collections.emptySet(),
                    Collections.singleton(owner), Collections.emptySet(), Collections.singleton(owner));
            bounded.run(input.toString(), output.toString());
            if (!bounded.converted().isEmpty()) throw new AssertionError("Java-only helper converted");
            try (JarFile before = new JarFile(input.toFile()); JarFile after = new JarFile(output.toFile())) {
                if (!Arrays.equals(before.getInputStream(before.getJarEntry(owner + ".class")).readAllBytes(),
                        after.getInputStream(after.getJarEntry(owner + ".class")).readAllBytes()))
                    throw new AssertionError("Java-only class bytes changed");
            }
            long boundaryRows = bounded.autoMethods().stream()
                    .filter(row -> "JAVA_ONLY_FRAME_LIFECYCLE".equals(row.get("reasonCode"))
                            && "rejected".equals(row.get("status")) && Boolean.FALSE.equals(row.get("converted"))).count();
            if (boundaryRows != 2) throw new AssertionError("missing lifecycle reasons: " + bounded.autoMethods());
            byte[] previousOutput = Files.readAllBytes(output);
            for (Set<String> automatic : List.of(Collections.<String>emptySet(), Collections.singleton(owner))) {
                try {
                    new JarRewriter(Collections.singleton(marker), Collections.singleton(owner), automatic,
                            Collections.emptySet(), Collections.singleton(owner)).run(input.toString(), output.toString());
                    throw new AssertionError("explicit Java-only selection accepted");
                } catch (CapabilityRejected expected) {
                    if (!expected.code.equals("JAVA_ONLY_FRAME_LIFECYCLE") || !expected.identity.equals(marker)
                            || !expected.backend.equals("native") || !expected.phase.equals("eligibility")) throw expected;
                }
                if (!Arrays.equals(previousOutput,Files.readAllBytes(output)))
                    throw new AssertionError("rejection overwrote existing output");
            }
            VmRewriter.Result vm = new VmRewriter.Result();
            vm.runtimeOrigins.put("renamed/Lifecycle", "net/allenpixel/obfuscator/vmrt/Frames");
            vm.runtimeOrigins.put("renamed/Arena", "net/allenpixel/obfuscator/vmrt/FrameArena");
            vm.runtimeOrigins.put("renamed/VM", "net/allenpixel/obfuscator/vmrt/VM");
            vm.runtimeOrigins.put("net/allenpixel/obfuscator/vmrt/Frames", "payload/Frames");
            if (!Main.javaOnlyRuntimeClasses(vm,StubEmitter.FrameMode.ARENA)
                    .equals(Set.of("renamed/Lifecycle","renamed/Arena")))
                throw new AssertionError("boundary did not use exact runtime origins");
            if (!Main.javaOnlyRuntimeClasses(vm,StubEmitter.FrameMode.FRESH).isEmpty())
                throw new AssertionError("fresh runtime selection changed");
            try {
                new JarRewriter(Collections.singleton(pool + "#code#(I)I"), Collections.emptySet(),
                        Collections.singleton(pool), Collections.emptySet()).run(input.toString(), output.toString());
                throw new AssertionError("explicit interface selection accepted");
            } catch (IllegalArgumentException expected) {
                if (!expected.getMessage().contains("Unsupported native owner")) throw expected;
            }
            try (InputStream in = RuntimeSelectionCheck.class.getResourceAsStream("/" + owner + ".class")) {
                ClassFile cf = ClassReader.parse(in.readAllBytes());
                for (ClassFile.Member m : cf.methods) if (m.name(cf).equals("branch")) {
                    VmMethod first = Lifter.lift(cf, m, new Random(20261012));
                    VmMethod second = Lifter.lift(cf, m, new Random(20261012));
                    if (!Arrays.equals(first.program, second.program) || first.wCount != second.wCount
                            || first.rCount != second.rCount || !Arrays.equals(first.pcMap, second.pcMap))
                        throw new AssertionError("seeded lifting is not reproducible");
                }
            }
            System.out.println("Runtime selection and seeded lifting regressions passed");
        } finally {
            Files.deleteIfExists(output); Files.deleteIfExists(input); Files.deleteIfExists(dir);
        }
    }
}
