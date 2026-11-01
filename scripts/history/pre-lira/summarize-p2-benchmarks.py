"""Summarize P2 pairs with fork-unit, seed-stratified bootstrap intervals.

Each --run is a run.json file. Different sessions are NEVER pooled. A second
nonoverlapping session is checked separately, not renamed to a passed gate.
"""
import argparse
import itertools
import math
import random
import statistics
import sys
from p2_benchmark_common import (BASELINE, IMPLEMENTATION, MODES, WORKLOAD_SCOPES, comparison, identity, load,
    new_run, normalize_conversion, verified_file, write, absolute)


def finite(value):
    return type(value) in (int, float) and math.isfinite(value)


def paired_ratio(pairs, resamples=10000, seed=20261027):
    """Pairs: [(diversification_seed, fork_id, baseline_ns, candidate_ns)]."""
    if len({(s, f) for s, f, _, _ in pairs}) != len(pairs):
        raise ValueError('Duplicate fork unit')
    groups = {}
    for s, _, a, b in pairs:
        if not finite(a) or not finite(b) or min(a, b) <= 0:
            raise ValueError('Invalid fork mean')
        groups.setdefault(s, []).append(math.log(b / a))
    if len(groups) < 5 or min(map(len, groups.values())) < 3:
        raise ValueError('Need five seeds and three independent paired forks per seed')
    point = math.exp(statistics.mean(statistics.mean(v) for v in groups.values()))
    rng = random.Random(seed)
    samples = []
    for _ in range(resamples):
        samples.append(math.exp(statistics.mean(statistics.mean(rng.choices(v, k=len(v))) for v in groups.values())))
    samples.sort()
    return {'ratio': point, 'ci95': [samples[int(.025 * resamples)], samples[min(resamples - 1, int(.975 * resamples))]],
            'unit': 'paired independent JVM fork; iterations averaged within fork',
            'estimator': 'geometric ratio; equal fixed-seed strata; percentile within-seed paired bootstrap',
            'forkPairs': len(pairs), 'seeds': len(groups), 'resamples': resamples,
            'scope': 'conditional on these fixed seeds; not an unseen-seed confidence interval'}


def contrasts():
    rows = []
    for name, modes in MODES.items():
        for axis, key, old, new in [('frame', 'frameMode', 'fresh', 'arena'), ('invoke', 'invokeMode', 'legacy', 'typed-auto'), ('field', 'fieldMode', 'legacy', 'typed-auto')]:
            if modes[key] == old:
                target = {**modes, key: new}
                candidate = next(m for m, v in MODES.items() if v == target)
                rows.append((axis, name, candidate))
        rows.append(('p1', BASELINE, name))
    return rows


def check_command(command):
    if command.get('exitCode') != 0 or not isinstance(command.get('argv'), list):
        raise ValueError('Nonzero/missing command receipt')
    verified_file(command['stdout']); verified_file(command['stderr'])


