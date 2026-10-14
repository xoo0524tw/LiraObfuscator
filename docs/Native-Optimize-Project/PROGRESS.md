# Native／VM 重構進度

最後更新：2026-10-14。

## 當前狀態

P0 的可交付項目已完成，P1 已開始。實作分支已建立，上一輪未提交的環境設定、修正、benchmark 與計劃文件已分組提交，前置狀態已封存，基線 tag 與 ADR-001 已交付。上一輪的兩項產品修正在 P0 完成提交；本計劃自己的產品程式碼改動從 P1-T1 起，語意修正在 `9ea2ed6`，能力門檻在 `f918b11`，稽核結論見 [ADR-003](adr/ADR-003-call-monitor-constructor-support.md)。

P0 的完成條件尚未全部滿足。基線重新測量經使用者裁定本輪不執行，因此現有 2026-10-13 的數字只能作預算分母，不能當成乾淨基線；該批資料的一般矩陣完成於使用者通知 Kaspersky 排除之前，Native VM 子集完成於之後，原報告禁止跨這兩個時段推算純演算法改善率。這項記為 P0 未完成缺口，不以既有數字填補。

獨立審核補充（產品 HEAD `08c59b8`）：[P0／P1 審核報告](AUDIT-P0-P1-2026-10-14.md) 確認原矩陣及封存完整性，但重現 super bridge 改名串連覆寫（plain `A:B`、VM `B:B`）、expected reject 的 harness 假陽性、既有 output 被刪除，以及 Java 8 原生 local refs 累積。P1-T1 的稽核交付保留，產品修正驗收需追加；`f918b11` 的 last-function-good 僅描述原 14 fixture／固定 seed／Java 17 範圍，不表示全部後端語意可靠。P0／P1 partial 與 performance／protection 未驗收的判定維持。

使用者已提供產品位置 `C:/Users/USER/IdeaProjects/Tenacity`，並指定 ProtectedLaunch 可作保護測試。已完成只讀盤點，產品 HEAD／選取／現有 artifact hash 見 [inventory](TENACITY-INVENTORY-2026-10-14.json)；「產品位置未取得」的阻擋解除，正式政策、source/build provenance、新基線及實際產品啟動驗證仍待完成。接手依 [P0／P1 收尾清單](P0-P1-CLOSEOUT-2026-10-14.md) 的 C1～C12 執行，本次沒有修改或啟動 Tenacity。

目前已確認可用 javap、JAR 解包與 Python 做 Java 產物檢查，獨立審核已核對部分 runtime flags／Java body。原生反組譯、final DLL 語意分析與通用解碼工具的正式防護測試仍未評估；缺原生分析工具不阻擋 Java/JAR 檢查及目前的語意修正。新增工具需固定版本、來源與 SHA-256，依當時執行環境的權限處理。

- 文件建立時分支：`main`。
- 文件建立時 HEAD：`d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。
- 實作分支：`codex/native-optimize-project`，分支點 `d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。
- 新計劃 baseline commit／tag：`712fc5a8ff3ac9bec38fe6e23dad65cda07b9404`／`native-opt/baseline-2026-10-14`。
- 本計劃 implementation SHA：`f918b1191e83982a35667bd311e1b3982579290e`（P1-T1 的語意修正與兩道能力門檻）。
- 本計劃 functionVerification SHA：`f918b1191e83982a35667bd311e1b3982579290e`；證據為 `differential/build/matrix-post-sp-gate/report.json`，14 fixture × 3 模式，harness exit 0，tool jar sha256 前 12 碼 `2514e7a1283b`。
- 本計劃 last-function-good SHA：`f918b1191e83982a35667bd311e1b3982579290e`，依上述矩陣全通過；前一值 `712fc5a8ff3ac9bec38fe6e23dad65cda07b9404` 只通過 `verifyRuntimeSelection`，那是選取與 seed 回歸檢查，不是 JVM 語意測試。其後到本文件最後更新為止的 commit（`255d049`、`afbc100`、`e39280f`）只改文件並新增證據封存工具，`git diff f918b11 HEAD -- facet-native/ differential/` 為空，所以這個 SHA 的驗證仍描述 HEAD 的產品樹；往後若有任何 commit 動到這兩個目錄，本行即失效，必須重新量測再更新。
- 本計劃 performance SHA：未建立。S9 門檻令 `--vm-nativeize-runtime` 少 native 化三個方法，效能方向未知且未量測，不得沿用 `docs/vmplan.md` 的「測試通過」。
- 本計劃 last-release-good SHA／artifact：未建立，尚無任何 promotion 候選。
- 前置成果：已提交並封存，snapshot 位於 `.evidence/native-optimize/20261014-001847-d0667cd9/`（git-ignored）；測量證據見 [2026-10-13 benchmark 報告](../../benchmark/results/2026-10-13/report.md)。
- P1-T1 證據：`.evidence/native-optimize/20261014-023510-f918b119/`（git-ignored，1,048 個文字檔、388 KB，內含 `.gitignore` 擋掉的 2 份 `hs_err_pid` 崩潰日誌；`sha256sum -c` 對封存副本與 `differential/build/` 原始樹都是 0 個不符）；工具 `scripts/archive-differential-evidence.py`。

