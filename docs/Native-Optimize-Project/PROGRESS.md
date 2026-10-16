# Native／VM 重構進度

最後更新：2026-10-16。

## 當前狀態

**P0 基線交付保留；P1 partial。** R10／R11 本輪修復與相關功能驗證已完成，見 [修復報告](FIX-R10-R11-RESULTS-2026-10-16.md)、[index](FIX-R10-R11-INDEX-2026-10-16.json) 與 [收據](FIX-R10-R11-RECEIPT-2026-10-16.json)。R10 為 `c8738a0`／`56bbd99`，R11 為 `a31487d`，fixture 補強為 `87578f7`。P2 planned，last-release-good 未建立。

乾淨 `56bbd99` 重建通過正常 check（15 tasks、59 contracts、6 harness tests）；核心 VM／Native 為 33 executions 相符、3 預期拒絕、8 未選取。完整 38-fixture VM：Java 17 為 32 相符／6 拒絕；Java 8 replay 為 31 相符／6 拒絕／1 個 JDK 訊息 oracle mismatch，該例另以 Java 8 plain oracle 驗證相符。fixture 補強後，乾淨 `87578f7` 的相關六例在雙 JDK 通過。R11 缺依賴、竄改與 exit 0 共同失敗負例均被擋下。

新來源尚未完成完整三模式、產品、retention、效能及防護驗收，P1 不改標完成。下列 32-fixture 三模式、產品、retention、性能及 tags 仍是 10/15 `0eae4fa` 的歷史封存身份，不能改標為新工具結果。三份獨立審核與暫停文件原樣保留。

- 分支：`codex/native-optimize-project`；runtime／工具來源與 last-function-good source：乾淨 `0eae4fa4b7bc39d8149faa4aab5e0d020e67b398`。
- Canonical tool SHA-256：`35e7b7ded6fef9d917cd801b36054901ac21a44531fcf3cbb8768fef16c23a4f`。General 測量 source `b03e918`、Immediate `4980ff7`，後續僅報告／文件改動；精確產物身份不改標。
- 32 fixtures × 三模式：雙 JDK 各 78 執行相符、14 預期拒絕、4 未選取。Java 17 raw 78／78；Java 8 raw 71／78，其餘依明列 JDK 診斷分類。註冊期 4 個 context 拒絕另列，不算轉換拒絕。
- 正常 check：19 tasks 全執行，51 contracts、23 report cases、5 harness oracles、核心 corpus、8 名稱／allocation executions、6 context cases；完整 output 29／29。
- 生命週期／記憶體：重入、共享 loader、並行、卸載、受控 memory-model 與 8 JVM × 4M 迭代通過。程序 private bytes／working set 包含 JVM／JIT／OS，不聲稱單獨 C heap 或任意輸入下無洩漏。
- 產品：matching Tenacity snapshot；VM6／Native2 維持，五模式 15 個場景結果相同，十張 framebuffer 已視覺核對；另有五模式 fresh menu 成本。完整產品／外部 server／第二台主機留 P10。
- 新基線：General 56＋Immediate 10 個 Full points；3 forks、5＋5 輪各 1 s，每模式／JDK 10 個 fresh starts，20 個 allocation 讀值不採用。15／25 ns 目標未達成，未宣稱 performance／protection／promotion passed。
- 新 function／corrected-baseline tags：`native-opt/p1-function-verified-2026-10-15`、`native-opt/baseline-corrected-2026-10-15`。10/14 tags／archive 不移動；新封存為 `D:/OpenArchive/LiraObfuscator/native-optimize/closeout-20261015-r2`。

## 階段表

| 階段 | 狀態 | 範圍 |
| --- | --- | --- |
| P0 分支與新基線 | completed | 來源／工具／產品 matching inputs、政策與預算、正式新基線、可還原證據 |
| P1 語意／policy | partial | R5～R11 已知反例有修正與回歸證據；新來源完整 qualification 未完成，見本輪修復報告 |
| P2 Frame／bridge | planned | arena、stub cleanup、效能用 typed adapters；本輪未開始 |
| P3 IR | planned | 模型、verifier、CFG／SSA／exception、adapter |
| P4 IR 最佳化 | planned | passes、register allocation、融合與消融 |
| P5 原生 ISA 子集 | planned | ABI、primitive runtime、stubs、internal calls |
| P6 Java 互動 | planned | references／JNI／exceptions／loader／cleanup |
| P7 多樣化／封裝 | planned | crypto、integrity、防護測試 |
| P8 AOT／regions | planned | C codegen、mixed ABI、batch／intrinsics |
| P9 compiler | planned | profile／dispatch／LTO／PGO／cache |
| P10 產品／promotion | planned | 全產品、其他平台／第二台機器、SLO、defaults／rollback |

