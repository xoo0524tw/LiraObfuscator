# Lira 模組合併結果（2026-11-02）

`lira-native` 已併入根模組，單一 `lira.jar` 的限定功能驗證通過。工具建置、GUI、CLI、API 與 Ant 主機使用 JDK 17；註解及注入 runtime 維持 Java 8。IDE 消費端驗收的後續狀態見本文件末段與 [PROGRESS.md](../Native-Optimize-Project/PROGRESS.md)。

## 實作與產物

工作分支為 `codex/lira-module-merge`。規劃基線提交 `dabb4db`、實作 `cf68dcc`、操作文件 `5ae5681` 分開保存。工具由乾淨的 `5ae568105040704ac8814a523182a94e8a515e21` 建置並凍結；後續文件補充不重建工具，也不改寫既有 run。

| 項目 | 身分 |
| --- | --- |
| 正式工具 | `build/libs/lira.jar`，6,849,835 bytes |
| SHA-256 | `72d670a685cb00fe396150207a49cf6adce6560bac6e12f4fe79b4facf29f1af` |
| 凍結位置 | `.evidence/native-optimize/lira-module-merge-20261102/formal-tool-5ae5681/lira.jar` |
| 完整功能收據 | 同證據根目錄的 `MODULE-MERGE-FUNCTION-RECEIPT.json` |

64 個工具／runtime／測試檔案搬入根 `src/`；12 個舊 sample 檔案移至 `differential/testapp/`。搬移收據核對原始 hash；sample 腳本另更新路徑。原子模組的 ignored 工作產物保留，沒有刪除其目錄或唯一備份。`settings.gradle` 只保留根工具及獨立 benchmark 模組。

JAR 合入 ASM、Ant 及 WTK stubs；依賴授權放在各依賴的獨立路徑，重複 entry 以 fail-closed 處理。工具根目錄與注入資源中的 runtime class 逐 entry 相同。14 個 runtime 與 6 個註解 class 更與先前凍結雙工具逐位元組相同，major 均為 52；主工具自有 class 為 major 61。1,641 個 provenance source hash 核對通過。

```powershell
java -jar build/libs/lira.jar --help
java -jar build/libs/lira.jar project.lira
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --vm-select vm.txt
java -cp build/libs/lira.jar net.allenpixel.obfuscator.nativetool.Main --help
```

`frontend` 可明確指定前端，例如腳本檔名為 `protect` 時使用 `java -jar lira.jar frontend protect`。兩個後端 CLI 入口與 `ProtectionProcessor` 共用轉換流程，request 為不可變快照，result 提供已發布的輸出、報告與工作目錄。處理呼叫序列化，配合既有 verifier 的程序共用依賴狀態。

## 核心驗證

| 驗證 | 結果與分母 |
| --- | --- |
| 根 `:check` | exit 0，30 個必要 verify task；39 個 actionable tasks，34 executed、5 up-to-date，31 分 58 秒。 |
| fresh／legacy／legacy | 50 fixtures × 3 模式，150 格：120 execution match、14 expected reject、16 not-selected、0 failed。 |
| arena／typed-auto／typed-auto | 同樣 150 格：120 execution match、14 expected reject、16 not-selected、0 failed。 |
| 兩份矩陣的證據契約 | `check-p2-evidence.py` 各自 passed，工具 hash、乾淨來源、能力／政策與 artifact 綁定一致。 |
| Java 8 原始 replay | 每組 166 match、14 expected-reject-no-runtime-artifact、16 not-selected-no-runtime-artifact、4 oracle-mismatch，原始 exit 1 保留。 |
| Java 8 獨立版本 oracle | 兩組均 exit 0；4 個 mismatch 全屬 `error-observation` 的 JDK 版本文字差異，plain／VM／Native／vm-native 在 Java 8 各自完全一致。沒有改標原 replay。 |
| 舊凍結 run 比對 | fresh 的 170 份 plain／已執行模式 normalized output 與模組合併前的現行名稱工具凍結 run 完全相同。 |
| 新入口與封裝 | 三入口同 seed 的 entry 內容一致；真實 Java 8 javac 可引用註解，Java 8 payload 通過；失敗不覆寫既有輸出。 |
| 既有對外介面 | GUI 主視窗／About、前端 API、Ant、mapping reader、stack trace／ProGuard translation、mapping conversion 通過；WTK 僅介面連結。 |
| Native 舊 merge | 舊工具 hash 綁定的 merge 產物明確拒絕，既有輸出 hash 不變。 |

