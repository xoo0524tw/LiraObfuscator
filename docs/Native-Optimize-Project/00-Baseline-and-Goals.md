# 基線、目標與範圍

## 1. 已確認的實際狀態

本計劃建立時分支為 `main`，HEAD 為 `d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。上一輪工作尚未提交，所以 HEAD 只能辨識歷史起點。P0 必須記錄當時完整差異、未追蹤檔案與新的 baseline commit。

| 現有部分 | 程式位置與行為 | 重構原因 |
| --- | --- | --- |
| Native 入口 | `CEmitter.emitStub` 呼叫 `fnj_exec` | 仍逐條解譯 JVM bytecode，沒有逐方法直接 C 後端 |
| C 解譯器 | `jnic_interp.c` | 陣列逐元素 JNI；目前使用固定大小工作陣列，必須核對容量限制 |
| Java VM | `VM.run`，canonical ISA switch | 解碼、register array、通用呼叫與週期性全串流校驗仍有成本 |
| Frame | 每次建立 Frame、`long[]`、`Object[]` | primitive 回傳免裝箱，但整次呼叫仍配置 |
| VM invoke／field | Object 形狀的 MethodHandle adapter | 呼叫參數陣列、primitive 裝箱及回傳拆箱 |
| VM runtime Native 化 | `--vm-nativeize-runtime` | Java 自訂 VM 再由 C JVM 解譯器執行 |
| 編碼 | `VmEncoder`，per-build XOR opcode mask | 不是每方法不同的語意 ISA；掩碼本身防護有限 |
| 完整性 | `Isa.streamSum`，約每 64 次 run 檢查 | 非密碼學驗證；`tick` 是共用可變狀態 |
| 封裝 | `BlobPacker.pack` | 資源帶 mask 與 masked key，不符合舊計劃「金鑰不在 jar」的願望 |
| Java monitor | `VM` 有 `WeakHashMap<Object, ReentrantLock>` | 不可據此假設與 JVM intrinsic monitor 等價，P1 必須檢查 |

這張表只說明已讀取的路徑。monitor、classloader、物件生命週期等尚未通過完整驗收，不把既有程式當成語意 oracle。

主要閱讀入口為 [Main.java](../../facet-native/src/main/java/net/allenpixel/nativetool/Main.java)、[Lifter.java](../../facet-native/src/main/java/net/allenpixel/vmtool/Lifter.java)、[VmMethod.java](../../facet-native/src/main/java/net/allenpixel/vmtool/VmMethod.java)、[VM.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java)、[C 解譯器](../../facet-native/src/main/resources/nativetool/jnic_interp.c)。

## 2. 既有測量

依據 [正式報告](../../benchmark/results/2026-10-13/report.md)，正式比較包含 88 組、264 個 JMH fork、1,320 輪測量，另有重測與診斷。環境是 Windows 11、Ryzen 7 7735HS、Temurin Java 8u504／17.0.20.1、Gradle 8.14.5、Zig 0.15.2、JMH 1.37，Native 編譯使用 `-O1`。

| 證據 | 數字／結果 | 可支持的結論 |
| --- | --- | --- |
| Java 17 Native VM 算術子集 | 比 Java VM 慢約 65～112 倍 | 雙層解譯是優先替換對象，不是加速後端 |
| VM 小型算術配置量 | 約 224 B／次 | Frame／register storage 可改善 |
| VM 授權風格配置量 | 約 1,760 B／次 | 需同時處理 Frame、呼叫與裝箱 |
| 立即值融合專項 | Java 17 耗時減少 17.4%；Java 8 減少 58.1% | 這個標靶有效，不能推論所有方法 |
| 原生化 MethodHandle 路徑 | 兩個 JDK 都重現 UnsupportedOperationException | invoke／strings／authorization 的全功能路徑尚未成立 |
| 一般 loop 重測 | 方向改變且部分區間重疊 | 必須控制環境、重測，不能挑選有利結果 |

使用者於上一輪通知已將專案加入 Kaspersky 排除清單。部分早期測量完成於通知前，晚期 Native VM 子集完成於通知後；設定實際變更時間沒有獨立證明。後續比較在同一防毒設定下成對執行，不跨這兩個時段推算純演算法改善率。

Java 8 的部分 JMH 配置量與 GC、ThreadMXBean 讀值矛盾，已保留原始結果並標示不採用。AverageTime 沒有單次呼叫 p95／p99。尚未取得 Tenacity 真實啟動、幀時間與完整流程的效能證據。

## 3. 成功條件

以下是本計劃的工程目標及預設驗收門檻，不是已測得的效益。P0 把具體產品方法清單與預算寫入版本化設定；若要調整門檻，必須在測量前留下 ADR，不能看到結果後修改標準。

| 維度 | 必要條件／目標 |
| --- | --- |
| 語意 | 宣告支援的功能在 plain JVM oracle、多 seed、多 JDK 下通過；沒有未解釋的結果、例外或副作用差異 |
| 保護覆蓋 | strict 選取的方法及敏感區域 100% 由符合政策的後端承接；任何缺漏阻止發佈 |
| 配置 | 不含原方法必要配置的純 primitive VM 路徑，暖機後執行期額外 Java heap 配置目標為 0 B／op；同時檢查原生配置與保留量 |
| 原生 ISA | 在相同政策下優於舊 Native VM，並以 Java VM 作有意義的競爭基線；只打敗極慢舊模式不足以成為預設 |
| 主要計算熱點 | 政策允許的直接 Native 區域，以 plain 的 2～5 倍內作初始預算；原生 VM 以 20 倍內作初始上限，需逐方法驗收 |
| 微小方法 | 原版可被 JIT 內聯至約 1～2 ns，另外設定絕對 ns 預算及產品總成本；仍完整報告倍率，不能用分母效應隱藏退步 |
| 明顯改善 | 階段目標工作負載耗時減少至少 20%，具 fork 層級不確定性分析及可重現方向；其他重要工作負載退步超過 5% 需調查與決策 |
| 防護 | 通過覆蓋、格式驗證、跨 seed 通用工具測試及動態擷取驗收；不能只報 opcode／hash 不同 |
| 發佈 | 附 source SHA、artifact SHA、政策 hash、capability report、原始測量、last-good SHA 與 rollback 步驟 |

2～5 倍及 20 倍是起始工程預算，並非對任意 Java 方法的速度保證。若某類負載無法達標，須在支援／選取政策揭露，不能將失敗方法移出原定驗收集合後宣告全案成功。

產品端預算以 P0 實際蒐集的啟動、幀時間、CPU 使用及授權流程基線決定。未取得真實產品資料時，P10 保持未完成。

上述是功能啟用／發佈組態的成功標準；開發相依以指定子集的語意、ABI／格式安全及政策傳遞驗證為準。P4 在 legacy Java 後端尚未達 20% 改善，不阻止 P5 使用已驗證的 P3 IR。效能未通過的 pass 保持關閉，防護 profile 未通過的組態不得 promotion；各維度狀態分開保存。

## 4. 範圍與相容性

建置工具維持 Java 17；注入的 Java runtime／bridge 維持 `--release 8`。第一個可執行里程碑以 Windows x64、Java 8／17 為必測平台。既有 Linux x64／macOS x64 輸出能力保留，新後端需在各平台實際執行才能宣稱支援；交叉編譯成功不算 runtime 驗收。

本計劃涵蓋 IR、VM runtime、JNI、直接 Native、保護政策、載入格式及驗證工具。商用保護器整合、ARM、FFM/Panama、動態機器碼 JIT 均非第一版必要範圍。它們若加入，另建 ADR、能力矩陣與驗收集合。

本機程式的金鑰、解密後資料與機器碼可被具備本機控制權的人觀察。防護目標是增加還原、修改與跨版本工具重用的成本。伺服器授權協定若已存在需維持；本計劃不自動新增網路依賴或硬體綁定。
