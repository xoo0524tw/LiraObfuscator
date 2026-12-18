# LiraObfuscator (Lira)

LiraObfuscator（Lira）是一套面向 JVM 位元組碼的多層保護與混淆工具，整合傳統位元組碼變換、自訂暫存器虛擬機（VM）保護與 JNI Native 保護管線，並內建多模式差分語意驗證框架。

- **主機環境**：建置與工具執行需要 JDK 17+（Gradle Wrapper 8.14.5）。
- **執行期相容性**：注入目標 JAR 的 VM／Native runtime 與註解套件以 `--release 8` 獨立編譯，確保目標程式可在 Java 8+ 環境執行。
- **套件命名空間**：`net.allenpixel.obfuscator`。

## 核心功能

| 模組 | 能力說明 |
|------|----------|
| **改名與修剪** | 類別／方法／欄位重新命名（支援自訂字元集、套件攤平、overload 合併）、可達性修剪、自動反射字串處理 |
| **控制流與例外混淆** | 多級流程混淆（`none` / `light` / `normal` / `aggressive` / `extraAggressive`）、不透明述詞與例外處理器合併 |
| **常數與字串加密** | 字串加密（位元陣列、輔助方法、DES、`invokedynamic`）、整數與長整數常數加密（含 `switch` 索引） |
| **參考與參數混淆** | 引用查表間接化、方法簽名改寫與假參數注入 |
| **VM 虛擬化保護** | 將選定方法提升為自訂暫存器 ISA，搭配 per-build opcode 遮罩、立即值折疊、基本塊重排與無裝箱 Java 8 解譯器 |
| **Native 保護** | 將選定方法序列化並加密封裝為原生動態庫，透過注入載入器與 JNI 註冊執行 |
| **對照表與整合** | 輸出變更對照表（支援增量混淆）、Stack Trace 翻譯器、ProGuard mapping 互轉、Ant 任務與 Swing GUI |

## 快速開始

### 建置與單元驗證（僅需 JDK 17）

```bash
# 建置單一可執行工具 build/libs/lira.jar
./gradlew :jar

# 執行核心 JDK 17 單元驗證（不需外部 Java 8、Python 或 Zig）
./gradlew :unitCheck
```

Windows PowerShell 亦可使用：

```powershell
.\gradlew.bat :jar :unitCheck
```

### 基本使用方式

```bash
# 啟動圖形介面
java -jar build/libs/lira.jar

# 執行混淆腳本
java -jar build/libs/lira.jar myscript.lira

# 僅解析腳本語法不執行
java -jar build/libs/lira.jar -p myscript.lira

# VM／Native 後處理保護（--vm-select 選取 VM 方法，--select 選取 Native 方法，可組合）
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --vm-select vm.txt
```

> 若腳本檔名與子命令（例如 `protect`）同名，可使用 `java -jar build/libs/lira.jar frontend <script>` 明確指定前端腳本模式。

### 腳本範例

```text
open        "input.jar";
trim        deleteSourceFileAttributes=true;
obfuscate   obfuscateFlow=light
            encryptStringLiterals=normal
            lineNumbers=delete
            changeLogFileOut="ChangeLog.txt";
saveAll     archiveCompression=all "output.jar";
```

## 驗證與基準測試

- **核心單元檢查**：`./gradlew :unitCheck`（涵蓋位元組碼重映射、橋接規劃、VM 編碼、FrameArena 與生命週期回收等 12 項檢查）。
- **Java 8 執行期檢查**：設定環境變數 `LIRA_JAVA8`（或傳入 `-Pp2Java8=<path-to-java8>`）後執行 `./gradlew :java8RuntimeCheck :verifyUnifiedPackaging`。
- **差分語意驗證**：見 [differential/README.md](differential/README.md)，以未保護的 plain JVM 輸出作為 oracle，比對 VM、Native 與混合模式的執行語意。
- **效能基準測試**：見 [benchmark/README.md](benchmark/README.md)，使用 JMH 1.37 測量各保護模式的吞吐量與配置量。

## 專案文件

- [docs/architecture.md](docs/architecture.md) — 系統架構、套件分布與執行管線
- [docs/dev-guide.md](docs/dev-guide.md) — 開發環境設定、建置測試與 CLI／保護管線指南
- [docs/passes.md](docs/passes.md) — 位元組碼混淆 Pass 詳解與擴充點
- [docs/vm-protection.md](docs/vm-protection.md) — 暫存器 VM 虛擬化保護設計與能力邊界
- [docs/native-protection.md](docs/native-protection.md) — Native JNI 保護管線設計與限制
- [docs/roadmap.md](docs/roadmap.md) — 技術演進方向與待辦項目