expected reject 是能力邊界，not-selected 不屬於成功執行。上述分母不擴張為全部 JVM 語意、全部平台或全域 promotion。`-PliraToolJar=<frozen.jar>` 讓完整 check 使用共享凍結工具；驗證前後原始與凍結 JAR 的 hash 相同。

GUI 影像在證據根目錄的 `formal-gui-5ae5681/`；API、branding、Native merge 拒絕、完整 check、矩陣、replay 與版本 oracle 均有獨立日誌／JSON。原始 JDK 8 差異與失敗不改寫。

## Tenacity 命令列整合

Tenacity 另開同名 `codex/lira-module-merge`，實作提交 `edfaea64`、說明 `aabe834d`。前後端角色同時指向 `tools/lira.jar`，工具鎖強制兩者使用相同路徑與 hash；分析、smoke 與測試 helper 亦改用單一工具。既有政策、ABI 排除、10 VM／2 Native 選取、Java 8 客戶端目標不變。

- 工具回歸 24／24 passed。
- 外層 Maven package 確認 exit 0，642 tests、0 failures／errors、1 skipped；23,430 個輸入 class 全數輸出，11,786 個分析宣告排除，12 個選取方法皆 converted，Windows／Linux／macOS x64 原生編譯通過。
- 命令列候選整包 SHA-256 為 `1aa57a747ffb7731e06080653452d30decc5ad34e6a01b809f79fe82a81669dc`。明包、新保護包及舊整包 `b229584c…` 的 Windows Java 8 受控場景均 passed，沒有 linkage error 或新 crash report；涵蓋模組、Discord、事件／設定／命令、Aura／AirPush、協議 GUI／callback 與 loopback TCP 壓縮區塊／聊天。
- 場景觀察器的 class 內容一致，所使用 ASM class 亦與舊工具相同。plain 的 loopback 區塊數為 2，新包／回滾為 1；原契約要求 join／chunk／chat 都大於零及壓縮 handler 存在。原始數值保留，補充收據依既有條件查核，沒有修改遊戲報告。

原工具／產品／mapping／報告備份在 `tenacity-before/`；命令列已驗證候選及中間產物另保存在 `tenacity-qualified-before-ide/CANDIDATE-RECEIPT.json`。場景綁定見 `TENACITY-SMOKE-ATTEMPT2-RECEIPT.json`。命令列 package 開始時工具設定尚未提交，後續以相同檔案內容提交；收據明列此事，不宣稱整輪消費端來源一直乾淨。

## 保留的失敗與判讀限制

- 封裝檢查首輪把含 manifest 的 `META-INF/` 誤判為空目錄；修正檢查後通過，原失敗日誌保留。
- 提前啟動的產品 smoke 誤以內嵌 Maven 成功訊息判定整包完成，protected 階段因 `final.jar` 尚不存在而失敗。整輪排除，等待外層 exit 0 後以全新 attempt2 目錄重跑。
- attempt2 的三份遊戲報告各自 passed，但額外彙總器要求非同步 TCP 計數完全相同而 exit 1。原錯誤保留，另寫依既有場景契約的補充查核，不改標該彙總程序。
- IDE 首輪在編譯器預檢找不到 Zig 而失敗。後續設定既有 Zig 路徑；IDE MCP 外掛另要求人工允許本次執行，狀態見下節。

