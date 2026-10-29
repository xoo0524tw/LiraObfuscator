# P2 部分版本交付範圍（2026-10-29）

使用者要求先完成 P2 剩餘邏輯，最後集中驗證，交付可投入生產的部分最佳化版本，避免等待整體 P3～P10。此決策允許獨立交付 P2；不豁免功能、政策、產品與回滾驗收，也不把尚未執行的檢查改稱通過。

## 交付邊界

- 目標平台沿用目前產品證據：Windows x64，工具 JDK 17，注入 runtime／產物 JDK 8 與 17，Tenacity 的凍結輸入與既有選取。
- 包含 P2-T5 protected receiver 修正、T6 typed field、T7 runtime 生命週期與 integrity、T8 資格工具、T9 效能消融、T10 封存與回滾。
- `fresh/arena`、invoke `legacy/typed-auto/typed-required` 與獨立 field 模式必須逐一回報。預設組態先保留 `fresh + legacy + legacy`；正式量測支持的新組態另以明確選項交付，不因加入功能便改全域預設。
- 此處的 P2-T10 是 P2 子任務，不代表整體 P10 完成。原生 ISA、IR 最佳化、新 AOT、加密封裝與整體 P7 攻防強度不在本次新增能力內。
- 既有 strict backend／profile 要求繼續生效；拒絕與 Java-only 邊界必須保留理由及實際覆蓋，不把減少保護當成最佳化收益。

## 開發與 Git

沿用 `codex/native-optimize-project-p2-t5-t10`。原始 WIP 48 檔已複製至 `.evidence/native-optimize/p2-resume-20261029-161703/`，逐檔 SHA-256 核對；還原點仍是 `e1ab195`。按 runtime、轉換器、驗證工具、benchmark、文件分組提交，開發期 commit 明列未驗證。邏輯完成後建立乾淨 implementation commit，才建置並凍結正式工具。

回滾優先選回前一組已驗證工具與旗標；程式修正用相依順序的 `git revert`。不重設工作樹、不刪證據、不覆寫歷史 tag；不自動推送、合併或部署。

## 最後驗收

1. 編譯 Java 8 runtime／Java 17 工具及測試來源，執行完整 `:facet-native:check`，含生命週期與模式選項閘門。
2. 新凍結工具重驗 protected receiver、全部 49 fixtures、三 backend、雙 JDK。完整 P2 邊界 corpus 做八組消融與至少十個 seed；Native 覆蓋與 Java-only 方法逐項核對。
3. `typed-required` 未支援站點須在 candidate 發布前明確拒絕，既有 output 保持不變。ABI／feature／wrong-loader／損壞 metadata 負例、長命 thread-pool 卸載與併發首用／初始化不能省略。
4. 以凍結 P1 為對照，執行八組效能與配置消融、至少十次 fresh JVM 啟動；報告退步與測量限制。效能未確立的組態維持 opt-in，不宣稱加速。
5. 對同一產品輸入跑轉換與啟動／必要場景、雙 JDK retention，並實際演練切回基線工具及組態。
6. 保存工具、payload、產物、命令、來源 commit、分母、SHA-256、原始失敗與機讀 index。只有已完成且可追溯的結果才能更新 `functionVerification`／效能／產品／回滾狀態。

## 宣稱規則

本次可以交付具明確平台、backend、policy 與旗標的 P2 生產候選；是否可提升為該範圍的 release-good，取決於以上實際驗收。缺少第二台機器、獨立 session 或特定產品環境時明列限制，不擴張為整體計畫 promotion-ready。原有 function-verified 與 promotion-ready 的區分繼續適用。

目前狀態：implementation in progress；本文件建立時尚未編譯或執行測試。

## 2026-10-29 集中驗證後的部分版本範圍決策

前述建立時狀態保留。本次已有新工具 `c942f755` 的完整 check、17 工作負載雙 JDK 精確結果（1,700／1,700）、產品必要場景與實際整包回滾證據。完整 Java VM 資格的 JDK 17 階段為 80／80 矩陣，JDK 8 重播仍在執行，不能提前判定通過。

