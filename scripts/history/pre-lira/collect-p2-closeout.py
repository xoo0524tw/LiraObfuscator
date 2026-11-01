"""Collect true P2 statuses without running qualification, products, or rollback.

All inputs are file paths. --source-manifest accepts the frozen source.json from
build-p2-benchmark-variants.py. Qualification must use native-opt-p2-qualification/1
and contain checks, denominators, status, toolSha256 and runs. Other report
schemas are preserved, never relabeled. A claim is only eligible for review if
checks explicitly pass, positive expected/actual denominators reconcile, tool
identity matches, and referenced files verify. Missing or unfamiliar denominator
contracts are pending, never silently interpreted as zero or passed.
"""
import argparse
from collections import Counter
import itertools
import re
import sys
from p2_benchmark_common import IMPLEMENTATION, absolute, digest, freeze, identity, load, new_run, provenance, verified_file, write

CHECKPOINT = 'e1ab195'
RESTORE_REF = 'restore/p2-before-t5-t10-20261027'
CATEGORIES = ('qualification', 'benchmark', 'retention', 'product', 'rollback')
SUCCESS = {'passed', 'function-verified'}


def references(value):
    if isinstance(value, dict):
        if 'path' in value and 'sha256' in value:
            yield value
        for child in value.values(): yield from references(child)
    elif isinstance(value, list):
        for child in value: yield from references(child)


def checks_complete(checks):
    values = list(checks.values()) if isinstance(checks, dict) else checks
    if not isinstance(values, list) or not values: return False
    return all(v is True or (isinstance(v, dict) and v.get('status') == 'passed') for v in values)


def denominator_issues(value):
    """Do not equate reject/skip with execution. Keep raw denominators in output."""
    issues, pairs = [], []
    if not isinstance(value, dict) or not value:
        return ['missing nonempty denominator object']
    def walk(node, prefix='denominators'):
        if not isinstance(node, dict): return
        outcomes = {'fixtures', 'cells', 'executionMatch', 'expectedReject', 'notSelected', 'failedCells'}
        classified = set(node) == outcomes
        if classified:
            if any(type(v) is not int or v < 0 for v in node.values()):
                issues.append(prefix + ' contains invalid outcome counters')
            elif (node['fixtures'] <= 0 or node['cells'] < node['fixtures']
                  or sum(node[k] for k in outcomes - {'fixtures', 'cells'}) != node['cells']):
                issues.append(prefix + ' outcome partition is empty or incomplete')
        for key, val in node.items():
            if type(val) is int and val < 0: issues.append(prefix + '.' + key + ' is negative')
            if isinstance(val, dict): walk(val, prefix + '.' + key)
        for expected, actual in [('expected', 'actual'), ('expected', 'observed'), ('required', 'completed'),
                                 ('plannedMatrices', 'completedMatrices'), ('plannedMatrices', 'passedDualJdkMatrices')]:
            if expected in node and actual in node:
                pairs.append((prefix, node[expected], node[actual]))
        for key in node:
            # This is an observed capability outcome, not a planned denominator.
            # Only the exact reviewed outcome schema gets this interpretation.
            if classified and key == 'expectedReject': continue
            if key.startswith('expected') and len(key) > 8:
                actual = 'actual' + key[8:]
                if actual not in node: issues.append(prefix + '.' + actual + ' missing')
                else: pairs.append((prefix + '.' + key, node[key], node[actual]))
    walk(value)
    if not pairs: issues.append('no explicit expected/actual denominator pair; manual schema review required')
    for label, expected, actual in pairs:
        if type(expected) is not int or type(actual) is not int or expected <= 0 or expected != actual:
            issues.append(label + ' is empty, invalid or incomplete')
    return issues


