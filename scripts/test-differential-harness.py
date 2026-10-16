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
    def test_replay_dependencies_and_source_oracle(self):
        spec = importlib.util.spec_from_file_location("replay", Path(__file__).with_name("replay-differential.py"))
        replay = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(replay)
        d.TOOL_JAR = d.ROOT / "facet-native/build/libs/facet-native.jar"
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
            for fault in ("missing", "tampered", "empty-with-valid-hash", "oracle-tampered", "no-dependency-list", "legacy-schema"):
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

            # Deliberate nonzero fixtures are valid only for their recorded exit AND bytes.
            case = root / "nonzero"
            shutil.copytree(source, case)
            receipt = json.loads((case / "report.json").read_text())
            receipt["fixtures"][0]["modes"]["plain"]["exitCode"] = 17
            receipt["fixtures"][0]["oracle"]["expectedExitCode"] = 17
            (case / "report.json").write_text(json.dumps(receipt), encoding="utf-8")
            output = (case / "bridge-identity/plain.normalized.txt").read_bytes().decode("utf-8", errors="surrogateescape")
            with patch.object(replay.d, "run_jar", return_value=(17, output, False)):
                self.assertEqual(run(case, "nonzero-positive")[0], 0)
            for code, text, timeout in [(0, output, False), (17, output + "wrong", False), (17, output, True)]:
                with patch.object(replay.d, "run_jar", return_value=(code, text, timeout)):
                    self.assertNotEqual(run(case, "nonzero-bad-" + str(code) + "-" + str(timeout))[0], 0)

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
            prefix = 'Exception in thread "main" net.allenpixel.nativetool.CapabilityRejected: '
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
            d.TOOL_JAR = d.ROOT / "facet-native/build/libs/facet-native.jar"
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
