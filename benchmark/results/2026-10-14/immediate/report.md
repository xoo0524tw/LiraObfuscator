# Native／VM JMH 效能證據

測試開始時間：2026-10-14T18:10:46.2990539+08:00。基底 Git 提交：`d2f4ea165f2d4cc3012e93cde5eec4af43b5f8c8`。

本輪實際量測 plain、legacy Native、Java VM（融合開／關）、partial vm-native。partial vm-native 保留 VM.run、fieldGet／fieldPut 等 Java body，不能稱為完整 runtime 隱藏或 P7 原生 ISA。

JMH 1.37；每項 3 個獨立 JVM，5 輪暖機、5 輪測量，每輪 500ms；單執行緒；模式 `avgt`；固定 256 MiB heap 與 Serial GC；Zig 0.15.2、C `-O1`。

測量工具 SHA-256 為 `fc36978f9ec70ea1d48288d37260a6bf393f9d983d6c3302ad6971e134066c5b`，由乾淨 `51ac0eb` 建置；原始工具與工作負載 JAR 均凍結。

完整環境、CPU、電源方案、JDK 版本、來源 SHA-256、工作負載 jar SHA-256 與建置差異見原始 environment.json。各變體在 Java 8／17 分別與 plain 比對 1,024 個結果。本組為獨立的立即值融合標靶。

## 測量結果

下表為 ns／operation 的平均值 ± JMH 99.9% 信賴區間半寬。一次 operation 是一次 Kernel 呼叫；loop 含 64 輪，array 含 64 元素，strings／authorization 為 32 字元。JMH 消費回傳值，輸入由可變索引選取。

測量完成後，另以固定型別的原始位元重驗同一批測量 jar；字串以原始 UTF-16 code unit 記錄，避免未配對 surrogate 在 UTF-8 編碼時被取代而掩蓋差異。校驗器、來源雜湊與各組結果見 supplementary-verification.json；此步驟只更新校驗器，沒有重建或變更測量工作負載。

### Java 17

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 176.59 ± 13.41 | 6,307.05 ± 369.06 | 4,656.48 ± 865.53 | 5,848.76 ± 763.19 | 5,043.50 ± 651.86 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 35.72× | 26.37× | 33.12× | 28.56× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.1 | 208.1 | 208.1 | 208.1 |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +20.4% |

### Java 8

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 183.01 ± 14.50 | 6,684.74 ± 412.08 | 6,465.66 ± 546.49 | 11,610.95 ± 941.74 | 7,283.81 ± 607.19 |

相對 plain 的耗時倍率（點估計，沒有單獨估計倍率的信賴區間）。

| 工作負載 | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 36.53× | 35.33× | 63.45× | 39.80× |

JMH GC profiler 的配置量，單位 B／operation。這是 Java heap 配置量，不含 C 堆疊／原生配置。

| 工作負載 | plain | native | vm | vm-nofold | vm-native |
| --- | --- | --- | --- | --- | --- |
| 64 輪立即值融合標靶 | 0.0 | 0.3 | 不採用＊ | 不採用＊ | 不採用＊ |

融合的耗時減少點估計為（1 − vm 耗時／nofold 耗時）。正值表示開啟融合較快；區間與 fork 波動需一併判讀，負值不直接判定為退化。

| 工作負載 | 改善點估計 |
| --- | --- |
| 64 輪立即值融合標靶 | +44.3% |

## 獨立 JVM 的波動

每個值為該 fork 各測量輪的平均耗時，單位 ns／operation。

