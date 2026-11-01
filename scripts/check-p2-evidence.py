"""Validate P2 matrix denominators, identities and packed adapter receipts."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import zipfile
from classfile_inspect import methods, sha, verify_receipt

MODES = ("vm", "native", "vm-native")


def digest(path):
    with Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def bound_file(root, name, expected):
    relative = PurePosixPath(name)
    if not expected or "\\" in name or ":" in name or relative.is_absolute() or ".." in relative.parts:
        raise ValueError("invalid artifact binding: " + name)
    path = (root / name).resolve()
    path.relative_to(root.resolve())
    if not path.is_file() or digest(path) != expected:
        raise ValueError("artifact missing or changed: " + name)
    return path


def known_oracle_mismatch(rows, modes=MODES):
    bad = [row for row in rows if row.get("status") not in
           ("match", "expected-reject-no-runtime-artifact", "not-selected-no-runtime-artifact")]
    return (len(bad) == len(modes) + 1 and {r.get("mode") for r in bad} == {"plain", *modes}
            and all(r.get("fixture") == "error-observation" and r.get("status") == "oracle-mismatch" for r in bad))


def validate_capability(report, frame_mode, invoke_mode, field_mode):
    problems = []
    totals = Counter(sites=0, typed=0, legacy=0, invoke=0, field=0, typedInvoke=0, typedField=0)
    for key, expected in (("vmRuntimeAbi", 1), ("vmRuntimeGenerator", "lira-vm/2"),
                          ("vmSiteLayout", 1), ("vmFrameLayout", 1), ("vmArenaClearPolicy", 1),
                          ("vmFrameMode", frame_mode)):
        if report.get(key) != expected:
            problems.append(key + " does not match the requested contract")
    for key, expected in (("vmInvokeMode", invoke_mode), ("vmFieldMode", field_mode)):
        applied = report.get(key)
        if applied == "legacy-resolved-handles":
            applied = "legacy"
        if applied != expected:
            problems.append(key + " does not match the requested mode")
    frames = [name for name, origin in report.get("vmRuntimeOrigins", {}).items()
              if origin == "net/allenpixel/obfuscator/vmrt/Frame"]
    if len(frames) != 1:
        problems.append("exactly one injected Frame identity is required")
    descriptor = "(L" + frames[0] + ";)V" if len(frames) == 1 else None
    seen = set()
    features = 1
    rows = report.get("vmSites")
    if not isinstance(rows, list):
        return problems + ["missing site rows"], totals
    for row in rows:
        identity = (row.get("method"), row.get("siteId"))
        if identity in seen:
            problems.append("duplicate site " + str(identity))
        seen.add(identity)
        site = str(identity)
        if type(row.get("siteId")) is not int or row["siteId"] < 0 or row["siteId"] != row.get("originalPc"):
            problems.append(site + ": invalid original PC")
        opcode = row.get("opcode")
        if type(opcode) is not int or not 0xB2 <= opcode <= 0xB9:
            problems.append(site + ": invalid JVM opcode")
            continue
        invoke = opcode >= 0xB6
        mode = invoke_mode if invoke else field_mode
        family = "invoke" if invoke else "field"
        totals["sites"] += 1
        totals[family] += 1
        route = row.get("route")
        if not row.get("routeReason"):
            problems.append(site + ": missing route reason")
        if route == "typed":
            totals["typed"] += 1
            totals["typedInvoke" if invoke else "typedField"] += 1
            features |= 2 if invoke else 4
            if mode == "legacy":
                problems.append(site + ": legacy mode emitted a typed site")
            if row.get("vmOpcode") != (159 if invoke else 160):
                problems.append(site + ": typed opcode family mismatch")
            if (not re.fullmatch(r"[A-Za-z_$][A-Za-z0-9_$]*", row.get("adapterName") or "")
                    or row.get("adapterDesc") != descriptor
                    or not re.fullmatch(r"[0-9a-f]{64}", row.get("adapterBodyHash") or "")):
                problems.append(site + ": invalid adapter identity")
        elif route == "legacy":
            totals["legacy"] += 1
            if mode == "typed-required":
                problems.append(site + ": typed-required fell back to legacy")
            if any(row.get(k) is not None for k in ("adapterName", "adapterDesc", "adapterBodyHash")):
                problems.append(site + ": legacy site carries an adapter")
        else:
            problems.append(site + ": invalid successful route")
        if opcode not in (0xB2, 0xB3, 0xB8) and (not row.get("receiverType") or not row.get("receiverBasis")):
            problems.append(site + ": missing receiver decision")
    if report.get("vmRuntimeFeatures") != features:
        problems.append("pool feature mask does not match actual typed families")
    expected_counts = {"vmRequestedSiteCount": totals["sites"], "vmTypedSiteCount": totals["typed"],
                       "vmLegacySiteCount": totals["legacy"], "vmRefusedSiteCount": 0,
                       "vmInvokeSiteCount": totals["invoke"], "vmFieldSiteCount": totals["field"],
                       "vmTypedInvokeSiteCount": totals["typedInvoke"], "vmTypedFieldSiteCount": totals["typedField"]}
    for key, expected in expected_counts.items():
        if report.get(key) != expected:
            problems.append(key + ": denominator mismatch")
    return problems, totals


def check_matrix(root, tool_sha=None, expected_fixtures=None, expected_modes=MODES):
    root = Path(root).resolve()
    report = read_json(root / "report.json")
    problems, cells, totals, native = [], Counter(), Counter(), []
    if report.get("schemaVersion") != 3:
        raise ValueError("schema-3 differential report required")
    if tuple(expected_modes) not in (MODES, ("vm",)):
        raise ValueError("unsupported qualification backend scope")
    if report.get("modes") != list(expected_modes):
        problems.append("backend denominator differs from the declared qualification scope")
    if report.get("source", {}).get("status") != "" or report.get("toolBuild", {}).get("dirtyStatus") != "":
        problems.append("qualification requires clean run and build sources")
    if tool_sha is not None and report.get("toolJarSha256") != tool_sha:
        problems.append("different frozen tool identity")
    hashes = report["artifacts"]
    for name, expected in hashes.items():
        try:
            bound_file(root, name, expected)
        except (OSError, ValueError) as error:
            problems.append(str(error))
    tool = bound_file(root, "inputs/lira-native.jar", report["toolJarSha256"])
    with zipfile.ZipFile(tool) as jar:
        provenance = json.loads(jar.read("nativetool/build-provenance.json"))
    if provenance != report.get("toolBuild"):
        problems.append("recorded provenance differs from the frozen jar")
    manifest_path = bound_file(root, "inputs/fixtures.json", hashes.get("inputs/fixtures.json"))
    manifest = {fx["id"]: fx for fx in read_json(manifest_path)["fixtures"]}
    seen = set()
    for fixture in report["fixtures"]:
        fid = fixture["id"]
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]*", fid) or fid in seen or fid not in manifest:
            raise ValueError("unsafe, duplicate or undeclared fixture: " + fid)
        seen.add(fid)
        if fixture.get("status") != "match" or fixture.get("oracle", {}).get("valid") is not True:
            problems.append(fid + ": incomplete fixture/oracle")
        fx = manifest[fid]
        for mode in expected_modes:
            state = fixture.get("modes", {}).get(mode, {})
            status = state.get("status", "missing")
            cells[status] += 1
            identities = fx.get("vmSelect") if mode == "vm" else fx.get("vmNativeSelect", fx.get("nativeSelect")) if mode == "vm-native" else fx.get("nativeSelect")
            expected = fx.get("expect", {}).get(mode, "match" if identities else "skip")
            if status != expected:
                problems.append(fid + "/" + mode + ": outcome differs from fixture contract")
            if status != "match":
                if status == "reject":
                    receipts = list((root / fid).glob(mode + "-work/run-*/capability-report.json"))
                    if len(receipts) != 1 or read_json(receipts[0]).get("status") != "rejected":
                        problems.append(fid + "/" + mode + ": rejection receipt missing")
                    elif not any(r.get("reasonCode") == fx.get("rejectCodes", {}).get(mode)
                                 and r.get("status") == "rejected" for r in read_json(receipts[0]).get("methods", [])):
                        problems.append(fid + "/" + mode + ": rejection capability differs")
                continue
            receipts = list((root / fid).glob(mode + "-work/run-*/capability-report.json"))
            if len(receipts) != 1:
                problems.append(fid + "/" + mode + ": exactly one receipt required")
                continue
            receipt = receipts[0]
            bound_file(root, receipt.relative_to(root).as_posix(), hashes.get(receipt.relative_to(root).as_posix()))
            artifact = bound_file(root, fid + "/" + mode + ".jar", hashes.get(fid + "/" + mode + ".jar"))
            capability = read_json(receipt)
            if state.get("coverage", {}).get("complete") is not True:
                problems.append(fid + "/" + mode + ": incomplete selection")
            if mode != "native":
                problems.extend(fid + "/" + mode + ": " + p for p in verify_receipt(artifact, receipt, "java-vm", identities))
                found, counts = validate_capability(capability, report["vmFrameMode"], report["vmInvokeMode"], report["vmFieldMode"])
                problems.extend(fid + "/" + mode + ": " + p for p in found)
                totals.update(counts)
                with zipfile.ZipFile(artifact) as jar:
                    cache = {}
                    for row in capability["vmSites"]:
                        if row.get("route") != "typed":
                            continue
                        owner = row["method"].split("#")[0]
                        if owner not in cache:
                            cache[owner] = methods(jar.read(owner + ".class"))
                        member = cache[owner].get((row["adapterName"], row["adapterDesc"]))
                        if (member is None or member["code"] is None or member["flags"] & 0x100
                                or member["flags"] & 0x1008 != 0x1008 or sha(member["code"]) != row["adapterBodyHash"]):
                            problems.append(fid + "/" + mode + ": packed adapter body/flags mismatch")
                    for renamed in capability["vmRuntimeOrigins"]:
                        data = jar.read(renamed + ".class")
                        if int.from_bytes(data[6:8], "big") != 52:
                            problems.append(fid + ": injected runtime is not Java 8")
            if mode in ("native", "vm-native"):
                native_input = root / fid / "plain.jar" if mode == "native" else receipt.parent / "vm-stage.jar"
                native_ids = identities if mode == "native" else fx.get("nativeRuntimeSelect") or fx.get("nativeSelect")
                problems.extend(fid + "/" + mode + ": " + p for p in verify_receipt(artifact, receipt, "legacy-native", native_ids, native_input))
                native.append(dict(fixture=fid, mode=mode, methods=capability.get("autoRuntimeMethods", [])))
    expected_ids = set(expected_fixtures) if expected_fixtures is not None else set(manifest)
    if seen != expected_ids:
        problems.append("fixture denominator differs: missing=" + str(sorted(expected_ids - seen)) + ", extra=" + str(sorted(seen - expected_ids)))
    return dict(schema="native-opt-p2-evidence/1", status="passed" if not problems else "failed",
                backends=list(expected_modes),
                sourceReportSha256=digest(root / "report.json"), toolSha256=report["toolJarSha256"],
                frameMode=report["vmFrameMode"], invokeMode=report["vmInvokeMode"], fieldMode=report["vmFieldMode"],
                denominators=dict(fixtures=len(seen), cells=sum(cells.values()), executionMatch=cells["match"],
                                  expectedReject=cells["reject"], notSelected=cells["skip"],
                                  failedCells=sum(v for k, v in cells.items() if k not in ("match", "reject", "skip"))),
                typedSiteCoverage=dict(totals), nativeCoverage=native, problems=problems)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--run", type=Path, required=True)
    parser.add_argument("--tool-sha256")
    parser.add_argument("--fixtures", default="")
    parser.add_argument("--backends", choices=("vm", "vm,native,vm-native"), default="vm,native,vm-native")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if args.out.exists():
        parser.error("refusing to overwrite an evidence report")
    try:
        report = check_matrix(args.run, args.tool_sha256, args.fixtures.split(",") if args.fixtures else None,
                              tuple(args.backends.split(",")))
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
        report = dict(schema="native-opt-p2-evidence/1", status="failed", problems=[str(error)])
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with args.out.open("x", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    return 0 if report["status"] == "passed" else 1


if __name__ == "__main__":
    raise SystemExit(main())