未量測新工具的配對效能，未授予防護強度、Linux／macOS runtime、高版本外部 Via、遠端 CI 或全域 promotion。可選 runtime／residue lib 本機不存在；沒有宣稱該組態已驗證。GUI 的 VM／Native 設定面板與前端至後端的單次完整 pipeline 仍是後續功能，未包含於本輪模組合併。

## IDE 驗收事件

使用者要求補跑 IDE 驗收後，已從 Maven 面板建立 `tenacity [package]` 執行設定，指定同一 Zig 0.15.2 與獨立日誌；沒有修改免確認設定。IDE MCP 的 `Confirm Command Execution` 對話框需要使用者按 `Allow`，此事件時尚在等待，不能視為 IDE package 通過。

後續 IDE MCP 呼叫在 300 秒後回報 `timed out awaiting tools/call`，沒有取得第二輪啟動或完成結果，指定日誌亦尚未建立。此驗收保持未完成；不能代按外掛權限確認或用命令列結果替代。第一輪畫面保存為 `ide-package-attempt1.png`，本次執行狀態另存 `IDE-RUN-ATTEMPT2-RECEIPT.json`。

## 回滾

來源依相依順序 revert 本輪提交，消費端配回已保存的雙工具設定與 hash 鎖；操作回滾使用舊完整產品包及配對 mapping。驗證過的舊整包不等於全域 release-good。歷史 tag、收據與 run 保留，沒有推送、合併主分支或部署。

## IDE 補驗完成（2026-11-02，接續人工 Allow）

使用者按下 `Allow` 後，先前已建立的 `tenacity [package]` 實際開始執行，沒有重新啟動另一輪 package。啟動時 Tenacity 為乾淨的 `56925258`；觀察到的命令使用 IDEA bundled Maven、JDK 17、`-Didea.version=2026.2.3`、`-Dstyle.color=always` 與既有 Zig 明確路徑。IDE 設定僅存於本機，沒有啟用免確認模式。

- 實際外層 Maven 程序 exit **0**；日誌末段為 `ProjectSucceeded`、`SessionEnded` 及 `BUILD SUCCESS`，耗時 4 分 55 秒。642 tests、0 failures／errors、1 skipped；靜態閘 `static-passed`，23,430 class、11,786 分析宣告排除、10 VM／2 Native converted。不能只用內嵌 Maven 的成功訊息判定外層完成。
- IDE 新整包 SHA-256 為 `4bf5a0e8f4cdc8f59770d9bc92bb1aab91d6d59402e6f73018282a8afc0eeb52`。新整包、明包、中間產物、mapping 及報告先以逐檔 hash 凍結於 `tenacity-ide-qualified/objects/`，清單為 `FROZEN-INPUTS.json`；原命令列候選與回滾包保留。
- package 後工具回歸 **24／24 passed**。第三輪新目錄的明包與保護包各 **23 項受控場景 passed**，兩者穩定輸出與觀察器 class 內容相同，無 linkage error 或 crash report；loopback 原始計數各為 join 1／chunks 2／chat 1，壓縮 handler 查核通過。場景觀察器與產品來源均未修改。
- IDE 後第一輪明包在 `config-save-load` 後未完成，日誌有遊戲暫停訊息；該輪曾切換至 IDE，焦點干擾只是推測。第二輪未操作桌面，明包仍於 loopback login timeout 失敗，先前有 `Public key reconstitute failed`。兩輪 failed 報告、日誌與收據原樣保留；第三輪成功不改標前兩輪。
- IDE 明包與先前通過的命令列明包，**28,773 個 ZIP entry 內容完全相同**；獨立 codec 探針在分開／合併封包兩種輸入皆通過。這支持將上述失敗列為既有場景不穩定現象，但根因尚未確立，不能宣稱已修復。探針只作診斷，不取代原場景。

