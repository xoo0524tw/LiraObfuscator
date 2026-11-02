# Lira 模組合併計畫

日期：2026-11-02。狀態：planned，尚未實作。規劃基線為 `39cf1935f510733e98afbf416180c0d125a37216`；規劃分支為 `codex/lira-module-merge-plan`，實作建議另開 `codex/lira-module-merge`。

使用者要求將 `lira-native` 併入主程式碼，並已確認工具統一使用 JDK 17。產出的 Java 8 程式、注入 runtime 與供使用者引用的註解繼續維持 Java 8 相容。本文提出的 CLI 與後續整合方式屬設計建議。

## 1. 交付目標

根模組 `lira` 負責前端、VM／Native 後處理、註解、runtime 資源及全部必要驗證，正式工具只產出 `build/libs/lira.jar`。`settings.gradle` 移除 `include 'lira-native'`；`benchmark` 保持獨立，避免把 JMH harness 納入正式工具。

合併後仍保留 `core`、`nativetool`、`vmtool`、`vmrt`、`nativeloader` 的套件分工。本輪處理原始碼、建置、封裝、工具入口與消費端遷移；前端與後端各自的 classfile 模型沿用現況。共用模型、改寫 VM 指令集及效能最佳化另外規劃，讓搬移的回歸可以獨立判讀。

預計的使用方式如下，這些命令尚未實作。

```powershell
# 現有 GUI／前端腳本入口。
java -jar build/libs/lira.jar
java -jar build/libs/lira.jar project.lira

# 新增 protect 子命令，接受目前後端的選取、政策及編譯選項。
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --vm-select vm.txt
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --select native.txt

# 自動化以明確類別啟動，避免依賴 JAR 的預設 Main-Class。
java -cp build/libs/lira.jar net.allenpixel.obfuscator.nativetool.Main --help
```

`protect` 的輸入仍是待保護的 JAR，沿用現行後端 VM → Native 的順序。單次呼叫同時執行 `.lira` 腳本與後處理、GUI 的 VM／Native 設定面板，列為後續整合階段；模組合併驗收不依賴這兩項完成。

## 2. 已觀察的現況

| 位置 | 現況與合併影響 |
| --- | --- |
| `build.gradle` | 前端以 release 8 編譯，預設入口為 `net.allenpixel.obfuscator.Lira`；對全部 JavaCompile 設 release 8 的規則必須改為逐 task 設定。 |
| `lira-native/build.gradle` | 工具目標 Java 17；`compileLoader` 以 release 8 編譯，輸出同時放在 JAR 根目錄與注入資源目錄。內含 ASM 相依、provenance 與多個必要驗證 task。 |
| `lira-native/src/main` | 檔案清點為 36 個工具來源、12 個 runtime 來源、2 個 C／header 資源；`src/test` 為 14 個檔案。搬移前仍須重新核對清單及 hash。 |
| `src/main/java/.../annotation` | 6 個註解／列舉來源僅匯入 JDK annotation 型別，可另以 release 8 編譯後放入同一 JAR。 |
| `nativetool.Main` | 已處理 VM → Native、選取與 mapping、政策／報告、candidate 驗證及原子發布；Native identity 使用工具自身 JAR 的 SHA-256。 |
| `VmRewriter.runtimeClasses()` 與 `Main.loaderClasses()` | 以自身 CodeSource 開啟 JAR，讀取 `vmrt/loader-classes/` 與 `nativetool/loader-classes/`；合併後必須從封裝 JAR 驗證。 |
| `scripts/differential-check.py` | 使用 `java -jar TOOL_JAR --in ...`，不能只將路徑改成新的前端預設入口。 |
| `scripts/check-branding.py` | 預期前、後端各有不同 Main-Class；須改成單一 manifest 加兩種功能入口驗證。 |
| `tool-layout.json` | 前後端路徑已集中管理，可讓兩者同時指向 `build/libs/lira.jar`。 |
| `scripts/p2_benchmark_common.py`、`scripts/run-benchmarks.ps1` | 來源快照仍包含舊模組路徑；只搬檔會漏記新位置的工具來源。 |

本次依相對檔名比對主 Java 來源、resources 與 test 路徑，未發現兩邊同路徑檔案；這項清點不涵蓋相依 JAR 展開後的 class／資源衝突。

