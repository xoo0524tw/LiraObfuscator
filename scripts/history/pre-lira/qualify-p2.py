"""Run the frozen-tool P2 ablation matrix; never promote partial evidence."""
import argparse
from collections import Counter
import importlib.util
import itertools
import json
import os
from pathlib import Path
import random
import shutil
import subprocess
import sys
import time
import zipfile
from concurrent.futures import ThreadPoolExecutor

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
spec = importlib.util.spec_from_file_location("p2_evidence", HERE / "check-p2-evidence.py")
e = importlib.util.module_from_spec(spec)
spec.loader.exec_module(e)
JDK8_ERROR_ORACLE = "fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82"


def command_run(command, log, timeout):
    started = time.monotonic()
    with log.open("xb") as output:
        try:
            completed = subprocess.run(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, timeout=timeout)
            code, timed_out = completed.returncode, False
        except subprocess.TimeoutExpired:
            code, timed_out = None, True
        except OSError as error:
            output.write(str(error).encode("utf-8"))
            code, timed_out = None, False
    return dict(command=[str(part) for part in command], exitCode=code, timedOut=timed_out,
                durationSeconds=time.monotonic() - started, log=str(log), logSha256=e.digest(log))


def save(path, data):
    with path.open("x", encoding="utf-8") as output:
        json.dump(data, output, indent=2)
        output.write("\n")


def assess_replay(source, replay):
    report = e.read_json(replay / "report.json")
    original = e.read_json(source / "report.json")
    if report.get("sourceReportSha256") != e.digest(source / "report.json"):
        raise ValueError("replay source binding differs")
    rows = report.get("rows", [])
    modes = tuple(original["modes"])
    expected = {(f["id"], m) for f in original["fixtures"] for m in ("plain", *modes)}
    actual = [(r.get("fixture"), r.get("mode")) for r in rows]
    if len(actual) != len(expected) or set(actual) != expected:
        raise ValueError("replay denominator differs")
    for name, digest in report["artifacts"].items():
        e.bound_file(replay, name, digest)
    passed = all(r.get("status") in ("match", "expected-reject-no-runtime-artifact", "not-selected-no-runtime-artifact") for r in rows)
    return passed, e.known_oracle_mismatch(rows, modes)


