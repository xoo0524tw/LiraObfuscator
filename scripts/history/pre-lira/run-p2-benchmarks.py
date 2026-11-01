"""Run frozen P2 variants; writes a balanced schedule before launching any JVM.

--environment is a JSON object with machineId, cpu, os, powerPlan, temperature,
antivirus and backgroundLoad observations. --cases optionally supplies a JSON
array of {id, workload, depth, sites, polymorphism, shape, threads}. No build,
compiler invocation, artifact replacement, resume, or shell execution occurs.
"""
import argparse
from pathlib import Path
import itertools
import random
import re
import sys
import time
import uuid
import zipfile
import os
from p2_benchmark_common import (BASELINE, IMPLEMENTATION, JVM_ARGS, MODES, ROOT, WORKLOADS, WORKLOAD_SCOPES,
    absolute, command, digest, freeze, identity, load, new_run, verified_file, write)


def cases_from(path, workload_scope='full'):
    if workload_scope not in WORKLOAD_SCOPES:
        raise ValueError('Unknown workload scope')
    required_workloads = WORKLOAD_SCOPES[workload_scope]
    cases = load(path) if path else [dict(id=w, workload=w, depth=16, sites=4, polymorphism=2, shape=8, threads=1) for w in required_workloads]
    if not isinstance(cases, list) or not cases:
        raise ValueError('Cases must be a nonempty array')
    seen = set()
    for c in cases:
        if set(c) != {'id', 'workload', 'depth', 'sites', 'polymorphism', 'shape', 'threads'}:
            raise ValueError('Case fields must be exact; no ignored parameters')
        if not re.fullmatch(r'[A-Za-z0-9_-]+', c['id']) or c['id'] in seen or c['workload'] not in WORKLOADS:
            raise ValueError('Invalid/duplicate case identity')
        seen.add(c['id'])
        for key, lower, upper in [('depth', 0, 128), ('sites', 1, 4), ('polymorphism', 1, 2), ('shape', 4, 8192), ('threads', 1, 64)]:
            if type(c[key]) is not int or not lower <= c[key] <= upper:
                raise ValueError('Invalid case parameter: ' + key)
    if {c['workload'] for c in cases} != set(required_workloads):
        raise ValueError('Workloads differ from the explicitly declared scope')
    return cases


