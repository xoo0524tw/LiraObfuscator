# Native／VM JMH 效能證據

測試開始時間：2026-10-15T16:12:24.1083047+08:00。基底 Git 提交：`4980ff793f52473b77232286f5037eee676bf047`。

本報告使用同一組工作負載，對比原版 Java、Native 共用 C 直譯器、Java VM、關閉立即值融合的 VM、VM 執行期部分 Native 化。partial vm-native 只 Native 化部分注入執行期與未使用的 marker，工作負載保持 VM stub。

JMH 1.37；每項 3 個獨立 JVM，5 輪暖機、5 輪測量，每輪 1s；單執行緒；模式 `avgt`；固定 256 MiB heap 與 Serial GC；Zig 0.15.2、C `-O1`。

完整環境、CPU、電源方案、JDK 版本、來源 SHA-256、工作負載 jar SHA-256 與建置差異見原始 environment.json。各變體在 Java 8／17 分別與 plain 比對 1,024 個結果。本組為獨立的立即值融合標靶。

## 測量結果

下表為 ns／operation 的平均值 ± JMH 99.9% 信賴區間半寬。一次 operation 是一次 ImmediateKernel.immediates 呼叫，含 64 輪立即值運算。JMH 消費回傳值，輸入由可變索引選取。

測量完成後，另以固定型別的原始位元重驗同一批測量 jar；字串以原始 UTF-16 code unit 記錄，避免未配對 surrogate 在 UTF-8 編碼時被取代而掩蓋差異。校驗器、來源雜湊與各組結果見 supplementary-verification.json；此步驟只更新校驗器，沒有重建或變更測量工作負載。

### Java 17

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 178.63 ± 5.85 | 6,417.73 ± 270.07 | 3,568.23 ± 272.13 | 4,944.41 ± 387.29 | 6,976.36 ± 275.23 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 35.93× | 19.98× | 27.68× | 39.06× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.0 | 256.0 | 256.0 | 256.0 |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +27.8% |

### Java 8

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 181.38 ± 5.73 | 6,383.54 ± 481.31 | 6,388.76 ± 421.67 | 12,579.72 ± 367.19 | 8,869.63 ± 641.30 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 35.19× | 35.22× | 69.36× | 48.90× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.2 | 不採用＊ | 不採用＊ | 不採用＊ |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +49.2% |

## 獨立 JVM 的波動

每個值為該 fork 各測量輪的平均耗時，單位 ns／operation。

| Java | 模式 | 工作負載 | fork 平均值 |
| --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 180.87, 180.23, 174.79 |
| 17 | native | 64 輪立即值融合標靶 | 6,300.83, 6,340.91, 6,611.46 |
| 17 | vm | 64 輪立即值融合標靶 | 3,522.17, 3,761.15, 3,421.37 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 4,752.94, 4,920.90, 5,159.39 |
| 17 | vm-native | 64 輪立即值融合標靶 | 6,954.68, 6,986.23, 6,988.18 |
| 8 | plain | 64 輪立即值融合標靶 | 183.78, 182.40, 177.95 |
| 8 | native | 64 輪立即值融合標靶 | 6,237.78, 6,589.78, 6,323.05 |
| 8 | vm | 64 輪立即值融合標靶 | 6,582.64, 6,157.01, 6,426.63 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 12,494.76, 12,596.73, 12,647.66 |
| 8 | vm-native | 64 輪立即值融合標靶 | 9,097.74, 8,325.52, 9,185.63 |

## 配置量交叉檢查

＊部分 Java 8 VM 的 JMH 配置量接近零，但 GC 次數非零，且同一執行緒的獨立 MXBean 計數讀值仍顯示配置。這些 JMH 數值已標為不採用，原始 JSON 保留；不據此宣稱零配置。

以下為額外新 JVM 的診斷測量，暖機 20,000 次後讀取當前執行緒計數，再執行 50,000 次。primitive 結果使用 volatile long，String 結果保留至 volatile Object；它不是第二組正式耗時基準，也不直接取代 JMH 的統計誤差。此測試確認計數器原先已啟用。

