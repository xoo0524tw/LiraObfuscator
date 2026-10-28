"""Replay schema-3 frozen artifacts with independent completion assertions."""
import argparse
import importlib.util
import json
from pathlib import Path, PurePosixPath
import re
import shutil

spec = importlib.util.spec_from_file_location("differential", Path(__file__).with_name("differential-check.py"))
d = importlib.util.module_from_spec(spec)
spec.loader.exec_module(d)


def verified_file(source, hashes, name, expected=None):
    # Receipts are portable, run-relative paths. Never follow an escaping symlink.
    relative = PurePosixPath(name)
    if "\\" in name or relative.is_absolute() or ".." in relative.parts or ":" in name:
        raise ValueError("unsafe artifact path: " + name)
    path = (source / name).resolve()
    path.relative_to(source)
    digest = hashes.get(name)
    if not digest or (expected is not None and digest != expected):
        raise ValueError("artifact receipt mismatch: " + name)
    if not path.is_file() or d.sha256(path) != digest:
        raise ValueError("artifact missing or changed: " + name)
    return path


def preflight(source, report):
    if report.get("schemaVersion") != 3:
        raise ValueError("replay requires schemaVersion 3; regenerate legacy runs with fixture completion contracts")
    hashes = {name.replace("\\", "/"): value for name, value in report["artifacts"].items()}
    manifest = verified_file(source, hashes, "inputs/fixtures.json")
    fixtures = {f["id"]: f for f in json.loads(manifest.read_text(encoding="utf-8"))["fixtures"]}
    plans = []
    seen = set()
    for result in report["fixtures"]:
        fid = result["id"]
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]*", fid) or fid in seen:
            raise ValueError("unsafe or duplicate fixture id: " + fid)
        seen.add(fid)
        plain = result["modes"].get("plain", {})
        oracle = result["oracle"]
        contract = d.completion_contract(fixtures[fid])
        if (oracle["valid"] is not True or plain.get("timedOut") is not False
                or plain.get("completionPassed") is not True
                or type(oracle["expectedExitCode"]) is not int
                or oracle["expectedExitCode"] != plain.get("exitCode")
                or oracle["expectedExitCode"] != contract["expectedExitCode"]
                or oracle.get("completion") != contract
                or oracle.get("completionRule") != "fixture-contract-and-exact-output"):
            raise ValueError("source oracle is not valid: " + fid)
        receipt = oracle["normalizedOutput"]
        oracle_file = verified_file(source, hashes, receipt["path"], receipt["sha256"])
        if d.completion_failure(contract, plain["exitCode"], oracle_file.read_bytes().decode("utf-8", errors="surrogateescape"), False):
            raise ValueError("source output fails completion contract: " + fid)
        dependencies = result["runtimeDependencies"]  # Explicit [], never silently omitted.
        deps = [(dep["path"], verified_file(source, hashes, dep["path"], dep["sha256"])) for dep in dependencies]
        jars = {"plain": verified_file(source, hashes, fid + "/plain.jar")}
        for mode, state in result["modes"].items():
            if mode == "plain":
                continue
            if mode not in ("vm", "native", "vm-native"):
                raise ValueError("unknown mode: " + mode)
            if state.get("status") == "match":
                jars[mode] = verified_file(source, hashes, fid + "/" + mode + ".jar")
        plans.append((result, fixtures[fid], deps, jars, oracle_file.read_bytes()))
    if not plans:
        raise ValueError("source run has no fixtures")
    return plans


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", type=Path, required=True)
    ap.add_argument("--java", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--diagnostic-policy", type=Path, help="explicit per-fixture JDK diagnostic classifications")
    a = ap.parse_args()
    source = a.run.resolve()
    out = a.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    rows = []
    summary = dict(schemaVersion=3, sourceRun=str(source), java=str(a.java), rows=rows)
    try:
        summary["sourceReportSha256"] = d.sha256(source / "report.json")
        report = json.loads((source / "report.json").read_text(encoding="utf-8"))
        # Verify ALL dependencies and source oracles before launching any fixture.
        plans = preflight(source, report)
        artifact_hashes = {name.replace("\\", "/"): value for name, value in report["artifacts"].items()}
        shutil.copy2(source / "report.json", out / "source-report.json")
        if d.sha256(out / "source-report.json") != summary["sourceReportSha256"]:
            raise ValueError("source report changed while copying")
        policy = {}
        if a.diagnostic_policy:
            shutil.copy2(a.diagnostic_policy, out / "diagnostic-policy.json")
            policy = json.loads(a.diagnostic_policy.read_text(encoding="utf-8"))
            summary["diagnosticPolicySha256"] = d.sha256(out / "diagnostic-policy.json")
        _, version, _ = d.run([str(a.java), "-version"], out, 60)
        summary["javaVersion"] = version
        for result, fx, deps, jars, expected_output in plans:
            fid = result["id"]
            dest = out / fid
            frozen = dest / "artifacts"
            frozen.mkdir(parents=True)
            extra_cp = []
            for index, (name, path) in enumerate(deps):
                target = frozen / "dependencies" / str(index) / path.name
                target.parent.mkdir(parents=True)
                shutil.copy2(path, target)
                if d.sha256(target) != artifact_hashes[name]:
                    raise ValueError("dependency changed while copying: " + name)
                extra_cp.append(target)
            for mode, path in jars.items():
                shutil.copy2(path, frozen / (mode + ".jar"))
                if d.sha256(frozen / (mode + ".jar")) != artifact_hashes[fid + "/" + mode + ".jar"]:
                    raise ValueError("artifact changed while copying: " + str(path))

            def execute(mode):
                cwd = dest / mode
                cwd.mkdir()
                return d.run_jar(frozen / (mode + ".jar"), fx["main"], fx.get("args", []),
                                 list(fx.get("jvmArgs", [])) + report.get("extraJvmArgs", []), cwd, fx.get("timeoutSeconds", 60),
                                 dest / (mode + ".log"), str(a.java), extra_cp=extra_cp)

            allowed = policy.get(fid, fx.get("allowJvmDiagnostics", []))
            pc, raw_plain, pt = execute("plain")
            po, plain_diagnostics = d.jni_diagnostics(raw_plain, allowed)
            d.write_output(dest / "plain.normalized.txt", po)
            failure = d.completion_failure(d.completion_contract(fx), pc, po, pt, dest / "plain")
            oracle_ok = (failure is None and pc == result["oracle"]["expectedExitCode"]
                         and po.encode("utf-8", errors="surrogateescape") == expected_output)
            rows.append(dict(fixture=fid, mode="plain", status="match" if oracle_ok else "oracle-mismatch",
                             exitCode=pc, expectedExitCode=result["oracle"]["expectedExitCode"], timedOut=pt,
                             completionFailure=failure,
                             jniDiagnostics=plain_diagnostics, runtimeDependencies=result["runtimeDependencies"]))
            print(fid, "plain", rows[-1]["status"], flush=True)
            for mode, state in result["modes"].items():
                if mode == "plain":
                    continue
                status = state.get("status")
                if not oracle_ok:
                    rows.append(dict(fixture=fid, mode=mode, status="oracle-mismatch"))
                    continue
                if status in ("reject", "skip"):
                    rows.append(dict(fixture=fid, mode=mode, status="expected-reject-no-runtime-artifact" if status == "reject" else "not-selected-no-runtime-artifact"))
                    continue
                if status != "match":
                    rows.append(dict(fixture=fid, mode=mode, status="source-run-not-passed"))
                    continue
                code, output, timeout = execute(mode)
                program, diagnostics = d.jni_diagnostics(output, allowed)
                d.write_output(dest / (mode + ".normalized.txt"), program)
                passed = (d.completion_failure(d.completion_contract(fx), code, program, timeout, dest / mode) is None
                          and pc == code and po == program)
                rows.append(dict(fixture=fid, mode=mode, status="match" if passed else "mismatch",
                                 strictOutputMatch=raw_plain == output, exitCode=code, timedOut=timeout,
                                 plainJniDiagnostics=plain_diagnostics, jniDiagnostics=diagnostics,
                                 artifactSha256=d.sha256(frozen / (mode + ".jar"))))
                print(fid, mode, rows[-1]["status"], flush=True)
    except (OSError, ValueError, KeyError, TypeError) as error:
        summary["error"] = str(error)
        rows.append(dict(status="input-invalid", reason=str(error)))
        print("replay: " + str(error), flush=True)
    summary["artifacts"] = {p.relative_to(out).as_posix(): d.sha256(p) for p in out.rglob("*") if p.is_file()}
    (out / "report.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    return 0 if rows and all(r["status"] in ("match", "expected-reject-no-runtime-artifact", "not-selected-no-runtime-artifact") for r in rows) else 1


if __name__ == "__main__":
    raise SystemExit(main())
