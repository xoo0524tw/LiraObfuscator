"""Freeze and convert the matching Tenacity input; no writes to its original checkout."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time

ROOT = Path(__file__).resolve().parent.parent


def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    args = ap.parse_args()
    snapshot, out = args.snapshot.resolve(), args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    inputs = out / "inputs"; inputs.mkdir()
    source = snapshot / "source"
    for src, name in [(snapshot/"plain.jar","plain.jar"), (source/"target/facet/obfuscated.jar","facet.jar"),
                      (source/"target/facet/reports/change-log.txt","mapping.txt"),
                      (source/"tools/vm-select.txt","vm-select.txt"), (source/"tools/native-select.txt","native-select.txt"),
                      (source/"tools/tenacity.facet","tenacity.facet"), (snapshot/"source-manifest.json","source-manifest.json"),
                      (ROOT/"facet-native/build/libs/facet-native.jar","tool.jar")]:
        shutil.copy2(src, inputs/name)
    shutil.copytree(source/"target/facet/classpath", inputs/"deps")
    def selected(path): return [s.strip() for s in path.read_text(encoding="utf-8").splitlines() if s.strip() and not s.lstrip().startswith("#")]
    vm, native = selected(inputs/"vm-select.txt"), selected(inputs/"native-select.txt")
    if len(vm) != 6 or len(native) != 2: raise SystemExit("product selection changed; review product policy before running")
    java = str(Path(os.environ["JAVA_HOME"])/"bin/java.exe")
    records = []
    for mode in ["plain", "facet-only", "facet-vm", "facet-native", "facet-vm-native", "start-vm-probe", "start-native-probe"]:
        run = out/mode; run.mkdir(); output = run/"product.jar"
        if mode in ("plain", "facet-only"):
            shutil.copy2(inputs/("plain.jar" if mode=="plain" else "facet.jar"), output)
            records.append(dict(mode=mode, status="copied-matching-input", artifactSha256=digest(output))); continue
        use_vm = mode in ("facet-vm", "facet-vm-native", "start-vm-probe")
        use_native = mode in ("facet-native", "facet-vm-native", "start-native-probe")
        vm_ids = vm; native_ids = native
        if mode.startswith("start-"):
            probe = run/"probe-select.txt"; probe.write_text("dev/tenacity/bootstrap/ProtectedLaunch#start#()V\n")
            vm_ids = native_ids = selected(probe)
        regions=[]
        for name, ids, minimum, backend in [("vm",vm_ids,"java-vm","java-vm"),("native",native_ids,"native","legacy-native")]:
            if (name=="vm" and use_vm) or (name=="native" and use_native): regions.append(dict(id=name,methods=ids,minimum=minimum,allowedBackends=[backend]))
        policy = dict(schema="facet-policy/1",inputSha256=digest(inputs/"facet.jar"),profile="legacy-validation",regions=regions)
        (run/"policy.json").write_text(json.dumps(policy,indent=2)+"\n")
        cmd=[java,"-jar",str(inputs/"tool.jar"),"--in",str(inputs/"facet.jar"),"--out",str(output),"--work",str(run/"work"),
             "--classpath",str(inputs/"deps/*"),"--policy",str(run/"policy.json"),"--report",str(run/"capability.json")]
        if use_vm: cmd += ["--vm-select",str(probe if mode.startswith("start-") else inputs/"vm-select.txt"),"--vm-mapping",str(inputs/"mapping.txt"),"--vm-seed","20261014"]
        if use_native: cmd += ["--select",str(probe if mode.startswith("start-") else inputs/"native-select.txt"),"--mapping",str(inputs/"mapping.txt"),"--cc",os.environ["FACET_CC"],"--targets","windows-x64"]
        start=time.perf_counter(); proc=subprocess.run(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (run/"convert.log").write_bytes(proc.stdout)
        receipt=json.loads((run/"capability.json").read_text()) if (run/"capability.json").exists() else None
        records.append(dict(mode=mode,command=cmd,exitCode=proc.returncode,conversionSeconds=time.perf_counter()-start,
                            status="converted" if proc.returncode==0 else "rejected" if receipt and receipt.get("status")=="rejected" else "failed",
                            artifactSha256=digest(output) if output.exists() else None,report=receipt))
        print(mode,records[-1]["status"],flush=True)
    artifacts={str(p.relative_to(out)):dict(sha256=digest(p),bytes=p.stat().st_size) for p in inputs.rglob("*") if p.is_file()}
    report=dict(schema="tenacity-differential-inputs/1",records=records,artifacts=artifacts,
                protection="not-evaluated",gameSmoke="pending",positiveDiscordBranch="pending")
    (out/"report.json").write_text(json.dumps(report,indent=2)+"\n")
    return 0 if all(r["status"] in ("converted","copied-matching-input") for r in records if not r["mode"].startswith("start-")) else 1


if __name__=="__main__": raise SystemExit(main())