| Java | 模式 | 工作負載 | fork 平均值 |
| --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 184.69, 175.25, 169.83 |
| 17 | native | 64 輪立即值融合標靶 | 6,275.53, 6,203.19, 6,442.43 |
| 17 | vm | 64 輪立即值融合標靶 | 4,339.58, 5,207.05, 4,422.80 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 5,709.89, 6,120.25, 5,716.14 |
| 17 | vm-native | 64 輪立即值融合標靶 | 4,696.42, 4,783.87, 5,650.20 |
| 8 | plain | 64 輪立即值融合標靶 | 186.64, 178.36, 184.02 |
| 8 | native | 64 輪立即值融合標靶 | 7,095.03, 6,352.12, 6,607.08 |
| 8 | vm | 64 輪立即值融合標靶 | 6,548.94, 6,309.44, 6,538.60 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 11,510.83, 11,625.03, 11,697.01 |
| 8 | vm-native | 64 輪立即值融合標靶 | 7,619.58, 7,330.13, 6,901.73 |

## 配置量交叉檢查

＊部分 Java 8 VM 的 JMH 配置量接近零，但 GC 次數非零，且同一執行緒的獨立 MXBean 計數讀值仍顯示配置。這些 JMH 數值已標為不採用，原始 JSON 保留；不據此宣稱零配置。

以下為額外新 JVM 的診斷測量，暖機 20,000 次後讀取當前執行緒計數，再執行 50,000 次。primitive 結果使用 volatile long，String 結果保留至 volatile Object；它不是第二組正式耗時基準，也不直接取代 JMH 的統計誤差。此測試確認計數器原先已啟用。

| Java | 模式 | 工作負載 | JMH B/op | 同執行緒 B/op | 判讀 |
| --- | --- | --- | --- | --- | --- |
| 17 | plain | 64 輪立即值融合標靶 | 0.002 | 0.001 | 未見此矛盾 |
| 17 | native | 64 輪立即值融合標靶 | 0.072 | 0.001 | 未見此矛盾 |
| 17 | vm | 64 輪立即值融合標靶 | 208.053 | 208.002 | 未見此矛盾 |
| 17 | vm-nofold | 64 輪立即值融合標靶 | 208.067 | 208.002 | 未見此矛盾 |
| 17 | vm-native | 64 輪立即值融合標靶 | 208.058 | 208.001 | 未見此矛盾 |
| 8 | plain | 64 輪立即值融合標靶 | 0.009 | 0.001 | 未見此矛盾 |
| 8 | native | 64 輪立即值融合標靶 | 0.312 | 0.001 | 未見此矛盾 |
| 8 | vm | 64 輪立即值融合標靶 | 0.303 | 208.003 | JMH 讀值矛盾 |
| 8 | vm-nofold | 64 輪立即值融合標靶 | 0.541 | 208.003 | JMH 讀值矛盾 |
| 8 | vm-native | 64 輪立即值融合標靶 | 0.342 | 208.001 | JMH 讀值矛盾 |

Profiler 實作可核對 [JMH GCProfiler 1.37](https://github.com/openjdk/jmh/blob/1.37/jmh-core/src/main/java/org/openjdk/jmh/profile/GCProfiler.java)。本次只記錄觀察到的矛盾，尚未將原因定位至 JMH 或 JDK 的特定程式碼。

## 新 JVM 的首次呼叫

各模式啟動五個新 JVM，表中為中位數。first-call 包含 Kernel 初始化、VM pool／DLL 解密與載入等；process 包含 JVM 啟動、呼叫與退出。OS 檔案快取可能已暖，這不是整台機器冷啟動測試。

| Java | 模式 | 首次呼叫 ms | 完整程序 ms |
| --- | --- | --- | --- |
| 17 | plain | 0.805 | 92.356 |
| 17 | native | 111.924 | 201.420 |
| 17 | vm | 3.665 | 92.702 |
| 17 | vm-nofold | 3.825 | 106.552 |
| 17 | vm-native | 112.994 | 200.714 |
| 8 | plain | 0.853 | 93.039 |
| 8 | native | 407.096 | 518.280 |
| 8 | vm | 4.200 | 102.876 |
| 8 | vm-nofold | 4.179 | 103.862 |
| 8 | vm-native | 409.675 | 509.681 |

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