## 階段表

下表是實作排程；執行時功能、效能、防護及 promotion 各自記錄。P5 依賴 P3 的已驗證子集，可使用未最佳化 IR，不要求 P4 先在 legacy Java 後端達到效能門檻。

狀態欄使用 completed／partial／in-progress／planned／blocked。partial 表示階段內有項目已交付並留下證據，但 [08-Roadmap-and-Tasks](08-Roadmap-and-Tasks.md) 的完成條件尚未全部滿足，剩餘項目寫在第三欄；不得讀成可跳過。

| 階段 | 狀態 | 證據／剩餘工作 |
| --- | --- | --- |
| 計劃與交接文件 | completed | 本目錄；這只表示文件交付，不表示實作驗收 |
| P0 分支與新基線 | partial | 分支、snapshot、前置提交、工具身份及 baseline tag 已交付；Tenacity 已取得並盤點現有 8 個選取與 ProtectedLaunch 入口。正式產品政策／匹配 inputs／啟動驗證與乾淨重新測量待完成，歷史 deferred 不當成已通過 |
| P1 語意／policy | partial | T1 稽核及原矩陣已交付（[ADR-003](adr/ADR-003-call-monitor-constructor-support.md)、14 fixture、三模式 expectation 通過）；[獨立審核](AUDIT-P0-P1-2026-10-14.md) 新增反例，產品修正驗收需追加。T2 只有可重用 harness／corpus 基礎，exception order、field access、GC／classloader 與 failure minimization 未完成。T3 policy schema、T4 capability report、T5 protection profile、T6 output 原子替換、T7 Gradle check 未完成 |
| P2 Frame／bridge | planned | arena、stub cleanup、typed calls／fields、context |
| P3 IR | planned | 模型、verifier、CFG／SSA／exception、adapter |
| P4 IR 最佳化 | planned | passes、register allocation、融合與消融 |
| P5 原生 ISA 子集 | planned | ABI、primitive runtime、stubs、internal calls |
| P6 Java 互動 | planned | references／JNI／exceptions／loader／cleanup |
| P7 多樣化／封裝 | planned | crypto ADR、驗證、runtime integrity、防護測試 |
| P8 AOT／regions | planned | C codegen、mixed ABI、batch／intrinsics |
| P9 compiler | planned | profile／dispatch／LTO／PGO／cache |
| P10 產品／promotion | planned | 真實產品、跨平台／第二台機器、defaults／rollback |

## 接手時先處理

