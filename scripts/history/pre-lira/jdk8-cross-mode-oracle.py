#!/usr/bin/env python3
"""Independent JDK 8 cross-mode oracle for the one fixture whose strict
byte-equality oracle is JDK-version sensitive.

This does NOT normalize, override or weaken anything. The frozen JDK 17 oracle
stays authoritative for the JDK 17 matrix, and the raw failed JDK 8 replay is
preserved untouched. What this adds is a second, independently derived
assertion on JDK 8 itself: every backend (plain, vm, native, vm-native) must
produce byte-identical normalized output on JDK 8. That is the differential
property P1 actually claims. It also records the exact byte difference against
the frozen JDK 17 oracle so the divergence is auditable rather than asserted.
"""
import argparse
import hashlib
import importlib.util
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve()
# Live location is scripts/, so the repository root is one level up. The frozen copy under
# .evidence/native-optimize/p1-closeout-20261017/scripts/ sits four levels down and keeps its
# own parents[4]; archived evidence is never rewritten to match this file.
ROOT = HERE.parents[1]
# differential-check.py imports sibling modules by bare name, so scripts/ must be importable.
sys.path.insert(0, str(ROOT / "scripts"))
spec = importlib.util.spec_from_file_location("differential", ROOT / "scripts" / "differential-check.py")
d = importlib.util.module_from_spec(spec)
spec.loader.exec_module(d)

MODES = ("plain", "vm", "native", "vm-native")


