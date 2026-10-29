# P2 限定交付版（3651da20）

本輪完成可先採用的部分最佳化版本，狀態為 `scoped-package-verified`。新增最佳化與完整資格限定 Java VM；原產品六個 Java VM 加兩個 Legacy Native 方法、原 policy 與最低 backend 要求均保留。這不代表整個 P2 三後端、P3～P10 或全域 promotion 完成。

## 交付內容

- ZIP：`.evidence/native-optimize/p2-partial-product-3651da20.zip`，254,406,430 bytes。
- ZIP SHA-256：`f429a7384474660f846b28b77d6d35467995a3ca390e7f329ea765876c328f96`。
- 目錄：`.evidence/native-optimize/p2-partial-product-3651da20/`；包含凍結工具、原 policy 的產品範例、P1 整包回滾、報告、來源快照、README、SHA256SUMS 與核對腳本。
- 工具 SHA-256：`3651da20b5105cf253d8a3a60c996537787a4fe43f8aba49b073cd7a30418d09`；乾淨 build source 為 `472d1065982e72ade4122825926a27f16a72eaac`。後續文件 commit 沒有重建工具。
- MANIFEST SHA-256：`7080526b15b990cf3e2676cbf877af89347b5e30c2ed54fbaa2daf107cab66f3`。原目錄與新目錄解壓後各 415 個檔案通過 `Verify-Package.ps1`，ZIP CRC 通過。

完整機讀身分、各報告及限制見 [交付索引](P2-SCOPED-DELIVERY-INDEX-2026-10-30.json)。封包包含可用工具與產品範例，不含完整遊戲安裝的 classpath、assets、natives 或完整可攜原始證據封存；原始 run 仍保存在專案證據目錄，JSON 收據維持原樣。

## 採用範圍

Windows x64；工具 JDK 17；Java VM runtime JDK 8／17。Tenacity 的受控必要場景只在 JDK 8 驗收。明確使用：

```text
--vm-frame-mode arena --vm-invoke-mode typed-auto --vm-field-mode typed-auto
```

全域預設仍為 `fresh + legacy + legacy`。每次轉換仍須提供綁定實際輸入的 policy、selection、mapping 與依賴，並保存 capability report；換輸入或專案後須驗證該輸入與產品場景。

產品組合為 8／8 converted：六個 `java-vm`、兩個 `legacy-native`（`SecureNames.keyPartA/keyPartB`），0 rejected／incomplete。模式名為 `facet-vm-native`，但本版 **沒有啟用 `--vm-nativeize-runtime`**，runtime 維持 Java。兩個既有 Native 方法與有限互通子集的證據，不擴張為通用 Native／runtime Native 化資格。

## 已觀察的驗收結果

| 項目 | 結果與分母 |
| --- | --- |
| 完整 check | 52m15s，33 tasks 全執行；另有先前 11-task 聚焦建置與 JAR 凍結。check 排除重寫 jar／provenance，前後 SHA 相同 |
| runtime／工具合約 | 雙 JDK ProgramState 各 290；Native reference／frame 66,594；StubEmitter 1,361；立即值解碼 131,329 |
| 卸載／生命週期 | 六個 child loader、兩個長命 thread pool；兩 JDK 各 12／12 weak roots，有 GC 及 reference queue 證據 |
| 完整 Java VM 資格 | 50 fixtures × 八組 × 十 seed，80／80 雙 JDK 矩陣；主要矩陣 3,520 execution match、480 expected reject、0 not-selected／failed，另有完整 JDK 8 replay／固定版本 oracle |
| 精確結果 | 17 工作負載 × 五 seed × 十變體 × 雙 JDK，1,700／1,700 格，每格 1,024 case，與 plain oracle 核對 |
| 有限 retention | plain／vm × 兩 JDK，四程序、1,600 萬 iterations，全數完成並符合事前 private／working-set／heap 成長界線 |
| 產品與回滾 | 原八方法 policy、VM／組合版受控必要場景、candidate → P1 整包切換均通過 |
| 正式效能 | 兩個完整且不重疊 session，各 400 fork、100 verification、1,000 startup、1,100 allocation；四組門檻均通過 |
| 交付核對 | 所有收尾類別 hash-checked；原目錄／新解壓目錄各 415 檔 SHA-256／大小核對，ZIP CRC 通過 |

編譯成功、expected reject 與 skip 均沒有被當成成功執行；各結果只支持其列出的範圍。

