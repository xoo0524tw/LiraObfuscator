# P2-T3 Native frame 修正與範圍驗收（2026-10-22）

`e22d1a8` 將 C interpreter 的 operand／locals 改為依已驗證方法尺寸配置，解決本輪完整 corpus 中 fresh、arena 的 `unwind64` stack overflow。兩個 frame 模式重新完成 46 fixture × 三後端及 JDK 8 重播判讀。這是 **T3 本輪修正的限定功能驗證**；P2 仍 in progress，typed bridge、完整多 seed／產品驗收與效能門檻尚未完成。fresh 保持預設。

## 1. 來源與工具

| 項目 | 身分 |
| --- | --- |
| 分支 | `codex/native-optimize-project-p2` |
| implementation／verification source | `e22d1a88b4119ec72c9dce7cf6695d88f4cd1f4d`，獨立乾淨 detached checkout |
| 凍結工具 SHA-256 | `ad1058d2e03f5532d3b0c8d4147a43e218a4168cc7400c57602394faea3704a6` |
| 工具副本 | `.evidence/native-optimize/p2-t3-stack-tool-ad1058d2/facet-native.jar` |
| Java-only 邊界 | `8f19433`；arena 的 Frames／FrameArena 生命週期方法 |
| check 凍結入口 | `6e5c718`；內建矩陣也明確傳 `--tool-jar` |
| 工具鏈／範圍 | Temurin 17.0.20.1、Temurin 1.8.0_504、Zig 0.15.2、Gradle 8.14.5；單一 windows-x64、seed 20261012 |

工具 jar 的 provenance 記來源乾淨，來源檔 hash、建置副本、凍結副本及矩陣輸入均核對。與前一輪 `3ac4bfd6` 比較，jar 只有 `nativetool/jnic_interp.c` 及 build provenance 不同；Java 工具與注入 runtime 位元組相同。invoke／field 仍為 legacy，typed site 尚未實作，結構化 runtime ABI 留待 T4／T8。

## 2. 修正及保留的反例