def sha256_bytes(b):
    return hashlib.sha256(b).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", required=True, type=Path, help="frozen JDK 17 source run")
    ap.add_argument("--replay8", required=True, type=Path, help="JDK 8 replay run (artifacts source)")
    ap.add_argument("--fixture", required=True)
    ap.add_argument("--java8", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    a = ap.parse_args()

    out = a.out.resolve()
    out.mkdir(parents=True, exist_ok=False)

    if a.fixture != "error-observation":
        ap.error("only the versioned error-observation oracle is supported")
    source_report = json.loads((a.run / "report.json").read_text(encoding="utf-8"))
    selected = source_report.get("modes")
    if selected not in (["vm"], ["vm", "native", "vm-native"]):
        raise ValueError("unsupported source backend scope")
    modes = ("plain", *selected)
    artifact_hashes = {k.replace("\\", "/"): v for k, v in source_report["artifacts"].items()}
    manifest = a.run / "inputs" / "fixtures.json"
    if d.sha256(manifest) != artifact_hashes.get("inputs/fixtures.json"):
        raise ValueError("frozen fixture manifest hash mismatch")
    fixtures = {f["id"]: f for f in json.loads(manifest.read_text(encoding="utf-8"))["fixtures"]}
    fx = fixtures[a.fixture]
    result = next(f for f in source_report["fixtures"] if f["id"] == a.fixture)
    oracle = result["oracle"]
    if result.get("runtimeDependencies") != [] or oracle.get("valid") is not True:
        raise ValueError("error-observation requires a valid dependency-free source oracle")
    replay_report = json.loads((a.replay8 / "report.json").read_text(encoding="utf-8"))
    if replay_report.get("sourceReportSha256") != d.sha256(a.run / "report.json"):
        raise ValueError("replay belongs to a different source run")
    frozen = a.replay8 / a.fixture / "artifacts"

    jars = {}
    for mode in modes:
        path = (frozen / (mode + ".jar")).resolve()
        path.relative_to(frozen.resolve())
        if not path.is_file():
            print("missing artifact: " + str(path), file=sys.stderr)
            return 1
        digest = d.sha256(path)
        expected = artifact_hashes.get(a.fixture + "/" + mode + ".jar")
        if not expected or digest != expected:
            print("artifact hash drifted from the frozen receipt: " + mode, file=sys.stderr)
            return 1
        jars[mode] = (path, digest)

    rows = {}
    normalized = {}
    for mode in modes:
        cwd = out / mode
        cwd.mkdir()
        code, raw, timed_out = d.run_jar(jars[mode][0], fx["main"], fx.get("args", []),
                                         list(fx.get("jvmArgs", [])) + source_report.get("extraJvmArgs", []), cwd, fx.get("timeoutSeconds", 60),
                                         out / (mode + ".log"), str(a.java8))
        program, diagnostics = d.jni_diagnostics(raw, fx.get("allowJvmDiagnostics", []))
        d.write_output(out / (mode + ".normalized.txt"), program)
        payload = program.encode("utf-8", errors="surrogateescape")
        normalized[mode] = payload
        contract = d.completion_contract(fx)
        rows[mode] = {
            "exitCode": code,
            "timedOut": timed_out,
            "completionFailure": d.completion_failure(contract, code, program, timed_out, cwd),
            "jniDiagnostics": diagnostics,
            "normalizedSha256": sha256_bytes(payload),
            "rawSha256": sha256_bytes(raw.encode("utf-8", errors="surrogateescape")),
            "artifactSha256": jars[mode][1],
        }

    digests = {m: rows[m]["normalizedSha256"] for m in modes}
    cross_mode_identical = len(set(digests.values())) == 1

    oracle_path = (a.run / oracle["normalizedOutput"]["path"]).resolve()
    oracle_path.relative_to(a.run.resolve())
    oracle_bytes = oracle_path.read_bytes()
    if d.sha256(oracle_path) != oracle["normalizedOutput"]["sha256"]:
        print("frozen JDK 17 oracle hash does not match its receipt", file=sys.stderr)
        return 1

    jdk17_lines = oracle_bytes.decode("utf-8", errors="surrogateescape").splitlines()
    jdk8_lines = normalized["plain"].decode("utf-8", errors="surrogateescape").splitlines()
    differing = [
        {"line": i + 1, "jdk17": jdk17_lines[i] if i < len(jdk17_lines) else None,
         "jdk8": jdk8_lines[i] if i < len(jdk8_lines) else None}
        for i in range(max(len(jdk17_lines), len(jdk8_lines)))
        if (jdk17_lines[i] if i < len(jdk17_lines) else None)
        != (jdk8_lines[i] if i < len(jdk8_lines) else None)
    ]

    contract = d.completion_contract(fx)
    contract_holds_jdk17 = d.completion_failure(
        contract, oracle["expectedExitCode"],
        oracle_bytes.decode("utf-8", errors="surrogateescape"), False) is None
    contract_holds_jdk8 = all(rows[m]["completionFailure"] is None for m in modes)

    report = {
        "schema": "native-optimize-jdk8-cross-mode-oracle/1",
        "fixture": a.fixture,
        "java8": str(a.java8),
        "sourceRun": str(a.run),
        "sourceReportSha256": d.sha256(a.run / "report.json"),
        "replayRun": str(a.replay8),
        "replayReportSha256": d.sha256(a.replay8 / "report.json"),
        "frozenJdk17Oracle": {
            "path": oracle["normalizedOutput"]["path"],
            "sha256": oracle["normalizedOutput"]["sha256"],
            "expectedExitCode": oracle["expectedExitCode"],
        },
        "modes": rows,
        "crossModeNormalizedIdenticalOnJdk8": cross_mode_identical,
        "crossModeNormalizedSha256": digests,
        "completionContract": contract,
        "completionContractHoldsOnJdk17Oracle": contract_holds_jdk17,
        "completionContractHoldsOnJdk8AllModes": contract_holds_jdk8,
        "jdk17VersusJdk8LineDifferences": differing,
        "artifacts": {p.relative_to(out).as_posix(): d.sha256(p) for p in sorted(out.rglob("*")) if p.is_file()},
    }

    ok = (cross_mode_identical and contract_holds_jdk17 and contract_holds_jdk8
          and all(rows[m]["exitCode"] == oracle["expectedExitCode"] and not rows[m]["timedOut"]
                  for m in modes))
    report["verdict"] = ("jdk8-cross-mode-equivalent; strict byte oracle is JDK-version sensitive"
                         if ok else "FAILED")
    (out / "report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n",
                                     encoding="utf-8", errors="surrogateescape")

    print("cross-mode identical on JDK 8 : " + str(cross_mode_identical))
    print("normalized sha256             : " + json.dumps(digests))
    print("completion contract jdk17/jdk8: %s / %s" % (contract_holds_jdk17, contract_holds_jdk8))
    print("differing lines vs jdk17      : %d" % len(differing))
    for row in differing:
        print("  line %d\n    jdk17: %s\n    jdk8 : %s" % (row["line"], row["jdk17"], row["jdk8"]))
    print("verdict                       : " + report["verdict"])
    print("report                        : " + str(out / "report.json"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
