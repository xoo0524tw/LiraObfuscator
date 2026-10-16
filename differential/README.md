# Differential run 與 replay

`scripts/differential-check.py` 使用 plain JVM 的實際結果作 oracle，逐模式檢查選取覆蓋、退出碼與輸出。每次 run 使用新目錄，保存工具、fixture 來源、設定、JAR、轉換收據與原始輸出。

## Run schema 2

`report.json` 的 `schemaVersion` 為 `2`。每例都明列 `runtimeDependencies`，無依賴時也必須是 `[]`。依賴紀錄包含相對 run 路徑與 SHA-256，並同時列於頂層 `artifacts`。轉換、plain 與各 variant 都使用相同的完整依賴 classpath。

每例的 `oracle` 包含 `valid`、`expectedExitCode`、`normalizedOutput.path`／`sha256` 與 `completionRule: recorded-exit-and-exact-output`。plain 必須完成且未逾時，才能建立有效 oracle。刻意測試的非零退出碼保留；退出碼相同仍須逐 byte 比對輸出。normalized 檔只分離 fixture 明列允許的 JDK JNI 診斷，不更動換行、空白、功能錯誤或使用者訊息。

## Replay

```powershell
python scripts/replay-differential.py --run <frozen-run> --java <target-java.exe> --out <new-directory>
```

Replay 先驗證所有依賴、plain／variant JAR、fixture manifest 與來源 oracle 的雜湊，再複製到新目錄。plain 與各 variant 共用這份 frozen classpath。plain 必須符合來源 run 記錄的退出碼與完整輸出，variant 才能被判為 match；plain 不符時，各相關列為 `oracle-mismatch`，整體非零退出。缺檔、雜湊錯誤、缺少必要收據或不支援的 schema 為 `input-invalid`，不啟動 fixture。

`--diagnostic-policy` 只允許明列的 JDK JNI 診斷分類。若 fixture 本來就會觀察不同 JDK 的訊息文字，例如 ClassCastException 的 module／loader 說明，跨 JDK 的精確 oracle 會拒絕差異。此時建立目標 JDK 的獨立 source run，核對 plain class bytes 相同，再以該 JDK 的 plain 驗證 variant；保留原本的 replay 失敗，不任意刪掉訊息或把它算成跨 JDK match。

舊版、未列依賴與 oracle 的 run 不由新 replay 猜測補齊。歷史驗證使用當時保存的工具與證據；需要新收據時，重新執行 differential-check 產生 schema 2。

`scripts/test-differential-harness.py` 包含實際依賴正例、缺檔／竄改負例，以及「空依賴雜湊一致、程式吞掉 NoClassDefFoundError 且 exit 0」的共同失敗負例。後者必須由來源 oracle 擋下。
