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
