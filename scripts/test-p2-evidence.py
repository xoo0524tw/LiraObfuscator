import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("p2_evidence", Path(__file__).with_name("check-p2-evidence.py"))
e = importlib.util.module_from_spec(spec)
spec.loader.exec_module(e)


class EvidenceCheck(unittest.TestCase):
    def report(self):
        site = dict(method="p/C#m#()I", siteId=0, originalPc=0, opcode=0xB4,
                    vmOpcode=160, route="typed", routeReason="typed-auto-eligible",
                    adapterName="t$0", adapterDesc="(Lp/Frame;)V", adapterBodyHash="a" * 64,
                    receiverType="p/C", receiverBasis="declaring-aware", dstKind=5, dstReg=0,
                    inputs=[dict(register=0, primitive=False, kind=9)])
        return dict(vmRuntimeAbi=1, vmRuntimeGenerator="lira-vm/2", vmRuntimeFeatures=5,
                    vmSiteLayout=1, vmFrameLayout=1, vmArenaClearPolicy=1,
                    vmFrameMode="fresh", vmInvokeMode="legacy-resolved-handles", vmFieldMode="typed-auto",
                    vmRuntimeOrigins={"p/Frame": "net/allenpixel/obfuscator/vmrt/Frame"},
                    vmSites=[site], vmRequestedSiteCount=1, vmTypedSiteCount=1,
                    vmLegacySiteCount=0, vmRefusedSiteCount=0, vmInvokeSiteCount=0, vmFieldSiteCount=1,
                    vmTypedInvokeSiteCount=0, vmTypedFieldSiteCount=1)

    def test_field_feature_is_independent(self):
        report = self.report()
        problems, totals = e.validate_capability(report, "fresh", "legacy", "typed-auto")
        self.assertEqual(problems, [])
        self.assertEqual(totals["typedField"], 1)
        report["vmRuntimeFeatures"] = 3
        self.assertTrue(e.validate_capability(report, "fresh", "legacy", "typed-auto")[0])

    def test_wrong_descriptor_and_duplicate_site_fail(self):
        report = self.report()
        report["vmSites"][0]["adapterDesc"] = "(Ljava/lang/Object;)V"
        self.assertTrue(e.validate_capability(report, "fresh", "legacy", "typed-auto")[0])
        report = self.report()
        report["vmSites"].append(dict(report["vmSites"][0]))
        self.assertTrue(e.validate_capability(report, "fresh", "legacy", "typed-auto")[0])

    def test_required_field_cannot_silently_fall_back(self):
        report = self.report()
        report["vmFieldMode"] = "typed-required"
        report["vmSites"][0]["route"] = "legacy"
        self.assertTrue(e.validate_capability(report, "fresh", "legacy", "typed-required")[0])

    def test_replay_exception_is_exactly_bounded(self):
        rows = [dict(fixture="error-observation", mode=m, status="oracle-mismatch")
                for m in ("plain", "vm", "native", "vm-native")]
        self.assertTrue(e.known_oracle_mismatch(rows))
        rows[0]["fixture"] = "typed-fields"
        self.assertFalse(e.known_oracle_mismatch(rows))
        self.assertFalse(e.known_oracle_mismatch([]))

    def test_vm_scope_cannot_masquerade_as_three_backends(self):
        rows = [dict(fixture="error-observation", mode=m, status="oracle-mismatch")
                for m in ("plain", "vm")]
        self.assertFalse(e.known_oracle_mismatch(rows))
        self.assertTrue(e.known_oracle_mismatch(rows, ("vm",)))
        rows.append(dict(fixture="typed-fields", mode="vm", status="run-failed"))
        self.assertFalse(e.known_oracle_mismatch(rows, ("vm",)))


if __name__ == "__main__":
    unittest.main()
