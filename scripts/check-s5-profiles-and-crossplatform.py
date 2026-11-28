#!/usr/bin/env python3
"""S5 Verification:
1. Mixed Tier 1 Direct Native (--select) + Tier 2 Native Register VM (--native-vm-select) in ONE DLL/JAR.
2. Three-platform cross-compilation (windows-x64 PE32+, linux-x64 ELF64, macos-x64 Mach-O 64) with zero
   plaintext business/magic fingerprints across all three targets.
3. Three compiler profiles (balanced / speed / size) comparison: cold vs warm safe Zig cache build times,
   DLL sizes, Tier 1 Direct Native speed, and Tier 2 Native Register VM speed.
4. Cache invalidation proof: shared --native-cache-dir still produces distinct binaries for different seeds
   and opt profiles.
5. Runtime execution on JDK 17 & Java 8 (reflective PE + -javaagent dynamic silent poisoning).

Stdlib only. Requires JAVA_HOME, LIRA_CC, and --tool-jar.
"""

import argparse
import hashlib
import json
import os
import subprocess
import time
import zipfile
from pathlib import Path
from tool_paths import backend_command

APP_SOURCE = r'''
public class S5MixedApp {
    // Tier 1: high-frequency sensitive compute (Direct Native C11)
    public static long tier1Hot(int n, long seed) {
        long acc = seed ^ 0x9E3779B97F4A7C15L;
        int x = (int) seed ^ 0x12345678;
        for (int i = 0; i < n; i++) {
            int k = (i * 0x45D9F3B) ^ (x >>> 7) ^ (x << 5);
            x = (x + k) ^ 0x5A3C96E1;
            acc = (acc * 6364136223846793005L) + ((long) x ^ 0x27BB2EE687B0B0FDL);
        }
        return acc ^ ((long) x << 32);
    }

    // Tier 2: critical license/gate logic (Native Register VM FNJV)
    public static long tier2Secret(int n, long seed) {
        long acc = seed ^ 0x243F6A8885A308D3L;
        int x = (int) (seed >>> 16) ^ 0x76543210;
        for (int i = 0; i < n; i++) {
            int k = ((i + 3) * 0x1F2E3D4C) ^ (x >>> 5);
            switch (i & 3) {
                case 0: x = (x ^ k) + 17; break;
                case 1: x = (x + k) * 31; break;
                case 2: x = (x - k) ^ 0x13579BDF; break;
                default: x = (x * 13) + (k & 0xFFFF); break;
            }
            acc = (acc ^ ((long) x * 0x9E3779B97F4A7C15L)) + i;
        }
        return acc;
    }

    public static void main(String[] args) throws Exception {
        int t1Iters = Integer.parseInt(args[0]);
        int t2Iters = Integer.parseInt(args[1]);
        int rounds = Integer.parseInt(args[2]);
        long s1 = 0, s2 = 0;
        for (int w = 0; w < 5; w++) {
            s1 ^= tier1Hot(t1Iters, 0x1111111122222222L + w);
            s2 ^= tier2Secret(t2Iters, 0x3333333344444444L + w);
        }
        long[] t1Ns = new long[rounds];
        long[] t2Ns = new long[rounds];
        long c1 = 0, c2 = 0;
        for (int r = 0; r < rounds; r++) {
            long a0 = System.nanoTime();
            c1 ^= tier1Hot(t1Iters, 0x5555555566666666L + r);
            t1Ns[r] = System.nanoTime() - a0;
            long b0 = System.nanoTime();
            c2 ^= tier2Secret(t2Iters, 0x7777777788888888L + r);
            t2Ns[r] = System.nanoTime() - b0;
        }
        java.util.Arrays.sort(t1Ns);
        java.util.Arrays.sort(t2Ns);
        boolean reflective = false;
        try {
            Class<?> nl = Class.forName("net.allenpixel.obfuscator.nativeloader.NativeLoader");
            java.lang.reflect.Field f = nl.getDeclaredField("reflective");
            f.setAccessible(true);
            reflective = f.getBoolean(null);
        } catch (Throwable ignored) {}
        System.out.println("C1=" + c1 + " C2=" + c2 + " T1_NS=" + t1Ns[rounds / 2]
                + " T2_NS=" + t2Ns[rounds / 2] + " REFLECTIVE=" + reflective);
    }
}
'''

