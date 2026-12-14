package net.allenpixel.obfuscator.nativetool.compile;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Locates a C compiler (zig cc / gcc / clang; MSVC later) and builds the shared library.
 * zig is preferred: a single binary that also cross-compiles to linux/macos for free. */
public final class Toolchain {
    public final String ccPath;      // compiler executable
    public final boolean isZig;
    public final String target;      // zig --target triple, null for host

    public Toolchain(String ccPath, boolean isZig, String target) {
        this.ccPath = ccPath;
        this.isZig = isZig;
        this.target = target;
    }

    public static Toolchain find(String preference) {
        if (preference != null && !preference.equals("auto")) {
            Path p = Paths.get(preference);
            if (Files.exists(p)) return new Toolchain(p.toAbsolutePath().toString(), p.getFileName().toString().startsWith("zig"), null);
            Path inPath = findInPath(preference);
            if (inPath != null) return new Toolchain(inPath.toString(), preference.startsWith("zig"), null);
        }
        if (preference != null && !preference.equals("auto")) throw new IllegalArgumentException("Compiler not found: " + preference);
        Path zig = findInPath("zig");
        if (zig == null) zig = findZigInHome();
        if (zig != null) return new Toolchain(zig.toString(), true, null);
        for (String cc : new String[]{"gcc", "clang", "cc"}) {
            Path p = findInPath(cc);
            if (p != null) return new Toolchain(p.toString(), false, null);
        }
        return null;
    }

