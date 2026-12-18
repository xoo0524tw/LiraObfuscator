# Lira 架構總覽

LiraObfuscator（Lira）以單一可執行 JAR（`build/libs/lira.jar`）整合位元組碼混淆前端、暫存器 VM 保護器與 Native JNI 保護器，正式套件基底為 `net.allenpixel.obfuscator`。

## 1. 執行入口與啟動鏈

```text
java -jar lira.jar
  ├─ [無參數 / 腳本參數 / frontend]
  │    └─ net.allenpixel.obfuscator.Lira
  │         └─ net.allenpixel.obfuscator.core.Engine        (位元組碼前端：GUI / CLI 腳本引擎)
  └─ [protect ...]
       └─ net.allenpixel.obfuscator.nativetool.Main         (VM / Native 後處理保護管線)
```

主要使用介面：
- **GUI**：無參數啟動 Swing 主視窗（`core/ui/`），提供設定精靈、類別檢視與除錯工具。
- **CLI（前端腳本）**：傳入腳本檔案執行 `Engine.executeScript`，支援 `-p`（僅解析）、`-v`（詳細輸出）、`-l`／`-tl`（日誌輸出）、`-de`/`-dte`/`-dpe`/`-dpo`（預設排除檔）、`-dd`（預設目錄）。
- **CLI（保護管線）**：透過 `protect` 子命令（或明確入口 `net.allenpixel.obfuscator.nativetool.Main`）對 JAR 套用 VM 虛擬化、Native 保護或兩者組合。
- **程式與建置整合**：提供 Ant 任務（`net.allenpixel.obfuscator.LiraTask`、`LiraPGTask`）及嵌入式 API（`core/engine/LiraApiBase`），並支援將 ProGuard 風格設定檔轉譯為 Lira 腳本。

## 2. 模組與套件分層

### 2.1 位元組碼混淆前端（`net.allenpixel.obfuscator.core.*`，Java 17）

| 套件 | 職責 | 核心類別 |
|------|------|----------|
| `core.classfile` | 內建 class 檔讀寫模型 | `ClassFileBase`、`ProgramClass`、`MethodInfo`、`FieldInfo`、`constpool/`、`attribute/` |
| `core.classfile.insn` | 指令物件模型與控制流分析 | `MethodBytecode`、`BasicBlock`、`MethodFlowAnalyzer` |
| `core.classfile.hierarchy` | Classpath 與繼承階層解析 | `LiraClasspath`（支援 JDK 9+ `jrt:/`）、`ClassPathResolver`、`ClassRepository`、`ClassResolver` |
| `core.engine` | 腳本調度與 Pass 排程 | `Engine`、`ObfuscationEngine`、`LiraApiBase` |
| `core.script` | 腳本前處理與語法解析 | `ScriptPreprocessor`、`LiraScriptParser`、`ast/` |
| `core.obfuscator.*` | 混淆與修剪 Pass | `rename/`、`flow/`、`string/`、`constants/`、`exceptions/`、`references/`、`parameters/`、`trim/`、`reflection/` |
| `core.archive` | 壓縮檔讀寫與 Manifest 處理 | `ClassArchiveSaver`、`ManifestHandler` |
| `core.changelog` | 變更對照表與反混淆工具 | `ChangeLogWriter`、`StackTraceTranslator`、`LiraStackTraceTranslate`、`LiraProGuardTranslate` |
| `core.xml` | XML 設定檔類別引用重寫 | 支援 web.xml、Spring、Hibernate、FXML 等引用同步 |
| `core.ui` | Swing 圖形介面 | `LiraMainWindow`、設定精靈與對話框 |
| `core.config` | 選項與等級定義 | `ObfuscateOptions`、`HiddenOptionFlags` |

### 2.2 VM 與 Native 保護管線（Java 17 主機工具）

