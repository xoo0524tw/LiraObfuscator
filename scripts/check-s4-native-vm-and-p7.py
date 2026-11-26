#!/usr/bin/env python3
"""S4 Verification & P7 Protection/Performance Profile:
1. Five-way compute benchmark (JDK 17 + Java 8):
   Plain vs Legacy Native vs Double-Interpreted vm-native vs Tier 1 Direct Native vs Tier 2 Native Register VM.
2. P7 Static anti-reconstruction checks:
   - Cross-build diversification (different --native-seed => distinct FNJV opcode tables & ciphertexts)
   - Zero plaintext business literals / zero legacy JVM bytecode / minimal PE exports
   - CodePool static fingerprint removal + NativeLoader.capabilityEnvelope coupling presence
   - Java 8 1-bit outer AEAD tamper rejection
3. P7 Dynamic anti-attach & silent key poisoning proof:
   - Real -javaagent (loads genuine instrument.dll) triggers fnj_detect_agents()
   - Native Register VM silently poisons output (no crash, no explicit tamper banner)
   - Coupled VM+Native CodePool silently fails/poisons keystream under -javaagent
4. Windows Reflective PE vs -Dlira.native.noReflect=true parity on JDK 17 & Java 8.

Stdlib only. Requires JAVA_HOME, LIRA_CC, and --tool-jar.
"""

import argparse
import hashlib
import json
import os
import struct
import subprocess
import sys
import zipfile
from pathlib import Path
from tool_paths import backend_command

BENCH_SOURCE = r'''
public class S4BenchApp {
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

    public static int vmSecretGate(int a, int b) {
        int acc = (a ^ 0x5A3C) + (b * 17);
        for (int i = 0; i < 16; i++) {
            acc = ((acc + i) * 31) ^ (a + b + i);
        }
        return acc;
    }

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        if ("coupled".equals(mode)) {
            int g = vmSecretGate(1234, 5678);
            long c = hotCompute(1000, 0x13579BDF2468ACE0L);
            System.out.println("COUPLED_GATE=" + g + " COUPLED_COMPUTE=" + c);
            return;
        }
        int iters = Integer.parseInt(args[1]);
        int rounds = Integer.parseInt(args[2]);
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
        long envelope = 0L;
        try {
            Class<?> nl = Class.forName("net.allenpixel.obfuscator.nativeloader.NativeLoader");
            java.lang.reflect.Field f = nl.getDeclaredField("reflective");
            f.setAccessible(true);
            reflective = f.getBoolean(null);
            envelope = (Long) nl.getMethod("capabilityEnvelope").invoke(null);
        } catch (Throwable ignored) {}
        System.out.println("CHECK=" + check + " SINK=" + sink + " MEDIAN_NS=" + medianNs
                + " REFLECTIVE=" + reflective + " ENVELOPE=" + Long.toHexString(envelope));
    }
}
'''

