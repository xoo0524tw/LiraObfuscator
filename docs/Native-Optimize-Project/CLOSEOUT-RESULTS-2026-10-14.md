# P0／P1 本輪收尾結果

> 2026-10-15 已續作並完成本輪 P0／P1；以下保留 10/14 當時狀態。最新結果見 [2026-10-15 收尾](CLOSEOUT-RESULTS-2026-10-15.md)。

日期：2026-10-14。P0 completed；P1 partial。稽核新增的 bridge、拒絕 oracle、output 資料遺失及 local-ref 累積已修復並補驗；P1 的完整語意、report 邊界及人工產品驗收仍未全部完成。沒有 last-release-good，也沒有 promotion 候選，未進入 P2。

## 原始碼與精確工具

工作分支 `codex/native-optimize-project`。開工 HEAD `08c59b87ad1f8ba987837ba8408588d81d0ddd5c`；原文件先以 `7584c3f` 保存。主要實作到 `51ac0eb`，其後為 harness、測試整合及說明修正。最新工具 source／function checkpoint 為 `04771f88fd5688b3d646ff0e35f704f65d17ca14`。

| 工具 | 身份與用途 |
| --- | --- |
| 完整矩陣／產品／66 點測量工具 | 乾淨 `51ac0eb`；SHA-256 `fc36978f9ec70ea1d48288d37260a6bf393f9d983d6c3302ad6971e134066c5b` |
| 最後 check 工具 | 乾淨 `04771f8`；SHA-256 `ab2adc651f6f4c8679b0f47295e35609523713f7abe6fdcc053795b256617c87` |
| 邏輯差異 | ZIP entry 逐項比較只有 `nativetool/build-provenance.json` 不同；所有 class、loader、C template 與 ASM entry 相同。見 `.evidence/native-optimize/tool-logical-equivalence.json` |

測量 general 的 source 為 `b5f5872`，immediate 為 `d2f4ea1`，開始時皆乾淨。這些提交只改測試 helper／觀察器，不改測量 payload。性能結果維持原工具與 frozen workload hash，不把數字改標到最新 JAR。所有變更均分段提交，回滾使用相依順序的 `git revert`；原始證據不刪除、不覆寫標籤。

## C1～C12 結果

| 任務 | 結果 | 證據與剩餘條件 |
| --- | --- | --- |
| C1 bridge | completed | `af8c75b`；一次依原始名稱改寫常數，保留 target 去重、既有成員、多 target／多次呼叫；10 seeds × 3 modes × 2 JDK 全相符 |
| C2 harness | completed（現有 corpus 範圍） | `f2487d8`、`1fb7c1f`、`9c6ab64`；typed phase/backend/code/identity＋receipt＋無成功產物，5 種 infrastructure fault 均令整輪失敗；原始位元組寫檔與 Windows path 修正已補驗 |
| C3 output | completed | `3d38284`、`868fe1a`；24 CLI cases＋Windows late locked-output＋4 alias cases，29／29 通過；VM／Native／組合成功產物實際執行相符，失敗維持舊 hash／無新檔 |
| C4 JNI refs | F4 修復與指定 loop/root 範圍 passed；生命週期整體 partial | `2a6a00d`；owned handles 在 bytecode 邊界依 stack／locals 保守回收，borrowed／global 分開；別名、pop、return、handler、callback、GC 已覆蓋。管理表上界 770；8 個 JVM 各 400 萬次 loop／100 calls，暖機後 heap 有界、0 個專案 local-ref warnings。native RSS／loader 卸載仍未測 |
| C5 corpus／minimize | partial | `066022a`；20 fixtures／三模式／雙 JDK、並行 cache 反例修復；200 次逐行縮減嘗試保留同類 ClassCastException。D1 function-table 注入及 D2 合法 B7 null receiver 另有專測。剩餘 S8、shared-loader／卸載、volatile litmus 及更廣錯誤順序未完成 |
| C6 policy | implemented／指定契約 passed | `0aeba5d`；schema／精確 identity／input binding／region intersection／critical native-vm default；43 contract checks、12 CLI cases與產品 critical 負例。不是 P3 IR provenance |
| C7 capability | implemented；T4 partial | `868fe1a`；actual transformation＋candidate 檢查，Python 獨立 reader 驗 artifact／flags／stub／pool／hash；6 個配對／錯配檢查通過。annotation discovery 拒絕的完整逐列輸出、auto runtime 原身份／中間 input binding、policy／selection 穩定錯誤碼仍須補齊 |
| C8 真實產品 | completed（輸入與政策） | Tenacity `b72f8d6` 隔離 source snapshot；fresh plain／Facet，plain entry 相同；VM 6／Native 2 原選取維持，deps／mapping／config／工具 hashes 齊全；[ADR-012](adr/ADR-012-product-and-corrected-baseline.md) |
| C9 啟動整合 | partial | 五模式皆觀察到 start 返回、main-menu draw 返回；start whole-method 兩後端以 INVOKEDYNAMIC 拒絕，對應 PC 2159。視覺／世界／rotation、模組顯示與 listener/config 人工觀察、Discord 正向／error 分支仍待驗收 |
| C10 基線／預算 | completed（量測交付） | 66 個 Full JMH points、3 forks、5＋5 iterations、500 ms；兩 JDK；typed／UTF-16＋allocation crosscheck。新預算與控制外延見 ADR-012；15／25 ns 與後續性能目標沒有宣稱達成 |
| C11 profile | contract passed；protection not-evaluated | `b8113ba`；固定工具／hash／能力、training／holdout、預算、oracle／failure criteria，拒絕未知工具／不完整 holdout。沒有進行通用還原抵抗或原生反組譯驗收 |
| C12 check／封存 | 核心整合與封存交付 | `bfb62ff`、`04771f8`；check 含 runtime selection、43 contracts、harness fault injection、core VM／Native corpus與舊 output 快速矩陣；最後 check 成功。精確 jars／DLLs／logs／sources／縮減資料與逐檔 hash 封存，原 archive v1 不改寫 |

