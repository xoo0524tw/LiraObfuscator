"""Export a new P2 schema and all hash-bound transitive files, not the historic 88-point format."""
import argparse
import sys
from p2_benchmark_common import IMPLEMENTATION, absolute, freeze, identity, load, new_run, verified_file, write


def references(value):
    if isinstance(value, dict):
        if isinstance(value.get('path'), str) and isinstance(value.get('sha256'), str):
            yield value
        for child in value.values():
            yield from references(child)
    elif isinstance(value, list):
        for child in value:
            yield from references(child)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--summary', required=True, type=absolute)
    parser.add_argument('--out', required=True, type=absolute)
    args = parser.parse_args()
    summary = load(args.summary)
    if summary.get('schema') != 'native-opt-p2-benchmark-summary/1':
        parser.error('Not a P2 benchmark summary; historic exporters are intentionally unchanged')
    root = new_run(args.out); files = root / 'files'; files.mkdir()
    index = {'schema': 'native-opt-p2-benchmark-export/1', 'implementationStatus': IMPLEMENTATION,
             'sourceStatus': summary.get('status'), 'status': 'incomplete', 'files': [], 'unresolved': [],
             'pathResolution': 'Raw JSON is immutable. Resolve original absolute paths through files[].originalPath.'}
    try:
        pending = [identity(args.summary)]; seen = set()
        while pending:
            item = pending.pop()
            source = verified_file(item)
            key = (str(source), item['sha256'])
            if key in seen: continue
            seen.add(key)
            target = files / (str(len(index['files'])) + '-' + source.name)
            index['files'].append(freeze(source, target))
            if source.suffix == '.json':
                pending.extend(references(load(source)))
        index['status'] = 'exported-hash-checked-not-qualified'
    except Exception as error:
        index['status'] = 'failed'; index['unresolved'].append(str(error))
    write(root / 'index.json', index)
    print(root / 'index.json')
    return 1 if index['status'] == 'failed' else 0


if __name__ == '__main__':
    sys.exit(main())