## 正式效能

事前固定 `invokeField`、五 seed、八組 P2 加 plain／P1；每 fork 五次一秒暖身、五次一秒量測。下表為 combined 對凍結 P1 的配對耗時比；門檻為每組點估計 ≤ 0.8 且 95% CI 上界 < 1。

| Session | JDK | 耗時比 | 95% CI |
| --- | --- | --- | --- |
| 第一輪 | 8 | 0.69341 | [0.67064, 0.71072] |
| 第一輪 | 17 | 0.75505 | [0.74160, 0.76684] |
| 完整替代第二輪 | 8 | 0.68758 | [0.61498, 0.76125] |
| 完整替代第二輪 | 17 | 0.77159 | [0.76033, 0.78166] |

觀察到的耗時降低約 22.8%～31.2%，僅限此 profile。完整版本比較不單獨歸因於 arena、typed adapter 或 cache；其他 16 項只有精確功能結果，不宣稱其耗時、整個產品或啟動時間改善。

正式暖機配置計數器的觀察範圍如下（B/op，包含計數器呼叫成本）：

| JDK | P1 | P2 fresh legacy | combined |
| --- | --- | --- | --- |
| 8 | 約 416～448 | 約 464～496 | 約 24 |
| 17 | 約 424～456 | 約 472～504 | 約 32 |

fresh legacy 配置增加，combined 仍有殘餘 Lookup；不是零配置。JDK 8 GC profiler 的限制另以 ThreadMXBean 交叉檢查。JFR 是 JDK 17 單 seed 取樣，只支持機制觀察。

## 中斷與原始失敗

第二輪首次執行在第 297 個 fork 暖身時中斷，原因未知。保留 296 個完整 command 收據、空 JMH JSON、停在 warmup 4 的日誌與 interruption 收據；沒有納入合格的兩輪分母。第二輪在新目錄完整重跑原 400-fork 預算，profile、工具、runner、seed、門檻均未改。

正式審查只用 `session1` 與 `session2-attempt2`；原始 summary 的全域 pending 不改寫，另有限定 review passed 與 closeout ready-for-scoped-review。舊 `c942f755`／`d48b80e0` 的效能 failed review、Native runtime 兩筆 900 秒 retention 逾時及短 JFR 零樣本事件都保留。

## 與 main 的差異

比較基準為本機 `main`：`d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`；沒有重新確認遠端最新狀態。工具 build `472d106` 相對此基準，在 `facet-native/src/main` 與模組建置共有 41 檔變更（5,658 additions／404 deletions）。分支還包含測試、harness、歷史 benchmark 與文件，總檔數不能當作產品程式規模。

| 面向 | 分支的主要變更 |
| --- | --- |
| runtime 狀態 | main 的全域 Pool／快取改為 caller ClassValue／Context、實際 Pool／codeId 隔離 |
| Frame | 保留 fresh，新增有界可重入 arena、釋放與例外清理、loader／ABI 配對檢查 |
| invoke／field | per-site metadata、typed adapter、明確 legacy 路由與 capability 拒絕；protected receiver／narrow return 修正 |
| 熱路徑 | canonical constants、已驗證 PC 直接索引、caller 內 recent canonical program hint；完整性檢查仍在 |
| 轉換與 Native 互通 | StubEmitter／CodeRemapper、重定位與驗證、Native reference／frame／loader 語意修正 |
| 交付 | 凍結工具、雙 JDK oracle、逐選取 policy／capability、產品場景、retention、整包回滾與 hash 收據 |

選取 fail-fast 在原 main 已有，不能把本次全部改動描述為「以前靜默跳過」。本版未新增原生 ISA／新 AOT 或完成整體 P3～P10。

## 回滾與尚未確立的範圍

`rollback/` 的 P1 工具與產品已實際演練：工具 `153693d9…`、產品 `8702d545…`，原 policy 相同。回復時整包切換，勿混用 runtime class／Frame／ABI／DLL。`e1ab195` 只是開發來源回復點；來源修正逆序回復 `472d106` → `0604c09` → `d95ffd3` 後仍須新建置／新驗證。

已知限制：單機、未取樣溫度、其他應用程式未完全受控；第二台機器、通用 Native／runtime Native 化、其他工作負載耗時、完整遊戲安裝與長期實際產品環境、P7 防護強度與全域 promotion 未確立。沒有 push、merge 或 production 部署。
