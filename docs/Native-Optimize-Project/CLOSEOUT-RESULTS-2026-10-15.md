# P0／P1 修正與收尾結果

日期：2026-10-15。P0 completed；P1 completed（本文件列明的功能／契約範圍）。以本文件及本日機讀 index 取代 10/14 的當前狀態；原審核、失敗 run、數字及 tags 全部保留。未進入 P2，沒有 last-release-good 或 promotion 候選。

## 來源與證據身份

分支 `codex/native-optimize-project`。最終 runtime／工具來源為乾淨的 `0eae4fa4b7bc39d8149faa4aab5e0d020e67b398`；canonical tool SHA-256 為 `35e7b7ded6fef9d917cd801b36054901ac21a44531fcf3cbb8768fef16c23a4f`。正常 check、完整矩陣、產品轉換及新基準使用這份工具。`8f26772`、`ba08137`、`b03e918` 只改量測／驗證腳本，未改 runtime、生成器或 benchmark Java 原始碼。

原始工作證據根為 `.evidence/native-optimize/`。每輪保留 frozen tool、plain／variant JAR、class、selection、receipt、generated source 與原始 log；精確身份以各 run 的 manifest／report 為準。舊 10/14 工具與新 runtime 不等價，舊基準不改標到本版。

## 審核回覆及新增修正

| 項目 | 實際行為與驗證 |
| --- | --- |
| R1 介面／成員解析 | 原 caller 的 Lookup 交由 JVM 解析完整 symbolic owner／name／descriptor／kind；覆蓋多層 default、欄位查找、override、Object method 與連結錯誤，不再以手寫 superclass 搜尋作唯一解析器 |
| R2 共用 runtime／loader | Context 依 caller ClassValue 隔離；program constants 另以實際 Pool 身份隔離。兩個 child 共用父層 runtime 的 state、重入、並行及卸載皆有反例與回歸 |
| R3 被動類別操作 | Native 的 class literal、cast、instanceof、reference array 透過原 caller 的 Java 單指令 helper 保留 JVM 解析／初始化行為；checkcast 的 JVM 訊息也保留 |
| R4 主動使用／declaring owner | static field／call 在原 caller helper 執行原 opcode，讓 JVM 初始化實際宣告者，避免漏初始化介面或提前初始化無關 symbolic owner |
| 實例存取與 constructor | 原 verifier receiver type 保留 protected receiver 約束；已知 null 及不可達指令分開處理。NEW 前驗 class access，constructor 前以原 caller Lookup 驗連結／存取，仍由原 Native 路徑執行實際建構子 |
| S8／生命週期 | JNI class cache 改 weak refs，每次 invocation 以 TLS strong roots 保持存活，重入恢復及卸載清理；受控 volatile／同步 litmus、loader 卸載及程序 private bytes／working set 實測（包含 JVM／JIT／OS 成本） |
| 名稱／候選驗證 | 移除 Native 註冊名稱的 1 KiB 固定 buffer；兩個 ASCII owner 為 1,039／1,409 UTF-8 bytes。輸出前再由 JVM 驗 touched owner 的方法／建構子，拒絕非法生成 helper，且不執行 initializer |
| T4 機讀契約 | `facet-conversion/2` 包含 discovery 拒絕逐列、穩定 policy／selection reason codes、auto runtime 原身份、Native 中間輸入／class binding、實際轉換與 Java helper 收據；獨立 reader 拒絕偽造與錯配 |

主要修正依序為 `ab95f2e`、`638e319`、`ef6ec71`、`9653476`、`ec6ec74`、`97dc22d`、`36b4c09`、`0eae4fa`。最後一筆修正移除 Lookup.in 額外檢查 enclosing metadata 的回歸：Java 17 用 accessClass，Java 8 用 public lookup／runtime-package 判定。共用 runtime 與 constructor access 的修正前後產物及雙 JDK 專測均保存。

## 最終功能驗證

`final-check-accessfix-20261015.log`：BUILD SUCCESSFUL，19 tasks 全部執行；51 contracts、5 harness oracle tests、16 fixture 核心集合、23 CLI/report cases、9 個快速 output cases、8 個名稱／allocation executions、6 個註冊 context cases 及 seeded runtime selection 回歸。

完整 `final-matrix-0eae4fa-j17` 的同一批產物，在 `final-matrix-0eae4fa-j8` 重播：

| 模式 | 執行相符／JDK | 轉換期預期拒絕 | 未選取 |
| --- | --- | --- | --- |
| Java VM | 26 | 6 | 0 |
| legacy Native | 27 | 2 | 3 |
| partial vm-native | 25 | 6 | 1 |
| 合計 | 78 | 14 | 4 |

32 fixtures 共 96 個模式列。Java 8 replay 的 14 個拒絕與 4 個未選取列沒有 runtime artifact，不算新執行成功。Java 17 strict raw 為 78／78；Java 8 為 71／78，另 7 項經事前明列的 JDK first-frame 診斷分類後相符。Java 8 variant raw logs 共保留 98 個 JDK NetworkInterface local-ref 診斷、3 個 JDK bootstrap unchecked-call 診斷，未分類事件為 0；plain raw logs 同樣保留，不宣稱零 JNI 警告。

