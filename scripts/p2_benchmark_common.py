"""Shared P2 evidence contracts. Standard library only; importing never executes tools."""
import hashlib
import itertools
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import zipfile

ROOT = Path(__file__).resolve().parent.parent
EVIDENCE = ROOT / '.evidence' / 'native-optimize'
P1_SHA = '153693d905851d67e04da8d4477870dd4ed9c25e50e58414f53cc15a8433a61b'
P1_SOURCE = 'c2bd8313fe40c0ff34c4ca940f703d428450eec6'
MODES = {'p2-' + '-'.join(v): dict(zip(('frameMode', 'invokeMode', 'fieldMode'), v))
         for v in itertools.product(('fresh', 'arena'), ('legacy', 'typed-auto'), ('legacy', 'typed-auto'))}
BASELINE = 'p1-fresh-legacy-legacy'
WORKLOADS = ('tiny', 'loop', 'invoke', 'array', 'strings', 'authorization', 'exceptions', 'immediates',
             'stub', 'invokeOnly', 'fieldOnly', 'invokeField', 'recursion', 'callback', 'exceptionFinally', 'shape', 'cold')
WORKLOAD_SCOPES = {'full': WORKLOADS, 'invoke-field-release': ('invokeField',)}
JVM_ARGS = ['-Xms256m', '-Xmx256m', '-XX:+UseSerialGC', '-Dfile.encoding=UTF-8']
IMPLEMENTATION = 'implemented-unverified'


def absolute(value):
    p = Path(value)
    if not p.is_absolute() or (os.name == 'nt' and re.match(r'^/[a-zA-Z]/', str(value))):
        raise ValueError('Use an absolute native filesystem path, not /d/: ' + str(value))
    return p.resolve()


def load(path):
    return json.loads(absolute(path).read_text(encoding='utf-8-sig'))


def write(path, value):
    # Exclusive even inside a newly claimed run: failed/incomplete results are immutable.
    with absolute(path).open('x', encoding='utf-8', newline='\n') as stream:
        json.dump(value, stream, indent=2, sort_keys=True, ensure_ascii=False, allow_nan=False)
        stream.write('\n')


