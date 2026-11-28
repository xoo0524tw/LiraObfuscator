#!/usr/bin/env python3
"""S3 Verification: OpenJNIC-style static anti-deobfuscation checks, Windows reflective PE
loading proof (with fallback parity), and plain vs legacy-native vs direct-native compute benchmark.

Stdlib only. Requires JAVA_HOME, LIRA_CC, and --tool-jar.
"""

import argparse
import hashlib
import json
import os
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path
from tool_paths import backend_command

BENCH_SOURCE = r'''
public class S3ComputeBench {
    public static long hotCompute(int n, long seed) {
        long acc = seed ^ 0x9E3779B97F4A7C15L;
        int x = (int) seed ^ 0x12345678;
        for (int i = 0; i < n; i++) {
            int k = (i * 0x45D9F3B) ^ (x >>> 7) ^ (x << 5);
            switch (i & 3) {
                case 0: x = (x + k) ^ 0x5A3C96E1; break;
                case 1: x = (x - (k >>> 3)) + 0x1F2E3D4C; break;
                case 2: x = (x * 31) ^ (k << 2); break;
                default: x = (x ^ k) + (i & 0xFF); break;
            }
            acc = (acc * 6364136223846793005L) + ((long) x ^ 0x27BB2EE687B0B0FDL);
        }
        return acc ^ ((long) x << 32);
    }

    public static void main(String[] args) throws Exception {
        int iters = Integer.parseInt(args[0]);
        int rounds = Integer.parseInt(args[1]);
        // Warmup
        long sink = 0;
        for (int w = 0; w < 5; w++) sink ^= hotCompute(iters, 0x13579BDF2468ACE0L + w);
        long[] timesNs = new long[rounds];
        long check = 0;
        for (int r = 0; r < rounds; r++) {
            long t0 = System.nanoTime();
            check ^= hotCompute(iters, 0x2468ACE013579BDFL + r);
            timesNs[r] = System.nanoTime() - t0;
        }
        java.util.Arrays.sort(timesNs);
        long medianNs = timesNs[rounds / 2];
        boolean reflective = false;
        try {
            Class<?> nl = Class.forName("net.allenpixel.obfuscator.nativeloader.NativeLoader");
            java.lang.reflect.Field f = nl.getDeclaredField("reflective");
            f.setAccessible(true);
            reflective = f.getBoolean(null);
        } catch (Throwable ignored) {}
        System.out.println("CHECK=" + check + " SINK=" + sink + " MEDIAN_NS=" + medianNs + " REFLECTIVE=" + reflective);
    }
}
'''


