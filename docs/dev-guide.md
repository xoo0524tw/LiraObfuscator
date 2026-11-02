# Lira 開發指南

## 環境

- JDK 17 用於工具建置、GUI、CLI 與 API／Ant 主機；工具編譯目標為 Java 17。注入 runtime 與註解另以 release 8 編譯，Java 8 輸出另由真實 Java 8 JVM 驗證。
- Gradle wrapper 8.14.5,不需另外安裝 Gradle。
- 選用檔案 `lib/lira-runtime.jar`、`lib/lira-residue.jar` 目前不存在,存在時會被併入 fat jar;編譯不依賴它們。

## 常用指令

```bash
./gradlew compileJava        # 快速編譯檢查
./gradlew jar                # 產出 build/libs/lira.jar
java -jar build/libs/lira.jar                # GUI
java -jar build/libs/lira.jar -v 腳本檔      # CLI
java -jar build/libs/lira.jar -p 腳本檔      # 只解析腳本
```

## 煙霧測試 SOP

用 `demo/SnakeGame.jar`(內含 jar-in-jar loader,共 14 個類別):

腳本 `build/smoke/smoke.lira`:

```
open        "demo/SnakeGame.jar";
trim        deleteSourceFileAttributes=true
            deleteAnnotationAttributes=true;
obfuscate   obfuscateFlow=light
            encryptStringLiterals=normal
            exceptionObfuscation=light
            lineNumbers=delete
            changeLogFileOut="build/smoke/change.log";
saveAll     archiveCompression=all "build/smoke/SnakeGame_lira.jar";
```

執行(在 repo 根目錄):

```bash
java -jar build/libs/lira.jar -l build/smoke/run.log -tl build/smoke/trim.log build/smoke/smoke.lira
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
- GUI 也內建 stack trace 翻譯器與 ProGuard mapping 轉換工具(`net.allenpixel.obfuscator.LiraStackTraceTranslate`、`LiraProGuardTranslate` 是獨立可執行主類別)。

## lira-native(JNIC 式原生轉換)與 lira-vm(VMP 式虛擬化)使用方式

Windows 的可重跑環境與正式效能測試見 [benchmark/README.md](../benchmark/README.md)。執行
`./scripts/setup-env.ps1` 可偵測本機 JDK 17、安裝經 SHA-256 驗證的 Zig 0.15.2，並建置 JMH。
新 PowerShell 工作階段用 `. ./scripts/environment.ps1` 啟用環境；`Invoke-LiraGradle` 使用 Gradle 8.14.5。
`./scripts/run-benchmarks.ps1 -Profile Full` 會測量五種模式，保留原始結果與配置量。

`lira-native` 是 Gradle 子專案,吃 Lira 的輸出 jar,提供兩條強保護後處理:**native 化**(JNIC 式)
與**虛擬化**(VMP 式暫存器機)。單一入口 `net.allenpixel.obfuscator.nativetool.Main`,可在同一次呼叫依序跑
vm → native 兩個 pass:

```bash
./gradlew :lira-native:jar    # 產出 lira-native/build/libs/lira-native.jar

# 純虛擬化(白名單;改名過的 jar 用 --vm-mapping 餵 Lira change log 解析原名)
java -cp lira-native/build/libs/lira-native.jar net.allenpixel.obfuscator.nativetool.Main \
     --in in.jar --out out.jar \
     --vm-select methods.txt [--vm-mapping change.log] [--vm-annotation net.allenpixel.obfuscator.annotation.Virtualize]

# 三層組合:Lira 混淆 → vm(3 法)→ native(3 法),一次完成
java -cp lira-native/build/libs/lira-native.jar net.allenpixel.obfuscator.nativetool.Main \
     --in obf.jar --out out.jar \
     --vm-select vm.txt --vm-mapping change.log \
     --select nat.txt --mapping change.log --targets windows-x64 --cc <zig.exe 路徑>

