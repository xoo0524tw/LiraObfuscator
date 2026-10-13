"""Publish the reviewed suites and raw evidence without checking binary jars into Git."""
import argparse
import csv
import hashlib
import json
import shutil
from pathlib import Path

def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))

def table(headers, rows):
    return '\n'.join(['| ' + ' | '.join(headers) + ' |', '| ' + ' | '.join(['---'] * len(headers)) + ' |']
                     + ['| ' + ' | '.join(map(str, row)) + ' |' for row in rows])

def main():
    parser=argparse.ArgumentParser()
    for label in ['general','immediates','runtime','repeat','diagnostics','output']:
        parser.add_argument('--'+label, type=Path, required=True)
    args=parser.parse_args()
    output=args.output.resolve(); output.mkdir(parents=True,exist_ok=True)
    suites={label:getattr(args,label).resolve() for label in ['general','immediates','runtime','repeat','diagnostics']}
    manifest=[]; combined=[]
    for label,source in suites.items():
        destination=output/label; destination.mkdir(exist_ok=True)
        for file in source.iterdir():
            if file.is_file() and file.suffix in {'.json','.csv','.log','.txt','.md'}:
                shutil.copy2(file,destination/file.name)
                manifest.append({'file':str((destination/file.name).relative_to(output)),
                    'sha256':hashlib.sha256(file.read_bytes()).hexdigest()})
        (destination/'artifact-location.txt').write_text(str(source/'artifacts')+'\n',encoding='utf-8')
        if label in {'general','immediates','runtime'}:
            for row in read(source/'summary.json'):
                combined.append({'suite':label,**row})
    if len(combined)!=88:
        raise ValueError(f'Expected 88 reviewed comparisons, got {len(combined)}')
    (output/'summary.json').write_text(json.dumps(combined,ensure_ascii=False,indent=2),encoding='utf-8')
    with (output/'summary.csv').open('w',newline='',encoding='utf-8-sig') as stream:
        writer=csv.DictWriter(stream,list(combined[0])); writer.writeheader(); writer.writerows(combined)
    (output/'evidence-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf-8')
    general={(r['runtime'],r['mode'],r['workload']):r for r in read(args.general/'summary.json')}
    immediate={(r['runtime'],r['mode']):r for r in read(args.immediates/'summary.json')}
    runtime={(r['runtime'],r['mode'],r['workload']):r for r in read(args.runtime/'summary.json')}
    names={'tiny':'小型算術','loop':'64 輪算術','invoke':'兩次 Java helper 呼叫','array':'64 元素陣列',
           'strings':'32 字元轉換','authorization':'32 字元授權風格','exceptions':'除法，1/16 例外'}
    workloads=['tiny','loop','invoke','array','strings','authorization','exceptions']
    lines=['# Native／VM 效能驗證報告（2026-10-13）','',
        '環境與基準測試已補齊。測量結果顯示，現有 Native 共用直譯器與 VM 仍有明顯執行期成本，'
        '整體尚未達到原規劃的「VM 不超過原版 20 倍」門檻。立即值融合在專用整數標靶有改善，效果須依工作負載判讀。','',
        'VM 執行期 Native 化的算術子集可執行，但 Java 17 四個案例比純 Java VM 慢約 65～112 倍；'
        '方法呼叫、字串及授權風格案例會在 JNI 的 MethodHandle.invoke 路徑拋出例外。這個開關目前是保護選項，沒有加速證據。','',
        '## 環境與測量範圍','',
        '- Windows 11、AMD Ryzen 7 7735HS（8 核心／16 執行緒）。','- Temurin JDK 17.0.20.1 與 Java 8u504；Gradle 8.14.5；Zig 0.15.2；JMH 1.37；C 編譯使用 -O1。',
        '- 測量工具與環境入口保存於 scripts；Zig 官方下載經 SHA-256 驗證。編譯器、Gradle cache 與暫存檔放在專案 .tools。',
        '- 一般矩陣包含七種工作負載、四種可完整校驗的模式與兩個 JDK，共 56 組；融合專項八組；Native VM 受支援子集 24 組。合计 88 組正式比較、264 個獨立 JVM fork、1,320 輪測量。',
        '- 各組三個 fork、五輪測量；一般／受支援子集為三輪暖機、每輪 500 ms，融合專項為五輪暖機、每輪 1 s。固定 256 MiB heap、Serial GC、單執行緒。',
        '- JMH 消費回傳值；輸入由固定種子建立，測量時以變動索引選取。工具記錄完整原始數字、99.9% 信賴區間、GC、配置量與新 JVM 首次呼叫。','',
        '## 一般工作負載','',
        '以下為 Java 17 第一輪結果，單位 ns／operation；一次 operation 的內容見列名。這組完成於使用者通知防毒排除之前，'
        '不將其首次載入時間與排除後的結果混為同一個環境。完整信賴區間、Java 8 與各 fork 見[一般矩陣報告](general/report.md)。','']
    cells=[]
    for workload in workloads:
        values=[general['17',mode,workload] for mode in ['plain','native','vm']]
        cells.append([names[workload]]+[f'{r["ns_per_op"]:,.2f}' for r in values]+
            [f'{values[1]["ratio_to_plain"]:.1f}×',f'{values[2]["ratio_to_plain"]:.1f}×'])
    lines += [table(['工作負載','plain','Native','VM','Native／plain','VM／plain'],cells),'',
        '原 Java 的 helper 呼叫可被 JIT 內聯；表中保留這個最佳化效果，作為實際使用原 Java 的基線。'
        'Native 尚未實作逐方法直接生成 C 的熱點後端，目前每個 stub 仍呼叫共用 fnj_exec。','',
        '## 立即值融合的效益與穩定性','',
        '專項使用 64 輪整數運算與確實含成立／不成立的分支，相同 seed、相同選取，比較融合開關。'
        '早期只含不成立分支的先期標靶不列入本報告的結論。完整數字見[專項報告](immediates/report.md)。','']
    cells=[]
    for version in ['17','8']:
        enabled=immediate[version,'vm']; disabled=immediate[version,'vm-nofold']
        improvement=(1-enabled['ns_per_op']/disabled['ns_per_op'])*100
        cells.append([version,f'{enabled["ns_per_op"]:,.2f} ± {enabled["jmh_99_9_error_ns"]:,.2f}',
            f'{disabled["ns_per_op"]:,.2f} ± {disabled["jmh_99_9_error_ns"]:,.2f}',f'{improvement:.1f}%',f'{enabled["ratio_to_plain"]:.2f}×'])
    lines += [table(['Java','融合 ns/op','關閉融合 ns/op','耗時減少點估計','融合／plain'],cells),'',
        'Java 17 的專項點估計接近 20 倍，但不表示所有工作負載通過門檻；Java 8 的專項也仍超過 20 倍。',
        '一般長整數迴圈的第一輪與延長暖機重測方向不同，重測的區間亦重疊；重測附近防毒設定有變更。'
        '因此不能把差異全部歸因於融合或暖機。兩輪結果都保留，不以其中較快的一輪替換另一輪。','']
    repetitions=[]
    for mode in ['vm','vm-nofold']:
        repeat=read(args.repeat/f'{mode}.json')[0]['primaryMetric']
        original=general['17',mode,'loop']
        repetitions.append([mode,f'{original["ns_per_op"]:,.2f} ± {original["jmh_99_9_error_ns"]:,.2f}',f'{repeat["score"]:,.2f} ± {repeat["scoreError"]:,.2f}'])
    lines += [table(['模式','第一輪 ns/op','延長暖機重測 ns/op'],repetitions),'',
        '重測使用同一批保存 jar，反轉兩種模式的順序、五輪 1 s 暖機與五輪 1 s 測量；[原始重測資料](repeat/environment.json)保存條件。','',
        '## Native VM 的受支援子集','',
        '使用者通知已將專案加入 Kaspersky 排除清單後，DLL 可以載入。受支援子集在兩個 JDK 都通過 4,096 組二進位結果校驗，'
        '並於同一 run 比較 plain、VM 與 Native VM。下表為 Java 17，單位 ns／operation；[完整子集報告](runtime/report.md)另含 Java 8。','']
    cells=[]
    for workload in ['tiny','loop','array','exceptions']:
        vm=runtime['17','vm',workload]; native=runtime['17','vm-native',workload]
        cells.append([names[workload],f'{vm["ns_per_op"]:,.2f}',f'{native["ns_per_op"]:,.2f}',f'{native["ns_per_op"]/vm["ns_per_op"]:.1f}×'])
    lines += [table(['工作負載','VM','Native VM','Native VM／VM'],cells),'',
        '將 Java VM 執行期再次交給共用 C JVM 直譯器，增加解譯與 JNI 成本。上述結果支持保護用途的定位，不能當成效能改善。',
        '兩個 JDK 的 invoke、strings、authorization 都單獨重現 UnsupportedOperationException：MethodHandle.invoke cannot be invoked reflectively。'
        '直接執行紀錄見[Java 17 限制](diagnostics/temurin-17.0.20.1-unsupported-cases.txt)與[Java 8 限制](diagnostics/temurin-1.8.0_504-unsupported-cases.txt)。'
        '這些案例没有產生效能數字，也沒有被純 Java fallback 掩蓋。','',
        '## 配置量與環境差異','',
        '獨立讀取執行緒配置量後，Java 8／17 的 VM 小型算術均約 224 B／次，授權風格約 1,760 B／次。'
        'Frame、long[]、Object[] 與呼叫邊界仍是可改善的配置來源；回傳路徑免裝箱不等於整個 VM 呼叫免配置。',
        'Java 8 的部分 JMH GC profiler 配置量接近零，卻同時出現 GC，並與同執行緒 MXBean 讀值矛盾。'
        '相關數字在子報告與 CSV 標為不採用，原始資料保留；本次沒有將原因定位至特定 JMH／JDK 程式碼。',
        '一般矩陣的 Native 首次呼叫中位數約為 Java 17 的 133 ms 與 Java 8 的 360 ms，包含 DLL 解密、載入與可能的防毒掃描。'
        '防毒排除前後的數值不能當成純演算法改善率；各組 startup.csv 分別保存。','',
        '## 已完成的程式與驗證','',
        '- 加入環境設定、JMH Gradle 子專案、payload／harness 分離、精確選取、語意校驗、原始資料保存、匯總與匯出腳本。',
        '- 修正 Native VM 自動選取誤將 Pool 介面送入轉換器；明確指定介面的診斷仍保留。',
        '- 讓 Lifter 的暫存器位移與基本塊重排受 vm-seed 控制，改善 A/B 的可重現性；加入介面與 seed 回歸檢查。',
        '- 完整專案 jar、Native check 與 benchmark 建置通過；PowerShell 腳本解析與 Python 匯總驗證通過。',
        '- 七項一般方法每個變體驗證 7,168 組結果；融合專項驗證 1,024 組；Native VM 子集驗證 4,096 組。字串逐 UTF-16 code unit 驗證，不使用會替換 surrogate 的編碼比較。','',
        '## 後續工作的依據','',
        '優先量測與處理 Frame／陣列重用、MethodHandle 呼叫邊界特化，以及 Native 的 JNI 往返。'
        '若要接近原 Java 的熱點效能，需要評估直接生成 C 或直接執行自訂 ISA 的後端，避免雙層解譯。'
        'Native VM 的 MethodHandle 語意仍需另外修復與驗收。',
        '本次為單機、單執行緒合成微基準，不替代 Tenacity 的啟動、幀時間、併發與真實授權流程。'
        'AverageTime 沒有測量單次呼叫 p95／p99；CSV 的該欄留空。','',
        '## 資料與重跑','',
        '- [全部 88 組 CSV](summary.csv)、[全部 88 組 JSON](summary.json)、[原始證據 SHA-256 清單](evidence-manifest.json)。',
        '- 各子目錄保留 JMH 原始 JSON／log、環境、版本、正確性與配置量檢查、首次呼叫數字。保存 jar 位於各子目錄 artifact-location.txt 指出的本機 build 路徑。',
        '- 原始碼與[重跑說明](../../README.md)可用於後續比較；請保留每次 run 的環境條件與 jar 雜湊。']
    text='\n'.join(lines).replace('合计','合計').replace('开关','開關').replace('没有','沒有')
    (output/'report.md').write_text(text+'\n',encoding='utf-8')
    print(f'Published {len(combined)} comparisons and {len(manifest)} raw evidence files to {output}')

if __name__=='__main__':
    main()
