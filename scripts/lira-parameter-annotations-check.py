"""Lira frontend regression: real Java 8 parameter annotation round trip."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile


SOURCE = '''package fixture;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.PARAMETER) @interface R { String value(); Class<?> type(); }
@Retention(RetentionPolicy.CLASS) @Target(ElementType.PARAMETER) @interface C {}
public class AnnotationProbe {
 public void one(@R(value="one",type=String.class) int a) {}
 public static int work(@R(value="first",type=String.class) String a,int b,@R(value="last",type=Integer.class) @C String c) { return a.length()+b+c.length(); }
 public static void main(String[] args) throws Exception {
  java.lang.reflect.Method m=AnnotationProbe.class.getMethod("work",String.class,int.class,String.class);
  Annotation[][] p=m.getParameterAnnotations();
  if(p.length!=3 || p[0].length!=1 || p[1].length!=0 || p[2].length!=1)throw new AssertionError("parameter slots");
  R first=(R)p[0][0],last=(R)p[2][0];
  if(!first.value().equals("first") || first.type()!=String.class || !last.value().equals("last") || last.type()!=Integer.class)throw new AssertionError("annotation constants");
  if(!m.invoke(null,"a",2,"xyz").equals(6))throw new AssertionError("method body");
  if(AnnotationProbe.class.getMethod("one",int.class).getParameterAnnotations()[0].length!=1)throw new AssertionError("single parameter");
  System.out.println("parameter-annotations-ok");
 }
}'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("tool-jar", "java8-home", "compiler-home", "out"):
        parser.add_argument("--" + key, type=Path, required=True)
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    extension = ".exe" if (args.compiler_home / "bin/java.exe").is_file() else ""
    tool = args.tool_jar.resolve()
    source = out / "AnnotationProbe.java"
    source.write_text(SOURCE, encoding="utf-8")
    subprocess.run([str(args.compiler_home / ("bin/javac" + extension)), "--release", "8", "-d", str(out), str(source)], check=True)
    original = out / "input.jar"
    with zipfile.ZipFile(original, "w") as jar:
        for path in (out / "fixture").glob("*.class"):
            jar.write(path, path.relative_to(out).as_posix())
    command = [str(args.java8_home / ("bin/java" + extension)), "-cp", str(original), "fixture.AnnotationProbe"]
    plain = subprocess.run(command, capture_output=True, text=True, check=True).stdout
    runs = []
    for mode, parallelism in (("serial", "1"), ("parallel", "4")):
        protected = out / (mode + ".jar")
        script = out / (mode + ".lira")
        script.write_text(f'open "{original.as_posix()}";\nexclude fixture..;\nexclude fixture..*;\n'
            f'exclude fixture..* *;\nexclude fixture..* public *(*) ;\n'
            f'obfuscate aggressiveMethodRenaming=false obfuscateFlow=none encryptStringLiterals=none keepInnerClassInfo=true allClassesOpened=true changeLogFileOut="{(out / (mode + "-mapping.txt")).as_posix()}";\n'
            f'saveAll "{protected.as_posix()}";\n', encoding="utf-8")
        defaults = out / "default-exclude.txt"
        defaults.write_text("exclude fixture..* public *(*) ;\n", encoding="utf-8")
        completed = subprocess.run([str(args.compiler_home / ("bin/java" + extension)),
            "-Djava.util.concurrent.ForkJoinPool.common.parallelism=" + parallelism,
            "-jar", str(tool), "-de", str(defaults), "-l", str(out / (mode + ".log")), str(script)],
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (out / (mode + "-run.log")).write_bytes(completed.stdout)
        if completed.returncode:
            raise SystemExit(f"{mode}: Lira failed; see {out}")
        command[2] = str(protected)
        result = subprocess.run(command, capture_output=True, text=True, check=True)
        assert result.stdout == plain == "parameter-annotations-ok\n", result.stdout
        metadata = subprocess.run([str(args.compiler_home / ("bin/javap" + extension)), "-J-Duser.language=en", "-J-Duser.country=US", "-v", "-cp", str(protected), "fixture.AnnotationProbe"], capture_output=True, text=True, encoding="utf-8", errors="replace", check=True).stdout
        assert "RuntimeVisibleParameterAnnotations:" in metadata and "RuntimeInvisibleParameterAnnotations:" in metadata
        (out / (mode + "-javap.txt")).write_text(metadata, encoding="utf-8")
        runs.append(dict(mode=mode, stdout=result.stdout, artifactSha256=hashlib.sha256(protected.read_bytes()).hexdigest()))
    report = dict(schema="lira-parameter-annotations/1", status="passed", toolSha256=hashlib.sha256(tool.read_bytes()).hexdigest(), runs=runs)
    (out / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
