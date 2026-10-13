package net.allenpixel.nativetool;

import net.allenpixel.nativetool.rewrite.JarRewriter;
import net.allenpixel.nativetool.classfile.ClassFile;
import net.allenpixel.nativetool.classfile.ClassReader;
import net.allenpixel.vmtool.Lifter;
import net.allenpixel.vmtool.VmMethod;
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
        Path dir = Files.createTempDirectory("facet-runtime-selection-");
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