| 套件 | 職責 | 核心類別 |
|------|------|----------|
| `vmtool` | 位元組碼提升、自訂 ISA 編碼與 stub 生成 | `Lifter`、`VmEncoder`、`VmRewriter`、`CodeRemapper`、`CodePoolGen`、`StubEmitter`、`TypedAdapterEmitter`、`BridgePlan` |
| `nativetool` | 保護請求編排、能力契約檢查與原生建置整合 | `Main`、`ProtectionProcessor`、`ProtectionRequest`、`ProtectionResult`、`Selection`、`CapabilityRejected` |

### 2.3 注入執行期與註解（Java 8 相容）

這兩組來源獨立以 `--release 8` 編譯，確保受保護的目標 JAR 能在 Java 8 至新版本 JVM 上一致運行：

- `src/main/java/net/allenpixel/obfuscator/annotation/`：`@Virtualize`、`@DoNotVirtualize`、`@LiraClassLevel`、`@LiraMethodLevel`、`FlowObfuscationPolicy`、`ExceptionObfuscationPolicy`。
- `src/main/loaderjava/net/allenpixel/obfuscator/vmrt/`：純 Java 8 暫存器 VM 執行期（`VM`、`Frame`、`FrameArena`、`Frames`、`Isa`、`Pool`、`ProgramState`、`RuntimeAbi`、`SiteSpec`、`AdapterEntry`、`Context`）。
- `src/main/loaderjava/net/allenpixel/obfuscator/nativeloader/`：Native 保護動態庫解密載入與註冊器（`NativeLoader`）。

## 3. 端對端保護流程

### 前端混淆階段
1. 建立 `LiraClasspath` 與 `ClassRepository`，解析目標與相依類別。
2. 經 `ScriptPreprocessor` 展開 `${property}` 後解析腳本語句。
3. `open` 載入輸入 JAR 內的所有 class 為 `ProgramClass`。
4. `trim` 沿引用圖執行可達性分析，移除未使用類別與成員。
5. `obfuscate` 依序執行：改名（類 → 方法 → 欄位）→ 流程與例外混淆 → 字串加密 → 整數／長整數常數加密 → 參考混淆 → 參數混淆 → 除錯資訊處理 → 重算 StackMapTable → 預驗證。
6. `saveAll` 輸出 JAR、變更對照表並同步 Manifest／Service／XML 引用。

### 後處理保護階段（`protect`）
1. 依白名單（`--vm-select` / `--select`，可搭配前端 `changeLogFileOut` 對照表解析原名）或註解（`--vm-annotation`）決定目標方法集合。
2. 逐方法執行能力檢查：無法安全轉換的指令或邊界條件（如 `invokedynamic`、`JSR/RET`、不支援的建構子或資源邊界）會回報明確的能力拒絕碼，不會靜默產出損壞位元組碼。
3. 依序套用 VM 轉換（產生 `CodePool`、加密指令流、stub 與執行期注入）與 Native 轉換（序列化、加密打包、原生編譯與載入器注入）。
4. 輸出最終受保護 JAR 與轉換收據報告。

## 4. Runtime 類別解析（JDK 9+）

`LiraClasspath.locateRuntimeClasses` 依序嘗試以下路徑取得標準函式庫類別：
1. 透過 `ClasspathClassLoader` 直接解析 `java/lang/Object`。
2. 檢查 classpath 中的 `lib/jrt-fs.jar` 並掛載對應 `jrt:/` 檔案系統。
3. 回退檢查傳統 JDK 的 `JAVA_HOME/lib/rt.jar` 或 `classes.zip`。
4. 直接掛載目前 JVM 的 `FileSystems.getFileSystem("jrt:/")`。

## 5. 建置與執行期設定

- **產品版本與中繼資料**：來自 `gradle.properties` 與 JAR Manifest，並由 `writeBuildProvenance` 寫入建置來源資訊（`nativetool/build-provenance.json`）。
- **設定鍵**：使用 `lira.properties` 與 `LIRA_*` 系統屬性／環境變數。
- **除錯與確定性開關**：`HiddenOptionFlags` 支援 `DETERMINISTIC_OUTPUT`（固定集合走訪順序以利輸出比對）、`PARSE_ONLY` 與 `DEBUG_REDIRECT_OUT` 等開發開關。
