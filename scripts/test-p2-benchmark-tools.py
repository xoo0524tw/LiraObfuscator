"""Pure contract tests for P2 tooling; external evidence is never fabricated."""
import importlib.util
import itertools
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import p2_benchmark_common as common


def module(name):
    spec = importlib.util.spec_from_file_location(name.replace('-', '_'), Path(__file__).resolve().with_name(name + '.py'))
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


runner = module('run-p2-benchmarks')
summary = module('summarize-p2-benchmarks')
collector = module('collect-p2-closeout')
release_review = module('review-p2-invoke-field-release')


class P2Contracts(unittest.TestCase):
    def test_eight_modes_are_independent_axes(self):
        self.assertEqual(8, len(common.MODES))
        self.assertEqual(8, len({tuple(m.values()) for m in common.MODES.values()}))
        self.assertIn('p2-arena-typed-auto-typed-auto', common.MODES)

    def test_schedule_has_exact_position_and_pair_order_balance(self):
        cases = [{'id': 'stub'}]
        events = runner.balanced_schedule([11, 12, 13, 14, 15], 4, cases, 71)
        self.assertEqual(events, runner.balanced_schedule([11, 12, 13, 14, 15], 4, cases, 71))
        for runtime in ('8', '17'):
            blocks = {}
            for e in events:
                if e['runtime'] == runtime:
                    blocks.setdefault((e['seed'], e['fork']), []).append(e['mode'])
            modes = ['plain', common.BASELINE, *common.MODES]
            for mode in modes:
                self.assertEqual([2] * 10, [sum(row[p] == mode for row in blocks.values()) for p in range(10)])
            for a, b in itertools.combinations(modes, 2):
                self.assertEqual(10, sum(row.index(a) < row.index(b) for row in blocks.values()))

    def test_unbalanced_budget_is_rejected_not_silently_reduced(self):
        with self.assertRaises(ValueError):
            runner.balanced_schedule([1, 2, 3, 4, 5], 3, [{'id': 'stub'}], 71)

    def test_full_workload_scope_remains_the_default(self):
        self.assertEqual(set(common.WORKLOADS), {c['workload'] for c in runner.cases_from(None)})
        with self.assertRaises(ValueError):
            runner.cases_from(None, 'unknown')

    def test_partial_scope_cannot_be_presented_as_full_suite(self):
        partial = runner.cases_from(None, 'invoke-field-release')
        self.assertEqual(['invokeField'], [c['workload'] for c in partial])
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'cases.json'
            common.write(path, partial)
            with self.assertRaises(ValueError):
                runner.cases_from(path)
            self.assertEqual(partial, runner.cases_from(path, 'invoke-field-release'))
            full = Path(tmp) / 'full.json'
            common.write(full, runner.cases_from(None))
            with self.assertRaises(ValueError):
                runner.cases_from(full, 'invoke-field-release')

    def test_summary_rejects_missing_or_different_scope(self):
        with tempfile.TemporaryDirectory() as tmp:
            for number, scope in enumerate((None, 'full', 'unknown')):
                path = Path(tmp) / (str(number) + '.json')
                report = {'schema': 'native-opt-p2-benchmark-run/1', 'status': 'measured-not-qualified',
                          'cases': runner.cases_from(None, 'invoke-field-release')}
                if scope is not None:
                    report['workloadScope'] = scope
                common.write(path, report)
                with self.assertRaisesRegex(ValueError, 'declared scope'):
                    summary.validate_run(path)

    def test_release_target_requires_numeric_gain_and_identity_on_every_seed(self):
        valid = dict(ratio=.7, ci95=[.6, .8], identityChecks=[{'comparable': True} for _ in range(5)])
        self.assertTrue(release_review.target_passes(valid))
        for bad in ({'ratio': .81}, {'ci95': [.6, 1]}, {'ratio': float('nan')},
                    {'ratio': True}, {'ci95': [.9, .8]}, {'identityChecks': []},
                    {'identityChecks': [{'comparable': False}] * 5}):
            self.assertFalse(release_review.target_passes({**valid, **bad}))

    def test_release_review_rejects_overlapping_sessions_even_if_summary_claims_independence(self):
        profile = dict(schema='facet-p2-partial-performance-profile/1', platform='windows-x64', backends=['vm'],
                       workloads=['invokeField'], target=release_review.TARGET, baseline=common.BASELINE,
                       forks=4, warmup=5, iterations=5, seconds=1, sessions=2, startupJvms=10,
                       seeds=list(range(20261012, 20261017)), predeclaredNs=1)
        observed = dict(schema='native-opt-p2-benchmark-summary/1', status='pending',
                        secondSession='independent-nonoverlapping-observations',
                        sessions=[dict(sessionId='a', startedNs=2, finishedNs=5),
                                  dict(sessionId='b', startedNs=4, finishedNs=8)])
        with self.assertRaisesRegex(ValueError, 'Overlapping'):
            release_review.evaluate(observed, profile, {}, {})
        profile['predeclaredNs'] = 3
        with self.assertRaisesRegex(ValueError, 'after measurement'):
            release_review.evaluate(observed, profile, {}, {})

    def test_paired_ratio_uses_forks_not_iterations(self):
        pairs = [(seed, fork, 100 + fork, .7 * (100 + fork)) for seed in range(5) for fork in range(3)]
        result = summary.paired_ratio(pairs, resamples=100)
        self.assertAlmostEqual(.7, result['ratio'])
        self.assertEqual(15, result['forkPairs'])
        self.assertLess(result['ci95'][1], 1)
        with self.assertRaises(ValueError): summary.paired_ratio(pairs[:3], resamples=100)
        with self.assertRaises(ValueError): summary.paired_ratio(pairs + pairs[:1], resamples=100)

    def test_native_coverage_reduction_blocks_attribution(self):
        a = {'runtimeAbi': {'major': 1}, 'typedCoverage': [], 'nativeCoverage': ['protected-method']}
        b = {**a, 'nativeCoverage': []}
        result = common.comparison(a, b, 'frame')
        self.assertFalse(result['comparable'])
        self.assertIn('nativeCoverage', result['differences'])

    def test_unrelated_route_change_blocks_arena_attribution(self):
        site = {k: 1 for k in ('method', 'inputClassSha256', 'siteId', 'originalPc', 'opcode', 'refTag', 'targetOwner', 'targetName', 'targetDesc')}
        site.update(kind='field', route='legacy', reason='legacy-mode')
        a = {'runtimeAbi': {}, 'typedCoverage': [site]}
        b = {'runtimeAbi': {}, 'typedCoverage': [{**site, 'route': 'typed', 'reason': 'supported'}]}
        self.assertFalse(common.comparison(a, b, 'frame')['comparable'])
        self.assertTrue(common.comparison(a, b, 'field')['comparable'])

    def test_missing_qualification_can_never_pass(self):
        row = collector.consume('qualification', None, 'a' * 64)
        self.assertEqual('not-evaluated', row['status'])
        self.assertFalse(row['eligibleForScopedReview'])

    def test_insufficient_qualification_fields_are_reported(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'qualification.json'
            common.write(path, {'schema': 'native-opt-p2-qualification/1', 'status': 'passed'})
            row = collector.consume('qualification', path, 'a' * 64)
            self.assertFalse(row['eligibleForScopedReview'])
            self.assertIn('missing field: runs', row['unresolved'])
            self.assertIn('missing field: denominators', row['unresolved'])

    def test_zero_or_incomplete_denominator_does_not_pass(self):
        self.assertTrue(collector.denominator_issues({'expected': 0, 'actual': 0}))
        self.assertTrue(collector.denominator_issues({'expectedCells': 15, 'actualCells': 14}))
        self.assertFalse(collector.denominator_issues({'expectedCells': 15, 'actualCells': 15}))
        self.assertTrue(collector.denominator_issues({'skipped': 100}))

    def test_expected_reject_outcome_is_never_counted_as_execution(self):
        counts = dict(fixtures=50, cells=150, executionMatch=111, expectedReject=14, notSelected=25, failedCells=0)
        report = dict(plannedMatrices=80, completedMatrices=80, passedDualJdkMatrices=80, matrixTotals=counts)
        self.assertFalse(collector.denominator_issues(report))
        self.assertEqual(111, counts['executionMatch'])
        with_missing_outcome = {**counts, 'executionMatch': 110}
        self.assertTrue(collector.denominator_issues({**report, 'matrixTotals': with_missing_outcome}))
        self.assertTrue(collector.denominator_issues({**report, 'matrixTotals': {**counts, 'expectedReject': True}}))
        # Unknown schemas still need a real expected/actual pair; no prefix bypass.
        self.assertTrue(collector.denominator_issues({'expectedReject': 14}))

    def test_existing_run_and_receipts_are_never_overwritten(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = common.new_run(Path(tmp) / 'run')
            with self.assertRaises(FileExistsError): common.new_run(root)
            common.write(root / 'results.json', {'status': 'failed'})
            with self.assertRaises(FileExistsError): common.write(root / 'results.json', {'status': 'passed'})
            self.assertEqual('failed', common.load(root / 'results.json')['status'])

    def test_tampered_file_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'raw.json'
            common.write(path, {'status': 'pending'})
            record = common.identity(path)
            path.write_text('{}')
            with self.assertRaises(ValueError): common.verified_file(record)

    def test_external_command_uses_argv_and_no_shell(self):
        with tempfile.TemporaryDirectory() as tmp:
            with patch.object(common.subprocess, 'run') as run:
                run.return_value.returncode = 0
                common.command(['C:/Program Files/Java/bin/java.exe', '-version'], Path(tmp), 'java')
                self.assertFalse(run.call_args.kwargs['shell'])
                self.assertEqual('C:/Program Files/Java/bin/java.exe', run.call_args.args[0][0])

    def test_rollback_is_never_executed_by_collector(self):
        self.assertEqual('e1ab195', collector.CHECKPOINT)
        with patch.object(common.subprocess, 'run', side_effect=AssertionError('unexpected process')):
            result = collector.consume('rollback', None, None)
        self.assertFalse(result['eligibleForScopedReview'])


if __name__ == '__main__':
    unittest.main()