AGENT_SOURCE = r'''
import java.lang.instrument.Instrumentation;
public class S5DummyAgent {
    public static void premain(String args, Instrumentation inst) {}
}
'''


def run(cmd, cwd):
    p = subprocess.run(cmd, cwd=str(cwd), stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    return p.returncode, (p.stdout or b"").decode("utf-8", errors="replace")


def sha256(b):
    return hashlib.sha256(b).hexdigest()


def parse_line(text):
    for line in text.splitlines():
        if line.startswith("C1="):
            return dict(kv.split("=", 1) for kv in line.strip().split())
    raise RuntimeError("Missing output line:\n" + text)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tool-jar", required=True, type=Path)
    ap.add_argument("--java8", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--cache-dir", required=True, type=Path)
    args = ap.parse_args()

    java_home = Path(os.environ["JAVA_HOME"])
    java17 = java_home / "bin" / ("java.exe" if os.name == "nt" else "java")
    javac = java_home / "bin" / ("javac.exe" if os.name == "nt" else "javac")
    jar_tool = java_home / "bin" / ("jar.exe" if os.name == "nt" else "jar")
    cc = os.environ["LIRA_CC"]

    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    cache_dir = args.cache_dir.resolve()
    cache_dir.mkdir(parents=True, exist_ok=True)

    classes = out / "classes"
    agent_classes = out / "agent-classes"
    classes.mkdir(exist_ok=True)
    agent_classes.mkdir(exist_ok=True)
    (out / "S5MixedApp.java").write_text(APP_SOURCE, encoding="utf-8")
    (out / "S5DummyAgent.java").write_text(AGENT_SOURCE, encoding="utf-8")
    rc, log = run([str(javac), "--release", "8", "-d", str(classes), str(out / "S5MixedApp.java")], out)
    assert rc == 0, log
    rc, log = run([str(javac), "--release", "8", "-d", str(agent_classes), str(out / "S5DummyAgent.java")], out)
    assert rc == 0, log
    plain_jar = out / "plain.jar"
    rc, log = run([str(jar_tool), "--create", "--file", str(plain_jar), "--main-class", "S5MixedApp",
                   "-C", str(classes), "."], out)
    assert rc == 0, log
    (out / "agent.mf").write_text("Manifest-Version: 1.0\nPremain-Class: S5DummyAgent\n\n", encoding="utf-8")
    agent_jar = out / "agent.jar"
    rc, log = run([str(jar_tool), "cfm", str(agent_jar), str(out / "agent.mf"), "-C", str(agent_classes), "."], out)
    assert rc == 0, log

    sel_t1 = out / "sel-t1.txt"
    sel_t1.write_text("S5MixedApp#tier1Hot#(IJ)J\n", encoding="utf-8")
    sel_t2 = out / "sel-t2.txt"
    sel_t2.write_text("S5MixedApp#tier2Secret#(IJ)J\n", encoding="utf-8")

    # Plain baseline (JDK 17 & Java 8)
    rc, log = run([str(java17), "-Xverify:all", "-cp", str(plain_jar), "S5MixedApp", "200000", "50000", "7"], out)
    assert rc == 0, log
    plain17 = parse_line(log)
    rc, log = run([str(args.java8), "-Xverify:all", "-cp", str(plain_jar), "S5MixedApp", "200000", "50000", "7"], out)
    assert rc == 0, log
    plain8 = parse_line(log)
    assert plain17["C1"] == plain8["C1"] and plain17["C2"] == plain8["C2"]

    # 1. Three-platform cross-compilation on mixed Tier 1 + Tier 2
    xplat_jar = out / "mixed-all-platforms.jar"
    xplat_work = out / "work-xplat"
    t0 = time.perf_counter()
    rc, log = run(backend_command(str(java17), args.tool_jar.resolve()) + [
        "--in", str(plain_jar), "--out", str(xplat_jar), "--work", str(xplat_work),
        "--select", str(sel_t1), "--native-mode", "direct-required",
        "--native-vm-select", str(sel_t2), "--native-seed", "5001",
        "--native-opt-profile", "balanced", "--native-cache-dir", str(cache_dir),
        "--targets", "windows-x64,linux-x64,macos-x64", "--cc", cc
    ], out)
    xplat_sec = round(time.perf_counter() - t0, 2)
    (out / "convert-xplat.log").write_text(log, encoding="utf-8")
    assert rc == 0, "Cross-platform mixed build failed:\n" + log

    xrun = next(xplat_work.glob("run-*"))
    forbidden = [b"S5MixedApp", b"tier1Hot", b"tier2Secret", b"FNJV", b"FNJC", b"FNJS"]
    platform_report = {}
    expected_magics = {
        "windows-x64": ("native.dll", b"MZ"),
        "linux-x64": ("native.so", b"\x7fELF"),
        "macos-x64": ("native.dylib", b"\xcf\xfa\xed\xfe"),
    }
    for target, (fname, magic) in expected_magics.items():
        data = (xrun / target / fname).read_bytes()
        assert data[:len(magic)] == magic, f"{target} magic mismatch: {data[:4]!r}"
        hits = [s.decode() for s in forbidden if s in data]
        assert not hits, f"{target} leaked plaintext strings: {hits}"
        platform_report[target] = {
            "file": fname,
            "bytes": len(data),
            "sha256": sha256(data),
            "magicOk": True,
            "forbiddenStrings": hits,
        }

    # Verify capability report records BOTH direct-native and native-vm in the single artifact
    cap = json.loads((xrun / "capability-report.json").read_text(encoding="utf-8"))
    assert cap["nativeDirectMethodCount"] == 1 and cap["nativeVmMethodCount"] == 1
    assert cap["nativeLegacyMethodCount"] == 0 and cap["nativeOptProfile"] == "balanced"

    # Run mixed JAR on Windows JDK 17 & Java 8 + -javaagent silent poisoning check
    rc, log = run([str(java17), "-Xverify:all", "-cp", str(xplat_jar), "S5MixedApp", "200000", "50000", "7"], out)
    assert rc == 0, log
    mix17 = parse_line(log)
    rc, log = run([str(args.java8), "-Xverify:all", "-cp", str(xplat_jar), "S5MixedApp", "200000", "50000", "7"], out)
    assert rc == 0, log
    mix8 = parse_line(log)
    assert mix17["C1"] == plain17["C1"] and mix17["C2"] == plain17["C2"]
    assert mix8["C1"] == plain8["C1"] and mix8["C2"] == plain8["C2"]
    assert mix17["REFLECTIVE"] == "true" and mix8["REFLECTIVE"] == "true"

    rc, log = run([str(java17), "-Xverify:all", f"-javaagent:{agent_jar}",
                   "-cp", str(xplat_jar), "S5MixedApp", "1000", "1000", "3"], out)
    assert rc == 0, log
    mix_ag = parse_line(log)
    rc, log = run([str(java17), "-Xverify:all", "-cp", str(plain_jar), "S5MixedApp", "1000", "1000", "3"], out)
    plain_1k = parse_line(log)
    assert mix_ag["C2"] != plain_1k["C2"], "Tier 2 Native VM in mixed DLL must silently poison under -javaagent"

    # 2. Three compiler opt-profiles comparison (all 3 platforms for size/speed/balanced) + seed cache invalidation
    profiles_out = {}
    dll_hashes = {}
    for prof in ("balanced", "speed", "size"):
        p_jar = out / f"mixed-{prof}.jar"
        p_work = out / f"work-{prof}"
        t0 = time.perf_counter()
        rc, log = run(backend_command(str(java17), args.tool_jar.resolve()) + [
            "--in", str(plain_jar), "--out", str(p_jar), "--work", str(p_work),
            "--select", str(sel_t1), "--native-mode", "direct-required",
            "--native-vm-select", str(sel_t2), "--native-seed", "5001",
            "--native-opt-profile", prof, "--native-cache-dir", str(cache_dir),
            "--targets", "windows-x64,linux-x64,macos-x64", "--cc", cc
        ], out)
        build_sec = round(time.perf_counter() - t0, 2)
        assert rc == 0, f"profile {prof} build failed:\n{log}"
        prun_root = next(p_work.glob("run-*"))
        prof_targets = {}
        for tgt, (fname, magic) in expected_magics.items():
            tdata = (prun_root / tgt / fname).read_bytes()
            assert tdata[:len(magic)] == magic, f"profile {prof} {tgt} magic mismatch"
            hits = [s.decode() for s in forbidden if s in tdata]
            assert not hits, f"profile {prof} {tgt} leaked strings: {hits}"
            prof_targets[tgt] = {"bytes": len(tdata), "sha256": sha256(tdata)}
        dll = (prun_root / "windows-x64" / "native.dll").read_bytes()
        rc, log = run([str(java17), "-Xverify:all", "-cp", str(p_jar), "S5MixedApp", "200000", "50000", "7"], out)
        assert rc == 0, log
        r17 = parse_line(log)
        assert r17["C1"] == plain17["C1"] and r17["C2"] == plain17["C2"]
        dll_hashes[prof] = sha256(dll)
        profiles_out[prof] = {
            "warmBuildSeconds": build_sec,
            "dllBytes": len(dll),
            "dllSha256": dll_hashes[prof],
            "targets": prof_targets,
            "tier1DirectMs": round(int(r17["T1_NS"]) / 1e6, 3),
            "tier2NativeVmMs": round(int(r17["T2_NS"]) / 1e6, 3),
        }

    # Cache invalidation: different seed on same shared cache must produce distinct DLL hash
    seed2_jar = out / "mixed-balanced-seed2.jar"
    seed2_work = out / "work-seed2"
    rc, log = run(backend_command(str(java17), args.tool_jar.resolve()) + [
        "--in", str(plain_jar), "--out", str(seed2_jar), "--work", str(seed2_work),
        "--select", str(sel_t1), "--native-mode", "direct-required",
        "--native-vm-select", str(sel_t2), "--native-seed", "99999",
        "--native-opt-profile", "balanced", "--native-cache-dir", str(cache_dir),
        "--targets", "windows-x64", "--cc", cc
    ], out)
    assert rc == 0, log
    seed2_dll = (next(seed2_work.glob("run-*/windows-x64")) / "native.dll").read_bytes()
    assert sha256(seed2_dll) != dll_hashes["balanced"], "Shared cache must never reuse DLL across seeds"
    assert len(set(dll_hashes.values())) == 3, "Each opt profile must produce a distinct DLL"

    summary = {
        "mixedTier1And2": {
            "directMethodCount": cap["nativeDirectMethodCount"],
            "nativeVmMethodCount": cap["nativeVmMethodCount"],
            "crossPlatformBuildSeconds": xplat_sec,
            "jdk17PlainT1Ms": round(int(plain17["T1_NS"]) / 1e6, 3),
            "jdk17PlainT2Ms": round(int(plain17["T2_NS"]) / 1e6, 3),
            "jdk17MixedReflective": mix17["REFLECTIVE"] == "true",
            "jdk8MixedReflective": mix8["REFLECTIVE"] == "true",
            "tier2AgentSilentPoison": mix_ag["C2"] != plain_1k["C2"],
        },
        "crossPlatformTargets": platform_report,
        "optProfiles": profiles_out,
        "cacheInvalidation": {
            "distinctProfileDlls": len(set(dll_hashes.values())) == 3,
            "distinctSeedDllOnSharedCache": sha256(seed2_dll) != dll_hashes["balanced"],
        },
    }
    (out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
