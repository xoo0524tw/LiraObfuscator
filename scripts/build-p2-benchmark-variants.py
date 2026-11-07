"""Build eight opt-in P2 variants and a frozen P1 control, never rebuilding either tool.

Inputs must already exist. --tool-jar and --baseline-tool-jar must be frozen under
.evidence/native-optimize. Output is a new run directory. No Gradle is invoked.
"""
import argparse
from tool_paths import backend_command
from pathlib import Path
import sys
import zipfile
from p2_benchmark_common import (BASELINE, EVIDENCE, IMPLEMENTATION, MODES, P1_SHA, P1_SOURCE,
    absolute, command, digest, freeze, identity, load, new_run, normalize_conversion, provenance,
    source_snapshot, write)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ('tool-jar', 'baseline-tool-jar', 'payload', 'harness', 'selection', 'policy', 'java', 'out'):
        parser.add_argument('--' + key, required=True, type=absolute)
    parser.add_argument('--profile', type=absolute)
    parser.add_argument('--native-selection', type=absolute)
    parser.add_argument('--cc', type=absolute)
    parser.add_argument('--backend', choices=('vm', 'vm-native'), default='vm')
    parser.add_argument('--seeds', type=int, nargs='+', default=[20261012, 20261013, 20261014, 20261015, 20261016])
    parser.add_argument('--no-fold', action='store_true')
    parser.add_argument('--no-shuffle', action='store_true')
    args = parser.parse_args()
    if len(set(args.seeds)) != len(args.seeds) or len(args.seeds) < 5 or any(not -(2**63) <= s < 2**63 for s in args.seeds):
        parser.error('At least five distinct signed-long seeds are required')
    for tool in (args.tool_jar, args.baseline_tool_jar):
        if not tool.is_relative_to(EVIDENCE.resolve()):
            parser.error('Tool must be an explicit frozen copy under ' + str(EVIDENCE))
        identity(tool)
    if digest(args.baseline_tool_jar) != P1_SHA:
        parser.error('Baseline is not the pinned function-verified P1 tool')
    if provenance(args.tool_jar).get('dirtyStatus') != '':
        parser.error('Candidate tool must be built from a clean source tree')
    if args.backend == 'vm-native' and (not args.native_selection or not args.cc):
        parser.error('vm-native requires --native-selection and --cc')
    for path in (args.payload, args.harness, args.selection, args.policy, args.java, args.profile, args.native_selection, args.cc):
        if path:
            identity(path)
    selection = [s.strip() for s in args.selection.read_text(encoding='utf-8-sig').splitlines() if s.strip() and not s.strip().startswith('#')]
    if not selection or len(set(selection)) != len(selection) or any(len(s.split('#')) != 3 for s in selection):
        parser.error('Selection must contain unique exact owner#method#descriptor identities')
    with zipfile.ZipFile(args.harness) as harness:
        expected = harness.read('META-INF/p2-benchmark-selection.txt').decode('utf-8-sig').splitlines()
        if set(selection) != set(expected) or any(n.startswith('benchpayload/') for n in harness.namelist()):
            parser.error('Harness selection mismatch or payload classes embedded in harness')
        for required in ('bench/P2Benchmark.class', 'bench/P2Probe.class', 'bench/P2State.class', 'META-INF/BenchmarkList'):
            if required not in harness.namelist(): parser.error('Missing compiled P2 harness component: ' + required)
    root = new_run(args.out)
    manifest = {'schema': 'native-opt-p2-benchmark-variants/1', 'implementationStatus': IMPLEMENTATION,
                'status': 'incomplete', 'baseSource': P1_SOURCE, 'seeds': args.seeds, 'backend': args.backend,
                'records': [], 'unresolved': [], 'selection': selection}
    try:
        inputs = root / 'inputs'; inputs.mkdir()
        frozen = {}
        for name, path in [('tool', args.tool_jar), ('p1Tool', args.baseline_tool_jar), ('payload', args.payload),
                           ('harness', args.harness), ('selection', args.selection), ('policy', args.policy),
                           ('profile', args.profile), ('nativeSelection', args.native_selection)]:
            if path:
                frozen[name] = freeze(path, inputs / (name + path.suffix))
        manifest['inputs'] = frozen
        manifest['toolSha256'] = frozen['tool']['sha256']
        manifest['source'] = source_snapshot(root / 'source')
        manifest['toolProvenance'] = provenance(Path(frozen['tool']['path']))
        manifest['p1ToolProvenance'] = provenance(Path(frozen['p1Tool']['path']))
        manifest['java'] = identity(args.java)
        manifest['compiler'] = identity(args.cc) if args.cc else None
        manifest['flags'] = {'fold': not args.no_fold, 'shuffle': not args.no_shuffle, 'target': 'windows-x64',
                             'compiler': manifest['compiler'], 'nativeSelection': frozen.get('nativeSelection')}
        for seed in args.seeds:
            for mode in ['plain', BASELINE, *MODES]:
                folder = root / ('seed-' + str(seed)) / mode; folder.mkdir(parents=True)
                artifact_path = folder / 'payload.jar'
                modes = MODES.get(mode, {'frameMode': 'fresh', 'invokeMode': 'legacy', 'fieldMode': 'legacy'})
                record = {'seed': seed, 'mode': mode, **modes, 'backend': args.backend, 'flags': manifest['flags'],
                          'inputSha256': frozen['payload']['sha256'], 'selectionSha256': frozen['selection']['sha256'],
                          'policySha256': frozen['policy']['sha256'], 'profileSha256': frozen.get('profile', {}).get('sha256')}
                if mode == 'plain':
                    record.update(frameMode='not-applicable', invokeMode='not-applicable', fieldMode='not-applicable')
                    record['artifact'] = freeze(absolute(frozen['payload']['path']), artifact_path)
                    record['status'] = 'untransformed-control'
                    manifest['records'].append(record)
                    continue
                tool = frozen['p1Tool' if mode == BASELINE else 'tool']
                record['toolSha256'] = tool['sha256']
                report_path = folder / 'conversion.json'
                launcher = ([args.java, '-jar', tool['path']] if mode == BASELINE
                            else backend_command(args.java, tool['path']))
                argv = launcher + ['--in', frozen['payload']['path'], '--out', artifact_path,
                        '--vm-select', frozen['selection']['path'], '--vm-seed', str(seed), '--policy', frozen['policy']['path'],
                        '--report', report_path, '--work', folder / 'work']
                if mode != BASELINE:
                    for flag, key in [('frame', 'frameMode'), ('invoke', 'invokeMode'), ('field', 'fieldMode')]:
                        argv += ['--vm-' + flag + '-mode', modes[key]]
                if args.profile:
                    argv += ['--profile', frozen['profile']['path']]
                if args.no_fold:
                    argv += ['--vm-no-fold']
                if args.no_shuffle:
                    argv += ['--vm-no-shuffle']
                if args.backend == 'vm-native':
                    argv += ['--vm-nativeize-runtime', '--select', frozen['nativeSelection']['path'], '--cc', args.cc, '--targets', 'windows-x64']
                record['command'] = command(argv, folder, 'convert', timeout=1800)
                record['artifact'] = identity(artifact_path)
                report = load(report_path)
                if report.get('inputSha256') != record['inputSha256'] or report.get('policySha256') != record['policySha256']:
                    raise ValueError('Conversion input/policy identity mismatch')
                record.update(normalize_conversion(report, record['artifact'], selection, modes, p1=mode == BASELINE))
                record['conversionReport'] = identity(report_path)
                record['nativeArtifacts'] = [identity(p) for p in sorted(folder.rglob('*')) if p.is_file() and p.suffix in ('.dll', '.so', '.dylib', '.bin')]
                record['status'] = 'converted-not-function-qualified'
                manifest['records'].append(record)
        for item in frozen.values():
            if digest(Path(item['path'])) != item['sha256'] or digest(Path(item['originalPath'])) != item['sha256']:
                raise ValueError('Input or frozen tool drifted during build')
        manifest['status'] = 'built-not-measured'
    except Exception as error:
        manifest['status'] = 'failed'
        manifest['unresolved'].append(str(error))
    write(root / 'variants.json', manifest)
    print(root / 'variants.json')
    return 0 if manifest['status'] == 'built-not-measured' else 1


if __name__ == '__main__':
    sys.exit(main())