結構查詢使用本專案圖譜。coverage 查核顯示相關檔案為 `metadata_changed`，部分 Gradle 與 PowerShell 有解析缺口；關鍵入口、資源方法、建置設定與缺口行已補讀本機來源。圖譜只協助定位，本文不以呼叫圖的零 caller 推論沒有使用者，也不以同名方法邊推論真實依賴。

## 3. 目錄與編譯安排

```text
src/
  main/
    java/net/allenpixel/obfuscator/
      Lira.java
      annotation/                  # 原位置，另由 release-8 task 編譯
      core/                        # 原前端
      nativetool/                  # 從子模組搬入
      vmtool/                      # 從子模組搬入
    loaderjava/net/allenpixel/obfuscator/
      vmrt/                        # 從子模組搬入，release 8
      nativeloader/                # 從子模組搬入，release 8
    resources/
      ...                          # 現有前端資源
      nativetool/jnic_interp.c
      nativetool/jnic_interp.h
  test/
    java/                          # 搬入後端與 runtime checks
    c/                             # 搬入 JNI reference checks
benchmark/                         # 保留獨立模組
```

| 編譯工作 | 目標 | 要求 |
| --- | --- | --- |
| `compileJava`、一般 `compileTestJava` | release 17 | 工具主體及一般工具測試。 |
| `compileAnnotationsJava8`（新增） | release 8 | 只編譯 `annotation/**`；從 `compileJava` 排除相同來源，避免重複定義。 |
| `compileLoader` | release 8 | 沿用獨立來源與輸出；禁止以主程式 output 代替注入 runtime。 |
| `compileRuntimeChecksJava8` | release 8 | 僅依賴 release-8 runtime output，以真實 Java 8 執行。 |

主工具的編譯及執行 classpath 加入註解與 loader output，JAR 亦明確包含這兩份 output。只設定通用 encoding，不對全部 JavaCompile 統一指定 release。建置編譯器固定使用 JDK 17，避免本機預設 JDK 改變工具目標與 provenance。

正式 JAR 同時保留以下位置。

- 工具 class、release-8 註解與 runtime class 位於各自的套件根路徑。
- `vmrt/loader-classes/net/allenpixel/obfuscator/vmrt/**`。
- `nativetool/loader-classes/net/allenpixel/obfuscator/nativeloader/**`。
- `nativetool/jnic_interp.c`、`nativetool/jnic_interp.h`。
- `nativetool/build-provenance.json`，先保留既有讀取入口。

runtime 在根路徑與資源目錄的兩份 class，必須逐 entry 比對內容相同，class major 均為 52。註解亦為 major 52；Java 8 fixture 轉換後的自有輸出不得混入 major 61 的工具 class。

主 JAR 合入現有 ASM 相依，清點 Ant、WTK stubs 與可選 `lira-runtime.jar`／`lira-residue.jar` 的既有打包行為。產出重複 entry 清單，逐項決定保留、合併或拒絕；不能靠 `DuplicatesStrategy.EXCLUDE` 靜默遮蔽不同內容。保留必要第三方授權與 service 資源，排除失效簽章及空目錄。

## 4. 入口與處理介面

Manifest 保持 `net.allenpixel.obfuscator.Lira`。新增子命令判斷只消費確切的第一個 `protect` token，其他參數沿用前端解析，並涵蓋腳本檔名與子命令衝突的測試及明確前端用法。

第一個可驗收版本可由新入口直接轉交現有 `nativetool.Main`。接著把其流程抽到具體的 `ProtectionProcessor.process(request)`，讓 CLI 的解析／退出碼與轉換流程分開；回傳結果包含實際輸出、報告及工作目錄，失敗保留原 capability code、原因與原子發布保證。無須先建立多層 Backend interface 或重寫現有 emitter。

現有 `nativetool.Main` 留作明確類別入口，由它與 `protect` 共用處理流程。自動化統一使用 `java -cp <frozen-tool.jar> net.allenpixel.obfuscator.nativetool.Main ...`，可同時呼叫現行雙 JAR 基線與合併 JAR，不靠檔名猜測 CLI 協定。