# 建議清單(不輸出 jar):--vm-suggest [--vm-annotation ...]
```

- **選取**:`--vm-select` 檔案格式 `Class#name#desc`(原名,經 mapping 解析);`--vm-annotation`
  掃 `@net.allenpixel.obfuscator.annotation.Virtualize`(類級=全方法)與方法級 `@DoNotVirtualize` 否決;
  自動啟發式只產生建議清單,不自動套用。
- **Phase 3 效能與防護開關**:`--vm-no-shuffle`(關基本塊重排)、`--vm-no-fold`(關立即值折疊)、
  `--vm-nativeize-runtime`(VM 執行期類別自身進 DLL——隱藏解譯器 bytecode 的保護選項,預設關)。
  完整性抽檢與每方法暫存器編號隨機化恆開(成本近零)。回傳路徑零裝箱(primitive 走原始位元槽)。
- **lira-vm 原理**:JVM 棧式 bytecode → 自訂暫存器 ISA(每 build 隨機 opcode 重排);程式流
  keystream 加密 + char-pair 打包存進 CodePool 類別;執行期純 Java 8(零裝箱、大 switch 分派);
  每指令明文消失、跳轉全用虛擬 pc;建構子經 Unsafe.allocateInstance + 真建構子;super 呼叫經
  自動產生的橋接方法;執行期類別套件/名稱每 build 隨機化。
- **限制(v1)**:invokedynamic/JSR/RET 方法留 Java(自動降級,永不失敗;注意 Java 9+ 目標的
  字串串接會編成 indy——release 8 目標走 StringBuilder 鏈,可正常虛擬化);`<init>`/`<clinit>`
  不轉;ldc MethodHandle/MethodType 留 Java;巨串常數(>60KB)留 Java。虛擬化方法慢 10~百倍,
  **勿用於熱迴圈**,主標的為授權驗證類小方法。
- **synchronized 方法可虛擬化**:stub 保留 synchronized 旗標,monitor 由 JVM 進入 stub 時取得,
  解譯全程在 monitor 內;方法「內部」的 synchronized 區塊由 VM 以 ReentrantLock 模擬(異常路徑
  會排空未釋放的鎖)。白名單條目匹配不到任何方法時建置直接失敗(內部類用 `$` 二元名)。
- **lira-native 原理**(JNIC):方法體序列化 + CP 重映射 → keystream 加密 → zig/cl.exe 編譯共用 C
  直譯器為 DLL → KBNL blob 打包 → clinit 重建 + NativeLoader 注入;改名後註冊,故必須在 Lira 之後跑。
- **測試素材**:`differential/testapp/`；歷史 24 條輸出與三種管線的結果保留，現行合併工具資格另以新矩陣判定。原先涵蓋純 vm、註解模式、
  Lira→vm→native 三層。微基準輸出在 stderr(`PERF vm=...ns plain=...ns`)。

## 更名/品牌修改注意事項

1. **public class 檔名必須與類別名一致**——批次改名時用 `git mv` 同步。
2. **反射入口**：`LiraUtils.getEngineClassName()` 由 `Engine.class.getName()` 取得名稱；調整入口時同步驗證 CLI 與嵌入 API。
3. **字串形式的類名引用**:grep `net.allenpixel.obfuscator`(含 `/` 與 `.` 兩種形式)清查,特別注意反射與資源路徑(`net/allenpixel/obfuscator/000.html` 等)。
4. **runtime 資源**：Native／VM 的 loader class 打包路徑與注入描述必須同步；舊二進位範本僅保留於歷史目錄，不作執行期輸入。
5. IDEA:Gradle 專案名在 `settings.gradle`(`rootProject.name='lira'`),同步後模組會自動叫 lira;run configuration 在 `.idea/runConfigurations/start.xml`(跑 `runJar` task)。

## 收尾清單(可擇期)

- 歷史工具、時間表、範本及原操作文件保留在歷史／證據目錄，不修改其既有身分。
- 現行驗證與凍結產物方式見 `docs/Lira-Rebrand/VERIFICATION.md`；未驗證項目依進度文件記錄。
