"""Line delta reduction with fresh real differential runs; never substitute compiler failure."""
import argparse
import json
import math
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent


def signature(run, fid, mode):
    report = json.loads((run / "report.json").read_text(encoding="utf-8"))
    fixture = next(f for f in report["fixtures"] if f["id"] == fid)
    state = fixture["modes"].get(mode, {})
    status = state.get("status", fixture["status"])
    if status in ("match", "skip", "reject", "harness-error", "timeout", "baseline-invalid"):
        return None
    receipts = list((run / fid / (mode+"-work")).glob("run-*/capability-report.json"))
    reason = None
    if receipts:
        receipt = json.loads(receipts[0].read_text(encoding="utf-8"))
        reason = (receipt.get("failureType"), tuple((r.get("resolved"),r.get("reasonCode")) for r in receipt.get("methods",[]) if r.get("reasonCode")))
    log = run / fid / ("run-"+mode+".log")
    causes = tuple(re.findall(r"^Caused by: ([\w.$]+)", log.read_text(encoding="utf-8", errors="surrogateescape"), re.M)) if log.exists() else ()
    return (status, reason, causes)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", type=Path, required=True)
    ap.add_argument("--fixture", required=True)
    ap.add_argument("--mode", required=True, choices=["vm","native","vm-native"])
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--max-attempts", type=int, default=100)
    a = ap.parse_args()
    original = a.run.resolve(); out = a.out.resolve()
    original_signature = signature(original, a.fixture, a.mode)
    if original_signature is None:
        raise SystemExit("run does not contain a reducible failure")
    out.mkdir(parents=True, exist_ok=False)
    saved = json.loads((original / "report.json").read_text(encoding="utf-8"))
    manifest = json.loads((original / "inputs/fixtures.json").read_text(encoding="utf-8"))
    manifest["fixtures"] = [f for f in manifest["fixtures"] if f["id"] == a.fixture]
    source_root = out / "candidate"
    shutil.copytree(original / "inputs" / a.fixture, source_root / a.fixture)
    shutil.copytree(original / "inputs" / a.fixture, out / "original-source")
    shutil.copy2(original / "inputs/facet-native.jar", out / "tool.jar")
    (out / "fixtures.json").write_text(json.dumps(manifest, indent=2)+"\n")
    attempts = []

    def reproduces():
        index = len(attempts)
        run = out / ("attempt-%04d" % index)
        cmd = [sys.executable, str(ROOT / "scripts/differential-check.py"), "--fixtures", a.fixture, "--modes", a.mode,
               "--manifest", str(out / "fixtures.json"), "--fixture-root", str(source_root), "--tool-jar", str(out / "tool.jar"),
               "--runtime-java", saved["runtimeJava"], "--vm-seed", str(saved["vmSeed"]), "--out", str(run), "--keep"]
        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (out / ("attempt-%04d.log" % index)).write_bytes(proc.stdout)
        observed = signature(run, a.fixture, a.mode) if (run / "report.json").exists() else None
        same = observed == original_signature
        attempts.append(dict(command=cmd, exitCode=proc.returncode, signature=observed, reproduces=same))
        return same

    if not reproduces():
        raise SystemExit("frozen original does not reproduce the same failure; no reduction claimed")
    exhausted = False
    for source in sorted((source_root / a.fixture / "src").rglob("*.java")):
        lines = source.read_text(encoding="utf-8").splitlines(keepends=True)
        partitions = 2
        while len(lines) >= 2:
            size = math.ceil(len(lines) / partitions)
            reduced = False
            for start in range(0, len(lines), size):
                if len(attempts) >= a.max_attempts: exhausted = True; break
                candidate = lines[:start] + lines[start+size:]
                source.write_text("".join(candidate), encoding="utf-8")
                if reproduces():
                    lines = candidate; partitions = max(2, partitions-1); reduced = True; break
                source.write_text("".join(lines), encoding="utf-8")
            if exhausted: break
            if not reduced:
                if partitions >= len(lines): break
                partitions = min(len(lines),partitions*2)
        source.write_text("".join(lines), encoding="utf-8")
        if exhausted: break
    final = reproduces()
    (out / "reduction.json").write_text(json.dumps(dict(originalRun=str(original), originalSignature=original_signature,
        attempts=attempts, status="reduced-budget-limited" if exhausted else "line-reduction-complete", finalReproduces=final),indent=2)+"\n")
    return 0 if final else 1


if __name__ == "__main__":
    raise SystemExit(main())
