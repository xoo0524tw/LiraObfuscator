"""Verify new packaged identities and bounded source cleanup against a frozen baseline."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parent.parent
PREFIX = "net/allenpixel/obfuscator/"
HISTORICAL = ("docs/Native-Optimize-Project/", "docs/history/", "scripts/history/", "benchmark/results/")
RECORDS = {"docs/Lira-Rebrand/PLAN.md"}


def manifest(jar):
    raw = jar.read("META-INF/MANIFEST.MF").decode("utf-8").replace("\r\n ", "")
    return dict(line.split(": ", 1) for line in raw.splitlines() if ": " in line)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("frontend", "backend", "baseline-frontend", "out"):
        parser.add_argument("--" + key, type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=False)
    with zipfile.ZipFile(args.baseline_frontend) as baseline:
        old_name = manifest(baseline)["Main-Class"].rsplit(".", 1)[-1]
    old_token = re.compile(re.escape(old_name), re.I)
    old_bytes = re.compile(re.escape(old_name.encode("ascii")), re.I)
    artifacts = []
    for role, path, main_class in (
            ("frontend", args.frontend, "net.allenpixel.obfuscator.Lira"),
            ("backend", args.backend, "net.allenpixel.obfuscator.nativetool.Main")):
        own_classes = 0
        with zipfile.ZipFile(path) as jar:
            identity = manifest(jar)
            assert identity["Main-Class"] == main_class, identity
            assert identity["Implementation-Version"] == "1.0.0", identity
            for entry in jar.infolist():
                assert not old_token.search(entry.filename), entry.filename
                if entry.filename.endswith(".class"):
                    data = jar.read(entry)
                    if entry.filename.startswith("net/allenpixel/"):
                        assert entry.filename.startswith(PREFIX), entry.filename
                        own_classes += 1
                        assert not old_bytes.search(data), entry.filename
                    if "loader-classes/net/allenpixel/" in entry.filename:
                        assert "loader-classes/" + PREFIX in entry.filename, entry.filename
                        assert not old_bytes.search(data), entry.filename
                elif not entry.is_dir():
                    assert not old_bytes.search(jar.read(entry)), entry.filename
            if role == "backend":
                provenance = json.loads(jar.read("nativetool/build-provenance.json"))
                assert provenance["schema"] == "lira-tool-build/1"
                assert provenance["dirtyStatus"] == "", "Final tool was built from a dirty worktree"
        artifacts.append(dict(role=role, path=str(path.resolve()), ownClasses=own_classes,
                              sha256=hashlib.sha256(path.read_bytes()).hexdigest(), manifest=identity))

    names = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode().split("\0")
    names += subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard", "-z"], cwd=ROOT).decode().split("\0")
    scanned = 0
    for name in sorted(set(names)):
        if not name or name.startswith(HISTORICAL) or name in RECORDS:
            continue
        path = ROOT / name
        if not path.is_file():
            continue
        assert not old_token.search(name), name
        data = path.read_bytes()
        if b"\0" in data:
            continue
        try:
            text = data.decode("utf-8-sig")
        except UnicodeDecodeError:
            continue
        assert not old_token.search(text), name
        scanned += 1
    result = dict(schema="lira-branding-check/1", status="passed", sourceFilesScanned=scanned,
                  historicalPrefixes=HISTORICAL, migrationRecords=sorted(RECORDS), artifacts=artifacts)
    (args.out / "report.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
