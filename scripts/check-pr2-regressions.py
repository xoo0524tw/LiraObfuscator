"""Reproducible end-to-end runtime & security regression suite for PR #2 hardening fixes:
- C1: PC-0 loop entry pre-header (DirectC + NativeVM)
- C2: 3+ op arithmetic fusion chain correctness (NativeVM)
- C3: >256 simultaneously live local references (DirectC + NativeVM)
- C4: Reentrant legacy-native -> DirectC / NativeVM -> legacy-native g_ctx preservation
- H1: MBA constant anti-folding check across balanced(-O2), speed(-O3), size(-Os)
- H3: Handler PHI + exception register copy ordering (NativeVM)
- C7(a): --merge positive roundtrip (Native-only AND VM+Native cross-second rebuild) + 7 fail-closed negatives
- C7(b): --vm-nativeize-runtime under --native-mode direct-required produces 0 legacy native fallbacks
- S5b small-JAR: LIRA_NATIVE_ENVELOPE_SEED couples flow predicates without LIRA_FORCE_FULL_SIZE_FEATURES
"""
import argparse
import hashlib
import json
import os
import platform
import shutil
import struct
import subprocess
import sys
import time
import zipfile
from pathlib import Path
from envelope_inspect import expected_envelope_signed, parse_envelope_invokestatic_sites
from tool_paths import backend_command

PROBE_JAVA = r'''package pr2;

import java.util.ArrayList;

public class RegressionProbe {
    // C1: javac emits back-edge to PC 0 (iload_1; ifeq ...)
    public static int gcdAtPc0Direct(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    public static int gcdAtPc0Nvm(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    // C2: 3-op and 4-op chains for NativeVM fusion
    public static int chain3AddMulAdd(int a, int b, int c, int d) {
        return (((a + b) * c) + d);
    }

    public static int chain3MulAddMul(int a, int b, int c, int d) {
        return (((a * b) + c) * d);
    }

    public static int chain4XorAddMulSub(int a, int b, int c, int d, int e) {
        return ((((a ^ b) + c) * d) - e);
    }

    // C3: >256 live local references created in one method call
    public static int liveRefs350Direct(int seed) {
        Object[] hold = new Object[350];
        int acc = seed;
        for (int i = 0; i < 350; i++) {
            StringBuilder sb = new StringBuilder();
            sb.append("D").append(i).append(":").append(seed ^ i);
            String s = sb.toString();
            Integer boxed = Integer.valueOf((i * 17) ^ seed);
            hold[i] = s;
            acc = (acc * 31) ^ s.hashCode() ^ boxed.intValue();
        }
        for (int i = 0; i < 350; i++) {
            acc ^= hold[i].toString().length() * (i + 1);
        }
        return acc;
    }

    public static int liveRefs350Nvm(int seed) {
        Object[] hold = new Object[350];
        int acc = seed;
        for (int i = 0; i < 350; i++) {
            StringBuilder sb = new StringBuilder();
            sb.append("N").append(i).append(":").append(seed ^ i);
            String s = sb.toString();
            Integer boxed = Integer.valueOf((i * 19) ^ seed);
            hold[i] = s;
            acc = (acc * 29) ^ s.hashCode() ^ boxed.intValue();
        }
        for (int i = 0; i < 350; i++) {
            acc ^= hold[i].toString().length() * (i + 3);
        }
        return acc;
    }

    // C4: reentrant legacy -> direct -> nvm -> legacy
    public static int directCallee(int x) {
        String s = new StringBuilder("dir-").append(x).toString();
        return s.hashCode() ^ (x * 13);
    }

    public static int nvmCallee(int x) {
        String s = new StringBuilder("nvm-").append(x).toString();
        return s.hashCode() ^ (x * 17);
    }

    public static int legacyOuter(int x) {
        ArrayList<String> list = new ArrayList<String>();
        list.add("before-" + x);
        int d = directCallee(x + 1);
        list.add("mid-" + d);
        int n = nvmCallee(d ^ x);
        list.add("after-" + n);
        int sum = 0;
        for (int i = 0; i < list.size(); i++) {
            sum = (sum * 31) ^ list.get(i).hashCode();
        }
        return sum ^ d ^ n;
    }

    // H1: distinct 32-bit and 64-bit magic constants for MBA anti-folding inspection
    public static long mbaConstProbe(int x) {
        int a = (x ^ 0x13572468) + 0x5A3C7E19;
        long b = (((long) x) ^ 0x246813579BDF0246L) + 0x1133557799BBDDFFL;
        return b ^ ((long) a);
    }

    // H3: handler PHI + exception value live simultaneously across catch & nested throw
    public static int nestedHandlerPhiNvm(int mode) {
        Throwable prev = null;
        int acc = 10;
        for (int round = 0; round < 3; round++) {
            try {
                if (round == 0) {
                    acc += 7;
                    if ((mode & 1) != 0) throw new IllegalArgumentException("r0:" + acc);
                } else if (round == 1) {
                    acc += 13;
                    if ((mode & 2) != 0) throw new IllegalStateException("r1:" + acc);
                } else {
                    acc += 19;
                    if ((mode & 4) != 0) throw new ArithmeticException("r2:" + acc);
                }
                acc ^= 0x55;
            } catch (RuntimeException ex) {
                int prevLen = prev == null ? 0 : prev.getMessage().length();
                acc = (acc * 31) ^ ex.getMessage().hashCode() ^ prevLen;
                prev = ex;
            }
        }
        return acc ^ (prev == null ? 0 : prev.getClass().getSimpleName().hashCode());
    }

    // Simple helper for VM virtualization in C7(a)/(b)
    public static int vmWork(int x) {
        int r = x;
        for (int i = 0; i < 6; i++) {
            r = (r * 7) ^ (i + 11);
        }
        return r;
    }

    public static void main(String[] args) {
        System.out.println("c1_dir=" + gcdAtPc0Direct(1071, 462) + "," + gcdAtPc0Direct(48, 18));
        System.out.println("c1_nvm=" + gcdAtPc0Nvm(1071, 462) + "," + gcdAtPc0Nvm(48, 18));
        System.out.println("c2=" + chain3AddMulAdd(7, 11, 13, 17)
                + "," + chain3MulAddMul(7, 11, 13, 17)
                + "," + chain4XorAddMulSub(7, 11, 13, 17, 19));
        System.out.println("c3_dir=" + liveRefs350Direct(0x4242));
        System.out.println("c3_nvm=" + liveRefs350Nvm(0x4242));
        System.out.println("c4=" + legacyOuter(99));
        System.out.println("h1=" + mbaConstProbe(12345));
        System.out.println("h3=" + nestedHandlerPhiNvm(7) + "," + nestedHandlerPhiNvm(5) + "," + nestedHandlerPhiNvm(0));
        System.out.println("vm=" + vmWork(42));
    }
}
'''

