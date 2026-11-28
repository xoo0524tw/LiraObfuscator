package net.allenpixel.obfuscator.nativetool.compile;

import net.allenpixel.obfuscator.nativetool.rewrite.JarRewriter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Unit contract check for NativeOptProfile flags, Zig cache scoping, and mixed Tier 1+2 selection isolation. */
public final class CompilerProfileCheck {
    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        // 1. All 3 compiler profiles keep -std=c11, -fvisibility=hidden, and symbol stripping on every platform
        for (NativeOptProfile p : NativeOptProfile.values()) {
            List<String> win = p.compilerFlags(true, false);
            List<String> lin = p.compilerFlags(false, false);
            List<String> mac = p.compilerFlags(false, true);
            check(win.contains("-std=c11") && win.contains("-fvisibility=hidden") && win.contains("-Wl,-s"),
                    p + " windows flags keep c11/hidden/strip");
            check(!win.contains("-fPIC") && !win.contains("-Wl,-dead_strip") && !win.contains("-Wl,-x"),
                    p + " windows flags omit POSIX/Mach-O flags");
            check(lin.contains("-fPIC") && lin.contains("-Wl,-s"), p + " linux flags keep fPIC/strip");
            check(!lin.contains("-Wl,-dead_strip") && !lin.contains("-Wl,-x"), p + " linux flags omit Mach-O flags");
            check(mac.contains("-fPIC") && mac.contains("-Wl,-x"), p + " macos flags keep fPIC/strip");
            check(!mac.contains("-Wl,--gc-sections") && !mac.contains("-Wl,-s"), p + " macos flags omit ELF flags");
        }
        check(NativeOptProfile.BALANCED.compilerFlags(true, false).contains("-O2"), "balanced uses -O2");
        check(NativeOptProfile.SPEED.compilerFlags(true, false).contains("-O3"), "speed uses -O3");
        check(NativeOptProfile.SIZE.compilerFlags(true, false).contains("-Os"), "size uses -Os");
        check(NativeOptProfile.SIZE.compilerFlags(true, false).contains("-Wl,--gc-sections"), "size gc-sections on win");
        check(NativeOptProfile.SIZE.compilerFlags(false, true).contains("-Wl,-dead_strip"), "size dead_strip on mac");

        // 2. Shared Zig cache dir scopes by compiler path/identity so different compilers never collide
        Path tmp = Files.createTempDirectory("lira-cache-check-");
        try {
            Path fakeCcA = tmp.resolve("zigA.exe");
            Path fakeCcB = tmp.resolve("zigB.exe");
            Files.writeString(fakeCcA, "zig-a");
            Files.writeString(fakeCcB, "zig-b-longer");
            Path sharedBase = tmp.resolve("shared-cache");
            Path work = tmp.resolve("work");
            Toolchain tcA = new Toolchain(fakeCcA.toString(), true, null);
            Toolchain tcB = new Toolchain(fakeCcB.toString(), true, null);
            Path scopedA1 = tcA.resolveZigCacheDir(work, sharedBase);
            Path scopedA2 = tcA.resolveZigCacheDir(work, sharedBase);
            Path scopedB = tcB.resolveZigCacheDir(work, sharedBase);
            check(scopedA1.equals(scopedA2), "same compiler resolves identical scoped cache");
            check(!scopedA1.equals(scopedB), "different compiler binaries resolve distinct scoped caches");
            check(scopedA1.startsWith(sharedBase), "scoped cache stays under explicit base dir");
        } finally {
            try (var s = Files.walk(tmp)) {
                s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) {} });
            }
        }

        // 3. Mixed Tier 1 + Tier 2 selection rejects overlapping method identities with SELECTION_CONFLICT
        JarRewriter rw = new JarRewriter(List.of("a/B#m1#()I"));
        rw.withNativeVmSelected(List.of("a/B#m2#()I"));
        boolean rejectedOverlap = false;
        try {
            rw.withNativeVmSelected(List.of("a/B#m1#()I"));
        } catch (net.allenpixel.obfuscator.nativetool.CapabilityRejected expected) {
            rejectedOverlap = "SELECTION_CONFLICT".equals(expected.code)
                    && expected.getMessage().contains("both --select and --native-vm-select");
        }
        check(rejectedOverlap, "overlapping --select and --native-vm-select rejected with SELECTION_CONFLICT");

        System.out.println("CompilerProfileCheck passed: " + checks + " checks");
    }

    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError("CompilerProfileCheck failed: " + msg);
        checks++;
    }
}