def balanced_schedule(seeds, forks, cases, schedule_seed):
    modes = ['plain', BASELINE, *MODES]
    blocks = list(itertools.product(seeds, range(forks)))
    n = len(modes)
    if len(blocks) % (2 * n):
        raise ValueError('seed count * forks must be a multiple of 20 for exact position and A/B balance (5 seeds * 4 forks)')
    rng = random.Random(schedule_seed)
    events = []
    for runtime in ('8', '17'):
        for case in cases:
            orders = []
            for _ in range(len(blocks) // (2 * n)):
                base = modes[:]; rng.shuffle(base)
                for shift in range(n):
                    row = base[shift:] + base[:shift]
                    orders += [row, list(reversed(row))]
            rng.shuffle(orders)
            paired = blocks[:]; rng.shuffle(paired)
            for (seed, fork), order in zip(paired, orders):
                for position, mode in enumerate(order):
                    events.append({'ordinal': len(events), 'runtime': runtime, 'caseId': case['id'], 'seed': seed,
                                   'fork': fork, 'mode': mode, 'position': position})
    return events


def parse_probe(result, expected_kind):
    text = verified_file(result['stdout']).read_text(encoding='utf-8-sig').strip()
    import json
    data = json.loads(text)
    if data.get('schema') != 'native-opt-p2-probe/1' or data.get('kind') != expected_kind:
        raise ValueError('Missing exact probe completion contract')
    if expected_kind == 'verify' and (data.get('cases') != 1024 or type(data.get('checksum')) is not int):
        raise ValueError('Missing verification denominator/checksum')
    if expected_kind == 'startup' and (data.get('cases') != 1 or type(data.get('result')) is not int or data.get('firstCallNs', 0) <= 0):
        raise ValueError('Missing cold first-call result')
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('variants', 'tool-jar', 'java8', 'java17', 'environment', 'out'):
        parser.add_argument('--' + name, required=True, type=absolute)
    parser.add_argument('--cases', type=absolute)
    parser.add_argument('--workload-scope', choices=('full', 'invoke-field-release'), default='full')
    parser.add_argument('--forks', type=int, default=4)
    parser.add_argument('--warmup', type=int, default=5)
    parser.add_argument('--iterations', type=int, default=5)
    parser.add_argument('--seconds', type=int, default=1)
    parser.add_argument('--startup-jvms', type=int, default=10)
    parser.add_argument('--schedule-seed', type=int, default=20261027)
    parser.add_argument('--timeout', type=int, default=600)
    args = parser.parse_args()
    if min(args.warmup, args.iterations) < 5 or args.forks < 3 or args.seconds < 1 or args.startup_jvms < 10:
        parser.error('Minimum 3 forks, 5x1s warmup/measurement, 10 fresh startup JVMs')
    manifest = load(args.variants)
    if manifest.get('schema') != 'native-opt-p2-benchmark-variants/1' or manifest.get('status') != 'built-not-measured':
        parser.error('Require a completed frozen variant manifest')
    if digest(args.tool_jar) != manifest.get('toolSha256'):
        parser.error('--tool-jar differs from the frozen conversion identity')
    with zipfile.ZipFile(verified_file(manifest['inputs']['harness'])) as harness:
        canonical_selection = harness.read('META-INF/p2-benchmark-selection.txt').decode('utf-8-sig').splitlines()
        if any(n.startswith('benchpayload/') for n in harness.namelist()):
            parser.error('Frozen harness must not shadow the selected payload')
    if set(manifest['selection']) != set(canonical_selection):
        parser.error('P2 benchmark requires the frozen harness exact VM selection contract')
    seeds = manifest['seeds']
    if len(seeds) < 5 or len(seeds) != len(set(seeds)):
        parser.error('Five distinct seeds required')
    wanted = set(itertools.product(seeds, ['plain', BASELINE, *MODES]))
    records = manifest['records']
    if len(records) != len(wanted) or {(r['seed'], r['mode']) for r in records} != wanted:
        parser.error('Incomplete/duplicate eight-mode plus control matrix')
    cases = cases_from(args.cases, args.workload_scope)
    schedule = balanced_schedule(seeds, args.forks, cases, args.schedule_seed)
    environment = load(args.environment)
    if not isinstance(environment, dict) or any(not environment.get(k) for k in ('machineId', 'cpu', 'os', 'powerPlan', 'temperature', 'antivirus', 'backgroundLoad')):
        parser.error('Environment observations missing; use an explicit not-recorded value rather than inventing a setting')
    root = new_run(args.out)
    report = {'schema': 'native-opt-p2-benchmark-run/1', 'implementationStatus': IMPLEMENTATION, 'status': 'incomplete',
              'sessionId': str(uuid.uuid4()), 'startedNs': time.time_ns(), 'toolSha256': manifest['toolSha256'],
              'workloadScope': args.workload_scope,
              'runnerIdentity': freeze(Path(__file__).resolve(), root / 'run-p2-benchmarks.py'),
              'commonIdentity': freeze(Path(__file__).resolve().with_name('p2_benchmark_common.py'), root / 'p2_benchmark_common.py'),
              'variantsIdentity': identity(args.variants), 'environment': environment, 'cases': cases,
              'forks': args.forks, 'warmup': args.warmup, 'iterations': args.iterations, 'seconds': args.seconds,
              'jvmArguments': JVM_ARGS, 'startupJvms': args.startup_jvms, 'seeds': seeds,
              'verification': [], 'startup': [], 'allocation': [], 'measurements': [], 'unresolved': [],
              'functionVerification': 'not-evaluated', 'performance': 'pending', 'promotion': 'blocked'}
    report['denominators'] = {'variantCells': len(records), 'cases': len(cases), 'runtimes': 2,
                              'expectedVerification': len(records) * len(cases) * 2,
                              'expectedStartup': len(records) * len(cases) * 2 * args.startup_jvms,
                              'expectedAllocation': len(records) * len(cases) * 2 * 11,
                              'expectedForkMeasurements': len(schedule)}
    try:
        artifacts = root / 'artifacts'; artifacts.mkdir()
        for name, item in manifest['inputs'].items():
            manifest['inputs'][name] = freeze(verified_file(item), artifacts / (name + absolute(item['path']).suffix))
        manifest['source'] = freeze(verified_file(manifest['source']), artifacts / 'source.json')
        for r in records:
            prefix = str(r['seed']) + '-' + r['mode']
            r['artifact'] = freeze(verified_file(r['artifact']), artifacts / (prefix + '.jar'))
            if 'conversionReport' in r:
                r['conversionReport'] = freeze(verified_file(r['conversionReport']), artifacts / (prefix + '-conversion.json'))
            for n, item in enumerate(r.get('nativeArtifacts', [])):
                r['nativeArtifacts'][n] = freeze(verified_file(item), artifacts / (prefix + '-native-' + str(n) + absolute(item['path']).suffix))
        write(root / 'variants.json', manifest)
        report['variants'] = identity(root / 'variants.json')
        freeze(args.environment, root / 'environment-input.json')
        runtimes = {'8': identity(args.java8), '17': identity(args.java17)}
        report['runtimes'] = runtimes
        write(root / 'schedule.json', {'schema': 'native-opt-p2-benchmark-schedule/1', 'seed': args.schedule_seed,
              'method': 'random-label cyclic rows plus reversed rows; shuffled block assignment',
              'positionBalance': 'exact', 'pairOrderBalance': 'exact', 'events': schedule})
        report['schedule'] = identity(root / 'schedule.json')
        by_variant = {(r['seed'], r['mode']): r for r in records}
        by_case = {c['id']: c for c in cases}
        harness = manifest['inputs']['harness']['path']
        preflight = root / 'preflight'; preflight.mkdir()
        for runtime, java in runtimes.items():
            version_command = command([java['path'], '-version'], root, 'java-' + runtime + '-version')
            version_text = verified_file(version_command['stderr']).read_text(encoding='utf-8', errors='replace')
            expected_version = '1.8.' if runtime == '8' else '17.'
            if ('version "' + expected_version) not in version_text:
                raise ValueError('Actual Java version does not match runtime label: ' + runtime)
            java['versionCommand'] = version_command
            # A failed plain is a failed oracle, not permission to compare common failures.
            for case in cases:
                parameters = [str(case[k]) for k in ('depth', 'sites', 'polymorphism', 'shape')]
                for seed in seeds:
                    oracle = None
                    startup_oracle = None
                    for mode in ['plain', BASELINE, *MODES]:
                        record = by_variant[seed, mode]
                        base = {'runtime': runtime, 'caseId': case['id'], 'seed': seed, 'mode': mode}
                        folder = preflight / (runtime + '-' + case['id'] + '-' + str(seed) + '-' + mode); folder.mkdir()
                        cp = record['artifact']['path'] + os.pathsep + harness
                        prefix = [java['path'], *JVM_ARGS, '-cp', cp, 'bench.P2Probe']
                        res = command([java['path'], *JVM_ARGS, '-Xverify:all', '-cp', cp, 'bench.P2Probe', 'verify', case['workload'], *parameters], folder, 'verify', args.timeout)
                        data = parse_probe(res, 'verify')
                        if mode == 'plain': oracle = data
                        if data != oracle: raise ValueError('Exact verification/plain completion mismatch')
                        report['verification'].append({**base, 'data': data, 'command': res})
                        for attempt in range(args.startup_jvms):
                            res = command([*prefix, 'startup', case['workload'], *parameters], folder, 'startup-' + str(attempt), args.timeout)
                            data = parse_probe(res, 'startup')
                            if mode == 'plain' and attempt == 0: startup_oracle = data['result']
                            if data['result'] != startup_oracle: raise ValueError('Startup/plain exact result mismatch')
                            report['startup'].append({**base, 'attempt': attempt, 'data': data, 'command': res})
                        for regime, count in [('warm-stable', 1), ('forced-gc', 10)]:
                            for attempt in range(count):
                                res = command([*prefix, regime, case['workload'], *parameters], folder, regime + '-' + str(attempt), args.timeout)
                                data = parse_probe(res, 'allocation')
                                report['allocation'].append({**base, 'regime': regime, 'attempt': attempt, 'data': data, 'command': res})
        measurements = root / 'measurements'; measurements.mkdir()
        for event in schedule:
            case = by_case[event['caseId']]
            r = by_variant[event['seed'], event['mode']]
            java = runtimes[event['runtime']]['path']
            verified_file(r['artifact'])
            folder = measurements / str(event['ordinal']); folder.mkdir()
            output = folder / 'jmh.json'
            cp = r['artifact']['path'] + os.pathsep + harness
            argv = [java, '-cp', cp, 'org.openjdk.jmh.Main', '^bench.P2Benchmark.execute$', '-bm', 'avgt', '-tu', 'ns',
                    '-f', '1', '-wi', str(args.warmup), '-i', str(args.iterations), '-w', str(args.seconds) + 's', '-r', str(args.seconds) + 's',
                    '-t', str(case['threads']), '-prof', 'gc', '-foe', 'true', '-rf', 'json', '-rff', output,
                    '-jvm', java, '-jvmArgs', ' '.join(JVM_ARGS)]
            for key in ('workload', 'depth', 'sites', 'polymorphism', 'shape'):
                argv += ['-p', key + '=' + str(case[key])]
            res = command(argv, folder, 'jmh', args.timeout)
            data = load(output)
            if not isinstance(data, list) or len(data) != 1:
                raise ValueError('Expected exactly one workload and one independent fork per event')
            report['measurements'].append({**event, 'jmh': identity(output), 'command': res})
        for r in records:
            verified_file(r['artifact'])
        for item in manifest['inputs'].values(): verified_file(item)
        for java in runtimes.values(): verified_file(java)
        report['status'] = 'measured-not-qualified'
    except Exception as error:
        report['status'] = 'failed'; report['unresolved'].append(str(error))
    report['finishedNs'] = time.time_ns()
    report['denominators'].update(actualVerification=len(report['verification']), actualStartup=len(report['startup']),
        actualAllocation=len(report['allocation']), actualForkMeasurements=len(report['measurements']))
    write(root / 'run.json', report)
    print(root / 'run.json')
    return 0 if report['status'] == 'measured-not-qualified' else 1


if __name__ == '__main__':
    sys.exit(main())
