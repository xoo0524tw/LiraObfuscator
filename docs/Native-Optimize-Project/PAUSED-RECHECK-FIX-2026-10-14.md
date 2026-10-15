# P0/P1 Review 修正暫停點（2026-10-14）

> 2026-10-15 已續作並完成本輪 P0／P1；以下保留 10/14 當時狀態。最新結果見 [2026-10-15 收尾](CLOSEOUT-RESULTS-2026-10-15.md)。

使用者因 Codex 額度要求暫停。已啟動的測試均已結束；本次暫停後不再啟動建置、測試或基準測量。P1 尚未全部結案。

## 已提交

- `71bbc49`：保存 Review 與既有進度文件。
- `ab95f2e`：R1/R2，VM 成員解析、呼叫端 Lookup 與共享 runtime 的 loader/context 隔離修正。
- `638e319`（目前 HEAD）：R3/R4，Native 被動類別解析與靜態成員初始化語義修正；加入 Java 單指令 helper、收據驗證及正式 fixture。

## 已完成驗證

- `.evidence/native-optimize/recheck-matrix-ab95-j17-v2/report.json`：26 fixtures、三種模式；60 個執行比對通過、14 個預期拒絕、4 個未選取模式。工具及來源版本以該目錄凍結輸入為準，不能視為後續 T4 工具的完整矩陣驗證。
- `.evidence/native-optimize/recheck-matrix-ab95-j8-v3/report.json`：同批凍結產物在 Java 8 重播，60 個執行比對通過。v2 的 skip 分類失敗紀錄保留。
- `:facet-native:verifyContracts`：49 checks 通過。
- `.evidence/native-optimize/t4-report-contracts-v1/report.json`：17 個 CLI/report 合約案例通過，包含 Java 8/17 執行與五種偽造收據拒絕案例。

## 未提交工作

T4 修改保留於工作目錄，尚未提交：typed policy/selection 拒絕原因、discovery 拒絕列、`facet-conversion/2`、Native 中間輸入與 runtime origin 綁定、獨立收據檢查、CLI 合約 fixture，以及正常 check 整合。

主要新增檔案為 `scripts/check-report-contracts.py` 與 `differential/contracts/`。既有腳本及 `facet-native/` 的修改也須一起檢視。`Frame.java` 在 status 顯示修改，但先前內容 diff 無變更，恢復工作時確認換行狀態即可。

## 恢復工作順序

1. 檢視 T4 工作目錄差異；不要覆蓋未提交內容。
2. 設定 `FACET_TEST_JAVA8=C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe`，執行最終正常 check，保存新的獨立 evidence 目錄；通過後提交 T4。
3. 建立最終工具來源與產物證據，補做需要的新 baseline 與產品轉換／啟動驗證。本輪尚未完成這些項目。
4. 更新 closeout、audit 回覆、進度及 ADR；完成證據封存後再處理對應標記。

原封存 `D:/OpenArchive/LiraObfuscator/native-optimize/closeout-20261014-r2` 與舊 tags 本輪未更新；舊 baseline 只代表原版本。失敗紀錄均保留。較廣的 S8、生命週期、Native RSS、受控記憶體模型及人工產品驗收仍須依原計畫追蹤。
