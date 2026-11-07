# Lira

LiraObfuscator（Lira）是 AllenPixel 的私人 Java 位元組碼混淆／保護工具，主要用於自有專案，例如 Tenacity。正式套件為 `net.allenpixel.obfuscator`，版本由 `gradle.properties` 管理。

## 功能總覽

| 類別 | 說明 |
|------|------|
| 改名 | 類別/方法/欄位依序重新命名,支援自訂字元集、套件攤平、overload 同名合併 |
| 流程混淆 | 5 級強度(none/light/normal/aggressive/extraAggressive),不透明述詞 + 假分支 + 區塊切分 |
| 字串加密 | 多種技術:位元運算解密陣列、helper 方法、DES、invokedynamic |
| 常數加密 | 整數/長整數常數加密(含 switch 索引) |
| 例外混淆 | 合併 catch 型別、靜態 helper rethrow(none/light/heavy) |
| 參考混淆 | 把引用藏進自動生成的查表類別 |
| 參數混淆 | 改寫方法簽名、塞入加密假參數 |
| 修剪 | 沿引用關係移除未使用的類別/方法/欄位 |
| 對照表 | 輸出 changelog,附 stack trace 翻譯器與 ProGuard mapping 互轉 |

## 快速開始

```powershell
# 建置與工具執行需要 JDK 17；注入 runtime 與註解保持 Java 8 相容。
./gradlew.bat :jar                         # 單一工具 build/libs/lira.jar

# 圖形介面
java -jar build/libs/lira.jar

# 命令列執行腳本
java -jar build/libs/lira.jar myscript.lira

# 只解析腳本不執行
java -jar build/libs/lira.jar -p myscript.lira

# VM／Native 後處理（--select 選 Native，--vm-select 選 VM，可組合）。
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --vm-select vm.txt
```

腳本範例(完整語法見 `docs/dev-guide.md`):

```
open        "input.jar";
trim        deleteSourceFileAttributes=true;
obfuscate   obfuscateFlow=light
            encryptStringLiterals=normal
            lineNumbers=delete
            changeLogFileOut="ChangeLog.txt";
saveAll     archiveCompression=all "output.jar";
```

## 開發文件

- [docs/architecture.md](docs/architecture.md) — 架構地圖、執行流程、隱藏機制
- [docs/dev-guide.md](docs/dev-guide.md) — 建置/執行/除錯、煙霧測試 SOP、已知問題
- [docs/passes.md](docs/passes.md) — 各混淆 pass 詳解與插入點
- [docs/roadmap.md](docs/roadmap.md) — 待辦與新功能計畫(JNIC 式 native 化、VM 虛擬化)

## 專案狀態

- Lira 1.0.0 名稱與套件遷移、授權／評估版機制拆除已完成本輪功能驗證。新產品不提供舊入口、設定或 runtime 相容層。
- 目前資格與未完成範圍以 [PROGRESS.md](docs/Native-Optimize-Project/PROGRESS.md) 為準；現行建置與驗證見 [驗證說明](docs/Lira-Rebrand/VERIFICATION.md)。
- Lira 1.0.0 的來源、工具 hash、改名及授權機制拆除驗證見 [本輪結果](docs/Lira-Rebrand/RESULTS.md)。
- 前端與 VM／Native 已併入根模組，`tool-layout.json` 的兩個角色都指向單一 `lira.jar`，仍可由 `LIRA_FRONTEND_JAR`／`LIRA_BACKEND_JAR` 覆寫。工具資格以新凍結 hash 與驗證紀錄為準。
- 模組合併的限定功能、雙 JDK／三模式矩陣及 Tenacity 整合結果見 [合併結果](docs/Lira-Module-Merge/RESULTS.md)；IDE package 與新產物的 Windows 受控場景已補驗通過，明包場景兩次失敗及重跑結果一併保留。
- API／Ant 的主機 JVM 同樣需要 JDK 17。腳本檔名若與子命令相同，可用 `java -jar lira.jar frontend protect` 明確選擇前端。
