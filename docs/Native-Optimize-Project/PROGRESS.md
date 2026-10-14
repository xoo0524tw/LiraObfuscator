# Native／VM 重構進度

最後更新：2026-10-14（本輪執行收尾）。

## 當前狀態

**P0 completed；P1 partial。** 新增審核反例已修復，完成 20 fixture 三模式、同一批產物的 Java 8／17 復驗，以及 bridge 十 seed；P1 的生命週期、完整 report 邊界及人工遊戲驗收仍未全部完成。詳見 [本輪結果](CLOSEOUT-RESULTS-2026-10-14.md) 與 [C1～C12 原清單](P0-P1-CLOSEOUT-2026-10-14.md)。未進入 P2，沒有 release／promotion 候選。

**收尾複查補充（HEAD `feacc03`）：P1 仍有四類已接受輸入的語意錯誤。** VM 介面欄位／繼承 default method 解析、共用父層 runtime 的 classloader 身份、Native class literal 的初始化時機、Native 繼承介面 static field 的初始化均已在 Java 8／17 重現。正常 check 與原矩陣仍通過，表示現有 corpus 覆蓋不足；不能因核心 tag 或封存完整而關閉 P1。見 [獨立複查](AUDIT-P0-P1-RECHECK-2026-10-14.md)。上段「新增審核反例已修復」只指上一輪反例。

- 分支：`codex/native-optimize-project`；開工 HEAD `08c59b87ad1f8ba987837ba8408588d81d0ddd5c`。
- 原 baseline `712fc5a`／`native-opt/baseline-2026-10-14` 保留不動；新的 corrected baseline tag 為 `native-opt/baseline-corrected-2026-10-14`，指向本輪收尾文件／證據提交，不覆寫舊標籤。
- 主要 implementation SHA：`51ac0ebc4c630485f63d240a0a6561018742ecd0`；最後 check source／scoped last-function-good 為 `04771f88fd5688b3d646ff0e35f704f65d17ca14`。
- 最後工具 SHA-256：`ab2adc651f6f4c8679b0f47295e35609523713f7abe6fdcc053795b256617c87`。完整矩陣／產品／性能使用 `fc36978f9ec70ea1d48288d37260a6bf393f9d983d6c3302ad6971e134066c5b`，來自乾淨 `51ac0eb`。兩工具只有 build-provenance.json 不同，所有 executable／runtime entries 相同；比較證據為 `.evidence/native-optimize/tool-logical-equivalence.json`。
- functionVerification 範圍：20 fixtures，VM 14 match／6 reject、Native 18／2、partial vm-native 14／6，各 JDK 46 實際執行相符／14 精確預期拒絕；10 seeds × 3 modes × 2 JDK bridge 相符；D1／D2 專測、29 output／alias／locked cases、policy／profile／artifact 配對負例與產品五模式啟動觀察。不是全部 JVM 語意／classloader／保護強度保證。
- performance evidence：general source `b5f5872`、immediate source `d2f4ea1`，皆乾淨；66 個 Full JMH 結果與 typed／UTF-16／allocation crosscheck。這是新基線交付，不是性能目標達標。見 [general](../../benchmark/results/2026-10-14/general/report.md)、[immediate](../../benchmark/results/2026-10-14/immediate/report.md)。
- protection：profile-contract passed；runtime protection not-evaluated。last-release-good SHA／artifact 未建立。core function tag 為 `native-opt/p1-core-function-verified-2026-10-14`，只代表上述範圍，不代表 P1 全部完成。
- 產品：Tenacity `b72f8d6` 隔離快照 fresh Maven Java 8 plain／Facet inputs，VM 6／Native 2 原選取維持。五模式觀察到正常 start／main-menu draw 返回；視覺、世界／rotation、listener/config 與 Discord 正向／error 分支仍 pending。正式輸入與預算見 [ADR-012](adr/ADR-012-product-and-corrected-baseline.md)。
- 原 P0／T1／audit 封存保留。新本地證據為 `.evidence/native-optimize/`，外部副本為 `D:/OpenArchive/LiraObfuscator/native-optimize/closeout-20261014-r2/`，逐檔 hash 與核對輸出見 MANIFEST.json／VERIFICATION.json。

