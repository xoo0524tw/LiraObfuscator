#!/usr/bin/env python3
"""Compile and execute the production JNI root-table C contract; standard library only."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parent.parent


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--interp-c', type=Path, default=ROOT / 'facet-native/src/main/resources/nativetool/jnic_interp.c',
                        help='override only for a preserved regression negative control')
    args = parser.parse_args()
    evidence = ROOT / '.evidence/native-optimize'
    evidence.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix='native-reference-check-', dir=evidence))
    sources = [(args.interp_c.resolve(), 'jnic_interp.c'),
               (ROOT / 'facet-native/src/main/resources/nativetool/jnic_interp.h', 'jnic_interp.h'),
               (ROOT / 'facet-native/src/test/c/NativeReferenceTableCheck.c', 'NativeReferenceTableCheck.c'),
               (ROOT / 'facet-native/src/test/c/NativeReferenceMetadata.c', 'NativeReferenceMetadata.c'),
               (Path(__file__).resolve(), Path(__file__).name)]
    for source, name in sources:
        shutil.copy2(source, work / name)
    frozen_sources = {source.relative_to(ROOT).as_posix(): digest(work / name) for source, name in sources}
    cc = os.environ.get('FACET_CC')
    java_home = os.environ.get('JAVA_HOME')
    if not cc or not java_home:
        raise RuntimeError('Set FACET_CC and JAVA_HOME before the native reference-table check')
    windows = sys.platform == 'win32'
    mac = sys.platform == 'darwin'
    md = ('#ifndef FACET_JNI_MD_H\n#define FACET_JNI_MD_H\n'
          + ('#define JNIEXPORT __declspec(dllexport)\n#define JNIIMPORT __declspec(dllimport)\n'
             if windows else '#define JNIEXPORT __attribute__((visibility("default")))\n#define JNIIMPORT JNIEXPORT\n')
          + '#define JNICALL\ntypedef int jint;\ntypedef long long jlong;\ntypedef signed char jbyte;\n#endif\n')
    (work / 'jni_md.h').write_text(md, encoding='utf-8')
    executable = work / ('reference-check.exe' if windows else 'reference-check')
    command = [cc]
    if Path(cc).stem.startswith('zig'):
        command += ['cc', '-target', 'x86_64-windows-gnu' if windows else 'x86_64-macos' if mac else 'x86_64-linux-gnu.2.17']
    command += ['-O1', '-std=c11', '-I.', '-I' + str(Path(java_home) / 'include'),
                'NativeReferenceTableCheck.c', 'NativeReferenceMetadata.c', '-o', str(executable)]
    if not windows:
        command.append('-lm')
    env = dict(os.environ, ZIG_GLOBAL_CACHE_DIR=str(work / 'zig-cache'))
    compiled = subprocess.run(command, cwd=work, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300)
    (work / 'compiler.log').write_bytes(compiled.stdout)
    report = dict(command=command, compilerExitCode=compiled.returncode, sources=frozen_sources,
                  sourceChangedDuringRun=[str(source) for source, name in sources if digest(source) != digest(work / name)])
    if compiled.returncode == 0:
        executed = subprocess.run([str(executable)], cwd=work, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=60)
        (work / 'run.log').write_bytes(executed.stdout)
        report.update(exitCode=executed.returncode, executableSha256=digest(executable))
        print(executed.stdout.decode('utf-8', errors='replace'), end='')
    else:
        print(compiled.stdout.decode('utf-8', errors='replace'), end='')
    report['sourceChangedDuringRun'] = [str(source) for source, name in sources if digest(source) != digest(work / name)]
    (work / 'report.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    print('native reference evidence:', work)
    return 0 if report.get('exitCode') == 0 and compiled.returncode == 0 and not report['sourceChangedDuringRun'] else 1


if __name__ == '__main__':
    raise SystemExit(main())