def qualification_issues(report, path):
    """The real qualify-p2.py contract is matrix-only, with separate lifecycle gates."""
    issues, verified = [], []
    seeds, runs = report.get('seeds', []), report.get('runs', [])
    if report.get('tier') != 'full' or not isinstance(seeds, list) or len(seeds) < 10 or len(set(seeds)) != len(seeds):
        issues.append('full qualification with at least ten distinct seeds required')
    if not isinstance(runs, list): return issues + ['runs must be an array'], verified
    expected = set(itertools.product(seeds, ('fresh', 'arena'), ('legacy', 'typed-auto'), ('legacy', 'typed-auto')))
    actual = [(r.get('seed'), r.get('frameMode'), r.get('invokeMode'), r.get('fieldMode')) for r in runs]
    if len(actual) != len(expected) or set(actual) != expected:
        issues.append('qualification eight-mode/seed matrix is incomplete or duplicated')
    totals = Counter()
    for run in runs:
        if run.get('status') != 'passed' or run.get('replayStatus') not in ('passed', 'passed-with-versioned-oracle'):
            issues.append('matrix or dual-JDK replay not passed: ' + str(run.get('id')))
        if run.get('execution', {}).get('exitCode') != 0 or run.get('evidence', {}).get('status') != 'passed':
            issues.append('matrix execution/evidence not passed: ' + str(run.get('id')))
        directory = absolute(run['path'])
        if not directory.is_relative_to(path.parent): raise ValueError('matrix path outside qualification run')
        verified.append(identity(verified_file({'path': str(directory / 'report.json'), 'sha256': run['sourceReportSha256']})))
        raw_counts = run.get('evidence', {}).get('denominators', {})
        if not isinstance(raw_counts, dict) or any(type(v) is not int or v < 0 for v in raw_counts.values()):
            issues.append('invalid matrix outcome denominators')
        else: totals.update(raw_counts)
    denominators = report.get('denominators', {})
    if denominators.get('plannedMatrices') != len(expected) or denominators.get('completedMatrices') != len(runs):
        issues.append('planned/completed matrix denominator mismatch')
    if denominators.get('passedDualJdkMatrices') != sum(r.get('status') == 'passed' for r in runs):
        issues.append('dual-JDK denominator mismatch')
    if denominators.get('matrixTotals') != dict(totals): issues.append('matrixTotals do not match per-run outcomes')
    return issues, verified


