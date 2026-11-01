#!/usr/bin/env python3
"""Archive the text evidence produced by scripts/differential-check.py.

The differential build tree is dominated by jars, DLLs and object files: a full
three-mode matrix over 14 fixtures is 1.5 GB and 60k files, of which the part that
actually supports a claim in an ADR is under half a megabyte of text. This copies
only that part.

Copies only. Nothing under differential/build is modified or removed, and the
archive is append-only: an existing MANIFEST.json is a refusal, not an overwrite.

    python scripts/archive-differential-evidence.py --label "P1-T1 final matrix"
    python scripts/archive-differential-evidence.py --runs matrix-pre-fix matrix-post-fix
"""

from __future__ import annotations

import argparse
from tool_paths import tool_jar as resolve_tool_jar
import hashlib
import json
import os
import platform
import re
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "differential" / "build"
EVIDENCE_ROOT = ROOT / ".evidence" / "native-optimize"

# Suffixes and names that carry a claim. Everything else in the tree is a
# reproducible build product: the tool jar, the converted jars, the DLL, the
# intermediate classes and the zig object files.
TEXT_PATTERNS = (
    "report.json",
    "*.log",
    "*.normalized.txt",
    "*-select.txt",
    "*-marker.txt",
    "conversion-report.txt",
    "javac.log",
)

# A crash log is the whole point of the S1 finding, so it is kept even though
# .gitignore excludes hs_err_pid*.log from the repository.
CRASH_RE = re.compile(r"^(hs_err_pid|replay_pid)\d+\.log$")

SECRET_RE = re.compile(
    r"BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY"
    r"|-----BEGIN CERTIFICATE-----"
    r"|\bapi[_-]?key\b\s*[:=]\s*\S"
    r"|\bpassword\b\s*[:=]\s*\S",
    re.IGNORECASE,
)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def git(*args: str) -> str:
    r = subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True)
    return r.stdout.strip() if r.returncode == 0 else ""


def collect(runs: list[str]) -> list[Path]:
    out: list[Path] = []
    for run in runs:
        base = BUILD / run
        if not base.is_dir():
            raise SystemExit("no such run directory: %s" % base)
        for path in sorted(base.rglob("*")):
            if not path.is_file():
                continue
            if CRASH_RE.match(path.name) or any(path.match(p) for p in TEXT_PATTERNS):
                out.append(path)
    return out


def scan_secrets(files: list[Path]) -> list[str]:
    hits = []
    for path in files:
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        if SECRET_RE.search(text):
            hits.append(str(path.relative_to(ROOT)))
    return hits


