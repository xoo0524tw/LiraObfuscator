"""Run the same frozen release-8 artifacts on another JDK without rebuilding converters."""
import argparse
import importlib.util
import json
from pathlib import Path
import shutil

spec=importlib.util.spec_from_file_location("differential",Path(__file__).with_name("differential-check.py"))
d=importlib.util.module_from_spec(spec);spec.loader.exec_module(d)


def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--run",type=Path,required=True);ap.add_argument("--java",type=Path,required=True);ap.add_argument("--out",type=Path,required=True)
    ap.add_argument("--diagnostic-policy",type=Path,help="explicit per-fixture diagnostic classifications; frozen inputs are not modified")
    a=ap.parse_args();source=a.run.resolve();out=a.out.resolve();out.mkdir(parents=True,exist_ok=False)
    report=json.loads((source/"report.json").read_text())
    # Existing Windows reports use native separators; newer receipts use portable paths.
    hashes={name.replace("\\","/"):value for name,value in report["artifacts"].items()}
    fixtures={f["id"]:f for f in json.loads((source/"inputs/fixtures.json").read_text())["fixtures"]}
    if a.diagnostic_policy:
        shutil.copy2(a.diagnostic_policy,out/"diagnostic-policy.json")
        for fid,allowed in json.loads(a.diagnostic_policy.read_text()).items():fixtures[fid]["allowJvmDiagnostics"]=allowed
    _,version,_=d.run([str(a.java),"-version"],out,60)
    rows=[]
    for result in report["fixtures"]:
        fid=result["id"];fx=fixtures[fid];dest=out/fid;dest.mkdir()
        frozen=dest/"artifacts";frozen.mkdir()
        plain=source/fid/"plain.jar"
        if d.sha256(plain)!=hashes[fid+"/plain.jar"]: raise RuntimeError("plain input changed")
        shutil.copy2(plain,frozen/"plain.jar")
        cwd=dest/"plain";cwd.mkdir()
        pc,po,pt=d.run_jar(frozen/"plain.jar",fx["main"],fx.get("args",[]),fx.get("jvmArgs",[]),cwd,fx.get("timeoutSeconds",60),dest/"plain.log",str(a.java))
        raw_plain=po
        po,plain_diagnostics=d.jni_diagnostics(po,fx.get("allowJvmDiagnostics",[]))
        for mode,state in result["modes"].items():
            if mode=="plain":continue
            if state.get("status")=="reject":rows.append(dict(fixture=fid,mode=mode,status="expected-reject-no-runtime-artifact"));continue
            if state.get("status")=="skip":rows.append(dict(fixture=fid,mode=mode,status="not-selected-no-runtime-artifact"));continue
            if state.get("status")!="match":rows.append(dict(fixture=fid,mode=mode,status="source-run-not-passed"));continue
            artifact=source/fid/(mode+".jar")
            if d.sha256(artifact)!=hashes[fid+"/"+mode+".jar"]:raise RuntimeError("variant changed")
            shutil.copy2(artifact,frozen/(mode+".jar"))
            cwd=dest/mode;cwd.mkdir()
            code,text,timeout=d.run_jar(frozen/(mode+".jar"),fx["main"],fx.get("args",[]),fx.get("jvmArgs",[]),cwd,fx.get("timeoutSeconds",60),dest/(mode+".log"),str(a.java))
            program,diagnostics=d.jni_diagnostics(text,fx.get("allowJvmDiagnostics",[]))
            passed=not pt and not timeout and pc==code and po==program
            rows.append(dict(fixture=fid,mode=mode,status="match" if passed else "mismatch",strictOutputMatch=raw_plain==text,exitCode=code,
                             plainJniDiagnostics=plain_diagnostics,jniDiagnostics=diagnostics,artifactSha256=d.sha256(artifact)))
            print(fid,mode,rows[-1]["status"],flush=True)
    (out/"report.json").write_text(json.dumps(dict(sourceRun=str(source),java=str(a.java),javaVersion=version,rows=rows,
           diagnosticPolicySha256=d.sha256(out/"diagnostic-policy.json") if a.diagnostic_policy else None,
           artifacts={p.relative_to(out).as_posix():d.sha256(p) for p in out.rglob("*.jar")}),indent=2)+"\n")
    return 0 if all(r["status"] in ("match","expected-reject-no-runtime-artifact","not-selected-no-runtime-artifact") for r in rows) else 1


if __name__=="__main__":raise SystemExit(main())