def run(cmd, cwd):
    p = subprocess.run(cmd, cwd=str(cwd), stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    return p.returncode, (p.stdout or b"").decode("utf-8", errors="replace")


def parse_pe_exports(pe_bytes):
    if len(pe_bytes) < 64 or pe_bytes[:2] != b"MZ":
        return []
    e_lfanew = struct.unpack_from("<I", pe_bytes, 60)[0]
    if pe_bytes[e_lfanew:e_lfanew + 4] != b"PE\0\0":
        return []
    num_sec = struct.unpack_from("<H", pe_bytes, e_lfanew + 6)[0]
    opt_size = struct.unpack_from("<H", pe_bytes, e_lfanew + 20)[0]
    opt_off = e_lfanew + 24
    # PE32+ DataDirectory starts at opt_off + 112
    exp_rva, exp_size = struct.unpack_from("<II", pe_bytes, opt_off + 112)
    if exp_rva == 0 or exp_size == 0:
        return []
    sec_off = opt_off + opt_size
    sections = []
    for i in range(num_sec):
        s = sec_off + i * 40
        vsize, va, rsize, rptr = struct.unpack_from("<IIII", pe_bytes, s + 8)
        sections.append((va, max(vsize, rsize), rptr))

    def rva_to_off(rva):
        for va, sz, rptr in sections:
            if va <= rva < va + sz:
                return rptr + (rva - va)
        return None

    eo = rva_to_off(exp_rva)
    if eo is None:
        return []
    num_names = struct.unpack_from("<I", pe_bytes, eo + 24)[0]
    names_rva = struct.unpack_from("<I", pe_bytes, eo + 32)[0]
    names_off = rva_to_off(names_rva)
    out = []
    for i in range(num_names):
        nrva = struct.unpack_from("<I", pe_bytes, names_off + i * 4)[0]
        noff = rva_to_off(nrva)
        end = pe_bytes.index(b"\0", noff)
        out.append(pe_bytes[noff:end].decode("ascii", errors="replace"))
    return out


def parse_bench_line(text):
    for line in text.splitlines():
        if line.startswith("CHECK="):
            parts = dict(kv.split("=", 1) for kv in line.strip().split())
            return {
                "check": parts["CHECK"],
                "sink": parts["SINK"],
                "medianNs": int(parts["MEDIAN_NS"]),
                "reflective": parts["REFLECTIVE"] == "true",
            }
    raise RuntimeError("Missing benchmark output line:\n" + text)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tool-jar", required=True, type=Path)
    ap.add_argument("--java8", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--iters", type=int, default=200000)
    ap.add_argument("--rounds", type=int, default=7)
    args = ap.parse_args()

    java_home = Path(os.environ["JAVA_HOME"])
    java17 = java_home / "bin" / ("java.exe" if os.name == "nt" else "java")
    javac = java_home / "bin" / ("javac.exe" if os.name == "nt" else "javac")
    jar_tool = java_home / "bin" / ("jar.exe" if os.name == "nt" else "jar")
    cc = os.environ["LIRA_CC"]

    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    src = out / "S3ComputeBench.java"
    classes = out / "classes"
    classes.mkdir(exist_ok=True)
    src.write_text(BENCH_SOURCE, encoding="utf-8")

    rc, log = run([str(javac), "--release", "8", "-d", str(classes), str(src)], out)
    assert rc == 0, "javac failed: " + log
    plain_jar = out / "plain.jar"
    rc, log = run([str(jar_tool), "--create", "--file", str(plain_jar), "--main-class", "S3ComputeBench",
                   "-C", str(classes), "."], out)
    assert rc == 0, "jar failed: " + log

    sel = out / "select.txt"
    sel.write_text("S3ComputeBench#hotCompute#(IJ)J\n", encoding="utf-8")

    legacy_jar = out / "legacy-native.jar"
    direct_jar = out / "direct-native.jar"
    legacy_work = out / "legacy-work"
    direct_work = out / "direct-work"

    for mode, dst, work in (("legacy", legacy_jar, legacy_work), ("direct-required", direct_jar, direct_work)):
        cmd = backend_command(str(java17), args.tool_jar.resolve()) + [
            "--in", str(plain_jar), "--out", str(dst), "--work", str(work),
            "--select", str(sel), "--targets", "windows-x64", "--cc", cc,
            "--native-mode", mode, "--native-seed", "20261126",
        ]
        rc, log = run(cmd, out)
        (out / f"convert-{mode}.log").write_text(log, encoding="utf-8")
        assert rc == 0, f"convert {mode} failed:\n{log}"

    # 1. Static anti-deobfuscation checks on direct-native artifact
    direct_run_dir = next(direct_work.glob("run-*/windows-x64"))
    direct_dll = (direct_run_dir / "native.dll").read_bytes()
    reflect_dll = (direct_run_dir / "reflect.dll").read_bytes()
    direct_c = (direct_run_dir / "jnic_data.c").read_text(encoding="utf-8")

    exports = parse_pe_exports(direct_dll)
    forbidden_strings = [b"S3ComputeBench", b"hotCompute", b"fnj_strs", b"fnj_reg_names", b"fnj_exec"]
    found_forbidden = [s.decode() for s in forbidden_strings if s in direct_dll]

    with zipfile.ZipFile(direct_jar) as zf:
        names = set(zf.namelist())
        has_seed_bin = "META-INF/lira/seed.bin" in names
        core_bin = zf.read("net/allenpixel/obfuscator/nativeloader/native_x64_windows.bin")
        boot_bin = zf.read("net/allenpixel/obfuscator/nativeloader/native_x64_windows_boot.bin")

    static_checks = {
        "noSeedBin": not has_seed_bin,
        "coreBinMagic": core_bin[:4].decode("ascii", errors="replace"),
        "bootBinMagic": boot_bin[:4].decode("ascii", errors="replace"),
        "directDllBytes": len(direct_dll),
        "reflectDllBytes": len(reflect_dll),
        "directDllExports": exports,
        "onlyMinimalExports": set(exports) == {
            "JNI_OnLoad", "JNI_OnUnload",
            "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_registerNatives1",
            "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_envelope0",
        },
        "forbiddenPlaintextFound": found_forbidden,
        "zeroLegacyBytecodeInDirectBlob": "fnj_blob_len = 4;" in direct_c,
        "usesLightweightMba": "fnj_aot_mba_zero()" in direct_c,
        "usesIndirectRegisterNatives": "fnj_register_natives(" in direct_c and "(*env)->RegisterNatives(" not in direct_c,
        "reflectStubHasNoBusinessStrings": b"S3ComputeBench" not in reflect_dll and b"hotCompute" not in reflect_dll,
    }
    assert static_checks["noSeedBin"]
    assert static_checks["coreBinMagic"] == "FNJ2"
    assert static_checks["bootBinMagic"] == "FNJ2"
    assert static_checks["onlyMinimalExports"], f"Unexpected exports: {exports}"
    assert not static_checks["forbiddenPlaintextFound"], f"Plaintext leaked: {found_forbidden}"
    assert static_checks["zeroLegacyBytecodeInDirectBlob"]
    assert static_checks["usesLightweightMba"]
    assert static_checks["usesIndirectRegisterNatives"]
    assert static_checks["reflectStubHasNoBusinessStrings"]

    # 2. Tamper test: 1-bit flip in direct-native core blob must fail AEAD auth on Java 8
    tampered_jar = out / "tampered.jar"
    with zipfile.ZipFile(direct_jar, "r") as zin, zipfile.ZipFile(tampered_jar, "w") as zout:
        for item in zin.infolist():
            data = zin.read(item.filename)
            if item.filename.endswith("native_x64_windows.bin"):
                ba = bytearray(data)
                ba[60] ^= 0x01
                data = bytes(ba)
            zout.writestr(item, data)
    rc_tamper, tamper_log = run([str(args.java8), "-Xverify:all", "-jar", str(tampered_jar), "10", "1"], out)
    assert rc_tamper != 0 and "blob authentication failed" in tamper_log, f"Tamper not rejected:\n{tamper_log}"

    # 3. Benchmark & reflective vs fallback parity on JDK 17 and Java 8
    bench = {}
    for label, jvm, jar, extra in (
        ("plain-jdk17", java17, plain_jar, []),
        ("legacy-native-jdk17", java17, legacy_jar, []),
        ("direct-native-reflective-jdk17", java17, direct_jar, []),
        ("direct-native-fallback-jdk17", java17, direct_jar, ["-Dlira.native.noReflect=true"]),
        ("plain-java8", args.java8, plain_jar, []),
        ("direct-native-reflective-java8", args.java8, direct_jar, []),
    ):
        rc, log = run([str(jvm), "-Xverify:all"] + extra + ["-jar", str(jar), str(args.iters), str(args.rounds)], out)
        assert rc == 0, f"{label} failed:\n{log}"
        bench[label] = parse_bench_line(log)

    expected_check = bench["plain-jdk17"]["check"]
    for label, row in bench.items():
        assert row["check"] == expected_check, f"{label} checksum mismatch: {row['check']} vs {expected_check}"
    assert bench["direct-native-reflective-jdk17"]["reflective"] is True, "Reflective PE load did not activate on JDK 17"
    assert bench["direct-native-reflective-java8"]["reflective"] is True, "Reflective PE load did not activate on Java 8"
    assert bench["direct-native-fallback-jdk17"]["reflective"] is False, "noReflect fallback did not disable reflective mode"

    plain_ns = bench["plain-jdk17"]["medianNs"]
    legacy_ns = bench["legacy-native-jdk17"]["medianNs"]
    direct_ns = bench["direct-native-reflective-jdk17"]["medianNs"]
    summary = {
        "toolJar": str(args.tool_jar.resolve()),
        "toolSha256": hashlib.sha256(args.tool_jar.read_bytes()).hexdigest(),
        "iters": args.iters,
        "rounds": args.rounds,
        "staticChecks": static_checks,
        "tamperRejectedJava8": True,
        "benchmarks": bench,
        "ratiosJdk17": {
            "legacyOverPlain": round(legacy_ns / max(plain_ns, 1), 2),
            "directOverPlain": round(direct_ns / max(plain_ns, 1), 2),
            "legacyOverDirectSpeedup": round(legacy_ns / max(direct_ns, 1), 2),
        },
    }
    (out / "s3-security-perf-report.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
