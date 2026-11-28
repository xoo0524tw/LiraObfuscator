"""End-to-end verification for S5b:
1) Core control-flow instruction-count windowing (LIRA_FLOW_MIN_INSTRUCTIONS / LIRA_FLOW_MAX_INSTRUCTIONS).
2) Core <-> Native capability envelope coupling (LIRA_NATIVE_ENVELOPE_SEED + --native-envelope-seed):
   - Bytecode proof of NativeLoader.capabilityEnvelope()J in indy resolvers and <clinit> opaque predicates
   - Offline stubbed-NativeLoader failure/poisoning proof
   - Clean dual-JDK (JDK 17 & Java 8, -Xverify:all, Reflective PE & file fallback) oracle parity
   - Real -javaagent dynamic poisoning proof on frontend-only invocation path
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile
from envelope_inspect import expected_envelope_signed, parse_envelope_invokestatic_sites
from tool_paths import backend_command

ENVELOPE_SEED = "0x55B1C0DECAFE4242"


HELPER_SOURCE = r'''package fixture;
public class Helper {
    public static int mix(int a) {
        return ((a * 0x45D9F3B) ^ (a >>> 13)) + 17;
    }
}
'''

EXTRA_SOURCE = r'''package fixture;
public class Extra {
    public static int pad(int v) {
        int r = v ^ 0x1F;
        for (int i = 0; i < 4; i++) {
            r = (r * 13) + (i ^ 5);
        }
        return r;
    }
}
'''

PROBE_SOURCE = r'''package fixture;
public class HardeningProbe {
    public static int tinyMethod(int x) {
        return (x ^ 0x5A) + 1;
    }

    public static int mediumMethod(int x) {
        int acc = x ^ 0x1357;
        for (int i = 0; i < 6; i++) {
            if (((acc + i) & 1) == 0) {
                acc = (acc * 31) + (i * 7) + 3;
            } else {
                acc = (acc ^ (i * 19)) - 5;
            }
        }
        return acc;
    }

    public static int hugeMethod(int x) {
        int a = x + 1, b = x ^ 3, c = x * 5, d = x - 7;
        if ((a & 1) == 0) { a += b ^ 11; } else { b += c ^ 13; }
        if ((b & 2) == 0) { b += c ^ 17; } else { c += d ^ 19; }
        if ((c & 4) == 0) { c += d ^ 23; } else { d += a ^ 29; }
        if ((d & 8) == 0) { d += a ^ 31; } else { a += b ^ 37; }
        if ((a & 16) == 0) { a ^= (b + 41); } else { b ^= (c + 43); }
        if ((b & 32) == 0) { b ^= (c + 47); } else { c ^= (d + 53); }
        if ((c & 64) == 0) { c ^= (d + 59); } else { d ^= (a + 61); }
        if ((d & 128) == 0) { d ^= (a + 67); } else { a ^= (b + 71); }
        if ((a & 3) == 1) { a = a * 3 + b; } else { b = b * 5 + c; }
        if ((b & 3) == 2) { b = b * 7 + c; } else { c = c * 11 + d; }
        if ((c & 3) == 3) { c = c * 13 + d; } else { d = d * 17 + a; }
        if ((d & 3) == 0) { d = d * 19 + a; } else { a = a * 23 + b; }
        if ((a & 5) == 0) { a += (c ^ 73); } else { c += (a ^ 79); }
        if ((b & 5) == 0) { b += (d ^ 83); } else { d += (b ^ 89); }
        if ((c & 7) == 0) { c -= (b ^ 97); } else { b -= (c ^ 101); }
        if ((d & 7) == 0) { d -= (a ^ 103); } else { a -= (d ^ 107); }
        return (a * 31) ^ (b * 17) ^ (c * 13) ^ (d * 7);
    }

    private static String secretStringsImpl() {
        String s1 = "LIRA_ENVELOPE_ALPHA";
        String s2 = "LIRA_ENVELOPE_BETA";
        String s3 = "LIRA_ENVELOPE_GAMMA";
        return s1 + ":" + s2 + ":" + s3;
    }

    private static int secretIntsImpl(int x) {
        int k1 = 0x13572468;
        int k2 = 0x24681357;
        int k3 = 0x35792468;
        return ((x ^ k1) + k2) ^ k3;
    }

    private static long secretLongsImpl(long x) {
        long k1 = 0x1122334455667788L;
        long k2 = 0x7766554433221100L;
        long k3 = 0x2233445566778899L;
        return ((x ^ k1) + k2) ^ k3;
    }

    public static int secretRefCall(int x) {
        return Helper.mix(x) ^ Helper.mix(x + 9) ^ Extra.pad(x);
    }

    public static int nativeDirectAnchor(int x) {
        int acc = x ^ 0x51F2;
        for (int i = 0; i < 8; i++) {
            acc = (acc * 17) ^ (i + 3);
        }
        return acc;
    }

    public static int nativeVmAnchor(int x) {
        int acc = x + 0x2A;
        for (int i = 1; i <= 5; i++) {
            acc = (acc * 29) ^ (i * 11);
        }
        return acc;
    }

    public static void main(String[] args) {
        boolean frontendOnly = args.length > 0 && "--frontend-only".equals(args[0]);
        System.out.println("tiny=" + tinyMethod(42));
        System.out.println("medium=" + mediumMethod(42));
        System.out.println("huge=" + hugeMethod(42));
        System.out.println("str=" + secretStringsImpl());
        System.out.println("int=" + secretIntsImpl(42));
        System.out.println("long=" + secretLongsImpl(42L));
        System.out.println("ref=" + secretRefCall(42));
        if (!frontendOnly) {
            System.out.println("direct=" + nativeDirectAnchor(42));
            System.out.println("nvm=" + nativeVmAnchor(42));
        }
    }
}
'''

STUB_LOADER_SOURCE = r'''package net.allenpixel.obfuscator.nativeloader;
public final class NativeLoader {
    public static long capabilityEnvelope() { return 0L; }
    public static void registerNatives0(Class<?> target) {}
}
'''

AGENT_SOURCE = r'''import java.lang.instrument.Instrumentation;
public final class NoopAgent {
    public static void premain(String args, Instrumentation inst) {}
}
'''


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(cmd, log_path: Path, env=None, allow_fail=False):
    proc = subprocess.run([str(x) for x in cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env)
    log_path.write_bytes(proc.stdout)
    if proc.returncode != 0 and not allow_fail:
        raise RuntimeError(f"Command failed ({proc.returncode}): {cmd}\nSee {log_path}\n{proc.stdout.decode('utf-8', 'replace')[:1500]}")
    return proc.returncode, proc.stdout.decode("utf-8", "replace")


def parse_javap_code_lengths(javap_text: str) -> dict:
    """Return {method_name: max_bytecode_offset} from `javap -c -p -v` output."""
    lengths = {}
    current = None
    in_code = False
    for line in javap_text.splitlines():
        m = re.match(r"^\s*(?:public|private|protected)?\s*(?:static\s+)?(?:\S+)\s+(\w+)\(", line)
        if m:
            current = m.group(1)
            in_code = False
            continue
        if current and re.match(r"^\s*Code:\s*$", line):
            in_code = True
            continue
        if current and in_code:
            lm = re.match(r"^\s*stack=\d+,\s*locals=\d+", line)
            if lm:
                continue
            off = re.match(r"^\s*(\d+):\s+\w+", line)
            if off:
                lengths[current] = max(lengths.get(current, 0), int(off.group(1)) + 1)
            elif line.strip().startswith(("LineNumberTable:", "StackMapTable:", "Exception table:", "}")):
                in_code = False
    return lengths


def make_lira_script(input_jar: Path, output_jar: Path, mapping_out: Path, java8_home: Path, full_crypto: bool) -> str:
    extra = (
        'methodParameterChanges=flowObfuscate\n'
        '    obfuscateReferences=normal\n'
        '    encryptStringLiterals=enhanced\n'
        '    encryptIntegerConstants=normal\n'
        '    encryptLongConstants=normal\n'
    ) if full_crypto else (
        'encryptStringLiterals=none\n'
        '    encryptIntegerConstants=none\n'
        '    encryptLongConstants=none\n'
    )
    ref_inc = 'obfuscateReferencesInclude fixture.Helper mix(int);\n' if full_crypto else ''
    rt_jar = (java8_home / "jre/lib/rt.jar").as_posix()
    jce_jar = (java8_home / "jre/lib/jce.jar").as_posix()
    return (
        f'classpath "{rt_jar}" "{jce_jar}";\n'
        f'open "{input_jar.as_posix()}";\n'
        'exclude fixture..;\n'
        'exclude fixture..*;\n'
        'exclude fixture..* *;\n'
        'exclude fixture..* public *(*);\n'
        'obfuscateFlowExclude fixture.HardeningProbe nativeDirectAnchor(int);\n'
        'obfuscateFlowExclude fixture.HardeningProbe nativeVmAnchor(int);\n'
        f'{ref_inc}'
        'obfuscate\n'
        '    aggressiveMethodRenaming=false\n'
        '    obfuscateFlow=aggressive\n'
        '    exceptionObfuscation=none\n'
        '    assumeRuntimeVersion="8"\n'
        f'    {extra}'
        f'    changeLogFileOut="{mapping_out.as_posix()}";\n'
        f'saveAll "{output_jar.as_posix()}";\n'
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tool-jar", type=Path, required=True)
    parser.add_argument("--java17-home", type=Path, required=True)
    parser.add_argument("--java8-home", type=Path, required=True)
    parser.add_argument("--cc", type=str, required=True)
    parser.add_argument("--cache-dir", type=Path, default=None)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    tool = args.tool_jar.resolve()
    exe = ".exe" if os.name == "nt" else ""
    java17 = args.java17_home.resolve() / f"bin/java{exe}"
    javac17 = args.java17_home.resolve() / f"bin/javac{exe}"
    javap17 = args.java17_home.resolve() / f"bin/javap{exe}"
    java8 = args.java8_home.resolve() / f"bin/java{exe}"

    # 1. Compile payload + offline stub loader + noop javaagent
    src_dir = out / "src"
    cls_dir = out / "classes"
    src_dir.mkdir()
    cls_dir.mkdir()
    (src_dir / "Helper.java").write_text(HELPER_SOURCE, encoding="utf-8")
    (src_dir / "Extra.java").write_text(EXTRA_SOURCE, encoding="utf-8")
    (src_dir / "HardeningProbe.java").write_text(PROBE_SOURCE, encoding="utf-8")
    run([javac17, "--release", "8", "-d", cls_dir, src_dir / "Helper.java", src_dir / "Extra.java", src_dir / "HardeningProbe.java"], out / "compile-payload.log")

    input_jar = out / "input.jar"
    with zipfile.ZipFile(input_jar, "w") as zf:
        for cf in sorted(cls_dir.rglob("*.class")):
            zf.write(cf, cf.relative_to(cls_dir).as_posix())

    stub_src = out / "stub-src"
    stub_cls = out / "stub-cls"
    stub_src.mkdir()
    stub_cls.mkdir()
    (stub_src / "NativeLoader.java").write_text(STUB_LOADER_SOURCE, encoding="utf-8")
    run([javac17, "--release", "8", "-d", stub_cls, stub_src / "NativeLoader.java"], out / "compile-stub.log")
    stub_jar = out / "stub-loader.jar"
    with zipfile.ZipFile(stub_jar, "w") as zf:
        for cf in sorted(stub_cls.rglob("*.class")):
            zf.write(cf, cf.relative_to(stub_cls).as_posix())

    agent_src = out / "agent-src"
    agent_cls = out / "agent-cls"
    agent_src.mkdir()
    agent_cls.mkdir()
    (agent_src / "NoopAgent.java").write_text(AGENT_SOURCE, encoding="utf-8")
    run([javac17, "--release", "8", "-d", agent_cls, agent_src / "NoopAgent.java"], out / "compile-agent.log")
    agent_jar = out / "noop-agent.jar"
    with zipfile.ZipFile(agent_jar, "w") as zf:
        zf.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nPremain-Class: NoopAgent\n\n")
        zf.write(agent_cls / "NoopAgent.class", "NoopAgent.class")

    # Plain oracles
    _, plain_full_17 = run([java17, "-Xverify:all", "-cp", input_jar, "fixture.HardeningProbe"], out / "plain-full-17.log")
    _, plain_full_8 = run([java8, "-Xverify:all", "-cp", input_jar, "fixture.HardeningProbe"], out / "plain-full-8.log")
    _, plain_fe_17 = run([java17, "-Xverify:all", "-cp", input_jar, "fixture.HardeningProbe", "--frontend-only"], out / "plain-fe-17.log")
    assert plain_full_17 == plain_full_8, "Plain JDK 17 vs Java 8 mismatch"
    _, plain_javap = run([javap17, "-c", "-p", "-v", "-cp", input_jar, "fixture.HardeningProbe"], out / "plain-javap.log")
    plain_lens = parse_javap_code_lengths(plain_javap)

    # 2. Test 1: Control-Flow Windowing (unwindowed vs [18..120])
    java8_home = args.java8_home.resolve()
    unwin_jar = out / "flow-unwindowed.jar"
    unwin_script = out / "flow-unwindowed.lira"
    unwin_script.write_text(make_lira_script(input_jar, unwin_jar, out / "flow-unwindowed-map.txt", java8_home, full_crypto=False), encoding="utf-8")
    run([java17, "-jar", tool, "-v", "-l", out / "flow-unwindowed-lira.txt", unwin_script], out / "flow-unwindowed.log")

    win_jar = out / "flow-windowed.jar"
    win_script = out / "flow-windowed.lira"
    win_script.write_text(make_lira_script(input_jar, win_jar, out / "flow-windowed-map.txt", java8_home, full_crypto=False), encoding="utf-8")
    _, win_log = run([
        java17,
        "-DLIRA_FLOW_MIN_INSTRUCTIONS=18",
        "-DLIRA_FLOW_MAX_INSTRUCTIONS=120",
        "-jar", tool, "-v", "-l", out / "flow-windowed-lira.txt", win_script
    ], out / "flow-windowed.log")

    _, unwin_javap = run([javap17, "-c", "-p", "-v", "-cp", unwin_jar, "fixture.HardeningProbe"], out / "unwin-javap.log")
    _, win_javap = run([javap17, "-c", "-p", "-v", "-cp", win_jar, "fixture.HardeningProbe"], out / "win-javap.log")
    unwin_lens = parse_javap_code_lengths(unwin_javap)
    win_lens = parse_javap_code_lengths(win_javap)

    assert win_lens["tinyMethod"] == plain_lens["tinyMethod"], f"tinyMethod should be skipped: plain={plain_lens['tinyMethod']} win={win_lens['tinyMethod']}"
    assert win_lens["hugeMethod"] == plain_lens["hugeMethod"], f"hugeMethod should be skipped: plain={plain_lens['hugeMethod']} win={win_lens['hugeMethod']}"
    assert unwin_lens["hugeMethod"] > plain_lens["hugeMethod"], f"unwindowed hugeMethod should be flow-obfuscated: plain={plain_lens['hugeMethod']} unwin={unwin_lens['hugeMethod']}"
    assert win_lens["mediumMethod"] > plain_lens["mediumMethod"], f"mediumMethod should be flow-obfuscated inside window: plain={plain_lens['mediumMethod']} win={win_lens['mediumMethod']}"
    assert "Skipped flow obfuscation by instruction window [18..120]" in (out / "flow-windowed-lira.txt").read_text(encoding="utf-8")

    for lbl, jbin in (("java17", java17), ("java8", java8)):
        _, got = run([jbin, "-Xverify:all", "-cp", win_jar, "fixture.HardeningProbe"], out / f"win-run-{lbl}.log")
        assert got == plain_full_17, f"Windowed JAR output mismatch on {lbl}"

    # 3. Test 2: Frontend core/ + Native capability envelope coupling
    fe_coupled_jar = out / "frontend-coupled.jar"
    fe_coupled_script = out / "frontend-coupled.lira"
    fe_coupled_script.write_text(make_lira_script(input_jar, fe_coupled_jar, out / "frontend-coupled-map.txt", java8_home, full_crypto=True), encoding="utf-8")
    run([
        java17,
        "-DLIRA_FORCE_FULL_SIZE_FEATURES=true",
        "-DLIRA_FLOW_MIN_INSTRUCTIONS=18",
        "-DLIRA_FLOW_MAX_INSTRUCTIONS=120",
        f"-DLIRA_NATIVE_ENVELOPE_SEED={ENVELOPE_SEED}",
        "-jar", tool, "-v", "-l", out / "frontend-coupled-lira.txt", fe_coupled_script
    ], out / "frontend-coupled.log")

    # Verify bytecode contains actual `invokestatic NativeLoader.capabilityEnvelope()J` across all 3 paths
    # (excluding constant-pool Methodref declarations).
    with zipfile.ZipFile(fe_coupled_jar) as zf:
        class_names = [n[:-6].replace("/", ".") for n in zf.namelist() if n.endswith(".class")]
    _, fe_all_javap = run([javap17, "-J-Duser.language=en", "-J-Duser.country=US", "-c", "-p", "-v", "-cp", fe_coupled_jar] + class_names, out / "fe-coupled-javap.log")
    env_sites = parse_envelope_invokestatic_sites(fe_all_javap)
    envelope_calls = env_sites["total"]
    by_path = env_sites["byPath"]
    assert by_path["flowClinit"] >= 1, f"Missing flow <clinit> invokestatic capabilityEnvelope()J: {env_sites}"
    assert by_path["indyResolver"] >= 1, f"Missing indy resolver invokestatic capabilityEnvelope()J: {env_sites}"
    assert by_path["stringLookup"] >= 1, f"Missing StringEncryptor lookup invokestatic capabilityEnvelope()J: {env_sites}"
    assert envelope_calls >= 3, f"Expected >=3 invokestatic capabilityEnvelope()J call sites, found {env_sites}"
    plain_env_lit = f"{expected_envelope_signed(ENVELOPE_SEED)}l"
    assert plain_env_lit not in fe_all_javap, f"Plaintext expectedEnvelope literal {plain_env_lit} leaked into frontend bytecode!"

    # Offline stub proof (NativeLoader.capabilityEnvelope() returning 0L must break/poison frontend!)
    stub_cp = f"{fe_coupled_jar}{os.pathsep}{stub_jar}"
    stub_rc, stub_out = run([java17, "-Xverify:all", "-cp", stub_cp, "fixture.HardeningProbe", "--frontend-only"], out / "offline-stub-17.log", allow_fail=True)
    offline_poisoned = (stub_rc != 0) or (stub_out != plain_fe_17)
    assert offline_poisoned, f"Offline stubbed NativeLoader unexpectedly produced clean output!\n{stub_out}"

    # Protect with matching --native-envelope-seed (mixed Tier 1 Direct + Tier 2 Native VM)
    direct_sel = out / "direct-select.txt"
    direct_sel.write_text("fixture/HardeningProbe#nativeDirectAnchor#(I)I\n", encoding="utf-8")
    nvm_sel = out / "nvm-select.txt"
    nvm_sel.write_text("fixture/HardeningProbe#nativeVmAnchor#(I)I\n", encoding="utf-8")
    coupled_final = out / "coupled-final.jar"
    coupled_report = out / "coupled-report.json"
    protect_cmd = backend_command(str(java17), tool) + [
        "--in", str(fe_coupled_jar),
        "--out", str(coupled_final),
        "--select", str(direct_sel),
        "--native-vm-select", str(nvm_sel),
        "--native-mode", "direct-required",
        "--native-envelope-seed", ENVELOPE_SEED,
        "--targets", "windows-x64",
        "--cc", args.cc,
        "--work", str(out / "protect-work"),
        "--report", str(coupled_report),
    ]
    if args.cache_dir is not None:
        protect_cmd += ["--native-cache-dir", str(args.cache_dir)]
    run(protect_cmd, out / "protect.log")

    cap_json = json.loads(coupled_report.read_text(encoding="utf-8"))
    assert cap_json.get("nativeEnvelopeSeedSupplied") is True, "capability-report missing nativeEnvelopeSeedSupplied=true"

    # Clean execution on JDK 17 & Java 8 (Reflective PE + file fallback), -Xverify:all
    for lbl, jbin in (("java17", java17), ("java8", java8)):
        _, got_refl = run([jbin, "-Xverify:all", "-cp", coupled_final, "fixture.HardeningProbe"], out / f"coupled-clean-refl-{lbl}.log")
        assert got_refl == plain_full_17, f"Clean Reflective PE mismatch on {lbl}:\n{got_refl}"
        _, got_file = run([jbin, "-Xverify:all", "-Dlira.native.noReflect=true", "-cp", coupled_final, "fixture.HardeningProbe"], out / f"coupled-clean-file-{lbl}.log")
        assert got_file == plain_full_17, f"Clean file-load mismatch on {lbl}:\n{got_file}"
        _, got_fe = run([jbin, "-Xverify:all", "-cp", coupled_final, "fixture.HardeningProbe", "--frontend-only"], out / f"coupled-clean-fe-{lbl}.log")
        assert got_fe == plain_fe_17, f"Clean frontend-only mismatch on {lbl}:\n{got_fe}"

    # Real -javaagent dynamic silent-poisoning proof on FRONTEND-ONLY path!
    agent_results = {}
    for lbl, jbin in (("java17", java17), ("java8", java8)):
        rc, agent_out = run(
            [jbin, "-Xverify:all", f"-javaagent:{agent_jar}", "-cp", coupled_final, "fixture.HardeningProbe", "--frontend-only"],
            out / f"coupled-agent-fe-{lbl}.log",
            allow_fail=True,
        )
        poisoned = (rc != 0) or (agent_out != plain_fe_17)
        assert poisoned, f"-javaagent failed to poison frontend-only coupled path on {lbl}!\n{agent_out}"
        agent_results[lbl] = {"exitCode": rc, "poisoned": poisoned, "outputPreview": agent_out[:240]}

    summary = {
        "schema": "s5b-core-windowing-and-envelope/1",
        "status": "passed",
        "toolSha256": sha256(tool),
        "envelopeSeed": ENVELOPE_SEED,
        "windowing": {
            "window": [18, 120],
            "plainBytecodeBytes": {k: plain_lens[k] for k in ("tinyMethod", "mediumMethod", "hugeMethod")},
            "unwindowedBytecodeBytes": {k: unwin_lens[k] for k in ("tinyMethod", "mediumMethod", "hugeMethod")},
            "windowedBytecodeBytes": {k: win_lens[k] for k in ("tinyMethod", "mediumMethod", "hugeMethod")},
        },
        "envelopeCoupling": {
            "capabilityEnvelopeInvokestaticCount": envelope_calls,
            "capabilityEnvelopeByPath": by_path,
            "capabilityEnvelopeSites": env_sites["sites"],
            "offlineStubPoisoned": offline_poisoned,
            "offlineStubExitCode": stub_rc,
            "cleanDualJdkReflectiveAndFileVerified": True,
            "javaAgentFrontendOnlyPoisoning": agent_results,
            "coupledFinalSha256": sha256(coupled_final),
        },
    }
    (out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