| Java | 模式 | 工作負載 | JMH B/op | 同執行緒 B/op | 判讀 |
| --- | --- | --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 0.001 | 0.001 | 未見此矛盾 |
| 17 | native | 64 輪立即值融合標靶 | 0.037 | 0.001 | 未見此矛盾 |
| 17 | vm | 64 輪立即值融合標靶 | 256.021 | 256.002 | 未見此矛盾 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 256.029 | 256.002 | 未見此矛盾 |
| 17 | vm-native | 64 輪立即值融合標靶 | 256.040 | 256.001 | 未見此矛盾 |
| 8 | plain | 64 輪立即值融合標靶 | 0.004 | 0.001 | 未見此矛盾 |
| 8 | native | 64 輪立即值融合標靶 | 0.151 | 0.001 | 未見此矛盾 |
| 8 | vm | 64 輪立即值融合標靶 | 0.154 | 248.003 | JMH 讀值矛盾 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 0.302 | 248.003 | JMH 讀值矛盾 |
| 8 | vm-native | 64 輪立即值融合標靶 | 0.213 | 248.001 | JMH 讀值矛盾 |

Profiler 實作可核對 [JMH GCProfiler 1.37](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/profile/GCProfiler.java)。本次只記錄觀察到的矛盾，尚未將原因定位至 JMH 或 JDK 的特定程式碼。

## 新 JVM 的首次呼叫

各模式啟動 10 個新 JVM，表中為中位數。first-call 包含 Kernel 初始化、VM pool／DLL 解密與載入等；process 包含 JVM 啟動、呼叫與退出。OS 檔案快取可能已暖，這不是整台機器冷啟動測試。

| Java | 模式 | 首次呼叫 ms | 完整程序 ms |
| --- | --- | --- | --- |
| 17 | plain | 1.064 | 121.749 |
| 17 | native | 145.114 | 240.071 |
| 17 | vm | 6.349 | 93.283 |
| 17 | vm-nofold | 6.150 | 92.995 |
| 17 | vm-native | 127.042 | 215.312 |
| 8 | plain | 0.813 | 94.929 |
| 8 | native | 392.365 | 488.039 |
| 8 | vm | 7.822 | 107.050 |
| 8 | vm-nofold | 8.354 | 111.019 |
| 8 | vm-native | 422.097 | 523.715 |

## 限制與驗收界線

- 這是合成工作負載，不是 Tenacity 的實際啟動、幀時間或完整授權流程；authorization 只代表該類計算與呼叫形狀。
- avgt 模式只提供平均耗時；不能把 fork／iteration 分布當成單次呼叫的 p95／p99 延遲。
- 基準為相同 JMH wrapper 與資料索引讀取，加上原 Java 方法的 JIT 最佳化；不以無法內聯的 Java 人工基線降低倍率。
- Lifter 的暫存器位移與 block shuffle 均受 vm-seed 控制。包含融合 A/B 的組別使用同一 seed 與相同選取，保存 jar 與 SHA-256；執行期 JIT 與測量波動仍會影響差異。
- JMH 預設信賴區間半寬由原始測量估計；三個 fork 仍是有限樣本，需查看 fork 波動與區間，不能以點估計宣稱穩定達標。
- Native 不代表方法直接編譯成機器碼；本版仍是 JNI stub 與共用 C opcode 直譯器。
- 不將舊文件的 607／404–491 ns 與本次不同條件的值直接比較成版本改善。

## 重跑方式

以下用新的結果目錄取代 `<results-directory>`，並記錄重跑當時的防毒／電源狀態；原始精確產物以 frozen artifacts 為準。

```powershell
./scripts/setup-env.ps1
./scripts/build-benchmarks.ps1 -SelectionFile 'benchmark/immediate-methods.txt' -Modes @('plain','native','vm','vm-nofold','vm-native')
./scripts/run-benchmarks.ps1 -SkipBuild -Profile Full -Runtimes @('17','8') -Modes @('plain','native','vm','vm-nofold','vm-native') -Include 'bench.ImmediateBenchmark.*' -MeasurementMode 'avgt' -VerificationMain 'bench.ImmediateVerify' -VerificationCases 1024 -StartupMain 'bench.ImmediateStartup' -Forks 3 -WarmupIterations 5 -MeasurementIterations 5 -IterationTime '1s' -StartupForks 10 -RequireAllVariants -AntivirusContext '記錄重跑時的實際設定' -ResultDirectory <results-directory>
./scripts/run-allocation-probes.ps1 -ResultDirectory <results-directory>
python ./scripts/summarize-benchmarks.py <results-directory>
```

參考：[OpenJDK JMH](https://github.com/openjdk/jmh)、[Zig 官方下載索引](https://ziglang.org/download/index.json)。
