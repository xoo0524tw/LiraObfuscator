#!/usr/bin/env python3
"""S5 Qualification Suite:
1. Formal JMH 1.37 paired benchmark across all 7 workloads (tiny, loop, invoke, array, strings,
   authorization, exceptions) on JDK 17 & Java 8 with -prof gc and 7,168-case SHA-256 oracle check:
   plain vs vm (arena/typed-auto) vs legacy-native vs direct-native vs native-vm.
2. Read-only Tenacity full-jar (158 MB, 23k+ classes) tiered protection conversion verification
   (zero writes to the Tenacity repository).

Stdlib only. Requires JAVA_HOME, LIRA_CC, --tool-jar, --java8, --out, --cache-dir.
"""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import time
from pathlib import Path
from tool_paths import backend_command

ROOT = Path(__file__).resolve().parent.parent


def run(cmd, cwd, env=None, timeout=900):
    p = subprocess.run(cmd, cwd=str(cwd), env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
    return p.returncode, (p.stdout or b"").decode("utf-8", errors="replace")


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_jmh_json(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    out = {}
    for entry in data:
        bench = entry["benchmark"].rsplit(".", 1)[-1]
        score = entry["primaryMetric"]["score"]
        err = entry["primaryMetric"].get("scoreError")
        sec = entry.get("secondaryMetrics", {})
        alloc_m = sec.get("gc.alloc.rate.norm") or sec.get("·gc.alloc.rate.norm")
        alloc = alloc_m["score"] if alloc_m else None
        out[bench] = {
            "nsPerOp": round(score, 2),
            "error": round(err, 2) if isinstance(err, (int, float)) else None,
            "allocBytesPerOp": round(alloc, 2) if isinstance(alloc, (int, float)) else None,
        }
    return out


def run_jmh_suite(args, java17, out, cache_dir):
    harness_jar = ROOT / "benchmark/build/libs/harness.jar"
    payload_jar = ROOT / "benchmark/build/libs/payload.jar"
    methods_txt = ROOT / "benchmark/methods.txt"
    assert harness_jar.exists() and payload_jar.exists(), "Build :benchmark:p2BenchmarkArtifacts first"

    jmh_dir = out / "jmh"
    jmh_dir.mkdir(parents=True, exist_ok=True)
    cc = os.environ["LIRA_CC"]

    variants = {
        "plain": payload_jar,
    }
    specs = [
        ("vm", [
            "--vm-select", str(methods_txt), "--vm-seed", "20261127",
            "--vm-frame-mode", "arena", "--vm-invoke-mode", "typed-auto", "--vm-field-mode", "typed-auto"
        ]),
        ("legacy-native", [
            "--select", str(methods_txt), "--native-mode", "legacy", "--native-seed", "20261127",
            "--native-cache-dir", str(cache_dir), "--targets", "windows-x64", "--cc", cc
        ]),
        ("direct-native", [
            "--select", str(methods_txt), "--native-mode", "direct-required", "--native-seed", "20261127",
            "--native-cache-dir", str(cache_dir), "--targets", "windows-x64", "--cc", cc
        ]),
        ("native-vm", [
            "--select", str(methods_txt), "--native-mode", "native-vm-required", "--native-seed", "20261127",
            "--native-cache-dir", str(cache_dir), "--targets", "windows-x64", "--cc", cc
        ]),
    ]

    build_times = {}
    for name, extra in specs:
        dst = jmh_dir / f"{name}.jar"
        work = jmh_dir / f"work-{name}"
        t0 = time.perf_counter()
        rc, log = run(backend_command(str(java17), args.tool_jar.resolve()) + [
            "--in", str(payload_jar), "--out", str(dst), "--work", str(work)
        ] + extra, jmh_dir)
        build_times[name] = round(time.perf_counter() - t0, 2)
        (jmh_dir / f"build-{name}.log").write_text(log, encoding="utf-8")
        assert rc == 0, f"JMH variant {name} build failed:\n{log}"
        variants[name] = dst

    results = {"buildSeconds": build_times, "verify": {}, "jdk17": {}, "jdk8": {}}
    jdks = [("jdk17", str(java17)), ("jdk8", str(args.java8))]

    # Oracle verification (7,168 cases SHA-256) on both JDKs before any JMH measurement
    for jdk_name, java_bin in jdks:
        plain_digest = None
        results["verify"][jdk_name] = {}
        for vname, vjar in variants.items():
            cp = f"{vjar};{harness_jar}" if os.name == "nt" else f"{vjar}:{harness_jar}"
            rc, log = run([java_bin, "-Xverify:all", "-cp", cp, "bench.Verify"], jmh_dir, timeout=180)
            assert rc == 0, f"Verify failed ({jdk_name}/{vname}):\n{log}"
            digest_line = log.strip().splitlines()[-1].strip()
            if vname == "plain":
                plain_digest = digest_line
            else:
                assert digest_line == plain_digest, f"Oracle mismatch ({jdk_name}/{vname}): {digest_line} != {plain_digest}"
            results["verify"][jdk_name][vname] = digest_line

    # Formal JMH 1.37 execution with -prof gc (2 forks x 3 warmup x 4 measurement x 500ms)
    for jdk_name, java_bin in jdks:
        order = list(variants.keys()) if jdk_name == "jdk17" else list(reversed(list(variants.keys())))
        for vname in order:
            vjar = variants[vname]
            cp = f"{vjar};{harness_jar}" if os.name == "nt" else f"{vjar}:{harness_jar}"
            rf = jmh_dir / f"{jdk_name}-{vname}.json"
            cmd = [
                java_bin, "-cp", cp, "org.openjdk.jmh.Main",
                "bench\\.ProtectionBenchmark\\.(tiny|loop|invoke|array|strings|authorization|exceptions)$",
                "-bm", "avgt", "-tu", "ns",
                "-f", str(args.forks), "-wi", str(args.warmup), "-w", "500ms",
                "-i", str(args.iterations), "-r", "500ms",
                "-prof", "gc",
                "-jvmArgs", "-Xms256m -Xmx256m -XX:+UseSerialGC",
                "-rf", "json", "-rff", str(rf),
            ]
            rc, log = run(cmd, jmh_dir, timeout=900)
            (jmh_dir / f"{jdk_name}-{vname}.log").write_text(log, encoding="utf-8")
            assert rc == 0 and rf.exists(), f"JMH failed ({jdk_name}/{vname}):\n{log[-2000:]}"
            results[jdk_name][vname] = parse_jmh_json(rf)
            print(f"[JMH] {jdk_name} {vname}: done", flush=True)

    return results


def run_tenacity_readonly(args, java17, out, cache_dir):
    ten_root = args.tenacity_dir.resolve()
    input_jar = ten_root / "target/lira/input.jar"
    if not input_jar.exists():
        raise RuntimeError(f"Tenacity input.jar missing: {input_jar}")

    tdir = out / "tenacity-readonly"
    tdir.mkdir(parents=True, exist_ok=True)
    frozen_in = tdir / "input.jar"
    shutil.copy2(input_jar, frozen_in)
    cc = os.environ["LIRA_CC"]

    # Selection A (tiered native mix): 5 tick-rate combat methods -> Tier 1 Direct Native,
    # 7 cold security/auth methods -> Tier 2 Native Register VM (FNJV), all in ONE reflective PE DLL.
    sel_t1 = tdir / "tenacity-tier1-direct.txt"
    sel_t1.write_text("\n".join([
        "dev/tenacity/module/impl/combat/killaura/helper/SilentRotationController#update#(Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/util/Vec3;Ldev/tenacity/component/rotation/RotationController$Rotation;FZ)Ldev/tenacity/component/rotation/RotationController$Rotation;",
        "dev/tenacity/module/impl/combat/killaura/target/TargetSelector#select#()V",
        "dev/tenacity/module/impl/combat/velocity/impl/AirPushVelocity#farTarget#()Lnet/minecraft/entity/player/EntityPlayer;",
        "dev/tenacity/module/impl/combat/velocity/impl/AirPushVelocity#nearestPlayer#(D)Lnet/minecraft/entity/player/EntityPlayer;",
        "dev/tenacity/module/impl/combat/velocity/impl/AirPushVelocity#shouldDelay#(Z)Z",
    ]) + "\n", encoding="utf-8")

    sel_t2 = tdir / "tenacity-tier2-nvm.txt"
    sel_t2.write_text("\n".join([
        "dev/tenacity/util/secure/SecureNames#keyPartA#()J",
        "dev/tenacity/util/secure/SecureNames#keyPartB#()J",
        "dev/tenacity/util/secure/SecureNames#key#()[B",
        "dev/tenacity/util/secure/SecureNames#putLong#([BIJ)V",
        "dev/tenacity/util/secure/SecureNames#get#(I)Ljava/lang/String;",
        "dev/tenacity/Tenacity#getVersion#()Ljava/lang/String;",
    ]) + "\n", encoding="utf-8")

    # Test 1: Pure Tier 1 Direct + Tier 2 Native VM single-DLL protection on 158 MB Tenacity fat jar
    out_tiered = tdir / "tenacity-tiered-t1-t2.jar"
    work_tiered = tdir / "work-tiered"
    report_tiered = tdir / "report-tiered.json"
    t0 = time.perf_counter()
    rc1, log1 = run(backend_command(str(java17), args.tool_jar.resolve()) + [
        "--in", str(frozen_in), "--out", str(out_tiered), "--work", str(work_tiered),
        "--select", str(sel_t1), "--native-mode", "direct-required",
        "--native-vm-select", str(sel_t2), "--native-seed", "20261127",
        "--native-opt-profile", "balanced", "--native-cache-dir", str(cache_dir),
        "--targets", "windows-x64", "--cc", cc, "--report", str(report_tiered)
    ], tdir, timeout=600)
    sec1 = round(time.perf_counter() - t0, 2)
    (tdir / "convert-tiered.log").write_text(log1, encoding="utf-8")

    rec1 = {
        "exitCode": rc1,
        "seconds": sec1,
        "inputBytes": frozen_in.stat().st_size,
        "outputBytes": out_tiered.stat().st_size if out_tiered.exists() else 0,
    }
    if report_tiered.exists():
        rep = json.loads(report_tiered.read_text(encoding="utf-8"))
        rec1["status"] = rep.get("status")
        rec1["directCount"] = rep.get("nativeDirectMethodCount")
        rec1["nativeVmCount"] = rep.get("nativeVmMethodCount")
        rec1["legacyCount"] = rep.get("nativeLegacyMethodCount")
        rec1["convertedCount"] = rep.get("convertedCount")
        rec1["rejectedCount"] = rep.get("rejectedCount")
        dll_paths = list(work_tiered.glob("run-*/windows-x64/native.dll"))
        if dll_paths:
            rec1["coreDllBytes"] = dll_paths[0].stat().st_size

    # Test 2: Tenacity present 9-method Java VM (coupled envelope) + 2-method Tier 2 Native VM
    # (filters out ProtectedLaunch#downloadDiscordImages which is absent from the current input.jar)
    vm_orig = tdir / "tenacity-vm-orig.txt"
    vm_lines = [
        ln for ln in (ten_root / "tools/vm-select.txt").read_text(encoding="utf-8").splitlines()
        if "downloadDiscordImages" not in ln
    ]
    vm_orig.write_text("\n".join(vm_lines) + "\n", encoding="utf-8")
    nat_orig = tdir / "tenacity-nat-orig.txt"
    shutil.copy2(ten_root / "tools/native-select.txt", nat_orig)

    out_coupled = tdir / "tenacity-coupled-vm-nvm.jar"
    work_coupled = tdir / "work-coupled"
    report_coupled = tdir / "report-coupled.json"
    t0 = time.perf_counter()
    rc2, log2 = run(backend_command(str(java17), args.tool_jar.resolve()) + [
        "--in", str(frozen_in), "--out", str(out_coupled), "--work", str(work_coupled),
        "--vm-select", str(vm_orig), "--vm-seed", "20261127",
        "--vm-frame-mode", "arena", "--vm-invoke-mode", "typed-auto", "--vm-field-mode", "typed-auto",
        "--native-vm-select", str(nat_orig), "--native-seed", "20261127",
        "--native-cache-dir", str(cache_dir), "--targets", "windows-x64", "--cc", cc,
        "--report", str(report_coupled)
    ], tdir, timeout=600)
    sec2 = round(time.perf_counter() - t0, 2)
    (tdir / "convert-coupled.log").write_text(log2, encoding="utf-8")

    rec2 = {
        "exitCode": rc2,
        "seconds": sec2,
        "outputBytes": out_coupled.stat().st_size if out_coupled.exists() else 0,
    }
    if report_coupled.exists():
        rep2 = json.loads(report_coupled.read_text(encoding="utf-8"))
        rec2["status"] = rep2.get("status")
        rec2["crossLayerEnvelopeCoupled"] = rep2.get("crossLayerEnvelopeCoupled")
        rec2["nativeVmCount"] = rep2.get("nativeVmMethodCount")
        rec2["convertedCount"] = rep2.get("convertedCount")
        rec2["rejectedCount"] = rep2.get("rejectedCount")

    assert rc1 == 0, f"Tenacity tiered T1+T2 conversion failed (rc={rc1}):\n{log1[-2000:]}"
    assert rec1.get("status") == "validated-candidate" and rec1.get("rejectedCount") == 0, f"Unexpected tiered report: {rec1}"
    assert rc2 == 0, f"Tenacity coupled VM+NVM conversion failed (rc={rc2}):\n{log2[-2000:]}"
    assert rec2.get("status") == "validated-candidate" and rec2.get("rejectedCount") == 0, f"Unexpected coupled report: {rec2}"
    return {"tieredDirectAndNativeVm": rec1, "coupledJavaVmAndNativeVm": rec2}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tool-jar", required=True, type=Path)
    ap.add_argument("--java8", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--cache-dir", required=True, type=Path)
    ap.add_argument("--tenacity-dir", type=Path, default=None,
                    help="Path to local Tenacity repo (required unless --skip-tenacity)")
    ap.add_argument("--forks", type=int, default=2)
    ap.add_argument("--warmup", type=int, default=3)
    ap.add_argument("--iterations", type=int, default=4)
    ap.add_argument("--skip-jmh", action="store_true")
    ap.add_argument("--skip-tenacity", action="store_true")
    args = ap.parse_args()
    if not args.skip_tenacity and args.tenacity_dir is None:
        ap.error("--tenacity-dir is required unless --skip-tenacity is specified")

    java_home = Path(os.environ["JAVA_HOME"])
    java17 = java_home / "bin" / ("java.exe" if os.name == "nt" else "java")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    cache_dir = args.cache_dir.resolve()
    cache_dir.mkdir(parents=True, exist_ok=True)

    summary = {"toolSha256": sha256(args.tool_jar)}
    if not args.skip_jmh:
        summary["jmh"] = run_jmh_suite(args, java17, out, cache_dir)
    if not args.skip_tenacity:
        summary["tenacity"] = run_tenacity_readonly(args, java17, out, cache_dir)
    (out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