`final-output-0eae4fa-20261015`：29／29 通過，包含新／舊 output、VM／Native／組合成功產物實際執行、失敗保留、四種 alias 與 Windows 鎖定檔的晚期提交失敗。舊 output 與輸入 hash 保持正確，不以 candidate receipt 代替 CLI 成功。

`final-retention-0eae4fa-20261015`：8 個 fresh JVM 各 4M 迭代，共 32M；每程序 10 個 quiescent post-GC checkpoint，前 2 批為暖機。正向 growth 的固定門檻為 private 16 MiB、working set 24 MiB、heap 4 MiB，8／8 通過。這是本版的新測量，不沿用舊 reanalysis。原始 logs 的 28 個診斷均由 first frame 分類為明列 JDK 事件，專案事件為 0；有限測量不作為任意長時間／輸入下無洩漏的證明。

## 能力邊界與政策

VM 不支援的 monitor，以及兩後端的 signature-polymorphic／無法保留 caller-sensitive 身份之操作，仍明確拒絕。synchronized target 僅經 JVM 方法入口，沒有 internal／AOT body-call。super-call artifact 的 auto runtime 為 59 列，33 項轉換、26 項拒絕／保留 Java；run、fieldGet／fieldPut 及部分 Lookup helper 留 Java。partial runtime Native 化不代表完整 runtime 隱藏或 P7 原生 ISA；逐方法 actual conversion／refusal 以本輪 receipt 為準，歷史 31／37／40 僅屬舊 artifact。

Native 宣告 `single-artifact-and-loader/registration-checked`：被註冊 target 與 NativeLoader 必須有相同 defining loader 及非空、相同的 CodeSource URL。混用 loader／artifact 分別以 NATIVE_LOADER_CONTEXT_MISMATCH／NATIVE_ARTIFACT_CONTEXT_MISMATCH 在註冊時拒絕。雙 JDK 各 1 個正例與 2 個負例，這 4 個註冊拒絕不混入前表的 14 個轉換期拒絕。這不是任意 Native loader 拓樸的支援宣告。Java registerNatives0 wrapper 與 private native registerNatives1 必須配套，不能混用舊 DLL／loader。

固定 profile 為 `p1-static-inspection-20261015-v4`，事前綁定 32 fixture oracle／reader hash、8 training seeds、2 holdout seeds、600 秒 wall／CPU 與 30 分鐘人工預算。P1 的 profile contract passed；實際防護／通用還原／原生反組譯評估仍 not-evaluated。產品 critical 的五項 SecureNames key chain 仍最低要求 native-vm，legacy-validation 不是替代品。

## 真實產品

Tenacity 仍用 `b72f8d6ed33ee822c105d9767ba47350ef3cf251` 的隔離 matching snapshot；本輪未寫入原 checkout、未追蹤文件或 run 資料，VM6／Native2 選取維持。`product-matrix-0eae4fa-20261015` 的三種保護產物均由獨立 classfile reader 驗 flags／Code／stub／pool／helper／hash；五項 critical 負例拒絕 POLICY_BACKEND_MISMATCH，prior-valid output hash 不變。start 整方法的兩個 probe 仍精確拒絕 INVOKEDYNAMIC，不稱為已保護 start。

`product-scenarios-0eae4fa-20261015` 的 plain、Facet-only、Facet＋VM、Facet＋Native、Facet＋VM＋Native 均由 Minecraft Main 在 fresh Java 8／gameDir 啟動，15 個 PASS labels 完全一致，沒有 linkage error 或 crash report。驗證 95 個 module names／descriptions、版本、實際 integrated world 中的 selected rotation、listener 註冊／派送／移除與 config 儲存／載入。

Discord 使用 synthetic account／HTTPS response seam，實際執行未替換的 protected method、HTTP／JSON／PNG decode／GL upload，涵蓋空／null ID、avatar／banner、color/default color、null avatar、HTTP error／304／壞 JSON／影像錯誤。rotation 固定 seed／實際 pig target 的結果為 yawBits=0、pitchBits=1092039475。十張 menu／world framebuffer 已逐張視覺檢視，版本、HUD 與世界正常；動畫與 FPS 不是像素相等或性能 oracle。

這些為本次選取功能的產品驗證；完整 KillAura／外部 Via server／跨平台、第二台機器、無 instrumentation 的幀時間與 p95/p99 仍屬 P10。observer 只插入進出與測試入口，不替換 protected body。

`product-menu-0eae4fa-20261015` 另測 fresh-process 主選單成本，與世界場景總耗時分開：

| 模式 | 觀察程序秒 | bootstrap ms | Native load ms |
| --- | --- | --- | --- |
| plain | 15.359 | 1542.683 | — |
| facet-only | 14.149 | 1044.866 | — |
| facet-vm | 13.157 | 1133.756 | — |
| facet-native | 13.353 | 1073.940 | 8.228 |
| facet-vm-native | 13.953 | 1160.881 | 8.225 |

