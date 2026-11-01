# Facet

Facet 是一套 Java 位元組碼混淆器,現為 AllenPixel 的客製化混淆工具,主要用於混淆自有專案(例如 Tenacity)。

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

```bash
# 建置(需要 JDK 17+,編譯目標 Java 8)
./gradlew jar          # 產出 build/libs/facet.jar

# 圖形介面
java -jar build/libs/facet.jar

# 命令列執行腳本
java -jar build/libs/facet.jar myscript.facet

# 只解析腳本不執行
java -jar build/libs/facet.jar -p myscript.facet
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

- 2026-09:完成全面更名(com.zelix → net.allenpixel、klassmaster → core、KlassMaster → Engine、Zkm*/ZKM* → Facet*),編譯通過,demo 煙霧測試 none/light 級通過。

- 2026-10-15：Native／VM P0／P1 收尾完成（指定能力與契約）。32 fixture 雙 JDK、51 contracts／23 report cases、29 output cases、32M retention、產品五模式及 66 點新基線已交付；P2 planned，performance／protection／promotion 未通過，release-good 未建立。詳見 [收尾結果](docs/Native-Optimize-Project/CLOSEOUT-RESULTS-2026-10-15.md)。
