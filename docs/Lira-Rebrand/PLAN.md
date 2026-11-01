# Lira 1.0.0 名稱與命名空間遷移

使用者於 2026-11-01 確認執行。本機 `main` 已快轉納入參數註解修復等三個提交，基線為 `2f729d8be133ca71701412c9c864cd769fa77347`；實作分支為 `codex/lira-rebrand`。未授權推送或發行。

## 已確認範圍

- 產品 Lira，完整名稱 LiraObfuscator，第一版 1.0.0。
- 所有自有工具、註解及注入 runtime 統一放在 `net.allenpixel.obfuscator` 下；自有舊品牌類別、資源、訊息、路徑全面更名。
- 根專案 `lira`、後處理模組 `lira-native`；產物 `lira.jar`、`lira-native.jar`；腳本 `.lira`、環境變數 `LIRA_*`。
- 不提供舊入口、API、設定或目錄回查；不匯入、不刪除既有使用者設定。
- 新 schema 與 runtime generator 使用 `lira-*`。舊報告的讀取僅留於隔離的歷史證據工具，不進新發行物。
- 移除工具本身的授權檢查、評估版行為、假授權資料與相關建置限制；保留輸出政策、ABI、完整性與 loader 身分契約。
- 納入 Tenacity 的工具與呼叫設定、文件及既有整合驗收；該儲存庫另開分支。

## 拆分與驗收

1. 凍結工具、來源與工作區基線。
2. 拆除授權呼叫鏈、資料、GUI、時間戳處理；先驗證前端行為。
3. 遷移命名空間、類別、資源、建置與環境；驗證 CLI、GUI、註解與 mapping 工具。
4. 更新 schema、generator 與驗證工具；以凍結新工具執行 VM／Native／vm-native 與 JDK 8／17 相關驗收。
5. 遷移 Tenacity 並更新來源／工具 hash 鎖；完成可執行範圍的整合與回滾驗證。

產物位置集中解析，消費端以明確工具路徑使用，不將 Gradle 模組名稱寫入 runtime 協定，以保留未來合併模組的空間。本輪不合併模組。

## 歷史保留邊界

既有事件紀錄、commit、tag、收據、INDEX、MANIFEST、SHA256SUMS、凍結 JAR、benchmark 結果及失敗證據維持原樣。歷史來源與相容資料不進新發行物。新名稱掃描針對維護中的自有程式、資源、操作文件與發行物，另列歷史保留清單；第三方來源與授權標示依原歸屬保留。

基線封存在 `.evidence/native-optimize/lira-rebrand-20261101/baseline/BASELINE-RECEIPT.json`。每次新驗證保留獨立結果與工具 SHA-256；建置成功不代表語意、產品效能或全域 promotion 通過。
