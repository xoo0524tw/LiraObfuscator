package net.allenpixel.nativetool.compile;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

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
        String[] exts = System.getProperty("os.name", "").toLowerCase().contains("win")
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
        Path home = Paths.get(System.getProperty("user.home"), ".facet", "tools");
        if (!Files.isDirectory(home)) return null;
        try (java.util.stream.Stream<Path> s = Files.list(home)) {
            return s.filter(p -> p.getFileName().toString().startsWith("zig-"))
                    .map(p -> p.resolve("zig.exe"))
                    .filter(Files::exists)
                    .findFirst().orElseGet(() -> {
                        try {
                            return Files.list(home).filter(p -> p.getFileName().toString().startsWith("zig-"))
                                    .map(p -> p.resolve("zig")).filter(Files::exists).findFirst().orElse(null);
                        } catch (Exception e) { return null; }
                    });
        } catch (Exception e) {
            return null;
        }
    }

    /** Compiles the generated C sources plus the static interpreter into a shared library. */
    public byte[] compile(Path workDir, String generatedC, byte[] interpC, byte[] interpH, String outName) throws Exception {
        Files.createDirectories(workDir);
        Files.write(workDir.resolve("jnic_data.c"), generatedC.getBytes(StandardCharsets.UTF_8));
        Files.write(workDir.resolve("jnic_interp.c"), interpC);
        Files.write(workDir.resolve("jnic_interp.h"), interpH);

        String jdk = System.getProperty("java.home");
        List<String> cmd = new ArrayList<>();
        cmd.add(ccPath);
        if (isZig) cmd.add("cc");
        cmd.add("-shared");
        cmd.add("-O1");
        cmd.add("-std=c11");
        cmd.add("-fvisibility=hidden");
        cmd.add("-I" + jdk + File.separator + "include");
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) cmd.add("-I" + jdk + File.separator + "include" + File.separator + "win32");
        else if (os.contains("mac")) cmd.add("-I" + jdk + File.separator + "include" + File.separator + "darwin");
        else cmd.add("-I" + jdk + File.separator + "include" + File.separator + "linux");
        if (isZig && target != null) { cmd.add("-target"); cmd.add(target); }
        cmd.add("jnic_data.c");
        cmd.add("jnic_interp.c");
        cmd.add("-o");
        cmd.add(outName);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(workDir.toFile());
        pb.redirectErrorStream(true);
        Process proc = pb.start();
        byte[] out = readAll(proc.getInputStream());
        int rc = proc.waitFor();
        if (rc != 0) throw new IllegalStateException("compiler failed (" + rc + "):\n" + new String(out, StandardCharsets.UTF_8));
        return Files.readAllBytes(workDir.resolve(outName));
    }

    /** Resource-relative platform artifact name used inside the output jar. */
    public static String resourceForCurrentPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String arch = System.getProperty("os.arch", "").toLowerCase();
        String a = (arch.contains("aarch64") || arch.contains("arm64")) ? "arm64" : "x64";
        if (os.contains("win")) return "native_" + a + "_windows.bin";
        if (os.contains("mac") || os.contains("darwin")) return "native_" + a + "_macos.bin";
        return "native_" + a + "_linux.bin";
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