SMALL_JAR_JAVA = r'''package tiny;

public class TinyFlow {
    public static int compute(int x) {
        int acc = x ^ 0x1234;
        for (int i = 0; i < 6; i++) {
            if (((acc + i) & 1) == 0) {
                acc = (acc * 31) + (i * 7) + 3;
            } else {
                acc = (acc ^ (i * 19)) - 5;
            }
        }
        return acc;
    }

    public static void main(String[] args) {
        System.out.println("tiny=" + compute(42));
    }
}
'''


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(cmd, log_path: Path, env=None, allow_fail=False):
    proc = subprocess.run([str(x) for x in cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env)
    log_path.write_bytes(proc.stdout)
    out = proc.stdout.decode("utf-8", "replace")
    if proc.returncode != 0 and not allow_fail:
        raise RuntimeError(f"Command failed ({proc.returncode}): {cmd}\nLog: {log_path}\n{out[:2000]}")
    return proc.returncode, out


def exe(home: Path, name: str) -> Path:
    suffix = ".exe" if os.name == "nt" else ""
    return home / "bin" / f"{name}{suffix}"


def build_jar(javac: Path, src_dir: Path, cls_dir: Path, jar_path: Path, sources: dict):
    src_dir.mkdir(parents=True, exist_ok=True)
    cls_dir.mkdir(parents=True, exist_ok=True)
    files = []
    for rel, content in sources.items():
        p = src_dir / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding="utf-8")
        files.append(str(p))
    subprocess.run([str(javac), "--release", "8", "-d", str(cls_dir)] + files, check=True)
    with zipfile.ZipFile(jar_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for cf in sorted(cls_dir.rglob("*.class")):
            zf.write(cf, cf.relative_to(cls_dir).as_posix())


def run_probe_dual(java17: Path, java8: Path, jar_path: Path, expected: str, out_dir: Path, tag: str):
    for label, java_bin in [("jdk17", java17), ("java8", java8)]:
        _, out = run([java_bin, "-Xverify:all", "-cp", jar_path, "pr2.RegressionProbe"], out_dir / f"{tag}-{label}.log")
        if out.strip() != expected.strip():
            raise AssertionError(f"[{tag}/{label}] Oracle mismatch!\nExpected:\n{expected}\nGot:\n{out}")


def find_single_run_dir(work_root: Path) -> Path:
    runs = sorted(work_root.glob("run-*"))
    if len(runs) != 1:
        raise AssertionError(f"Expected 1 run-* dir in {work_root}, got {runs}")
    return runs[0]


def java_version_line(java_bin: Path) -> str:
    proc = subprocess.run([str(java_bin), "-version"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    text = proc.stdout.decode("utf-8", "replace").strip()
    return text.splitlines()[0] if text else "unknown"


def resolve_compiler(preference: Path) -> Path:
    if preference.is_file():
        return preference.absolute()
    match = shutil.which(str(preference))
    if match is None:
        raise FileNotFoundError(f"Compiler not found: {preference}")
    # Toolchain determines the invocation form from the selected filename.
    return Path(match).absolute()


def archive_inputs(out: Path, tool: Path, runner: Path) -> dict[str, str]:
    inputs = {"tool/lira.jar": tool, f"scripts/{runner.name}": runner}
    for name in ("envelope_inspect.py", "tool_paths.py"):
        inputs[f"scripts/{name}"] = runner.with_name(name)
    hashes = {}
    for relative, source in inputs.items():
        destination = out / relative
        destination.parent.mkdir(exist_ok=True)
        source_hash = sha256(source)
        shutil.copy2(source, destination)
        if sha256(destination) != source_hash:
            raise RuntimeError(f"Input changed while archiving: {source}")
        hashes[relative] = source_hash
    return hashes


def check_strict_runtime_coverage(report: dict) -> dict:
    runtime = report["autoRuntimeMethods"]
    converted = {
        row["resolved"] for row in runtime
        if row.get("status") == "converted" and row.get("converted") is True
    }
    rejected = {
        row["resolved"] for row in runtime
        if row.get("status") == "rejected" and row.get("converted") is False and row.get("reasonCode")
    }
    native_rows = [row for row in report["methods"] if row.get("selection") == "auto-runtime"]
    direct = {
        row["resolved"] for row in native_rows
        if row.get("status") == "converted" and row.get("converted") is True and row.get("actualBackend") == "direct-native"
    }
    # The frozen fixture selects one explicit DirectC method plus 121 VM runtime methods.
    if (len(runtime), len(converted), len(rejected)) != (121, 76, 45) or converted & rejected:
        raise AssertionError(f"C7(b) incomplete VM runtime coverage: {len(converted)} converted, {len(rejected)} rejected, {len(runtime)} total")
    if (direct != converted or len(native_rows) != len(converted)
            or report.get("nativeDirectMethodCount") != 1 + len(converted)
            or report.get("nativeLegacyMethodCount") != 0):
        raise AssertionError("C7(b) expected every accepted VM runtime method in DirectC and no legacy fallback")
    return {
        "status": "PASS",
        "nativeDirectMethodCount": report["nativeDirectMethodCount"],
        "nativeLegacyMethodCount": report["nativeLegacyMethodCount"],
        "autoRuntimeMethods": {"total": len(runtime), "direct": len(direct), "rejected": len(rejected)},
    }


def write_hash_manifest(out: Path, inputs: dict[str, str]):
    for relative, digest in inputs.items():
        if sha256(out / relative) != digest:
            raise RuntimeError(f"Archived input changed during the run: {relative}")
    files = [out / relative for relative in inputs]
    files.extend(path for path in out.iterdir() if path.is_file())
    for dirname in ("src", "c4-src", "tiny-src"):
        files.extend((out / dirname).rglob("*.java"))
    files.extend(path for path in out.glob("work-*/run-*/windows-x64/*")
                 if path.name in {"native.dll", "reflect.dll", "native.bin", "reflect.bin", "identity.txt"})
    rows = [f"{sha256(path)}  {path.relative_to(out).as_posix()}" for path in sorted(files)]
    (out / "SHA256SUMS.txt").write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--tool-jar", type=Path, required=True)
    ap.add_argument("--java17-home", type=Path, required=True)
    ap.add_argument("--java8-home", type=Path, required=True)
    ap.add_argument("--cc", type=Path, required=True)
    ap.add_argument("--cache-dir", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    args = ap.parse_args()

    out = args.out.resolve()
    runner = Path(__file__).resolve()
    tool_input = args.tool_jar.resolve()
    compiler = resolve_compiler(args.cc)
    out.mkdir(parents=True, exist_ok=False)
    args.cache_dir.mkdir(parents=True, exist_ok=True)
    input_hashes = archive_inputs(out, tool_input, runner)
    tool = out / "tool/lira.jar"
    compiler_hash = sha256(compiler)
    version_flag = "version" if compiler.name.startswith("zig") else "--version"
    _, compiler_version = run([compiler, version_flag], out / "compiler-version.log")

    java17 = exe(args.java17_home.resolve(), "java")
    javac17 = exe(args.java17_home.resolve(), "javac")
    javap17 = exe(args.java17_home.resolve(), "javap")
    java8 = exe(args.java8_home.resolve(), "java")

    def bcmd(extra_args):
        return backend_command(java17, tool, "--cc", compiler, *extra_args)

    artifacts = {}

    # 1. Compile RegressionProbe.jar & record oracle output
    probe_jar = out / "probe.jar"
    build_jar(javac17, out / "src", out / "cls", probe_jar, {"pr2/RegressionProbe.java": PROBE_JAVA})
    artifacts["probe.jar"] = sha256(probe_jar)
    _, oracle = run([java17, "-Xverify:all", "-cp", probe_jar, "pr2.RegressionProbe"], out / "oracle-jdk17.log")
    _, oracle8 = run([java8, "-Xverify:all", "-cp", probe_jar, "pr2.RegressionProbe"], out / "oracle-java8.log")
    assert oracle.strip() == oracle8.strip(), f"JDK17 vs Java8 oracle mismatch:\n{oracle}\nvs\n{oracle8}"
    print("[probe] oracle recorded cleanly")

    results = {}

    # 2. C1 + C3 (DirectC) + H1 across balanced(-O2), speed(-O3), size(-Os)
    sel_direct = out / "sel-direct.txt"
    sel_direct.write_text("\n".join([
        "pr2/RegressionProbe#gcdAtPc0Direct#(II)I",
        "pr2/RegressionProbe#liveRefs350Direct#(I)I",
        "pr2/RegressionProbe#mbaConstProbe#(I)J",
        "pr2/RegressionProbe#directCallee#(I)I",
    ]) + "\n", encoding="utf-8")

    magic32_le = struct.pack("<I", 0x13572468)
    magic32b_le = struct.pack("<I", 0x5A3C7E19)
    magic64_le = struct.pack("<Q", 0x246813579BDF0246)
    magic64b_le = struct.pack("<Q", 0x1133557799BBDDFF)

    for prof in ("balanced", "speed", "size"):
        p_out = out / f"direct-{prof}.jar"
        p_work = out / f"work-direct-{prof}"
        p_rep = out / f"report-direct-{prof}.json"
        run(bcmd([
            "--in", probe_jar, "--out", p_out, "--work", p_work, "--report", p_rep,
            "--select", sel_direct, "--native-mode", "direct-required",
            "--native-opt-profile", prof, "--targets", "windows-x64",
            "--native-cache-dir", args.cache_dir,
        ]), out / f"build-direct-{prof}.log")
        artifacts[p_out.name] = sha256(p_out)
        run_probe_dual(java17, java8, p_out, oracle, out, f"direct-{prof}")
        run_dir = find_single_run_dir(p_work)
        dlls = [d for d in (run_dir / "windows-x64").glob("*.dll") if "reflect" not in d.name.lower()]
        assert dlls, f"No native DLL found in {run_dir / 'windows-x64'}"
        dll_bytes = dlls[0].read_bytes()
        for label, needle in [("magic32", magic32_le), ("magic32b", magic32b_le), ("magic64", magic64_le), ("magic64b", magic64b_le)]:
            if needle in dll_bytes:
                raise AssertionError(f"H1 FAIL: plaintext {label} bytes found in {dlls[0]} under profile={prof}")
        rep = json.loads(p_rep.read_text(encoding="utf-8"))
        assert rep.get("nativeDirectMethodCount", 0) == 4, f"Expected 4 direct methods: {rep}"
        assert rep.get("nativeLegacyMethodCount", -1) == 0, f"Expected 0 legacy methods: {rep}"
    results["C1_C3_H1_direct_all_profiles"] = "PASS"
    print("[probe] C1 + C3 (DirectC) + H1 (anti-folding across balanced/speed/size) PASS")

    # 3. C1 + C2 + C3 + H3 (NativeVM): native-vm-required
    sel_nvm = out / "sel-nvm.txt"
    sel_nvm.write_text("\n".join([
        "pr2/RegressionProbe#gcdAtPc0Nvm#(II)I",
        "pr2/RegressionProbe#chain3AddMulAdd#(IIII)I",
        "pr2/RegressionProbe#chain3MulAddMul#(IIII)I",
        "pr2/RegressionProbe#chain4XorAddMulSub#(IIIII)I",
        "pr2/RegressionProbe#liveRefs350Nvm#(I)I",
        "pr2/RegressionProbe#nestedHandlerPhiNvm#(I)I",
        "pr2/RegressionProbe#nvmCallee#(I)I",
    ]) + "\n", encoding="utf-8")
    nvm_out = out / "nvm.jar"
    nvm_work = out / "work-nvm"
    nvm_rep = out / "report-nvm.json"
    run(bcmd([
        "--in", probe_jar, "--out", nvm_out, "--work", nvm_work, "--report", nvm_rep,
        "--native-vm-select", sel_nvm, "--native-mode", "native-vm-required",
        "--targets", "windows-x64", "--native-cache-dir", args.cache_dir,
    ]), out / "build-nvm.log")
    artifacts[nvm_out.name] = sha256(nvm_out)
    run_probe_dual(java17, java8, nvm_out, oracle, out, "nvm")
    nvm_rep_j = json.loads(nvm_rep.read_text(encoding="utf-8"))
    assert nvm_rep_j.get("nativeVmMethodCount", 0) == 7, f"Expected 7 NativeVM methods: {nvm_rep_j}"
    assert nvm_rep_j.get("nativeLegacyMethodCount", -1) == 0, f"Expected 0 legacy methods: {nvm_rep_j}"
    results["C1_C2_C3_H3_native_vm"] = "PASS"
    print("[probe] C1 + C2 + C3 + H3 (NativeVM) PASS")

    # 4. C4: Reentrant legacy-native -> DirectC AND NativeVM -> legacy-native
    sel_c4_legacy = out / "sel-c4-legacy.txt"
    sel_c4_legacy.write_text("pr2/RegressionProbe#legacyOuter#(I)I\n", encoding="utf-8")
    sel_c4_nvm = out / "sel-c4-nvm.txt"
    sel_c4_nvm.write_text("pr2/RegressionProbe#nvmCallee#(I)I\n", encoding="utf-8")
    c4a_out = out / "c4a.jar"
    c4a_work = out / "work-c4a"
    c4a_rep = out / "report-c4a.json"
    run(bcmd([
        "--in", probe_jar, "--out", c4a_out, "--work", c4a_work, "--report", c4a_rep,
        "--select", sel_c4_legacy, "--native-vm-select", sel_c4_nvm,
        "--native-mode", "legacy", "--targets", "windows-x64",
        "--native-cache-dir", args.cache_dir,
    ]), out / "build-c4a.log")
    artifacts[c4a_out.name] = sha256(c4a_out)
    run_probe_dual(java17, java8, c4a_out, oracle, out, "c4a-legacy-to-nvm")
    c4a_j = json.loads(c4a_rep.read_text(encoding="utf-8"))
    assert c4a_j.get("nativeLegacyMethodCount") == 1 and c4a_j.get("nativeVmMethodCount") == 1, f"C4a counts: {c4a_j}"

    c4_src = r'''package pr2;
public class ReentrantProbe {
    private static final Object LOCK = new Object();
    public static int directLeaf(int x) {
        String s = new StringBuilder("d:").append(x).toString();
        return s.hashCode() ^ (x * 7);
    }
    public static int nvmLeaf(int x) {
        String s = new StringBuilder("n:").append(x).toString();
        return s.hashCode() ^ (x * 11);
    }
    public static int legacyCaller(int x) {
        String before;
        int d;
        int n;
        String after;
        synchronized (LOCK) {
            before = new StringBuilder("b:").append(x + 3).toString();
            d = directLeaf(x + 1);
            n = nvmLeaf(d ^ x);
            after = new StringBuilder("a:").append(d).append(":").append(n).toString();
        }
        return before.hashCode() ^ after.hashCode() ^ d ^ n;
    }
    public static void main(String[] args) {
        System.out.println("reentrant=" + legacyCaller(55));
    }
}
'''
    c4_jar = out / "c4.jar"
    build_jar(javac17, out / "c4-src", out / "c4-cls", c4_jar, {"pr2/ReentrantProbe.java": c4_src})
    _, c4_oracle = run([java17, "-Xverify:all", "-cp", c4_jar, "pr2.ReentrantProbe"], out / "c4-oracle.log")
    sel_c4b_sel = out / "sel-c4b-sel.txt"
    sel_c4b_sel.write_text("pr2/ReentrantProbe#legacyCaller#(I)I\npr2/ReentrantProbe#directLeaf#(I)I\n", encoding="utf-8")
    sel_c4b_nvm = out / "sel-c4b-nvm.txt"
    sel_c4b_nvm.write_text("pr2/ReentrantProbe#nvmLeaf#(I)I\n", encoding="utf-8")
    c4b_out = out / "c4b.jar"
    c4b_work = out / "work-c4b"
    c4b_rep = out / "report-c4b.json"
    run(bcmd([
        "--in", c4_jar, "--out", c4b_out, "--work", c4b_work, "--report", c4b_rep,
        "--select", sel_c4b_sel, "--native-vm-select", sel_c4b_nvm,
        "--native-mode", "direct-auto", "--targets", "windows-x64",
        "--native-cache-dir", args.cache_dir,
    ]), out / "build-c4b.log")
    artifacts[c4b_out.name] = sha256(c4b_out)
    c4b_j = json.loads(c4b_rep.read_text(encoding="utf-8"))
    assert c4b_j.get("nativeLegacyMethodCount") == 1, f"Expected legacyCaller in legacy: {c4b_j}"
    assert c4b_j.get("nativeDirectMethodCount") == 1, f"Expected directLeaf in direct: {c4b_j}"
    assert c4b_j.get("nativeVmMethodCount") == 1, f"Expected nvmLeaf in nvm: {c4b_j}"
    for label, jb in [("jdk17", java17), ("java8", java8)]:
        _, got = run([jb, "-Xverify:all", "-cp", c4b_out, "pr2.ReentrantProbe"], out / f"c4b-{label}.log")
        assert got.strip() == c4_oracle.strip(), f"C4b mismatch on {label}: {got} vs {c4_oracle}"
    results["C4_reentrant_legacy_direct_nvm"] = "PASS"
    print("[probe] C4 (reentrant legacy -> DirectC & NativeVM -> legacy) PASS")

    # 5. C7(a): --merge positive (Native-only AND VM+Native across >2s ZIP timestamp boundary) + 7 fail-closed negatives
    merge_sel_a = out / "merge-sel-a.txt"
    merge_sel_a.write_text("pr2/RegressionProbe#directCallee#(I)I\n", encoding="utf-8")
    merge_sel_b = out / "merge-sel-b.txt"
    merge_sel_b.write_text("pr2/RegressionProbe#nvmCallee#(I)I\n", encoding="utf-8")
    merge_vm_sel = out / "merge-vm-sel.txt"
    merge_vm_sel.write_text("pr2/RegressionProbe#vmWork#(I)I\n", encoding="utf-8")

    seed_hex = "0x123456789ABCDEF0"
    m_src_out = out / "merge-src.jar"
    m_src_work = out / "work-merge-src"
    m_src_rep = out / "report-merge-src.json"
    run(bcmd([
        "--in", probe_jar, "--out", m_src_out, "--work", m_src_work, "--report", m_src_rep,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA",
        "--targets", "windows-x64", "--native-cache-dir", args.cache_dir,
    ]), out / "build-merge-src.log")
    merge_dir = find_single_run_dir(m_src_work)
    assert (merge_dir / "windows-x64" / "reflect.bin").is_file(), "reflect.bin missing in build output!"

    # Positive merge (Native-only)
    m_ok_out = out / "merge-ok.jar"
    run(bcmd([
        "--in", probe_jar, "--out", m_ok_out, "--work", out / "work-merge-ok",
        "--report", out / "report-merge-ok.json",
        "--merge", merge_dir,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA",
        "--targets", "windows-x64",
    ]), out / "build-merge-ok.log")
    artifacts[m_ok_out.name] = sha256(m_ok_out)
    run_probe_dual(java17, java8, m_ok_out, oracle, out, "merge-ok")

    # Positive merge (VM + Native across >2s wall-clock gap: proves no ZIP timestamp drift!)
    m_vm_src_out = out / "merge-vm-src.jar"
    m_vm_src_work = out / "work-merge-vm-src"
    m_vm_src_rep = out / "report-merge-vm-src.json"
    run(bcmd([
        "--in", probe_jar, "--out", m_vm_src_out, "--work", m_vm_src_work, "--report", m_vm_src_rep,
        "--vm-select", merge_vm_sel, "--vm-seed", "42424242",
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA",
        "--targets", "windows-x64", "--native-cache-dir", args.cache_dir,
    ]), out / "build-merge-vm-src.log")
    merge_vm_dir = find_single_run_dir(m_vm_src_work)
    time.sleep(2.2)  # Cross DOS 2-second ZIP timestamp boundary
    m_vm_ok_out = out / "merge-vm-ok.jar"
    run(bcmd([
        "--in", probe_jar, "--out", m_vm_ok_out, "--work", out / "work-merge-vm-ok",
        "--report", out / "report-merge-vm-ok.json",
        "--merge", merge_vm_dir,
        "--vm-select", merge_vm_sel, "--vm-seed", "42424242",
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA",
        "--targets", "windows-x64",
    ]), out / "build-merge-vm-ok.log")
    artifacts[m_vm_ok_out.name] = sha256(m_vm_ok_out)
    run_probe_dual(java17, java8, m_vm_ok_out, oracle, out, "merge-vm-ok")

    # Negative 1: tampered reflect.bin
    tamper_dir = out / "merge-tamper-reflect"
    shutil.copytree(merge_dir, tamper_dir)
    rb = bytearray((tamper_dir / "windows-x64" / "reflect.bin").read_bytes())
    rb[-1] ^= 0xFF
    (tamper_dir / "windows-x64" / "reflect.bin").write_bytes(bytes(rb))
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg1.jar", "--work", out / "work-merge-neg1",
        "--report", out / "report-merge-neg1.json", "--merge", tamper_dir,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg1.log", allow_fail=True)
    assert rc != 0 and "Mismatched artifact" in msg, f"Neg1 failed: rc={rc}, msg={msg}"

    # Negative 2: deleted reflect.bin
    missing_dir = out / "merge-missing-reflect"
    shutil.copytree(merge_dir, missing_dir)
    (missing_dir / "windows-x64" / "reflect.bin").unlink()
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg2.jar", "--work", out / "work-merge-neg2",
        "--report", out / "report-merge-neg2.json", "--merge", missing_dir,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg2.log", allow_fail=True)
    assert rc != 0 and "Missing reflective bootstrap artifact" in msg, f"Neg2 failed: rc={rc}, msg={msg}"

    # Negative 3: swapped --select and --native-vm-select
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg3.jar", "--work", out / "work-merge-neg3",
        "--report", out / "report-merge-neg3.json", "--merge", merge_dir,
        "--select", merge_sel_b, "--native-vm-select", merge_sel_a,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg3.log", allow_fail=True)
    assert rc != 0 and "Mismatched artifact" in msg, f"Neg3 failed: rc={rc}, msg={msg}"

    # Negative 4: mismatched --native-mode
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg4.jar", "--work", out / "work-merge-neg4",
        "--report", out / "report-merge-neg4.json", "--merge", merge_dir,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "legacy", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg4.log", allow_fail=True)
    assert rc != 0 and "Mismatched artifact" in msg, f"Neg4 failed: rc={rc}, msg={msg}"

    # Negative 5: mismatched --native-envelope-seed
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg5.jar", "--work", out / "work-merge-neg5",
        "--report", out / "report-merge-neg5.json", "--merge", merge_dir,
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", "0x0000000000000001",
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg5.log", allow_fail=True)
    assert rc != 0 and "Mismatched artifact" in msg, f"Neg5 failed: rc={rc}, msg={msg}"

    # Negative 6: --merge with VM + native without --native-envelope-seed
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg6.jar", "--work", out / "work-merge-neg6",
        "--report", out / "report-merge-neg6.json", "--merge", merge_dir,
        "--vm-select", merge_vm_sel, "--select", merge_sel_a,
        "--targets", "windows-x64",
    ]), out / "build-merge-neg6.log", allow_fail=True)
    assert rc != 0 and "--native-envelope-seed" in msg, f"Neg6 failed: rc={rc}, msg={msg}"

    # Negative 7: VM + Native --merge with mismatched --vm-seed
    rc, msg = run(bcmd([
        "--in", probe_jar, "--out", out / "merge-neg7.jar", "--work", out / "work-merge-neg7",
        "--report", out / "report-merge-neg7.json", "--merge", merge_vm_dir,
        "--vm-select", merge_vm_sel, "--vm-seed", "99999999",
        "--select", merge_sel_a, "--native-vm-select", merge_sel_b,
        "--native-mode", "direct-required", "--native-envelope-seed", seed_hex,
        "--native-seed", "0x777788889999AAAA", "--targets", "windows-x64",
    ]), out / "build-merge-neg7.log", allow_fail=True)
    assert rc != 0 and "Mismatched artifact" in msg, f"Neg7 failed: rc={rc}, msg={msg}"

    results["C7a_merge_native_and_vm_native_plus_7_negatives"] = "PASS"
    print("[probe] C7(a) (--merge Native + VM+Native cross-second positive + 7 fail-closed negatives) PASS")

    # 6. C7(b): --vm-nativeize-runtime under --native-mode direct-required => 0 legacy native methods!
    c7b_out = out / "c7b.jar"
    c7b_work = out / "work-c7b"
    c7b_rep = out / "report-c7b.json"
    run(bcmd([
        "--in", probe_jar, "--out", c7b_out, "--work", c7b_work, "--report", c7b_rep,
        "--vm-select", merge_vm_sel, "--select", merge_sel_a,
        "--vm-nativeize-runtime", "--native-mode", "direct-required",
        "--targets", "windows-x64", "--native-cache-dir", args.cache_dir,
    ]), out / "build-c7b.log")
    artifacts[c7b_out.name] = sha256(c7b_out)
    run_probe_dual(java17, java8, c7b_out, oracle, out, "c7b-vm-nativeize-direct-required")
    runtime_result = check_strict_runtime_coverage(json.loads(c7b_rep.read_text(encoding="utf-8")))
    results["C7b_vm_nativeize_strict_ir"] = runtime_result
    print(f"[probe] C7(b) (--vm-nativeize-runtime + direct-required) PASS: {runtime_result['autoRuntimeMethods']}")

    # 7. S5b small-JAR check: LIRA_NATIVE_ENVELOPE_SEED couples flow predicates WITHOUT LIRA_FORCE_FULL_SIZE_FEATURES
    tiny_in = out / "tiny-in.jar"
    tiny_out = out / "tiny-out.jar"
    tiny_map = out / "tiny-map.txt"
    build_jar(javac17, out / "tiny-src", out / "tiny-cls", tiny_in, {"tiny/TinyFlow.java": SMALL_JAR_JAVA})
    rt_jar = (args.java8_home.resolve() / "jre/lib/rt.jar").as_posix()
    jce_jar = (args.java8_home.resolve() / "jre/lib/jce.jar").as_posix()
    lira_script = out / "tiny.lira"
    lira_script.write_text(
        f'classpath "{rt_jar}" "{jce_jar}";\n'
        f'open "{tiny_in.as_posix()}";\n'
        'exclude tiny..;\n'
        'exclude tiny..*;\n'
        'exclude tiny..* *;\n'
        'exclude tiny..* public *(*);\n'
        'obfuscate\n'
        '    aggressiveMethodRenaming=false\n'
        '    obfuscateFlow=aggressive\n'
        '    exceptionObfuscation=none\n'
        '    assumeRuntimeVersion="8"\n'
        '    encryptStringLiterals=none\n'
        '    encryptIntegerConstants=none\n'
        '    encryptLongConstants=none\n'
        f'    changeLogFileOut="{tiny_map.as_posix()}";\n'
        f'saveAll "{tiny_out.as_posix()}";\n',
        encoding="utf-8",
    )
    tiny_env = os.environ.copy()
    tiny_env.pop("LIRA_FORCE_FULL_SIZE_FEATURES", None)
    tiny_env["LIRA_NATIVE_ENVELOPE_SEED"] = "0x55B1C0DECAFE4242"
    run([java17, "-jar", tool, lira_script], out / "build-tiny-s5b.log", env=tiny_env)
    artifacts[tiny_out.name] = sha256(tiny_out)
    _, jp = run([javap17, "-J-Duser.language=en", "-J-Duser.country=US", "-c", "-p", "-v", "-cp", tiny_out, "tiny.TinyFlow"], out / "javap-tiny.log")
    envelope_sites = parse_envelope_invokestatic_sites(jp)
    if not envelope_sites["byPath"]["flowClinit"]:
        raise AssertionError(f"Small-JAR flow coupling FAIL: missing envelope invokestatic in <clinit>: {envelope_sites}")
    exp_plain = str(expected_envelope_signed("0x55B1C0DECAFE4242")) + "l"
    assert exp_plain not in jp, f"H2 FAIL: plaintext expectedEnvelope {exp_plain} leaked in tiny.TinyFlow constant pool!"
    results["S5b_small_jar_flow_coupling_and_H2"] = {"status": "PASS", "envelopeInvokestatic": envelope_sites}
    print("[probe] S5b small-JAR flow coupling (no LIRA_FORCE_FULL_SIZE_FEATURES) + H2 no-plaintext PASS")

    if sha256(compiler) != compiler_hash:
        raise RuntimeError(f"Compiler changed during the run: {compiler}")
    summary = {
        "schema": "pr2-regressions/2",
        "status": "passed",
        "command": [sys.executable] + sys.argv,
        "runner": f"scripts/{runner.name}",
        "runnerSha256": input_hashes[f"scripts/{runner.name}"],
        "toolJar": "tool/lira.jar",
        "toolJarInput": str(tool_input),
        "toolSha256": input_hashes["tool/lira.jar"],
        "inputSha256s": input_hashes,
        "java17Version": java_version_line(java17),
        "java8Version": java_version_line(java8),
        "platform": platform.platform(),
        "cc": {"path": str(compiler), "sha256": compiler_hash, "version": compiler_version.strip()},
        "artifactSha256s": artifacts,
        "checks": results,
    }
    (out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    write_hash_manifest(out, input_hashes)
    print(json.dumps(summary, indent=2))
    print("ALL PR2 REGRESSION PROBES PASSED!")


if __name__ == "__main__":
    main()