def provenance(runs: list[str]) -> dict:
    """Toolchain facts read out of the runs themselves, not out of the ambient env.

    JAVA_HOME and LIRA_CC describe whoever happens to invoke the archiver, which is
    often a different shell from the one that produced the evidence, so they are
    recorded as null more often than not. Each report.json already carries the JDK
    banner and the sha256 of the tool jar that was actually exercised, which is the
    provenance a reader needs in order to reproduce a verdict.
    """
    javas: dict[str, int] = {}
    per_run = {}
    for run in runs:
        report = BUILD / run / "report.json"
        try:
            d = json.loads(report.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            per_run[run] = {"report": False}
            continue
        jar = d.get("toolJarSha256") or ""
        ver = (d.get("javaVersion") or "").splitlines()
        per_run[run] = {
            "report": True,
            "generatedUtc": d.get("generatedUtc"),
            "modes": d.get("modes"),
            "toolJarSha256": jar,
            "fixtures": len(d.get("fixtures") or []),
        }
        if ver:
            javas[ver[0]] = javas.get(ver[0], 0) + 1
    return {"javaVersions": javas, "runs": per_run}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", default="", help="free-text label recorded in the manifest")
    ap.add_argument("--runs", nargs="*", default=None,
                    help="run directory names under differential/build (default: all)")
    ap.add_argument("--dest", default=None, help="snapshot directory (default under .evidence/)")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    head = git("rev-parse", "HEAD")
    branch = git("rev-parse", "--abbrev-ref", "HEAD")
    if not head:
        raise SystemExit("not a git repository, or git unavailable")

    runs = args.runs or sorted(p.name for p in BUILD.iterdir() if p.is_dir())
    files = collect(runs)
    if not files:
        raise SystemExit("no text evidence found under %s for runs: %s" % (BUILD, ", ".join(runs)))

    secrets = scan_secrets(files)
    if secrets:
        print("refusing to archive: possible key material in %d file(s)" % len(secrets),
              file=sys.stderr)
        for s in secrets[:20]:
            print("  " + s, file=sys.stderr)
        return 2

    stamp = time.strftime("%Y%m%d-%H%M%S")
    dest = Path(args.dest) if args.dest else EVIDENCE_ROOT / ("%s-%s" % (stamp, head[:8]))
    dest = dest.resolve()
    if (dest / "MANIFEST.json").exists():
        raise SystemExit("refusing to overwrite an existing snapshot: %s" % dest)

    tool_jar = resolve_tool_jar("backend")
    total = sum(f.stat().st_size for f in files)
    print("runs       : %s" % ", ".join(runs))
    print("files      : %d (%.1f KB)" % (len(files), total / 1024))
    print("branch     : %s" % branch)
    print("head       : %s" % head)
    print("dest       : %s" % dest)
    if args.dry_run:
        return 0

    payload = dest / "differential"
    manifest_lines = []
    errors = []
    for src in files:
        rel = src.relative_to(ROOT)
        out = payload / rel
        out.parent.mkdir(parents=True, exist_ok=True)
        try:
            out.write_bytes(src.read_bytes())
        except OSError as e:
            errors.append("%s: %s" % (rel, e))
            continue
        manifest_lines.append("%s  %s" % (sha256_file(out), rel.as_posix()))

    # sha256sum -c cannot read CRLF, so the newline is forced rather than left to
    # the platform default. The same bug hit the P0 snapshot.
    (dest / "differential.sha256").write_text("\n".join(manifest_lines) + "\n",
                                              encoding="utf-8", newline="\n")

    (dest / "git").mkdir(parents=True, exist_ok=True)
    (dest / "git" / "head.txt").write_text(head + "\n", encoding="utf-8", newline="\n")
    (dest / "git" / "branch.txt").write_text(branch + "\n", encoding="utf-8", newline="\n")
    (dest / "git" / "log.txt").write_text(
        git("log", "--oneline", "-20") + "\n", encoding="utf-8", newline="\n")
    (dest / "git" / "status.txt").write_text(
        git("status", "--porcelain=v1") + "\n", encoding="utf-8", newline="\n")

    prov = provenance(runs)
    manifest = {
        "schema": "native-optimize-differential/2",
        "createdAt": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "label": args.label,
        "repo": str(ROOT),
        "branch": branch,
        "head": head,
        "runs": runs,
        "fileCount": len(files),
        "bytes": total,
        # The jar on disk right now. It is NOT necessarily the jar that produced every
        # archived run: a matrix spans several builds, so toolJar.sha256 is a claim about
        # the archive moment only, and runProvenance is the per-run truth.
        "toolJar": {
            "repoPath": str(tool_jar.relative_to(ROOT).as_posix()) if tool_jar.exists() else None,
            "sha256": sha256_file(tool_jar) if tool_jar.exists() else None,
        },
        "runProvenance": prov["runs"],
        "javaVersions": prov["javaVersions"],
        "platform": platform.platform(),
        "python": platform.python_version(),
        "javaHome": os.environ.get("JAVA_HOME"),
        "liraCc": os.environ.get("LIRA_CC"),
        "errors": errors,
        "note": ("Text evidence only, copied not moved. Jars, DLLs and object files are "
                 "reproducible from the recorded head plus the tool jar hash and are "
                 "deliberately excluded: a full three-mode matrix is ~1.5 GB, of which "
                 "the part that supports a claim is under 0.5 MB. javaHome and liraCc "
                 "describe the archiving shell and may be null; javaVersions and "
                 "runProvenance are read from the reports and are authoritative."),
    }
    (dest / "MANIFEST.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n",
                                        encoding="utf-8", newline="\n")

    print("archived %d files, %d error(s)" % (len(manifest_lines), len(errors)))
    # The manifest holds repo-relative paths, so it verifies two different trees
    # depending on the working directory. Print both: getting this wrong reports
    # every file as FAILED open or read, which looks like a corrupt archive.
    # as_posix() because a native Windows path is not something Git Bash can cd into.
    print("verify the copy : cd %s && sha256sum -c ../differential.sha256" % payload.as_posix())
    try:
        rel_manifest = dest.relative_to(ROOT).as_posix() + "/differential.sha256"
    except ValueError:
        rel_manifest = (dest / "differential.sha256").resolve().as_posix()
    print("verify the live : cd %s && sha256sum -c %s" % (ROOT.as_posix(), rel_manifest))
    if errors:
        for e in errors[:10]:
            print("  " + e, file=sys.stderr)
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