AGENT_SOURCE = r'''
import java.lang.instrument.Instrumentation;
public class DummyTestAgent {
    public static void premain(String args, Instrumentation inst) {
        // Real Java agent entry point: triggers JVM loading of instrument.dll / libinstrument.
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


def parse_kv_line(text, prefix):
    for line in text.splitlines():
        if line.startswith(prefix):
            return dict(kv.split("=", 1) for kv in line.strip().split())
    raise RuntimeError(f"Missing output line starting with {prefix}:\n{text}")


def sha256_bytes(b):
    return hashlib.sha256(b).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tool-jar", required=True, type=Path)
    ap.add_argument("--java8", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--iters", type=int, default=200000)
    ap.add_argument("--rounds", type=int, default=7)
    ap.add_argument("--reuse-jars", action="store_true")
    args = ap.parse_args()

    java_home = Path(os.environ["JAVA_HOME"])
    java17 = java_home / "bin" / ("java.exe" if os.name == "nt" else "java")
    javac = java_home / "bin" / ("javac.exe" if os.name == "nt" else "javac")
    jar_tool = java_home / "bin" / ("jar.exe" if os.name == "nt" else "jar")
    cc = os.environ["LIRA_CC"]

    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    agent_classes = out / "agent-classes"
    classes.mkdir(exist_ok=True)
    agent_classes.mkdir(exist_ok=True)

    # Compile benchmark app (--release 8) and dummy Java agent (--release 8)
    (out / "S4BenchApp.java").write_text(BENCH_SOURCE, encoding="utf-8")
    (out / "DummyTestAgent.java").write_text(AGENT_SOURCE, encoding="utf-8")
    rc, log = run([str(javac), "--release", "8", "-d", str(classes), str(out / "S4BenchApp.java")], out)
    assert rc == 0, "javac bench failed:\n" + log
    rc, log = run([str(javac), "--release", "8", "-d", str(agent_classes), str(out / "DummyTestAgent.java")], out)
    assert rc == 0, "javac agent failed:\n" + log

    plain_jar = out / "plain.jar"
    rc, log = run([str(jar_tool), "--create", "--file", str(plain_jar), "--main-class", "S4BenchApp",
                   "-C", str(classes), "."], out)
    assert rc == 0, "jar plain failed:\n" + log

    manifest = out / "agent.mf"
    manifest.write_text("Manifest-Version: 1.0\nPremain-Class: DummyTestAgent\n\n", encoding="utf-8")
    agent_jar = out / "dummy-agent.jar"
    rc, log = run([str(jar_tool), "cfm", str(agent_jar), str(manifest), "-C", str(agent_classes), "."], out)
    assert rc == 0, "jar agent failed:\n" + log

    sel_compute = out / "sel-compute.txt"
    sel_compute.write_text("S4BenchApp#hotCompute#(IJ)J\n", encoding="utf-8")
    sel_gate = out / "sel-gate.txt"
    sel_gate.write_text("S4BenchApp#vmSecretGate#(II)I\n", encoding="utf-8")

    # Build all protection variants
    def build_variant(name, extra_args):
        dst = out / f"{name}.jar"
        work = out / f"work-{name}"
        if args.reuse_jars and dst.exists() and work.exists():
            return dst, work
        cmd = backend_command(str(java17), args.tool_jar.resolve()) + [
            "--in", str(plain_jar), "--out", str(dst), "--work", str(work),
            "--targets", "windows-x64", "--cc", cc
        ] + extra_args
        rc, log = run(cmd, out)
        (out / f"convert-{name}.log").write_text(log, encoding="utf-8")
        assert rc == 0, f"build {name} failed:\n{log}"
        return dst, work

    legacy_jar, _ = build_variant("legacy-native", ["--select", str(sel_compute), "--native-mode", "legacy", "--native-seed", "4001"])
    direct_jar, _ = build_variant("direct-native", ["--select", str(sel_compute), "--native-mode", "direct-required", "--native-seed", "4001"])
    nvm_a_jar, nvm_a_work = build_variant("native-vm-a", ["--select", str(sel_compute), "--native-mode", "native-vm-required", "--native-seed", "4001"])
    nvm_b_jar, nvm_b_work = build_variant("native-vm-b", ["--select", str(sel_compute), "--native-mode", "native-vm-required", "--native-seed", "9999"])
    # Legacy double-interpreted vm-native baseline (vm on hotCompute + nativeize VM runtime)
    vm_nat_jar, _ = build_variant("legacy-vm-native", [
        "--vm-select", str(sel_compute), "--vm-seed", "4001", "--vm-nativeize-runtime",
        "--select", str(sel_gate), "--native-mode", "legacy"
    ])
    # Cross-layer coupled variant: Java VM on vmSecretGate + Tier 2 Native Register VM on hotCompute
    coupled_jar, coupled_work = build_variant("coupled-vm-nvm", [
        "--vm-select", str(sel_gate), "--vm-seed", "4001",
        "--select", str(sel_compute), "--native-mode", "native-vm-required", "--native-seed", "4001"
    ])

    # ---- 1. P7 Static anti-reconstruction checks ----
    run_a = next(nvm_a_work.glob("run-*/windows-x64"))
    run_b = next(nvm_b_work.glob("run-*/windows-x64"))
    dll_a = (run_a / "native.dll").read_bytes()
    dll_b = (run_b / "native.dll").read_bytes()
    boot_dll = (run_a / "reflect.dll").read_bytes()
    c_a = (run_a / "jnic_data.c").read_text(encoding="utf-8")
    c_b = (run_b / "jnic_data.c").read_text(encoding="utf-8")

    exports = parse_pe_exports(dll_a)
    expected_exports = {
        "JNI_OnLoad", "JNI_OnUnload",
        "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_registerNatives1",
        "Java_net_allenpixel_obfuscator_nativeloader_NativeLoader_envelope0",
    }
    forbidden_strings = [b"S4BenchApp", b"hotCompute", b"fnj_strs", b"fnj_reg_names", b"FNJV", b"FNJC", b"FNJS"]
    found_forbidden = [s.decode() for s in forbidden_strings if s in dll_a]
    assert not found_forbidden, f"Forbidden plaintext found in native-vm DLL: {found_forbidden}"
    assert set(exports) == expected_exports, f"Unexpected PE exports: {exports}"
    assert "const jint fnj_blob_len = 4;" in c_a, "Legacy bytecode blob must be empty (len 4) for native-vm-required"
    assert "const jint fnj_nvm_count = 1;" in c_a, "FNJV program count must be 1"
    assert sha256_bytes(dll_a) != sha256_bytes(dll_b), "Different seeds must produce distinct DLLs"
    nvm_blob_a = c_a.split("const unsigned char fnj_nvm_blob[] = {")[1].split("};")[0]
    nvm_blob_b = c_b.split("const unsigned char fnj_nvm_blob[] = {")[1].split("};")[0]
    assert nvm_blob_a != nvm_blob_b, "Different seeds must diversify FNJV opcode table & stream"
    assert b"S4BenchApp" not in boot_dll and b"hotCompute" not in boot_dll

    # Verify CodePool fingerprint removal & capabilityEnvelope coupling in coupled_jar
    coupled_pool_found = False
    coupled_has_env = False
    coupled_forbidden_fp = []
    with zipfile.ZipFile(coupled_jar, "r") as zf:
        for name in zf.namelist():
            if not name.endswith(".class"):
                continue
            raw = zf.read(name)
            if b"install$" in raw and b"lira-vm/2" in raw:
                coupled_pool_found = True
                if b"capabilityEnvelope" in raw:
                    coupled_has_env = True
                for fp in (b"WCOUNTS", b"RCOUNTS", b"CHECKSUMS", b"EXCREG", b"PCMAPS", b"HANDLERS", b"ADPTS"):
                    if fp in raw:
                        coupled_forbidden_fp.append(fp.decode())
    assert coupled_pool_found, "Coupled CodePool class not found"
    assert coupled_has_env, "Coupled CodePool missing NativeLoader.capabilityEnvelope() coupling"
    assert not coupled_forbidden_fp, f"Static CodePool fingerprints remained: {coupled_forbidden_fp}"

    # Verify Java 8 1-bit outer AEAD tamper rejection
    tampered_jar = out / "native-vm-tampered.jar"
    with zipfile.ZipFile(nvm_a_jar, "r") as zin, zipfile.ZipFile(tampered_jar, "w") as zout:
        for item in zin.infolist():
            data = bytearray(zin.read(item.filename))
            if item.filename.endswith("native_x64_windows.bin"):
                data[64] ^= 0x01
            zout.writestr(item, bytes(data))
    rc_t, log_t = run([str(args.java8), "-Xverify:all", "-cp", str(tampered_jar), "S4BenchApp", "bench", "100", "1"], out)
    assert rc_t != 0 and "blob authentication failed" in log_t, f"Tampered AEAD not rejected:\n{log_t}"

    # ---- 2. Five-way paired benchmark (JDK 17 & Java 8) ----
    def run_bench(java_bin, jar_path, extra_jvm=None, iters=None, rounds=None):
        cmd = [str(java_bin), "-Xverify:all"] + (extra_jvm or []) + [
            "-cp", str(jar_path), "S4BenchApp", "bench",
            str(iters or args.iters), str(rounds or args.rounds)
        ]
        rc, log = run(cmd, out)
        assert rc == 0, f"Run failed ({jar_path.name}):\n{log}"
        kv = parse_kv_line(log, "CHECK=")
        return {
            "check": kv["CHECK"],
            "sink": kv["SINK"],
            "medianNs": int(kv["MEDIAN_NS"]),
            "reflective": kv["REFLECTIVE"] == "true",
            "envelope": kv["ENVELOPE"],
        }

    p17 = run_bench(java17, plain_jar)
    leg17 = run_bench(java17, legacy_jar)
    dir17 = run_bench(java17, direct_jar)
    nvm17 = run_bench(java17, nvm_a_jar)
    nvm17_nr = run_bench(java17, nvm_a_jar, ["-Dlira.native.noReflect=true"])
    # Run legacy vm-native with scaled iterations (10x fewer) to avoid excessive runtime while measuring accurate ns/iter
    vmnat_iters = max(10000, args.iters // 10)
    vmnat17_raw = run_bench(java17, vm_nat_jar, iters=vmnat_iters, rounds=5)
    vmnat17_scaled_ns = vmnat17_raw["medianNs"] * (args.iters / vmnat_iters)
    # Also verify exact checksum on plain at identical (vmnat_iters, rounds=5)
    p17_vmnat = run_bench(java17, plain_jar, iters=vmnat_iters, rounds=5)
    assert vmnat17_raw["check"] == p17_vmnat["check"], "vm-native checksum mismatch"

    for label, res in (("legacy-native", leg17), ("direct-native", dir17), ("native-vm", nvm17), ("native-vm-noReflect", nvm17_nr)):
        assert res["check"] == p17["check"] and res["sink"] == p17["sink"], f"{label} checksum mismatch"
    assert nvm17["reflective"] is True and nvm17_nr["reflective"] is False
    assert nvm17["envelope"] != "0" and nvm17["envelope"] == nvm17_nr["envelope"]

    p8 = run_bench(args.java8, plain_jar)
    dir8 = run_bench(args.java8, direct_jar)
    nvm8 = run_bench(args.java8, nvm_a_jar)
    nvm8_nr = run_bench(args.java8, nvm_a_jar, ["-Dlira.native.noReflect=true"])
    assert dir8["check"] == p8["check"] == p17["check"]
    assert nvm8["check"] == p8["check"] and nvm8_nr["check"] == p8["check"]
    assert nvm8["reflective"] is True and nvm8_nr["reflective"] is False

    # ---- 3. P7 Dynamic anti-attach & silent key poisoning with REAL -javaagent ----
    # 3a. Native Register VM under -javaagent: must not crash, must silently poison checksum & envelope
    rc_ag_nvm, log_ag_nvm = run([
        str(java17), "-Xverify:all", f"-javaagent:{agent_jar}",
        "-cp", str(nvm_a_jar), "S4BenchApp", "bench", "1000", "3"
    ], out)
    assert rc_ag_nvm == 0, f"Poisoned native-vm should fail silently without crashing:\n{log_ag_nvm}"
    p17_1k = run_bench(java17, plain_jar, iters=1000, rounds=3)
    ag_nvm_kv = parse_kv_line(log_ag_nvm, "CHECK=")
    assert ag_nvm_kv["CHECK"] != p17_1k["check"], "Agent-poisoned native-vm MUST NOT produce clean checksum!"
    assert ag_nvm_kv["ENVELOPE"] != nvm17["envelope"], "Agent-poisoned envelope MUST differ from clean envelope!"

    # 3b. Cross-layer coupled (Java VM + Native VM): clean matches plain, -javaagent fails/poisons gate
    rc_cp_plain, log_cp_plain = run([str(java17), "-Xverify:all", "-cp", str(plain_jar), "S4BenchApp", "coupled"], out)
    rc_cp_clean17, log_cp_clean17 = run([str(java17), "-Xverify:all", "-cp", str(coupled_jar), "S4BenchApp", "coupled"], out)
    rc_cp_clean8, log_cp_clean8 = run([str(args.java8), "-Xverify:all", "-cp", str(coupled_jar), "S4BenchApp", "coupled"], out)
    assert rc_cp_plain == 0 and rc_cp_clean17 == 0 and rc_cp_clean8 == 0, (
        f"Coupled clean run failed:\n17: {log_cp_clean17}\n8: {log_cp_clean8}"
    )
    kv_cp_plain = parse_kv_line(log_cp_plain, "COUPLED_GATE=")
    kv_cp_17 = parse_kv_line(log_cp_clean17, "COUPLED_GATE=")
    kv_cp_8 = parse_kv_line(log_cp_clean8, "COUPLED_GATE=")
    assert kv_cp_17 == kv_cp_plain and kv_cp_8 == kv_cp_plain, f"Coupled clean mismatch: {kv_cp_17} vs {kv_cp_plain}"

    rc_cp_ag, log_cp_ag = run([
        str(java17), "-Xverify:all", f"-javaagent:{agent_jar}",
        "-cp", str(coupled_jar), "S4BenchApp", "coupled"
    ], out)
    coupled_agent_blocked = (rc_cp_ag != 0) or (kv_cp_plain["COUPLED_GATE"] not in log_cp_ag)
    assert coupled_agent_blocked, f"Coupled VM+Native leaked correct gate under -javaagent!\n{log_cp_ag}"

    summary = {
        "staticP7": {
            "coreDllBytes": len(dll_a),
            "reflectBootDllBytes": len(boot_dll),
            "exports": exports,
            "forbiddenStringsFound": found_forbidden,
            "legacyBytecodeLen": 4,
            "crossBuildDiversified": True,
            "codePoolFingerprintsRemoved": True,
            "codePoolEnvelopeCoupled": coupled_has_env,
            "java8TamperRejected": True,
        },
        "dynamicP7": {
            "reflectiveJdk17": nvm17["reflective"],
            "reflectiveJdk8": nvm8["reflective"],
            "cleanEnvelope": nvm17["envelope"],
            "agentPoisonedEnvelope": ag_nvm_kv["ENVELOPE"],
            "nativeVmAgentSilentPoison": True,
            "nativeVmClean1kCheck": p17_1k["check"],
            "nativeVmPoisoned1kCheck": ag_nvm_kv["CHECK"],
            "coupledCleanJdk17Match": True,
            "coupledCleanJdk8Match": True,
            "coupledAgentBlocked": coupled_agent_blocked,
        },
        "benchmark": {
            "iters": args.iters,
            "rounds": args.rounds,
            "checksum": p17["check"],
            "jdk17PlainMs": round(p17["medianNs"] / 1e6, 3),
            "jdk17LegacyNativeMs": round(leg17["medianNs"] / 1e6, 3),
            "jdk17LegacyVmNativeScaledMs": round(vmnat17_scaled_ns / 1e6, 3),
            "jdk17DirectNativeMs": round(dir17["medianNs"] / 1e6, 3),
            "jdk17NativeVmMs": round(nvm17["medianNs"] / 1e6, 3),
            "jdk17NativeVmVsPlainRatio": round(nvm17["medianNs"] / max(1, p17["medianNs"]), 2),
            "jdk17NativeVmSpeedupOverLegacyVmNative": round(vmnat17_scaled_ns / max(1, nvm17["medianNs"]), 2),
            "jdk17NativeVmSpeedupOverLegacyNative": round(leg17["medianNs"] / max(1, nvm17["medianNs"]), 2),
            "jdk8PlainMs": round(p8["medianNs"] / 1e6, 3),
            "jdk8DirectNativeMs": round(dir8["medianNs"] / 1e6, 3),
            "jdk8NativeVmMs": round(nvm8["medianNs"] / 1e6, 3),
            "jdk8NativeVmVsPlainRatio": round(nvm8["medianNs"] / max(1, p8["medianNs"]), 2),
        },
    }
    (out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
