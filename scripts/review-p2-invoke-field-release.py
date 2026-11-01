"""Review the predeclared, opt-in Java VM invokeField release scope.

Recomputes every benchmark summary from hash-bound raw runs. A passed result is
limited to this workload/platform/backend; original pending/failed evidence is
never rewritten and this does not grant global P2/P10 promotion.
"""
import argparse
import importlib.util
import math
from pathlib import Path
import sys

from p2_benchmark_common import (BASELINE, MODES, absolute, identity, load, new_run,
                               verified_file, write)

TARGET = 'p2-arena-typed-auto-typed-auto'
FRESH = 'p2-fresh-legacy-legacy'
ARENA = 'p2-arena-legacy-legacy'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def target_passes(row):
    ratio, ci = row.get('ratio'), row.get('ci95')
    finite = lambda v: type(v) in (int, float) and math.isfinite(v)
    return (finite(ratio) and 0 < ratio <= .8 and isinstance(ci, list) and len(ci) == 2
            and all(finite(v) and v > 0 for v in ci) and ci[0] <= ci[1] < 1
            and len(row.get('identityChecks', [])) == 5
            and all(c.get('comparable') is True for c in row['identityChecks']))


def evaluate(summary, profile, retention, stacks):
    require(profile.get('schema') == 'lira-p2-partial-performance-profile/1', 'Unknown profile')
    require(profile.get('platform') == 'windows-x64' and profile.get('backends') == ['vm']
            and profile.get('workloads') == ['invokeField'], 'Profile scope changed')
    require(profile.get('target') == TARGET and profile.get('baseline') == BASELINE, 'Target changed')
    for key, expected in (('forks', 4), ('warmup', 5), ('iterations', 5), ('seconds', 1),
                          ('sessions', 2), ('startupJvms', 10)):
        require(profile.get(key) == expected, 'Profile budget changed: ' + key)
    require(profile.get('seeds') == list(range(20261012, 20261017)), 'Predeclared seeds changed')
    require(summary.get('schema') == 'native-opt-p2-benchmark-summary/1'
            and summary.get('status') == 'pending', 'Require original observed summary')
    sessions = summary.get('sessions', [])
    require(len(sessions) == 2 and len({s['sessionId'] for s in sessions}) == 2, 'Two sessions required')
    require(summary.get('secondSession') == 'independent-nonoverlapping-observations', 'Sessions not independent')
    require(type(profile.get('predeclaredNs')) is int
            and profile['predeclaredNs'] < min(s['startedNs'] for s in sessions), 'Profile declared after measurement')
    a, b = sessions
    require(a['finishedNs'] < b['startedNs'] or b['finishedNs'] < a['startedNs'], 'Overlapping sessions')
    require(a['variantsIdentity']['sha256'] == b['variantsIdentity']['sha256'] == profile['variants']['sha256'],
            'Variant identity changed')
    require(a['runtimes'] == b['runtimes'] and a['cases'] == b['cases'], 'JDK/cases changed')
    for key in ('machineId', 'cpu', 'os', 'powerPlan', 'antivirus'):
        require(a['environment'][key] == b['environment'][key], 'Environment changed: ' + key)
    sha = profile['tool']['sha256']
    require(summary.get('toolSha256') == sha and retention.get('toolSha256') == sha
            and stacks.get('toolSha256') == sha, 'Tool identity changed')
    targets, allocation = [], []
    for session in sessions:
        require(session['toolSha256'] == sha, 'Session tool changed')
        require(session.get('workloadScope') == 'invoke-field-release'
                and len(session['cases']) == 1 and session['cases'][0]['workload'] == 'invokeField', 'Workload scope changed')
        require(session['measurementConfiguration'] == a['measurementConfiguration'], 'Measurement configuration changed')
        for key in ('forks', 'warmup', 'iterations', 'seconds'):
            require(session['measurementConfiguration'][key] == profile[key], 'Measured budget differs from profile')
        for field, count in (('Verification', 100), ('Startup', 1000), ('Allocation', 1100), ('ForkMeasurements', 400)):
            denominator = session['denominators']
            require(denominator.get('expected' + field) == denominator.get('actual' + field) == count,
                    'Incomplete denominator: ' + field)
        for runtime in ('8', '17'):
            rows = [r for r in session['rows'] if r['runtime'] == runtime and r['axis'] == 'p1'
                    and r['baseline'] == BASELINE and r['candidate'] == TARGET and r['workload'] == 'invokeField']
            require(len(rows) == 1 and target_passes(rows[0]), '20%/CI/identity gate failed: ' + runtime)
            targets.append(dict(sessionId=session['sessionId'], **rows[0]))
            warm = {(r['seed'], r['mode']): r['data'] for r in session['allocation']
                    if r['runtime'] == runtime and r['regime'] == 'warm-stable'}
            require(len(warm) == 50, 'Incomplete warm allocation matrix')
            for seed in profile['seeds']:
                values = {}
                for mode in (BASELINE, *MODES):
                    data = warm[seed, mode]
                    require(data.get('status') == 'observed' and data.get('counterEnabled') is True
                            and data.get('gcCollections') == 0 and data.get('operations', 0) > 0,
                            'Unusable thread allocation counter')
                    values[mode] = data['bytesPerOp']
                require(values[FRESH] > values[ARENA] > values[TARGET] > 0
                        and values[ARENA] > values['p2-arena-typed-auto-legacy'] > values[TARGET]
                        and values[ARENA] > values['p2-arena-legacy-typed-auto'] > values[TARGET],
                        'Allocation ablation does not support the claimed mechanisms')
                allocation.append(dict(sessionId=session['sessionId'], runtime=runtime, seed=seed, bytesPerOp=values))
    require(retention.get('status') == 'passed' and retention.get('qualifiedBackends') == ['vm']
            and retention.get('denominators', {}).get('actualProcesses') == 4
            and retention['denominators'].get('actualIterations') == 16000000, 'VM bounded retention missing')
    require(stacks.get('status') == 'observed' and stacks.get('runtime') == '17', 'Allocation stacks missing')
    by_mode = {r['mode']: r for r in stacks['rows']}
    require(set(by_mode) == {BASELINE, *MODES}, 'Stack ablations incomplete')
    fresh_samples = by_mode[FRESH]['samples']
    require(any(any(f['originalOwner'] == 'net/allenpixel/obfuscator/vmrt/Frame' and f['method'] == '<init>'
                    for f in s['frames']) for s in fresh_samples), 'No fresh Frame allocation stack observed')
    require(any(s['originalObjectClass'] == 'java/lang/Long' and any(
                f['originalOwner'] == 'net/allenpixel/obfuscator/vmrt/VM' for f in s['frames'])
                for s in by_mode[ARENA]['samples']), 'No legacy boxing allocation stack observed')
    require(any(s['originalObjectClass'] == 'java/lang/invoke/MethodHandles$Lookup'
                for s in by_mode[TARGET]['samples']), 'Residual allocation not explained by a sampled stack')
    return targets, allocation


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('summary', 'profile', 'retention', 'stacks', 'out'):
        parser.add_argument('--' + name, type=absolute, required=True)
    args = parser.parse_args()
    root = new_run(args.out)
    result = dict(schema='lira-p2-invoke-field-release-review/1', status='failed',
                  qualifiedBackends=['vm'], workloadScope='invoke-field-release',
                  scope='Windows x64, Java VM opt-in; no global P2/P10 or Native promotion',
                  promotion='blocked', protection='not-evaluated', checks={}, unresolved=[])
    try:
        summary, profile, retention, stacks = map(load, (args.summary, args.profile, args.retention, args.stacks))
        result.update(toolSha256=profile['tool']['sha256'], summary=identity(args.summary), profile=identity(args.profile),
                      retention=identity(args.retention), stacks=identity(args.stacks))
        spec = importlib.util.spec_from_file_location('p2_summary', Path(__file__).with_name('summarize-p2-benchmarks.py'))
        module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        for session in summary['sessions']:
            require(module.summarize(verified_file(session['run'])) == session, 'Summary differs from recomputed raw evidence')
        for item in (profile['tool'], profile['variants'], profile['runner'], profile['common']):
            verified_file(item)
        # Recheck each nested hash-bound raw reference, including retention and JFR logs.
        collector_spec = importlib.util.spec_from_file_location('p2_collector', Path(__file__).with_name('collect-p2-closeout.py'))
        collector = importlib.util.module_from_spec(collector_spec); collector_spec.loader.exec_module(collector)
        for evidence in (retention, stacks):
            for item in collector.references(evidence): verified_file(item)
        targets, allocation = evaluate(summary, profile, retention, stacks)
        result.update(status='passed', targets=targets, allocation=allocation,
                      secondSession='passed', allocationMechanism='passed', boundedRetention='passed',
                      checks={name: {'status': 'passed'} for name in ('rawRecomputation', 'scopeAndIdentity',
                          'twoSessionTarget', 'counterAblationsAndSampledStacks', 'finiteVmRetention')},
                      denominators=dict(expectedSessions=2, actualSessions=2, expectedTargets=4, actualTargets=len(targets),
                          expectedWarmAblationGroups=20, actualWarmAblationGroups=len(allocation),
                          expectedForks=800, actualForks=sum(s['denominators']['actualForkMeasurements'] for s in summary['sessions'])),
                      limits=['One machine; temperature not sampled; other applications uncontrolled.',
                          'invokeField only; no product-wide throughput/tail-latency or other-workload speed claim.',
                          'JDK 8 JMH GC profiler is not adopted; ThreadMXBean counters are retained.',
                          'JFR stacks are samples from JDK 17/one seed; absence is not zero-allocation proof.',
                          'Residual Lookup allocation remains; fresh P2 allocation regression is reported.',
                          'Retention is a finite workload bound, not an unlimited-lifetime guarantee.',
                          'Raw summary stays pending for global acceptance; Native retention failures remain failures.'])
    except Exception as error:
        result['unresolved'].append(str(error))
    write(root / 'report.json', result)
    print(root / 'report.json')
    return 0 if result['status'] == 'passed' else 1


if __name__ == '__main__':
    sys.exit(main())
