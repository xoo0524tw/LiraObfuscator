# Facet 開發指南

## 環境

- JDK 17+(實測 17.0.12 可正常執行;Gradle daemon 亦跑在同一 JDK)。編譯目標為 Java 8(`options.release = 8`)。
- Gradle wrapper 8.14.5,不需另外安裝 Gradle。
- 選用檔案 `lib/facet-runtime.jar`、`lib/facet-residue.jar` 目前不存在,存在時會被併入 fat jar;編譯不依賴它們。

## 常用指令

```bash
./gradlew compileJava        # 快速編譯檢查
./gradlew jar                # 產出 build/libs/facet.jar(含時間戳重寫步驟)
java -jar build/libs/facet.jar                # GUI
java -jar build/libs/facet.jar -v 腳本檔      # CLI
java -jar build/libs/facet.jar -p 腳本檔      # 只解析腳本
```

## 煙霧測試 SOP

用 `demo/SnakeGame.jar`(內含 jar-in-jar loader,共 14 個類別):

腳本 `build/smoke/smoke.facet`:

```
open        "demo/SnakeGame.jar";
trim        deleteSourceFileAttributes=true
            deleteAnnotationAttributes=true;
obfuscate   obfuscateFlow=light
            encryptStringLiterals=normal
            exceptionObfuscation=light
            lineNumbers=delete
            changeLogFileOut="build/smoke/change.log";
saveAll     archiveCompression=all "build/smoke/SnakeGame_facet.jar";
```

執行(在 repo 根目錄):

```bash
java -jar build/libs/facet.jar -l build/smoke/run.log -tl build/smoke/trim.log build/smoke/smoke.facet
```

通過標準:`Terminating normally`、產出 jar(類別已改名)與 changelog。改完任何 pass 程式碼後建議跑一次,並可用 `demo/original-zkm27-obf-demo/` 與 `demo/open-zkm27-obf-demo/` 的 A/B 對照組比對輸出行為。

### 目前實測結果(2026-09-28,JDK 17)

- `obfuscateFlow=none` 與 `light`:完整通過,輸出正常。
- `normal`:在 `Window.class` 的方法上觸發 **Stack mismatch** 致命錯誤 —— 這是重建版流程分析器對古董位元組碼(SnakeGame 無 stack map frames)的**既有 bug,與更名無關**。對現代位元組碼(Tenacity)待驗證。重現:`obfuscateFlow=normal` 即可。
- trim 階段的 13 個 javax.*(xml.bind/persistence/ejb)錯誤:**無害雜訊**——內建預設排除規則引用的 JavaEE 註解在 JDK 11+ 已移除。想消掉可提供自訂 `-de` 預設排除檔。

## 腳本語法重點

- 一句一分號;`key=value`;延續行用縮進;支援 `${property}`;字串可用雙引號。
- 排除語句的樣式語法:`public *.^* com.example.*`(`^` 表示「含子類別」之類的深度修飾,詳見 GUI 內建說明頁 000-047.html)。
- `obfuscate` 常用參數:`obfuscateFlow`、`exceptionObfuscation`、`encryptStringLiterals`、`encryptIntegerConstants`、`encryptLongConstants`、`obfuscateReferences`、`methodParameterChanges`、`changeLogFileIn/Out`、`lineNumbers`、`localVariables`、`methodParameters`、`newNamesPrefix`、`newNameCharacters`、`collapsePackagesWithDefault`、`autoReflectionHandling`。
- 混淆外部函式庫類專案(如遊戲客戶端)時:把反射接觸面用 `exclude` 保護、序列化類別加 `existingSerializedClasses`、反射字串靠 `autoReflectionHandling=auto` 兜底。

## 除錯

- 日誌:`-l`/`-tl`;詳細模式 `-v` 會列出 obfuscate 的完整參數表(排錯時非常有用)。
- `HiddenOptionFlags`(`core/config/HiddenOptionFlags.java`)有多個隱藏開關:`PARSE_ONLY`、`DEBUG_REDIRECT_OUT`(把 stdout 導到檔案)、`DETERMINISTIC_OUTPUT`(輸出順序確定化,利於 diff)、`SHOW_EXPIRY_ERROR_CODES`。
- GUI 也內建 stack trace 翻譯器與 ProGuard mapping 轉換工具(`net.allenpixel.FacetStackTraceTranslate`、`FacetProGuardTranslate` 是獨立可執行主類別)。

## 更名/品牌修改注意事項

1. **public class 檔名必須與類別名一致**——批次改名時用 `git mv` 同步。
2. **隱藏主類別字串**:見 architecture.md §5,改 `net.allenpixel.core.Engine` 名稱時必須重編碼 `FacetUtils.decodeHiddenString` 內的字串。
3. **字串形式的類名引用**:grep `net.allenpixel`(含 `/` 與 `.` 兩種形式)清查,特別注意反射與資源路徑(`net/allenpixel/000.html` 等)。
4. **facet-templates/**:二進位範本勿 sed;目錄名與程式內字串要同步改。
5. IDEA:Gradle 專案名在 `settings.gradle`(`rootProject.name='facet'`),同步後模組會自動叫 facet;run configuration 在 `.idea/runConfigurations/start.xml`(跑 `runJar` task)。

## 收尾清單(可擇期)

- 根目錄 `ZKM_log.txt`、`ZKM_WarningLog.txt`、`ZKM_LoadLog.txt` 是舊版執行紀錄,可刪。
- `build.gradle` 尾端 entry-times.tsv 時間戳重寫步驟已無實質作用,可移除。
- `demo/` 內的檔名(ZKM27-eval.jar 等)是歷史對照組,保留供驗證;若要改名記得同步文件。
- `entry-times.tsv`(1617 行)僅服務上述時間戳步驟。