def validate_run(path):
    run = load(path)
    if run.get('schema') != 'native-opt-p2-benchmark-run/1' or run.get('status') != 'measured-not-qualified':
        raise ValueError('Only complete, nonfailed runs can be summarized')
    scope = run.get('workloadScope', 'full')
    # Scope is validated independently; a partial run cannot inherit full-suite claims.
    if scope not in WORKLOAD_SCOPES or {c['workload'] for c in run.get('cases', [])} != set(WORKLOAD_SCOPES[scope]):
        raise ValueError('Measured workloads do not match their declared scope')
    for name in ('runnerIdentity', 'commonIdentity'):
        if name in run:
            verified_file(run[name])
    variants = load(verified_file(run['variants']))
    for item in variants['inputs'].values(): verified_file(item)
    if variants['inputs']['tool']['sha256'] != run['toolSha256'] or variants['seeds'] != run['seeds']:
        raise ValueError('Tool/seed manifest identity mismatch')
    for runtime in run['runtimes'].values():
        verified_file(runtime)
        check_command(runtime['versionCommand'])
    records = {(r['seed'], r['mode']): r for r in variants['records']}
    if len(records) != len(variants['records']): raise ValueError('Duplicate variant identity')
    for r in records.values():
        verified_file(r['artifact'])
        for key, name in [('inputSha256', 'payload'), ('selectionSha256', 'selection'), ('policySha256', 'policy')]:
            if r[key] != variants['inputs'][name]['sha256']: raise ValueError('Frozen identity mismatch: ' + key)
        if r['mode'] == 'plain':
            if r['artifact']['sha256'] != r['inputSha256']: raise ValueError('Plain is not the frozen input')
            continue
        tool = variants['inputs']['p1Tool' if r['mode'] == BASELINE else 'tool']
        if r['toolSha256'] != tool['sha256']: raise ValueError('Variant tool identity mismatch')
        report = load(verified_file(r['conversionReport']))
        normalized = normalize_conversion(report, r['artifact'], variants['selection'], r, p1=r['mode'] == BASELINE)
        if any(r.get(k) != v for k, v in normalized.items()):
            raise ValueError('Conversion identity/coverage differs from original report')
        if r['inputSha256'] != report.get('inputSha256') or r['policySha256'] != report.get('policySha256'):
            raise ValueError('Input/policy report mismatch')
    schedule = load(verified_file(run['schedule']))['events']
    if len(schedule) != len(run['measurements']):
        raise ValueError('Missing scheduled fork')
    cases = {c['id']: c for c in run['cases']}
    modes = ['plain', BASELINE, *MODES]
    wanted = set(itertools.product(('8', '17'), cases, run['seeds'], modes))
    if len(run['seeds']) < 5 or run['forks'] < 3 or run['iterations'] < 5 or run['warmup'] < 5 or run['seconds'] < 1:
        raise ValueError('Below minimum formal measurement budget')
    for key, attempts in [('verification', 1), ('startup', run['startupJvms']), ('allocation', 11)]:
        seen = set()
        for row in run[key]:
            base = (row['runtime'], row['caseId'], row['seed'], row['mode'])
            extra = (row.get('regime'), row.get('attempt', 0))
            if base not in wanted or (base, extra) in seen:
                raise ValueError('Unexpected/duplicate diagnostic cell')
            seen.add((base, extra))
            check_command(row['command'])
            if load(verified_file(row['command']['stdout'])) != row['data']:
                raise ValueError('Diagnostic differs from raw stdout')
        if len(seen) != len(wanted) * attempts:
            raise ValueError('Incomplete diagnostic denominator: ' + key)
    if run['startupJvms'] < 10:
        raise ValueError('Missing ten fresh JVMs')
    verify = {(r['runtime'], r['caseId'], r['seed'], r['mode']): r['data'] for r in run['verification']}
    for runtime, case, seed, mode in wanted:
        value = verify[runtime, case, seed, mode]
        if value.get('cases') != 1024 or value != verify[runtime, case, seed, 'plain']:
            raise ValueError('Unverified or mismatched exact result')
    means, gc_metrics, absolute_rows = {}, {}, []
    for event, measured in zip(schedule, run['measurements']):
        if any(measured.get(k) != v for k, v in event.items()):
            raise ValueError('Execution order differs from persisted schedule')
        check_command(measured['command'])
        items = load(verified_file(measured['jmh']))
        if len(items) != 1: raise ValueError('Expected one JMH item')
        item = items[0]; metric = item['primaryMetric']; case = cases[event['caseId']]
        if item.get('benchmark') != 'bench.P2Benchmark.execute' or item.get('mode') != 'avgt' or metric.get('scoreUnit') != 'ns/op':
            raise ValueError('Unexpected benchmark/measurement unit')
        if item.get('forks') != 1 or item.get('threads') != case['threads'] or item.get('measurementIterations') != run['iterations'] or item.get('warmupIterations') != run['warmup']:
            raise ValueError('JMH metadata/fork mismatch')
        for key in ('workload', 'depth', 'sites', 'polymorphism', 'shape'):
            if str(item.get('params', {}).get(key)) != str(case[key]): raise ValueError('JMH case parameter mismatch')
        for key in ('warmupTime', 'measurementTime'):
            if item.get(key) not in (str(run['seconds']) + ' s', str(run['seconds']) + 's'):
                raise ValueError('JMH iteration time mismatch')
        raw = metric['rawData']
        if len(raw) != 1 or len(raw[0]) != run['iterations'] or not all(finite(v) and v > 0 for v in raw[0]):
            raise ValueError('Invalid independent fork data')
        key = (event['runtime'], event['caseId'], event['seed'], event['mode'], event['fork'])
        if key in means: raise ValueError('Duplicate measurement fork')
        means[key] = statistics.mean(raw[0])
        gc = item.get('secondaryMetrics', {}).get('gc.alloc.rate.norm', {}).get('score')
        gc_metrics[key] = gc if finite(gc) else None
        absolute_rows.append({**event, 'frameMode': records[event['seed'], event['mode']]['frameMode'],
            'invokeMode': records[event['seed'], event['mode']]['invokeMode'], 'fieldMode': records[event['seed'], event['mode']]['fieldMode'],
            'nsPerOp': means[key], 'jmhAllocationBytesPerOp': gc_metrics[key], 'rawJmh': measured['jmh']})
    expected = {(*base, fork) for base in wanted for fork in range(run['forks'])}
    if set(means) != expected: raise ValueError('Incomplete fork/seed/mode matrix')
    # Independently check the schedule rather than trusting its claimed balance labels.
    for runtime, case in itertools.product(('8', '17'), cases):
        orders = {}
        for e in schedule:
            if (e['runtime'], e['caseId']) == (runtime, case): orders.setdefault((e['seed'], e['fork']), []).append(e['mode'])
        for mode in modes:
            counts = [sum(order[pos] == mode for order in orders.values()) for pos in range(len(modes))]
            if max(counts) != min(counts): raise ValueError('Unbalanced mode position')
        for a, b in itertools.combinations(modes, 2):
            if sum(order.index(a) < order.index(b) for order in orders.values()) * 2 != len(orders):
                raise ValueError('Unbalanced pair order')
    return run, records, means, gc_metrics, absolute_rows


