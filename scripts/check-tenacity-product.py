"""Freeze and convert the matching Tenacity input; no writes to its original checkout."""
import argparse
from tool_paths import backend_command
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import zipfile

ROOT = Path(__file__).resolve().parent.parent


def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--tool-jar", required=True, type=Path)
    ap.add_argument("--vm-frame-mode", choices=("fresh", "arena"), default="fresh")
    ap.add_argument("--vm-invoke-mode", choices=("legacy", "typed-auto", "typed-required"), default="legacy")
    ap.add_argument("--vm-field-mode", choices=("legacy", "typed-auto", "typed-required"), default="legacy")
    ap.add_argument("--nativeize-runtime", action="store_true")
    args = ap.parse_args()
    snapshot, out = args.snapshot.resolve(), args.out.resolve()
    tool = args.tool_jar.resolve()
    if not tool.is_relative_to((ROOT/".evidence/native-optimize").resolve()):
        ap.error("--tool-jar must be a frozen copy under .evidence/native-optimize")
    tool_sha = digest(tool)
    with zipfile.ZipFile(tool) as jar:
        provenance = json.loads(jar.read("nativetool/build-provenance.json"))
    if provenance.get("dirtyStatus") != "":
        ap.error("product qualification requires a clean-source frozen tool")
    out.mkdir(parents=True, exist_ok=False)
    inputs = out / "inputs"; inputs.mkdir()
    source = snapshot / "source"
    for src, name in [(snapshot/"plain.jar","plain.jar"), (source/"target/lira/obfuscated.jar","lira.jar"),
                      (source/"target/lira/reports/change-log.txt","mapping.txt"),
                      (source/"tools/vm-select.txt","vm-select.txt"), (source/"tools/native-select.txt","native-select.txt"),
                      (source/"tools/tenacity.lira","tenacity.lira"), (snapshot/"source-manifest.json","source-manifest.json"),
                      (tool,"tool.jar")]:
        shutil.copy2(src, inputs/name)
    if digest(inputs/"tool.jar") != tool_sha:
        raise ValueError("tool changed while freezing")
    shutil.copytree(source/"target/lira/classpath", inputs/"deps")
    def selected(path): return [s.strip() for s in path.read_text(encoding="utf-8").splitlines() if s.strip() and not s.lstrip().startswith("#")]
    vm, native = selected(inputs/"vm-select.txt"), selected(inputs/"native-select.txt")
    if len(vm) != 6 or len(native) != 2: raise SystemExit("product selection changed; review product policy before running")
    java = str(Path(os.environ["JAVA_HOME"])/"bin/java.exe")
    records = []
    for mode in ["plain", "lira-only", "lira-vm", "lira-native", "lira-vm-native", "start-vm-probe", "start-native-probe"]:
        run = out/mode; run.mkdir(); output = run/"product.jar"
        if mode in ("plain", "lira-only"):
            shutil.copy2(inputs/("plain.jar" if mode=="plain" else "lira.jar"), output)
            records.append(dict(mode=mode, status="copied-matching-input", artifactSha256=digest(output))); continue
        use_vm = mode in ("lira-vm", "lira-vm-native", "start-vm-probe")
        use_native = mode in ("lira-native", "lira-vm-native", "start-native-probe")
        vm_ids = vm; native_ids = native
        if mode.startswith("start-"):
            probe = run/"probe-select.txt"; probe.write_text("dev/tenacity/bootstrap/ProtectedLaunch#start#()V\n")
            vm_ids = native_ids = selected(probe)
        regions=[]
        for name, ids, minimum, backend in [("vm",vm_ids,"java-vm","java-vm"),("native",native_ids,"native","legacy-native")]:
            if (name=="vm" and use_vm) or (name=="native" and use_native): regions.append(dict(id=name,methods=ids,minimum=minimum,allowedBackends=[backend]))
        policy = dict(schema="lira-policy/1",inputSha256=digest(inputs/"lira.jar"),profile="legacy-validation",regions=regions)
        (run/"policy.json").write_text(json.dumps(policy,indent=2)+"\n")
        cmd=backend_command(java, inputs/"tool.jar") + ["--in",str(inputs/"lira.jar"),"--out",str(output),"--work",str(run/"work"),
             "--classpath",str(inputs/"deps/*"),"--policy",str(run/"policy.json"),"--report",str(run/"capability.json")]
        if use_vm: cmd += ["--vm-select",str(probe if mode.startswith("start-") else inputs/"vm-select.txt"),"--vm-mapping",str(inputs/"mapping.txt"),"--vm-seed","20261014"]
        if use_vm:
            cmd += ["--vm-frame-mode", args.vm_frame_mode, "--vm-invoke-mode", args.vm_invoke_mode,
                    "--vm-field-mode", args.vm_field_mode]
            if use_native and args.nativeize_runtime: cmd += ["--vm-nativeize-runtime"]
        if use_native: cmd += ["--select",str(probe if mode.startswith("start-") else inputs/"native-select.txt"),"--mapping",str(inputs/"mapping.txt"),"--cc",os.environ["LIRA_CC"],"--targets","windows-x64"]
        start=time.perf_counter(); proc=subprocess.run(cmd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
        (run/"convert.log").write_bytes(proc.stdout)
        receipt=json.loads((run/"capability.json").read_text()) if (run/"capability.json").exists() else None
        records.append(dict(mode=mode,command=cmd,exitCode=proc.returncode,conversionSeconds=time.perf_counter()-start,
                            status="converted" if proc.returncode==0 else "rejected" if receipt and receipt.get("status")=="rejected" else "failed",
                            artifactSha256=digest(output) if output.exists() else None,report=receipt))
        print(mode,records[-1]["status"],flush=True)
    artifacts={str(p.relative_to(out)):dict(sha256=digest(p),bytes=p.stat().st_size) for p in inputs.rglob("*") if p.is_file()}
    report=dict(schema="tenacity-differential-inputs/1",records=records,artifacts=artifacts,
                toolSha256=tool_sha,toolBuild=provenance,vmFrameMode=args.vm_frame_mode,
                vmInvokeMode=args.vm_invoke_mode,vmFieldMode=args.vm_field_mode,
                nativeizeRuntime=args.nativeize_runtime,
                protection="not-evaluated",gameSmoke="pending",positiveDiscordBranch="pending")
    (out/"report.json").write_text(json.dumps(report,indent=2)+"\n")
    return 0 if all(r["status"] in ("converted","copied-matching-input") for r in records if not r["mode"].startswith("start-")) else 1


if __name__=="__main__": raise SystemExit(main())