    private static Path findInPath(String exe) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        String[] exts = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                ? new String[]{"", ".exe"} : new String[]{""};
        for (String dir : path.split(java.io.File.pathSeparator)) {
            for (String ext : exts) {
                Path p = Paths.get(dir, exe + ext);
                if (Files.exists(p)) return p.toAbsolutePath();
            }
        }
        return null;
    }

    private static Path findZigInHome() {
        Path home = Paths.get(System.getProperty("user.home"), ".lira", "tools");
        if (!Files.isDirectory(home)) return null;
        try (java.util.stream.Stream<Path> s = Files.list(home)) {
            Path win = s.filter(p -> p.getFileName().toString().startsWith("zig-"))
                    .map(p -> p.resolve("zig.exe"))
                    .filter(Files::exists)
                    .findFirst().orElse(null);
            if (win != null) return win;
        } catch (Exception e) {
            return null;
        }
        try (java.util.stream.Stream<Path> s = Files.list(home)) {
            return s.filter(p -> p.getFileName().toString().startsWith("zig-"))
                    .map(p -> p.resolve("zig"))
                    .filter(Files::exists)
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    public static void validateTarget(String target) {
        if (!java.util.Arrays.asList("windows-x64", "linux-x64", "macos-x64").contains(target))
            throw new IllegalArgumentException("Unsupported target: " + target);
    }
    public static String resourceFor(String target) {
        validateTarget(target);
        return "native_x64_" + target.substring(0,target.indexOf('-')) + ".bin";
    }
    public static String reflectResourceFor(String target) {
        validateTarget(target);
        return target.startsWith("windows") ? "native_x64_windows_boot.bin" : null;
    }
    public byte[] compileReflectBootstrap(Path workDir, byte[] reflectC) throws Exception {
        return compileReflectBootstrap(workDir, reflectC, null, null);
    }

    public byte[] compileReflectBootstrap(Path workDir, byte[] reflectC, Path sharedZigCacheDir) throws Exception {
        return compileReflectBootstrap(workDir, reflectC, sharedZigCacheDir, null);
    }

    public byte[] compileReflectBootstrap(Path workDir, byte[] reflectC, Path sharedZigCacheDir,
                                          net.allenpixel.obfuscator.nativetool.rewrite.NativeLoaderRenamer renamer) throws Exception {
        String host = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch");
        if (!isZig && (!host.contains("win") || !(arch.equals("amd64") || arch.equals("x86_64"))))
            throw new IllegalArgumentException("Cross compilation requires zig");
        Files.createDirectories(workDir);
        if (renamer != null) {
            String header = "#define LIRA_LOADER_CLASS \"" + renamer.loaderClass + "\"\n"
                    + "#define LIRA_M_RLOAD \"" + renamer.mReflectLoad + "\"\n"
                    + "#define LIRA_M_RREG \"" + renamer.mReflectRegister + "\"\n"
                    + "#define LIRA_M_RENV \"" + renamer.mReflectEnvelope + "\"\n"
                    + "#define LIRA_CORE_REG \"" + renamer.cCoreRegExport + "\"\n"
                    + "#define LIRA_CORE_ENV \"" + renamer.cCoreEnvExport + "\"\n";
            byte[] hb = header.getBytes(StandardCharsets.UTF_8);
            byte[] combined = new byte[hb.length + reflectC.length];
            System.arraycopy(hb, 0, combined, 0, hb.length);
            System.arraycopy(reflectC, 0, combined, hb.length, reflectC.length);
            Files.write(workDir.resolve("lira_reflect.c"), combined);
        } else {
            Files.write(workDir.resolve("lira_reflect.c"), reflectC);
        }
        String md = "#ifndef LIRA_JNI_MD_H\n#define LIRA_JNI_MD_H\n"
                + "#define JNIEXPORT __declspec(dllexport)\n#define JNIIMPORT __declspec(dllimport)\n"
                + "#define JNICALL\ntypedef int jint;\ntypedef long long jlong;\ntypedef signed char jbyte;\n#endif\n";
        Files.write(workDir.resolve("jni_md.h"), md.getBytes(StandardCharsets.UTF_8));
        String output = "reflect.dll";
        List<String> cmd = new ArrayList<>();
        cmd.add(ccPath); if (isZig) cmd.add("cc");
        if (isZig) { cmd.add("-target"); cmd.add("x86_64-windows-gnu"); }
        cmd.add("-shared"); cmd.add("-O2"); cmd.add("-std=c11"); cmd.add("-fvisibility=hidden"); cmd.add("-Wl,-s");
        cmd.add("-I."); cmd.add("-I" + Paths.get(System.getProperty("java.home"), "include"));
        cmd.add("lira_reflect.c"); cmd.add("-o"); cmd.add(output);
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(workDir.toFile()).redirectErrorStream(true);
        if (isZig) {
            pb.environment().put("ZIG_GLOBAL_CACHE_DIR", resolveZigCacheDir(workDir, sharedZigCacheDir).toString());
            pb.environment().put("ZIG_LOCAL_CACHE_DIR", workDir.resolve("zig-local-cache").toAbsolutePath().normalize().toString());
        }
        Process proc = pb.start(); byte[] log = readAll(proc.getInputStream()); int rc = proc.waitFor();
        Files.write(workDir.resolve("reflect-compiler.log"), log);
        if (rc != 0) throw new IllegalStateException("Reflective loader compiler failed: " + new String(log, StandardCharsets.UTF_8));
        return Files.readAllBytes(workDir.resolve(output));
    }

    public byte[] compileTarget(Path workDir, String generated, byte[] interpC, byte[] interpH, String platform) throws Exception {
        return compileTarget(workDir, generated, interpC, interpH, platform, NativeOptProfile.BALANCED, null);
    }

    public byte[] compileTarget(Path workDir, String generated, byte[] interpC, byte[] interpH,
                                String platform, NativeOptProfile optProfile, Path sharedZigCacheDir) throws Exception {
        validateTarget(platform);
        NativeOptProfile profile = optProfile == null ? NativeOptProfile.BALANCED : optProfile;
        boolean windows=platform.startsWith("windows"), mac=platform.startsWith("macos");
        String host=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
        boolean hostMatches=windows?host.contains("win"):mac?host.contains("mac"):host.contains("linux");
        String arch=System.getProperty("os.arch");
        if (!isZig && (!hostMatches || !(arch.equals("amd64") || arch.equals("x86_64"))))
            throw new IllegalArgumentException("Cross compilation requires zig");
        Files.createDirectories(workDir);
        Files.write(workDir.resolve("jnic_data.c"),generated.getBytes(StandardCharsets.UTF_8));
        Files.write(workDir.resolve("jnic_interp.c"),interpC);
        Files.write(workDir.resolve("jnic_interp.h"),interpH);
        // Use the build JDK's platform-independent JNI function table with explicit x64 ABI types.
        // All three supported ABIs have 32-bit jint, 64-bit jlong and 8-bit jbyte.
        String md="#ifndef LIRA_JNI_MD_H\n#define LIRA_JNI_MD_H\n" +
            (windows?"#define JNIEXPORT __declspec(dllexport)\n#define JNIIMPORT __declspec(dllimport)\n":
             "#define JNIEXPORT __attribute__((visibility(\"default\")))\n#define JNIIMPORT JNIEXPORT\n")+
            "#define JNICALL\ntypedef int jint;\ntypedef long long jlong;\ntypedef signed char jbyte;\n#endif\n";
        Files.write(workDir.resolve("jni_md.h"),md.getBytes(StandardCharsets.UTF_8));
        String output=windows?"native.dll":mac?"native.dylib":"native.so";
        List<String> cmd=new ArrayList<>();cmd.add(ccPath);if(isZig)cmd.add("cc");
        if(isZig){cmd.add("-target");cmd.add(windows?"x86_64-windows-gnu":mac?"x86_64-macos":"x86_64-linux-gnu.2.17");}
        cmd.add(mac?"-dynamiclib":"-shared");
        cmd.addAll(profile.compilerFlags(windows, mac));
        cmd.add("-I.");cmd.add("-I"+Paths.get(System.getProperty("java.home"),"include"));
        cmd.add("jnic_data.c");cmd.add("jnic_interp.c");cmd.add("-o");cmd.add(output);
        if(!windows)cmd.add("-lm");
        ProcessBuilder pb=new ProcessBuilder(cmd).directory(workDir.toFile()).redirectErrorStream(true);
        // Zig global cache is content-addressed for compiler/sysroot objects only; each build's
        // generated jnic_data.c is always compiled fresh into the isolated workDir.
        if (isZig) {
            pb.environment().put("ZIG_GLOBAL_CACHE_DIR", resolveZigCacheDir(workDir, sharedZigCacheDir).toString());
            pb.environment().put("ZIG_LOCAL_CACHE_DIR", workDir.resolve("zig-local-cache").toAbsolutePath().normalize().toString());
        }
        Process proc=pb.start();byte[] log=readAll(proc.getInputStream());int rc=proc.waitFor();
        Files.write(workDir.resolve("compiler.log"),log);
        if(rc!=0)throw new IllegalStateException("Compiler failed for "+platform+": "+new String(log,StandardCharsets.UTF_8));
        return Files.readAllBytes(workDir.resolve(output));
    }

    /** Resolves Zig global cache directory: explicit arg > LIRA_ZIG_CACHE_DIR env > isolated workDir/zig-cache. */
    public Path resolveZigCacheDir(Path workDir, Path explicitCacheDir) throws Exception {
        Path base = explicitCacheDir;
        if (base == null) {
            String envCache = System.getenv("LIRA_ZIG_CACHE_DIR");
            if (envCache != null && !envCache.trim().isEmpty()) {
                base = Paths.get(envCache.trim());
            }
        }
        if (base == null) {
            return workDir.resolve("zig-cache").toAbsolutePath().normalize();
        }
        // Scope shared Zig cache by canonical compiler binary + lib identity to prevent stale toolchain reuse.
        Path rawCc = Paths.get(ccPath).toAbsolutePath().normalize();
        Path cc = Files.exists(rawCc) ? rawCc.toRealPath() : rawCc;
        Path libDir = cc.getParent() != null ? cc.getParent().resolve("lib") : null;
        String libInfo = (libDir != null && Files.exists(libDir))
                ? ("lib:" + Files.getLastModifiedTime(libDir).toMillis()) : "nolib";
        String key = cc + "|" + (Files.exists(cc) ? Files.size(cc) + "|" + Files.getLastModifiedTime(cc).toMillis() : "missing") + "|" + libInfo;
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(key.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(16);
        for (int i = 0; i < 8; i++) hex.append(String.format("%02x", digest[i] & 0xFF));
        Path scoped = base.toAbsolutePath().normalize().resolve("zig-" + hex);
        Files.createDirectories(scoped);
        return scoped;
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