## 能力及接手邊界

VM 的 monitor、兩後端 signature-polymorphic 與無法保留 caller 身份的操作仍拒絕；MethodHandle.invoke／invokeExact 宣告回傳 Object，VarHandle access mode 可為 primitive／void。synchronized target 只走 JVM entry。

VM 以原 caller Lookup 與實際 Pool context 解析；Native 原 opcode helpers 保留 JVM access／初始化／錯誤順序。Native target 與 loader 須同 defining loader、同非空 CodeSource URL，註冊時強制檢查；不能混用新舊 loader／DLL ABI。super-call auto runtime 33 converted／26 refused，run、fieldGet／fieldPut 及部分 Lookup helper 仍留 Java。不是完整 runtime 隱藏或 P7 原生 ISA。

profile-contract passed 與 protection not-evaluated 同時成立；critical key chain 仍要求 native-vm，部分 Native 化不能滿足。後續效能歸因、跨 seed／session／主機、重建抵抗與 release signing 另按 roadmap 驗收。任何 runtime／生成器／有效配置變更後，重跑相關語意與性能，不能沿用舊 artifact 身份。回滾使用配套 frozen artifacts 或相依順序 git revert，不覆寫歷史 tags。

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


2026-10-15 收尾追加：R1～R4 與 S8／T4 修正、access 回歸、32 fixture 雙 JDK、32M retention、產品五模式與新 66 點基線完成。主要 commits：ab95f2e／638e319／ef6ec71／9653476／ec6ec74／97dc22d／36b4c09／0eae4fa；測量／報告 8f26772／ba08137／b03e918／4980ff7／31791dc。詳見本日收尾與機讀 index；前文皆保留其事件時點，不作當前狀態。

2026-10-15 獨立複核（HEAD `da3f918`）：原矩陣在雙 JDK 各重播 78 項相符，22,265 個封存檔案雙向 hash 相符，正常 `:facet-native:check` 的 15 tasks 全執行通過；另重現 R5 單字元類別／primitive 混淆（包含 policy passed）及 R6 可選回傳型別提前解析。P1 重新標為 partial，R1～R4 修正不撤銷，原 tags／sealed receipt 不改寫。詳見 [本日獨立複核](AUDIT-P1-2026-10-15.md)，本輪未修改 runtime 或產品原始碼。

2026-10-16 R5／R6 修正複核（HEAD `62a147d`）：兩項原始反例在 Java 8／17 通過，34 fixture 的 VM 模式各 28 執行相符／6 預期拒絕，51 contracts／5 harness tests 通過。另以前後工具及同一依賴重現 R7（107→14，雙 JDK）、R8（外部 interface static，Java 17 ICCE、Java 8 相符）、R9（外部 super helper 的 VerifyError，candidate 被擋下）。P1 保持 partial；未修改 runtime／產品或重跑 Native／產品／JMH。見 [10/16 複核](AUDIT-P1-2026-10-16.md)。

2026-10-16 R7～R9 修正複核：受測工具 `347c5a3f…`，工作模型於審核期間提交為 `ae00bed`。原三例及 helper receipt 正反驗證通過；37-fixture VM 在 Java 17／正確依賴的獨立 Java 8 replay 各 31 executions 相符、6 預期拒絕。新增 R10 同套件 protected Base receiver 在雙 JDK 9→ClassCastException，繼承欄位仍 candidate VerifyError；R11 原 replay 漏 dep.jar 卻把兩例 exit 1 與一例 NoClassDefFoundError 判為 match。P1 保持 partial；[完整報告](AUDIT-P1-R7-R9-2026-10-16.md)，新證據另封存，不改歷史收據。

2026-10-16 R10／R11 修正執行暫停的歷史紀錄（當時 HEAD `ae00bed`；下列為暫停時狀態，已由尾端完成事件接續）：完整狀態、恢復順序與環境備忘見 [暫停點文檔](PAUSED-R10-R11-FIX-2026-10-16.md)，快照封存 `.evidence/native-optimize/paused-r10-r11-20261016/`。

