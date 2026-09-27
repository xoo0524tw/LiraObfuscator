package net.allenpixel.nativetool;

import net.allenpixel.nativetool.compile.Toolchain;
import net.allenpixel.nativetool.gen.CEmitter;
import net.allenpixel.nativetool.pack.BlobPacker;
import net.allenpixel.nativetool.rewrite.JarRewriter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** facet-native CLI: converts methods of an input jar into ACC_NATIVE implementations
 *  executed by a compiled C interpreter, packed into an encrypted library the injected
 *  loader unpacks at runtime.
 *
 *  Usage: java -jar facet-native.jar --in input.jar --out output.jar [--cc auto|zig|gcc|clang|path]
 *                                     [--exclude prefix]... [--work dir] */
public final class Main {
    public static void main(String[] args) throws Exception {
        String in = null, out = null, cc = "auto", work = null;
        List<String> excludes = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--in": in = args[++i]; break;
                case "--out": out = args[++i]; break;
                case "--cc": cc = args[++i]; break;
                case "--exclude": excludes.add(args[++i]); break;
                case "--work": work = args[++i]; break;
                case "--help": case "-h":
                    System.out.println("usage: --in <jar> --out <jar> [--cc auto|zig|gcc|clang|<path>] [--exclude <pkg prefix>]... [--work <dir>]");
                    return;
                default:
                    System.err.println("unknown arg: " + args[i]);
                    System.exit(2);
            }
        }
        if (in == null || out == null) { System.err.println("--in and --out are required"); System.exit(2); }

        long t0 = System.currentTimeMillis();
        JarRewriter rw = new JarRewriter(excludes);
        rw.run(in, out);
        System.out.println("[facet-native] classes scanned: " + rw.stats().classesScanned
                + ", converted: " + rw.stats().classesConverted
                + ", methods converted: " + rw.stats().methodsConverted
                + ", skips: " + rw.stats().skipReasons.size());
        for (String r : rw.stats().skipReasons) System.out.println("[facet-native]   skip: " + r);

        Toolchain tc = Toolchain.find(cc);
        if (tc == null) throw new IllegalStateException("no C compiler found (install zig, gcc or clang; or pass --cc <path>)");
        System.out.println("[facet-native] compiler: " + tc.ccPath);

        byte[] interpC = resource("/nativetool/jnic_interp.c");
        byte[] interpH = resource("/nativetool/jnic_interp.h");

        // assemble encrypted bytecode blob: "FNJC" + concatenated code streams
        int total = 4;
        for (byte[] cb : rw.conversion().codeBlobs) total += cb.length;
        byte[] stream = new byte[total];
        stream[0] = 'F'; stream[1] = 'N'; stream[2] = 'J'; stream[3] = 'C';
        int at = 4;
        for (byte[] cb : rw.conversion().codeBlobs) { System.arraycopy(cb, 0, stream, at, cb.length); at += cb.length; }
        byte[] key2 = new byte[32];
        new SecureRandom().nextBytes(key2);
        byte[] blob = BlobPacker.packBytecode(stream, key2);

        String generated = new CEmitter(rw.conversion(), rw.classRecs(), blob, key2).emit();
        Path workDir = work != null ? Paths.get(work) : Paths.get(out + "-work");
        String libFile = System.getProperty("os.name", "").toLowerCase().contains("win") ? "native.dll" : "native.so";
        long t1 = System.currentTimeMillis();
        byte[] lib = tc.compile(workDir, generated, interpC, interpH, libFile);
        long t2 = System.currentTimeMillis();
        System.out.println("[facet-native] generated C: " + (generated.length() / 1024) + " KB, compile: " + (t2 - t1) + " ms, lib: " + (lib.length / 1024) + " KB");

        byte[] packed = BlobPacker.pack(lib);
        Map<String, byte[]> extra = new LinkedHashMap<>();
        // inject ALL loader runtime classes (main class + nested helpers)
        java.net.URL codeSrc = Main.class.getProtectionDomain().getCodeSource().getLocation();
        try (java.util.jar.JarFile tool = new java.util.jar.JarFile(new java.io.File(codeSrc.toURI()))) {
            java.util.Enumeration<java.util.jar.JarEntry> en = tool.entries();
            String prefix = "nativetool/loader-classes/";
            while (en.hasMoreElements()) {
                java.util.jar.JarEntry je = en.nextElement();
                String n = je.getName();
                if (!je.isDirectory() && n.startsWith(prefix) && n.endsWith(".class")) {
                    extra.put(n.substring(prefix.length()), readAll(tool.getInputStream(je)));
                }
            }
        }
        extra.put("net/allenpixel/nativeloader/" + Toolchain.resourceForCurrentPlatform(), packed);
        JarRewriter.addToJar(out, extra);

        System.out.println("[facet-native] done in " + (t2 - t0) + " ms -> " + out);
    }

    private static byte[] resource(String path) throws Exception {
        byte[] r = Main.class.getResourceAsStream(path) == null ? null : readAll(Main.class.getResourceAsStream(path));
        if (r == null) throw new IllegalStateException("missing tool resource: " + path);
        return r;
    }

    private static byte[] readAll(java.io.InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }
}
