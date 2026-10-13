# Native／VM JMH 效能證據

測試開始時間：2026-10-13T00:23:09.0707429+08:00。基底 Git 提交：`d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。

本報告使用本機重新生成的同一組工作負載，對比原版 Java、Native 共用 C 直譯器、VM、關閉立即值融合的 VM，以及 VM 執行期 Native 化。最後一種只 Native 化注入的執行期與未使用的 marker，工作負載本身保持 VM stub。

JMH 1.37；每項 3 個獨立 JVM，5 輪暖機、5 輪測量，每輪 1s；單執行緒；模式 `avgt`；固定 256 MiB heap 與 Serial GC；Zig 0.15.2、C `-O1`。

完整環境、CPU、電源方案、JDK 版本、來源 SHA-256、工作負載 jar SHA-256 與建置差異見原始 environment.json。各變體在 Java 8／17 分別與 plain 比對 1,024 個結果。本組為獨立的立即值融合標靶。

## 測量結果

下表為 ns／operation 的平均值 ± JMH 99.9% 信賴區間半寬。一次 operation 是一次 Kernel 呼叫；loop 含 64 輪，array 含 64 元素，strings／authorization 為 32 字元。JMH 消費回傳值，輸入由可變索引選取。

測量完成後，另以固定型別的原始位元重驗同一批測量 jar；字串以原始 UTF-16 code unit 記錄，避免未配對 surrogate 在 UTF-8 編碼時被取代而掩蓋差異。校驗器、來源雜湊與各組結果見 supplementary-verification.json；此步驟只更新校驗器，沒有重建或變更測量工作負載。

### Java 17

| 工作負載 | plain | native | vm | vm-nofold |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 194.46 ± 3.42 | 5,217.04 ± 308.21 | 3,824.56 ± 150.39 | 4,630.22 ± 237.73 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold |
| --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 26.83× | 19.67× | 23.81× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.0 | 208.0 | 208.0 |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +17.4% |

### Java 8

| 工作負載 | plain | native | vm | vm-nofold |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 187.31 ± 2.48 | 5,029.27 ± 287.06 | 5,932.43 ± 395.46 | 14,156.74 ± 1,129.84 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold |
| --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 26.85× | 31.67× | 75.58× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.1 | 不採用＊ | 不採用＊ |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +58.1% |

## 獨立 JVM 的波動

每個值為該 fork 各測量輪的平均耗時，單位 ns／operation。

| Java | 模式 | 工作負載 | fork 平均值 |
| --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 191.76, 193.54, 198.07 |
| 17 | native | 64 輪立即值融合標靶 | 5,422.49, 5,374.53, 4,854.09 |
| 17 | vm | 64 輪立即值融合標靶 | 3,907.81, 3,804.85, 3,761.03 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 4,706.50, 4,622.81, 4,561.37 |
| 8 | plain | 64 輪立即值融合標靶 | 188.44, 187.13, 186.35 |
| 8 | native | 64 輪立即值融合標靶 | 4,925.20, 4,840.70, 5,321.91 |
| 8 | vm | 64 輪立即值融合標靶 | 6,030.07, 5,946.96, 5,820.25 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 14,803.04, 14,851.64, 12,815.55 |

## 配置量交叉檢查

＊部分 Java 8 VM 的 JMH 配置量接近零，但 GC 次數非零，且同一執行緒的獨立 MXBean 計數讀值仍顯示配置。這些 JMH 數值已標為不採用，原始 JSON 保留；不據此宣稱零配置。

以下為額外新 JVM 的診斷測量，暖機 20,000 次後讀取當前執行緒計數，再執行 50,000 次。primitive 結果使用 volatile long，String 結果保留至 volatile Object；它不是第二組正式耗時基準，也不直接取代 JMH 的統計誤差。此測試確認計數器原先已啟用。

| Java | 模式 | 工作負載 | JMH B/op | 同執行緒 B/op | 判讀 |
| --- | --- | --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 0.001 | 0.001 | 未見此矛盾 |
| 17 | native | 64 輪立即值融合標靶 | 0.030 | 0.001 | 未見此矛盾 |
| 17 | vm | 64 輪立即值融合標靶 | 208.022 | 208.002 | 未見此矛盾 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 208.027 | 208.002 | 未見此矛盾 |
| 8 | plain | 64 輪立即值融合標靶 | 0.004 | 0.001 | 未見此矛盾 |
| 8 | native | 64 輪立即值融合標靶 | 0.119 | 0.001 | 未見此矛盾 |
| 8 | vm | 64 輪立即值融合標靶 | 0.144 | 208.003 | JMH 讀值矛盾 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 0.337 | 208.003 | JMH 讀值矛盾 |

Profiler 實作可核對 [JMH GCProfiler 1.37](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/profile/GCProfiler.java)。本次只記錄觀察到的矛盾，尚未將原因定位至 JMH 或 JDK 的特定程式碼。

## 新 JVM 的首次呼叫

各模式啟動五個新 JVM，表中為中位數。first-call 包含 Kernel 初始化、VM pool／DLL 解密與載入等；process 包含 JVM 啟動、呼叫與退出。OS 檔案快取可能已暖，這不是整台機器冷啟動測試。

| Java | 模式 | 首次呼叫 ms | 完整程序 ms |
| --- | --- | --- | --- |
| 17 | plain | 0.793 | 91.160 |
| 17 | native | 103.533 | 185.692 |
| 17 | vm | 3.321 | 92.547 |
| 17 | vm-nofold | 3.693 | 92.790 |
| 8 | plain | 0.817 | 92.441 |
| 8 | native | 338.664 | 429.030 |
| 8 | vm | 3.705 | 92.574 |
| 8 | vm-nofold | 3.906 | 93.174 |

## 限制與驗收界線

- 這是合成工作負載，不是 Tenacity 的實際啟動、幀時間或完整授權流程；authorization 只代表該類計算與呼叫形狀。
- avgt 模式只提供平均耗時；不能把 fork／iteration 分布當成單次呼叫的 p95／p99 延遲。
- 基準為相同 JMH wrapper 與資料索引讀取，加上原 Java 方法的 JIT 最佳化；不以無法內聯的 Java 人工基線降低倍率。
- 本次修正 Lifter 的隨機來源，使暫存器位移與 block shuffle 都受 vm-seed 控制。融合 A/B 使用同一 seed 與相同選取，保存 jar 與 SHA-256；執行期 JIT 與測量波動仍會影響差異。
- JMH 預設信賴區間半寬由原始測量估計；三個 fork 仍是有限樣本，需查看 fork 波動與區間，不能以點估計宣稱穩定達標。
- Native 不代表方法直接編譯成機器碼；本版仍是 JNI stub 與共用 C opcode 直譯器。
- 不將舊文件的 607／404–491 ns 與本次不同條件的值直接比較成版本改善。

## 重跑方式

```powershell
./scripts/setup-env.ps1
./scripts/run-benchmarks.ps1 -Profile Full
python ./scripts/summarize-benchmarks.py <results-directory>
```

參考：[OpenJDK JMH](https://github.com/openjdk/jmh)、[Zig 官方下載索引](https://ziglang.org/download/index.json)。
