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

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--matrix",type=Path,required=True);ap.add_argument("--out",type=Path,required=True)
    ap.add_argument("--java8",type=Path,required=True);a=ap.parse_args()
    source=a.matrix.resolve();out=a.out.resolve();out.mkdir(parents=True,exist_ok=False)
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
            active=samples[contract["warmupBatches"]:]
            growth={key: max(s[key] for s in active)-min(s[key] for s in active) for key in ("heapBytes","workingSetBytes","privateBytes")} if active else {}
            passed=code==0 and len(samples)==10 and all(growth[key]<=contract[limit] for key,limit in
                (("privateBytes","maxPrivateGrowthBytes"),("workingSetBytes","maxWorkingSetGrowthBytes"),("heapBytes","maxHeapGrowthBytes")))
            records.append(dict(java=str(runtime),mode=mode,status="passed" if passed else "failed",command=cmd,seconds=time.monotonic()-started,samples=samples,growthBytes=growth))
            (out/"report.json").write_text(json.dumps(dict(contract=contract,records=records,inputs={p.name:digest(p) for p in inputs.iterdir()}),indent=2)+"\n")
            print(runtime.parent.parent.name,mode,records[-1]["status"],growth,flush=True)
    return 0 if all(r["status"]=="passed" for r in records) else 1

if __name__=="__main__":raise SystemExit(main())
