"""Exercise discovery refusal, policy/selection codes, native source binding and false receipts."""
import argparse
from tool_paths import backend_command
import importlib.util
import json
import os
from pathlib import Path
import shutil

spec = importlib.util.spec_from_file_location("diff", Path(__file__).with_name("differential-check.py"))
d = importlib.util.module_from_spec(spec); spec.loader.exec_module(d)
ROOT = Path(__file__).resolve().parent.parent


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--matrix", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--java8", type=Path, default=os.environ.get("LIRA_TEST_JAVA8"))
    a = ap.parse_args(); matrix = a.matrix.resolve(); out = a.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    inputs = out / "inputs"; inputs.mkdir()
    shutil.copy2(matrix / "inputs/lira-native.jar", inputs / "tool.jar")
    shutil.copytree(ROOT / "differential/contracts", inputs / "contracts")
    for name in ("check-report-contracts.py", "classfile_inspect.py", "differential-check.py"):
        shutil.copy2(Path(__file__).with_name(name), inputs / name)
    d.TOOL_JAR = inputs / "tool.jar"
    java = str(d.java_exe()); classes = out / "classes"; classes.mkdir()
    source = sorted((inputs / "contracts/src").rglob("*.java"))
    code, text, timeout = d.run([str(d.javac_exe()), "--release", "8", "-encoding", "UTF-8", "-d", str(classes)]
                              + [str(p) for p in source], out, 60)
    d.write_output(out / "javac.log", text)
    assert code == 0 and not timeout
    plain = inputs / "subject.jar"
    assert d.make_jar(classes, plain, "report.Subject", out / "jar.log")[0]
    original = d.sha256(plain); results = []

    def case(name, flags, reason=None, phase=None, infrastructure=False):
        run = out / name; run.mkdir(); output = run / "output.jar"; shutil.copy2(plain, output)
        receipt = run / "capability.json"
        cmd = backend_command(java, d.TOOL_JAR) + ["--in", str(plain), "--out", str(output),
               "--work", str(run / "work"), "--report", str(receipt), "--vm-seed", "20261014"] + flags
        code, text, timeout = d.run(cmd, ROOT, 300); d.write_output(run / "convert.log", text)
        assert not timeout, name
        report = json.loads(receipt.read_text(encoding="utf-8")); assert report["schema"] == "lira-conversion/2"
        if reason or infrastructure:
            assert code != 0 and d.sha256(output) == original, name
            if infrastructure:
                assert report["status"] == "failed" and "reasonCode" not in report, name
            else:
                assert report["status"] == "rejected" and report["phase"] == phase and report["reasonCode"] == reason, name
        else:
            assert code == 0 and report["status"] == "validated-candidate", name
            assert d.sha256(output) == report["artifactSha256"], name
        results.append(dict(case=name, status="passed", exitCode=code, expectedReason=reason,
                            oldOutputPreserved=code != 0, command=cmd))
        print(name, "PASS", flush=True)
        return report, output, receipt

    discovery = ["--vm-annotation", "report.Mark"]
    report, transformed, discovery_receipt = case("discovery", discovery)
    rows = {r["resolved"]: r for r in report["methods"]}
    assert report["requestedCount"] == 0 and report["discoveryCount"] == 4 and report["convertedCount"] == 1
    assert {r["reasonCode"] for r in rows.values() if r["status"] == "rejected"} == {
        "JVM_MONITOR", "INVOKEDYNAMIC", "CALLER_SENSITIVE"}
    assert all(r["selection"] == "discovery" for r in rows.values())
    assert report["vmSemanticsBridges"]
    assert not d.verify_receipt(transformed,discovery_receipt,"java-vm",[])
    false_vm=json.loads(json.dumps(report));false_vm["vmSemanticsBridges"][0]["codeSha256"]="0"*64
    false_vm_path=out/"discovery/false-vm-helper.json";false_vm_path.write_text(json.dumps(false_vm))
    assert any("JVM semantics bridge mismatch" in p for p in d.verify_receipt(transformed,false_vm_path,"java-vm",[]))
    results.append(dict(case="false-vm-helper-hash",status="passed"))
    runtimes = [java] + ([str(a.java8)] if a.java8 else [])
    for index, runtime in enumerate(runtimes):
        for mode, artifact in (("plain", plain), ("vm", transformed)):
            cwd = out / ("runtime-" + str(index) + "-" + mode); cwd.mkdir()
            value = d.run_jar(artifact, "report.Subject", [], [], cwd, 60, cwd / "raw.log", runtime)
            assert value[0] == 0 and not value[2], "discovery execution failed"
            if mode == "plain": baseline = value
            else: assert value == baseline, "discovery runtime mismatch"

    def policy(name, method, minimum="java-vm", backends=None, profile="legacy-validation", digest=original):
        obj = dict(schema="lira-policy/1", inputSha256=digest, profile=profile,
                   regions=[dict(id="required", methods=[method], minimum=minimum,
                                 allowedBackends=backends or ["java-vm", "native-vm"])])
        path = inputs / (name + ".json"); path.write_text(json.dumps(obj), encoding="utf-8"); return path

    ok = "report/Subject#ok#()I"; locked = "report/Subject#locked#()I"
    required = policy("required-discovery", locked)
    missing, _, _ = case("required-discovery", discovery + ["--policy", str(required)], "POLICY_MISSING_COVERAGE", "policy")
    refused = next(r for r in missing["methods"] if r["resolved"] == locked)
    assert refused["reasonCode"] == "JVM_MONITOR" and refused["policyReasonCode"] == "POLICY_MISSING_COVERAGE"
    wrong_hash = policy("wrong-input", ok, digest="0" * 64)
    case("policy-input", discovery + ["--policy", str(wrong_hash)], "POLICY_INPUT_MISMATCH", "policy")
    wrong_backend = policy("wrong-backend", ok, "native", ["legacy-native", "native-vm"])
    case("policy-backend", discovery + ["--policy", str(wrong_backend)], "POLICY_BACKEND_MISMATCH", "policy")
    bad_schema = inputs / "bad-policy.json"; bad_schema.write_text('{"schema":"unknown"}', encoding="utf-8")
    case("policy-schema", discovery + ["--policy", str(bad_schema)], "POLICY_SCHEMA_INVALID", "policy")
    critical = policy("critical", ok, profile="critical")
    case("profile-required", discovery + ["--policy", str(critical)], "PROFILE_REQUIRED", "policy")
    profile_path=inputs/"profile.json";shutil.copy2(inputs/"contracts/profile.json",profile_path)
    invalid_profile=inputs/"invalid-profile.json";invalid_profile.write_text('{"schema":"unknown"}')
    case("profile-schema",discovery+["--policy",str(critical),"--profile",str(invalid_profile)],"PROFILE_SCHEMA_INVALID","policy")
    case("profile-mismatch",discovery+["--policy",str(critical),"--profile",str(profile_path)],"PROFILE_POLICY_MISMATCH","policy")
    critical_profile=json.loads(profile_path.read_text());critical_profile["policyProfile"]="critical"
    critical_profile_path=inputs/"critical-profile.json";critical_profile_path.write_text(json.dumps(critical_profile))
    case("critical-with-contract",discovery+["--policy",str(critical),"--profile",str(critical_profile_path)],"POLICY_BACKEND_MISMATCH","policy")
    valid_policy=policy("valid-profile-policy",ok)
    case("profile-contract-success",discovery+["--policy",str(valid_policy),"--profile",str(profile_path)])
    case("missing-profile-file",discovery+["--policy",str(critical),"--profile",str(inputs/"absent-profile.json")],infrastructure=True)
    for name, content, reason in (("selection-invalid", "bad\n", "SELECTION_IDENTITY_INVALID"),
                                  ("selection-empty", "", "SELECTION_EMPTY"),
                                  ("selection-unmatched", "report/Subject#absent#()I\n", "SELECTION_UNMATCHED")):
        selection = inputs / (name + ".txt"); selection.write_text(content, encoding="utf-8")
        case(name, ["--vm-select", str(selection)], reason, "selection")
    case("missing-policy-file", discovery + ["--policy", str(inputs / "does-not-exist.json")], infrastructure=True)
    case("missing-selection-file", ["--vm-select", str(inputs / "does-not-exist.txt")], infrastructure=True)

    # Start Native with one explicit application marker, keeping the runtime-auto denominator separate.
    run = out / "runtime-auto"; run.mkdir(); work = run / "work"; work.mkdir()
    plain_super = inputs / "super-retarget.jar"; shutil.copy2(matrix / "super-retarget/plain.jar", plain_super)
    selections = [line for line in (matrix / "super-retarget/vm-select.txt").read_text().splitlines() if line and not line.startswith("#")]
    vm_select = inputs / "vm-select.txt"; vm_select.write_text("\n".join(selections) + "\n")
    marker = inputs / "native-marker.txt"; marker.write_text(selections[0] + "\n")
    output = run / "combined.jar"
    passed, error, _ = d.convert("vm-native", plain_super, output, work, vm_select, 20261012, run / "convert.log", marker)
    assert passed is True, error
    receipts = list(work.glob("run-*/capability-report.json")); stages = list(work.glob("run-*/vm-stage.jar"))
    assert len(receipts) == len(stages) == 1
    receipt, stage = receipts[0], stages[0]; data = json.loads(receipt.read_text(encoding="utf-8"))
    assert data["schema"] == "lira-conversion/2" and data["autoRuntimeMethods"] and data["nativeSemanticsBridges"]
    assert not d.verify_receipt(output, receipt, "java-vm", selections)
    assert not d.verify_receipt(output, receipt, "legacy-native", [selections[0]], native_input=stage)
    assert any(r["originIdentity"].startswith("net/allenpixel/obfuscator/vmrt/VM#run#") and r["reasonCode"] == "SIGNATURE_POLYMORPHIC"
               for r in data["autoRuntimeMethods"] if r["status"] == "rejected")
    for index, runtime in enumerate(runtimes):
        baseline = None
        for mode, artifact in (("plain", plain_super), ("combined", output)):
            cwd = run / ("java-" + str(index) + "-" + mode); cwd.mkdir()
            value = d.run_jar(artifact, "diff.SuperRetarget", [], [], cwd, 90, cwd / "raw.log", runtime)
            assert value[0] == 0 and not value[2], "runtime-auto execution failed"
            if baseline is None: baseline = value
            else: assert value == baseline, "runtime-auto execution mismatch"
    results.append(dict(case="auto-runtime-origin-and-binding", status="passed", methods=len(data["autoRuntimeMethods"])))

    def false_receipt(name, change):
        bad = json.loads(json.dumps(data)); change(bad)
        path = run / (name + ".json"); path.write_text(json.dumps(bad), encoding="utf-8")
        problems = d.verify_receipt(output, path, "legacy-native", [selections[0]], native_input=stage)
        assert problems, "false receipt accepted: " + name
        results.append(dict(case=name, status="passed", verifierProblems=problems))
        print(name, "PASS", flush=True)

    false_receipt("false-helper-hash", lambda r: r["nativeSemanticsBridges"][0].update(codeSha256="0" * 64))
    false_receipt("false-input-hash", lambda r: r.update(nativePassInputSha256="0" * 64))
    false_receipt("false-class-binding", lambda r: r["autoRuntimeMethods"][0].update(inputClassSha256="0" * 64))
    false_receipt("false-origin", lambda r: r["autoRuntimeMethods"][0].update(originIdentity="net/allenpixel/obfuscator/vmrt/Unknown#m#()V"))
    rejected = next(i for i, r in enumerate(data["autoRuntimeMethods"]) if r["status"] == "rejected" and r["reasonCode"] == "SIGNATURE_POLYMORPHIC")
    false_receipt("false-auto-conversion", lambda r: r["autoRuntimeMethods"][rejected].update(status="converted", converted=True))
    result = dict(schema="lira-report-contract-check/1", cases=results, runtimePaths=runtimes,
                  toolSha256=d.sha256(d.TOOL_JAR), artifacts={p.relative_to(out).as_posix():d.sha256(p)
                  for p in out.rglob("*") if p.is_file() and not any(x in p.parts for x in ("zig-cache", ".zig-cache"))})
    (out / "report.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print("Report contract cases passed:", len(results))


if __name__ == "__main__": main()