- **R10 已完成並通過驗證（未提交）**。來源變更：`facet-native/src/main/java/net/allenpixel/nativetool/classfile/BytecodeGuard.java` 以 `verifierReceivers`（對原始 body 跑 SimpleVerifier 資料流，逐 site 重建原始 verifier receiver 型別；PC→ASM index 以規格化 opcode 交叉核對，型別須滿足 receiver ⊑ symbolic owner 才採用）與 `declaringAwareReceiver`（實際 declaring member 的 superclass 走訪＋同 runtime package／caller subclass 判斷）取代 `isProtectedMember` 的 protected-modifier 猜測；`vmtool/Lifter.java` 在每筆 erased bridge 紀錄原始 site pc（紀錄第 10 欄）；`vmtool/VmMethod.java` 更新紀錄格式註解；`vmtool/VmRewriter.java` 於 lift 後執行 `attachReceiverTypes`（分析可用→逐 site 型別；分析不可用→declaring-member 判斷；皆不可得→symbolic owner 以保留 R6 惰性與轉換成功），bridge 去重鍵加入 receiver 型別（同 target 不同 receiver shape 不再共用單一 cast），`emitErasedBridge` 對 virtual／interface／field 使用重建型別、special 維持 R9 caller 形狀。
- **新增正式 fixture** `differential/fixtures/protected-external/`（dep-src：`dep.Base` protected `value`/`answer()`/`add()`、`dep.Middle` 不再宣告；payload：`dep.Child` 同套件 Base receiver 的 get／put／virtual／null receiver／引數與賦值求值順序、`dep.Neighbor` 同套件非 subclass caller、`probe.Leaf` 跨套件 super 欄位 get／put＋inherited method＋`openSuper`/`openMiddle` 雙 receiver shape，15 個 vmSelect），已註冊於 `differential/fixtures.json`。
- **R10 驗證結果**：`:facet-native:jar :facet-native:verifyContracts --no-daemon --rerun-tasks` 7 tasks、51 contracts 通過；Java 17 differential（protected-external、bridge-interface、bridge-super、bridge-identity、optional-dependency、protected-access）6 項全 match，protected-external 15/15 coverage、exit 0、strictOutputMatch，R10a（fieldGet/virtualCall=9）與 R10b（superField=9）皆修復；負向以審核工具 `347c5a3f…` 重跑 protected-external 為 convert-failed（`dep/Neighbor.b$0` getfield 候選 VerifyError），證明 fixture 涵蓋 R10 缺陷。原始證據 `build/r10-fix-20261016/` 與 `build/r10-negative-20261016/`（git-ignored，尚未封存）。雙 JDK 尚未執行（待 R11 replay 修復後以 Java 8 一起驗證）。
- **R11 進行到一半暫停**：`scripts/differential-check.py` 已於 dep.jar 建立時記錄 `deps_by_fid`（尚未完成 report 的 `schemaVersion: 2` 與結果列 `runtimeDependencies` 正規化）；`scripts/replay-differential.py`（依賴預驗證＋複製＋同一 classpath＋來源 run oracle）與 `scripts/test-differential-harness.py` 的 replay 負例尚未修改。
- **待辦**：完成 R11 schema／replay 重寫與 harness 負例；雙 JDK 驗證（bridge 三例＋protected-external 的 Java 8 replay）；`:facet-native:check`；按 R10（工具＋fixture）與 R11（scripts＋tests）分別建立可回滾 commit；本列屆時改寫為完成事件並封存證據。
- 工作樹未提交清單：上述五個來源檔、`scripts/differential-check.py`（部分）、`differential/fixtures.json`、`differential/fixtures/protected-external/**`（新增）。審核者留下的 `README.md`／`PROGRESS.md` 修改與三份未追蹤 AUDIT 文件保持原樣未動。

2026-10-16 R10／R11 恢復並完成本輪修復：暫停封存的 21 筆 hash 已核對。R10 `c8738a0`／`56bbd99`、R11 `a31487d` 分開提交，`87578f7` 補上真正的不同 verifier receiver fixture；`ae7aeeb` 原樣保全審核文件。乾淨來源 check 全數通過，相關六例雙 JDK 相符；完整 VM、嚴格 oracle 差異、durable 正反例及兩次中止紀錄見 [本輪結果](FIX-R10-R11-RESULTS-2026-10-16.md)。封存 `D:/OpenArchive/LiraObfuscator/native-optimize/fix-r10-r11-20261016`，逐檔核對見本輪收據。P1 整體仍為 partial，不移動歷史 tags，不推送／合併／發佈。
