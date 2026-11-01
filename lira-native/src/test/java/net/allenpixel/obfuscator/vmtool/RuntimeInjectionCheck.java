package net.allenpixel.obfuscator.vmtool;

import net.allenpixel.obfuscator.nativetool.classfile.ClassFile;
import net.allenpixel.obfuscator.nativetool.classfile.ClassReader;
import net.allenpixel.obfuscator.nativetool.classfile.Cp;

import java.net.URL;
import java.net.JarURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Regression on runtime injection naming. VmRewriter writes each loader class under
 *  {@code ren.name(internal) + ".class"} with bytes from {@code ren.rename(raw)}. If a loader
 *  class is missing from Renamer's list, or a shorter runtime name gets substituted inside a
 *  longer one, the jar entry name and the class's own this_class disagree and the payload dies
 *  with NoClassDefFoundError (wrong name) the first time the VM touches it. FrameArena and
 *  Frames shipped that way: Renamer mapped Frame but not FrameArena, so substring replacement
 *  renamed them to "&lt;frame&gt;Arena" and "&lt;frame&gt;s" under their original, predictable
 *  entry paths. Nothing loaded them yet, so the whole matrix stayed green.
 *
 *  The class set is read from the loader output rather than from VmRewriter.runtimeClasses(),
 *  which needs a packaged jar; processResources copies exactly net/allenpixel/obfuscator/vmrt/** from the
 *  same directory, so the two sets are the same by construction. */
public final class RuntimeInjectionCheck {
    private static final String RUNTIME_PACKAGE = "net/allenpixel/obfuscator/vmrt/";
    private static final String RUNTIME_PACKAGE_DOTTED = "net.allenpixel.obfuscator.vmrt.";
    private static final long[] SEEDS = {20261018L, 1L, -9223372036854775808L, 0L};

    public static void main(String[] args) throws Exception {
        Map<String, byte[]> loader = loaderClasses();
        int checks = 0;
        for (long seed : SEEDS) {
            Renamer ren = new Renamer(new Random(seed));
            Map<String, String> entryOwners = new LinkedHashMap<>();
            for (Map.Entry<String, byte[]> e : loader.entrySet()) {
                String internal = e.getKey();
                String entry = ren.name(internal);
                ClassFile renamed = ClassReader.parse(ren.rename(e.getValue()));
                String self = renamed.className();
                if (!entry.equals(self))
                    throw new AssertionError("seed " + seed + ": " + internal + " is written to "
                            + entry + ".class but carries this_class " + self);
                if (entry.startsWith(RUNTIME_PACKAGE))
                    throw new AssertionError("seed " + seed + ": " + internal
                            + " keeps its predictable runtime path " + entry);
                for (Cp c : renamed.cp) {
                    if (c == null || c.tag != Cp.UTF8) continue;
                    String text = new String(c.utf, StandardCharsets.ISO_8859_1);
                    if (text.contains(RUNTIME_PACKAGE) || text.contains(RUNTIME_PACKAGE_DOTTED))
                        throw new AssertionError("seed " + seed + ": " + internal
                                + " still names the runtime package after renaming: " + text);
                }
                String previous = entryOwners.put(entry, internal);
                if (previous != null)
                    throw new AssertionError("seed " + seed + ": " + previous + " and " + internal
                            + " both rename to " + entry);
                checks += 4;
            }
        }
        // A random draw can repeat; the entryOwners collision check above is per seed, so a
        // repeat would already have failed. Fixed seeds keep this reproducible.
        System.out.println("Runtime injection naming checks passed: " + checks
                + " (" + loader.size() + " loader classes x " + SEEDS.length + " seeds)");
    }

    private static Map<String, byte[]> loaderClasses() throws Exception {
        URL loc = Class.forName("net.allenpixel.obfuscator.vmrt.Frame")
                .getProtectionDomain().getCodeSource().getLocation();
        Map<String, byte[]> out = new LinkedHashMap<>();
        if ("jar".equals(loc.getProtocol())) {
            JarURLConnection conn = (JarURLConnection) loc.openConnection();
            try (JarFile jar = conn.getJarFile()) {
                Enumeration<JarEntry> en = jar.entries();
                while (en.hasMoreElements()) {
                    JarEntry je = en.nextElement();
                    String n = je.getName();
                    if (n.startsWith(RUNTIME_PACKAGE) && n.endsWith(".class") && !je.isDirectory())
                        out.put(internalOf(n), VmRewriter.readAll(jar.getInputStream(je)));
                }
            }
        } else {
            Path dir = Paths.get(loc.toURI()).resolve(RUNTIME_PACKAGE);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.class")) {
                for (Path p : ds)
                    out.put(internalOf(RUNTIME_PACKAGE + p.getFileName()), Files.readAllBytes(p));
            }
        }
        if (out.isEmpty()) throw new AssertionError("no loader classes found at " + loc);
        return out;
    }

    private static String internalOf(String resourceName) {
        return resourceName.substring(0, resourceName.length() - ".class".length());
    }
}
