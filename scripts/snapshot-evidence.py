#!/usr/bin/env python3
"""Snapshot working-tree state, untracked evidence and toolchain identity.

The native-optimize plan requires every milestone to keep a reproducible record
of what the tree looked like, including files that live in ignored build
directories and would be destroyed by ``gradle clean``. This script writes that
record under ``.evidence/`` so it survives a build clean but stays out of git.

Nothing here deletes or modifies sources; it only reads and copies.

Usage:
    python scripts/snapshot-evidence.py [--label TEXT] [--dest DIR] [--dry-run]
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import shutil
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

CHUNK = 1 << 20
EVIDENCE_ROOT = ".evidence"

# Ignored directories that hold evidence a `gradle clean` would remove.
DEFAULT_FROZEN = ("benchmark/build/results",)

# Re-downloadable toolchain: record identity, do not copy hundreds of megabytes.
TOOLCHAIN_HASH_TARGETS = (
    ".tools/downloads/zig-0.15.2.zip",
    ".tools/zig-x86_64-windows-0.15.2/zig.exe",
)


def run_git(repo: Path, *args: str) -> str:
    proc = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        check=False,
    )
    if proc.returncode != 0:
        raise SystemExit(
            f"git {' '.join(args)} failed ({proc.returncode}): "
            f"{proc.stderr.decode('utf-8', 'replace')}"
        )
    return proc.stdout.decode("utf-8", "replace")


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(CHUNK), b""):
            digest.update(block)
    return digest.hexdigest()


def untracked_files(repo: Path) -> list[str]:
    lines = run_git(repo, "status", "--porcelain=v1", "-uall").splitlines()
    paths = []
    for line in lines:
        if not line.startswith("?? "):
            continue
        rel = line[3:].strip()
        # git quotes paths containing unusual characters; refuse to guess.
        if rel.startswith('"') and rel.endswith('"'):
            rel = rel[1:-1].encode("utf-8").decode("unicode_escape")
        if rel.startswith(EVIDENCE_ROOT + "/") or rel == EVIDENCE_ROOT:
            continue
        paths.append(rel)
    return sorted(paths)


def copy_tree_with_hashes(
    repo: Path,
    rel_sources: list[str],
    dest_root: Path,
    manifest_name: str,
    dry_run: bool,
) -> tuple[list[dict], list[str]]:
    records: list[dict] = []
    errors: list[str] = []
    for rel in rel_sources:
        src = repo / rel
        if not src.exists():
            errors.append(f"missing: {rel}")
            continue
        if src.is_dir():
            for child in sorted(src.rglob("*")):
                if child.is_file():
                    records.append(
                        _copy_one(repo, child.relative_to(repo).as_posix(), dest_root, dry_run, errors)
                    )
            continue
        records.append(_copy_one(repo, rel, dest_root, dry_run, errors))
    records = [r for r in records if r]
    if not dry_run:
        dest_root.parent.mkdir(parents=True, exist_ok=True)
        lines = [f"{r['sha256']}  {r['repo_path']}" for r in records]
        (dest_root.parent / manifest_name).write_text("\n".join(lines) + "\n", encoding="utf-8")
    return records, errors


def _copy_one(repo: Path, rel: str, dest_root: Path, dry_run: bool, errors: list[str]) -> dict | None:
    src = repo / rel
    dest = dest_root / rel
    try:
        digest = sha256_file(src)
        size = src.stat().st_size
    except OSError as exc:
        errors.append(f"unreadable: {rel}: {exc}")
        return None
    if not dry_run:
        try:
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dest)
        except OSError as exc:
            errors.append(f"copy failed: {rel}: {exc}")
            return None
    return {
        "repo_path": rel,
        "absolute_source": str(src),
        "sha256": digest,
        "bytes": size,
    }


def record_toolchain(repo: Path, dest: Path, dry_run: bool) -> dict:
    info: dict[str, object] = {
        "platform": platform.platform(),
        "python": sys.version.split()[0],
    }

    java_home = os.environ.get("FACET_JAVA_HOME")
    jdk_roots = []
    jdks_dir = Path.home() / ".jdks"
    if jdks_dir.is_dir():
        for child in sorted(jdks_dir.iterdir()):
            release = child / "release"
            if release.is_file():
                text = release.read_text(encoding="utf-8", errors="replace")
                version = next(
                    (
                        line.split("=", 1)[1].strip().strip('"')
                        for line in text.splitlines()
                        if line.startswith("JAVA_VERSION=")
                    ),
                    "unknown",
                )
                jdk_roots.append({"path": str(child), "java_version": version})
    info["facets_java_home_env"] = java_home
    info["jdks"] = jdk_roots

    hashes = []
    for rel in TOOLCHAIN_HASH_TARGETS:
        candidate = repo / rel
        if candidate.is_file():
            hashes.append(
                {"repo_path": rel, "sha256": sha256_file(candidate), "bytes": candidate.stat().st_size}
            )
        else:
            hashes.append({"repo_path": rel, "sha256": None, "note": "not present"})
    info["hashed_tools"] = hashes
    info["zig_pinned_sha256"] = "3a0ed1e8799a2f8ce2a6e6290a9ff22e6906f8227865911fb7ddedc3cc14cb0c"
    info["zig_download_url"] = "https://ziglang.org/download/0.15.2/zig-x86_64-windows-0.15.2.zip"
    info["gradle_distribution"] = "https://services.gradle.org/distributions/gradle-8.14.5-bin.zip"

    if not dry_run:
        dest.mkdir(parents=True, exist_ok=True)
        (dest / "toolchain.json").write_text(
            json.dumps(info, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )
    return info


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", default=None, help="repository root (default: parent of scripts/)")
    parser.add_argument("--dest", default=None, help="snapshot directory (default under .evidence/)")
    parser.add_argument("--label", default="", help="free-text label recorded in the manifest")
    parser.add_argument(
        "--frozen",
        action="append",
        default=None,
        help="repo-relative directory of ignored evidence to preserve (repeatable)",
    )
    parser.add_argument("--dry-run", action="store_true", help="report what would be copied")
    args = parser.parse_args()

    repo = Path(args.repo).resolve() if args.repo else Path(__file__).resolve().parent.parent
    if not (repo / ".git").exists():
        raise SystemExit(f"not a git repository: {repo}")

    head = run_git(repo, "rev-parse", "HEAD").strip()
    branch = run_git(repo, "branch", "--show-current").strip() or "(detached)"
    stamp = datetime.now(timezone.utc).astimezone().strftime("%Y%m%d-%H%M%S")

    if args.dest:
        dest = Path(args.dest).resolve()
    else:
        dest = repo / EVIDENCE_ROOT / "native-optimize" / f"{stamp}-{head[:8]}"

    frozen_roots = tuple(args.frozen) if args.frozen else DEFAULT_FROZEN

    print(f"repository : {repo}")
    print(f"branch     : {branch}")
    print(f"HEAD       : {head}")
    print(f"snapshot   : {dest}")
    print(f"frozen     : {', '.join(frozen_roots)}")
    if args.dry_run:
        print("mode       : dry run (nothing written)")

    errors: list[str] = []

    untracked = untracked_files(repo)
    untracked_records, untracked_errors = copy_tree_with_hashes(
        repo, untracked, dest / "untracked", "untracked.sha256", args.dry_run
    )
    errors.extend(untracked_errors)
    print(f"untracked  : {len(untracked_records)} files copied")

    frozen_records: list[dict] = []
    for root in frozen_roots:
        source = repo / root
        if not source.exists():
            errors.append(f"frozen root missing: {root}")
            continue
        records, root_errors = copy_tree_with_hashes(
            repo, [root], dest / "frozen", "frozen.sha256", args.dry_run
        )
        frozen_records.extend(records)
        errors.extend(root_errors)
    print(f"frozen     : {len(frozen_records)} files copied")

    if not args.dry_run:
        git_dir = dest / "git"
        git_dir.mkdir(parents=True, exist_ok=True)
        (git_dir / "branch.txt").write_text(branch + "\n", encoding="utf-8")
        (git_dir / "head.txt").write_text(head + "\n", encoding="utf-8")
        (git_dir / "status.txt").write_text(
            run_git(repo, "status", "--porcelain=v1", "-uall"), encoding="utf-8"
        )
        (git_dir / "log.txt").write_text(run_git(repo, "log", "--oneline", "-20"), encoding="utf-8")
        # --binary keeps the diff able to restore tracked binary edits.
        with (git_dir / "tracked.diff").open("wb") as handle:
            subprocess.run(
                ["git", "-C", str(repo), "diff", "--binary"], stdout=handle, check=True
            )
        with (git_dir / "staged.diff").open("wb") as handle:
            subprocess.run(
                ["git", "-C", str(repo), "diff", "--cached", "--binary"], stdout=handle, check=True
            )

    toolchain = record_toolchain(repo, dest / "toolchain", args.dry_run)

    manifest = {
        "schema": "native-optimize-snapshot/1",
        "createdAt": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "label": args.label,
        "repo": str(repo),
        "branch": branch,
        "head": head,
        "untrackedFileCount": len(untracked_records),
        "frozenFileCount": len(frozen_records),
        "frozenRoots": list(frozen_roots),
        "toolchain": toolchain,
        "errors": errors,
        "note": (
            "Copies only; no source was modified or deleted. The archive lives under "
            ".evidence/ so `gradle clean` cannot remove it, and is git-ignored so "
            "binaries stay out of history."
        ),
    }
    if not args.dry_run:
        dest.mkdir(parents=True, exist_ok=True)
        (dest / "MANIFEST.json").write_text(
            json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
        )

    if errors:
        print(f"\n{len(errors)} problem(s):")
        for item in errors:
            print(f"  - {item}")
        return 1
    print("\nSnapshot complete.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