## 差分驗證範圍

| 模式 | 實際執行相符／JDK | 預期拒絕／JDK |
| --- | --- | --- |
| Java VM | 14 | 6 |
| legacy Native | 18 | 2 |
| partial vm-native | 14 | 6 |
| 合計 | 46 | 14 |

Java 8／17 各 46 個 accepted artifact 的程式輸出與 exit code 均相符，14 個拒絕沒有可執行產物。Java 17 strict raw 為 46／46；Java 8 strict raw 為 42／46，其餘四組在明列的 JDK 診斷拆分後相符。Java 8 的 52 個 local-ref 診斷全在 JDK NetworkInterface，分開保留；專案 warning 為 0，不能把這些判成「JNI 完全沒有警告」。D2 額外 3 modes × 2 JDK 通過，javap 確認 B7 位於 PC 9；只證明合法可解析 target 的 null receiver 與副作用，未證明所有 resolution-vs-null 順序。

`super-retarget` 的十 seed 是 20261001～20261010，每輪凍結 tool／source／selection，三模式各自執行並在 Java 8 重跑同一批 jar。legacy Native 沒有 VM ISA diversification，該模式十次是獨立生成／封裝，不稱為十種 Native ISA。其餘完整 corpus 的固定 seed 為 20261012。

新並行反例在舊 v5 工具的 VM／vm-native 發生 ClassCastException；修正以 spec 鎖保護解析及發佈，呼叫本體在鎖外。縮減只接受相同 status／cause 分類，compile error 不算重現；逐行完成不等於全域最小程式。

partial runtime 的 `super-call` 實測 Native auto methods 為 31，歷史 37／40 只描述舊 artifact。run／fieldGet／fieldPut 保留 Java，新增 caller-sensitive gate 也讓部分 lookup helpers 保留 Java。逐 identity 的 actual conversion／refusal 以 receipt 為準，不宣稱完整 runtime 隱藏或 P7 Native VM。

## 性能與產品觀察

general 56 點、immediate 10 點的表格及 99.9% CI 見 [general](../../benchmark/results/2026-10-14/general/report.md)／[immediate](../../benchmark/results/2026-10-14/immediate/report.md)。20 個 JMH allocation 值與獨立同執行緒計數器矛盾，標為不採用，原始值保留。修正 allocation helper 的 PowerShell 單字元 splat 問題後，只重跑 frozen artifacts 的 supplementary verifier，未重測或覆寫 JMH。

五模式啟動只證明實際流程到達並返回 drawScreen；observer 有 instrumentation、OS cache 未控制，非無觀察器延遲或畫面正確性的證明。沒有重複呼叫 start 作 JMH。ProtectedLaunch.downloadDiscordImages 的空 discord_id 路徑有 entry／exit，正向 HTTP／JSON／影像與錯誤分支尚未覆蓋。

## 可還原證據

本地原始根為 `.evidence/native-optimize/`，主要 run 為 `final-matrix-51ac0eb-j17`、`final-matrix-51ac0eb-j17-raw`、`final-matrix-51ac0eb-j8`、`seed-20261001…10-*`、`final-output-transactions-51ac0eb`、`product-matrix-51ac0eb`、`product-launch-dll-51ac0eb`、`baseline-general-51ac0eb-20261014`、`baseline-immediate-51ac0eb-20261014`。

外部副本位於 `D:/OpenArchive/LiraObfuscator/native-optimize/closeout-20261014-r2/`。逐來源／副本 SHA-256 與核對結果為該目錄的 `MANIFEST.json`／`VERIFICATION.json`；不把 copy 命令成功當成 hash 驗證。Zig caches 不封存，精確工具、plain／variants、Native DLL、raw data 及失敗反例保留。產品 source.tar 取代龐大的 build tree，generated key-bearing C 不納入公開文字報告。

原 v1 manifest 及 `dac4c1c6b7aa` 的不完整 dirty-source provenance 保留原狀；另有補充說明，不聲稱所有中間 jar 可由單一 checkout 重建。新的全矩陣原 Python log 曾做 Windows LF expansion，原檔不改寫，另保存可逆還原與 manifest；Java 8／17 的 accepted artifacts 均以新 byte writer 再執行，原始輸出完整保存。

## 尚不能關閉的 P1 門檻

1. T2 的剩餘 S8／錯誤訊息與解析順序、abstract/interface allocation、shared loader／卸載、native RSS 及更多受控 concurrency litmus。已知未驗收範圍不能靠本表揭露後就標 passed；exceptions／tiny 的完整受控消融歸因也未完成。
2. T4 的 discovery 拒絕列、auto runtime 原身份／中間輸入 binding，以及 policy／selection 穩定錯誤碼與邊界負例。
3. C9 的視覺／世界／rotation／listener/config 人工驗收，以及受控 Discord 正向與 error 分支。主選單返回不代表整個產品功能已通過。

P1 保持 partial；performance acceptance／protection／promotion 均未通過或未評估。後續先補這些門檻，不提前進 P2、不降低 critical 要求、不建立 last-release-good。

封存第一版 `closeout-20261014` 的 hash 核對全相符；文字掃描標出兩份 mapping 的四行欄位改名記錄，經完整 declaration→identifier 格式核對為 metadata，未含憑證值。該次原報告保留；r2 另列 mappingMetadataMatches，不刪除命中紀錄或放寬一般 credential 掃描。
