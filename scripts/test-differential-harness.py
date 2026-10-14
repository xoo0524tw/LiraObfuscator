"""Fail-closed oracle regressions, including a full harness run with injected converter faults."""
import importlib.util
import json
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("differential", Path(__file__).with_name("differential-check.py"))
d = importlib.util.module_from_spec(spec)
spec.loader.exec_module(d)


class HarnessCheck(unittest.TestCase):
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