def consume(category, path, tool_sha):
    row = {'category': category, 'status': 'not-evaluated', 'sourceStatus': None, 'report': None,
           'denominators': None, 'checks': None, 'unresolved': [], 'eligibleForScopedReview': False}
    if path is None:
        row['unresolved'].append('report not supplied'); return row
    try:
        row['report'] = identity(path)
        report = load(path)
        if not isinstance(report, dict): raise ValueError('report root must be an object')
        row['schema'] = report.get('schema'); row['sourceStatus'] = report.get('status')
        row['denominators'] = report.get('denominators'); row['checks'] = report.get('checks')
        row['runs'] = report.get('runs')
        row['backends'] = report.get('backends')
        if category == 'qualification' and report.get('schema') != 'native-opt-p2-qualification/1':
            row['unresolved'].append('qualification schema must be native-opt-p2-qualification/1')
        required = ('schema', 'checks', 'denominators', 'status', 'toolSha256') + (('runs',) if category == 'qualification' else ())
        for key in required:
            if key not in report or report[key] in (None, '', [], {}): row['unresolved'].append('missing field: ' + key)
        if not tool_sha or report.get('toolSha256') != tool_sha:
            row['unresolved'].append('tool identity absent or does not match this closeout')
        if category == 'qualification' and not isinstance(report.get('runs'), list):
            row['unresolved'].append('qualification runs must be a nonempty array')
        checks = report.get('checks')
        if category == 'qualification' and isinstance(checks, list):
            row['scope'] = report.get('scope')
            row['deferredChecks'] = [c for c in checks if c.get('name') == 'long-lived-loader-retention-product-rollback']
            checks = [c for c in checks if c.get('name') != 'long-lived-loader-retention-product-rollback']
        if not checks_complete(checks): row['unresolved'].append('checks not explicitly all passed')
        row['unresolved'] += denominator_issues(report.get('denominators'))
        if report.get('unresolved'): row['unresolved'].append({'sourceUnresolved': report['unresolved']})
        refs = list(references(report)); row['verifiedReferences'] = []
        for item in refs:
            row['verifiedReferences'].append(identity(verified_file(item)))
        # qualify-p2.py writes a relative-path -> SHA-256 artifact map, not path/sha256 objects.
        artifact_map = report.get('artifacts', {})
        if isinstance(artifact_map, dict):
            for name, sha in artifact_map.items():
                if not isinstance(sha, str): continue
                bound = (path.parent / name).resolve()
                if not bound.is_relative_to(path.parent): raise ValueError('artifact map escapes report run')
                row['verifiedReferences'].append(identity(verified_file({'path': str(bound), 'sha256': sha})))
        if category == 'qualification' and report.get('schema') == 'native-opt-p2-qualification/1':
            issues, verified = qualification_issues(report, path)
            row['unresolved'] += issues; row['verifiedReferences'] += verified
        if not row['verifiedReferences']: row['unresolved'].append('no hash-bound raw run/artifact references')
        if category == 'rollback':
            if report.get('restoreCheckpoint') != CHECKPOINT: row['unresolved'].append('rollback checkpoint mismatch/missing')
            if report.get('performed') is not True: row['unresolved'].append('rollback drill not performed')
            checks = report.get('checks', {})
            for key in ('baselineSmoke', 'policy', 'output', 'productEntry'):
                if not isinstance(checks, dict) or not checks_complete([checks.get(key)]):
                    row['unresolved'].append('rollback check missing/not passed: ' + key)
        if category == 'benchmark':
            for key in ('secondSession', 'allocationMechanism', 'boundedRetention'):
                if report.get(key) != 'passed': row['unresolved'].append('benchmark gate pending: ' + key)
        if report.get('status') in {'failed', 'inconclusive', 'blocked'}:
            row['status'] = report['status']
        elif report.get('status') in SUCCESS and not row['unresolved']:
            row['status'] = 'reported-passed-hash-checked'
            row['eligibleForScopedReview'] = True
        else:
            row['status'] = 'pending'
    except (OSError, ValueError, KeyError, TypeError) as error:
        row['status'] = 'failed'; row['unresolved'].append(str(error))
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-manifest', type=absolute, required=True)
    parser.add_argument('--tool-jar', type=absolute)
    parser.add_argument('--artifact', type=absolute, action='append', default=[])
    parser.add_argument('--unresolved', type=absolute, help='JSON array of open issues; preserved verbatim')
    for category in CATEGORIES: parser.add_argument('--' + category, type=absolute)
    parser.add_argument('--out', type=absolute, required=True)
    args = parser.parse_args()
    root = new_run(args.out); inputs = root / 'inputs'; inputs.mkdir()
    result = {'schema': 'native-opt-p2-closeout-results/1', 'phase': 'P2', 'task': 'T10',
              'implementationStatus': IMPLEMENTATION, 'status': 'pending', 'functionVerification': 'not-evaluated',
              'performance': 'not-evaluated', 'protection': 'not-evaluated', 'promotion': 'blocked',
              'restoreCheckpoint': CHECKPOINT, 'restoreRef': RESTORE_REF, 'lastFunctionGood': None,
              'lastReleaseGood': None, 'tagCreated': False, 'rollbackExecutedByCollector': False,
              'source': None, 'tool': None, 'artifacts': [], 'reports': [], 'unresolved': [],
              'rollbackPlan': [
                  'Preserve candidate tool, JAR/DLL, ABI, policy, selection, hashes, raw failures and dirty/untracked source first.',
                  'After separate authorization, disable frame/invoke/field opt-ins; policy-forbidden fallback must reject.',
                  'Verify a whole known-function-good bundle from its actual receipt; this collector establishes no new function-good bundle.',
                  'Checkpoint e1ab195 / restore/p2-before-t5-t10-20261027 is a source recovery reference, not a release/function qualification.',
                  'Review actual commit dependencies before any new revert commits: generator/runtime API, typed field, typed invoke, site schema, stub, arena.',
                  'Never mix individual runtime classes/ABI or replace only Frame.class; do not reset --hard, clean, overwrite tags, or delete failed evidence.',
                  'In a separately authorized session, run baseline smoke, policy/output checks and required product entry; record actual exits and denominators in a new rollback report.']}
    try:
        source = load(args.source_manifest)
        result['source'] = freeze(args.source_manifest, inputs / 'source.json')
        result['implementationSource'] = source.get('head')
        result['sourceClean'] = source.get('sourceClean')
        if not re.fullmatch(r'[0-9a-fA-F]{40}', source.get('head', '')) or type(source.get('sourceClean')) is not bool or not source.get('files'):
            result['unresolved'].append('source manifest lacks full head/sourceClean/source files')
        for item in source.get('files', []): verified_file(item)
        if source.get('sourceClean') is not True: result['unresolved'].append('dirty source; not promotion evidence')
        if args.tool_jar:
            result['tool'] = freeze(args.tool_jar, inputs / 'tool.jar')
            result['toolBuild'] = provenance(verified_file(result['tool']))
            if result['toolBuild'].get('sourceHead') != result['implementationSource']:
                result['unresolved'].append('tool build source differs from supplied source manifest')
            if result['toolBuild'].get('dirtyStatus') != '': result['unresolved'].append('tool not built from clean source')
        else: result['unresolved'].append('tool not supplied')
        result['toolSha256'] = result['tool']['sha256'] if result['tool'] else None
        for index, path in enumerate(args.artifact):
            result['artifacts'].append(freeze(path, inputs / (str(index) + '-' + path.name)))
        if not result['artifacts']: result['unresolved'].append('artifact bundle not supplied')
        if args.unresolved:
            extra = load(args.unresolved)
            if not isinstance(extra, list): raise ValueError('--unresolved must be a JSON array')
            result['unresolved'] += extra
            freeze(args.unresolved, inputs / 'unresolved.json')
        for category in CATEGORIES:
            path = getattr(args, category)
            row = consume(category, path, result['toolSha256'])
            if path and path.is_file(): row['frozenReport'] = freeze(path, inputs / (category + '.json'))
            result['reports'].append(row)
            if not row['eligibleForScopedReview']:
                result['unresolved'].append({'category': category, 'status': row['status'], 'reasons': row['unresolved']})
        by_category = {r['category']: r for r in result['reports']}
        result['functionVerification'] = by_category['qualification']['status']
        result['qualifiedBackends'] = by_category['qualification'].get('backends')
        result['performance'] = by_category['benchmark']['status']
        result['retention'] = by_category['retention']['status']
        result['product'] = by_category['product']['status']
        result['rollback'] = by_category['rollback']['status']
        result['status'] = 'ready-for-scoped-review' if not result['unresolved'] else 'pending'
    except (OSError, ValueError, KeyError, TypeError) as error:
        result['status'] = 'failed'; result['unresolved'].append(str(error))
    write(root / 'results.json', result)
    index = {'schema': 'native-opt-p2-closeout-index/1', 'implementationStatus': IMPLEMENTATION,
             'status': result['status'], 'results': identity(root / 'results.json'),
             'files': [identity(p) for p in sorted(inputs.iterdir()) if p.is_file()],
             'restoreCheckpoint': CHECKPOINT, 'restoreRef': RESTORE_REF,
             'promotion': 'blocked', 'historyRewritten': False}
    write(root / 'index.json', index)
    print(root / 'results.json')
    # Pending evidence is not a successful qualification exit.
    return 0 if result['status'] == 'ready-for-scoped-review' else 2


if __name__ == '__main__':
    sys.exit(main())
