"""Exercise packaged frontend identity, annotations, parse-only and Java 8 semantics."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile


SOURCE = r'''package fixture;
import net.allenpixel.obfuscator.annotation.*;
@LiraClassLevel(obfuscateFlow=FlowObfuscationPolicy.NONE, exceptionObfuscation=ExceptionObfuscationPolicy.NONE)
public class Probe {
 @LiraMethodLevel(obfuscateFlow=FlowObfuscationPolicy.LIGHT, exceptionObfuscation=ExceptionObfuscationPolicy.NONE)
 private static int compute(int x) { int s=0; for(int i=0;i<9;i++)s=(s*31)^(x+i); return s; }
 public static void main(String[] args) {
  long sum=0; for(int i=-40;i<=40;i++)sum+=compute(i);
  System.out.println(sum);
  String value="a\0\uD800z"; for(int i=0;i<value.length();i++)System.out.println((int)value.charAt(i));
  try { int zero=args.length; System.out.println(4/zero); } catch(ArithmeticException e){System.out.println(e.getClass().getName());}
 }
}'''


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(command, destination, cwd=None):
    result = subprocess.run([str(arg) for arg in command], cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    destination.write_bytes(result.stdout)
    if result.returncode:
        raise RuntimeError(f"Exit {result.returncode}: {command}; see {destination}")
    return result.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("tool-jar", "compiler-home", "java8-home", "out"):
        parser.add_argument("--" + key, type=Path, required=True)
    parser.add_argument("--baseline-tool-jar", type=Path)
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    tool = args.tool_jar.resolve()
    with zipfile.ZipFile(tool) as jar:
        assert not any("/core/license/" in name for name in jar.namelist()), "License classes in the packaged tool"
        manifest = jar.read("META-INF/MANIFEST.MF").decode("utf-8")
        assert "Main-Class: net.allenpixel.obfuscator.Lira" in manifest
        assert "Implementation-Version: 1.0.0" in manifest
    compiler = args.compiler_home.resolve() / "bin"
    java = compiler / "java.exe"
    java8 = args.java8_home.resolve() / "bin/java.exe"
    source = out / "Probe.java"
    source.write_text(SOURCE, encoding="utf-8")
    run([compiler / "javac.exe", "--release", "8", "-cp", tool, "-d", out, source], out / "compile.log")
    payload = out / "input.jar"
    with zipfile.ZipFile(payload, "w") as jar:
        jar.write(out / "fixture/Probe.class", "fixture/Probe.class")
    plain = {}
    for label, executable in (("java8", java8), ("java17", java)):
        plain[label] = run([executable, "-Xverify:all", "-cp", payload, "fixture.Probe"], out / (label + "-plain.log"))
    assert plain["java8"] == plain["java17"], "The two plain JVM oracles differ"

    # An ordinary relocated filename and changed ZIP/file times must not gate use.
    relocated = out / "relocated-tool.jar"
    with zipfile.ZipFile(tool) as original, zipfile.ZipFile(relocated, "w") as candidate:
        for entry in original.infolist():
            entry.date_time = (2035, 6, 7, 8, 9, 10)
            candidate.writestr(entry, original.read(entry))
    os.utime(relocated, (2064826150, 2064826150))
    help_output = run([java, "-jar", relocated, "-?"], out / "help.log")
    assert b"Usage:" in help_output, help_output

    property_output = out / "property-must-not-exist.jar"
    property_script = out / "property-parse.lira"
    property_script.write_text(f'open "{payload.as_posix()}";\nsaveAll "{property_output.as_posix()}";\n', encoding="utf-8")
    run([java, "-DLIRA_PARSE_ONLY=true", "-jar", relocated, "-l", out / "property-parse.txt", property_script], out / "property-parse.log")
    assert not property_output.exists(), "LIRA_PARSE_ONLY system property was ignored"
    settings = out / "settings"
    settings.mkdir()
    (settings / "lira.properties").write_text("LIRA_PARSE_ONLY=true\n", encoding="utf-8")
    run([java, "-jar", relocated, "-l", out / "file-property-parse.txt", property_script], out / "file-property-parse.log", cwd=settings)
    assert not property_output.exists(), "lira.properties was ignored"

    cases = []
    tools = [("candidate", relocated)]
    if args.baseline_tool_jar:
        tools.append(("baseline", args.baseline_tool_jar.resolve()))
    for tool_label, selected in tools:
        for flow in ("none", "light"):
            prefix = tool_label + "-" + flow
            protected = out / (prefix + ".jar")
            script = out / (prefix + ".lira")
            script.write_text(
                f'classpath "{tool.as_posix()}";\nopen "{payload.as_posix()}";\n'
                'exclude fixture..;\nexclude fixture..*;\nexclude fixture..* *;\nexclude fixture..* public *(*) ;\n'
                f'obfuscate aggressiveMethodRenaming=false obfuscateFlow={flow} encryptStringLiterals=none '
                f'changeLogFileOut="{(out / (prefix + "-mapping.txt")).as_posix()}";\n'
                f'saveAll "{protected.as_posix()}";\n', encoding="utf-8")
            run([java, "-jar", selected, "-p", "-l", out / (prefix + "-parse.txt"), script], out / (prefix + "-parse.log"))
            assert not protected.exists(), "Parse-only produced an output JAR"
            log = run([java, "-jar", selected, "-l", out / (prefix + "-tool.txt"), script], out / (prefix + "-tool.log"))
            if tool_label == "candidate":
                assert b"Lira 1.0.0" in log, "CLI product/version metadata differs from the JAR manifest"
                assert not re.search(rb"license\s*(?:#|No\.|Type|:)|evaluation\s+(?:license|has expired)|\bunlimited\b", log, re.I), "License information in command output"
                metadata = run([compiler / "javap.exe", "-p", "-v", "-cp", protected, "fixture.Probe"], out / (prefix + "-javap.log"))
                assert b"net.allenpixel.obfuscator.annotation.LiraClassLevel(" not in metadata
                assert b"net.allenpixel.obfuscator.annotation.LiraMethodLevel(" not in metadata
            for label, executable in (("java8", java8), ("java17", java)):
                actual = run([executable, "-Xverify:all", "-cp", protected, "fixture.Probe"], out / (prefix + "-" + label + ".log"))
                assert actual == plain[label], (prefix, label, actual, plain[label])
                cases.append(dict(tool=tool_label, flow=flow, jdk=label, artifactSha256=digest(protected)))
    report = dict(schema="frontend-contracts/1", status="passed", toolSha256=digest(tool),
                  baselineToolSha256=digest(args.baseline_tool_jar) if args.baseline_tool_jar else None,
                  relocationAndTimestamp=True, parseOnly=True, explicitSystemProperty=True, freshSettingsFile=True, cases=cases)
    (out / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