def summarize(path):
    run, records, means, gc, absolutes = validate_run(path)
    rows = []
    targets = {'frame': {'stub', 'tiny', 'recursion', 'callback', 'shape'}, 'invoke': {'invokeOnly', 'invoke'}, 'field': {'fieldOnly', 'invokeField'}, 'p1': set()}
    for case in run['cases']:
        for runtime in ('8', '17'):
            for axis, baseline, candidate in contrasts():
                checks = [dict(seed=s, **comparison(records[s, baseline], records[s, candidate], axis)) for s in run['seeds']]
                pairs = [(s, f, means[runtime, case['id'], s, baseline, f], means[runtime, case['id'], s, candidate, f]) for s in run['seeds'] for f in range(run['forks'])]
                stats = paired_ratio(pairs)
                comparable = all(c['comparable'] for c in checks)
                numeric = stats['ratio'] <= .8 and stats['ci95'][1] < 1
                rows.append({'runtime': runtime, 'caseId': case['id'], 'workload': case['workload'], 'axis': axis,
                    'baseline': baseline, 'candidate': candidate, **MODES[candidate], 'identityChecks': checks,
                    'baselineNsPerOp': statistics.mean(p[2] for p in pairs), 'candidateNsPerOp': statistics.mean(p[3] for p in pairs),
                    **stats, 'predeclaredTarget': case['workload'] in targets[axis],
                    'improvement20Percent': {'numericThresholdObserved': numeric, 'eligibleForAttribution': comparable,
                        'status': 'observed-pending-second-session' if numeric and comparable else 'not-established'},
                    'regression5Percent': {'alert': stats['ratio'] > 1.05, 'ciSupportsRegression': stats['ci95'][0] > 1.05},
                    'performance': 'pending', 'allocationMechanism': 'pending', 'boundedRetention': 'not-evaluated'})
    allocation = []
    for row in run['allocation']:
        data = row['data']; case = next(c for c in run['cases'] if c['id'] == row['caseId'])
        metrics = [gc[row['runtime'], row['caseId'], row['seed'], row['mode'], f] for f in range(run['forks'])]
        mean_gc = statistics.mean(metrics) if all(v is not None for v in metrics) else None
        probe = data.get('bytesPerOp')
        valid = (data.get('status') == 'observed' and data.get('counterEnabled') is True and finite(probe)
                 and data.get('operations', 0) > 0 and data.get('rawAfterBytes', -1) >= data.get('rawBeforeBytes', 0)
                 and data.get('allocatedBytes') == data.get('rawAfterBytes', 0) - data.get('rawBeforeBytes', 0)
                 and math.isclose(probe, data.get('allocatedBytes', 0) / data['operations']))
        quality = 'not-adopted'
        if valid and row['regime'] == 'warm-stable' and data.get('gcCollections') == 0 and case['threads'] == 1 and mean_gc is not None:
            quality = 'consistent-observation' if abs(mean_gc - probe) <= max(8, .25 * max(mean_gc, probe)) else 'conflicts-with-thread-counter'
        elif valid and row['regime'] == 'forced-gc': quality = 'gc-observed-reclamation-not-instrumented'
        allocation.append({**row, 'jmhBytesPerOp': mean_gc, 'quality': quality,
                           'mechanismProof': 'pending; counters do not isolate Frame/arrays/target allocation'})
    return {'sessionId': run['sessionId'], 'run': identity(path), 'variantsIdentity': run['variantsIdentity'],
            'workloadScope': run.get('workloadScope', 'full'),
            'toolSha256': run['toolSha256'], 'startedNs': run['startedNs'], 'finishedNs': run['finishedNs'],
            'environment': run['environment'], 'denominators': run['denominators'], 'cases': run['cases'],
            'measurementConfiguration': {k: run[k] for k in ('forks', 'warmup', 'iterations', 'seconds', 'jvmArguments')},
            'runtimes': {k: v['sha256'] for k, v in run['runtimes'].items()},
            'rows': rows, 'absoluteForkMeasurements': absolutes, 'allocation': allocation, 'startup': run['startup'],
            'coldScope': 'fresh JVM, not cold OS; load/decrypt/adapter subphases not instrumented',
            'tailLatency': 'not-evaluated; never derived from fork averages'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--run', type=absolute, action='append', required=True)
    parser.add_argument('--out', type=absolute, required=True)
    args = parser.parse_args()
    root = new_run(args.out)
    result = {'schema': 'native-opt-p2-benchmark-summary/1', 'implementationStatus': IMPLEMENTATION,
              'status': 'pending', 'performance': 'pending', 'promotion': 'blocked', 'sessions': [], 'unresolved': []}
    try:
        sessions = [summarize(p) for p in args.run]; result['sessions'] = sessions
        result['toolSha256'] = sessions[0]['toolSha256']
        result['denominators'] = {s['sessionId']: s['denominators'] for s in sessions}
        result['runs'] = [s['run'] for s in sessions]
        result['allocationMechanism'] = 'pending'
        result['boundedRetention'] = 'not-evaluated'
        result['checks'] = {'rawEvidence': {'status': 'observed-not-qualified'}, 'enablement': {'status': 'pending'}}
        repeated = len(sessions) >= 2 and len({s['sessionId'] for s in sessions}) == len(sessions)
        for a, b in itertools.combinations(sessions, 2):
            repeated &= (a['variantsIdentity']['sha256'] == b['variantsIdentity']['sha256'] and a['cases'] == b['cases']
                         and a['workloadScope'] == b['workloadScope']
                         and a['measurementConfiguration'] == b['measurementConfiguration'] and a['runtimes'] == b['runtimes']
                         and all(a['environment'][k] == b['environment'][k] for k in ('machineId', 'cpu', 'os', 'powerPlan', 'antivirus'))
                         and (a['finishedNs'] < b['startedNs'] or b['finishedNs'] < a['startedNs']))
        result['secondSession'] = 'independent-nonoverlapping-observations' if repeated else 'pending'
        result['reproducedTargets'] = []
        if repeated:
            for index, row in enumerate(sessions[0]['rows']):
                if row['predeclaredTarget']:
                    matching = [s['rows'][index] for s in sessions]
                    result['reproducedTargets'].append({k: row[k] for k in ('runtime', 'caseId', 'axis', 'baseline', 'candidate')} | {
                        'numericThresholdObservedInEverySession': all(r['improvement20Percent']['numericThresholdObserved'] and r['improvement20Percent']['eligibleForAttribution'] for r in matching),
                        'status': 'pending-qualification-allocation-retention-review'})
        result['unresolved'] += ['Allocation mechanism and bounded retention require separate current reports.',
                                 'No automatic defaults, promotion, second-machine or product acceptance.',
                                 'P1 ABI/site omissions are explicit; P1 timings are cross-version controls, not isolated arena attribution.']
    except Exception as error:
        result['status'] = 'failed'; result['unresolved'].append(str(error))
    write(root / 'summary.json', result)
    print(root / 'summary.json')
    return 1 if result['status'] == 'failed' else 0


if __name__ == '__main__':
    sys.exit(main())
