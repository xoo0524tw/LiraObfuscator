# Lira 開發與使用指南

## 1. 環境需求

- **必備**：JDK 17+（負責建置工具與執行主機 JVM；Gradle Wrapper 版本為 8.14.5，無須額外安裝 Gradle）。
- **選用（完整整合與 Native 測試）**：
  - **JDK 8**：用於驗證以 `--release 8` 編譯的注入 runtime 與註解相容性（透過環境變數 `LIRA_JAVA8` 或 Gradle 參數 `-Pp2Java8=<path-to-java8>` 指定）。
  - **Zig / C 編譯器**：Native 保護模式編譯共用 C 執行期動態庫時需要（透過 `LIRA_CC` 或系統 `PATH` 中的 `zig` 偵測）。
  - **Python 3**（僅用標準庫）：執行打包契約、差分語意驗證與基準摘要腳本。

## 2. 建置與驗證指令

### 僅需 JDK 17（開箱即用）

```bash
./gradlew :compileJava     # 快速編譯檢查
./gradlew :jar             # 產出單一工具 build/libs/lira.jar
./gradlew :unitCheck       # 執行 12 項純 JDK 17 核心單元驗證
```

### 搭配 Java 8 驗證執行期與打包契約

```bash
# Linux / macOS
export LIRA_JAVA8=/path/to/jdk8/bin/java
./gradlew :java8RuntimeCheck :verifyUnifiedPackaging

# Windows PowerShell
$env:LIRA_JAVA8 = 'C:\path\to\jdk8\bin\java.exe'
.\gradlew.bat :java8RuntimeCheck :verifyUnifiedPackaging
```

### Windows 完整環境輔助腳本

```powershell
# 偵測 JDK 17、下載並驗證 Zig 工具鏈，並建置工具與基準套件
./scripts/setup-env.ps1

# 在新 PowerShell 工作階段載入 JAVA_HOME、LIRA_CC 與輔助函式
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :unitCheck

# 完整驗證套件（需提供 Java 8 與 Zig）
Invoke-LiraGradle :check --no-daemon '-Pp2Java8=<path-to-java8>'
```

> 若需要將 Gradle cache 與暫存檔隔離在專案 `.tools/` 目錄下，可於載入 `environment.ps1` 前設定 `$env:LIRA_ISOLATE_TOOLS = '1'`。

## 3. 前端混淆使用方式

```bash
# 啟動 Swing GUI
java -jar build/libs/lira.jar

# 執行腳本（-v 印出完整參數與詳細日誌）
java -jar build/libs/lira.jar -v myscript.lira

# 僅檢查腳本語法
java -jar build/libs/lira.jar -p myscript.lira

# 指定日誌輸出
java -jar build/libs/lira.jar -l build/run.log -tl build/trim.log myscript.lira
```

### 腳本語法重點
- 每條語句以分號結尾，參數採用 `key=value`，支援 `//`、`/* */` 註解與 `${property}` 變數展開。
- 常用 `obfuscate` 參數：`obfuscateFlow`、`exceptionObfuscation`、`encryptStringLiterals`、`encryptIntegerConstants`、`encryptLongConstants`、`obfuscateReferences`、`methodParameterChanges`、`changeLogFileIn`／`changeLogFileOut`、`lineNumbers`、`localVariables`、`methodParameters`、`newNamesPrefix`、`collapsePackagesWithDefault`、`autoReflectionHandling`。
- 混淆包含大量反射或序列化的專案時，建議使用 `exclude` 保護反射入口、以 `existingSerializedClasses` 保護序列化類別，並啟用 `autoReflectionHandling=auto`。
- 內建輔助主類別：`net.allenpixel.obfuscator.LiraStackTraceTranslate`（還原堆疊追蹤）與 `net.allenpixel.obfuscator.LiraProGuardTranslate`（ProGuard mapping 互轉）。

## 4. VM 與 Native 後處理保護（`protect`）

`protect` 子命令可在單次呼叫中獨立或依序套用 VM 虛擬化與 Native 保護（明確類別入口為 `net.allenpixel.obfuscator.nativetool.Main`）：

```bash
# 僅啟用 VM 虛擬化（透過白名單檔選取方法）
java -jar build/libs/lira.jar protect \
  --in input.jar \
  --out protected.jar \
  --vm-select vm-methods.txt

# 透過 @Virtualize / @DoNotVirtualize 註解選取 VM 方法
java -jar build/libs/lira.jar protect \
  --in input.jar \
  --out protected.jar \
  --vm-annotation net.allenpixel.obfuscator.annotation.Virtualize

# 對前端混淆後的 JAR 依序套用 VM 與 Native（帶入前端 changeLog 以原名解析選取清單）
java -jar build/libs/lira.jar protect \
  --in obf.jar \
  --out protected.jar \
  --vm-select vm.txt --vm-mapping change.log \
  --select native.txt --mapping change.log \
  --targets windows-x64 --cc <path-to-zig-or-cc>

# 僅產生候選方法建議清單（不輸出 JAR）
java -jar build/libs/lira.jar protect --in input.jar --vm-suggest
```

### 選取與開關說明
- **白名單格式**：每行一個方法簽名 `ClassName#methodName#descriptor`（內部類使用 `$` 二元名）。白名單項目若未匹配到任何方法，轉換將直接報錯以防遺漏保護。
- **註解選取**：支援類別級與方法級 `@Virtualize`，並可用 `@DoNotVirtualize` 排除個別方法。
- **VM 選項**：
  - `--vm-no-shuffle`：關閉基本塊重排（預設開啟）。
  - `--vm-no-fold`：關閉立即值折疊 superinstruction（預設開啟）。
  - `--vm-nativeize-runtime`：將支援的 VM 執行期方法進一步轉入 Native 層（預設關閉）。
- 詳細設計與能力邊界請參閱 [vm-protection.md](vm-protection.md) 與 [native-protection.md](native-protection.md)。

## 5. 差分驗證與除錯

- **差分語意驗證**：`scripts/differential-check.py` 以未保護的 plain JVM 執行結果作為 oracle，逐模式核對退出碼、契約行與完整輸出（詳見 [differential/README.md](../differential/README.md)）。
  ```bash
  python scripts/differential-check.py --modes vm,native --out build/diff-run
  ```
- **效能基準測試**：使用 JMH 1.37 比較 plain、VM、Native 與混合模式的穩態吞吐量與配置量（詳見 [benchmark/README.md](../benchmark/README.md)）。
- **前端除錯開關**：`HiddenOptionFlags`（`core/config/HiddenOptionFlags.java`）提供 `DETERMINISTIC_OUTPUT`（確定性輸出順序，方便比對產物）、`PARSE_ONLY` 與 `DEBUG_REDIRECT_OUT`。
- **IDE 設定**：Gradle 專案名稱定義於 `settings.gradle`（`LiraObfuscator`）；IntelliJ IDEA 內建執行組態位於 `.idea/runConfigurations/start.xml`（呼叫 `:runJar`）。