## 階段表

function／performance／protection／promotion 分開判定。partial 表示完成部分交付且有證據，其餘門檻不能跳過。

| 階段 | 狀態 | 證據／剩餘工作 |
| --- | --- | --- |
| 計劃與交接文件 | completed | 原清單、獨立 audit 與本輪結果保留 |
| P0 分支與新基線 | completed | 可還原 source／工具／產品 inputs、8 方法與敏感政策、新 general＋immediate 基線及預算；不等於產品／release 驗收 |
| P1 語意／policy | partial | 稽核新反例、JNI refs、並行 spec publication、policy／report／profile 初版、output 原子替換與 check 已交付；T2 剩餘 S8／lifecycle／litmus，T4 discovery／binding／錯誤碼，C9 人工與外部資料分支未完成 |
| P2 Frame／bridge | planned | arena、stub cleanup、typed calls／fields、context；本輪未開始 |
| P3 IR | planned | 模型、verifier、CFG／SSA／exception、adapter |
| P4 IR 最佳化 | planned | passes、register allocation、融合與消融 |
| P5 原生 ISA 子集 | planned | ABI、primitive runtime、stubs、internal calls |
| P6 Java 互動 | planned | references／JNI／exceptions／loader／cleanup |
| P7 多樣化／封裝 | planned | crypto ADR、驗證、runtime integrity、防護測試 |
| P8 AOT／regions | planned | C codegen、mixed ABI、batch／intrinsics |
| P9 compiler | planned | profile／dispatch／LTO／PGO／cache |
| P10 產品／promotion | planned | 全產品、跨平台／第二台機器、defaults／rollback |

## 接手時先處理

先處理 [收尾複查 R1～R4](AUDIT-P0-P1-RECHECK-2026-10-14.md) 的合法輸入錯誤，再補以下既有缺口；新增正式 corpus，維持 strict／policy 契約，勿以限制揭露取代修復或有效拒絕。

1. 從 [本輪收尾結果](CLOSEOUT-RESULTS-2026-10-14.md) 核對 scoped function-good、精確工具及 artifact hashes，不再把 Main 舊的提前刪除 output 或原始 bridge 串連錯誤當成未修。
2. 補 T2 的剩餘 S8、classloader 卸載／共享 loader、native RSS、受控 volatile／同步 litmus 與更多例外解析順序；D1／D2 已有指定分支證據，但不是全面 memory-safety 證明。exceptions／tiny 的完整受控消融歸因仍待完成。
3. 補 T4 的 annotation discovery 拒絕列、auto runtime 原身份／中間 input binding、policy／selection 穩定錯誤碼與負例；維持 actual artifact verification，不能退回只信 selection.resolved／converted N。
4. 以相同 frozen Tenacity inputs 補視覺／世界／rotation／listener/config 與 Discord 正向／error 分支。start 的能力 probe 仍應精確拒絕 invokedynamic；不要宣稱整個 start 已保護或重複呼叫它作微基準。
5. 對當前正式 metadata／runtime／有效組態有改動時補驗相應 artifact；性能只引用實際測量的 frozen bytes。critical 仍需 native-vm，不能以 partial runtime Native 化通過。

## 已知限制與維度

signature-polymorphic 在兩後端拒絕。MethodHandle.invoke／invokeExact 的宣告回傳 Object；VarHandle access mode 可回傳 primitive 或 void，不能一律描述為 Object。partial runtime 的 super-call artifact auto Native 數為 31；歷史 37／40 仍只屬舊 artifact。VM.run、fieldGet／fieldPut 與部分 caller-sensitive lookup helpers 留在 Java。

C4 在雙 JDK 的 local/root／callback／handler／GC 範圍已驗證：每個 JVM 400 萬次迭代／100 calls，暖機後 heap 有界，管理表上界 770，0 個專案 local-ref warnings。JDK NetworkInterface 警告另列。native RSS、loader 卸載與所有 pending-exception／訊息／特殊 allocation 路徑仍未全面驗收。

