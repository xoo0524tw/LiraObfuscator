"""Fail-closed oracle regressions, including a full harness run with injected converter faults."""
import importlib.util
import json
import os
from pathlib import Path
import shutil
import sys
import tempfile
import unittest
import zipfile
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("differential", Path(__file__).with_name("differential-check.py"))
d = importlib.util.module_from_spec(spec)
spec.loader.exec_module(d)


class HarnessCheck(unittest.TestCase):
    def test_independent_vm_modes_are_forwarded_and_acknowledged(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            artifact = root / "out.jar"
            artifact.write_bytes(b"candidate")
            output = "frame-mode ARENA, invoke-mode typed-auto, field-mode typed-required, mode legacy"
            with patch.object(d, "VM_FRAME_MODE", "arena"), \
                 patch.object(d, "VM_INVOKE_MODE", "typed-auto"), \
                 patch.object(d, "VM_FIELD_MODE", "typed-required"), \
                 patch.object(d, "NATIVE_MODE", "legacy"), \
                 patch.object(d, "java_exe", return_value=Path("java")), \
                 patch.dict(os.environ, {"LIRA_CC": "zig"}):
                for mode in ("vm", "vm-native"):
                    with patch.object(d, "run", return_value=(0, output, False)) as execute:
                        self.assertTrue(d.convert(mode, root / "plain.jar", artifact, root,
                                                  root / "select.txt", 42, root / "convert.log")[0])
                        command = execute.call_args.args[0]
                        for flag, value in (("frame", "arena"), ("invoke", "typed-auto"),
                                            ("field", "typed-required")):
                            self.assertEqual(command[command.index("--vm-" + flag + "-mode") + 1], value)
                    with patch.object(d, "run", return_value=(0, output.replace("field-mode typed-required", ""), False)):
                        self.assertFalse(d.convert(mode, root / "plain.jar", artifact, root,
                                                   root / "select.txt", 42, root / "convert.log")[0])
            with patch.object(d, "NATIVE_MODE", "direct-required"), \
                 patch.object(d, "java_exe", return_value=Path("java")), \
                 patch.dict(os.environ, {"LIRA_CC": "zig"}):
                with patch.object(d, "run", return_value=(0, "[lira-native] converted 1 methods (mode direct-required)", False)) as execute:
                    self.assertTrue(d.convert("native", root / "plain.jar", artifact, root,
                                              root / "select.txt", 42, root / "convert.log")[0])
                    command = execute.call_args.args[0]
                    self.assertEqual(command[command.index("--native-mode") + 1], "direct-required")
                with patch.object(d, "run", return_value=(0, "[lira-native] converted 1 methods (mode legacy)", False)):
                    self.assertFalse(d.convert("native", root / "plain.jar", artifact, root,
                                               root / "select.txt", 42, root / "convert.log")[0])

    def test_real_baseline_completion_and_nonzero(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            src = root / "fixtures/completion/src/probe"
            src.mkdir(parents=True)
            (src / "Main.java").write_text('''package probe;
public class Main {
 public static int value(){return 42;}
 public static void main(String[] args){
  if(args.length > 0) { try { Class.forName("absent.Dependency"); }
   catch(Throwable t) { System.out.println(t.getClass().getName()); } return; }
  System.out.println("completed="+value()); System.exit(17);
 }
}''', encoding="utf-8")
            manifest = root / "fixtures.json"
            for name, main, args, success in [("nonzero", "probe.Main", [], True),
                    ("wrong-main", "probe.Missing", [], False),
                    ("swallowed", "probe.Main", ["swallow"], False)]:
                contract = {"expectedExitCode": 17 if name != "swallowed" else 0, "requiredLines": ["completed=42"]}
                manifest.write_text(json.dumps({"fixtures": [{"id": "completion", "main": main,
                    "args": args, "vmSelect": ["probe/Main#value#()I"], "completion": contract}]}), encoding="utf-8")
                out = root / name
                with patch.object(d, "MANIFEST", manifest), patch.object(d, "FIXTURE_ROOT", root / "fixtures"), \
                     patch.object(d, "TOOL_JAR", d.tool_jar("backend")), \
                     patch.object(sys, "argv", ["check", "--modes", "vm", "--out", str(out)]):
                    self.assertEqual(d.main(), 0 if success else 1)
                result = json.loads((out / "report.json").read_text())["fixtures"][0]
                self.assertEqual(result["oracle"]["valid"], success)
                self.assertEqual(result["status"], "match" if success else "baseline-invalid")

    def test_replay_dependencies_and_source_oracle(self):
        spec = importlib.util.spec_from_file_location("replay", Path(__file__).with_name("replay-differential.py"))
        replay = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(replay)
        d.TOOL_JAR = d.tool_jar("backend")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            with patch.object(sys, "argv", ["check", "--fixtures", "bridge-identity", "--modes", "vm", "--out", str(source)]):
                self.assertEqual(d.main(), 0)

            def run(case_source, name):
                out = root / (name + "-out")
                with patch.object(sys, "argv", ["replay", "--run", str(case_source), "--java", str(d.java_exe()), "--out", str(out)]):
                    code = replay.main()
                return code, json.loads((out / "report.json").read_text()), out

            code, report, out = run(source, "positive")
            self.assertEqual(code, 0)
            self.assertTrue(all(row["status"] == "match" for row in report["rows"]))
            self.assertTrue(list((out / "bridge-identity/artifacts/dependencies").rglob("dep.jar")))
            for fault in ("missing", "tampered", "empty-with-valid-hash", "oracle-tampered", "no-dependency-list", "legacy-schema", "old-schema", "contract-mismatch", "invalid-source"):
                with self.subTest(fault=fault):
                    case = root / fault
                    shutil.copytree(source, case)
                    receipt = json.loads((case / "report.json").read_text())
                    dep = case / "bridge-identity/dep.jar"
                    if fault == "missing":
                        dep.unlink()
                    elif fault == "tampered":
                        dep.write_bytes(b"corrupt")
                    elif fault == "empty-with-valid-hash":
                        # Both programs still exit zero after swallowing NCDFE.
                        # Even a consistent dependency receipt cannot replace the source oracle.
                        with zipfile.ZipFile(dep, "w"):
                            pass
                        digest = d.sha256(dep)
                        receipt["artifacts"]["bridge-identity/dep.jar"] = digest
                        receipt["fixtures"][0]["runtimeDependencies"][0]["sha256"] = digest
                    elif fault == "oracle-tampered":
                        (case / "bridge-identity/plain.normalized.txt").write_bytes(b"changed\n")
                    elif fault == "no-dependency-list":
                        del receipt["fixtures"][0]["runtimeDependencies"]
                    elif fault == "legacy-schema":
                        del receipt["schemaVersion"]
                    elif fault == "old-schema":
                        receipt["schemaVersion"] = 2
                    elif fault == "contract-mismatch":
                        receipt["fixtures"][0]["oracle"]["completion"]["requiredLines"] = ["failure"]
                    elif fault == "invalid-source":
                        oracle_file = case / "bridge-identity/plain.normalized.txt"
                        oracle_file.write_bytes(b"java.lang.NoClassDefFoundError\n")
                        digest = d.sha256(oracle_file)
                        receipt["artifacts"]["bridge-identity/plain.normalized.txt"] = digest
                        receipt["fixtures"][0]["oracle"]["normalizedOutput"]["sha256"] = digest
                    (case / "report.json").write_text(json.dumps(receipt), encoding="utf-8")
                    code, report, out = run(case, fault)
                    self.assertNotEqual(code, 0)
                    if fault == "empty-with-valid-hash":
                        self.assertEqual(report["rows"][0]["exitCode"], 0)
                        self.assertTrue(all(row["status"] == "oracle-mismatch" for row in report["rows"]))
                        self.assertIn("NoClassDefFoundError", (out / "bridge-identity/plain.log").read_text())
                    else:
                        self.assertEqual(report["rows"][0]["status"], "input-invalid")
                        self.assertFalse(list(out.rglob("plain.log")))
                    print("replay fault:", fault, report["rows"][0]["status"], flush=True)

            # Deliberate nonzero fixtures need an independent frozen contract as well.
            case = root / "nonzero"
            shutil.copytree(source, case)
            receipt = json.loads((case / "report.json").read_text())
            receipt["fixtures"][0]["modes"]["plain"]["exitCode"] = 17
            receipt["fixtures"][0]["oracle"]["expectedExitCode"] = 17
            receipt["fixtures"][0]["oracle"]["completion"]["expectedExitCode"] = 17
            manifest = case / "inputs/fixtures.json"
            fixtures = json.loads(manifest.read_text(encoding="utf-8"))
            next(f for f in fixtures["fixtures"] if f["id"] == "bridge-identity")["completion"]["expectedExitCode"] = 17
            manifest.write_text(json.dumps(fixtures), encoding="utf-8")
            receipt["artifacts"]["inputs/fixtures.json"] = d.sha256(manifest)
            (case / "report.json").write_text(json.dumps(receipt), encoding="utf-8")
            output = (case / "bridge-identity/plain.normalized.txt").read_bytes().decode("utf-8", errors="surrogateescape")
            with patch.object(replay.d, "run_jar", return_value=(17, output, False)):
                self.assertEqual(run(case, "nonzero-positive")[0], 0)
            for code, text, timeout in [(0, output, False), (17, output + "wrong", False), (17, output, True)]:
                with patch.object(replay.d, "run_jar", return_value=(code, text, timeout)):
                    self.assertNotEqual(run(case, "nonzero-bad-" + str(code) + "-" + str(timeout))[0], 0)

    def test_baseline_completion_failures_stop_conversion(self):
        fixtures = d.load_fixtures({"bridge-identity"})
        output = "\n".join(fixtures[0]["completion"]["requiredLines"]) + "\n"
        for label, code, text, timeout in [
                ("wrong-main", 1, "Could not find or load main class", False),
                ("swallowed-linkage", 0, "java.lang.NoClassDefFoundError\n", False),
                ("partial", 0, "probe=107\n", False),
                ("crash", -11, output, False),
                ("timeout", None, output, True)]:
            with self.subTest(label=label), tempfile.TemporaryDirectory() as tmp:
                d.TOOL_JAR = d.tool_jar("backend")
                out = Path(tmp) / "run"
                with patch.object(sys, "argv", ["check", "--fixtures", "bridge-identity", "--modes", "vm", "--out", str(out)]), \
                     patch.object(d, "run_jar", return_value=(code, text, timeout)), patch.object(d, "convert") as convert:
                    self.assertEqual(d.main(), 1)
                    convert.assert_not_called()
                report = json.loads((out / "report.json").read_text())
                self.assertEqual(report["fixtures"][0]["status"], "baseline-invalid")
                self.assertFalse(report["fixtures"][0]["oracle"]["valid"])

    def test_completion_contract_validation(self):
        for bad in [None, {}, {"requiredLines": []}, {"requiredLines": [""]},
                    {"requiredLines": ["done"], "expectedExitCode": True},
                    {"requiredLines": ["done"], "expectedExitCode": -11}]:
            with self.assertRaises(ValueError):
                d.completion_contract(dict(id="test", completion=bad))
        contract = d.completion_contract(dict(id="test", completion={"requiredLines": ["done", "done"], "expectedExitCode": 17}))
        self.assertIsNone(d.completion_failure(contract, 17, "done\r\ndone\r\n", False))
        self.assertIsNotNone(d.completion_failure(contract, 17, "done\n", False))
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "hs_err_pid1.log").write_text("crash")
            self.assertIsNotNone(d.completion_failure(contract, 17, "done\ndone\n", False, Path(tmp)))

    def test_minimizer_refuses_invalid_baseline(self):
        spec = importlib.util.spec_from_file_location("minimize", Path(__file__).with_name("minimize-differential.py"))
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "report.json").write_text(json.dumps({"fixtures": [{
                "id": "broken", "status": "baseline-invalid", "modes": {"plain": {"exitCode": 1}}}]}))
            self.assertIsNone(module.signature(root, "broken", "vm"))

    def test_retention_growth_does_not_count_released_pages(self):
        spec=importlib.util.spec_from_file_location("retention",Path(__file__).with_name("check-native-retention.py"))
        module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
        contract=dict(batches=3,warmupBatches=0,maxPrivateGrowthBytes=10,maxWorkingSetGrowthBytes=10,maxHeapGrowthBytes=10)
        def sample(n):return dict(heapBytes=n,privateBytes=n,workingSetBytes=n)
        growth,passed=module.assess([sample(100),sample(10),sample(10)],contract)
        self.assertTrue(passed);self.assertEqual(growth["privateBytes"],0)
        self.assertFalse(module.assess([sample(10),sample(20),sample(21)],contract)[1])
        self.assertFalse(module.assess([sample(10)],contract)[1])

    def test_only_explicit_jdk_diagnostics_are_separated(self):
        header="WARNING in native method: JNI call made without checking exceptions when required to from CallStaticVoidMethod\n"
        jdk=header+"\tat java.lang.ClassLoader.findBootstrapClass(Native Method)\n\tat example.Test.main(Test.java:1)\n"
        application=header+"\tat example.Test.work(Native Method)\n"
        allowed=["JDK8_BOOTSTRAP_EXCEPTION_CHECK"]
        self.assertEqual(d.jni_diagnostics(jdk,[])[0],jdk)
        self.assertEqual(d.jni_diagnostics(jdk+"result\n",allowed)[0],"result\n")
        self.assertEqual(d.jni_diagnostics(application,allowed)[0],application)

    def test_exact_output(self):
        for a, b in [("a\n", "a \n"), ("a\r\n", "a\n"), (" a\n", "a\n"),
                     ("\udcff", "\\xff"), ("x\n", "x\n\n")]:
            self.assertNotEqual(d.normalize(a), d.normalize(b))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "raw.log"
            original = b" space \r\nLF\nCR\r\xff\x00end"
            d.write_output(path, original.decode("utf-8", errors="surrogateescape"))
            self.assertEqual(path.read_bytes(), original)

    def test_oracle_event(self):
        fx = {"rejectCodes": {"vm": "JVM_MONITOR"}}
        with tempfile.TemporaryDirectory() as tmp:
            artifact = Path(tmp) / "out.jar"
            prefix = 'Exception in thread "main" net.allenpixel.obfuscator.nativetool.CapabilityRejected: '
            event = prefix + '[capability-reject] phase=eligibility backend=vm code=JVM_MONITOR identity=C#m#()V reason=monitor'
            self.assertTrue(d.expected_rejection(fx, "vm", event, ["C#m#()V"], artifact))
            for bad in ["ClassNotFoundException", event.replace("identity=C", "identity=D"),
                        event.replace("phase=eligibility", "phase=compile"), event.replace("backend=vm", "backend=native"),
                        event.replace("code=JVM_MONITOR", "code=INTERNAL_ERROR")]:
                self.assertFalse(d.expected_rejection(fx, "vm", bad, ["C#m#()V"], artifact))
            artifact.write_bytes(b"success")
            self.assertFalse(d.expected_rejection(fx, "vm", event, ["C#m#()V"], artifact))

    def test_infrastructure_faults_fail_entire_harness(self):
        if not os.environ.get("JAVA_HOME"):
            self.fail("JAVA_HOME required; infrastructure tests must actually execute")
        for fault in ["ClassNotFoundException", "Compiler not found", "Missing resource", "Invalid argument", "internal error"]:
            d.TOOL_JAR = d.tool_jar("backend")
            with self.subTest(fault=fault), tempfile.TemporaryDirectory() as tmp:
                out = Path(tmp) / "run"
                with patch.object(sys, "argv", ["check", "--fixtures", "method-handle-call", "--modes", "vm", "--out", str(out)]), \
                     patch.object(d, "convert", return_value=(False, fault, fault)):
                    self.assertEqual(d.main(), 1)
                report = json.loads((out / "report.json").read_text())
                self.assertEqual(report["fixtures"][0]["modes"]["vm"]["status"], "convert-failed")
                with patch.object(sys, "argv", ["check", "--out", str(out)]):
                    with self.assertRaises(SystemExit):
                        d.main()


if __name__ == "__main__":
    unittest.main()