工具執行環境改為 JDK 17，包含 CLI、GUI、API 及 Ant 所在 JVM。Java 8 相容承諾適用於使用者輸出、註解及注入 runtime；API／Ant 的 Java 8 主機使用方式需在遷移說明明列。參數註解測試目前已用 `compiler-home` 執行工具，Java 8 僅執行 payload，這支腳本不需為此次升級改啟動 JVM。

## 5. 工具、驗證與證據遷移

`tool-layout.json` 的 frontend、backend 同時指向 `build/libs/lira.jar`。既有 `LIRA_FRONTEND_JAR`／`LIRA_BACKEND_JAR` 保留各角色覆寫，供舊基線比對與回滾；正式合併資格的兩個角色必須綁定同一份新工具 hash。

在 Python 的集中工具入口補上明確後端命令組裝，PowerShell 採相同規則。逐一盤點並更新下列使用方式，不能只改預設 JAR 路徑。

- 所有以 `-jar` 呼叫後端的差分、產品、benchmark 及獨立檢查腳本。
- `:lira-native:*` Gradle 路徑，包含 setup／benchmark scripts 與現行操作文件。
- `check-native-reference-table.py` 的 C、header、test C 來源位置。
- benchmark source snapshot 與 provenance 的來源根目錄、root build、settings、版本與相依 hash。
- branding 的單一 manifest、版本、套件、runtime 資源與兩種入口檢查。
- 前後端 freeze task 的共用工具身分，及所有依賴凍結工具的 check task。

將後端各必要驗證 task 搬到根模組，保留原本依賴、選取、拒絕案例與 Java 8 checks。以目前 task graph 及既有 28 項必要檢查收據作遷移對照，確認每項都有對應的新 task 與實際結果；最後依合併版本的 task graph 計數，不把舊的 28 當成永久固定總數。

先保留目前 run schema 與 `inputs/lira-native.jar` 等證據內部檔名慣例，讓既有 reader 能讀取以新工具產生的新 run；收據明列其實際來源為凍結 `lira.jar`。若要調整 evidence schema／檔名，另做版本化遷移。模式名稱與訊息如 `lira-native` 亦不應因模組移除就全部字串取代。

`writeBuildProvenance` 改記完整工具來源：前端、註解、VM／Native、loader、C／header、建置與相依。維持每次執行改變工具身分的現有認知；正式矩陣只用一次建置後的凍結副本，檢查前後核對 hash。

Native `--merge` 產物 identity 包含整個工具 JAR hash；合併後不能沿用舊 Native work 目錄產物。舊 hash 不符須繼續拒絕，改用新工具重建並分開保存。`lira-native/build/` 的 ignored 工作產物須先清點備份；搬來源不代表可以刪除其唯一副本。

## 6. 實作階段與退出條件

| 階段 | 變更 | 可驗收的退出條件 |
| --- | --- | --- |
| M0 基線 | 確認乾淨來源、獨立實作分支、凍結已驗證雙 JAR、依賴與舊工作產物清單。 | 舊前後端、來源與產品 rollback 身分可核對；不使用已知漂移的工作用前端 JAR 代替正式凍結基線。 |
| M1 搬移與建置 | 以 Git 可追蹤的搬移將來源／資源／測試併入根目錄；合入建置 task、相依及兩種編譯目標，移除子模組 include。 | 單一 JAR 可建置；舊前端與明確後端類別入口可用；runtime／annotation major 與資源 hash 檢查通過。 |
| M2 入口與工具遷移 | 新增 `protect`；集中後端命令、路徑及 freeze；調整必要 checks、branding、快照與現行文件。 | 從全新輸出目錄執行根 `check`；必要 task 對照無漏項，工具未被驗證過程重建；主要命令不再依賴子模組路徑。 |
| M3 處理介面 | 抽出後端 request／result 與 `ProtectionProcessor`，保留 CLI 入口作 adapter。 | 兩種入口對相同 request 的選取、capability、失敗及輸出行為一致；重跑相關交易與拒絕測試。 |
| M4 功能資格 | 使用最終乾淨提交的新凍結工具，執行雙 JDK 與三模式、前端／GUI／API／Ant 及打包驗證。 | 每個 planned cell 有實際結果或明確能力拒絕，無不明缺漏；新工具可獨立追溯。 |
| M5 消費端與交付 | Tenacity 等消費端另分支更新單一工具路徑與 hash 鎖，驗證實際建置、場景及回滾。 | 整包、mapping、觀察器與工具配對完成驗收；交付限定報告與回復步驟。 |

