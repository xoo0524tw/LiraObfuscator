"""Render reviewed JMH JSON and cold-start observations; uses Python standard library."""
import argparse
import csv
import json
import math
import statistics
from pathlib import Path, PureWindowsPath

MODES = ['plain', 'native', 'vm', 'vm-nofold', 'vm-native']
WORKLOADS = ['tiny', 'loop', 'invoke', 'array', 'strings', 'authorization', 'exceptions', 'immediates']
LABELS = {'tiny': '小型算術', 'loop': '64 輪算術', 'invoke': '兩次 Java helper 呼叫',
          'array': '64 元素陣列', 'strings': '32 字元轉換', 'authorization': '32 字元授權風格',
          'exceptions': '除法，1/16 例外', 'immediates': '64 輪立即值融合標靶'}

def read_json(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def finite(value):
    return isinstance(value, (int, float)) and math.isfinite(value)

def table(headers, rows):
    return '\n'.join(['| ' + ' | '.join(headers) + ' |', '| ' + ' | '.join(['---'] * len(headers)) + ' |']
                     + ['| ' + ' | '.join(map(str, row)) + ' |' for row in rows])

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('results', type=Path)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    root = args.results.resolve()
    output = (args.output or root).resolve()
    output.mkdir(parents=True, exist_ok=True)
    env = read_json(root / 'environment.json')
    if env['profile'] != 'Full':
        raise ValueError('Only Full measurements may be published as performance evidence')
    runtimes = list(env['runtimes'])
    rows, lookup = [], {}
    for runtime in runtimes:
        baseline_verify = (root / f'java-{runtime}-plain-verify.txt').read_text(encoding='utf-8-sig').strip()
        for mode in env.get('availableModes', {}).get(runtime, env['modes']):
            verify = (root / f'java-{runtime}-{mode}-verify.txt').read_text(encoding='utf-8-sig').strip()
            verification_cases = env.get('verificationCases', 7168)
            if verify != baseline_verify or f'VERIFY cases={verification_cases} ' not in verify:
                raise ValueError(f'Unverified variant {runtime} {mode}')
            data = read_json(root / f'java-{runtime}-{mode}.json')
            for item in data:
                metric = item['primaryMetric']
                name = item['benchmark'].rsplit('.', 1)[-1]
                if item['forks'] != env['forks'] or item['measurementIterations'] != env['measurementIterations']:
                    raise ValueError('JMH measurement metadata mismatch')
                if not finite(metric['score']) or metric['score'] <= 0:
                    raise ValueError('Invalid score')
                if item['mode'] == 'sample':
                    raw = metric['rawDataHistogram']
                    fork_means = [sum(value * count for iteration in fork for value, count in iteration)
                                  / sum(count for iteration in fork for _, count in iteration) for fork in raw]
                else:
                    raw = metric['rawData']
                    fork_means = [statistics.mean(fork) for fork in raw]
                if any(len(fork) != env['measurementIterations'] for fork in raw):
                    raise ValueError('Missing measurement iteration')
                if item['warmupIterations'] != env['warmupIterations'] or item['threads'] != env['threads'] or item['mode'] != env['measurementMode']:
                    raise ValueError('Warmup/thread/mode metadata mismatch')
                if len(fork_means) != env['forks']:
                    raise ValueError('Missing independent fork')
                secondary = item.get('secondaryMetrics', {})
                allocation = secondary.get('gc.alloc.rate.norm', {}).get('score')
                row = dict(runtime=runtime, mode=mode, workload=name, ns_per_op=metric['score'],
                    jmh_99_9_error_ns=metric['scoreError'], allocation_bytes_per_op=allocation,
                    fork_means_ns=fork_means, ratio_to_plain=None,
                    p50_ns=metric.get('scorePercentiles', {}).get('50.0') if item['mode'] == 'sample' else None,
                    p95_ns=metric.get('scorePercentiles', {}).get('95.0') if item['mode'] == 'sample' else None,
                    p99_ns=metric.get('scorePercentiles', {}).get('99.0') if item['mode'] == 'sample' else None)
                rows.append(row); lookup[runtime, mode, name] = row
    for row in rows:
        baseline = lookup.get((row['runtime'], 'plain', row['workload']))
        if baseline:
            row['ratio_to_plain'] = row['ns_per_op'] / baseline['ns_per_op']
    probe_path = root / 'allocation-probes.json'
    probes = read_json(probe_path) if probe_path.exists() else []
    probe_lookup = {(p['runtime'],p['mode'],p['workload']):p for p in probes}
    for row in rows:
        probe = probe_lookup.get((row['runtime'],row['mode'],row['workload']))
        row['independent_allocation_bytes_per_op'] = probe['bytesPerOp'] if probe else None
        row['allocation_quality'] = 'jmh-reported'
        if probe and finite(row['allocation_bytes_per_op']) and probe['bytesPerOp'] >= 8 and row['allocation_bytes_per_op'] < probe['bytesPerOp'] * 0.25:
            row['allocation_quality'] = 'conflicts-with-thread-counter'
    supplementary_path = root / 'supplementary-verification.json'
    if supplementary_path.exists():
        supplementary = read_json(supplementary_path)
        for runtime in runtimes:
            reference = next(r['result'] for r in supplementary['results'] if r['runtime'] == runtime and r['mode'] == 'plain')
            for mode in env.get('availableModes', {}).get(runtime, env['modes']):
                record = next(r for r in supplementary['results'] if r['runtime'] == runtime and r['mode'] == mode)
                if record['exitCode'] != 0 or record['result'] != reference:
                    raise ValueError(f'Supplementary binary verification failed: {runtime} {mode}')
    (output / 'summary.json').write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding='utf-8')
    fields = ['runtime', 'mode', 'workload', 'ns_per_op', 'jmh_99_9_error_ns', 'ratio_to_plain',
              'allocation_bytes_per_op', 'independent_allocation_bytes_per_op', 'allocation_quality', 'fork_means_ns', 'p50_ns', 'p95_ns', 'p99_ns']
    with (output / 'summary.csv').open('w', newline='', encoding='utf-8-sig') as stream:
        writer = csv.DictWriter(stream, fields); writer.writeheader(); writer.writerows(rows)
    mode_labels = {'plain':'原版 Java', 'native':'Native 共用 C 直譯器', 'vm':'Java VM',
                   'vm-nofold':'關閉立即值融合的 VM', 'vm-native':'VM 執行期部分 Native 化'}
    report = ['# Native／VM JMH 效能證據', '',
        f'測試開始時間：{env["startedAt"]}。基底 Git 提交：`{env["gitCommit"]}`。', '',
        '本報告使用同一組工作負載，對比' + '、'.join(mode_labels.get(m,m) for m in env['modes']) + '。'
        + ('partial vm-native 只 Native 化部分注入執行期與未使用的 marker，工作負載保持 VM stub。' if 'vm-native' in env['modes'] else ''), '',
        f'JMH 1.37；每項 {env["forks"]} 個獨立 JVM，{env["warmupIterations"]} 輪暖機、'
        f'{env["measurementIterations"]} 輪測量，每輪 {env["iterationTime"]}；單執行緒；'
        f'模式 `{env["measurementMode"]}`；固定 256 MiB heap 與 Serial GC；Zig {env["zig"]}、C `-O1`。', '',
        '完整環境、CPU、電源方案、JDK 版本、來源 SHA-256、工作負載 jar SHA-256 與建置差異見原始 environment.json。'
        f'各變體在 Java 8／17 分別與 plain 比對 {env.get("verificationCases",7168):,} 個結果。'
        + ('授權案例各含 512 筆成立與不成立。' if env.get('verificationCases',7168)==7168 else
           '本組為獨立的立即值融合標靶。' if env.get('verificationCases')==1024 else
           '本組只測量 Native VM 可執行的算術、陣列與例外路徑；不代表 MethodHandle／字串路徑已支援。'), '',
        '## 測量結果', '',
        '下表為 ns／operation 的平均值 ± JMH 99.9% 信賴區間半寬。'
        + ('一次 operation 是一次 ImmediateKernel.immediates 呼叫，含 64 輪立即值運算。' if env.get('verificationCases')==1024 else
           '一次 operation 是一次 Kernel 呼叫；loop 含 64 輪，array 含 64 元素，strings／authorization 為 32 字元。')
        + 'JMH 消費回傳值，輸入由可變索引選取。', '']
    if supplementary_path.exists():
        report += ['測量完成後，另以固定型別的原始位元重驗同一批測量 jar；字串以原始 UTF-16 code unit 記錄，避免'
                   '未配對 surrogate 在 UTF-8 編碼時被取代而掩蓋差異。校驗器、來源雜湊與各組結果見 supplementary-verification.json；'
                   '此步驟只更新校驗器，沒有重建或變更測量工作負載。', '']
    for runtime in runtimes:
        modes = env.get('availableModes', {}).get(runtime, env['modes'])
        present = [w for w in WORKLOADS if (runtime, env['modes'][0], w) in lookup]
        report += [f'### Java {runtime}', '']
        values = []
        for workload in present:
            cells = [LABELS[workload]]
            for mode in modes:
                row = lookup.get((runtime, mode, workload))
                cells.append('缺失' if not row else f'{row["ns_per_op"]:,.2f} ± {row["jmh_99_9_error_ns"]:,.2f}')
            values.append(cells)
        report += [table(['工作負載'] + modes, values), '']
        ratios, allocations = [], []
        for workload in present:
            ratios.append([LABELS[workload]] + [f'{lookup[runtime,m,workload]["ratio_to_plain"]:.2f}×'
                if lookup[runtime,m,workload]['ratio_to_plain'] is not None else '—' for m in modes if m != 'plain'])
            allocations.append([LABELS[workload]] + ['不採用＊' if lookup[runtime,m,workload]['allocation_quality'] == 'conflicts-with-thread-counter'
                else f'{lookup[runtime,m,workload]["allocation_bytes_per_op"]:.1f}'
                if finite(lookup[runtime,m,workload]['allocation_bytes_per_op']) else '不可用' for m in modes])
        report += ['相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。', '',
            table(['工作負載'] + [m for m in modes if m != 'plain'], ratios), '',
            'JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。', '',
            table(['工作負載'] + modes, allocations), '']
        if 'vm' in env['modes'] and 'vm-nofold' in env['modes']:
            differences = [[LABELS[w], f'{(1 - lookup[runtime,"vm",w]["ns_per_op"] / lookup[runtime,"vm-nofold",w]["ns_per_op"]) * 100:+.1f}%'] for w in present]
            report += ['融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；'
                       '區間與 fork 波動需一併判讀，負值不直接判定為退化。', '', table(['工作負載','改善點估計'], differences), '']
    report += ['## 獨立 JVM 的波動', '',
        '每個值為該 fork 各測量輪的平均耗時，單位 ns／operation。', '',
        table(['Java','模式','工作負載','fork 平均值'], [[r['runtime'],r['mode'],LABELS[r['workload']], ', '.join(f'{v:,.2f}' for v in r['fork_means_ns'])] for r in rows]), '']
    if probes:
        report += ['## 配置量交叉檢查', '',
            '＊部分 Java 8 VM 的 JMH 配置量接近零，但 GC 次數非零，且同一執行緒的獨立 MXBean 計數讀值仍顯示配置。'
            '這些 JMH 數值已標為不採用，原始 JSON 保留；不據此宣稱零配置。', '',
            '以下為額外新 JVM 的診斷測量，暖機 20,000 次後讀取當前執行緒計數，再執行 50,000 次。'
            'primitive 結果使用 volatile long，String 結果保留至 volatile Object；它不是第二組正式耗時基準，'
            '也不直接取代 JMH 的統計誤差。此測試確認計數器原先已啟用。', '',
            table(['Java','模式','工作負載','JMH B/op','同執行緒 B/op','判讀'],
                [[r['runtime'],r['mode'],LABELS[r['workload']], f'{r["allocation_bytes_per_op"]:.3f}',
                  f'{r["independent_allocation_bytes_per_op"]:.3f}', 'JMH 讀值矛盾' if r['allocation_quality']=='conflicts-with-thread-counter' else '未見此矛盾']
                 for r in rows if r['independent_allocation_bytes_per_op'] is not None]), '',
            'Profiler 實作可核對 [JMH GCProfiler 1.37](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/profile/GCProfiler.java)。'
            '本次只記錄觀察到的矛盾，尚未將原因定位至 JMH 或 JDK 的特定程式碼。', '']
    with (root / 'startup.csv').open(encoding='utf-8-sig') as stream:
        starts = list(csv.DictReader(stream))
    cold_rows = []
    for runtime in runtimes:
        for mode in env.get('availableModes', {}).get(runtime, env['modes']):
            values = [r for r in starts if r['runtime'] == runtime and r['mode'] == mode]
            cold_rows.append([runtime,mode,f'{statistics.median(float(r["firstCallNs"]) for r in values) / 1e6:.3f}',
                f'{statistics.median(float(r["processMilliseconds"]) for r in values):.3f}'])
    failures_path = root / 'failures.json'
    failures = read_json(failures_path) if failures_path.exists() else []
    if not failures and any(len(env.get('availableModes', {}).get(rt,env['modes'])) < len(env['modes']) for rt in runtimes):
        raise ValueError('Missing diagnostics for an unavailable variant')
    if failures:
        report += ['## 未納入測量的模式', '',
            '以下模式未通過執行前檢查，未產生或納入效能數字；原始錯誤保存於 failures.json 與 verify.txt。', '',
            table(['Java','模式','階段','退出碼'], [[f['runtime'],f['mode'],f['stage'],f['exitCode']] for f in failures]), '']
    report += ['## 新 JVM 的首次呼叫', '',
        f'各模式啟動 {env.get("startupForks", 5)} 個新 JVM，表中為中位數。first-call 包含 Kernel 初始化、VM pool／DLL 解密與載入等；'
        'process 包含 JVM 啟動、呼叫與退出。OS 檔案快取可能已暖，這不是整台機器冷啟動測試。', '',
        table(['Java','模式','首次呼叫 ms','完整程序 ms'], cold_rows), '',
        '## 限制與驗收界線', '',
        '- 這是合成工作負載，不是 Tenacity 的實際啟動、幀時間或完整授權流程；authorization 只代表該類計算與呼叫形狀。',
        '- avgt 模式只提供平均耗時；不能把 fork／iteration 分布當成單次呼叫的 p95／p99 延遲。',
        '- 基準為相同 JMH wrapper 與資料索引讀取，加上原 Java 方法的 JIT 最佳化；不以無法內聯的 Java 人工基線降低倍率。',
        '- Lifter 的暫存器位移與 block shuffle 均受 vm-seed 控制。包含融合 A/B 的組別使用同一 seed 與相同選取，'
        '保存 jar 與 SHA-256；執行期 JIT 與測量波動仍會影響差異。',
        '- JMH 預設信賴區間半寬由原始測量估計；三個 fork 仍是有限樣本，需查看 fork 波動與区間，不能以點估計宣稱穩定達標。',
        '- Native 不代表方法直接編譯成機器碼；本版仍是 JNI stub 與共用 C opcode 直譯器。',
        '- 不將舊文件的 607／404–491 ns 與本次不同條件的值直接比較成版本改善。', '',
        '## 重跑方式', '',
        '以下用新的結果目錄取代 `<results-directory>`，並記錄重跑當時的防毒／電源狀態；原始精確產物以 frozen artifacts 為準。', '',
        '```powershell', './scripts/setup-env.ps1']
    def quote(value): return "'" + str(value).replace("'", "''") + "'"
    mode_arg = '@(' + ','.join(quote(m) for m in env['modes']) + ')'
    runtime_arg = '@(' + ','.join(quote(r) for r in runtimes) + ')'
    selection = PureWindowsPath(env['artifacts'][0]['selectionFile']).name
    report += ['./scripts/build-benchmarks.ps1 -SelectionFile ' + quote('benchmark/'+selection) + ' -Modes ' + mode_arg,
        './scripts/run-benchmarks.ps1 -SkipBuild -Profile Full -Runtimes ' + runtime_arg + ' -Modes ' + mode_arg
        + ' -Include ' + quote(env['include']) + ' -MeasurementMode ' + quote(env['measurementMode'])
        + ' -VerificationMain ' + quote(env['verificationMain']) + ' -VerificationCases ' + str(env['verificationCases'])
        + ' -StartupMain ' + quote(env['startupMain']) + ' -Forks ' + str(env['forks'])
        + ' -WarmupIterations ' + str(env['warmupIterations']) + ' -MeasurementIterations ' + str(env['measurementIterations'])
        + ' -IterationTime ' + quote(env['iterationTime']) + ' -StartupForks ' + str(env.get('startupForks',5))
        + ' -RequireAllVariants -AntivirusContext ' + quote('記錄重跑時的實際設定') + ' -ResultDirectory <results-directory>',
        './scripts/run-allocation-probes.ps1 -ResultDirectory <results-directory>',
        'python ./scripts/summarize-benchmarks.py <results-directory>', '```', '',
        '參考：[OpenJDK JMH](https://github.com/openjdk/jmh)、[Zig 官方下載索引](https://ziglang.org/download/index.json)。']
    text = '\n'.join(report).replace('输入', '輸入').replace('区間', '區間')
    (output / 'report.md').write_text(text + '\n', encoding='utf-8')
    print(f'Validated {len(rows)} benchmark results; report: {output / "report.md"}')

if __name__ == '__main__':
    main()
