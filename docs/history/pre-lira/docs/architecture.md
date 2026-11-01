# Facet 架構地圖

> 更名對照:原名 `com.zelix` → `net.allenpixel`;`klassmaster` 子套件 → `core`;主類別 `KlassMaster` → `Engine`;所有 `Zkm*`/`ZKM*` 前綴 → `Facet*`。

## 1. 啟動鏈

```
java -jar facet.jar
  └─ net.allenpixel.Facet                (薄殼啟動器,manifest Main-Class)
      └─ FacetUtils.decodeHiddenString() (XOR 解碼,見 §5)
          └─ net.allenpixel.core.Engine  (真正的總指揮,建構子簽名 (String[], ObservableHolder))
```

三種使用方式:
- **GUI**:不帶參數 → Swing 主視窗(`core/ui/`),含精靈、類別編輯器、內建說明頁(資源 `net/allenpixel/000.html` ~ 047.html)。
- **CLI**:帶腳本檔 → `Engine.executeScript`(Engine.java,約 1216 行起)。選項:`-p` 只解析、`-v` 詳細、`-l`/`-tl` 指定日誌、`-de/-dte/-dpe/-dpo` 指定預設排除檔、`-dd` 預設目錄。
- **嵌入**:Ant 任務 `net.allenpixel.FacetTask`(根目錄),或程式 API `core/engine/FacetApiBase`(`run` / `runWithProperties` / `runWithHashtable`)。也支援把 ProGuard 風格設定檔自動轉成 Facet 腳本。

## 2. 套件地圖(net.allenpixel.core.*)

| 套件 | 職責 | 關鍵類別 |
|------|------|----------|
| `core.classfile` | 自家 class 檔模型(不用 ASM/BCEL) | `ClassFileBase`(版本判斷,支援到新版 class 檔)、`ProgramClass`(約 6700 行的可變類別模型)、`MethodInfo`/`FieldInfo`、`constpool/`、`attribute/` |
| `core.classfile.insn` | 指令物件模型與資料流 | `MethodBytecode`、`BasicBlock`、`MethodFlowAnalyzer`、`planFlowObfuscationJumps` |
| `core.classfile.hierarchy` | 類別路徑與儲存庫 | `FacetClasspath`(支援 JDK9+ 的 jrt 檔案系統)、`ClassPathResolver`、`ClassRepository`(載入/修剪/儲存)、`ClassResolver` |
| `core.engine` | 總指揮與 pass 排程 | `Engine`(腳本執行、授權)、`ObfuscationEngine`(改名→流程→加密→…的排程)、`FacetApiBase` |
| `core.script` | 腳本前處理與解析 | `ScriptPreprocessor`、JavaCC 產生的 `FacetScriptParser`、`ast/` |
| `core.obfuscator.*` | 各混淆變換 | `rename/`、`flow/`、`string/`、`constants/`、`exceptions/`、`references/`、`parameters/`、`trim/`、`reflection/`(詳見 passes.md) |
| `core.archive` | jar/zip/war/ear 讀寫 | `ClassArchiveSaver`、`ManifestHandler`(保留 premain 等 agent 條目)、嵌套 jar、JarIndex |
| `core.changelog` | 對照表與反混淆支援 | `ChangeLogWriter`、`StackTraceTranslator`、ProGuard mapping 互轉(`net.allenpixel.FacetStackTraceTranslate`、`FacetProGuardTranslate`) |
| `core.license` | 授權(已中和) | `LicenseDetails`;`isPermanentLicense` 恆回 true(Engine.java、ObfuscationEngine.java、ClassRepository.java 三處) |
| `core.xml` | XML 資源重寫 | web.xml/Spring/Hibernate/FXML/AndroidManifest 內的類別引用更新 |
| `core.ui` | Swing GUI | `FacetMainWindow`、wizard、dialog |
| `core.config` | 開關與等級定義 | `HiddenOptionFlags`(隱藏除錯開關)、`ObfuscateOptions`(等級表) |

## 3. 一次混淆的完整流程

1. 建 `FacetClasspath`(java.class.path + 腳本 classpath),找 runtime 類別(JDK9+ 走 jrt:/,見 §6),建 `ClassRepository`。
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

- **隱藏主類別字串**:`FacetUtils.decodeHiddenString()`(core/util/FacetUtils.java 約 1817 行)把寫死的字串與 `"java/lang/Object"` 做 XOR,解出 `net.allenpixel.core.Engine`。**若再次改主類別名,必須用同一演算法重新編碼該字串**:key 索引規則為 `i < key.length()-1 ? key[i] : key[i % key.length]`,逐字元 `(byte)異或`。
- **授權**:Engine extends LicenseDetails,寫死 "unlimited/dev";`__evaluation_license_marker__` 決定評估/正式模式(現為永久)。授權檢查還會比對 classpath 內 jar 的時間戳——`build.gradle` 尾端 `jar.doLast` 會用根目錄 `entry-times.tsv` 把輸出 jar 的時間戳改回原值(歷史遺產,現已無實質作用,可考慮移除)。
- **防竄改範本**:`src/main/resources/facet-templates/` 內有原始 class 的乾淨副本(二進位,勿動);`ClassPathResolver.templateEntry` 載入自己類別時優先取範本,取不到就退回 live class(所以更名後行為不變)。
- **CANARY/除錯開關**:`HiddenOptionFlags`:`DETERMINISTIC_OUTPUT`(HashMap→LinkedHashMap,重現輸出順序)、`PARSE_ONLY`、`DEBUG_REDIRECT_OUT`、`TEST_JVM_VERSION`、`PROGUARD_STYLE` 等。

## 6. Runtime 類別解析(JDK 9+ 重點)

`FacetClasspath.locateRuntimeClasses` 的順序:
1. 用 `ClasspathClassLoader` 直接載 `java/lang/Object`(走 JVM 自己的 classloader)。
2. 失敗則看 classpath 中是否有 `lib/jrt-fs.jar`(由此反推 java.home)開 jrt 檔案系統。
3. 再退回 `findRuntimeLibrary()`:找 `JAVA_HOME/lib/rt.jar` 或 `classes.zip`(舊 JDK)。
4. 最後 `FileSystems.getFileSystem("jrt:/")`(在本機 JDK 17 上實測走這條,日誌顯示 `Using "jrt:/" as path to java.lang.Object`)。