def assess_oracle(source, replay, directory):
    report = e.read_json(directory / "report.json")
    original = e.read_json(source / "report.json")
    fx = next(f for f in original["fixtures"] if f["id"] == "error-observation")
    if (report.get("fixture") != "error-observation"
            or report.get("sourceReportSha256") != e.digest(source / "report.json")
            or report.get("replayReportSha256") != e.digest(replay / "report.json")
            or report.get("completionContract") != fx["oracle"]["completion"]
            or report.get("crossModeNormalizedIdenticalOnJdk8") is not True
            or report.get("completionContractHoldsOnJdk17Oracle") is not True
            or report.get("completionContractHoldsOnJdk8AllModes") is not True):
        return False
    rows = report.get("modes", {})
    if set(rows) != {"plain", *original["modes"]}:
        return False
    for mode, row in rows.items():
        if (row.get("normalizedSha256") != JDK8_ERROR_ORACLE or row.get("completionFailure") is not None
                or row.get("timedOut") is not False or row.get("exitCode") != fx["oracle"]["expectedExitCode"]
                or row.get("artifactSha256") != original["artifacts"].get("error-observation/" + mode + ".jar")):
            return False
    differences = report.get("jdk17VersusJdk8LineDifferences", [])
    if len(differences) != 2 or any(not str(r.get(k, "")).startswith("java.lang.ClassCastException:")
                                    for r in differences for k in ("jdk17", "jdk8")):
        return False
    for name, digest in report["artifacts"].items():
        e.bound_file(directory, name, digest)
    return True


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tool-jar", type=Path, required=True)
    parser.add_argument("--java8", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--tier", choices=("smoke", "full"), default="full")
    parser.add_argument("--seeds", default=",".join(str(20261012 + i) for i in range(10)))
    parser.add_argument("--fixtures", default="")
    parser.add_argument("--timeout", type=int, default=14400)
    parser.add_argument("--backends", choices=("vm", "vm,native,vm-native"), default="vm,native,vm-native")
    parser.add_argument("--jobs", type=int, choices=range(1, 5), default=1)
    args = parser.parse_args()
    seeds = [int(value) for value in args.seeds.split(",")]
    if not seeds or len(set(seeds)) != len(seeds) or any(not -(1 << 63) <= s < (1 << 63) for s in seeds):
        parser.error("distinct Java long seeds required")
    if args.timeout <= 0:
        parser.error("positive timeout required")
    if args.tier == "full" and (len(seeds) < 10 or args.fixtures):
        parser.error("full qualification requires at least 10 seeds and the entire corpus")
    modes = tuple(args.backends.split(","))
    if not os.environ.get("JAVA_HOME") or ("native" in modes and not os.environ.get("FACET_CC")):
        parser.error("JAVA_HOME and (for Native qualification) FACET_CC are required")
    tool = args.tool_jar.resolve()
    java8 = args.java8.resolve()
    if not tool.is_file() or not java8.is_file():
        parser.error("frozen tool and Java 8 executable must exist")
    with zipfile.ZipFile(tool) as jar:
        provenance = json.loads(jar.read("nativetool/build-provenance.json"))
    if provenance.get("dirtyStatus") != "":
        parser.error("tool must be built from a clean source tree")
    source = subprocess.run(["git", "status", "--porcelain=v1"], cwd=ROOT, capture_output=True, text=True, check=True)
    if source.stdout:
        parser.error("qualification requires a clean source checkout")
    manifest = e.read_json(ROOT / "differential/fixtures.json")
    ids = [fx["id"] for fx in manifest["fixtures"]]
    selected = args.fixtures.split(",") if args.fixtures else ids
    if len(set(selected)) != len(selected) or not set(selected) <= set(ids):
        parser.error("invalid fixture subset")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    inputs = out / "inputs"
    inputs.mkdir()
    frozen_tool = inputs / "facet-native.jar"
    shutil.copy2(tool, frozen_tool)
    tool_sha = e.digest(frozen_tool)
    if e.digest(tool) != tool_sha:
        raise ValueError("tool changed while freezing")
    shutil.copy2(ROOT / "differential/fixtures.json", inputs / "fixtures.json")
    for script in HERE.glob("*.py"):
        shutil.copy2(script, inputs / script.name)
    version = command_run([str(java8), "-version"], out / "java8-version.log", 60)
    if version["exitCode"] != 0 or 'version "1.8.' not in (out / "java8-version.log").read_text(encoding="utf-8", errors="replace"):
        raise ValueError("--java8 must be a working Java 8 executable")
    configurations = list(itertools.product(("fresh", "arena"), ("legacy", "typed-auto"), ("legacy", "typed-auto")))
    schedule = []
    for seed in seeds:
        order = list(configurations)
        random.Random(seed).shuffle(order)
        for frame, invoke, field in order:
            schedule.append(dict(seed=seed, frameMode=frame, invokeMode=invoke, fieldMode=field,
                                 id=str(seed) + "-" + "-".join((frame, invoke, field))))
    save(out / "schedule.json", schedule)
    summary = dict(schema="native-opt-p2-qualification/1", tier=args.tier, status="incomplete",
                   toolSha256=tool_sha, toolBuild=provenance, java8=version,
                   fixtureManifestSha256=e.digest(inputs / "fixtures.json"), seeds=seeds,
                   backends=list(modes), jobs=args.jobs,
                   checks=[], runs=[], denominators=dict(plannedMatrices=len(schedule), completedMatrices=0),
                   functionVerification="not-evaluated", performance="not-evaluated", protection="not-evaluated", promotion="not-established")
    problems = []
    def run_matrix(item):
        errors = []
        directory = out / item["id"]
        command = [sys.executable, str(HERE / "differential-check.py"), "--modes", ",".join(modes),
                   "--tool-jar", str(frozen_tool), "--out", str(directory), "--keep", "--jvm-arg=-Xverify:all",
                   "--vm-seed", str(item["seed"]), "--vm-frame-mode", item["frameMode"],
                   "--vm-invoke-mode", item["invokeMode"], "--vm-field-mode", item["fieldMode"]]
        if args.fixtures:
            command += ["--fixtures", args.fixtures]
        execution = command_run(command, out / (item["id"] + ".log"), args.timeout)
        row = dict(item, path=str(directory), execution=execution, status="failed")
        try:
            evidence = e.check_matrix(directory, tool_sha, selected, modes)
            save(out / (item["id"] + "-capability.json"), evidence)
            row["evidence"] = evidence
            row["sourceReportSha256"] = e.digest(directory / "report.json")
            run_report = e.read_json(directory / "report.json")
            exact_modes = all(run_report.get(key) == item[key] for key in ("frameMode", "invokeMode", "fieldMode")
                              if key in run_report)
            exact_modes = exact_modes and all(run_report.get("vm" + key[0].upper() + key[1:]) == item[key]
                                              for key in ("frameMode", "invokeMode", "fieldMode"))
            if execution["exitCode"] == 0 and evidence["status"] == "passed" and exact_modes:
                row["status"] = "matrix-passed"
            else:
                errors.append(item["id"] + ": matrix/capability failed")
        except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
            row["error"] = str(error)
            errors.append(item["id"] + ": " + str(error))
        return row, errors

    with ThreadPoolExecutor(max_workers=args.jobs) as workers:
        for row, errors in workers.map(run_matrix, schedule):
            summary["runs"].append(row)
            problems.extend(errors)
            summary["denominators"]["completedMatrices"] += row["status"] == "matrix-passed"
            save(out / (row["id"] + "-result.json"), row)
            print(row["id"] + ": " + row["status"], flush=True)
    for row in summary["runs"]:
        if row["status"] != "matrix-passed":
            row["replayStatus"] = "not-run-source-failed"
            continue
        directory = Path(row["path"])
        replay = out / (row["id"] + "-replay8")
        execution = command_run([sys.executable, str(HERE / "replay-differential.py"), "--run", str(directory),
                                 "--java", str(java8), "--out", str(replay)], out / (row["id"] + "-replay8.log"), args.timeout)
        row["replay"] = execution
        try:
            passed, known = assess_replay(directory, replay)
            passed = passed and execution["exitCode"] == 0
            if known and execution["exitCode"] == 1:
                oracle = out / (row["id"] + "-oracle8")
                row["oracle"] = command_run([sys.executable, str(HERE / "jdk8-cross-mode-oracle.py"),
                    "--run", str(directory), "--replay8", str(replay), "--fixture", "error-observation",
                    "--java8", str(java8), "--out", str(oracle)], out / (row["id"] + "-oracle8.log"), args.timeout)
                passed = row["oracle"]["exitCode"] == 0 and assess_oracle(directory, replay, oracle)
                row["rawReplayStatus"] = "failed-version-sensitive-oracle"
            row["replayStatus"] = "passed-with-versioned-oracle" if passed and known else "passed" if passed else "failed"
            row["status"] = "passed" if passed else "failed"
            if not passed:
                problems.append(row["id"] + ": replay/oracle failed")
        except (OSError, ValueError, KeyError, TypeError) as error:
            row["status"], row["error"] = "failed", str(error)
            problems.append(row["id"] + ": " + str(error))
    totals = Counter()
    for row in summary["runs"]:
        totals.update(row.get("evidence", {}).get("denominators", {}))
    summary["denominators"]["matrixTotals"] = dict(totals)
    summary["denominators"]["passedDualJdkMatrices"] = sum(row["status"] == "passed" for row in summary["runs"])
    summary["checks"] = [dict(name="matrix-and-dual-jdk", status="passed" if not problems else "failed", problems=problems),
                         dict(name="long-lived-loader-retention-product-rollback", status="not-evaluated")]
    summary["status"] = "passed" if not problems else "failed"
    summary["scope"] = ",".join(modes) + "; matrix-only; lifecycle, product, performance and rollback remain separate gates"
    summary["nativeInterop"] = "matrix-tested" if "vm-native" in modes else "not-evaluated"
    summary["artifacts"] = {p.relative_to(out).as_posix(): e.digest(p) for p in out.rglob("*") if p.is_file()}
    save(out / "report.json", summary)
    print("P2 " + args.tier + " matrix: " + summary["status"])
    return 0 if not problems else 1


if __name__ == "__main__":
    raise SystemExit(main())