每階段拆成可辨識的 commit；搬移、CLI、驗證工具與語意修正分開。M1／M2 可使用中途工具做開發檢查，正式資格須等 M3 最終工具身分固定後重新執行，不把中途結果轉授新 JAR。

後續若要整合完整前端 → VM → Native pipeline，從 M3 的處理介面接入。先固定多輸出 JAR、mapping 配對、政策綁定、前端退出行為、取消與失敗復原契約，再接 GUI；此項另列計畫與驗收，不在搬移時修改龐大的前端引擎。

## 7. 驗收範圍

合併實作預計使用以下建置入口；尚未執行，且現行版本仍需原本的子模組命令。

```powershell
. ./scripts/environment.ps1
Invoke-LiraGradle :jar --no-daemon --rerun-tasks
Invoke-LiraGradle :check --no-daemon '-Pp2Java8=C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe'
```

正式資格 runner 必須能接收已凍結工具，避免上述 aggregate 的相依 jar／provenance task 重新產生另一份身分。實作時提供一次 freeze 的共享 task 或明確的 frozen-tool 選項，記錄實際 task graph。

| 驗證面向 | 必測內容 |
| --- | --- |
| 封裝 | 單一 manifest、版本、兩入口、全部必要資源、重複 entry、註解與 runtime major、根路徑／注入副本一致。 |
| 前端 | none／light、parse-only、新設定、改名 JAR、參數註解序列／平行、mapping 工具、GUI／About、API／Ant 在 JDK 17 主機執行；輸出在 JDK 8／17 比對 plain。 |
| 後端 | 全部現有 contracts、loader context、reference table、candidate 原子發布與失敗不覆寫、報告與政策拒絕。 |
| 差分 | 至少維持目前 50 fixtures × vm／native／vm-native，fresh／arena 分開；另覆蓋既有 invoke／field 選項。使用相同 fixture／selection／seed 對照舊凍結工具。 |
| Java 8 | replay、`-Xverify:all`、runtime checks、用真實 Java 8 javac 引用註解編譯；版本訊息差異沿用獨立 oracle，保存原始 mismatch。 |
| Native 身分 | 合併 JAR 的新 hash 綁定 compile／merge；跨舊工具 hash 的 merge 必須明確拒絕。 |
| 產品 | Tenacity 的單一工具鎖、既有 VM／Native 選取、完整 package、Windows Java 8 場景與原整包回滾。跨儲存庫寫入屬後續實作範圍。 |

分別報告 planned、execution match、expected reject、not-selected、failed 與 incomplete；拒絕不算執行成功。Native 三平台編譯與三平台 runtime 分開記錄。若最終 runtime bytecode 或生成流程實際變更，補跑受影響的 retention／效能與既有資格矩陣；模組合併本身不宣稱加速或提高防護強度。

## 8. 回滾、限制與本次結果

已驗證的舊雙 JAR、mapping 與產品包維持凍結。操作回滾使用舊消費端提交及其雙工具 hash 鎖，來源回滾依相依順序 revert 合併提交；不以 reset、清空證據或覆寫歷史收據處理。回滾後驗證前端、VM／Native 最小案例與產品包配對。

目前未知項目包括相依展開後的 entry 衝突、可選 lib 存在時的完整封裝、外部 API／Ant 使用者是否仍使用 Java 8 主機，以及單一 JAR 的啟動與體積變化。M0／M1 先清點可觀察部分，外部使用方式在遷移說明公開列明。

本次僅完成來源與建置調查、確認 JDK 17 決策及建立規劃；未搬來源、未變更建置／CLI／工具產物，未執行新矩陣，也未修改 Tenacity。既有功能資格、P2 限定效能結果、防護與 promotion 限制維持原狀，實作進度仍為 planned。

現況與資格仍以 [PROGRESS.md](../Native-Optimize-Project/PROGRESS.md) 為準；原合併模組預留設計見 [改名計畫](../Lira-Rebrand/PLAN.md)，建置基線見 [現行驗證命令](../Lira-Rebrand/VERIFICATION.md)。