def digest(path):
    h = hashlib.sha256()
    with absolute(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def identity(path):
    p = absolute(path)
    if not p.is_file():
        raise ValueError('Missing file: ' + str(p))
    return {'path': str(p), 'sha256': digest(p), 'bytes': p.stat().st_size}


def verified_file(record):
    p = absolute(record['path'])
    if digest(p) != record['sha256'].lower():
        raise ValueError('File identity changed: ' + str(p))
    return p


def new_run(path):
    p = absolute(path)
    if not p.parent.is_dir():
        raise ValueError('Create the intended parent directory first: ' + str(p.parent))
    p.mkdir(exist_ok=False)
    return p


def freeze(source, destination):
    original = identity(source)
    with absolute(source).open('rb') as src, absolute(destination).open('xb') as dst:
        shutil.copyfileobj(src, dst)
    result = identity(destination)
    if result['sha256'] != original['sha256']:
        raise ValueError('Copy/source drift: ' + str(source))
    result['originalPath'] = original['path']
    return result


def command(argv, directory, stem, timeout=600):
    """Arguments are an argv array; no shell, PowerShell interpolation, or command strings."""
    out, err = directory / (stem + '.stdout'), directory / (stem + '.stderr')
    start = time.time_ns()
    monotonic_start = time.perf_counter_ns()
    result = {'argv': [str(x) for x in argv], 'cwd': str(ROOT), 'startedNs': start, 'exitCode': None}
    try:
        with out.open('xb') as stdout, err.open('xb') as stderr:
            proc = subprocess.run(result['argv'], cwd=ROOT, stdout=stdout, stderr=stderr,
                                  timeout=timeout, shell=False, check=False)
        result['exitCode'] = proc.returncode
    except (OSError, subprocess.TimeoutExpired) as error:
        result['failure'] = str(error)
    result['wallNs'] = time.perf_counter_ns() - monotonic_start
    result['stdout'] = identity(out) if out.exists() else None
    result['stderr'] = identity(err) if err.exists() else None
    write(directory / (stem + '.command.json'), result)
    if result['exitCode'] != 0:
        raise ValueError('Command failed; retained evidence: ' + str(directory / (stem + '.command.json')))
    return result


def source_snapshot(directory):
    directory.mkdir(exist_ok=False)
    records = []
    for name, args in [('head', ['rev-parse', 'HEAD']), ('status', ['status', '--porcelain=v1']),
                       ('diff', ['diff', 'HEAD', '--binary']),
                       ('paths', ['ls-files', '--cached', '--others', '--exclude-standard', '-z', '--',
                                  'benchmark', 'scripts', 'src', 'build.gradle', 'settings.gradle',
                                  'gradle.properties', 'tool-layout.json'])]:
        records.append(command(['git', *args], directory, name))
    paths = (directory / 'paths.stdout').read_bytes().decode('utf-8').split('\0')
    files = []
    for name in sorted(set(paths)):
        if not name or Path(name).suffix not in {'.java', '.py', '.ps1', '.gradle', '.txt', '.c', '.h', '.properties', '.json'}:
            continue
        p = ROOT / name
        if not p.is_file():
            continue
        target = directory / 'files' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        files.append(freeze(p, target))
    result = {'head': (directory / 'head.stdout').read_text().strip(),
              'sourceClean': not (directory / 'status.stdout').read_text().strip(),
              'files': files, 'commands': records}
    write(directory / 'source.json', result)
    return identity(directory / 'source.json')


def provenance(tool):
    with zipfile.ZipFile(tool) as jar:
        return json.loads(jar.read('nativetool/build-provenance.json'))


def normalize_conversion(report, artifact, selection, modes, p1=False):
    if report.get('schema') != 'lira-conversion/2' or report.get('status') != 'validated-candidate':
        raise ValueError('Conversion is not a validated lira-conversion/2 candidate')
    if report.get('artifactSha256') != artifact['sha256'] or report.get('policyStatus') != 'passed':
        raise ValueError('Artifact hash or bound policy verification failed')
    rows = report.get('methods', [])
    selected = [r for r in rows if r.get('selection') == 'explicit' and r.get('requestedBackend') == 'java-vm']
    if len(selected) != len(selection) or {r.get('requested') for r in selected} != set(selection):
        raise ValueError('Exact requested selection mismatch')
    if any(r.get('status') != 'converted' or r.get('converted') is not True or r.get('actualBackend') != 'java-vm' for r in selected):
        raise ValueError('Incomplete actual VM coverage')
    native = sorted(({'identity': r.get('originIdentity', r.get('resolved')),
                      'status': r.get('status'), 'actualBackend': r.get('actualBackend'),
                      'reasonCode': r.get('reasonCode')} for r in rows if r.get('requestedBackend') == 'legacy-native'),
                    key=lambda r: str(r['identity']))
    native_rejected = report.get('autoRuntimeRejected', [])
    abi_keys = ('vmRuntimeAbi', 'vmRuntimeFeatures', 'vmRuntimeGenerator', 'vmSiteLayout', 'vmFrameLayout', 'vmArenaClearPolicy')
    abi = {k: report.get(k) for k in abi_keys}
    if not p1:
        if any(v is None for v in abi.values()):
            raise ValueError('Missing P2 runtime ABI fields')
        for key, source in [('frameMode', 'vmFrameMode'), ('invokeMode', 'vmInvokeMode'), ('fieldMode', 'vmFieldMode')]:
            actual = report.get(source)
            if actual == 'legacy-resolved-handles':
                actual = 'legacy'
            if actual != modes[key]:
                raise ValueError('Applied mode mismatch: ' + source)
        if not isinstance(report.get('vmSites'), list):
            raise ValueError('Missing P2 per-site coverage')
    sites = []
    for row in report.get('vmSites', []):
        keys = ('method', 'inputClassSha256', 'siteId', 'originalPc', 'opcode', 'refTag', 'targetOwner', 'targetName', 'targetDesc')
        if any(row.get(k) is None for k in keys) or row.get('route') not in ('legacy', 'typed'):
            raise ValueError('Incomplete/refused site receipt')
        entry = {k: row[k] for k in keys}
        entry.update(kind='invoke' if row['opcode'] >= 0xB6 else 'field', route=row['route'], reason=row.get('routeReason'))
        sites.append(entry)
    sites.sort(key=lambda s: (s['method'], s['siteId']))
    if not p1:
        if len({(s['method'], s['siteId']) for s in sites}) != len(sites):
            raise ValueError('Duplicate site identities')
        for route, key in [('typed', 'vmTypedSiteCount'), ('legacy', 'vmLegacySiteCount')]:
            if report.get(key) != sum(s['route'] == route for s in sites):
                raise ValueError('Site denominator mismatch: ' + key)
        if report.get('vmRequestedSiteCount') != len(sites) or report.get('vmRefusedSiteCount') != 0:
            raise ValueError('Incomplete requested site denominator')
        expected_features = 1
        for site in sites:
            if site['route'] == 'typed': expected_features |= 2 if site['kind'] == 'invoke' else 4
            if not site['reason']: raise ValueError('Missing typed/legacy route reason')
        if abi['vmRuntimeFeatures'] != expected_features:
            raise ValueError('Feature mask does not match actual typed-site coverage')
    return {'runtimeAbi': abi, 'nativeCoverage': native, 'nativeRejected': native_rejected,
            'typedCoverage': sites if not p1 else None,
            'typedCoverageStatus': 'reported' if not p1 else 'not-recorded-by-frozen-P1',
            'selectedMethods': sorted(r['resolved'] for r in selected)}


def comparison(a, b, axis):
    """Compare actual identities; never attribute reduced Native coverage to arena."""
    differences = []
    for key in ('inputSha256', 'selectionSha256', 'policySha256', 'profileSha256', 'seed', 'backend', 'flags',
                'nativeCoverage', 'nativeRejected', 'selectedMethods'):
        if a.get(key) != b.get(key):
            differences.append(key)
    abi_equal = a['runtimeAbi'] == b['runtimeAbi']
    if axis != 'p1' and not abi_equal:
        # RuntimeAbi.java binds optional typed invoke/field to bits 2/4. The
        # selected axis may change only its feature bit, never the ABI/layout.
        bit = {'invoke': 2, 'field': 4}.get(axis, 0)
        left_abi = {k: v for k, v in a['runtimeAbi'].items() if k != 'vmRuntimeFeatures'}
        right_abi = {k: v for k, v in b['runtimeAbi'].items() if k != 'vmRuntimeFeatures'}
        af, bf = a['runtimeAbi'].get('vmRuntimeFeatures'), b['runtimeAbi'].get('vmRuntimeFeatures')
        if not bit or left_abi != right_abi or type(af) is not int or type(bf) is not int or ((af ^ bf) & ~bit):
            differences.append('runtimeAbi')
    left, right = a['typedCoverage'], b['typedCoverage']
    if axis != 'p1':
        if left is None or right is None or len(left) != len(right):
            differences.append('typedCoverage')
        else:
            for x, y in zip(left, right):
                structural = ('method', 'inputClassSha256', 'siteId', 'originalPc', 'opcode', 'refTag', 'targetOwner', 'targetName', 'targetDesc', 'kind')
                if any(x[k] != y[k] for k in structural):
                    differences.append('siteIdentity'); break
                if (axis == 'frame' or x['kind'] != axis) and (x['route'], x['reason']) != (y['route'], y['reason']):
                    differences.append('unrelatedTypedCoverage'); break
    return {'comparable': not differences, 'differences': differences, 'runtimeAbiEqual': abi_equal,
            'abiComparison': ('cross-version-recorded-not-interchangeable' if axis == 'p1' else
                              'exact' if abi_equal else 'axis-feature-bit-only; layouts/generator must match'),
            'typedComparison': 'P1-not-reported; no typed-site attribution' if axis == 'p1' else 'axis-controlled'}
