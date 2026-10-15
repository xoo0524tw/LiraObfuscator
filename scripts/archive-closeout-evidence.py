"""Copy precise closeout evidence and hashes to a new archive, without modifying sources."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent.parent
SUFFIXES = {".jar", ".dll", ".so", ".dylib", ".bin", ".class", ".exe", ".tar", ".zip",
            ".json", ".log", ".txt", ".md", ".csv", ".tsv", ".java", ".py", ".ps1", ".c", ".h", ".patch", ".gradle", ".png", ".properties"}
SECRET = re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----|-----BEGIN CERTIFICATE-----|\b(?:api[_-]?key|password)\b[\"']?\s*[:=]\s*[\"']?[^\s\"',}]+", re.I)
MAPPING_FIELD = re.compile(r"\t\t(?:private|protected|public) (?:(?:static|final|volatile|transient) )*[A-Za-z_$][A-Za-z0-9_.$]*(?:\[\])* (?:apiKey|password)\t=>\t[A-Za-z_$][A-Za-z0-9_$]*")


def sha(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024*1024), b""): h.update(block)
    return h.hexdigest()


def collect(base):
    for directory, dirs, names in os.walk(base):
        relative = Path(directory).relative_to(base)
        dirs[:] = [d for d in dirs if d not in {"zig-cache", ".zig-cache", ".git", "closeout-doc-drafts"}]
        if relative.parts and relative.parts[0] == "product-20261014" and relative.parts[-1] == "source":
            dirs[:] = []; continue  # source.tar binds tracked sources; keep private generated build trees out.
        if relative.name == "game": dirs[:] = [d for d in dirs if d in {"logs", "crash-reports", "screenshots"}]; continue
        for name in sorted(names):
            p = Path(directory)/name
            if p.suffix.lower() not in SUFFIXES: continue
            # Product jars/DLLs are sufficient to reproduce execution. Do not publish generated key-bearing C.
            if relative.parts and relative.parts[0].startswith("product-matrix") and name == "jnic_data.c": continue
            yield p


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--source", type=Path, default=ROOT/".evidence/native-optimize")
    ap.add_argument("--out", type=Path, required=True)
    a = ap.parse_args(); source = a.source.resolve(); output = a.out.resolve()
    if output == source or source in output.parents: raise SystemExit("archive must be outside its source")
    if output.exists(): raise SystemExit("refusing to overwrite archive")
    files = list(collect(source))
    output.mkdir(parents=True, exist_ok=False)
    records, hits = [], []
    for p in files:
        relative = p.relative_to(source); destination = output/"payload"/relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        before = sha(p); shutil.copy2(p, destination)
        if before != sha(destination) or before != sha(p): raise RuntimeError("source/copy changed: "+str(p))
        records.append(dict(source=str(p), path=(Path("payload")/relative).as_posix(), bytes=p.stat().st_size, sha256=before))
    # Store the versioned conclusions alongside the original runs.
    for base in [ROOT/"docs/Native-Optimize-Project", ROOT/"benchmark/results/2026-10-14", ROOT/"benchmark/results/2026-10-15"]:
        for p in base.rglob("*"):
            if not p.is_file(): continue
            relative = Path("documents")/p.relative_to(ROOT); destination = output/relative
            destination.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(p,destination)
            records.append(dict(source=str(p),path=relative.as_posix(),bytes=p.stat().st_size,sha256=sha(p)))
    archive_script = output/"archive-closeout-evidence.py"; shutil.copy2(Path(__file__),archive_script)
    records.append(dict(source=str(Path(__file__).resolve()),path=archive_script.name,bytes=archive_script.stat().st_size,sha256=sha(archive_script)))
    skipped, mapping_fields = [], []
    for row in records:
        p = output/row["path"]
        if p.suffix not in {".json", ".log", ".md", ".txt"}: continue
        if p.stat().st_size >= 8*1024*1024: skipped.append(row["path"]); continue
        for number, line in enumerate(p.read_text(encoding="utf-8-sig", errors="replace").splitlines(), 1):
            if not SECRET.search(line): continue
            # A complete Facet member declaration followed by a renamed Java identifier is
            # mapping metadata, not an assigned credential. Keep every classification visible.
            if p.name == "mapping.txt" and MAPPING_FIELD.fullmatch(line):
                mapping_fields.append(dict(path=row["path"], line=number, sha256=row["sha256"],
                                           classification="field declaration -> renamed identifier; no assigned value"))
            elif row["path"] not in hits: hits.append(row["path"])
    git = subprocess.run(["git","rev-parse","HEAD"],cwd=ROOT,stdout=subprocess.PIPE,check=True).stdout.decode().strip()
    manifest = dict(schema="native-opt-closeout-archive/4", sourceHead=git, sourceRoot=str(source), files=records,
                    secretPatternHits=hits, mappingMetadataMatches=mapping_fields, secretScanSkippedLargeFiles=skipped, omitted=["Zig caches", "product source build tree (source.tar retained)", "product generated jnic_data.c", "sanitized game data except logs/crash reports"],
                    historicalLimitations=["Original archives are retained, not rewritten.", "Historical dac4c1c6b7aa and dirty development jars do not imply a reconstructible single source checkout; exact saved tool jars take precedence.", "Only the historical 2026-10-14 measurement tool fc36978f and that day's checkpoint ab2adc65 differ solely in provenance. This does not describe the 2026-10-15 runtime."])
    (output/"MANIFEST.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
    # Verify both ends once more after the complete copy, rather than trusting copy return codes.
    for row in records:
        if sha(Path(row["source"])) != row["sha256"] or sha(output/row["path"]) != row["sha256"]:
            raise RuntimeError("final archive verification failed: "+row["path"])
    result = dict(archive=str(output), files=len(records), bytes=sum(r["bytes"] for r in records),
                  sourceAndCopyHashMismatches=0, secretPatternHits=hits, mappingMetadataMatches=mapping_fields,
                  secretScanSkippedLargeFiles=skipped, manifestSha256=sha(output/"MANIFEST.json"))
    (output/"VERIFICATION.json").write_text(json.dumps(result,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(result))
    return 0 if not hits else 1


if __name__ == "__main__": raise SystemExit(main())
