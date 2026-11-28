#!/usr/bin/env python3
"""Plain-JVM differential runner for the lira-vm and lira-native backends.

The plain payload is the oracle (07-Verification-and-Benchmarks.md section 2). Every fixture is
compiled once, run unmodified, then converted through each requested backend and run again.
Fixture output must be byte-identical to the plain run; anything else is a finding.

Stdlib only. Reads JAVA_HOME and LIRA_CC from the environment (see scripts/environment.ps1).

  python scripts/differential-check.py                     # all fixtures, vm + native
  python scripts/differential-check.py --modes vm
  python scripts/differential-check.py --fixtures super-call,monitor-identity
  python scripts/differential-check.py --out D:/tmp/diff --keep
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path
from classfile_inspect import verify_receipt
from tool_paths import tool_jar, backend_command

ROOT = Path(__file__).resolve().parent.parent
FIXTURE_ROOT = ROOT / "differential" / "fixtures"
MANIFEST = ROOT / "differential" / "fixtures.json"
TOOL_JAR = tool_jar("backend")

# Stub frame policy, ADR-005/ADR-006. Kept at module scope with the P1 value as the default so
# the scripts that import this one as a module (check-report-contracts, replay-differential) keep
# their existing behaviour without having to know the option exists.
VM_FRAME_MODE = "fresh"
VM_INVOKE_MODE = "legacy"
VM_FIELD_MODE = "legacy"
NATIVE_MODE = "legacy"

# A hard JVM crash (stack smashing in the C interpreter) leaves one of these next to the run.
CRASH_MARKERS = ("hs_err_pid", "replay_pid")

STATUS_ORDER = ["match", "skip", "reject", "incomplete-selection", "mismatch",
                "convert-rejected", "convert-failed", "run-crashed", "run-failed",
                "timeout", "baseline-invalid", "harness-error"]


def die(msg):
    print("differential-check: " + msg, file=sys.stderr)
    raise SystemExit(2)


def java_exe():
    home = os.environ.get("JAVA_HOME")
    if not home:
        die("JAVA_HOME is not set; dot-source scripts/environment.ps1 first")
    exe = Path(home) / "bin" / ("java.exe" if os.name == "nt" else "java")
    if not exe.exists():
        die("no java at " + str(exe))
    return exe


def javac_exe():
    home = os.environ.get("JAVA_HOME")
    if not home:
        die("JAVA_HOME is not set; dot-source scripts/environment.ps1 first")
    exe = Path(home) / "bin" / ("javac.exe" if os.name == "nt" else "javac")
    if not exe.exists():
        die("no javac at " + str(exe))
    return exe


def run(cmd, cwd, timeout, extra_env=None):
    """Run cmd, returning (exitCode, combined output, timedOut). exitCode is None on timeout."""
    env = dict(os.environ)
    if extra_env:
        env.update(extra_env)
    proc = subprocess.Popen(cmd, cwd=str(cwd), stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, env=env)
    started = time.time()
    out = []
    try:
        text, _ = proc.communicate(timeout=timeout)
        out.append((text or b"").decode("utf-8", errors="surrogateescape"))
    except subprocess.TimeoutExpired:
        proc.kill()
        try:
            text, _ = proc.communicate(timeout=30)
            out.append((text or b"").decode("utf-8", errors="surrogateescape"))
        except Exception:
            pass
        out.append("\n[differential-check] killed after %ss" % timeout)
        return None, "".join(out), True
    return proc.returncode, "".join(out), False


def normalize(text):
    """Preserve every byte, including whitespace, line endings and invalid UTF-8."""
    return text


def write_output(path, text):
    # TextIO on Windows expands LF even when the input already contains CRLF.
    # Encode reversibly and bypass that translation for raw process streams.
    path.write_bytes(text.encode("utf-8", errors="surrogateescape"))


def completion_contract(fx):
    """An independent, reviewed fixture assertion; never inferred from a run."""
    value = fx.get("completion")
    if not isinstance(value, dict) or set(value) - {"expectedExitCode", "requiredLines"}:
        raise ValueError("missing or invalid completion contract: " + fx["id"])
    code = value.get("expectedExitCode", 0)
    lines = value.get("requiredLines")
    if (type(code) is not int or code < 0 or code > 255 or not isinstance(lines, list)
            or not lines or any(not isinstance(line, str) or not line or "\n" in line or "\r" in line for line in lines)):
        raise ValueError("invalid completion assertions: " + fx["id"])
    return dict(expectedExitCode=code, requiredLines=list(lines))


def completion_failure(contract, code, output, timed_out, cwd=None):
    if timed_out:
        return "baseline timed out"
    if cwd is not None and any(next(cwd.glob(marker + "*"), None) is not None for marker in CRASH_MARKERS):
        return "JVM crash artifact present"
    if type(code) is not int or code != contract["expectedExitCode"]:
        return "expected exit %s, got %s" % (contract["expectedExitCode"], code)
    # Ordered complete lines, including repeated expectations. This does not
    # normalize the byte-exact plain/variant comparison below.
    lines = iter(output.splitlines())
    for expected in contract["requiredLines"]:
        if not any(line == expected for line in lines):
            return "missing completion line: " + expected
    return None


def jni_diagnostics(text, allowed):
    """Classify complete HotSpot blocks; only explicitly permitted JDK origins are separated."""
    lines = text.splitlines(keepends=True)
    keep, events = [], []
    i = 0
    while i < len(lines):
        warning = re.fullmatch(r"WARNING: JNI local refs: (\d+), exceeds capacity: (\d+)\s*", lines[i])
        pending = lines[i].strip() == "WARNING in native method: JNI call made without checking exceptions when required to from CallStaticVoidMethod"
        if not warning and not pending:
            keep.append(lines[i]); i += 1; continue
        start = i
        i += 1
        while i < len(lines) and (lines[i].startswith("\tat ") or lines[i].startswith("\t- ")):
            i += 1
        frames = lines[start+1:i]
        jdk = bool(frames and frames[0].strip() == ("at java.lang.ClassLoader.findBootstrapClass(Native Method)" if pending else "at java.net.NetworkInterface.getAll(Native Method)"))
        code = ("JDK8_BOOTSTRAP_EXCEPTION_CHECK" if pending else "JDK8_NETWORKINTERFACE_LOCAL_REFS") if jdk else "APPLICATION_JNI_DIAGNOSTIC"
        separate = code in allowed and jdk
        events.append({"code": code, "localRefs": int(warning[1]) if warning else None, "capacity": int(warning[2]) if warning else None,
                       "firstFrame": frames[0].strip() if frames else "", "separated": separate})
        if not separate:
            keep.extend(lines[start:i])
    return "".join(keep), events


REJECT_RE = re.compile(r"^Exception in thread \"main\" net\.allenpixel\.obfuscator\.nativetool\.CapabilityRejected: "
                       r"\[capability-reject\] phase=eligibility backend=(vm|native) "
                       r"code=([A-Z_]+) identity=(\S+) reason=([^\r\n]+)", re.M)


def expected_rejection(fx, mode, output, identities, artifact):
    event = REJECT_RE.search(output)
    code = fx.get("rejectCodes", {}).get(mode)
    backend = "native" if mode == "native" else "vm"
    if not event or not code or artifact.exists():
        return False
    return event[1] == backend and event[2] == code and event[3] in identities


def receipt_rejection(fx, mode, work):
    receipts = list(work.glob("run-*/capability-report.json"))
    if len(receipts) != 1: return False
    report = json.loads(receipts[0].read_text(encoding="utf-8"))
    return report.get("status") == "rejected" and any(
        r.get("status") == "rejected" and r.get("reasonCode") == fx.get("rejectCodes", {}).get(mode)
        for r in report.get("methods", []))


def compile_fixture(fx_dir, classes_dir, log, generator_main=None):
    sources = sorted((fx_dir / "src").rglob("*.java"))
    if not sources:
        return False, "no sources under " + str(fx_dir / "src")
    classes_dir.mkdir(parents=True, exist_ok=True)
    # R7-R9: external dependencies live in dep-src/ and are compiled first so
    # payload sources resolve against the same API the audit used.
    dep_sources = sorted((fx_dir / "dep-src").rglob("*.java")) if (fx_dir / "dep-src").is_dir() else []
    if dep_sources:
        dep_classes = classes_dir.parent / "dep-classes"
        dep_classes.mkdir(parents=True, exist_ok=True)
        cmd = [str(javac_exe()), "-encoding", "UTF-8", "--release", "8", "-nowarn",
               "-d", str(dep_classes)] + [str(s) for s in dep_sources]
        code, out, _ = run(cmd, fx_dir, 300)
        write_output(log.with_name(log.stem + "-dep" + log.suffix), out)
        if code != 0:
            return False, "dep javac exited %s" % code
    cmd = [str(javac_exe()), "-encoding", "UTF-8", "--release", "8", "-nowarn",
           "-d", str(classes_dir)] + [str(s) for s in sources]
    if dep_sources:
        cmd[cmd.index("-d") + 2:cmd.index("-d") + 2] = ["-cp", str(classes_dir.parent / "dep-classes")]
    code, out, _ = run(cmd, fx_dir, 300)
    write_output(log, out)
    if code != 0:
        return False, "javac exited %s (see %s)" % (code, log.name)
    generators = sorted((fx_dir / "generator").rglob("*.java"))
    if bool(generators) != bool(generator_main):
        return False, "generator sources and generatorMain must be declared together"
    if generator_main:
        if not re.fullmatch(r"[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*", generator_main):
            return False, "invalid generatorMain"
        generated = classes_dir.parent / "generator-classes"
        generated.mkdir()
        cmd = [str(javac_exe()), "-encoding", "UTF-8", "--release", "8", "-cp", str(TOOL_JAR),
               "-d", str(generated)] + [str(source) for source in generators]
        code, text, timed_out = run(cmd, fx_dir, 300)
        write_output(log.with_name("generator-javac.log"), text)
        if code != 0 or timed_out:
            return False, "fixture generator compilation failed"
        code, text, timed_out = run([str(java_exe()), "-cp", str(generated) + os.pathsep + str(TOOL_JAR),
                                     generator_main, str(classes_dir)], fx_dir, 300)
        write_output(log.with_name("generator.log"), text)
        if code != 0 or timed_out:
            return False, "fixture generator failed"
    # Compile callers against one API, then replace only runtime dependencies. This
    # produces valid JVM linkage negatives without corrupting caller bytecode.
    runtime_sources = sorted((fx_dir / "runtime-src").rglob("*.java"))
    if runtime_sources:
        cmd = [str(javac_exe()), "-encoding", "UTF-8", "--release", "8", "-nowarn",
               "-cp", str(classes_dir), "-d", str(classes_dir)] + [str(s) for s in runtime_sources]
        code, out, timed_out = run(cmd, fx_dir, 300)
        runtime_log = log.with_name(log.stem + "-runtime" + log.suffix)
        write_output(runtime_log, out)
        if code != 0 or timed_out:
            return False, "runtime dependency javac failed (see %s)" % runtime_log.name
    return True, None


def make_jar(classes_dir, jar_path, main_class, log, excludes=()):
    # R6: optional-dependency fixtures compile with the full API but ship the
    # payload without the optional type, so plain execution already proves
    # the JVM's lazy resolution. Excludes are class-file paths to delete
    # after jarring (e.g. ["Opt.class"]).
    jar_tool = Path(java_exe()).parent / ("jar.exe" if os.name == "nt" else "jar")
    cmd = [str(jar_tool), "--create", "--file", str(jar_path),
           "--main-class", main_class, "-C", str(classes_dir), "."]
    code, out, _ = run(cmd, ROOT, 300)
    write_output(log, out)
    if code != 0 or not jar_path.exists():
        return False, "jar exited %s (see %s)" % (code, log.name)
    if excludes:
        import zipfile as _zf
        tmp = jar_path.with_suffix(".tmp.jar")
        with _zf.ZipFile(jar_path, "r") as zin, _zf.ZipFile(tmp, "w", _zf.ZIP_STORED) as zout:
            for item in zin.infolist():
                if item.filename in excludes:
                    continue
                zout.writestr(item, zin.read(item.filename))
        tmp.replace(jar_path)
    return True, None


def write_selection(path, identities):
    path.write_text("\n".join(identities) + "\n", encoding="utf-8", errors="surrogateescape")


def convert(mode, plain_jar, out_jar, work, selection, vm_seed, log, native_marker=None, classpath=None):
    """Returns (ok, error, toolOutput). ok is True, False, or the string "timeout"."""
    cc = os.environ.get("LIRA_CC")
    cmd = backend_command(java_exe(), TOOL_JAR) + ["--in", str(plain_jar),
           "--out", str(out_jar), "--work", str(work)]
    if classpath is not None:
        cmd += ["--classpath", str(classpath)]
    if mode == "vm":
        cmd += ["--vm-select", str(selection), "--vm-seed", str(vm_seed),
                "--vm-frame-mode", VM_FRAME_MODE,
                "--vm-invoke-mode", VM_INVOKE_MODE, "--vm-field-mode", VM_FIELD_MODE]
    elif mode == "native":
        cmd += ["--select", str(selection), "--targets", "windows-x64"]
        if NATIVE_MODE != "legacy":
            cmd += ["--native-mode", NATIVE_MODE]
        if cc:
            cmd += ["--cc", cc]
    elif mode == "vm-native":
        if not cc:
            return False, "LIRA_CC is not set; cannot build the native runtime", ""
        # The native pass only runs when --select is present, and --vm-nativeize-runtime only
        # takes effect inside that pass (Main.java: `if(!opts.containsKey("select")) move+return`).
        # scripts/build-benchmarks.ps1 does the same thing with benchmark/runtime-native-methods.txt.
        cmd += ["--vm-select", str(selection), "--vm-seed", str(vm_seed),
                "--vm-frame-mode", VM_FRAME_MODE,
                "--vm-invoke-mode", VM_INVOKE_MODE, "--vm-field-mode", VM_FIELD_MODE,
                "--vm-nativeize-runtime", "--targets", "windows-x64", "--cc", cc]
        if NATIVE_MODE != "legacy":
            cmd += ["--native-mode", NATIVE_MODE]
        if native_marker is not None:
            cmd += ["--select", str(native_marker)]
    else:
        return False, "unknown mode " + mode, ""
    code, out, timed_out = run(cmd, ROOT, 900)
    write_output(log, out)
    if timed_out:
        return "timeout", "conversion timed out", out
    if code != 0:
        return False, "tool exited %s" % code, out
    if not out_jar.exists():
        return False, "tool exited 0 but produced no jar", out
    if mode != "native":
        # Main.java:83 echoes the frame mode it actually used, as the FrameMode enum name. Two
        # matrices that differ only in this flag are worthless if the tool ignored it, and a
        # silently ignored flag reports match rather than an error, so it has to be checked here
        # rather than inferred from the run having succeeded.
        for echoed in ("frame-mode " + VM_FRAME_MODE.upper(),
                       "invoke-mode " + VM_INVOKE_MODE, "field-mode " + VM_FIELD_MODE):
            if echoed not in out:
                return False, "tool did not report " + echoed + " in its vm output", out
    if mode in ("native", "vm-native"):
        if ("mode " + NATIVE_MODE) not in out:
            return False, "tool did not report mode " + NATIVE_MODE + " in its native output", out
    return True, None, out


VM_COUNT_RE = re.compile(r"\[lira-vm\] virtualized (\d+) methods")
NATIVE_COUNT_RE = re.compile(r"\[lira-native\] converted (\d+) methods")
SKIPPED_RE = re.compile(r"^\[lira-vm\] skipped (\S+): (.*)$", re.M)
REPORT_LINE_RE = re.compile(r"^(\S+)\t=>\t(\S+)$", re.M)


def converted_identities(work):
    """Identities the native pass actually converted, from work/conversion-report.txt.

    A count is not enough for vm-native: --vm-nativeize-runtime also converts the injected
    VM runtime, so `[lira-native] converted N` has a denominator the harness cannot know.
    The report is written from selection.resolved (Main.java:66), i.e. one `original => dest`
    line per explicitly requested identity, and never lists auto-selected runtime methods.
    That makes it the exact denominator in every mode.
    """
    reports = list(work.glob("run-*/conversion-report.txt"))
    if len(reports) != 1:
        return None
    report = reports[0]
    return {m[0] for m in REPORT_LINE_RE.findall(report.read_text(encoding="utf-8", errors="surrogateescape"))}


def coverage(mode, out, identities, work, native_identities=None, artifact=None):
    """Compare the tool's own accounting against what the fixture asked for.

    The tool exits 0 and merely logs `[lira-vm] skipped ...` when the lifter rejects a
    method, so a fixture can otherwise report `match` while most of its selection was never
    protected. The denominator is the requested list, not the eligible one, per
    08-Roadmap-and-Tasks.md P1-T4. Mirrors the assertions already in build-benchmarks.ps1.
    """
    skipped = [{"identity": m[0], "reason": m[1]} for m in SKIPPED_RE.findall(out)]
    problems = []
    counts = {}
    receipts = list(work.glob("run-*/capability-report.json"))
    if len(receipts) != 1 or artifact is None:
        problems.append("one machine-readable receipt and artifact required")
    else:
        try:
            if mode in ("vm", "vm-native"):
                problems.extend(verify_receipt(artifact, receipts[0], "java-vm", identities))
            if mode == "native" or native_identities:
                native_input = artifact.parent / "plain.jar"
                if mode == "vm-native":
                    stages = list(work.glob("run-*/vm-stage.jar"))
                    if len(stages) != 1: raise ValueError("native intermediate input missing")
                    native_input = stages[0]
                rec_json = json.loads(receipts[0].read_text(encoding="utf-8"))
                if rec_json.get("nativeModeRequested") != NATIVE_MODE or rec_json.get("nativeMode") != NATIVE_MODE:
                    problems.append("receipt nativeMode mismatch: requested=%s actual=%s expected=%s"
                                    % (rec_json.get("nativeModeRequested"), rec_json.get("nativeMode"), NATIVE_MODE))
                native_backend = ("direct-native" if NATIVE_MODE == "direct-required"
                                  else ("native-vm" if NATIVE_MODE == "native-vm-required" else "legacy-native"))
                problems.extend(verify_receipt(artifact, receipts[0], native_backend, identities if mode == "native" else native_identities,
                                               native_input=native_input))
        except (ValueError, KeyError, OSError) as error:
            problems.append("invalid artifact receipt: " + str(error))

    if mode in ("vm", "vm-native"):
        m = VM_COUNT_RE.search(out)
        counts["vm"] = int(m.group(1)) if m else None
        if counts["vm"] is None:
            problems.append("no [lira-vm] count line in the convert log")
        elif counts["vm"] != len(identities):
            problems.append("vm converted %d of %d requested" % (counts["vm"], len(identities)))

    want_native = set(native_identities or [])
    if want_native or mode == "native":
        m = NATIVE_COUNT_RE.search(out)
        counts["native"] = int(m.group(1)) if m else None
        if counts["native"] is None:
            problems.append("no [lira-native] count line in the convert log")
        got = converted_identities(work)
        check_against = set(identities) if mode == "native" else want_native
        if got is None:
            problems.append("conversion-report.txt missing; cannot verify per-identity coverage")
        else:
            counts["nativeReported"] = len(got)
            missing = sorted(check_against - got)
            if missing:
                problems.append("native did not convert: " + ", ".join(missing))
            if mode == "vm-native" and counts.get("native") is not None:
                # The report never lists auto-selected methods, so the gap between the tool's
                # count and the reported identities is the nativeized VM runtime. This is the
                # observable coverage of --vm-nativeize-runtime; ADR-003 S9's gate rejects the
                # runtime's three MethodHandle.invoke call sites, which shows up here as -3.
                counts["nativeRuntime"] = counts["native"] - len(got)

    return {
        "requested": len(identities),
        "counts": counts,
        "skipped": skipped,
        "complete": not problems,
        "problems": problems,
    }


def run_jar(jar_path, main_class, args, jvm_args, work_dir, timeout, log, runtime_java=None, extra_cp=()):
    cp = str(jar_path) + "".join(os.pathsep + str(e) for e in extra_cp if e)
    cmd = [str(runtime_java or java_exe()), "-Dfile.encoding=UTF-8"] + list(jvm_args) + \
          ["-cp", cp, main_class] + list(args)
    code, out, timed_out = run(cmd, work_dir, timeout)
    write_output(log, out)
    return code, out, timed_out


def load_fixtures(only):
    """Fixtures are declared in differential/fixtures.json; sources live in
    differential/fixtures/<id>/src. One manifest keeps the per-fixture metadata reviewable
    in a single diff instead of scattered across a dozen json files."""
    if not MANIFEST.exists():
        die("missing " + str(MANIFEST))
    data = json.loads(MANIFEST.read_text(encoding="utf-8", errors="surrogateescape"))
    fixtures = []
    seen = set()
    for entry in data["fixtures"]:
        fid = entry["id"]
        if not re.fullmatch(r"[a-z0-9][a-z0-9-]*", fid):
            die("unsafe fixture id: " + str(fid))
        if fid in seen:
            die("duplicate fixture id " + fid)
        seen.add(fid)
        entry = dict(entry)
        entry["_dir"] = FIXTURE_ROOT / fid
        if not (entry["_dir"] / "src").is_dir():
            die("fixture %s has no src dir at %s" % (fid, entry["_dir"]))
        if only and fid not in only:
            continue
        try:
            completion_contract(entry)
        except ValueError as error:
            die(str(error))
        fixtures.append(entry)
    if only:
        missing = [o for o in only if o not in seen]
        if missing:
            die("unknown fixtures: " + ", ".join(sorted(missing)))
    return fixtures


def selection_for(fx, mode):
    if mode == "vm":
        return fx.get("vmSelect")
    if mode == "vm-native" and "vmNativeSelect" in fx:
        return fx["vmNativeSelect"]
    return fx.get("nativeSelect")


def main():
    global TOOL_JAR, MANIFEST, FIXTURE_ROOT, VM_FRAME_MODE, VM_INVOKE_MODE, VM_FIELD_MODE, NATIVE_MODE
    ap = argparse.ArgumentParser()
    ap.add_argument("--modes", default="vm,native",
                    help="comma list of vm, native, vm-native")
    ap.add_argument("--fixtures", default="", help="comma list of fixture ids")
    ap.add_argument("--out", default="", help="artifact directory (default differential/build/<ts>)")
    ap.add_argument("--vm-seed", type=int, default=20261012)
    ap.add_argument("--vm-frame-mode", default="fresh",
                    help="stub frame policy passed to the tool: fresh or arena")
    ap.add_argument("--vm-invoke-mode", default="legacy",
                    help="invoke dispatch passed to the tool: legacy, typed-auto or typed-required")
    ap.add_argument("--vm-field-mode", default="legacy", choices=("legacy", "typed-auto", "typed-required"))
    ap.add_argument("--native-mode", default="legacy",
                    choices=("legacy", "direct-auto", "direct-required", "native-vm-auto", "native-vm-required"))
    ap.add_argument("--jvm-arg", action="append", default=[], help="additional payload JVM flag, also frozen for replay")
    ap.add_argument("--runtime-java", default="", help="payload JVM; tool/compiler remain JAVA_HOME")
    ap.add_argument("--tool-jar", default="", help="exact archived tool for reproducing failures")
    ap.add_argument("--manifest", default="", help="fixture manifest for reproducer/minimizer")
    ap.add_argument("--fixture-root", default="", help="source root for reproducer/minimizer")
    ap.add_argument("--keep", action="store_true", help="keep intermediate jars and work dirs")
    ap.add_argument("--report", default="", help="JSON report path (default <out>/report.json)")
    args = ap.parse_args()
    if args.tool_jar: TOOL_JAR = Path(args.tool_jar).resolve()
    if args.manifest: MANIFEST = Path(args.manifest).resolve()
    if args.fixture_root: FIXTURE_ROOT = Path(args.fixture_root).resolve()
    if args.vm_frame_mode not in ("fresh", "arena"):
        die("unknown --vm-frame-mode " + args.vm_frame_mode)
    VM_FRAME_MODE = args.vm_frame_mode
    if args.vm_invoke_mode not in ("legacy", "typed-auto", "typed-required"):
        die("unknown --vm-invoke-mode " + args.vm_invoke_mode)
    VM_INVOKE_MODE = args.vm_invoke_mode
    VM_FIELD_MODE = args.vm_field_mode
    NATIVE_MODE = args.native_mode

    modes = [m.strip() for m in args.modes.split(",") if m.strip()]
    for m in modes:
        if m not in ("vm", "native", "vm-native"):
            die("unknown mode " + m)
    only = {f.strip() for f in args.fixtures.split(",") if f.strip()}

    if not TOOL_JAR.exists():
        die("missing " + str(TOOL_JAR) + "; run gradle :jar first")
    if "native" in modes or "vm-native" in modes:
        if not os.environ.get("LIRA_CC"):
            print("warning: LIRA_CC unset, native conversion will use --cc auto", file=sys.stderr)

    stamp = time.strftime("%Y%m%d-%H%M%S")
    out_root = Path(args.out) if args.out else ROOT / "differential" / "build" / stamp
    out_root = out_root.resolve()
    report_path = Path(args.report).resolve() if args.report else out_root / "report.json"
    if out_root.exists() or report_path.exists():
        die("refusing to overwrite existing run/report: " + str(out_root))

    fixtures = load_fixtures(only)
    if not fixtures:
        die("no fixtures found under " + str(FIXTURE_ROOT))

    out_root.mkdir(parents=True, exist_ok=False)
    original_tool = TOOL_JAR
    frozen = out_root / "inputs"
    frozen.mkdir()
    TOOL_JAR = frozen / "lira-native.jar"
    shutil.copy2(original_tool, TOOL_JAR)
    if sha256(original_tool) != sha256(TOOL_JAR):
        die("tool changed while freezing")
    shutil.copy2(MANIFEST, frozen / "fixtures.json")
    shutil.copy2(ROOT / "tool-layout.json", frozen / "tool-layout.json")
    for script in Path(__file__).parent.glob("*.py"):
        shutil.copy2(script, frozen / script.name)
    with zipfile.ZipFile(TOOL_JAR) as tool:
        build_provenance = json.loads(tool.read("nativetool/build-provenance.json")) if "nativetool/build-provenance.json" in tool.namelist() else {"status": "unavailable"}
    for fx in fixtures:
        dst = frozen / fx["id"]
        shutil.copytree(fx["_dir"], dst)
        fx["_dir"] = dst
    _, source_sha, _ = run(["git", "rev-parse", "HEAD"], ROOT, 60)
    _, dirty, _ = run(["git", "status", "--porcelain=v1", "-uall"], ROOT, 60)
    _, patch, _ = run(["git", "diff", "--binary"], ROOT, 60)
    (frozen / "source.patch").write_text(patch, encoding="utf-8", errors="surrogateescape")

    java = str(java_exe())
    _, version_out, _ = run([java, "-version"], ROOT, 60)
    _, compiler_version, _ = run([str(javac_exe()), "-version"], ROOT, 60)
    runtime_java = args.runtime_java or java
    if not Path(runtime_java).is_file():
        die("missing runtime JVM: " + runtime_java)
    _, runtime_version, _ = run([runtime_java, "-version"], ROOT, 60)

    results = []
    deps_by_fid = {}
    for fx in fixtures:
        fid = fx["id"]
        fx_out = out_root / fid
        fx_out.mkdir(parents=True, exist_ok=True)
        classes = fx_out / "classes"
        main_class = fx["main"]
        timeout = int(fx.get("timeoutSeconds", 60))
        print("[%s] compiling" % fid, flush=True)
        ok, err = compile_fixture(fx["_dir"], classes, fx_out / "javac.log", fx.get("generatorMain"))
        if not ok:
            results.append(record(fid, "harness-error", {}, err))
            print("  harness-error: %s" % err, flush=True)
            continue
        plain_jar = fx_out / "plain.jar"
        ok, err = make_jar(classes, plain_jar, main_class, fx_out / "jar.log",
                           fx.get("jarExcludes", ()))
        if not ok:
            results.append(record(fid, "harness-error", {}, err))
            print("  harness-error: %s" % err, flush=True)
            continue
        # R7-R9: external dependencies are compiled from dep-src/, bound at
        # conversion via --classpath and present on every runtime classpath,
        # exactly like the audit's dependency.jar setup.
        dep_jar = None
        if (fx["_dir"] / "dep-src").is_dir():
            dep_classes = fx_out / "dep-classes"
            dep_jar = fx_out / "dep.jar"
            ok, err = make_jar(dep_classes, dep_jar, main_class, fx_out / "dep-jar.log")
            if not ok:
                results.append(record(fid, "harness-error", {}, err))
                print("  harness-error: %s" % err, flush=True)
                continue
            # R11: runtime dependencies are part of the versioned run schema so a
            # replay can pre-validate them (frozen copy + hash) and put them on every
            # plain/variant classpath instead of silently comparing shared failures.
            deps_by_fid[fid] = [{"path": fid + "/dep.jar", "sha256": sha256(dep_jar)}]

        plain_dir = fx_out / "run-plain"
        plain_dir.mkdir(exist_ok=True)
        pcode, pout, pto = run_jar(plain_jar, main_class, fx.get("args", []),
                                   list(fx.get("jvmArgs", [])) + args.jvm_arg, plain_dir, timeout, fx_out / "run-plain.log", runtime_java,
                                   extra_cp=[dep_jar] if dep_jar else [])
        oracle, plain_diagnostics = jni_diagnostics(pout, fx.get("allowJvmDiagnostics", []))
        write_output(fx_out / "plain.normalized.txt", oracle)
        failure = completion_failure(completion_contract(fx), pcode, oracle, pto, plain_dir)
        if failure:
            results.append(record(fid, "baseline-invalid", {"plain": {
                "status": "baseline-invalid", "exitCode": pcode, "timedOut": pto,
                "completionPassed": False, "reason": failure}}, failure))
            print("  baseline-invalid: " + failure, flush=True)
            continue

        per_mode = {"plain": {"exitCode": pcode, "timedOut": False, "completionPassed": True, "jniDiagnostics": plain_diagnostics}}
        worst = "match"
        for mode in modes:
            identities = selection_for(fx, mode)
            expect = (fx.get("expect") or {}).get(mode, "match" if identities else "skip")
            if not identities:
                per_mode[mode] = {"status": "skip", "reason": "no selection for this backend"}
                if expect != "skip":
                    worst = worse(worst, "mismatch")
                    per_mode[mode]["status"] = "mismatch"
                    per_mode[mode]["reason"] = "fixture declares no selection but expects " + expect
                print("  %-9s skip" % mode, flush=True)
                continue

            sel = fx_out / ("%s-select.txt" % mode)
            write_selection(sel, identities)
            marker = None
            marker_ids = None
            if mode == "vm-native":
                marker_ids = fx.get("nativeRuntimeSelect") or fx.get("nativeSelect")
                if marker_ids:
                    marker = fx_out / ("%s-marker.txt" % mode)
                    write_selection(marker, marker_ids)
                else:
                    per_mode[mode] = {"status": "convert-failed",
                                      "reason": "vm-native needs --select to start the native pass; "
                                                "fixture declares no nativeRuntimeSelect or nativeSelect"}
                    worst = worse(worst, "convert-failed")
                    print("  %-9s CONVERT-FAILED (no marker selection)" % mode, flush=True)
                    continue
            variant_jar = fx_out / ("%s.jar" % mode)
            work = fx_out / ("%s-work" % mode)
            work.mkdir(exist_ok=True)
            ok, cerr, cout = convert(mode, plain_jar, variant_jar, work, sel, args.vm_seed,
                                     fx_out / ("%s-convert.log" % mode), marker,
                                     classpath=dep_jar)
            if ok is True:
                cov = coverage(mode, cout, identities, work, marker_ids, variant_jar)
                per_mode[mode] = {"coverage": cov}
                if expect == "reject":
                    per_mode[mode].update({"status": "convert-rejected", "exitCode": 0,
                                           "reason": "conversion was expected to be rejected but succeeded"})
                    worst = worse(worst, "convert-rejected")
                    print("  %-9s UNEXPECTED-ACCEPT" % mode, flush=True)
                    continue
                if not cov["complete"]:
                    per_mode[mode].update({
                        "status": "incomplete-selection",
                        "reason": "; ".join(cov["problems"]),
                        "skipped": cov["skipped"]})
                    worst = worse(worst, "incomplete-selection")
                    print("  %-9s INCOMPLETE %s" % (mode, "; ".join(cov["problems"])), flush=True)
                    continue
                rdir = fx_out / ("run-" + mode)
                rdir.mkdir(exist_ok=True)
                code, out, timed_out = run_jar(variant_jar, main_class, fx.get("args", []),
                                               list(fx.get("jvmArgs", [])) + args.jvm_arg, rdir, timeout,
                                               fx_out / ("run-%s.log" % mode), runtime_java,
                                               extra_cp=[dep_jar] if dep_jar else [])
                got, diagnostics = jni_diagnostics(out, fx.get("allowJvmDiagnostics", []))
                write_output(fx_out / (mode + ".normalized.txt"), got)
                crashed = any(next(rdir.glob(m + "*"), None) is not None for m in CRASH_MARKERS) or (code is not None and code != 0 and (
                    "SIGSEGV" in out or "EXCEPTION_ACCESS_VIOLATION" in out
                    or "Internal Error" in out or code < 0))
                if timed_out:
                    status = "timeout"
                elif crashed:
                    status = "run-crashed"
                elif got == oracle and code == pcode:
                    status = "match"
                elif code != pcode:
                    status = "run-failed"
                else:
                    status = "mismatch"
                per_mode[mode].update({"status": status, "exitCode": code,
                                       "strictOutputMatch": out == pout, "jniDiagnostics": diagnostics,
                                       "plainExitCode": pcode, "timedOut": timed_out})
                if status != "match":
                    per_mode[mode]["diff"] = unified_diff(oracle, got, mode)
                    worst = worse(worst, status)
                print("  %-9s %s" % (mode, status), flush=True)
            elif ok == "timeout":
                per_mode[mode] = {"status": "timeout", "reason": "conversion timed out"}
                worst = worse(worst, "timeout")
                print("  %-9s convert TIMEOUT" % mode, flush=True)
            else:
                if expect == "reject" and expected_rejection(fx, mode, cout, identities, variant_jar) and receipt_rejection(fx, mode, work):
                    per_mode[mode] = {"status": "reject", "reason": "rejected as expected: " + str(cerr)}
                    print("  %-9s reject (expected)" % mode, flush=True)
                else:
                    per_mode[mode] = {"status": "convert-failed", "reason": str(cerr),
                                      "log": "%s-convert.log" % mode}
                    worst = worse(worst, "convert-failed")
                    print("  %-9s CONVERT-FAILED %s" % (mode, cerr), flush=True)

        results.append({"id": fid, "title": fx.get("title", ""), "status": worst,
                        "audit": fx.get("audit", ""), "modes": per_mode,
                        "oracleExitCode": pcode})
        if not args.keep:
            # Keep receipts, compiler logs, generated input, class files and all exact jars.
            # Only disposable Zig caches are removed, after proving their resolved scope.
            for cache in list(fx_out.glob("*-work/run-*/*/zig-cache")) + list(fx_out.glob("*-work/run-*/*/.zig-cache")):
                cache.resolve().relative_to(out_root)
                shutil.rmtree(cache)

    contracts = {fx["id"]: completion_contract(fx) for fx in fixtures}
    for result in results:
        fid = result["id"]
        result["runtimeDependencies"] = deps_by_fid.get(fid, [])
        plain = result["modes"].get("plain", {})
        oracle_path = out_root / fid / "plain.normalized.txt"
        result["oracle"] = {
            "valid": plain.get("completionPassed") is True and oracle_path.is_file(),
            "expectedExitCode": contracts[fid]["expectedExitCode"],
            "completion": contracts[fid],
            "normalizedOutput": {"path": fid + "/plain.normalized.txt", "sha256": sha256(oracle_path)} if oracle_path.is_file() else None,
            "completionRule": "fixture-contract-and-exact-output",
        }
    counts = {}
    for r in results:
        counts[r["status"]] = counts.get(r["status"], 0) + 1
    report = {
        "schemaVersion": 3,
        "generatedUtc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "javaVersion": version_out.strip(),
        "runtimeJava": runtime_java,
        "runtimeJavaVersion": runtime_version.strip(),
        "compiler": {"path": str(javac_exe()), "sha256": sha256(javac_exe()),
                     "version": compiler_version.strip(), "flags": ["--release", "8", "-encoding", "UTF-8", "-nowarn"]},
        "source": {"head": source_sha.strip(), "status": dirty, "patch": str(frozen / "source.patch"),
                   "note": "run-time source snapshot; tool build provenance is recorded separately"},
        "toolBuild": build_provenance,
        "toolJar": str(TOOL_JAR),
        "toolJarSha256": sha256(TOOL_JAR),
        "vmSeed": args.vm_seed,
        "vmFrameMode": VM_FRAME_MODE,
        "vmInvokeMode": VM_INVOKE_MODE,
        "vmFieldMode": VM_FIELD_MODE,
        "nativeMode": NATIVE_MODE,
        "extraJvmArgs": args.jvm_arg,
        "modes": modes,
        "liras": {"LIRA_CC": os.environ.get("LIRA_CC", "")},
        "counts": counts,
        "outcomes": {key: sum(m.get("status") == status for r in results for m in r["modes"].values())
                     for key, status in [("executionMatch", "match"), ("expectedRejection", "reject"),
                                         ("incompleteSelection", "incomplete-selection")]},
        "artifacts": {p.relative_to(out_root).as_posix(): sha256(p) for p in sorted(out_root.rglob("*"))
                      if p.is_file() and (p.suffix in (".jar", ".class", ".dll", ".c", ".h", ".log", ".json", ".txt", ".java", ".patch")
                                          or p.name.startswith(CRASH_MARKERS))},
        "fixtures": results,
    }
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", errors="surrogateescape")

    print("\n=== differential summary ===")
    print("frame-mode: " + VM_FRAME_MODE)
    for r in results:
        print("%-26s %s" % (r["id"], r["status"]))
    print("totals: " + ", ".join("%s=%d" % (k, counts[k]) for k in STATUS_ORDER if k in counts))
    print("report: " + str(report_path))
    bad = [r["id"] for r in results
           if r["status"] not in ("match", "skip", "reject")]
    return 1 if bad else 0


def record(fid, status, modes, reason):
    return {"id": fid, "title": "", "status": status, "audit": "",
            "modes": modes or {"harness": {"status": status, "reason": reason}}}


def worse(a, b):
    return a if STATUS_ORDER.index(a) >= STATUS_ORDER.index(b) else b


def unified_diff(oracle, got, mode):
    import difflib
    return "".join(difflib.unified_diff(oracle.splitlines(True), got.splitlines(True),
                                        "plain", mode, n=1))


def sha256(path):
    import hashlib
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


if __name__ == "__main__":
    raise SystemExit(main())