66 個 JMH points 已保留所有 forks／iterations與配置量交叉檢查；20 個 allocation 讀值因與獨立計數器衝突而不採用。Silent 電源與防毒 productState 前後一致，未獨立讀取具體排除表，不能把這些結果跨舊環境解讀為改善率。15／25 ns 舊目標與後續性能門檻尚未宣稱達成。

profile-contract passed 與 protection not-evaluated 同時成立。缺 native analysis 工具不阻擋 Java/JAR 檢查，亦不代表防護通過；新增工具仍需固定版本／來源／hash。其他平台、release signing、完整 reconstruction resistance 與 promotion 留在後續階段。

## 事件紀錄

| 日期 | 事件 | source／evidence／rollback |
| --- | --- | --- |
| 2026-10-13 | 建立完整重構計劃、Git 規範與交接文件 | 產品未變更；初版文件檢查通過 12 份 Markdown 的 code fence／尾端空白、34 個本機檔案連結、P0～P10 階段完整性與 `git diff --check`，屬文件完整性檢查，不是 runtime 語意或保護強度驗收；新基線與 rollback SHA 待 P0 建立 |
| 2026-10-13 | 採納 Astra 五項契約補強與排程修正 | [審查紀錄](REVIEW-2026-10-13.md)；僅修改文件，實作／驗收狀態未提前通過 |
| 2026-10-14 | 修訂文件複查完成 | 13 份 Markdown、64 個本機連結、P0～P10、R1～R6 及必要契約對應檢查通過；產品未變更 |
| 2026-10-14 | P0-T1 清點工作區並封存前置狀態 | `.evidence/native-optimize/20261014-001847-d0667cd9/`（git-ignored，523 個 frozen 檔與 378 個 untracked 複製，`sha256sum -c` 0 個不符）；工具 `scripts/snapshot-evidence.py`；唯讀複製，未刪除或改寫任何來源 |
| 2026-10-14 | P0-T2／T3 建立獨立分支並分組提交上一輪成果 | 分支 `codex/native-optimize-project`，分支點 `d0667cd9`；env `23b7d62`，baseline fixes `f04c860`／`158f408`／`a130d19`，bench `769a24a`／`af4cbc7`／`65b26cd`，docs `2e10e70`，snapshot `b983a9e`；逐 commit 以具體路徑 stage 並檢查 staged diff，未使用 `git add -A` |
| 2026-10-14 | 修正證據 snapshot 工具的 manifest 可攜性與覆寫保護 | `712fc5a`；`sha256sum -c` 原本以 `$'\r': No such file or directory` 拒絕全部 901 筆，肇因為 Windows 文字模式寫出 CRLF，改為明確 LF；同時修 `--frozen` 可重複時只記錄最後一個 root，以及既有 snapshot 遭靜默覆寫 |
| 2026-10-14 | P0-T4 核對工具鏈並建立 baseline tag | tag `native-opt/baseline-2026-10-14` → `712fc5a8ff3ac9bec38fe6e23dad65cda07b9404`；`--no-daemon --rerun-tasks` 完整重建，13 個 task 全數執行，BUILD SUCCESSFUL，exit 0，`:facet-native:verifyRuntimeSelection` 通過；JDK 17.0.20.1、Java 8u504、Gradle 8.14.5、Zig 0.15.2、Python 3.14.7；tag 訊息明載這是回滾基線而非 promotion 候選 |
| 2026-10-14 | P0-T5 交付 ADR-001 基線與預算 | [ADR-001](adr/ADR-001-baseline-and-budgets.md)；分母取自 [summary.csv](../../benchmark/results/2026-10-13/summary.csv) 的 Java 17 plain ns/op；產品方法清單、產品效能預算與原生靜態分析工具記為 blocked，基線重新測量記為 deferred；13 個本機連結全部解析；未執行新的 benchmark |
| 2026-10-14 | P1-T1 建立 plain JVM 差異 harness 與 corpus 骨架（同時是 T2 的起點，非 T2 完成） | `d185a16`；[scripts/differential-check.py](../../scripts/differential-check.py) 僅用 Python 標準程式庫，[differential/fixtures.json](../../differential/fixtures.json) 14 項，以未修改的 plain 執行結果作 oracle，比對正規化後的 stdout＋stderr 與 exit code。14 項的稽核目標全部標 P1-T1，08 對 T2 要求的 exception order、field access、GC／classloader 與 failure minimization 尚未覆蓋。新增的覆蓋率斷言以 `conversion-report.txt` 的身份清單為分母，修掉 `clinit-order` 在 `smoke-vm` 那一輪 5 項選取中被跳過 4 項、只 virtualize 1 項卻仍回報 match 的誤判 |
| 2026-10-14 | P1-T1 稽核結果記入 ADR-003，列出 S1～S9 | `81cbee8`；[ADR-003](adr/ADR-003-call-monitor-constructor-support.md) 以可重現測試而非閱讀程式碼為依據，S1～S7 與 S9 各有 fixture，S8 只有閱讀證據，明標尚無測試支持；門檻先於測量固定；修正前矩陣為 vm match 4／mismatch 5／incomplete 2／run-failed 2，native match 11／mismatch 1／run-crashed 1；`wide-params` 的 41 參數令 JVM 以 `EXCEPTION_ACCESS_VIOLATION` 終止，`hs_err_pid` 已保存；本輪只證明崩潰，未證明可控制指令指標 |
| 2026-10-14 | P1-T1 修正 S1～S4、S6、S7 與兩項契約不一致 | `9ea2ed6`；native 側把 `fnj_pop_args` 的 `kinds`／`args` 由 40 改為 256 並在走訪描述符時就先檢查邊界，multianewarray 的 component type 剝掉 nd 層且 `dims` 由 16 改為 255；VM 側修掉 `VM.paramClasses` 保留 `L`／`;` 令 `CALL_NEW` 全部 `NoClassDefFoundError`、`Lifter.applyShape` 對 pop 只接受 kind 5 而靜默丟棄 reference 與 float、`VmRewriter.addBridges` 的去重鍵不含目標而把同描述符的 super 呼叫改派到第一個目標。另有兩項契約不一致（`fnj_class` 越界回 NULL 不設 pending exception、0xB7 對 null receiver 跳過呼叫）一併修正，commit 訊息明載這兩項沒有重現測試。本 commit 未單獨跑矩陣，`matrix-post-fix` 的 jar `dac4c1c6b7aa` 已含下一列的 S5 門檻 |
| 2026-10-14 | P1-T1 加入 S5 monitor 與 S9 signature-polymorphic 兩道門檻 | `f918b11`；S5 讓 `VmRewriter.eligible` 明確拒絕 monitor，因為 `WeakHashMap` 鎖模擬的三項偏差無法從純 Java 修好，能力屬於用真實 JNI monitor 的 native 後端。S9 新增 [SignaturePolymorphic](../../facet-native/src/main/java/net/allenpixel/nativetool/classfile/SignaturePolymorphic.java) 供兩個後端共用，`Serializer.scanMethod` 與 `VmRewriter.bodyReason` 各接入一道，並新增 `method-handle-call` fixture 作負例；門檻前的失敗是 `NoSuchMethodError`，在 vm-native 下則因呼叫點描述符恰好等於宣告描述符而變成 `UnsupportedOperationException`。副作用是 `--vm-nativeize-runtime` 從 13 項中 7 項 run-failed 變成全數通過，因為 `JarRewriter.process` 對 auto selection 是 skip 而非 throw，VM 執行期的三個呼叫點因此保留 Java body；代價是 runtime native 化 40 → 37，少的三個是最熱路徑，效能未量測。含 S5 的 vm 矩陣為 match 9／reject 4，native match 13 |
| 2026-10-14 | P1-T1 三模式最終矩陣通過並封存證據 | `f918b11`；`differential/build/matrix-post-sp-gate/`，tool jar sha256 前 12 碼 `2514e7a1283b`，harness exit 0，vm match 9／reject 5，native match 13／reject 1，vm-native match 9／reject 5；reject 全為門檻預期行為。證據以 [scripts/archive-differential-evidence.py](../../scripts/archive-differential-evidence.py) 複製到 `.evidence/native-optimize/20261014-023510-f918b119/`，1,048 個文字檔（含 2 份 `hs_err_pid`），`sha256sum -c` 0 個不符，機密掃描 0 命中，唯讀複製未刪除任何來源 |
| 2026-10-14 | P1-T1 收尾：進度記錄、證據封存工具，以及四項自我更正 | `255d049`、`afbc100`；前者寫入 implementation／functionVerification／last-function-good SHA 並把 performance 獨立成一行，後者更正四項宣稱。四項都朝「宣稱超出證據」的方向錯：T2 被記成完成（14 項 fixture 的稽核目標全標 P1-T1，08 對 T2 要求的 exception order、field access、GC／classloader 與 failure minimization 未覆蓋）、S5 門檻被歸給 `9ea2ed6`（`git log -S MONITOR_REASON` 顯示它在 `f918b11`）、`clinit-order` 的誤判被寫成 6 項中跳過 2 項（`smoke-vm/clinit-order/vm-convert.log` 是 4 行 `skipped` 加 `virtualized 1 methods`，report 卻回報 match，因為當時還沒有覆蓋率欄位；6 之 2 屬於 `pop-reference`）、三個 tool jar hash 被當成各自對應一個 commit（只有 `2514e7a1283b` 對應 `f918b11`，`dac4c1c6b7aa` 的組合無法由任何 checkout 重建）。前面幾列的文字已在 `afbc100` 就地改對，本列另外留下錯誤本身的紀錄，使更正可追溯 |

