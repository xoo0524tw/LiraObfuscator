# Lira 架構地圖

正式套件基底為 `net.allenpixel.obfuscator`。舊架構與遷移來源保留在 `docs/history/pre-lira/`，不隨新產品發行。

## 1. 啟動鏈

```
java -jar lira.jar
  └─ net.allenpixel.obfuscator.Lira                (薄殼啟動器,manifest Main-Class)
      └─ LiraUtils.getEngineClassName()（使用 Engine.class 取得類名）
          └─ net.allenpixel.obfuscator.core.Engine  (真正的總指揮,建構子簽名 (String[], ObservableHolder))
```

三種使用方式:
- **GUI**:不帶參數 → Swing 主視窗(`core/ui/`),含精靈、類別編輯器、內建說明頁(資源 `net/allenpixel/obfuscator/000.html` ~ 047.html)。
- **CLI**:帶腳本檔 → `Engine.executeScript`(Engine.java,約 1216 行起)。選項:`-p` 只解析、`-v` 詳細、`-l`/`-tl` 指定日誌、`-de/-dte/-dpe/-dpo` 指定預設排除檔、`-dd` 預設目錄。
- **嵌入**:Ant 任務 `net.allenpixel.obfuscator.LiraTask`(根目錄),或程式 API `core/engine/LiraApiBase`(`run` / `runWithProperties` / `runWithHashtable`)。也支援把 ProGuard 風格設定檔自動轉成 Lira 腳本。

## 2. 套件地圖(net.allenpixel.obfuscator.core.*)

| 套件 | 職責 | 關鍵類別 |
|------|------|----------|
| `core.classfile` | 自家 class 檔模型(不用 ASM/BCEL) | `ClassFileBase`(版本判斷,支援到新版 class 檔)、`ProgramClass`(約 6700 行的可變類別模型)、`MethodInfo`/`FieldInfo`、`constpool/`、`attribute/` |
| `core.classfile.insn` | 指令物件模型與資料流 | `MethodBytecode`、`BasicBlock`、`MethodFlowAnalyzer`、`planFlowObfuscationJumps` |
| `core.classfile.hierarchy` | 類別路徑與儲存庫 | `LiraClasspath`(支援 JDK9+ 的 jrt 檔案系統)、`ClassPathResolver`、`ClassRepository`(載入/修剪/儲存)、`ClassResolver` |
| `core.engine` | 總指揮與 pass 排程 | `Engine`（腳本執行）、`ObfuscationEngine`（改名→流程→加密→…的排程）、`LiraApiBase` |
| `core.script` | 腳本前處理與解析 | `ScriptPreprocessor`、JavaCC 產生的 `LiraScriptParser`、`ast/` |
| `core.obfuscator.*` | 各混淆變換 | `rename/`、`flow/`、`string/`、`constants/`、`exceptions/`、`references/`、`parameters/`、`trim/`、`reflection/`(詳見 passes.md) |
| `core.archive` | jar/zip/war/ear 讀寫 | `ClassArchiveSaver`、`ManifestHandler`(保留 premain 等 agent 條目)、嵌套 jar、JarIndex |
| `core.changelog` | 對照表與反混淆支援 | `ChangeLogWriter`、`StackTraceTranslator`、ProGuard mapping 互轉(`net.allenpixel.obfuscator.LiraStackTraceTranslate`、`LiraProGuardTranslate`) |
| `core.xml` | XML 資源重寫 | web.xml/Spring/Hibernate/FXML/AndroidManifest 內的類別引用更新 |
| `core.ui` | Swing GUI | `LiraMainWindow`、wizard、dialog |
| `core.config` | 開關與等級定義 | `HiddenOptionFlags`(隱藏除錯開關)、`ObfuscateOptions`(等級表) |

## 3. 一次混淆的完整流程

1. 建 `LiraClasspath`(java.class.path + 腳本 classpath),找 runtime 類別(JDK9+ 走 jrt:/,見 §6),建 `ClassRepository`。
2. 腳本前處理(`ScriptPreprocessor`:屬性取代)→ JavaCC 解析 → 依序執行語句。
3. `open`:解析 jar 內所有 class 成 `ProgramClass`。
4. `trim`:`TrimProcessor` 沿引用關係做可達性分析,移除未使用成員(有序列化/RMI 保護名單)。
5. `obfuscate`:`ObfuscationEngine` 依固定順序跑 pass(改名類→方法→欄位 → 流程+例外 → 字串加密 → 整數/長整數 → 參考混淆 → 參數混淆 → 行號/區域變數 → **重算 stack map** → preverify)。
6. `saveAll`:寫 jar + changelog,重寫 manifest / META-INF/services / XML 資源內的改名引用。

## 4. 腳本系統

- 純文字語句,分號結尾,`key=value` 參數,`//` 與 `/* */` 註解,支援 `${property}` 取代。
- 主要語句:`classpath`、`open`、`trim`、`exclude/trimExclude/…Exclude`、`obfuscate`、`saveAll`、`fixedClasses`、`groupings`、`accessedByReflection`、`removeMethodCalls`、`print`、`execute`、各種 `reset*`。
- `obfuscate` 的完整參數清單見 `docs/passes.md`。

## 5. 隱藏機制(改這些之前必讀)

- **啟動入口**：反射入口由 `Engine.class.getName()` 提供，不依賴編碼後的類名。
- **產品資料**：CLI 與 About 共用 `ProductInfo`；版本來自 Gradle 產生的 JAR manifest。工具無授權期限、評估版資料或授權時間戳檢查。
- **類別讀取**：直接讀取 classpath 中的類別；舊範本與時間表只作歷史資料，不進 JAR。輸入重複類別的 digest 檢查及輸出 verifier 繼續保留。
- **設定**：`lira.properties` 與 `LIRA_*` 系統屬性使用明確鍵名；新設定不回查舊名稱或套件別名。
- **CANARY/除錯開關**:`HiddenOptionFlags`:`DETERMINISTIC_OUTPUT`(HashMap→LinkedHashMap,重現輸出順序)、`PARSE_ONLY`、`DEBUG_REDIRECT_OUT`、`TEST_JVM_VERSION`、`PROGUARD_STYLE` 等。

## 6. Runtime 類別解析(JDK 9+ 重點)

`LiraClasspath.locateRuntimeClasses` 的順序:
1. 用 `ClasspathClassLoader` 直接載 `java/lang/Object`(走 JVM 自己的 classloader)。
2. 失敗則看 classpath 中是否有 `lib/jrt-fs.jar`(由此反推 java.home)開 jrt 檔案系統。
3. 再退回 `findRuntimeLibrary()`:找 `JAVA_HOME/lib/rt.jar` 或 `classes.zip`(舊 JDK)。
4. 最後 `FileSystems.getFileSystem("jrt:/")`(在本機 JDK 17 上實測走這條,日誌顯示 `Using "jrt:/" as path to java.lang.Object`)。
