# Differential run 與 replay

`scripts/differential-check.py` 使用 plain JVM 的實際結果作 oracle，逐模式檢查選取覆蓋、退出碼與輸出。每次 run 使用新目錄，保存工具、fixture 來源、設定、JAR、轉換收據與原始輸出。

## Run schema 3

`report.json` 的 `schemaVersion` 為 `3`。每例都明列 `runtimeDependencies`，無依賴時也必須是 `[]`。依賴紀錄包含相對 run 路徑與 SHA-256，並同時列於頂層 `artifacts`。轉換、plain 與各 variant 都使用相同的完整依賴 classpath。

每個 fixture 必須在 manifest 宣告獨立的 `completion`，例如 `{"expectedExitCode": 0, "requiredLines": ["probe=107", "direct=100"]}`。退出碼預設為 0；刻意非零必須明列 0～255 的值。`requiredLines` 不得為空，逐行、依序匹配，可重複；應從測試語意指定關鍵結果與完成事件，不能由本次 plain 輸出自動產生。這是完成條件，不取代後續的完整輸出比對。

plain 必須符合契約、未逾時且沒有 JVM crash artifact，才能建立有效 oracle；否則為 `baseline-invalid`，不進入轉換，整體非零退出。每例的 `oracle` 包含 `valid`、契約的 `expectedExitCode`、`completion`、`normalizedOutput.path`／`sha256` 與 `completionRule: fixture-contract-and-exact-output`。normalized 檔只分離 fixture 明列允許的 JDK JNI 診斷，不更動換行、空白、功能錯誤或使用者訊息。

## Replay

```powershell
python scripts/replay-differential.py --run <frozen-run> --java <target-java.exe> --out <new-directory>
```

Replay 先驗證所有依賴、plain／variant JAR、fixture manifest 與來源 oracle 的雜湊，再核對契約及來源輸出，之後才複製到新目錄。plain 與各 variant 共用這份 frozen classpath。plain 必須符合 frozen manifest 的完成契約及來源 run 的完整輸出，variant 才能被判為 match；plain 不符時，各相關列為 `oracle-mismatch`，整體非零退出。缺檔、雜湊錯誤、缺少必要收據或不支援的 schema 為 `input-invalid`，不啟動 fixture。

`--diagnostic-policy` 只允許明列的 JDK JNI 診斷分類。若 fixture 本來就會觀察不同 JDK 的訊息文字，例如 ClassCastException 的 module／loader 說明，跨 JDK 的精確 oracle 會拒絕差異。此時建立目標 JDK 的獨立 source run，核對 plain class bytes 相同，再以該 JDK 的 plain 驗證 variant；保留原本的 replay 失敗，不任意刪掉訊息或把它算成跨 JDK match。

schema 1／2 沒有完成契約，新 replay 不猜測補齊。歷史驗證使用當時保存的工具與證據；需要新收據時，先補上 fixture 契約，再重新執行 differential-check 產生 schema 3。

`scripts/test-differential-harness.py` 包含實際非零完成正例、錯入口、吞例外、逾時、crash、缺依賴與竄改收據負例。即使依賴或輸出的雜湊一致，也不能把未完成測試的共同失敗判為通過。minimizer 同樣拒絕把 `baseline-invalid` 當成可縮減的產品缺陷。