獨立審核事件（2026-10-14）：[審核報告](AUDIT-P0-P1-2026-10-14.md) 核對 P0 的 523＋378 檔及 P1 的 1,048 檔雙向 hash，Java 17／8 復驗保存產物，新增 super bridge、harness reject 與 output 刪除重現。新證據另封存 `.evidence/native-optimize/audit-20261014-08c59b8/`；未修改產品原始碼、提交或測量效能。

產品與收尾安排（2026-10-14）：使用者提供 Tenacity，已唯讀取得 `master`／`b72f8d6`、保護選取與現有 artifacts hash，建立 inventory 及 C1～C12問題／解法／驗收／順序。產品未啟動、未重建或修改；P0／P1仍為 partial。

後續每個 task 完成、驗證失敗、revert 或模型交接都在此追加紀錄，並連到具體 commit 與原始證據。不要覆蓋先前失敗事件。


本輪執行追加（2026-10-14；取代上方事件中「尚未執行」的當時狀態）：

| 日期 | 事件 | source／evidence／rollback |
| --- | --- | --- |
| 2026-10-14 | 保存既有 audit／inventory／C1～C12 清單 | `7584c3f`；原 evidence 不 reset／clean |
| 2026-10-14 | C1／C2／C3 產品與 harness 修正 | `af8c75b`、`f2487d8`、`3d38284`；10 seed bridge、typed refusals、29 output／alias／locked cases；回滾依相依順序 revert |
| 2026-10-14 | C4 refs 與 C5 新 corpus；發現並修復 cache 競態 | `2a6a00d`、`066022a`；v5 ClassCastException、逐行縮減保留；雙 JDK 20 fixtures＋D1／D2＋32M loop iterations 證據 |
| 2026-10-14 | policy／profile／capability 與正常 check | `0aeba5d`、`b8113ba`、`868fe1a`、`bfb62ff`、`04771f8`；43 contracts、5 infrastructure injections、core corpus及 prior-output 快速矩陣；最後 Gradle check 成功 |
| 2026-10-14 | 真實產品重建、差分及 fresh launch | `51ac0eb`、`b5f5872`；同一 plain／Facet input，VM 6／Native 2；五模式 main-menu draw 返回，critical 負例保持舊 output，start probe 拒絕 PC 2159 indy |
| 2026-10-14 | 正式新 baseline 與 supplementary 修正 | general 56＋immediate 10 points；source `b5f5872`／`d2f4ea1`；allocation helper 的單字元 splat 修正後只重跑 supplementary verifier，原 JMH 不覆寫 |
| 2026-10-14 | 更新收尾狀態與封存 | [結果](CLOSEOUT-RESULTS-2026-10-14.md)、ADR-002／012；P0 completed、P1 partial，無 release-good；精確 jars 與原始失敗保留於本地與 OpenArchive |
