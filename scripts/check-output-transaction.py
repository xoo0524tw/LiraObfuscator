"""Exercise real CLI failure/commit paths against disposable outputs; preserve every log."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent.parent


def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest() if p.exists() else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--matrix", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    ap.add_argument("--quick", action="store_true", help="existing-output gates without native compilation; full matrix is the milestone check")
    args = ap.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    shutil.copy2(Path(__file__), out / Path(__file__).name)
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java.exe")
    tool = ROOT / "facet-native/build/libs/facet-native.jar"
    shutil.copy2(tool, out / "tool.jar")
    tool = out / "tool.jar"
    plain = args.matrix.resolve() / "super-retarget/plain.jar"
    monitor = args.matrix.resolve() / "monitor-identity/plain.jar"
    mh = args.matrix.resolve() / "method-handle-call/plain.jar"
    cases = []

    def check(name, src, vm=None, native=None, extra=(), success=False, existing=True):
        case = out / name
        case.mkdir()
        output = case / "output.jar"
        if existing:
            shutil.copy2(src, output)
        before = digest(output)
        cmd = [java, "-jar", str(tool), "--in", str(src), "--out", str(output), "--work", str(case / "work")]
        for flag, identities in [("--vm-select", vm), ("--select", native)]:
            if identities:
                selection = case / (flag[2:] + ".txt")
                selection.write_text("\n".join(identities) + "\n")
                cmd += [flag, str(selection)]
        cmd += list(extra)
        result = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (case / "cli.log").write_bytes(result.stdout)
        after = digest(output)
        passed = (result.returncode == 0 and after and after != before) if success else (result.returncode != 0 and before == after)
        if success and passed:
            baseline = subprocess.run([java, "-cp", str(src), "diff.SuperRetarget"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            protected = subprocess.run([java, "-cp", str(output), "diff.SuperRetarget"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            (case / "plain-run.log").write_bytes(baseline.stdout)
            (case / "protected-run.log").write_bytes(protected.stdout)
            passed = baseline.returncode == protected.returncode == 0 and baseline.stdout == protected.stdout
        cases.append(dict(name=name, passed=bool(passed), command=cmd, exitCode=result.returncode, before=before, after=after))

    good = ["diff/SuperRetarget$Bare#warm#()Ljava/lang/String;", "diff/SuperRetarget$Bare#both#()Ljava/lang/String;"]
    sync = ["diff/MonitorIdentity#holdLock#(Ljava/lang/Object;J)V"]
    badmh = ["diff/MethodHandleCall#addExact#(II)I"]
    for existing in (True, False):
        if args.quick and not existing:
            continue
        suffix = "old" if existing else "new"
        check("vm-monitor-"+suffix, monitor, vm=sync, existing=existing)
        check("vm-s9-"+suffix, mh, vm=badmh, existing=existing)
        check("native-s9-"+suffix, mh, native=badmh, existing=existing)
        check("unmatched-"+suffix, plain, vm=["diff/Missing#bad#()V"], existing=existing)
        check("native-compiler-"+suffix, plain, native=good, extra=["--cc", str(out / "missing-compiler"), "--targets", "windows-x64"], existing=existing)
        check("combined-compiler-"+suffix, plain, vm=good, native=["diff/SuperRetarget$Sub#warm#()Ljava/lang/String;"], extra=["--cc", str(out / "missing-compiler"), "--targets", "windows-x64"], existing=existing)
        check("resource-"+suffix, plain, native=good, extra=["--merge", str(out / "missing-resources"), "--targets", "windows-x64"], existing=existing)
        check("vm-success-"+suffix, plain, vm=good, extra=["--vm-seed", "42"], success=True, existing=existing)
        if not args.quick:
            check("native-success-"+suffix, plain, native=good, extra=["--cc", os.environ["FACET_CC"], "--targets", "windows-x64"], success=True, existing=existing)
            check("combined-success-"+suffix, plain, vm=good, native=["diff/SuperRetarget$Sub#warm#()Ljava/lang/String;"], extra=["--cc", os.environ["FACET_CC"], "--targets", "windows-x64"], success=True, existing=existing)
        check("late-report-vm-"+suffix, plain, vm=good, extra=["--report", str(out / "absent-parent" / (suffix+"-vm.json"))], existing=existing)
        if not args.quick:
            check("late-report-native-"+suffix, plain, native=good, extra=["--cc", os.environ["FACET_CC"], "--targets", "windows-x64", "--report", str(out / "absent-parent" / (suffix+"-native.json"))], existing=existing)
    if not args.quick:
        for kind in ("same-path", "hardlink", "work-is-input", "output-in-work", "locked-output"):
            case = out / kind; case.mkdir()
            source = case / "input.jar"; shutil.copy2(plain, source)
            output = source if kind == "same-path" else case / "output.jar"
            work = source if kind == "work-is-input" else case if kind == "output-in-work" else case / "work"
            if kind == "hardlink": os.link(source, output)
            elif kind == "locked-output": shutil.copy2(source, output)
            before, input_before = digest(output), digest(source)
            selection = case / "select.txt"; selection.write_text(good[0]+"\n")
            cmd = [java,"-jar",str(tool),"--in",str(source),"--out",str(output),"--work",str(work),"--vm-select",str(selection)]
            handle = None
            if kind == "locked-output":
                import ctypes
                from ctypes import wintypes
                kernel = ctypes.WinDLL("kernel32", use_last_error=True)
                kernel.CreateFileW.argtypes = [wintypes.LPCWSTR,wintypes.DWORD,wintypes.DWORD,wintypes.LPVOID,wintypes.DWORD,wintypes.DWORD,wintypes.HANDLE]
                kernel.CreateFileW.restype = wintypes.HANDLE
                kernel.CloseHandle.argtypes = [wintypes.HANDLE]
                handle = kernel.CreateFileW(str(output),0x80000000,1,None,3,0,None)
                if handle == wintypes.HANDLE(-1).value: raise ctypes.WinError(ctypes.get_last_error())
            try:
                result = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            finally:
                if handle is not None: kernel.CloseHandle(handle)
            (case / "cli.log").write_bytes(result.stdout)
            late = kind != "locked-output" or b"virtualized 1 methods" in result.stdout
            passed = result.returncode != 0 and before == digest(output) and input_before == digest(source) and late
            cases.append(dict(name=kind,passed=passed,command=cmd,exitCode=result.returncode,before=before,after=digest(output),inputSha256=input_before,failedAfterConversion=kind=="locked-output" and late))
    report = dict(toolSha256=digest(tool), cases=cases)
    (out / "report.json").write_text(json.dumps(report, indent=2)+"\n")
    for case in cases:
        print(case["name"], "PASS" if case["passed"] else "FAIL")
    return 0 if all(c["passed"] for c in cases) else 1


if __name__ == "__main__":
    raise SystemExit(main())
