"""Sample Windows private committed bytes and working set at quiescent JVM checkpoints.

The fixed finite-run bounds reject unexplained growth; they are not a proof of leak freedom.
Both metrics include Java/JIT/OS costs. This script never calls working set trimming APIs.
"""
import argparse
import ctypes as c
from ctypes import wintypes as w
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import threading

ROOT=Path(__file__).resolve().parent.parent

class Counters(c.Structure):
    _fields_=[("cb",w.DWORD),("PageFaultCount",w.DWORD)]+[(name,c.c_size_t) for name in
        ("PeakWorkingSetSize","WorkingSetSize","QuotaPeakPagedPoolUsage","QuotaPagedPoolUsage",
         "QuotaPeakNonPagedPoolUsage","QuotaNonPagedPoolUsage","PagefileUsage","PeakPagefileUsage","PrivateUsage")]

def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest()

def assess(samples,contract):
    active=samples[contract["warmupBatches"]:]
    keys=("heapBytes","workingSetBytes","privateBytes")
    # Retention is positive growth from the first post-warmup checkpoint. A JVM
    # returning committed pages to the OS is a decrease, not leaked memory.
    growth={key:max(0,max(s[key]-active[0][key] for s in active)) for key in keys} if active else {}
    passed=len(samples)==contract["batches"] and all(growth[key]<=contract[limit] for key,limit in
        (("privateBytes","maxPrivateGrowthBytes"),("workingSetBytes","maxWorkingSetGrowthBytes"),("heapBytes","maxHeapGrowthBytes")))
    return growth,passed

def main():
    ap=argparse.ArgumentParser();group=ap.add_mutually_exclusive_group(required=True)
    group.add_argument("--matrix",type=Path);group.add_argument("--recheck-report",type=Path)
    ap.add_argument("--out",type=Path,required=True);ap.add_argument("--java8",type=Path);a=ap.parse_args()
    out=a.out.resolve();out.mkdir(parents=True,exist_ok=False)
    if a.recheck_report:
        original=json.loads(a.recheck_report.read_text());records=[]
        for row in original["records"]:
            growth,passed=assess(row["samples"],original["contract"])
            directory=Path(row["java"]).parent.parent.name+"-"+row["mode"]
            raw=a.recheck_report.parent/directory/"raw.log"
            completed=b"RETENTION_ROOTS_OK" in raw.read_bytes()
            records.append(dict(row,originalStatus=row["status"],growthBytes=growth,rawLogSha256=digest(raw),
                                completionMarker=completed,status="passed" if passed and completed else "failed"))
        result=dict(schema="native-retention-reanalysis/1",sourceReport=str(a.recheck_report.resolve()),sourceReportSha256=digest(a.recheck_report),
                    reason="Correct positive-growth oracle: decreases in committed/resident bytes are not retention. Raw samples and thresholds unchanged.",
                    contract=original["contract"],records=records)
        (out/"report.json").write_text(json.dumps(result,indent=2)+"\n")
        return 0 if len(records)==8 and all(r["status"]=="passed" for r in records) else 1
    if not a.java8:ap.error("--java8 required for measurement")
    source=a.matrix.resolve()
    inputs=out/"inputs";inputs.mkdir();classes=out/"classes";classes.mkdir()
    driver=ROOT/"differential/lifecycle/RetentionDriver.java";shutil.copy2(driver,inputs/driver.name);shutil.copy2(Path(__file__),inputs/Path(__file__).name)
    contract=dict(schema="native-retention-contract/1",iterationsPerProcess=4000000,batches=10,warmupBatches=2,
                  maxPrivateGrowthBytes=16*1024*1024,maxWorkingSetGrowthBytes=24*1024*1024,maxHeapGrowthBytes=4*1024*1024,
                  measurements="Windows private committed bytes, working set; quiescent after explicit full GC; no working set trimming")
    (inputs/"contract.json").write_text(json.dumps(contract,indent=2)+"\n")
    for mode in ("plain","vm","native","vm-native"):shutil.copy2(source/"reference-roots"/(mode+".jar"),inputs/(mode+".jar"))
    java17=Path(os.environ["JAVA_HOME"])/"bin/java.exe"
    compile=subprocess.run([str(java17.parent/"javac.exe"),"--release","8","-cp",str(inputs/"plain.jar"),"-d",str(classes),str(inputs/driver.name)],capture_output=True)
    (out/"compile.log").write_bytes(compile.stdout+compile.stderr);compile.check_returncode()
    kernel=c.WinDLL("kernel32",use_last_error=True);psapi=c.WinDLL("psapi",use_last_error=True)
    kernel.OpenProcess.argtypes=[w.DWORD,w.BOOL,w.DWORD];kernel.OpenProcess.restype=w.HANDLE
    kernel.CloseHandle.argtypes=[w.HANDLE];psapi.GetProcessMemoryInfo.argtypes=[w.HANDLE,c.POINTER(Counters),w.DWORD]
    records=[]
    for runtime in (java17,a.java8):
        for mode in ("plain","vm","native","vm-native"):
            run=out/(runtime.parent.parent.name+"-"+mode);run.mkdir()
            cmd=[str(runtime),"-Xms64m","-Xmx64m","-XX:+UseSerialGC","-Xcheck:jni","-cp",str(classes)+os.pathsep+str(inputs/(mode+".jar")),"diff.RetentionDriver"]
            samples=[];started=time.monotonic()
            with (run/"raw.log").open("wb") as log:
                proc=subprocess.Popen(cmd,cwd=run,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
                watchdog=threading.Timer(900,proc.kill);watchdog.daemon=True;watchdog.start()
                handle=kernel.OpenProcess(0x410,False,proc.pid)
                if not handle:proc.kill();raise c.WinError(c.get_last_error())
                try:
                    for line in iter(proc.stdout.readline,b""):
                        log.write(line);log.flush()
                        if line.startswith(b"CHECKPOINT "):
                            _,batch,heap=line.split();mem=Counters();mem.cb=c.sizeof(mem)
                            if not psapi.GetProcessMemoryInfo(handle,c.byref(mem),mem.cb):raise c.WinError(c.get_last_error())
                            samples.append(dict(batch=int(batch),heapBytes=int(heap),workingSetBytes=mem.WorkingSetSize,privateBytes=mem.PrivateUsage))
                            proc.stdin.write(b"\n");proc.stdin.flush()
                    code=proc.wait(timeout=60)
                finally:
                    watchdog.cancel()
                    kernel.CloseHandle(handle)
                    if proc.poll() is None:proc.kill();proc.wait()
            growth,passed=assess(samples,contract);passed=passed and code==0
            records.append(dict(java=str(runtime),mode=mode,status="passed" if passed else "failed",exitCode=code,command=cmd,seconds=time.monotonic()-started,samples=samples,growthBytes=growth))
            (out/"report.json").write_text(json.dumps(dict(contract=contract,records=records,inputs={p.name:digest(p) for p in inputs.iterdir()}),indent=2)+"\n")
            print(runtime.parent.parent.name,mode,records[-1]["status"],growth,flush=True)
    return 0 if all(r["status"]=="passed" for r in records) else 1

if __name__=="__main__":raise SystemExit(main())