第一輪 `3ac4bfd6` 的 fresh、arena 各為 45 match＋1 run-failed，exit 1。兩者都在 `arena-recursion-depth × vm-native` 的 `unwind64` 經 `VM.run` 進 Native `Pool.code` 時失敗。focused 與既有 check 的成功沒有覆蓋這項風險；兩個 JDK 8 watcher 因來源未全綠而停止，未建立成功 index。原報告及失敗收據保持原樣，見 [邊界修正紀錄 §6](P2-T3-ARENA-BOUNDARY-2026-10-22.md#6-完整矩陣的失敗追加)。

Java-only 邊界先減少 arena 生命週期 helper 的 C 巢狀 entry，但不足以解決其他小方法固定攜帶兩個 256-slot 陣列的成本。正式修正先檢查 `maxStack`／`maxLocals` 均介於 0～256，再配置至少一格的有界 C11 陣列，並依實際配置尺寸清零。metadata 來自 lowered bytecode 經驗證後的 max 值。最大容量與既有能力邊界不變。

曾測試縮小 reference table 的原型；它會改變 sweep 頻率，因此沒有交付。正式程式保留 sweep 門檻 768、容量 770。原型成功／負例、ADR-005 §7 的探索及 §8 的正式取代決策均保留，沒有將原型冒充正式工具。

C mock-JNI sampler 的 tiny entry 為 8,608 B，舊固定配置為 12,656 B；最大 shape 為 12,672 B。這些數字包含固定 caller／probe overhead，不能推論任意 JVM 的 stack 安全界線或吞吐量收益。舊程式在同一 tiny-entry budget 負例失敗，新程式通過。

## 3. 實際驗收分母

乾淨來源 `:facet-native:check :facet-native:jar` exit 0，21 task 全部執行，wall time 16m 33s。包含既有 75 contracts、700 remapper、1361 stub、593 arena、128 injection、10 harness tests、9 output、23 report cases、runtime selection／capacity／loader context，以及 25 fixture × vm／native 內建矩陣。內建矩陣使用本次新增凍結入口；其分母另列，不代替完整 46×3。

新增 Native C 合約通過 66,594 項檢查，涵蓋 512 個 live handles、128 輪 churn、alias 獨立追蹤、borrowed roots、不誤刪 primitive raw bits、實際 `fnj_exec` 的 tiny／最大 entry、stack／locals 的負值與超界拒絕。此測試不等於 JVM GC／產品 retention 驗收。

完整矩陣每個 frame 模式頂層 46 match；各有 110 execution match、14 expected reject、14 skip、0 incomplete selection。46 個頂層 match 表示 fixture 合約成立，不表示 138 格全執行。

| frame | 後端 | execution match | expected reject | skip |
| --- | --- | --- | --- | --- |
| fresh | vm | 40 | 6 | 0 |
| fresh | native | 36 | 2 | 8 |
| fresh | vm-native | 34 | 6 | 6 |
| arena | vm | 40 | 6 | 0 |
| arena | native | 36 | 2 | 8 |
| arena | vm-native | 34 | 6 | 6 |

兩個 run 的 fixtures manifest 與 selection 集合 hash 相同，產物 hash 逐項重算。expected reject 是精確能力邊界；skip 是未選取，兩者都不列入成功執行。

每個 frame 模式的 34 個成功 vm-native 格都逐項檢查 capability report。fresh runtime Native 方法數為 46；arena 為 34，少掉的 12 項逐項記 `JAVA_ONLY_FRAME_LIFECYCLE`，三個 initializer 維持 `INELIGIBLE_MEMBER`。arena 的兩個邊界 class 與各自 vm-stage.jar 位元組完全相同。另四個實際 CLI 明確選取負例全部精確拒絕，既有 output 保全、無新 output 發布，且早於 compiler 啟動。這項覆蓋差異必須帶入後續效能與防護比較。

## 4. JDK 8 及遞迴壓力

每個完整 run 的 JDK 8 原始重播皆 exit 1：184 列中 152 match、14 expected-reject-no-runtime-artifact、14 not-selected-no-runtime-artifact、4 oracle-mismatch。四項 mismatch 都是 `error-observation` 的 plain／vm／native／vm-native，來源是與 JDK 17 相比的兩行 ClassCastException 文字；原始非零結果與輸出保留。

獨立版本化 oracle 在 JDK 8 **實際執行四個 jar**，四者 normalized 輸出 SHA-256 都是 `fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82`，兩個 frame 模式的獨立檢查均 exit 0，completion contract 在 JDK 8 四模式及 JDK 17 plain 均成立。因此這項差異按既有 target-JDK plain oracle 契約處理，沒有將原始重播改寫為全通過。

focused 另含 arena 的 reference-roots／recursion 在 native／vm-native 四格及 fresh recursion 的 vm-native 一格。使用 focused 成套產物，再於兩 frame 模式 × 兩 JDK 各跑三次預設 stack 的獨立 JVM、一次 `-Xint`、一次 `-Xverify:all -Xcheck:jni`，共 20 個 process，全部 exit 0 且與 plain 相符。JDK 8 的已知 NetworkInterface local-ref 診斷只按既有明確分類處理，原始 stdout 保留；沒有全面過濾 JNI 警告。這些 run 支持本機遞迴修正，不能代替第二台機器或全 corpus JNI 診斷。

## 5. 封存、限制與下一步

權威機讀 index：[P2-T3-NATIVE-FRAME-INDEX-2026-10-22.json](P2-T3-NATIVE-FRAME-INDEX-2026-10-22.json)。其產生器以來源、工具、分母、產物 hash、跨 JDK oracle、Java-only 覆蓋及 C／遞迴合約作閘門，全部成立後才寫檔。

封存入口為 `.evidence/native-optimize/p2-t3-native-frame-qualified-20261022/`：7,598 個輸入檔、122,542,829 B，包含成功與失敗 run、工具／JAR／DLL、C 原型／負例、原始 stack 診斷與執行腳本。`MANIFEST.json`、`SHA256SUMS` 及第二輪實際重算的 `VERIFICATION.json` 均只建立一次。manifest SHA-256：`cbe7a342ff13d7aeaaee21708897d1a9b40a19ca0da304673d4eda64f6f355f4`。路徑相對於 workspace，需保留所有被引用的 evidence tree；這個入口目錄本身不是獨立完整副本。index 另存實體位元組快照，避免 Git 換行轉換影響封存。

目前只建立 T3 修正的限定功能證據。未重跑正式 paired benchmark、產品啟動、retention、10 seed、第二台主機或 P7 攻測；沒有新的 promotion／last-release-good 資格。下一步是 P2-T4 的 BridgePlan／site metadata、runtime ABI 與依 caller／Pool 隔離的 cache 基礎，再接 T5／T6 typed invoke／field。

回滾以 `e22d1a8`（C frame）及 `8f19433`（Java-only 邊界）分別辨識；`6e5c718` 是獨立 harness 修正。回滾後需用完整成套工具／JAR／DLL 重驗，不能沿用本輪資格，且已知舊配置有完整矩陣遞迴失敗。沒有執行實際 rollback 演練，留待 T10。