1. 讀取 [Git 與交付規範](01-Git-and-Delivery.md) 與 [ADR-001](adr/ADR-001-baseline-and-budgets.md)，確認分支仍在 `codex/native-optimize-project`，並核對 baseline tag 與 snapshot 是否可還原。
2. 讀取 [收尾清單](P0-P1-CLOSEOUT-2026-10-14.md)、[任務分解](08-Roadmap-and-Tasks.md) 與 [交接格式](09-Handoff.md)。先依 C1～C3 修 super bridge、harness reject 及 output 原子替換，再補 JNI refs／T2／T3。T3 必須把 S5、S9、caller-sensitive 及同步限制表達成能力，不能只留在程式碼。
3. 先使用現有 javap／JAR 工具核對產品；需要額外原生分析工具時固定版本／來源／hash。其未到位的防護項標 not-evaluated，不阻擋可完成的 P0／P1任務，也不推定防護通過。
4. 重新測量基線時須在同一防毒與電源條件下成對執行，並保留 2026-10-13 的原始結果，不以新輪取代不利數字。
5. `Main.java:40` 的 `Files.deleteIfExists(output)` 在任何轉換與驗證之前執行，第 101 行的 `ATOMIC_MOVE` 來不及保護它。S5 與 S9 門檻讓 explicit selection 更容易以非零 exit 結束，因此一次被拒絕的執行就會毀掉先前有效的 output。這是 P1-T6，在動 T3 之前先知道這個風險，不要在同一個 output 路徑上重跑被拒絕的選取。

## 已知限制

ADR-003 S9 查明，`MethodHandle.invoke`／`invokeExact` 與 `VarHandle` access mode 這類 signature-polymorphic 呼叫（JVMS 2.9.3）在兩個後端都無法連結。肇因是 javac 依呼叫點形狀發出描述符，而兩個後端都以名稱加描述符解析，宣告的描述符永遠是 `([Ljava/lang/Object;)Ljava/lang/Object;`。這類方法現在被明確拒絕並保留 bytecode，不再是交付後才在執行期失敗的靜默缺陷。門檻的代價是 `--vm-nativeize-runtime` 少 native 化三個方法（40 → 37），而這三個正是 VM 執行期最熱的路徑，效能影響未量測。

monitor 的支援狀態在兩個後端已經分開。native 用真實 JNI monitor，四項 monitor fixture 全數 match；VM 以 `WeakHashMap<Object,ReentrantLock>` 模擬，鍵是 equals／hashCode 而非物件身分，擋不住同一物件上的 plain `synchronized`，`Object.wait`／`notify` 還會丟 `IllegalMonitorStateException`，三點都無法從純 Java 修好，所以 S5 直接拒絕。constructor 的解析缺陷已修，`new-object-args` 以九個方法覆蓋。classloader、GC 互動、`Thread.holdsLock`、reflection 對轉換後方法的觀察、多執行緒競態與 JNI pending exception 仍未進入 corpus，不能宣稱等價。`local-refs` 以 `-Xcheck:jni` 執行但未觸發 `PushLocalFrame(1024)` 的累積上限，記為 not-evaluated。

算術子集很慢；一般 loop 融合效果不穩定；早期／晚期防毒設定不宜混算。

Tenacity 位置、現有選取與 artifact 身份已納入 inventory；正式產品政策、fresh build／mapping／啟動與正向分支仍未驗收。其他平台與正式 signing 身份依後續階段保留缺口，不標為通過。

基線重新測量經使用者裁定本輪不執行，2026-10-13 的數字因此只能作 ADR-001 的預算分母，不能當成乾淨基線，也不能跨防毒設定變更時段比較。本機沒有反組譯或反編譯工具，原生側的靜態產物檢查、final DLL 檢查與通用解碼工具測試全部只能標 not-evaluated；工具能力契約在 P1-T5 可以寫出欄位，但不能宣稱已評估。ADR-001 的 15 ns 直接 Native 微方法預算與 25 ns 原生 VM 微方法預算都是設計目標，沒有實測基礎，取得第一個實測值後需以新 ADR 重新推導。exceptions 與 tiny 的 VM 成本有 3.5 倍差距且尚無解釋，P1-T2 與 P2 必須先解釋它。

上述未重測與工具缺口是當時的紀錄。完成本輪 P0/P1 的新安排見 C10/C11：新基線未實際執行前維持 partial；Java 靜態檢查已有工具，不沿用「所有產物檢查都受阻」的解讀。`ProtectedLaunch.start` 與已選取的 `downloadDiscordImages` 分別作啟動入口及方法保護驗證，不反覆呼叫 start 作微基準。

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
