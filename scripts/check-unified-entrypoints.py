"""Exercise the unified CLI and programmatic pipeline against real Java-8 payloads."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import zipfile
from tool_paths import backend_command


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--tool-jar', type=Path, required=True)
    parser.add_argument('--java8', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    tool = args.tool_jar.resolve()
    java = Path(os.environ['JAVA_HOME']) / 'bin/java.exe'
    javac = java.with_name('javac.exe')
    records = []

    def run(name, command, success=True):
        completed = subprocess.run(list(map(str, command)), cwd=out,
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (out / (name + '.log')).write_bytes(completed.stdout)
        records.append(dict(name=name, command=list(map(str, command)), exitCode=completed.returncode))
        assert (completed.returncode == 0) == success, name
        return completed.stdout

    assert b'protect' in run('unified-help', [java, '-jar', tool, '--help'])
    classes = out / 'classes'
    classes.mkdir()
    source = out / 'Payload.java'
    source.write_text('public class Payload { public static int value() { return 42; } '
                      'public static void main(String[] a) { System.out.println(value()); } }', encoding='utf-8')
    run('compile-payload', [args.java8.with_name('javac.exe'), '-d', classes, source])
    plain = out / 'plain.jar'
    with zipfile.ZipFile(plain, 'w') as jar:
        jar.write(classes / 'Payload.class', 'Payload.class')
    selection = out / 'select.txt'
    selection.write_text('Payload#value#()I\n')
    baseline = run('plain', [args.java8, '-Xverify:all', '-cp', plain, 'Payload'])
    for label, launch in [('subcommand', [java, '-jar', tool, 'protect']),
                          ('class', backend_command(java, tool))]:
        run(label + '-help', launch + ['--help'])
        artifact = out / (label + '.jar')
        run(label, launch + ['--in', plain, '--out', artifact, '--vm-select', selection,
                             '--vm-seed', '42', '--work', out / (label + '-work')])
        assert run(label + '-payload', [args.java8, '-Xverify:all', '-cp', artifact, 'Payload']) == baseline

    api_source = out / 'ApiProbe.java'
    api_source.write_text('''import java.nio.file.*;
import java.util.*;
import net.allenpixel.obfuscator.nativetool.*;
public class ApiProbe {
 public static void main(String[] a) throws Exception {
  Map<String,String> options = new LinkedHashMap<>();
  options.put("in", a[0]); options.put("out", a[1]); options.put("vm-select", a[2]);
  options.put("work", a[3]); options.put("vm-seed", "42");
  ProtectionRequest request = new ProtectionRequest(options);
  options.put("in", "missing.jar");
  ProtectionResult result = ProtectionProcessor.process(request);
  if (!result.output().equals(Paths.get(a[1]).toRealPath()) || !Files.isRegularFile(result.report())
      || !Files.isDirectory(result.workDirectory()) || !result.candidates().isEmpty()) throw new AssertionError(result);
  try { request.options().clear(); throw new AssertionError("mutable request"); }
  catch (UnsupportedOperationException expected) {}
  byte[] before = Files.readAllBytes(result.output());
  options.put("in", a[0]); options.put("vm-select", a[4]);
  try { ProtectionProcessor.process(new ProtectionRequest(options)); throw new AssertionError("accepted missing selection"); }
  catch (Exception expected) {
   if (!Arrays.equals(before, Files.readAllBytes(result.output()))) throw new AssertionError("output replaced", expected);
  }
  System.out.println("api=42");
 }
}''', encoding='utf-8')
    run('compile-api', [javac, '-cp', tool, '-d', classes, api_source])
    artifact = out / 'api.jar'
    run('api', [java, '-cp', str(classes) + os.pathsep + str(tool), 'ApiProbe', plain, artifact,
                selection, out / 'api-work', out / 'absent.txt'])
    assert run('api-payload', [args.java8, '-Xverify:all', '-cp', artifact, 'Payload']) == baseline
    def entries(path):
        with zipfile.ZipFile(path) as jar:
            return {name: jar.read(name) for name in jar.namelist() if not name.endswith('/')}
    assert entries(out / 'class.jar') == entries(out / 'subcommand.jar') == entries(artifact)

    # A literal script named protect remains available via the explicit frontend command.
    (out / 'protect').write_text('open "' + plain.as_posix() + '";\nsaveAll "'
                                + (out / 'frontend.jar').as_posix() + '";\n', encoding='utf-8')
    run('frontend-command-name', [java, '-jar', tool, 'frontend', '-p', '-l', out / 'frontend.log', 'protect'])
    for label, launch in [('subcommand', [java, '-jar', tool, 'protect']),
                          ('class', backend_command(java, tool))]:
        before = hashlib.sha256(artifact.read_bytes()).hexdigest()
        run(label + '-refusal', launch + ['--in', plain, '--out', artifact, '--select', selection,
                                         '--vm-frame-mode', 'arena'], success=False)
        assert hashlib.sha256(artifact.read_bytes()).hexdigest() == before
    (out / 'report.json').write_text(json.dumps(dict(status='passed', toolSha256=hashlib.sha256(tool.read_bytes()).hexdigest(),
                                                    commands=records), indent=2) + '\n', encoding='utf-8')
    print('Unified CLI/API entrypoint checks passed')


if __name__ == '__main__':
    main()