證據根目錄仍為 `.evidence/native-optimize/lira-module-merge-20261102/`。`IDE-MAVEN-LAUNCH-OBSERVATION.json`、`IDE-MAVEN-OUTER-EXIT.json` 與 `ide-package-attempt2.log` 綁定真正 IDE 執行；`IDE-VERIFICATION-RECEIPT.json`、`IDE-SCENE-ATTEMPT3-RECEIPT.json` 與 `tenacity-ide-qualified/CANDIDATE-RECEIPT.json` 綁定新產物及場景。失敗紀錄為 `IDE-SCENE-ATTEMPT1-RECEIPT.json`、`IDE-SCENE-ATTEMPT2-RECEIPT.json`；輸入比較為 `IDE-PLAIN-ENTRY-COMPARISON.json`。完成畫面 `ide-package-completed.png` 的 Run 樹仍顯示紅色驚嘆號，原因未確立；本輪 package 成功依據是實際外層 exit 0、完整 Maven 日誌及產物報告，不宣稱圖示已變綠。

本次補齊 IDE package 與其新產物的限定 Windows Java 8 功能驗收，並記錄測試不穩定限制；效能、防護、其他平台 runtime、遠端 CI 與全域 promotion 均未新增資格。先前人工待處理／MCP 逾時及 `CLOSEOUT-RECEIPT.json` 是當時事件，保留不改寫；最終續記見 `CLOSEOUT-IDE-RECEIPT.json`。

## 預設 package 的編譯器快取修復（2026-11-02）

使用者隨後直接從 IDE 執行 package，仍在 `verify-native-compiler` 失敗。相同的 `verify.py compiler --path auto` 可單獨重現。根因是改名後只搜尋 `%USERPROFILE%/.lira/tools/`，既有 Zig 0.15.2 卻仍安裝於 `.facet/tools/`，新快取不存在。前述 IDE 補驗使用明確 `-Dnative.compiler`，未驗證直接 package 的自動探索；這是本機編譯器安裝遷移的漏項。

已從現有完整 Zig 分發複製到 `.lira/tools/zig-0.15.2/`；18,105 個檔案、348,607,584 bytes 逐檔 hash 核對，舊安裝保留。新快取 `zig.exe` 為 `d408dd38eed3e5204af841bcebf70502a4dbbb8399a3a3262be55059370bc018`，版本 0.15.2。未修改 POM、全域環境、工具或產品來源，未加入舊目錄回查或放寬版本閘。原來失敗的 auto 預檢已通過。

再次直接雙擊 IDE Maven Lifecycle package，觀察到真正啟動命令為預設 `package -f pom.xml`，保留色彩參數，沒有編譯器覆寫；後端命令為 `--cc auto`。外層程序 exit 0，Maven 耗時 4 分 7 秒，畫面為 `BUILD SUCCESS` 與綠色完成圖示。642 tests、0 failures／errors、1 skipped；12 個方法 converted，23,430 class、11,786 分析宣告排除，靜態閘通過。

本輪新包 `75f84b8e5feaedbcdcbff291537be0728663c4a12e13b692f2ad75bc811ad661` 另行凍結於 `.evidence/native-optimize/lira-compiler-discovery-20261102/default-package-product-attempt2/`。同證據根目錄保存原失敗 `repro.log`、完整安裝收據、auto 預檢、IDE 外層啟動／結束碼、後端 auto 命令、成功畫面及 `DEFAULT-IDE-PACKAGE-RECEIPT.json`。本次限定修復預設建置；新包未重跑遊戲／效能場景，不將前一候選的場景資格轉授。

收尾第一次凍結另因要求根工作 JAR 也必須等於原凍結工具而失敗。已觀察到根工作 JAR 為 `07feef69…5b2406c`、乾淨來源 `6379df5`，與原凍結工具僅 `nativetool/build-provenance.json` 不同，1,641 份 source hash 相同；本次修復沒有重建或覆寫它。Tenacity 實際工具及原凍結工具仍是 `72d670a6…f29f1af`。工作 JAR 另備份，`FREEZE-ATTEMPT1-FAILURE.json` 與 `WORKING-TOOL-OBSERVATION.json` 保留此事件；第二輪按實際消費端工具身分完成凍結，不改標原失敗。