Native runtime retention 在 JDK 8／17 各 900 秒內未完成，兩筆失敗保留；本次可交付範圍因此明確限定 **Java VM、Windows x64、JDK 8／17、`arena + typed-auto + typed-auto` 的 opt-in 組態**。Native／vm-native 保持候選，禁止沿用 Java VM 的資格。這是部分版本驗收，原訂三後端及全工作負載效能驗收仍列為後續工作，不能把整個 P2 或整體 P10 改標完成。

正式 JMH 吞吐量測開始前，固定 `invoke-field-release` 效能 profile：僅對 `invokeField` 呼叫與欄位混合熱路徑評估加速；plain、凍結 P1 與 P2 八組皆保留，5 seed × 4 fork × 2 JDK × 10 變體 = **每 session 400 個獨立 fork**。每個 fork 5 × 1 秒暖身、5 × 1 秒量測；每格另有精確結果、10 次 fresh JVM 啟動、1 次暖機配置及 10 次強制 GC 診斷。兩個不重疊 session 分開判讀，每個 JDK／session 的 combined 對 P1 配對時間比例必須 ≤ 0.8，且 95% CI 上界 < 1；輸入、選取、policy、Native 覆蓋必須相同。

全 17 工作負載仍是 runner 預設；部分 profile 必須明示，summary 再檢查範圍。未測工作負載只有既有功能證據，沒有耗時改善宣稱。單 seed 配置診斷只支持機制調查，不代替正式量測；殘餘配置、fresh 模式退步與 JDK 8 GC profiler 限制都必須揭露。工具凍結身分不因 benchmark／文件修改而替換，產品工具來源與驗收工具來源另記。

## 2026-10-29 原政策組合與熱讀候選補充

「Java VM 部分版本」限定的是本次新增最佳化與完整十 seed 資格的範圍。原產品另有 `SecureNames.keyPartA/keyPartB` 兩個既有 Legacy Native 方法，組合交付必須保留其 native 最低保護要求；六個 VM 加兩個 Native 的 policy 與 P1 相同。此產品模式名為 `facet-vm-native`，但本輪明確 **不啟用 `--vm-nativeize-runtime`**，VM runtime 仍在 Java。不得把這兩種組合混稱為同一個 Native runtime 資格。

舊候選 `c942f755` 的兩輪正式量測均未達 20% 啟用門檻，原始結果與 failed review 保留。新候選 `d48b80e0` 於獨立 hot-cache 分支改良 Context 熱讀，已有完整 check、1,700 精確結果、有限 Java VM retention、原政策產品組合與實際整包回滾證據；此補充建立時十 seed 的 JDK 8 重播與正式效能仍待完成。

新候選沿用原門檻、工作負載與預算，使用新的凍結工具與獨立 run；不事後放寬舊 profile、不覆寫失敗事件，也不在資料尚未完成前交付 release-good 或更改全域預設。固定產品兩個 Native 方法的場景成功，亦不代表任意 Native 方法、runtime Native 化或整體 P10 通過。

## 2026-10-30 限定交付完成

前述候選與失敗事件全部保留。最終工具為乾淨 `472d106` build 的 `3651da20…`，完整 Java VM 功能資格、原產品組合與回滾、有限 retention 及固定 `invokeField` 兩輪效能門檻均通過。第二輪首次中斷的資料排除，另外完整重跑相同 400-fork 預算，沒有拼接或改門檻。

本輪交付為 `p2-partial-product-3651da20.zip`，原目錄與新解壓目錄各 415 檔通過核對。完整結果、旗標、SHA-256、main 差異與限制見 [限定交付說明](P2-SCOPED-DELIVERY-2026-10-30.md)；狀態權威仍為 `PROGRESS.md`，機讀證據見該說明的索引。

這完成本次「先採用部分最佳化版本」的範圍，沒有把整個 P2 或 Native 計畫改標完成；全域預設、原 policy、未驗證後端與未知項目仍按原規則處理。封包只在本機產生，未推送、合併或部署。
