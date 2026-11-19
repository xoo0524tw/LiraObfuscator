"""Check constructor rejection and actual class loading from a multi-release JAR."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import zipfile

from tool_paths import backend_command


def run(command, log):
    result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300)
    log.write_bytes(result.stdout)
    return result


def require(condition, log):
    if not condition:
        raise AssertionError(f"unexpected result; see {log}")


def make_multi_release(out, javac):
    contents = {
        "Mark": ("package multi; import java.lang.annotation.*;"
                 "@Retention(RetentionPolicy.CLASS) public @interface Mark {}"),
        "Versioned": "package multi; public class Versioned { @Mark static int read() { return 8; } }",
        "Ordinary": "package multi; public class Ordinary { @Mark static int read() { return 42; } }",
        "Main": ("package multi; public class Main { public static void main(String[] a) {"
                 "System.out.println(Versioned.read() + \":\" + Ordinary.read()); } }"),
    }
    base = out / "base"
    base.mkdir()
    for name, source in contents.items():
        (base / f"{name}.java").write_text(source, encoding="utf-8")
    log = out / "base-javac.log"
    require(run([javac, "--release", "8", "-d", base, *sorted(base.glob("*.java"))], log).returncode == 0, log)
    versioned = out / "versioned"
    versioned.mkdir()
    source = versioned / "Versioned.java"
    source.write_text(contents["Versioned"].replace("return 8", "return 9"), encoding="utf-8")
    log = out / "versioned-javac.log"
    require(run([javac, "--release", "9", "-cp", base, "-d", versioned, source], log).returncode == 0, log)
    jar = out / "multi-release.jar"
    entry = "META-INF/versions/9/multi/Versioned.class"
    with zipfile.ZipFile(jar, "w") as archive:
        archive.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nMulti-Release: true\r\n\r\n")
        for cls in sorted(base.rglob("*.class")):
            archive.write(cls, cls.relative_to(base).as_posix())
        archive.write(versioned / "multi/Versioned.class", entry)
    return jar, entry


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tool-jar", type=Path, required=True)
    parser.add_argument("--vm-input", type=Path, required=True)
    parser.add_argument("--java8", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    jdk = Path(os.environ["JAVA_HOME"]) / "bin"
    java = jdk / "java.exe"
    vm_input = args.vm_input.resolve()
    versioned, entry = make_multi_release(out, jdk / "javac.exe")
    with zipfile.ZipFile(versioned) as archive:
        original_entry = archive.read(entry)

    def convert(case, source, flag, identity=None, rejection=None, extra=()):
        directory = out / case
        directory.mkdir()
        output = directory / "output.jar"
        if rejection:
            shutil.copyfile(source, output)
        report = directory / "report.json"
        command = backend_command(java, args.tool_jar, "--in", source, "--out", output,
                                  "--report", report, "--work", directory / "work")
        command.append(flag)
        if identity:
            selection = directory / "select.txt"
            selection.write_text(identity + "\n", encoding="utf-8")
            command.append(str(selection))
        command.extend(extra)
        log = directory / "convert.log"
        result = run(command, log)
        receipt = json.loads(report.read_text(encoding="utf-8"))
        if rejection:
            require(result.returncode != 0 and receipt["status"] == "rejected", log)
            require(any(row["resolved"] == identity and row["status"] == "rejected"
                        and row["reasonCode"] == rejection and not row["converted"]
                        for row in receipt["methods"]), report)
            require(hashlib.sha256(output.read_bytes()).digest()
                    == hashlib.sha256(source.read_bytes()).digest(), log)
        else:
            require(result.returncode == 0 and receipt["status"] == "validated-candidate"
                    and receipt["convertedCount"] == 1, log)
        return output, receipt

    for method in ("conditional#(Z)J", "alias#()J"):
        convert(method.split("#")[0], vm_input, "--vm-select", "diff/VmValueSemantics#" + method,
                "VM_CONSTRUCTOR_ALIAS_UNSUPPORTED")
    vm_discovery, receipt = convert("constructor-discovery", vm_input, "--vm-annotation", extra=(
        "diff.VmValueSemantics$Protect", "--vm-seed", "123"))
    rejected = {row["resolved"] for row in receipt["methods"]
                if row.get("reasonCode") == "VM_CONSTRUCTOR_ALIAS_UNSUPPORTED"}
    require(rejected == {"diff/VmValueSemantics#conditional#(Z)J", "diff/VmValueSemantics#alias#()J"},
            out / "constructor-discovery/report.json")

    for name, flag in (("vm", "--vm-select"), ("native", "--select")):
        convert(name + "-reject", versioned, flag, "multi/Versioned#read#()I", "MULTI_RELEASE_OWNER_UNSUPPORTED")
    native, _ = convert("native-ordinary", versioned, "--select", "multi/Ordinary#read#()I", extra=(
        "--targets", "windows-x64", "--cc", os.environ["LIRA_CC"]))
    vm, receipt = convert("vm-discovery", versioned, "--vm-annotation", extra=("multi.Mark", "--vm-seed", "123"))
    require(any(row["resolved"] == "multi/Versioned#read#()I"
                and row["reasonCode"] == "MULTI_RELEASE_OWNER_UNSUPPORTED" for row in receipt["methods"]),
            out / "vm-discovery/report.json")
    suggest_log = out / "suggest.log"
    suggestions = run(backend_command(java, args.tool_jar, "--in", versioned,
                                      "--vm-suggest", "--vm-annotation", "multi.Mark"), suggest_log)
    require(suggestions.returncode == 0 and b"candidate multi/Ordinary#read#()I" in suggestions.stdout
            and b"candidate multi/Versioned#" not in suggestions.stdout, suggest_log)

    for protected in (native, vm):
        with zipfile.ZipFile(protected) as archive:
            require(archive.read(entry) == original_entry, protected)
    for jvm, version, expected in ((args.java8, "8", b"8:42"), (java, "17", b"9:42")):
        for name, jar in (("plain", versioned), ("vm", vm), ("native", native)):
            log = out / f"multi-release-{name}-java{version}.log"
            result = run([jvm, "-Xverify:all", "-cp", jar, "multi.Main"], log)
            require(result.returncode == 0 and result.stdout.strip() == expected, log)
        log = out / f"constructors-java{version}.log"
        protected = run([jvm, "-Xverify:all", "-cp", vm_discovery, "diff.VmValueSemantics"], log)
        require(protected.returncode == 0 and b"aliases=4,9,42" in protected.stdout
                and b"construct=27" in protected.stdout, log)

    print(f"Constructor and multi-release guard checks passed on Java 8 and 17: {out}")


if __name__ == "__main__":
    main()