每模式一個新 JVM，含 observer、polling／終止成本，OS cache 未控制；到 draw 返回後由 harness 結束程序，不作完整關閉流程或啟動 p95／p99 驗收。各區間可能重疊，不相加為總耗時。

## 正式新基線與預算

General 56 點、Immediate 10 點均完成 Full JMH：Java 8／17、3 forks、每 fork 5 輪暖機＋5 輪測量、每輪 1 s、單執行緒、256 MiB／Serial GC、Zig 0.15.2／C O1、seed 20261012。原始資料皆通過 3×5 結構核對；每模式／JDK 另有 10 個 fresh JVM，兩套共 180 個啟動觀察。typed／raw UTF-16 比對與同執行緒配置探針完成，20 個 allocation 值（General 17、Immediate 3）因矛盾標為不採用，原值保留。

General source 為乾淨 `b03e918`，Immediate 為乾淨 `4980ff7`；兩者使用同一 canonical tool。General 預備 plain JAR 與最終重建 payload 的完整 JAR hash 不同，但 6 個 ZIP entry bytes 完全相同，獨立比較見 `general-payload-equivalence-20261015.json`，沒有改標成相同 JAR。凍結後各 fork 只讀結果目錄的 artifacts；後續重建 variants 不影響已測產物。

同一 Ryzen 7 7735HS／Windows 主機，前後 Kaspersky／Defender productState 為 266240／393472，Silent 電源 GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3`。未修改設定，具體防毒排除表未獨立查詢；計時期間沒有其他本輪驗證、遊戲或 C 編譯。完整 control snapshots、環境與 artifact hash 皆保留。

Java 17 tiny 的 plain／Native／VM／partial vm-native 為 2.071／248.572／152.515／3250.672 ns；Java 8 為 3.529／272.777／267.933／4226.577 ns。逐 fork 與信賴區間見 [General](../../benchmark/results/2026-10-15/general/report.md)／[Immediate](../../benchmark/results/2026-10-15/immediate/report.md)。部分區間較寬，不以本次點估計宣稱穩定改善或作單項成本歸因。

本輪 supersedes 10/14 作後續相同 JDK／模式／工作負載的基線分母，不跨不同環境直接計算版本收益。15 ns 直接 Native／25 ns 原生 VM 仍未達成；P2／P5 的效能門檻、P7 防護與 P10 promotion 分開驗收。產品初始工程預算維持主選單 30 s、bootstrap 3 s、Native load 100 ms、rotation 每 tick 一次 50 μs；本次 rotation 語意已驗，50 μs 仍不是實測 SLO。

## 收尾對照、保存與回滾

C1～C3 的 bridge／harness／原子 output 回歸保留；C4／C5 的 S8、解析順序、shared loader、卸載、memory-model 與 private bytes 補驗；C6／C7 的 policy／capability／T4 邊界完成；C8／C9 的產品輸入、相關選取功能及畫面／世界／Discord 場景完成；C10 新基線見上；C11 profile contract 與 C12 正常 check／封存分別有收據。原十 seed bridge 與 failure minimization 保留歷史 source／artifact 身份，沒有改標成新一輪十 seed 測量。

失敗紀錄不刪除：`final-matrix-e73067d-j17`、`final-matrix-36b4c09-j17` 及其 ABORTED 說明，`check-1792024030955` 的 shared-runtime ICCE，以及產品第一次 profile 不匹配的驗證設定失敗。修正後完整矩陣／產品 v2 才是本輪完成依據。

封存位於 `D:/OpenArchive/LiraObfuscator/native-optimize/closeout-20261015-r2`，實際檔數／hash／掃描結果以 MANIFEST.json、VERIFICATION.json 及版本化 archive receipt 為準。原 `closeout-20261014-r2` 不覆寫。Zig cache、產品 generated key-bearing C 及 source build tree 不納入；source.tar、精確 JAR／DLL、logs、PNG／properties 與報告保留。

本日 r1 因 controller stdout log 放在來源內而自我包含，已在 verification／seal 前中止，部分副本與 ABORTED.json 保留。r2 的 controller log 改置於來源外的 `.tools/temp/archive-closeout-20261015-r2.log`，封存完成後才另行綁定 log 與收據，避免自我包含；不覆寫 r1。

最終 function／corrected-baseline tags 只在驗證、封存及提交完成後建立，不建立 promotion／release tag。回滾用相依順序的 git revert 或配套 frozen artifacts；保留測試、失敗證據與舊 tags。last-release-good 維持未建立。

封存的版本化收據見 [ARCHIVE-RECEIPT-2026-10-15.json](ARCHIVE-RECEIPT-2026-10-15.json)；本輪 tags 為 `native-opt/p1-function-verified-2026-10-15` 與 `native-opt/baseline-corrected-2026-10-15`。機讀結果見 [CLOSEOUT-INDEX-2026-10-15.json](CLOSEOUT-INDEX-2026-10-15.json)。
