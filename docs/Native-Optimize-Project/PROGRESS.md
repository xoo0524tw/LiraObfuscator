# Native／VM 重構目前進度

最後更新：2026-10-18。本檔只記目前狀態、仍需交付的內容與對應證據；歷史缺陷整理在 [P0／P1 摘要](P0-P1-REVIEW-ARCHIVE.md)，不再列出過期 review 或中途暫停任務。

## 當前狀態

**P0 基線交付保留；P1 function-verified；P2 in progress（T0／T1／T2 已交付並對新工具身分重驗，T3 fresh 模式 function-verified、arena 模式有一個 vm-native 失敗）。** P1 以乾淨來源的凍結工具身分完成 41 fixture × 3 模式矩陣、JDK 8 重播、產品轉換、啟動 smoke 與 retention，逐項分母與限制記在 [P1 收尾 index](P1-CLOSEOUT-INDEX-2026-10-18.json)。function-verified 不等於 promotion-ready。

- 分支：P1 收尾在 `codex/native-optimize-project`（tip `0f77e81`），P2 在自它開出的 `codex/native-optimize-project-p2`。origin 上只有前者，且停在 `07f6b21`；`a6f0cac` 起的四個 commit 與整個 P2 分支都還沒推送。
- `p1BaseSource` = `c2bd8313fe40c0ff34c4ca940f703d428450eec6`，`p1BaseToolSha256` = `153693d905851d67e04da8d4477870dd4ed9c25e50e58414f53cc15a8433a61b`，凍結副本在 `.evidence/native-optimize/p1-base-tool-153693d9/facet-native.jar`。jar 內 `nativetool/build-provenance.json` 的 `dirtyStatus` 為空字串、`sourceHead` 等於 `c2bd831`。所有後續 run 一律以 `--tool-jar` 指向該凍結副本，因為 `writeBuildProvenance` 設 `outputs.upToDateWhen { false }`，jar 位元組不可重現。
- `07f6b21` 的 commit 訊息寫「P1 done」，但同一 commit 提交的 `PROGRESS.md` 把 P1 標為 partial 並列出四項未交付，兩者矛盾。以本次的 tag `native-opt/p1-function-verified-2026-10-18` 與本檔為權威記錄，不假裝 `07f6b21` 的訊息正確；已推送的歷史不改寫。
- 該 commit 另混入 79 個建置產物、agent 中介檔與 11 份 review／closeout 文件刪除，且 body 空白，不符合 [Git 規範](01-Git-and-Delivery.md) 的分組提交要求；已用 `a6f0cac`（untrack `bin/`）、`df597d1`（untrack agent 中介檔）、`c2bd831`（證據身分與文件更正）前進修正。
- 舊受審工具 SHA-256 `2c59c9acf12ccf18d4ea0ff5dc013d16b5050463bcf754c9c1a90e94aa2cde21` 建於 dirty tree（report.json 記 `source.head` 為 `16c76a2`、`source.status` 列出 10 個修改檔），且只涵蓋 3 個 fixture × 3 模式。該身分已被 `153693d9` 取代，只作歷史記錄保留。
- P2：[詳細開發計畫](P2-DEVELOPMENT-PLAN.md) §1 的五項入口條件全部成立。獨立分支 `codex/native-optimize-project-p2` 自收尾 commit `0f77e81` 開出，[ADR-005](adr/ADR-005-frame-arena-and-bridge-lifecycle.md) 固定 arena／bridge 生命週期契約（`e00c595`），[ADR-006](adr/ADR-006-asm-tree-stub-generation.md) 固定 stub 改用 ASM tree 產生（`a600f20`）。兩者分開提交，可各自獨立 revert；驗收分母在 `9298cac` 一次補齊。
- P2 已交付四項：T0 基線量測（`fec6d18`，記錄在 [T0 基線](P2-T0-BASELINE-2026-10-18.md)）、T1 邊界 corpus 新增 5 個 arena fixture 使分母從 41 變 46（`93cf463`）、T2 `FrameArena` v1 與 `Frames` 租借介面（`f691502`，593 個斷言，behind 預設關閉的 mode flag）、T3 ASM tree stub 與每出口 release（`a12ddc8` 等，記錄在 [T3 記錄](P2-T3-ASM-TREE-STUB-2026-10-18.md)）。`5c76ae7` 修正 `Renamer` 未涵蓋 `FrameArena`／`Frames` 的注入命名缺陷，`a1cae6c` 把 JDK 8 跨模式 oracle 提升為 `scripts/` 的正式工具。
- 因為 runtime 打包與驗證路徑都變了，依 §15 以新工具身分 `70d3c2cc…`（建於 `a1cae6c` 的乾淨樹）重跑 46 × 3 矩陣、JDK 8 重播與跨模式 oracle，全部通過；分母、閘門結果與不證明範圍記在 [T1／T2 資格重驗](P2-T1-T2-REQUALIFY-2026-10-18.md)。arena 仍預設關閉，所以那次矩陣證明的是 arena 程式碼進入 runtime 後沒有回歸，不是 arena 已啟用且正確。
- T3 已交付：stub 改用 ASM tree 產生並在每個出口 release Frame（`a12ddc8`、`28ec939`、`24336db`，ADR-006），`verifyCodeRemapper` 700 與 `verifyStubEmitter` 1361 兩個 gradle 閘門（`781727c`），以及矩陣的 `--vm-frame-mode` 旗標（`c2c1038`）。以工具身分 `05631d0d…`（建於 `c2c1038` 的乾淨樹）跑 fresh 46 × 3 矩陣，46／46 match、exit 0，逐項與 T1／T2 基線相同；JDK 8 跨模式 oracle exit 0，normalized 輸出 hash 仍是 `fdb365ae…`。arena 46 × 3 是 45 match 加 1 個 `run-failed`：`arena-recursion-depth` 的 vm-native cell 在 `descend(64)` 丟 `StackOverflowError`。實測 `-Xss` 夾出 fresh 最小值在 960k～1024k、arena 在 1024k～1056k，arena 在 1056k 以上產出與 plain 逐位元組相同的 13 行，所以語意正確、失敗機制是 thread stack 預算，不是 frame 洩漏或無界遞迴。分母、診斷與兩條候選方向記在 [T3 記錄](P2-T3-ASM-TREE-STUB-2026-10-18.md)。`--vm-frame-mode` 預設仍是 `fresh`，arena 未達 function-verified。
- 下一步是先量 acquire 鏈與 fresh `new Frame` 路徑的每層 stack 成本，據此在「把 arena 熱路徑列為 Java-only 邊界」與「承認 arena × vm-native 需要更高 stack 下限」之間選一條，並補上 P2 計畫 §9 要求的 candidate 發佈前精確拒絕；之後才進 T4 typed adapter。
- last-release-good／promotion 候選：未建立。功能、效能、防護與 promotion 分開判定。

## 最新已驗證範圍

全部以 `153693d9` 凍結工具執行，來源 `c2bd831`。機讀分母在 [P1 收尾 index](P1-CLOSEOUT-INDEX-2026-10-18.json)，原始 run 在 `.evidence/native-optimize/p1-closeout-20261017/`。

| 證據 | 已完成內容 | 判讀限制 |
| --- | --- | --- |
| 三模式完整矩陣 | 41 fixture × `vm,native,vm-native` = 123 列：95 execution match、14 expected reject、14 not selected、0 incomplete selection、0 infrastructure failure。逐模式 vm 35／6、native 31／2／8 skip、vm-native 29／6／6 skip。exit 0 | `counts` 以 fixture 為單位加總 41，逐模式數字在 `outcomes` 與 `perMode`，兩個分母不可混用 |
| skip 與 reject 的正當性 | 14 個 skip 列來自 8 個 fixture（`bridge-identity`、`bridge-interface`、`bridge-super`、`interface-caller`、`member-linkage`、`optional-dependency`、`protected-external`、`shared-runtime-loaders`），理由全為 `no selection for this backend`，沒有任何 fixture 宣告了與實際選取矛盾的 expectation。14 個 reject 全對應 fixture 宣告的 `expect: reject`：monitor 四例 × `vm`／`vm-native` 共 8、method-handle-call 3、caller-sensitive 3 | skip 不是通過，是該 backend 未選取；reject 是能力邊界的預期結果 |
| JDK 8 重播 | 123 列：92 match、14 expected-reject-no-runtime-artifact、14 not-selected-no-runtime-artifact、3 oracle-mismatch | 重播 exit 1，原因見下一列 |
| JDK 版本 oracle 差異 | 3 個 oracle-mismatch 全在 `error-observation`，且未混淆的 `plain` 同樣不符。逐位元組比對顯示只有兩行 `ClassCastException` 文字不同：JDK 9+ 在 `getMessage()` 加入 module 與 loader 描述。差異源於 JDK 自身的例外文字 | `replay-differential.py` 在 plain oracle 不符時會短路，三個混淆模式在 JDK 8 根本沒有被重播執行 |
| JDK 8 跨模式獨立 oracle | 以 harness 自己的 `run_jar`／`jni_diagnostics`／`completion_failure` 在 JDK 8 實際執行四個 frozen jar，四者 normalized 輸出逐位元組相同（`fdb365ae…`），completion contract 在兩個 JDK 都成立。exit 0。更早的一次手動 JDK 8 檢查留下四個檔案，hash 與腳本結果完全相同，index 以閘門強制這條 corroboration | 依 P2 計畫 §12.2 允許的版本化 target-JDK plain oracle 處理，兩份 oracle 凍結於 `oracles/ORACLES.json`。沒有全面去除例外文字，沒有覆寫任何診斷，原始失敗重播原樣保留 |
| gradle `:facet-native:check` | BUILD SUCCESSFUL，exit 0。75 contracts、10 harness tests、25 fixture × `vm,native`（match 25）、`verifyRuntimeSelection`／`verifyNameCapacity`／`verifyNativeLoaderContext`／`verifyOutputTransaction`／`verifyReportContracts` | 25 × 2 不等於 41 × 3，也不含 `vm-native`、JDK 8、產品與 retention；它只是能擋下壞工具的閘門 |
| 產品轉換 | `plain`／`facet-only` copied-matching-input；`facet-vm` 9.2 s、`facet-native` 54.4 s、`facet-vm-native` 56.3 s 全部 converted，exit 0。兩個 `start-*` probe 在 eligibility 階段以 `INVOKEDYNAMIC` 拒絕 | `ProtectedLaunch#start` 不是轉換目標，這是既有能力邊界；其 `capability.json` 仍解析出 `client/tenacity/yh#U#()V`，供 smoke 使用。輸入取自凍結 snapshot `.evidence/native-optimize/product-20261014`，`C:/Users/USER/IdeaProjects/Tenacity` 底下沒有任何檔案的 mtime 晚於 2026-10-18 |
| 啟動 smoke | 五模式（`plain,facet-only,facet-vm,facet-native,facet-vm-native`）fresh JVM 全部 `menu-draw-return-observed`，exit 0。每個模式都觀察到 `ENTER ProtectedLaunch.start`，兩個 native 模式都觀察到 `ENTER`／`EXIT NativeLoader.load0`。零 linkage error、零 crash report、artifact hash 與產品報告逐一相符 | `exitCode=1` 且 `terminatedByHarness=True` 是預期行為，harness 在觀察到選單繪製後主動終止。只跑五模式 fresh launch，未跑 `--scenarios`，2026-10-15 收尾的場景與截圖涵蓋未在這次重現 |
| retention | 8／8 passed（2 JDK × 4 模式），exit 0。每 process 4 000 000 iterations、10 個批次、前 2 批為 warmup，合計 32 000 000 iterations。最大成長 working set 1 712 128 B、private 1 114 112 B、heap 1 152 B，門檻分別為 24 MiB／16 MiB／4 MiB | 靜止檢查點的 bounded-growth 證據，不是無洩漏的證明。兩項指標都含 Java／JIT／OS 成本，且未呼叫 working set trimming API |
| 證據封存 | 1010 個文字檔、704 643 B，`sha256sum -c` 在複製樹與原樹各驗一次皆通過；另 532 個二進位檔、30.3 MiB 以逐檔重算 digest 的方式保存。四份工具 jar 副本（`facet-native/build/libs/`、凍結副本、矩陣 run 的 `inputs/facet-native.jar`、產品 run 的 `inputs/tool.jar`）hash 全等於 `153693d9`。index 的 `toolJarBuild.sourceFiles` 另記工具 41 個來源檔與 3 個 ASM 相依 jar 的逐一 hash，讓「乾淨來源」可獨立核對 | A5 凍結之後到封存之間沒有執行任何 gradle 任務，所以工具身分沒有漂移；jar 本身仍不可重現 |

## P1 已交付與仍未建立

已交付：乾淨來源工具身分與 provenance、41 × 3 完整矩陣、JDK 8 重播與其差異的獨立解法、產品選取與 ProtectedLaunch 啟動證據、retention 證據、機讀 index 與精確產物封存、`native-opt/p1-function-verified-2026-10-18` tag。

仍未建立，不得由本次收尾推論：

1. `last-release-good` 與 promotion 候選。沒有做 release acceptance。
2. 效能改善。benchmark 未重跑，`run-allocation-probes.ps1` 的量測屬於 P2-T0，不是 P1 的結案條件。
3. P7 實際防護強度。產品報告記 `protection: not-evaluated`。
4. 跨機重現性。全部 run 都在同一台 windows-x64。
5. jar 位元組可重現性。凍結副本加 `--tool-jar` 是唯一的身分錨點。

## 能力邊界

VM 明確 monitor 與兩後端無法承載的 signature-polymorphic 呼叫仍拒絕；無法保留 caller 身分的操作按 capability 拒絕。synchronized target 經 JVM entry，禁止直接 body call 繞過鎖。

VM 以原 caller Lookup、ClassValue Context 與實際 Pool 隔離解析。Native 的原 opcode helpers 保留 JVM access／初始化／錯誤順序；Native target 與 loader 的同 defining loader、非空 CodeSource URL 限制由註冊檢查執行。partial vm-native 不是原生 ISA VM，也不代表整個 runtime 已隱藏。

profile-contract 與實際保護強度分開；critical 的 backend 要求不因效能或 fallback 降級。新 runtime／生成器／配置變更後重新驗證相關路徑，不沿用不同產物的資格。

## 階段表

| 階段 | 狀態 | 下一步 |
| --- | --- | --- |
| P0 分支與基線 | completed | 保留既有基線、matching inputs 及可還原證據 |
| P1 語意／policy | function-verified | 保留 tag `native-opt/p1-function-verified-2026-10-18` 與收尾 index；release acceptance、效能與防護各自另驗 |
| P2 Frame／bridge | in progress | T0～T4 已交付（T4 site metadata／ABI／cache，`43e10892`）。T5 typed invoke 已交付並對工具身分 `f82a375e` 完成限定功能驗證：四矩陣（fresh／arena × legacy／typed-auto）47×3 全綠、capability 全過、JDK 8 重播＋oracle 通過。typed field（T6）、cache 生命週期（T7）、效能與防護未評估。invoke 預設 legacy、`FrameArena` 仍預設關閉 |
| P3 IR | planned | P2 之後的模型／前端／驗證與 adapter |
| P4 IR 最佳化 | planned | passes／配置與消融，功能與效能分開 |
| P5 原生 ISA | planned | 已驗證 IR 子集、ABI 與 primitive 垂直切片 |
| P6 Java 互動 | planned | references／JNI／exceptions／loader／cleanup |
| P7 多樣化／封裝 | planned | crypto／integrity／實際防護評估 |
| P8 AOT／regions | planned | C codegen／mixed ABI／batch |
| P9 compiler | planned | LTO／PGO／cache identity |
| P10 產品／promotion | planned | 完整產品／平台／第二台機器／defaults／rollback |

## 證據與文件入口

開發證據一律放在專案內 gitignored 的 `.evidence/native-optimize/`。`D:/OpenArchive/` 只放參考資料，不是 work folder，目前不含任何 Lira 開發證據。

- 本次收尾的權威 index：[P1-CLOSEOUT-INDEX-2026-10-18.json](P1-CLOSEOUT-INDEX-2026-10-18.json)，schema `native-opt-closeout-index/2`，由 `.evidence/native-optimize/p1-closeout-20261017/scripts/build-p1-closeout-index.py` 從各 report 實際推導；該 script 在任何分母、hash、身分或狀態閘門不通過時拒絕寫檔。
- 本次收尾封存：`.evidence/native-optimize/p1-closeout-20261017/`。含 `MANIFEST.json`＋`differential.sha256`＋`differential/`（1010 個文字檔）、`binaries/`（532 個 jar／dll，30.3 MiB，逐檔重算 digest）、`product-153693d9/`、`smoke-launch-153693d9/`、`retention-153693d9/`、`jdk8-cross-mode-oracle-error-observation/`、`oracles/`（兩份版本化 plain oracle）、`logs/`（A5 check 與 A6 五個 run）、`git/`（branch／head／log／status）。
- 凍結工具：`.evidence/native-optimize/p1-base-tool-153693d9/facet-native.jar`。往後任何 run 都以 `--tool-jar` 指向它。
- P2 目前身分：凍結工具 `.evidence/native-optimize/p2-t3-tool-05631d0d/facet-native.jar`，SHA-256 `05631d0d…`，建於 `c2c1038` 的乾淨樹（`dirtyStatus` 空字串、46 個來源檔）。T1／T2 的 `70d3c2cc`（建於 `a1cae6c`）與 P1 的 `153693d9`（建於 `c2bd831`）都仍在原地，三個身分並存且不可互相替代。
- P2-T1／T2 重驗封存：`.evidence/native-optimize/p2-t1t2-rerun-a1cae6c/`。含 `differential-runs/`（`MANIFEST.json`＋`differential.sha256`＋1155 個檔案，`sha256sum -c` 全數 OK）、`jdk8-cross-mode-oracle-error-observation/`、`logs/`（gradle check、matrix、gate、replay verdict）。權威記錄是 [T1／T2 資格重驗](P2-T1-T2-REQUALIFY-2026-10-18.md)。
- P2-T3 雙模式封存：`.evidence/native-optimize/p2-t3-dual-mode-20261018/`。`MANIFEST.json` schema `native-optimize-differential/2`，2003 個純文字檔、1 304 536 B，0 error，`sha256sum -c differential.sha256` 無一行非 OK，記 `toolJar.sha256` = `05631d0d…`、`head` = `c2c1038`、三個 run（fresh、fresh 的 JDK 8 重播、arena）。jar／dll／obj 依設計排除。權威記錄是 [T3 記錄](P2-T3-ASM-TREE-STUB-2026-10-18.md)。
- P2-T3 arena stack 診斷：`.evidence/native-optimize/p2-t3-arena-stackdiag-20261018/`，17 個檔案，`sha256sum -c SHA256SUMS.txt` exit 0。含 `xss-bracket.log`（`-Xss` 掃描與三個組態的逐行 JVM 輸出）、`BYTE-IDENTITY.txt`（arena 在 `-Xss4m` 的輸出與 plain oracle 的 SHA-256 相同）與 arena／fresh 兩支 `vm-native.jar`、`vm.jar` 及對應 log。因為上一項封存不含 jar，而 `differential/build` 是建置目錄、clean 會清掉，沒有這個目錄就沒有辦法重現診斷。
- P2-T3 JDK 8 跨模式 oracle：`.evidence/native-optimize/p2-t3-jdk8-cross-mode-oracle-20261018/`，exit 0，verdict `jdk8-cross-mode-equivalent; strict byte oracle is JDK-version sensitive`，四個模式在 JDK 8 的 normalized 輸出 SHA-256 皆為 `fdb365ae…`，與 P1 收尾及 T1／T2 的值相同。
- `preliminary-manual-jdk8-check-superseded/` 是手動 JDK 8 檢查的原始輸出，已被 `jdk8-cross-mode-oracle-error-observation/` 取代，本身不是證據（沒有 report.json、沒有 hash 驗證的產物、沒有 completion contract 檢查）。但它的四個 normalized 輸出與腳本結果 hash 完全相同，構成對腳本結果的獨立背書，所以保留；index 的 `supersededArtifacts` 記其 hash，並以閘門強制兩者一致。
- 原始 run 仍在 `differential/build/p1-full-3mode-20261018-153693d9/` 與 `…-replay8/`。`differential/build` 是建置目錄，clean 會清掉，所以二進位產物已另行複製進 `binaries/`。P2-T3 的三個原始 run 同樣在 `differential/build/` 底下：`p2-t3-fresh-05631d0d/`、`p2-t3-fresh-05631d0d-replay8/`、`p2-t3-arena-05631d0d/`；除了 stack 診斷目錄救回來的兩支 jar，其餘二進位產物只存在於這裡。
- 14 個歷史封存目錄位於 `.evidence/native-optimize/openarchive-return-20261017/`，包含 `fix-a1-a4-20261017`、`audit-a1-a4-20261017`、`docs-p2-planning-20261017`、`fix-r10-r11-20261016`、`closeout-*`、`audit-p1-*`、`recheck-feacc03-20261014`。
- 前一次開發封存：`.evidence/native-optimize/openarchive-return-20261017/fix-a1-a4-20261017/`。曾暫放在 `docs/a4-fix-20261017/` 的 78 MB 產物已移入其下 `docs-a4-fix-20261017/`。
- 前一次獨立複核封存：`.evidence/native-optimize/openarchive-return-20261017/audit-a1-a4-20261017/`。曾暫放在 `docs/a4-final-20261017/` 的 11 MB 產物已移入其下 `docs-a4-final-20261017/`，含記錄 `2c59c9ac` 工具身分的 schema-3 `report.json`。
- 文件整理前快照：`.evidence/native-optimize/openarchive-return-20261017/docs-p2-planning-20261017/`；原始 review／暫停／收尾報告已從目前文件樹刪除，需要追溯時查該快照及 Git。
- `AUDIT-P1-A1-A4-2026-10-17.md` 與 `FIX-A1-A4-RESULTS-2026-10-17.md` 僅存於封存，不在目前文件樹。
- 日期化 JSON index／receipt 內記錄的 `D:/OpenArchive/LiraObfuscator/native-optimize/<dir>` 是搬回專案之前的位置，對應現在的 `.evidence/native-optimize/openarchive-return-20261017/<dir>`。那些 receipt 是固定身分的歷史記錄，含檔案 hash 與 binding，不改寫路徑字面。
- [歸檔摘要](P0-P1-REVIEW-ARCHIVE.md)、[P2 開發計畫](P2-DEVELOPMENT-PLAN.md)、[P2-T0 基線](P2-T0-BASELINE-2026-10-18.md)、[P2-T1／T2 資格重驗](P2-T1-T2-REQUALIFY-2026-10-18.md)、[P2-T3 ASM tree stub 記錄](P2-T3-ASM-TREE-STUB-2026-10-18.md)、[Git 與 rollback 規範](01-Git-and-Delivery.md)、[arena／bridge ADR](adr/ADR-005-frame-arena-and-bridge-lifecycle.md)、[ASM tree stub ADR](adr/ADR-006-asm-tree-stub-generation.md)、[產品／基線 ADR](adr/ADR-012-product-and-corrected-baseline.md)。

保留的日期化 JSON index／receipt、inventory 與 ADR 是固定身分的歷史證據或設計決策，不作目前進度宣告。過期 review 的刪除不表示新的功能／效能驗收通過。P1 的 function-verified 只涵蓋本檔「最新已驗證範圍」列出的項目，`last-release-good`、promotion、效能與 P7 防護強度各自另驗。

## 2026-10-22 進度追加：T3 arena 邊界已實作，完整資格驗收中

本節為 2026-10-22 的新增狀態；前述 2026-10-18 結果與失敗紀錄保留原樣。P2 仍 in progress，T4 尚未開始。

- `8f19433` 依 ADR-005 §6 將 arena 模式的注入 `Frames`／`FrameArena` 設成精確 Java-only 邊界；12 方法逐項報 `JAVA_ONLY_FRAME_LIFECYCLE`，三個 initializer 維持 `INELIGIBLE_MEMBER`。明確要求邊界方法轉 Native 時，在 candidate 發布前精確拒絕。fresh 預設及業務方法的明確選取要求不變。
- 新正式工具 SHA-256 `3ac4bfd6fdb2afaa0167b38f1525c35dcc851dcba4f172e94c01bd1ce6a647cf`，由獨立乾淨 `8f19433` checkout 建置，副本在 `.evidence/native-optimize/p2-t3-tool-3ac4bfd6/facet-native.jar`。舊 `05631d0d` 與其失敗 run 均保留。
- focused：原失敗的 arena-recursion-depth × vm-native 在預設 stack 通過，JDK 8 重播通過；fresh 的同一 focused 案例也通過。四個 CLI 明確 Native 選取負例均精確拒絕，既有 output 未覆寫、不存在 output 未發布。邊界兩個 class 的位元組保持原樣，runtime Native 方法數 46→34，這項覆蓋差異必須另列。
- 乾淨來源 `:facet-native:check` exit 0，19 task 全執行：75 contracts、700 remapper、1361 stub、593 arena、128 injection、10 harness tests、9 output cases、23 report cases，以及原有 25×2 矩陣。結束後 jar 仍等於 `3ac4bfd6`、checkout 仍乾淨。這些分母不代替完整 46×3。
- `6e5c718` 補上內建 check 的凍結入口：新增 freezeDifferentialTool，verifyDifferential 明確傳 --tool-jar。實際 freeze 與接線 probe 通過；probe 不執行矩陣。此獨立 harness commit 不替換本輪正式工具身分。
- 正式 fresh／arena 各 46×3 矩陣仍在執行，完成後各自接 JDK 8 重播與 error-observation 獨立 oracle。**目前只算修正已實作及 focused 驗證，不宣稱 arena 已完整 function-verified。** 尚未建立新的完整資格 index／tag。
- stack 診斷：原 C interpreter entry 至少 12,560 B，acquire 三層至少增加 37,680 B 瞬間用量；原始 assembly、42 次掃描、舊 fresh JDK17 預設 stack 一次失敗均保留。JDK8 JNI 原始診斷有 13 個 JDK NetworkInterface 警告，另以既有明確分類確認業務輸出相符，不覆寫原 log。
- [本輪紀錄](P2-T3-ARENA-BOUNDARY-2026-10-22.md)，證據與收據在 `.evidence/native-optimize/p2-t3-stack-cost-20261022/`。未重跑正式 benchmark、產品、retention、10 seed 或第二台機器；不宣稱效能、防護或 promotion 通過。完整資格完成後才續 T4。

## 2026-10-22 進度追加：完整 run 證明 Java-only 邊界不足，Native frame 修正中

`3ac4bfd6` 的 fresh、arena 完整矩陣都結束為 45 match＋1 run-failed，exit 1；失敗均為 arena-recursion-depth × vm-native，在 unwind64 經 VM.run 進 Native Pool.code 時 StackOverflowError。此前 focused 的成功與既有 check 通過不能取代這兩次失敗。兩個 JDK8 watcher 因來源未全綠而拒絕資格重播；未建立成功 index／tag。原始 run 與收據保留於 `.evidence/native-optimize/p2-t3-3ac4bfd6-failure-20261022/` 及各 run 目錄。

ADR-005 §7／§8 追加根因與正式方案：小 reference table 原型雖通過 66,319 項 C 檢查，仍保留為探索結果，因其會改變 sweep 頻率。正式 C 修正保留原 768 門檻／770 容量，將 operand／locals 固定陣列改為有界宣告尺寸；目前 C 合約 tiny entry 8608 B、最大 shape 12672 B，舊固定陣列在 tiny entry budget 負例失敗。66,588 項 C root／entry 合約通過，涵蓋 512 live handles、aliases、borrowed roots、最大／無效 shape。新工具與完整資格尚待建立；P2 仍 in progress，fresh 預設不變，T4 尚未開始。

## 2026-10-22 進度追加：T3 Native frame 修正完成限定功能驗證

本節取代同日「修正中」的目前狀態；前述 failed／pending 事件不覆寫。P2 仍 in progress，fresh 保持預設，T4 尚未實作。

- `e22d1a8` 依已驗證 maxStack／maxLocals 配置有界 operand／locals，保留 reference sweep 門檻 768／容量 770。Native C 合約 66,594 項通過；tiny entry sampler 12,656→8,608 B，最大 shape 12,672 B，僅是 mock-JNI C stack 量測，不是吞吐量證據。
- 新正式工具 `ad1058d2e03f5532d3b0c8d4147a43e218a4168cc7400c57602394faea3704a6`，由乾淨 `e22d1a8` checkout 建置，凍結於 `.evidence/native-optimize/p2-t3-stack-tool-ad1058d2/facet-native.jar`。與失敗的 3ac 工具只有 C interpreter 及 provenance 不同。
- 乾淨完整 check exit 0，21 task 全執行；fresh／arena 各 46×3 正式矩陣頂層 46 match，各 110 execution match、14 expected reject、14 skip、0 incomplete selection。每種模式另有 20-process 壓力測試的一半，合計 20 process 全相符（兩 JDK、預設／-Xint／JNI 診斷）。
- 每個模式的 JDK8 原始重播仍 exit 1：152 match、14 expected reject 無產物、14 skip 無產物、4 error-observation oracle mismatch。獨立四模式 JDK8 oracle exit 0，輸出同為 fdb365ae…、兩行版本差異及 completion contract 均核對；沒有把原始失敗改標全通過。
- 每模式 34 個成功 vm-native 格逐項驗證 runtime 選取與 class bytes。arena runtime Native 方法數 34、fresh 46；12 個 Java-only 生命週期方法及三個 initializer 明列。四個明確選取負例精確拒絕、output 保全。此覆蓋差異不得隱去。
- 先前 3ac 的兩份 45 match＋1 failed 完整 run 仍為失敗，小 reference table 原型也未交付。新工具沒有沿用兩者的資格。
- [修正與驗收紀錄](P2-T3-NATIVE-FRAME-2026-10-22.md)、[機讀 index](P2-T3-NATIVE-FRAME-INDEX-2026-10-22.json)；封存 `.evidence/native-optimize/p2-t3-native-frame-qualified-20261022/`，7,598 檔，第二輪 digest 重算零失敗。
- 狀態為 T3 本輪修正 function-verified，**不是整個 P2 完成**；效能／防護 not-evaluated、promotion not-established。未重跑產品、retention、多 seed 或第二台機器。下一步 T4 site metadata／ABI／cache 基礎。

## 2026-10-23 進度追加：P2-T4 site metadata／ABI／cache 基礎完成限定功能驗證

本節為 2026-10-23 的新增狀態；前述 T3 與失敗紀錄保留原樣。P2 仍 in progress，T5 尚未開始。

- `713daa2` 對每個動態 invoke／field 指令記錄穩定 `BridgePlan`（siteId = 原始 bytecode PC），program pool 產生版本化 site table，runtime 以 caller `Context`、實際 `Pool`、`codeId` 與 ABI 驗證 table，並持有 lazy immutable `AdapterEntry` cache。所有 site 仍只走 legacy opcode；typed invoke／field 留待 T5／T6，cache 淘汰／卸載／integrity 留待 T7。`ConversionReport` 新增 ABI／feature／generator／layout／frame mode／invoke／field mode／逐 site 與計數。
- 開發中發現 T4 初版把 erased putfield bridge 的 operand 排成 (value, receiver)，與 `(Object, field)V` descriptor 相反，造成 `bad kind 9`。`713daa2` 改回 receiver-first，`recordSite` 記錄實際 program 順序；`BridgePlanCheck` 同時斷言 direct `PUTF_*`（plain register）與 erased bridge（packed INVOKE_V）佈局。此缺陷在凍結前修正，未進入正式 run。
- 正式工具 SHA-256 `43e108929a043bc7c2acbccf7b9fe3fcb0f581f4e5d6d9e4d195d7a5bf4f72f5`，由乾淨 `713daa2` detached checkout 建置，凍結於 `.evidence/native-optimize/p2-t4-tool-43e10892/facet-native.jar`；provenance `sourceHead` = `713daa2`、`dirtyStatus` 空、51 來源檔。
- 乾淨來源 `:facet-native:check` BUILD SUCCESSFUL 13m 58s，23 actionable tasks 全部執行：75 contracts、700 remapper、1361 stub、593 arena、66,594 項 Native C 合約、192 injection、23 report、9 output、BridgePlan（7 sites：3 erased／4 direct）、ProgramState；內建矩陣 25 match、39 execution match、3 expected reject、0 incomplete。第一次 check 因未設 `FACET_CC` 有 16 個 native CONVERT-FAILED（BUILD FAILED），原始 log 保留為 attempt1，屬環境設定缺漏。
- 完整 fresh／arena 各 46×3：兩者頂層皆 46 match、110 execution match、14 expected reject、14 skip、0 incomplete；第一次在主要 dirty 工作樹啟動的 fresh run 已停止並封存為 `p2-t4-fresh-43e10892-dirty-interrupted`，不列入分母；`report.json` 均記 `source.head` = `713daa2`、`source.status` = `""`、`toolJarSha256` = `43e10892…`。每個 frame 的 34 個成功 vm-native 格逐項驗證：ABI=1、features=1、generator=`facet-vm/2`、site／frame／arena layout=1、typed=refused=0、legacy=requested；兩 run 各 396 sites（297 invoke、99 field）全 legacy。coverage 的 `nativeRuntime` fresh 61、arena 49，差 12 對應 T3 的 Java-only 邊界，必須帶入效能／防護比較。
- 兩個 frame 的 JDK 8 原始重播皆 exit 1：各 184 列中 152 match、14 expected reject 無產物、14 skip 無產物、4 `error-observation` oracle mismatch。獨立 JDK 8 四模式 oracle 兩個 run 皆 exit 0，normalized hash 同為 `fdb365ae…`，completion contract 成立；原始非零結果保留，沒有改標全通過。
- [T4 記錄](P2-T4-SITE-BINDING-2026-10-23.md)；證據在 `.evidence/native-optimize/p2-t4-fresh-43e10892/`、`p2-t4-arena-43e10892/`、兩者 `-replay8`／`-oracle8`、`p2-t4-tool-43e10892/`、`p2-t4-clean-check-713daa2/`，27 檔 hash index 為 `p2-t4-43e10892-SHA256SUMS.txt`（專案根目錄 `sha256sum -c` 全 OK）。
- 狀態為 T4 function-verified，**不是整個 P2 完成**；typed adapter 尚未實作、cache 尚無淘汰／卸載、效能與防護 not-evaluated、promotion not-established。未重跑產品、retention、多 seed 或第二台機器。下一步 T5 typed invoke。

## 2026-10-25 進度追加：P2-T5 typed invoke 完成限定功能驗證

本節為 2026-10-25 的新增狀態；前述 T4 與失敗紀錄保留原樣。P2 仍 in progress，T6 尚未開始。

- 六個 commit 完成實作：`1ed87e5`（runtime：`Isa.TYPED_INVOKE`、`FEATURE_TYPED_INVOKE`、adapter 名稱表驗證、`resolveAdapter` CAS、`VM.run` `invokeExact` dispatch）、`9145d97`（工具：Lifter 路由、`TypedAdapterEmitter`、CodePoolGen ADPTS、`InvokeMode` 選項、`verifyTypedAdapter` 閘門）、`36959d6`（CLI／harness `--vm-invoke-mode`）、`d9936c3`（新增 `typed-interface-caller` fixture，46→47）、`267be11`（harness 模組層預設修正）、`e8ae29f`（report 記錄 pool 實際 feature mask；舊初始值會讓 typed 轉換的證據失真，由 capability checker 抓出）。super／constructor／erased bridge 保持 legacy；`typed-required` 對不符站點在發佈前以 `LiftFail` 拒絕。
- 正式工具 SHA-256 `f82a375ec90e163d0cf6d5a2fcdcc1086755cba579ae552e34f1e9767ec08048`，乾淨 `e8ae29f` worktree 建置（provenance `dirtyStatus` 空、52 來源檔），凍結於 `.evidence/native-optimize/p2-t5-tool-f82a375e/`。invoke 模式預設仍 legacy；arena 仍預設關閉。
- 乾淨來源 `:facet-native:check` BUILD SUCCESSFUL 16m 52s、24 tasks 全執行，內建差分 `source.status` 空：75 contracts、700 remapper、1361 stub、593 arena、66,594 Native C 合約、192 injection、23 report、9 output、BridgePlan＋ProgramState＋TypedAdapter（7 adapters）、harness 10 tests、內建矩陣 25 match／39 execution match／3 expected reject／0 incomplete。
- 正式矩陣四組（fresh／arena × legacy／typed-auto）皆 47 fixture 頂層 match、111 execution match、14 expected reject、14 skip、0 incomplete、exit 0；`source.status` 空、`toolJarSha256`=`f82a375e…`。capability 檢查（腳本存於證據區）四矩陣全過：34 個成功 vm-native cells、396 sites；typed 矩陣 218 typed（全帶 adapter 身分，descriptor 皆精確 `(Frame)V`）＋178 legacy；7 個無 typed site 的 payload 正確發佈 SITES-only pool。
- 四矩陣 JDK 8 原始重播皆 exit 1（154 match、14 expected reject 無產物、16 skip 無產物、4 error-observation 版本文字 mismatch）；獨立 JDK 8 四模式 oracle 皆 exit 0，normalized hash 同為 `fdb365ae…`，completion contract 兩 JDK 成立。原始非零結果保留。
- hash index `.evidence/native-optimize/p2-t5-f82a375e-SHA256SUMS.txt`（10,750 檔，`sha256sum -c` 全 OK）。[T5 記錄](P2-T5-TYPED-INVOKE-2026-10-25.md)；開發期事件（dirty-source、stale-report-features、zig spawn 暫態、外部 SIGKILL、DLL 載入暫態拒絕）全數封存原樣並記於該檔 §6。
- 狀態為 T5 function-verified，**不是整個 P2 完成**；typed field 未實作、adapter cache 無淘汰／卸載／integrity（T7）、效能與防護 not-evaluated、promotion not-established。未重跑產品、retention、多 seed 或第二台機器。下一步 T6 typed field。

## 2026-10-25 驗收追加：T5 protected receiver 回歸，資格暫停

本節取代前節對 T5 可直接接續 T6 的判讀，保留全部原始交付及成功／失敗證據。使用者要求驗收 T1～T5；完整結果見 [T1～T5 驗收審查](P2-T1-T5-ACCEPTANCE-REVIEW-2026-10-25.md)。

- T1～T4 既有交付範圍有證據，七項聚焦驗證重跑 BUILD SUCCESSFUL。T5 **未達標**：以正式凍結工具 `f82a375e` 重現合法跨套件 protected virtual 呼叫的回歸，plain／legacy 在 JDK 17 與 8 都輸出 `42`，fresh／arena 的 typed-auto 轉換皆 exit 1。adapter 把 receiver checkcast 成 symbolic superclass，遺失 caller subclass 的 verifier 型別，candidate gate 報 `VerifyError: Bad access to protected data in invokevirtual`，沒有發布錯誤成品。
- 反例及 log 在 `.evidence/native-optimize/p2-t1-t5-review-probe/`。先修復 receiver 決策或明確保留合格 legacy 路徑、補正式 corpus，再以新凍結工具重驗相關雙 JDK／矩陣；本次沒有修改產品程式。
- 更正 T5 分母：四矩陣各為 **111 execution match、14 expected reject、16 not selected = 141 格**。逐模式 vm 41／6／0、native 36／2／9、vm-native 34／6／7。前節的 14 skip 與 T5 文件的 0 skip／舊逐模式數字均錯；47 fixture 合約 match 的原始結果仍成立。
- 更正 T5 文件來源 commit：實際為 `e8ae29fa5b7ef3d8950421cfc448fa2658b14a1b`，文件 §1 的 64 位來源值錯誤。工具 SHA-256 正確，provenance 乾淨；10,750 個封存檔案重新計算皆相符。
- 驗收結果與分母／hash 稽核保存在 `.evidence/native-optimize/p2-t1-t5-review-20261025-*`。本次沒有重跑完整四矩陣、產品、效能或防護；沒有提交、推送或改預設值。

## 2026-10-27 進度追加：T5–T10 開發中斷與交接

本節只記錄中斷狀態；前述 T5 交付與 2026-10-25 驗收段落全部保留。**本輪沒有執行任何編譯、建置、測試、差分 run、benchmark 或 replay。**

- 依使用者指示一次開發 P2 T5–T10（先不跑測試，之後再測試收斂）。開發中途因代理額度用盡而停止，使用者要求立即暫停並撰寫交接。
- 還原點：分支 `codex/native-optimize-project-p2-t5-t10` 的 `e1ab195`（只含 2026-10-25 驗收文件與本檔追加）；固定分支 `restore/p2-before-t5-t10-20261027` 指向同一 commit。所有開發變更仍未提交、未 stage。
- 已寫入工作樹但未驗證：T5 receiver 決策改為 declaring-aware `plan.receiverType`；T6 typed field（`Isa.TYPED_FIELD=160`、`COUNT=161`、`FEATURE_TYPED_FIELD=1<<2`、`[TYPED_FIELD, originalPc]`、`--vm-field-mode` 全鏈路）；T7 發佈前 checksum 與每 64 次 entry 核對、鎖外建構／短鎖發佈；`differential-check.py` 獨立模式轉發與 `generatorMain`；49 fixtures（新增 `typed-protected-receiver`、`typed-fields`）；`check-p2-evidence.py`、`qualify-p2.py`、benchmark 八組與 T10 收尾工具。
- 未完成：`verifyRuntimeLifecycle` gradle 接線、編譯、`:facet-native:check`、P2 雙 JDK 矩陣、benchmark、T10 收尾、獨立靜態審查。`f82a375e` 只代表舊 T5 工具，不得沿用於新程式。
- 完整清單、凍結介面、風險與續作順序見 [T5–T10 交接](P2-T5-T10-HANDOFF-2026-10-27.md)。狀態仍為 P2 in progress；沒有新的 function-verified、performance 或 promotion 宣稱。

## 2026-10-29 進度追加：恢復 P2，獨立部分版本交付

使用者授權繼續完成 P2，先寫完邏輯、最後集中驗證，並以可投入生產的部分最佳化版本為目標，不等待整體 P3～P10。範圍與驗收規則見 [P2 部分版本交付](P2-PARTIAL-DELIVERY-2026-10-29.md)。

- 沿用 `codex/native-optimize-project-p2-t5-t10`；原始 48 個 WIP 檔案已備份至 `.evidence/native-optimize/p2-resume-20261029-161703/`，副本逐檔 SHA-256 相符。原始 `e1ab195` 還原點保留。
- 補生命週期與模式選項的 Gradle 閘門接線；分組提交實作 checkpoint。此事件建立時尚未編譯或執行任何測試，所有新邏輯仍是 implemented-unverified。
- 生產候選以 Windows x64、JDK 8／17、既有 Tenacity 凍結輸入為界。現階段不改預設、不沿用舊工具資格、不宣稱 P2 完成或 promotion-ready。

### 2026-10-29 邏輯整合 checkpoint

- 已將原始開發分成 `7e5b58c` runtime／生命週期、`78a5680` typed field／receiver、`21f77a8` 資格工具、`ef24731` benchmark／收尾工具、`3e7a7f8` 文件五個 commit；各 commit 明列未驗證及相依回滾順序。
- 新增 Java 8 專用 runtime 合約編譯與 ProgramState／RuntimeLifecycle／FrameArena 三個執行閘門，完整 check 必須提供 `-Pp2Java8=<java.exe>`。新增 benchmark 工具合約閘門。
- 產品驗收改為要求 `.evidence/native-optimize/` 內的乾淨來源凍結工具，明確傳 frame／invoke／field 模式與可選 runtime Native 化；啟動工具可指定 payload JVM，保留同一產品輸入與原始結果。
- 本 checkpoint 的邏輯已整合；接下來才開始編譯、聚焦合約及矩陣。尚無新的功能、效能、產品或發佈資格。

### 2026-10-29 集中驗證第一輪：新反例與修正

- 編譯（含 benchmark、release-8 runtime 合約）通過。`ec17e55` 修正 hidden field setter 的測試預期；`2ab2d93` 在發佈前拒絕 caller 解析到另一個 Frame loader；`345fc12` 修正 Gradle Java 8 啟動器。雙 JDK ProgramState 251、arena 593、六個 child loader／兩個長命 thread pool 的 12／12 weak roots 均有聚焦證據。
- 第一輪完整 check 遭 Windows sandbox 的 Zig cache 寫入 `Unexpected` 失敗後停止，保留 `full-check-attempt1.log` 與 `check-1793205039446/`。第二輪改本機執行，Native 轉換可成功；後因下述候選缺陷主動中斷，不能稱完整 check 通過。
- 舊候選工具 `7eac1b32b5b14bcc695eea77d3cb13ddf6323db4ea920230598ded2e6d6cdb47`（乾淨來源 `345fc12`）已建 50 個 benchmark 變體（5 seed × plain／P1／8 組）。精確結果診斷共 1,700 格，1,660 passed、40 個 typed-invoke authorization 失敗；原因為 runtime 拒絕合法 char 回傳的 JVM int stack kind。`fb660e9` 修正，ProgramState 合約增至 265，雙 JDK 通過；新增正式 `typed-narrow-returns`（corpus 49→50），同時涵蓋生成的 WIDE IINC。
- 同工具 combined 三模式聚焦矩陣：arena-recursion-depth 與 typed-protected-receiver 各三格 match；typed-fields 的 native match、vm／vm-native run-failed。診斷觀察欄位 `i` 被寫成 53191 而非 -12345，根因為既有 SIPUSH 無號解碼；`ff85ae7` 修復 SIPUSH／WIDE IINC，131,329 項立即值合約通過。沒有將舊候選改標通過。
- 證據入口 `.evidence/native-optimize/p2-resume-20261029-161703/`、`p2-benchmark-exact-7eac1b32/`、`p2-combined-focused-7eac1b32-attempt1/`、`p2-field-diagnostic-7eac1b32/`。新凍結工具及完整重驗尚待建立。
- 資格工具新增明確 `--backends vm`（預設仍三後端）與有限並行，保留完整 50 corpus／八組／十 seed 的 full 要求。Java VM 資格不得被讀成 Native／vm-native 資格；產品、效能、retention 與回滾仍是獨立閘門。

### 2026-10-29 集中驗證第二輪：功能收斂，限定版本驗收進行中

- 正式候選工具凍結為 `c942f755ec2b6282a3c6f12b3a05de55f7f29b04b26f50fc7d7deeb3a0d4048f`，乾淨 build source `31eed41091bf648fcf0ec8c60ed857ba14f23c96`，副本位於 `.evidence/native-optimize/p2-candidate-tool-c942f755/`。之後 fixture／驗收工具／文件 commit 不替換此工具身分；`runtime-source-binding.json` 另核對 production source 與凍結來源。
- 完整 `:facet-native:check` **BUILD SUCCESSFUL，35 tasks executed，48m41s**，含 Java 8 runtime 合約。ProgramState 265（雙 JDK）、FrameArena 593、Bytecode 131,329、Native C 66,594；六個 child loader／兩個長命 pool 的 12／12 weak roots 有卸載證據。log：`p2-resume-20261029-161703/full-check-attempt3.log`。不由此推論任意輸入語意等價。
- 新工具 17 工作負載 × 5 seed × 10 變體 × 2 JDK 的精確 oracle **1,700／1,700 passed**（每格 1,024 case）。六個聚焦 fixture × 八組的雙 JDK smoke 通過；`typed-narrow-returns` 前兩次因 fixture 超出 maxLocals 200 邊界而 METHOD_LIMIT 拒絕的失敗保留，第三次使用仍會生成 WIDE IINC 的 local 1，雙 JDK 通過。
- full Java VM 資格：50 fixture × 8 組 × 10 seed，JDK 17 **80／80 矩陣、3,520 execution match、480 expected reject、0 skip／failed**；此事件時 JDK 8 尚在重播，不能提前標 full function-verified。JDK 8 的 error-observation 只允許固定兩行 ClassCastException 版本文字差，原始 replay exit 1 仍保留，再以明確版本 oracle 核對。
- Native 互通補充證據：完整 check 的 fresh／arena 各六 fixture × 三 backend，以及 reference-roots 三 backend 均通過；fresh／arena 另有 JDK 8 replay。這些是有限子集，不能擴張為十 seed 三後端完整資格。
- 產品凍結輸入 `product-20261014` 的五種模式完成轉換／複製，兩個 start probe 為明確 INVOKEDYNAMIC expected reject。三種保護模式均完成受控必要場景；限定交付只採 Java VM 的六個選取方法（6／6 converted、117 typed invoke、84 typed field、30 legacy、0 refused）。JDK 8 場景涵蓋 95 module、Discord 受控分支、world rotation、listener 與 config；由 harness 終止仍在執行的遊戲，不能把程序 exit 1 當一般正常退出或產品吞吐量證據。
- `p2-rollback-drill-c942f755/` 已在隔離 active 目錄演練 candidate → P1 整組 JAR／tool／capability 切換，同 policy，candidate 與基線場景皆通過；未修改實際 production 部署。
- retention 原八筆結果 **6 passed、2 failed**：vm-native 在 JDK 17／8 各 900 秒逾時，分別只完成 7／8 checkpoint。原失敗不改標。限定 Java VM 的 plain／vm × 雙 JDK四筆皆完成，共 **16,000,000 iteration**，正成長界線與 ROOTS_OK 重算通過，見 `p2-scoped-retention-c942f755/`；本次部分版本因此排除 Native runtime promotion。
- 單 seed 配置診斷：invokeField 在 JDK 8／17 的 P1 分別 448／456 B/op，P2 fresh legacy 488／496 B/op，combined 24／32 B/op；fresh 有退步，combined 並非零配置。JDK 17 JFR 觀察 fresh Frame／陣列、legacy boxing 與 combined 殘餘 Lookup 配置；JFR sandbox 暫存權限失敗保留，另以本機 attempt2 取樣。這些是機制診斷，並非正式耗時宣稱。
- `ba3280b` 固定部分版本效能 profile（完整 runner 預設仍 17 項），`3e5b3b0` 新增從 raw evidence 重算的限定審查器；18 項工具合約通過。兩個正式 session 的門檻已在量測前固定：invokeField、5 seed、八組加 plain／P1、每 session 400 fork、每 fork 5×1s warmup／5×1s measurement、兩個 JDK 各 session 的 combined 對 P1 ratio ≤ 0.8 且 95% CI 上界 < 1。等待完整功能重播結束後才開始；100ms JMH harness smoke 不採為正式效能證據。
- 狀態仍為 **P2 部分 Java VM 版本驗收中**；完整 P2 三後端／全工作負載效能、第二台機器、P3～P10、防護提升與全域 promotion 未完成。原失敗、工具身分、預設組態與歷史 tag 均保留；沒有 push／merge／部署。

### 2026-10-29 Java VM 功能資格完成

- `p2-vm-full-c942f755-attempt1/report.json` 最終 **passed**：80 planned／80 completed／80 passedDualJdkMatrices，50 fixture × 八組 × 十 seed；matrixTotals 為 3,520 execution match、480 expected reject、0 not-selected／failed，102,354 個 artifact hash。八十筆原始 JDK 8 replay 的固定文字差異及各版本 oracle 都保留。
- 結合前節完整 check／生命週期、產品必要場景、有限 Java VM retention 與整組回滾，可將工具 `c942f755` 標為**限定 Java VM 範圍 function-verified**。這不改寫 qualifier 的 matrix-only／其他閘門獨立契約，也不授予 Native／vm-native、任意新輸入或全域 release 資格。
- 第一個正式 invokeField session 已啟動，第二個按相同固定預算依序執行。此刻效能仍 pending，第二台機器與全域 promotion 仍未完成；後續以實際結果追加，不修改本事件。

### 2026-10-29 正式效能結果：c942f755 未達 20% 啟用門檻

- 兩個不重疊 session 都完成固定預算：共 800 independent fork、200 verification、2,000 fresh-JVM startup、2,200 allocation；沒有執行失敗。原始資料在 `p2-invoke-field-formal-c942f755-session1/`、`session2/`；重算報告為 `p2-invoke-field-summary-c942f755/summary.json`。
- combined 對 P1 的配對耗時比：session1 JDK 8 `0.83984 [0.81039, 0.86902]`、JDK 17 `0.93001 [0.88706, 0.98052]`；session2 JDK 8 `0.85707 [0.82711, 0.89201]`、JDK 17 `0.91210 [0.88704, 0.93717]`。四組 CI 支持改善，但**四組均未達點估計 ratio ≤ 0.8 的固定門檻**。完整版本比較不是單一 arena 機制歸因。
- `p2-invoke-field-release-review-c942f755/report.json` 正式標為 **failed**。既有 raw summary 的 pending 狀態、未通過門檻與 Native retention 失敗都保留，沒有事後降低要求。P2 fresh legacy 的時間亦比 P1 退步約 10～16%，不能推薦為效能升級組態。
- `c942f755` 與限定 Java VM function-verified tag 保留為可回復的功能基線；尚無 release-good／效能啟用資格。部分版本封包僅 staging，缺少最終 MANIFEST 時核對工具會拒絕其為完成交付。
- 下一個有限實作候選：Context 的 program／constants 熱讀目前每次 VM entry 各取得一次 monitor；評估不可變 cache snapshot 的 volatile 發佈，保持 caller／Pool identity、建構在鎖外、canonical publication、完整 integrity 與卸載契約。是否能達標須用新工具、新 run 重驗，不預先宣稱收益。

### 2026-10-29 熱讀快取候選：功能重驗後段，正式效能待執行

- 保留原分支與 `c942f755` 失敗門檻事件後，另開 `codex/native-optimize-project-p2-hot-cache`。`de01195` 只改 Context 快取與對應生命週期測試：Pool identity 索引以不可變快照／volatile 發佈，各 Pool 的 codeId row 使用 ConcurrentMap／putIfAbsent，命中讀取避開 Context monitor；Pool accessor、metadata 驗證與 constants 複製仍在發布鎖外。沒有移除 integrity、caller／Pool／site／ABI 檢查。
- 新增持有 Context monitor 時的跨執行緒熱讀、equals/hashCode 相同 Pool 的身分隔離、同 Pool／異 Pool 的併發新增；雙 JDK ProgramState 265、生命週期及 12／12 卸載觀察通過。`5b5ae6a` 另修收尾工具誤把 `expectedReject` 觀察值視為 expected／actual 計畫分母；限定完整 outcome schema 並驗證格數分割，19 項工具合約通過。原 false-pending 審查保留，這項修正不會讓未達 20% 的舊候選通過。
- 新工具 **`d48b80e0bce65a6657c3b017283d48837059d9d5574f00ec52af2f3c3b1ca2ff`**，乾淨 build source `de011952bcf3cf25159a3bebec5150ce40c0eb8d`，凍結於 `p2-hot-cache-tool-d48b80e0/`。`p2-hot-cache-source-de01195/source.json` 在後續驗收工具修改前凍結；benchmark orchestration source 另為 `5b5ae6a`，不可混稱工具 build HEAD。
- 新工具完整 check **BUILD SUCCESSFUL，35 tasks executed，46m51s**，含擴充雙 JDK runtime 合約、C 66,594、StubEmitter 1,361、Bytecode 131,329。full-check receipt 位於 `p2-resume-20261029-161703/hot-cache-full-check-result.json`。fresh／arena 六 fixture 三後端子集另有 JDK 8 replay，皆通過，仍只屬有限 Native 互通證據。
- 新工具 17 工作負載 × 5 seed × 10 變體 × 2 JDK，精確結果 **1,700／1,700 passed**，同時與 plain 逐格核對。Java VM retention 事前固定為 plain／vm × 雙 JDK 四程序、1,600 萬 iterations；全部完成且正成長在原界線內，見 `p2-retention-vm-d48b80e0/`。此輪沒有重跑或提升 Native runtime retention。
- 原產品政策完整保留：除六個 Java VM 選取外，`SecureNames.keyPartA/keyPartB` 兩個純計算方法仍要求 `legacy-native`。新產品組合 **8／8 converted（6 java-vm、2 legacy-native），0 reject／incomplete**，runtime 保留 Java、`nativeizeRuntime=false`；JDK 8 必要場景與整包切回 P1 均通過，見 `p2-product-composition-review-d48b80e0/`。這是固定產品兩個既有 Native 方法的相容性驗收，不能擴張為通用 Native／runtime Native 化資格。
- 組合回滾第一輪在 JVM 啟動前因隔離副本缺少 observer 所需 `facet-vm/capability.json` 失敗；原紀錄保留於 `p2-rollback-composition-d48b80e0/`。attempt2 複製各階段真正 VM／Native capability 收據後，candidate／P1 兩階段皆通過；未修改原產品工作區或實際部署。Java VM-only 組合亦有獨立成功場景與回滾。
- 本事件時，新工具 full Java VM 的 JDK 17 階段 **80／80 矩陣通過**，JDK 8 正在重播；完整 function-verified 與正式效能仍待最終報告。新 profile 已在量測前固定，與舊候選相同 workload／20% 門檻／兩 session 預算；等待所有功能工作結束後才量測，不由移除 monitor 直接宣稱加速。

### 2026-10-29 d48b80e0 Java VM 功能資格完成

- `p2-vm-full-d48b80e0-attempt1/report.json` 最終 **passed**：80 planned／80 completed／80 passedDualJdkMatrices；3,520 execution match、480 expected reject、0 not-selected／failed。全部 JDK 8 原始 replay、固定文字差異及版本 oracle 保留。
- `hot-cache-functions-ready.json` 核對新工具的完整 check、全矩陣、1,700 精確結果、四程序 retention、VM 產品場景／回滾、配置堆疊、50 變體及工具 provenance 的來源檔 hash 後通過；額外原政策 Native key 組合與有限 Native 三後端雙 JDK 互通證據另列於 `hot-cache-functional-supplement.json`。
- 可將 `d48b80e0` 標為**限定 Java VM 範圍 function-verified**。正式效能仍待兩個新 session；runtime Native 化、通用 Native 資格、其他工作負載耗時、第二台機器、防護提升與全域 promotion 維持未完成。舊候選未達標事件不變。

### 2026-10-29 d48b80e0 正式效能結果：仍未達啟用門檻

- 新候選兩輪各 400 fork、100 verification、1,000 startup、1,100 allocation 均完成，無程序失敗。combined 對 P1：session1 JDK 8 `0.82322 [0.79880, 0.85197]`、JDK 17 `0.85124 [0.83635, 0.86593]`；session2 JDK 8 `0.80300 [0.79779, 0.80806]`、JDK 17 `0.84012 [0.82863, 0.85161]`。
- 四組 CI 都支持改善，但點估計仍全部高於事前固定的 `0.8`。`p2-invoke-field-release-review-d48b80e0/report.json` 為 **failed**，後續收尾工具因此沒有建立 ready 結果；原資料不改寫，不因接近門檻而四捨五入通過。
- `d48b80e0` 功能資格與回滾材料保留。下一個有限候選只處理重複 constants 查表：讓已綁定 caller／Pool／codeId 的 ProgramState 延遲保存同一份 canonical resolved constants，維持原解析時點、成功才快取、失敗可重試及全部 integrity／Frame 檢查。先做固定的小型方向診斷，正式資格與兩 session 門檻仍用新工具完整重驗。

### 2026-10-29 constants 與 typed dispatch 查表候選

- `d95ffd3` 讓 ProgramState 在原解析時點延遲保存 canonical constants；併發首用、lazy row alias、解析失敗後重試及 caller／Pool／codeId 隔離測試已加入，雙 JDK 聚焦合約通過。原型工具 `5428d0c1` 的短版方向診斷完成 40 fork，JDK 8／17 配對耗時比為 `0.81273`／`0.83109`；這是低於正式預算的探索結果，沒有正式效能或交付資格。
- `0604c09` 再將 typed dispatch 的 site ID 二分查表改為已驗證 PC 的直接索引；記憶體大小由 code 長度限制，不依 opaque site ID 配置。保留 opcode／PC／site ID 身分核對、code operands、checksum 與每 64 次 entry 的 integrity 檢查。新增最大 site ID、無效 PC、錯誤身分及索引損壞負例。
- 此改動雙 JDK 各 **290 項 ProgramState**、生命週期與 **12／12 weak roots** 通過；聚焦建置 11 tasks 全執行。新工具凍結為 **`4f6b185268fb4da7cdbaaa4915ef553bb54039ac7a1fbe04dfe6498a341c7ff4`**，乾淨 build source `0604c0954ae69b88d86ccb896ca7eb73d1e64803`，來源快照為 `p2-pc-index-source-0604c09/source.json`。
- 此事件建立時，50 個比較變體已建立，短版方向診斷執行中；完整 check、十 seed 雙 JDK 資格、產品組合、retention、回滾與兩輪正式效能均須以新工具重驗。前兩版 failed review 與原有 function-verified tag 保留，未改門檻或預設，未建立 release-good。

### 2026-10-29 recent-program 候選：完整 check 通過，雙 JDK 重播中

- `4f6b1852` 短版 40 fork 結束，JDK 8／17 配對耗時比為 `0.72789`／`0.82145`，僅作方向診斷。`472d106` 再加入 caller Context 自有的單列 recent-program hint；只保存已發布的 canonical ProgramState，命中時核對實際 Pool identity 與 codeId，其他情形仍走原 index／ConcurrentMap。沒有新增 ThreadLocal／全域 loader map，也沒有省略 Frame、site、ABI 或每 64 次 entry 的 integrity 檢查。
- 新增等值不同 Pool、同 Pool 不同 codeId、最大 codeId、重複命中、失敗後重試、失敗不得污染既有 row、熱讀不等 Context monitor 與 integrity 週期測試。既有併發新增與 child-loader 卸載測試繼續執行；雙 JDK 聚焦 ProgramState 各 290 項及生命週期通過。
- 新工具 **`3651da20b5105cf253d8a3a60c996537787a4fe43f8aba49b073cd7a30418d09`**，乾淨 build source **`472d1065982e72ade4122825926a27f16a72eaac`**，凍結於 `p2-recent-program-tool-3651da20/`；來源快照 `p2-recent-program-source-472d106/source.json` 的 SHA-256 為 `010835789d43e0f140c4f5710d5784f401fea0253095e9a723381c30535afc3b`。後續文件 commit 不替換此工具 build 身分。
- 短版方向診斷完成 40 fork，JDK 8／17 耗時比分別 `0.71596`／`0.73561`。這些結果低於正式預算、沒有正式 CI 或啟用資格；據此啟動完整新工具驗收，沒有降低既定門檻。
- 完整 `:facet-native:check` **BUILD SUCCESSFUL，52m15s、33 tasks 全執行**。另有先前 11-task 聚焦建置／JAR 凍結；完整 check 明確排除已完成的 `jar`／`writeBuildProvenance` 兩項，開始與結束均核對 build/libs 及 differential 凍結副本仍為 `3651da20`，沒有重建後沿用舊 SHA。收據為 `p2-resume-20261029-161703/recent-program-full-check-result.json`。
- 該 check 另確認 Native reference／frame 66,594、StubEmitter 1,361、Bytecode immediate 131,329、雙 JDK ProgramState 各 290；長命兩個 thread pool／六個 child loader 的 weak roots 兩 JDK 各 12／12。fresh／arena 各六 fixture 三後端子集完成；其 JDK 8 重播仍另列，不能當作通用 Native 資格。
- 新工具精確結果 **1,700／1,700 passed**；四程序 Java VM 有限 retention 共 **1,600 萬 iterations** 完成並符合原成長界線。原產品 **8／8 converted（6 Java VM、2 Legacy Native），0 rejected／incomplete**，runtime 保持 Java；VM 與組合版必要場景、兩組 candidate → P1 整包回滾及產品審查均通過，報告均以 `3651da20` 分開保存。
- JFR 短探針 attempt1 的 combined 沒有 payload stack 樣本，但同執行緒計數器仍約 32 B/op；原報告保留。attempt2 對九個模式採相同 3×1s 暖身／5×1s 非 fork 診斷，只為延長配置取樣，不當正式耗時證據；取得 fresh Frame 943、arena legacy boxing 1,672、combined Lookup 471 筆相關樣本。沒有以零樣本宣稱零配置，正式審查使用 `p2-allocation-jfr-3651da20-attempt2/report.json`。
- **此事件時**，主要 JDK 的 80／80 矩陣均完成，JDK 8 正在串行重播與固定版本 oracle 核對；最終雙 JDK 資格、兩輪正式效能、封包與新 tag 都仍 pending。正式 profile 在量測前凍結於 `p2-resume-20261029-161703/formal-3651da20-setup/profile.json`，等待所有功能工作結束；門檻仍是四組 combined／P1 ratio ≤ 0.8 且 95% CI 上界 < 1，各 session 400 fork。
- 原型與失敗工具、舊 function-verified tag、原 Native runtime retention 逾時都保留。來源修正可按相依順序回復 `472d106` → `0604c09` → `d95ffd3`，之後仍須新建置／新驗證；產品回復使用已演練的 P1 整包，不能只換單一 runtime class。本輪沒有 push、merge、部署或全域 promotion。

### 2026-10-29 3651da20 功能資格完成，正式第二輪中斷後完整重跑

- `p2-vm-full-3651da20-attempt1/report.json` 最終 **passed**：80 planned／completed／passedDualJdkMatrices，3,520 execution match、480 expected reject、0 not-selected／failed；102,435 個 artifact hash。80 份原始 JDK 8 replay 及固定版本 oracle 都保留，未改標原始非零退出碼。
- 完整 check、1,700 精確格、四程序有限 retention、原六 VM 加兩 Legacy Native 產品組合及回滾、配置堆疊、fresh／arena 有限 Native 子集的 JDK 8 重播全部完成。`recent-program-functions-ready.json` 與 `recent-program-functional-supplement.json` 為 passed，52 個 provenance production source 路徑 hash 相符。可認定新工具在**限定 Java VM 範圍 function-verified**；效能／封包／全域 promotion 另列。
- 正式 session1 完成全部固定預算：400 fork、100 verification、1,000 startup、1,100 allocation，狀態 `measured-not-qualified`，原始資料保留，尚未單獨授予效能通過。
- session2 首次執行在第 297 個 fork 的暖身中斷。後續查到 296 份完整 fork command 收據（exit 0），該 fork 的 JMH JSON 為空，日誌停在 warmup 4；觀察時已無對應自有 Python／JMH 程序，**中斷原因未知**。`session2/INTERRUPTION-RECEIPT.json` 保存當時觀察與 hash，原資料不改寫，也不計為完整 session。
- 以新 `p2-invoke-field-formal-3651da20-session2-attempt2/` **完整重跑第二輪**，保留第一輪；沒有拼接前 296 份、變更 seed／runner／工具或降低門檻。事前替代契約位於 `formal-3651da20-session2-attempt2-setup/replacement-contract.json`；重新記錄環境並核對原 profile、runner／common／reader、工具／variants 與 production source hash。此事件時新第二輪正在執行，正式效能、封包與新 tag 仍 pending。
- 原等待中的後處理程序亦已消失，另在其目錄追加 interruption 收據；新的 `post-3651da20-attempt3/` 只等待「完整第一輪＋完整替代第二輪」，再重算 summary／review／closeout。原中斷紀錄會隨交付索引保存；未推送、合併或部署。

### 2026-10-30 3651da20 限定部分版本交付完成

- 完整替代第二輪已完成原固定預算，與完整第一輪合計 **800 fork、200 verification、2,000 startup、2,200 allocation**。原中斷第二輪的 296 個完整 command 與未完成 fork 不在此分母內，收據與原始檔保留。
- `p2-invoke-field-release-review-3651da20/report.json` **passed**，從兩輪 raw evidence 重算後四組均達原門檻。session1 JDK 8 `0.69341 [0.67064, 0.71072]`、JDK 17 `0.75505 [0.74160, 0.76684]`；替代 session2 JDK 8 `0.68758 [0.61498, 0.76125]`、JDK 17 `0.77159 [0.76033, 0.78166]`。只宣稱固定 `invokeField` profile 的耗時降低約 **22.8%～31.2%**；沒有事後降門檻、減少 Native 選取或擴張為產品／其他工作負載速度。
- 配置消融、JDK 17 堆疊與有限 VM retention 審查通過。正式計數器 combined 約 JDK 8 24 B/op、JDK 17 32 B/op，仍非零配置；fresh legacy 的配置增加保留。原始 summary 的全域 pending 維持原樣。
- `p2-scoped-closeout-3651da20/results.json` 為 **ready-for-scoped-review**，五類報告與來源／工具／產物 hash 全部核對，unresolved 空；`post-3651da20-attempt3/report.json` 同狀態、exit 0。全域 promotion 與防護強度欄位仍 blocked／not-evaluated。
- 實際交付 ZIP `.evidence/native-optimize/p2-partial-product-3651da20.zip`，**254,406,430 bytes**，SHA-256 **`f429a7384474660f846b28b77d6d35467995a3ca390e7f329ea765876c328f96`**。原目錄與新解壓目錄各 **415 檔**通過 PowerShell verifier，ZIP CRC 通過；`partial-package-verified.json` 為 scoped-package-verified。最終 MANIFEST 已建立，舊失敗候選封包與 MANIFEST／tag／receipt 未覆寫。
- 工具仍是 `3651da20…`、乾淨 build `472d106…`；產品範例為原六 VM 加兩 Legacy Native policy（runtime 保持 Java），另附實際演練的 P1 整包回滾。全域 fresh／legacy／legacy 預設不變；使用本版需明確提供 arena／typed-auto／typed-auto 三選項。
- function-only tag `native-opt/p2-java-vm-function-verified-2026-10-29-recent-program` 指向 `c2d8978`；本次最終文件 commit 後另建立限定交付審查 tag `native-opt/p2-java-vm-partial-reviewed-2026-10-30`。此類 tag 不等於全域 promotion-ready。
- [交付說明](P2-SCOPED-DELIVERY-2026-10-30.md) 與 [機讀索引](P2-SCOPED-DELIVERY-INDEX-2026-10-30.json) 記錄全部身分、四組 CI、main 差異與回復方式。原始 run 留在專案證據區；封包包含報告與來源快照，並非完整可攜 raw evidence 封存或完整遊戲安裝。
- 狀態為**本次限定 Java VM 部分版本交付完成**。整個 P2 三後端／全工作負載、通用 Native／runtime Native 化、第二機、長期實際產品環境、P3～P10、P7 防護提升與全域 promotion 仍未完成。沒有 push、merge 或 production 部署。

### 2026-10-31 Facet 參數註解寫檔修復（Tenacity 全庫整合）

- Tenacity 保留全部第三方類別後，Facet 在 ParameterAnnotationsAttribute.collectUsedConstants 越界。單參數、單執行緒的最小案例同樣失敗；另有三參數含空槽、RUNTIME／CLASS annotation 與 class-valued 常數的回歸。原失敗證據保留於 .evidence/tenacity-reenable-20261030/parameter-upstream-red/。
- 原外層 i 未隨 n2 前進，內層無條件迴圈最終存取下一個不存在的參數列。修正為逐參數列／逐 annotation 收集常數，不刪 metadata。這是 Facet 前端修復，未改 VM／Native production source 或 runtime。
- scripts/facet-parameter-annotations-check.py 對舊凍結 JAR 重現失敗；修復版 serial／parallel 兩輪皆通過 Java 8 反射值、參數槽位、方法結果及 javap 的可見／不可見參數註解檢查。聚焦 build :jar --rerun-tasks 成功，3 tasks executed、43 秒；green 收據在 parameter-upstream-green/report.json。完整 Tenacity 全庫／產品／效能資格仍待後續整包驗證，未宣稱全局 promotion。

### 2026-10-31 Tenacity 整包整合的限定結果

- Tenacity codex/reenable-obfuscation-20261030 的 attempt18 以修復版 Facet 9dcb81b… 及既有 f997424e… VM／Native 完成全庫建置：23,430 個輸入 class 全數輸出，11,786 個分析宣告排除；642 tests、0 failures/errors、1 skipped，10 VM＋2 Native 均 converted，Windows／Linux／macOS x64 原生編譯通過。
- 候選 final.jar SHA-256 de469306183bf16459ce076463c2d54ff4eecf84041b791025aed5ac101f4873。Windows 本機受控場景涵蓋模組、Discord、事件／設定、Aura／AirPush、協議 GUI／命令及 loopback TCP 壓縮區塊／聊天；對照基線通過，無 linkage error。Tenacity 工具回歸最終 23／23 passed。
- 本機效能未合格：第一輪配對中位數 p95 約 +14%；後續相同未混淆包的控制本身相差約 20% 與 36%，第二輪依事前穩定度閘標記 measurement-unstable。使用者確認維持 Armoury Crate 效能模式，沒有切換全域電源配置。不能把波動全歸因於混淆，也不能宣稱 +5% 已達標。
- 詳細產品證據在 Tenacity target/obfuscation-evidence/20261030/ 與 docs/obfuscation-reenable-20261030.md。高版本 Via、其餘平台 runtime、穩定產品效能及遠端 CI 仍未通過；本事件沒有授予工具的全域 promotion，也未 push／merge／release。

### 2026-11-01 Lira 1.0.0 遷移啟動與授權機制拆除

- 使用者授權將參數註解分支快轉併入本機 main（`2f729d8`），並建立 `codex/lira-rebrand`。名稱、套件、相容性及 Tenacity 範圍依 `docs/Lira-Rebrand/PLAN.md`；未推送遠端。
- 乾淨來源基線、前端與後處理工具凍結於 `.evidence/native-optimize/lira-rebrand-20261101/baseline/`。前端 SHA-256 `9dcb81b90e3491910903693896b591b3392dbcbb7e9b08e6ecef7a7555174986`；新建的原後處理工具為 `23c5c61ec9d041e2835c7cb73ad21d79cce9550d51ae4eb34c9ebba661ff2f20`。工具與來源 ZIP 的完整身分在 BASELINE-RECEIPT.json。
- 拆除到期／時間戳檢查、假授權欄位、評估版 GUI、授權例外、edition 參數、相關繼承與 JAR 時間戳重寫。亦拆除只為工具自身固定五類別簽章服務的 digest 鏈；輸入類別 digest／重複判定及輸出 verifier 不移除。流程混淆仍使用的編碼類別名稱 helper 搬離授權套件。
- 第一輪編譯因殘留授權判斷結果變數出現七個錯誤；修正後第二輪建置通過，但實際開啟 JAR 因舊自我 digest 走訪固定繼承深度遇到空 superclass 而失敗。原失敗 HTML、執行日誌與輸出留在各 attempt 目錄。拆除該自我簽章鏈後第三輪建置通過。前端測試 attempt2 曾將證據目錄中的 license 字樣誤判為授權 UI，已收窄為實際訊息；原輸出保留。
- 授權拆除工具 SHA-256 `7a7531459ac8706d83d4e9f36d81c35bec8e01ba0c4ebb1b1ad0a512dfb0f82f`。`license-frontend-attempt3/report.json` 通過：候選／原基線 × none／light × JDK 8／17 共八個執行結果與 plain 相同，另驗證新註解消費、parse-only，以及重新命名 JAR／變動 ZIP 與檔案時間後可執行。`license-parameter-annotations-attempt2/report.json` 的序列／平行兩輪通過。
- 以上僅為改名前的前端範圍證據。名稱／套件／格式遷移、完整後處理矩陣與 Tenacity 新組合尚待驗證，不授予效能或全域 promotion 資格。

### 2026-11-01 Lira 命名空間與介面遷移的聚焦驗證

- 所有維護中的自有工具、註解與注入 runtime 遷移至 `net.allenpixel.obfuscator`，前端與後處理產物改為 `lira.jar`／`lira-native.jar`。版本由 gradle.properties 的 1.0.0 進入 manifest，再供 CLI／GUI／mapping 及產物標記使用。原始架構與操作文件、圖片、範本及時間表移至 docs/history/pre-lira；歷史事件與既有收據不改寫。
- 自有類別／設定／環境／schema／generator 改用新名稱；299 個雜湊系統選項改為明確 LIRA_* 鍵名，不提供舊鍵名或序列化類別轉接。反射入口改由 Engine.class.getName 取得。工具位置集中於 tool-layout.json，Python／PowerShell 共用解析規則，保留未來合併模組的空間。
- 舊 Python 報告讀取工具及 sibling imports 隔離在 scripts/history/pre-lira，只調整相對根目錄；其 19 項既有 benchmark reader 契約通過，新 run 使用根目錄的新工具。
- 新命名空間聚焦 build 為 BUILD SUCCESSFUL、8 tasks executed。前端工具 SHA-256 `a03776bd114d7043cbb21eea715a90ab254a924ef566e33c05c330de2dcb1e18`；none／light 的候選與舊基線共八格在 JDK 8／17 均與 plain 一致，另驗證新註解、parse-only、LIRA_PARSE_ONLY、新 lira.properties、JAR 改名與時間戳變更。序列／平行參數註解亦通過。證據為 namespace-frontend-properties、namespace-parameter-annotations。
- 真正 Swing 主視窗與 About 於隔離工作目錄啟動，標題為 Lira，About 四個標籤含 Version 1.0.0，無授權區塊；視窗及圖示 PNG 已目視檢查。證據 namespace-gui-attempt1。不是完整 GUI 所有操作的驗收。
- 後端聚焦檢查 10 tasks（8 executed）：Contracts 75、RuntimeInjection 192、CodeRemapper 700、StubEmitter 1361 與 RuntimeSelection 通過。Python benchmark／evidence 契約分別 19／5 通過。
- 直接執行 Python 測試首次因 sandbox 預設 TEMP 無法寫入／清理而失敗；改用專案 .tools/temp 後，harness 的 11 項只剩一個 expected-reject 解析失敗。原因是 escaped package regex 沒被一般字串遷移涵蓋；已改成新命名空間，聚焦 oracle-event 回歸通過。原日誌與各 attempt 保留，完整重跑另記。
- 此時工具仍為 dirty tree 探索 build。乾淨來源凍結、完整新工具 check／跨 JDK／三後端及 Tenacity 整合待後續事件，不沿用舊效能或 promotion 資格。
- escaped regex 修正後，harness 完整重跑 **11／11 passed**（40 秒），包含實際 infrastructure-fault、completion oracle 與 receipt 拒絕路徑；日誌為 test-differential-harness-attempt3.log。

### 2026-11-01 乾淨工具首次封裝審查與驗證中止

- `fee6d3a` 乾淨來源建置 8 tasks 全執行，工具與來源凍結於 formal-tool-fee6d3a；前端 `a4cca424eff2a2c41ecf975b6897cc01e64153bc2f69042aa6dd3c0aa2432c10`、後處理 `c5b2f6a3d88cc8e6df3dd98d9f9c84d66a524f30c5c778554e2ac18a62a83950`。新 branding gate 發現前端仍包含已無檔案的舊範本目錄；來源檔已移走，但 Gradle 會打包空目錄。此工具不授予新發行物封裝通過。
- 已啟動的完整 check 因需要重新封裝而主動中止，exit -1；原日誌、FORMAL-FULL-CHECK-fee6d3a-RECEIPT.json 與 `.evidence/native-optimize/check-1793545709550/` 保留，不能當完整通過。中止前的部分 Java VM match／expected reject 也不擴張為矩陣資格。
- 中止前另觀察到三個 Native 轉換失敗：Zig 在 compiler runtime／MinGW 建置與 builtin.zig 快取寫入回報 Unexpected。以同一凍結工具、單 fixture 在允許編譯器寫入的執行環境診斷，結果另記；未修改轉換邏輯或將失敗算成 skip。
- 封裝修正為前端 processResources 與兩個 JAR 排除空目錄。修正後須新建置、新凍結與重新執行 branding／完整 check；原工具及失敗資料不覆寫。

### 2026-11-02 新名稱報告契約素材修正與 check 補驗

- `7576568` 的凍結工具已通過新名稱／套件／manifest／乾淨 provenance 掃描及實際 GUI、API／Ant／mapping 工具驗證。正式完整 check 執行 45 分鐘後停在 `verifyReportContracts` 的 profile-mismatch；原始 aggregate exit 1 與工具前後 hash 相同的收據保留，不改標為成功。
- 原測試借用歷史 `p1-static-inspection-v4.json`，其中 schema 仍是舊版。新版工具正確回報 PROFILE_SCHEMA_INVALID，早於預期的 PROFILE_POLICY_MISMATCH；不是工具接受錯誤 profile。新增 `differential/contracts/profile.json` 作為目前 schema 的獨立測試素材，歷史 profile 不修改、不轉接。素材維持 not-evaluated，不能當防護強度證明。
- 同一凍結後處理 JAR 重跑報告契約 **23 cases passed**，另加入 Java 8，與 JDK 17 各自比對 plain／VM／combined。中斷後尚未執行的七個 Gradle 驗證 task 另輪通過（21 秒）；所有原始及凍結工具 hash 均未變。`CHECK-COVERAGE-RECEIPT.json` 核對 dry-run task graph：原先通過 20 項、修正後聚焦 1 項、剩餘 7 項，共 **28 個必要驗證項目皆有通過結果**。這是合併證據，原始完整 check 仍為 failed。
- 此修正只改驗證腳本／素材／說明；工具 production source、資源、建置、版本及工具位置設定相對 `7576568` 無變更，無須重建或更換已凍結工具。首次 task graph 探測因未設定專案 Gradle home 而遇到全域 cache 權限錯誤，後使用 environment helper 的 dry-run 成功；dry-run 不算實際通過。
- 證據在 `.evidence/native-optimize/lira-rebrand-20261101/`：formal-full-check-7576568.log、formal-report-contracts-attempt2、formal-remaining-checks.log、CHECK-COVERAGE-RECEIPT.json。全 50 fixture 三模式矩陣與跨 JDK 重播此時仍待完成，另記結果。

### 2026-11-02 Lira 1.0.0 改名的限定功能驗證完成

- 正式工具維持乾淨來源 `7576568`：前端 SHA-256 `7cdcf851adf8f6e7ff741d329243053582c9b00dc004c26a5a14a10bfe86bada`、後處理 `b7892f4ade2ffb70226e5bc54e06449362b827cafe1032824cffedda3a7f5723`，全程與根目錄／Tenacity 的實際工具一致。`3fa7939` 的測試素材修正不改 production source。最終掃描 1,850 個維護中文字來源，套件、品牌、資源、manifest 與乾淨工具 provenance 通過；歷史例外與失敗保留。
- 正式前端與原基線共八格（none／light × JDK 8／17）與 plain 一致；parse-only、新註解、新系統選項／設定檔、JAR 改名與時間戳變更、序列／平行參數註解、實際 Swing 主視窗／About、API／Ant／mapping／stack trace／ProGuard 工具通過。WTK 只有介面連結，未跑外部 SDK。
- `formal-matrix-7576568` 完成 50 fixture × 三模式共 150 格：**120 execution match、14 expected reject、16 not-selected，0 非預期失敗**。JDK 8 原始重播為 166 match（含 plain）、14 expected-reject-no-runtime-artifact、16 not-selected-no-runtime-artifact、4 oracle-mismatch，exit 1 保留。四個 mismatch 全屬既有 error-observation 的 JDK 例外文字差異；獨立版本 oracle 重跑 plain／VM／Native／vm-native，四種輸出在 Java 8 完全一致且 completion contract 成立，逐行差異另存。沒有任意正規化或改標原始結果。
- fresh／arena 各六 fixture 的 JDK 17 三模式均為 16 match、2 not-selected；各自的 Java 8 重播均為 22 match（含六 plain）、2 not-selected，exit 0。必要 check 的 28 項合併證據維持前述收據，不把原始失敗 aggregate 改成成功。完整身分及來源／產物 hash 在 `CROSS-JDK-RECEIPT.json`、`CHECK-COVERAGE-RECEIPT.json` 與 `LIRA-REBRAND-RESULTS.json`。
- Tenacity 整合提交 `b7cff217`，獨立分支與 master 分離，工作區乾淨。完整 Maven package：642 tests、0 failures／errors、1 skipped；23,430 個原始 class 全輸出，11,786 分析宣告排除；10 VM／2 Native converted，三平台 x64 原生編譯成功；工具測試 24／24。新整包 `b229584c65ca96e5d5df28c159b0117ad2f895bf4c6008085db248225e3d6b85` 與明包在 Windows Java 8 通過受控產品場景；原整包 `9caee1b3646e078839a402e4e674122b4d1df73e752459c335968afca6047df5` 與配對 mapping／觀察器的回滾也通過，無 linkage error 或新 crash report。
- 結果與限制集中在 [Lira 改名結果](../Lira-Rebrand/RESULTS.md)。本輪完成名稱／套件／格式與工具自身授權機制拆除的限定功能驗證；新版配對效能、防護強度、高版本外部 Via、Linux／macOS runtime、遠端 CI 與全域 promotion 未驗證。既有 P2 其他未完成範圍不因此完成。原分支已併入的本機 main 仍是 `2f729d8`；改名留在 `codex/lira-rebrand`，未再合回 main、未推送或發行。

### 2026-11-02 使用者授權併入本機主分支

- 使用者於上述限定驗證交付後明確要求合併到主分支。LiraObfuscator 已以 `--ff-only` 將本機 main 從 `2f729d8` 快轉至已驗證的改名分支 `df632f7`；Tenacity 已將本機 master 從 `97445d6` 快轉至整合提交 `b7cff217`，兩者皆無衝突。
- 本次僅交付既有提交並追加此紀錄；production source、工具與已驗證候選包未更動或重建，不重跑會改寫工具 provenance 的建置。分支／工作區與產物 hash 的合併後核對另存 `.evidence/native-optimize/lira-rebrand-20261101/MAIN-MERGE-20261102-RECEIPT.json`；原驗證收據及失敗事件不改寫。
- 此交付紀錄在改名分支提交後一併快轉至 main。保留改名分支；未執行 push 或發布，前述效能、平台執行、防護及 promotion 限制維持。
- 合併後核對另發現工作目錄 `build/libs/lira.jar` 是另一個 build：SHA-256 `3168cc88920fe65cda34fb5be5ef0ebe13ec9367c7817c3ab11dd145221ef20e`，與正式凍結前端有 44 個 entry 內容不同，非單純 ZIP 時間戳差異。此輪沒有合併前該檔的 hash，不能判定其產生原因或語意等價；保留不覆寫，也不轉授原驗證資格。正式凍結前端、後處理、Tenacity 工具與候選整包仍符合原 hash；來源合併不受此 ignored build 產物差異影響。首次將工作 JAR 當作凍結版的核對因此失敗，修正後收據明確區分兩者。

### 2026-11-02 lira-native 併入根模組規劃

- 使用者要求規劃將 `lira-native` 併入主程式碼，並確認工具統一使用 JDK 17；輸出與注入 runtime 維持 Java 8 相容。供使用者引用的註解亦規劃以 release 8 獨立編譯。
- 規劃基線為 `39cf1935f510733e98afbf416180c0d125a37216`，文件位於 [模組合併計畫](../Lira-Module-Merge/PLAN.md)，分支為 `codex/lira-module-merge-plan`。目標為根模組單一 `lira.jar`，保留 benchmark 模組及內部套件分工；來源搬移、入口、工具腳本、正式資格與產品整合分階段驗收。
- 本次僅新增計畫與紀錄；實作狀態 planned。未搬動產品來源、未修改建置／CLI、未重建工具或執行新矩陣，既有資格與限制不變。GUI 設定及完整前端至後端單次 pipeline 列為後續整合，不宣稱已交付。

### 2026-11-02 模組合併實作與聚焦驗證

- 使用者確認另開實作分支後動手，已建立 `codex/lira-module-merge`。規劃獨立保存於 `dabb4db`；舊雙工具、目前工作工具與來源 ZIP 備份於 `.evidence/native-optimize/lira-module-merge-20261102/baseline/`，收據保存搬移前 hash。64 個工具／runtime／測試與 12 個 sample 檔案搬移前後一致；sample 腳本另更新根路徑，舊 ignored 產物保留。
- 根模組產出單一 JDK 17 `lira.jar`，註解與 runtime 分別 release 8。CLI 新增 `protect`、`frontend` 與統一 help；明確後端入口與 API 共用 `ProtectionProcessor`，保留原 VM → Native 順序、政策及原子發布。後端處理序列化，以隔離既有 verifier 的程序共用依賴狀態。benchmark 保持獨立。
- 新增封裝與 packaged CLI／API 驗收，遷移既有必要 checks、工具路徑、命令與快照來源；`-PliraToolJar` 可指定已凍結工具，不讓 check 重建 JAR。聚焦測試通過：75 contracts、192 runtime 注入命名、mode options、Java 8 註解實際編譯／執行、三入口同 seed 的 entry 內容一致及失敗不覆寫。這些是 dirty tree 探索工具結果，尚不授予最終工具資格。
- 封裝檢查首輪把含 manifest 的 `META-INF/` 誤判為空目錄；修正為檢查目錄內是否實際有檔案，未放寬空目錄要求。首輪失敗與後續成功日誌均保留。此時完整 check、50 fixture 三模式／跨 JDK、最終 GUI／API／Ant 與消費端驗收仍 pending；全域 promotion、效能及防護限制不變。

### 2026-11-02 模組合併完成核心限定功能驗證，IDE 消費端確認待人工允許

- 根模組單一工具實作為 `cf68dcc`，乾淨工具來源 `5ae5681`；凍結 JAR SHA-256 `72d670a685cb00fe396150207a49cf6adce6560bac6e12f4fe79b4facf29f1af`。1,641 個 provenance source hash 核對，14 個 runtime 與 6 個註解 class 與原凍結工具逐位元組相同。詳見 [模組合併結果](../Lira-Module-Merge/RESULTS.md)。
- 完整根 `check` exit 0、30 個必要 verify task 全部執行。fresh／legacy／legacy 與 arena／typed-auto／typed-auto 各 50 fixture × 三模式、150 格，均為 120 execution match、14 expected reject、16 not-selected、0 failed；兩份證據契約 passed。fresh 的 170 份 plain／已執行模式 normalized output 與上一輪現行名稱凍結 run 完全相同。
- 兩份 Java 8 原始 replay 各 166 match、14 expected-reject-no-runtime-artifact、16 not-selected-no-runtime-artifact、4 error-observation oracle-mismatch，原 exit 1 保留；兩份獨立 Java 8 四模式 oracle exit 0、完成契約成立。GUI／About、API／Ant／mapping 工具、Java 8 註解實際編譯與舊 Native merge 身分拒絕通過。原始與凍結工具 hash 全程相同。
- Tenacity 同名獨立分支 `edfaea64`／`aabe834d` 切換至單一工具，工具回歸 24／24、外層 Maven exit 0、642 tests（1 skipped）、23,430 class 全輸出、11,786 分析宣告排除、10 VM／2 Native converted、三平台 x64 編譯通過。候選整包 `1aa57a74…`、明包及舊整包 `b229584c…` 的 Windows Java 8 受控場景與回滾 passed；沒有 linkage error／crash。提前 smoke 缺少 final.jar 的失敗與額外 TCP 計數相等彙總失敗均保留；後者另依原場景正值契約查核，不改寫原報告。
- 證據根目錄 `.evidence/native-optimize/lira-module-merge-20261102/`，核心收據為 `MODULE-MERGE-FUNCTION-RECEIPT.json`，產品為 `TENACITY-SMOKE-ATTEMPT2-RECEIPT.json` 及 `tenacity-qualified-before-ide/CANDIDATE-RECEIPT.json`。本輪可認定核心模組合併在限定範圍 function-verified；效能、防護與全域 promotion 不轉授。
- 使用者另要求補跑 IDE Maven 面板；首輪因 runner 未找到 Zig，在編譯器預檢拒絕。已建立指定既有編譯器及日誌的 IDE 執行設定，IDE MCP 的 `Confirm Command Execution` 需人工按 `Allow`，此時仍 pending。IDE 驗收未完成，不以命令列結果替代。未推送、合併主分支或部署。
- IDE 續記：視窗授權重試後成功，但 IDE MCP 的執行確認仍需人工操作；`execute_run_configuration` 在 300 秒後逾時，未取得第二輪啟動或完成結果，指定日誌尚未建立。原畫面與錯誤另存證據，IDE gate 保持未完成，其餘已驗證結果不改標。

### 2026-11-02 模組合併 IDE 補驗完成，保留明包場景不穩定紀錄

- 使用者回覆已按 `Allow` 後，觀察到既有 `tenacity [package]` 執行設定實際啟動；Tenacity 來源為乾淨的 `56925258`，JDK 17／IDE bundled Maven，保留 `-Dstyle.color=always`，明確指定既有 Zig。真正外層程序 exit 0，末段 `ProjectSucceeded`／`SessionEnded`／`BUILD SUCCESS`，耗時 4 分 55 秒。642 tests、0 failures／errors、1 skipped；靜態閘通過，23,430 class 全輸出、11,786 分析宣告排除、10 VM／2 Native converted。不是以內嵌 Maven 成功替代外層結果。
- 工具仍為 SHA-256 `72d670a6…f29f1af`，未重建。IDE 新保護包為 `4bf5a0e8f4cdc8f59770d9bc92bb1aab91d6d59402e6f73018282a8afc0eeb52`，與 mapping／報告／中間產物另凍結在 `tenacity-ide-qualified/`；命令列候選與原整包回滾備份不覆寫。package 後工具回歸 24／24 passed；第三輪新目錄的明包與保護包各 23 項 Windows Java 8 受控場景通過，穩定輸出及觀察器 class 相同，無 linkage error／crash，loopback join 1／chunks 2／chat 1。
- IDE 後第一輪明包未完成，曾切換視窗且日誌有遊戲暫停；焦點影響未證實。第二輪無桌面操作，仍於 loopback login timeout 失敗，先前有 public-key 錯誤。兩份 failed 報告及日誌均保留，不由第三輪成功改標。IDE 明包的 28,773 個 entry 與先前成功明包逐項相同；小型 codec 探針未重現問題。根因未知，記為既有場景不穩定限制，未修改產品或觀察器。
- 主要證據為同根目錄的 `IDE-MAVEN-LAUNCH-OBSERVATION.json`、`IDE-MAVEN-OUTER-EXIT.json`、`ide-package-attempt2.log`、`IDE-VERIFICATION-RECEIPT.json`、`IDE-SCENE-ATTEMPT3-RECEIPT.json` 及 `tenacity-ide-qualified/CANDIDATE-RECEIPT.json`。完成畫面的 Run 樹仍有紅色驚嘆號，原因未知；依實際 exit／完整日誌／報告確認 package 成功，不宣稱圖示已變綠。
- IDE 補驗已在上述範圍完成；先前 pending／逾時與失敗紀錄保留為歷史事件。核心模組合併維持限定 function-verified；效能、防護、其他平台 runtime、高版本 Via、遠端 CI 與全域 promotion 不轉授。兩專案維持獨立 `codex/lira-module-merge`，未推送、合併 main／master 或部署；本輪收尾見 `CLOSEOUT-IDE-RECEIPT.json`。

### 2026-11-02 補齊改名後 Zig 快取安裝，預設 IDE package 通過

- 使用者回報直接 package 仍於 `verify-native-compiler` 找不到編譯器。以相同 auto 預檢重現：舊 Zig 位於 `.facet/tools/zig-0.15.2/`，改名後預檢與後端改找 `.lira/tools/`，但新目錄未安裝。上一輪明確指定編譯器的 IDE 通過結果未涵蓋預設探索，不能當作此情境已修復。
- 已將現有完整 Zig 0.15.2 分發安裝至 `%USERPROFILE%/.lira/tools/zig-0.15.2/`；18,105 files／348,607,584 bytes 逐檔 hash 相同，舊安裝保留。執行檔 SHA-256 `d408dd38…0bc018`；沒有改全域環境、POM、工具／產品來源、IDE 編譯器參數或版本閘。相同 auto 命令已通過。
- 直接雙擊 IDE Maven Lifecycle package，啟動命令無 `-Dnative.compiler`，保留 `-Dstyle.color=always`；後端實際 `--cc auto`。外層 exit 0、Maven 4 分 7 秒、綠色圖示與 BUILD SUCCESS；642 tests、0 failures／errors、1 skipped，12 converted、23,430 class、11,786 分析宣告排除，靜態閘通過。
- 新包 `75f84b8e5feaedbcdcbff291537be0728663c4a12e13b692f2ad75bc811ad661` 與報告另凍結；本次未重跑該包遊戲／效能場景，不轉授先前 artifact 資格。證據根為 `.evidence/native-optimize/lira-compiler-discovery-20261102/`，含 `ZIG-CACHE-INSTALL-RECEIPT.json`、原始失敗、auto 預檢、IDE launch／backend／exit、成功畫面與 `DEFAULT-IDE-PACKAGE-RECEIPT.json`。
- 凍結第一輪額外要求根工作 JAR 等於消費端凍結工具而失敗，保留原事件。根工作 JAR `07feef69…5b2406c` 僅 provenance 與凍結版不同、source hash 相同，本次不重建／覆寫並另備份；Tenacity 實際工具維持 `72d670a6…f29f1af`。第二輪按正確身分凍結，詳見 RESULTS。兩專案仍在獨立合併分支，未 push、合主分支或部署。

### 2026-11-20 VM／Native 正確性修復的限定功能驗收

- 獨立分支 `codex/vm-native-correctness-fixes` 由 `ba29739` 建立。乾淨來源 `1100ff8f9904ada3748d4b5d3bf9dbe0b9224f56` 建置的工具已凍結，SHA-256 為 `d296f5c5a969c85903d2cd338d956121b990cf18efef4f1507c3aee4a55a6d45`，JAR 內 1,644 筆來源與建置設定雜湊已核對。工作樹位於 `.tools/worktrees/vm-native-correctness-fixes/`。證據以該工作樹內的 `.evidence/native-optimize/correctness/VERIFICATION.json` 為入口。
- 修復 Native loader 資源與 C nonce 宣告，校正 VM 布林／浮點陣列、Java VM 與 Native 字串常值身分，以及 Native 長整數除法。針對無法證明安全的 VM 建構子別名與多版本類別選取，分別回報 `VM_CONSTRUCTOR_ALIAS_UNSUPPORTED` 與 `MULTI_RELEASE_OWNER_UNSUPPORTED`。守門測試確認明選拒絕不覆寫舊輸出，註解探索可略過拒絕方法並保護其他候選。版本化 class 的內容及路徑經核對，多版本 JAR 中的普通類別可在 Java 8、17 執行。
- 增量 provenance 已在獨立測試儲存庫驗證。輸入相同時為 `UP-TO-DATE`，只改來源內容、Git HEAD 或相同名稱依賴的內容都會重算。JAR 的 `lira-tool-build/1` 欄位契約沿用。
- Gradle 8.14.6 根 `check` exit 0，31 個必要 verify task 全部執行。Windows x64 的 Temurin 8u504 與 17.0.20.1，分別以各自執行的明包為 oracle，採 `-Xverify:all` 跑 `fresh/legacy/legacy` 及 `arena/typed-auto/typed-auto` 的三後端矩陣。每套 52 fixture × 三模式為 156 格，其中 **124 執行相符、14 預期拒絕、18 未選取、0 失敗**，四套皆 exit 0。與 11 月 2 日對應矩陣的原 50 fixture 逐格比較，共 600 格的狀態與已執行格的選取數相同。新增兩個 fixture 用舊凍結工具重跑，保留浮點陣列拒絕與三種模式的字串比對差異。
- 首輪 C 參照表因 sandbox 內 Zig cache 寫入 `Unexpected` 失敗，另次共用快取驗證停止於 Zig 程序等待。原日誌保留。正式重跑使用同一 Zig 0.15.2，各驗證組有獨立的本機及全域快取，驗證用編譯器轉接程式原樣傳遞編譯參數，兩個執行檔與轉接程式來源的 hash 均在收據。
- 此批為限定 Windows x64 功能驗收。完整建構子別名及逐版本轉換仍未實作。產品、效能、防護強度、其他平台 runtime 及發佈資格未評估。需撤回此批時，依序回滾交付紀錄、`1100ff8` 測試、`8681142` provenance、`48c0c92` Native 語意、`9d746ef` 多版本拒絕、`303fd56` VM 語意。最後撤回 `c181f5f` 會恢復 `ba29739` 的 Native 建置阻斷。需要回退既有產品時，使用該產品先前驗收過的凍結產物。

### 2026-11-25 遠端同步、緊急 VM／Native 語意與安全修復、以及長期架構路線文件

- `git fetch --all --prune` 確認 `origin/main` 維持 `ba29739`，無新增遠端提交。依使用者指示將本機 `main` 以 `--ff-only` 快轉併入已完成限定驗證的 `codex/vm-native-correctness-fixes`（`c13f42d`），恢復 `main` 的 Native 建置能力，再另開獨立實作分支 `codex/urgent-vm-native-fixes-20261125`。既有工作樹未提交之 `.gitignore` 與三份 `P3-*.md` 草案保持原樣、不混入提交。
- **VM 編譯器與執行期緊急修復**：
  - `Lifter.java`：修復 `dconst_1`（`0x0F`）誤寫原始位元 `1L`（`Double.MIN_VALUE`）而非 `Double.doubleToRawLongBits(1.0d)`；修復 `ldc` int 常數在 `pushNew` 前呼叫 `markFold` 導致讀錯暫存器；修復立即值折疊在 `dup`/`pop` 或跨基本塊時刪除活常數指令；重寫 `emitJoinMoves` 平行搬移演算法以單一 scratch 逐環解開 cycle（並分 `w`/`r` 銀行）；修復 `branch1`/`branch2` 在條件跳躍前先發射 join moves 破壞操作數與 fallthrough 的問題（改以反轉條件跳過 trampoline 並註冊合成 block 以相容 `shuffleRanges`）；修復 `switchOp` 遭 join moves 覆寫判別值；修復 `swap`/`dup_x*` 後 temp register 順序不變量遭破壞。
  - `VM.java`：移除生產執行期每次呼叫的 `Boolean.getBoolean("fvm.debug")`（消除 `-Dfvm.debug=true` 追蹤後門與 Java 8 全域 `Properties` 鎖爭用）；修正 `boxPrim` 布林遮罩為 `(raw & 1L) != 0L`。
  - `FrameArena.java`：同深度交替不相容形狀改以 `max(w)` × `max(r)`（不超過 `MAX_SLOT_PAYLOAD`）收斂，避免反覆淘汰重配。
- **Native 執行期、C 產生器與載入器緊急修復**：
  - `jnic_interp.c`：`g_inited` 改為 `_Atomic(jint)` 搭配 spinlock 與 partial OOM 清理；未初始化時先拋 `InternalError` 再回傳 `res.threw=1`；修復 `fnj_class` 過期 `WeakGlobalRef` 無法替換與洩漏問題（CAS + 退役鏈表於 `fnj_dispose` 回收）；修正 `fnj_put_field` 與 `fnj_pop_args` 對 `boolean` 欄位／參數之 `& 1` 遮罩。
  - `CEmitter.java`：修正 `Integer.MIN_VALUE`／`Long.MIN_VALUE` C11 字面值、空陣列 `{0}` 標準相容、`registerNatives1` 空指標檢查與回傳值錯誤拋出，以及 `jboolean` 回傳 `& 1` 遮罩。
  - `NativeLoader.java`：改用 `try-with-resources`、`unpack` 緩衝區容量溢位防護與 128 MiB 解壓縮上限。
- **聚焦驗證與原始失敗保留**：
  - 首輪探索凍結工具 `18b7b000…`（`.evidence/native-optimize/urgent-fixes-20261125/diff-fresh/`）於新增 `lifter-edge-semantics` 抓出 `swapBranch` fallthrough 覆寫與 Native `fnj_pop_args` 布林未遮罩兩處 mismatch，原始目錄保留不刪。
  - 補齊修復後重建探索工具 `lira-v2.jar`（SHA-256 `498b75638e35945ca1f89cede7b8fb60146c3420cf36fa8a801a481d1cb1c229`，建於未提交工作樹）：合約 75、FrameArena 雙 JDK 各 598、ProgramState 雙 JDK 各 290、RuntimeLifecycle 雙 JDK 各 12/12、RuntimeInjection 192、CodeRemapper 700、StubEmitter 1,361、BridgePlan 7、Bytecode 131,329、TypedAdapter 7、ModeOptions 與 Native C 參照表 66,594 全過。
  - 聚焦六案例（`lifter-edge-semantics`、`vm-value-semantics`、`native-value-semantics`、`typed-fields`、`typed-protected-receiver`、`arena-recursion-depth`）× 三模式於 `fresh/legacy` 與 `arena/typed-auto` 兩組皆 **6/6 match**，雙組 Java 8 重播皆 match（證據位於 `.evidence/native-optimize/urgent-fixes-20261125/`）。
- **長期架構與路線文件**：新增 [10-Security-Performance-Architecture-and-Roadmap.md](10-Security-Performance-Architecture-and-Roadmap.md) 並於 [README.md](README.md) 建立索引，整理三層分級保護、跨層能力信封與靜默金鑰毒化、`OpenArchive/Obfuscator` 反混淆事後解剖及 S1～S5 落地順序。
- **限制**：本次僅為聚焦單元／合約／六案例雙 JDK 驗證，尚未執行乾淨來源重建凍結工具、完整 53-fixture 三模式矩陣、Tenacity 整包場景、正式 JMH 效能或 P7 防護實測；不授予全域 promotion 資格。

### 2026-11-25 S2 階段：Java VM 零分配優化與 Native 真 AEAD／加密字串表／-O2 Strip

- 獨立分支 `codex/s2-vm-perf-and-aead-20261125` 由 `f4f09a6` 建立（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）。
- **S2-1（Java VM 零分配與分派效能）**：
  - `VmRewriter.java`：`addLookupBridge()` 新增 `private static volatile synthetic Lookup v$lkp` 快取欄位與延遲快取 `v$lookup()`（含 `cf.major >= 50` 精確 6 位元組 `StackMapTable`），消除每次 VM 呼叫的 `MethodHandles.lookup()` 分配。
  - `VM.java`：`LSWITCH` 改為 `O(log N)` 二分搜尋；`Unsafe.allocateInstance` 改以快取 `MethodHandle.invokeExact` 消除反射 varargs `Object[]` 分配。
- **S2-2（Native 升級 RFC 8439 ChaCha20-Poly1305 AEAD 與抗指紋）**：
  - `ChaCha20.java`、`BlobPacker.java`、`NativeLoader.java`、`jnic_interp.h`、`jnic_interp.c`：外層 `.bin` 升級為 `FNJ2`（56 位元組標頭作 AAD ＋ 密文 ＋ 16 位元組 Poly1305 tag，常數時間驗 tag 後始解密／解壓），並將 `unpack` 置於既有 `NativeLoader$ChaCha20` 內方便隔離驗證；DLL 內部 bytecode（`FNJC`）與整張字串表（`FNJS`）皆採獨立衍生金鑰＋遮罩＋AEAD 認證加密，於 `fnj_init` 驗簽解密並在解密後清零堆疊金鑰，於 `fnj_dispose` 釋放。
  - `ProtectionProcessor.java`、`CEmitter.java`：移除未使用的明文 `META-INF/lira/seed.bin` 寫出；移除 `.rdata` 明文 `fnj_strs[]` 與 `fnj_reg_names[]`，改為經 `fnj_str_at()` 讀取解密後字串表；刪除無引用的死碼 `Keystream.java`。
  - 驗證過程中，新增的 `:verifyAeadPacker` 零位元組 roundtrip 測試抓出 `Inflater(true)`（raw DEFLATE `nowrap=true`）缺少尾端 dummy byte 導致空串流報 `truncated blob`；已於 `NativeLoader.java` 與 `BlobPacker.java` 一併補齊並保留原失敗紀錄。
- **S2-3（Native 建置與解譯器效能）**：
  - `Serializer.java`：`scanClassRef`／`scanLdc`／`scanLdc2`／`scanField`／`scanMethod` 依 `remap.get(cpIndex) != -1` 去重，減少常數池與 `g_mids`/`g_fids` 冗餘槽位。
  - `jnic_interp.c`：`0xAB lookupswitch` 改為 `O(log N)` 二分搜尋。
  - `Toolchain.java`：修復 `findZigInHome` 第二段 `Files.list` 串流未關閉洩漏；編譯參數由 `-O1` 升級為 `-O2` 並加入符號剝離（Windows／Linux `-Wl,-s`、macOS `-Wl,-x`）。
- **聚焦驗證與二進位安全檢核**：
  - 探索凍結工具 `.evidence/native-optimize/s2-20261125/lira.jar`（SHA-256 `229f7445d3ce4c8b19899fe0fbcf1f1029a8eaa20f8513b94ff8a40c9b9e6a78`，建於未提交工作樹）。
  - Java 單元／合約／雙 JDK：`verifyContracts` 75、`verifyAeadPacker` 30（含 RFC 8439 §2.8.2 KAT、9 種竄改／畸形拒載、AAD 綁定、`CEmitter` 零明文檢核）、`verifyFrameArena` 雙 JDK 各 598、`verifyProgramState` 雙 JDK 各 290、`verifyRuntimeLifecycle` 雙 JDK 各 12/12、`verifyRuntimeInjection` 192、`verifyCodeRemapper` 700、`verifyStubEmitter` 1,361、`verifyBridgePlan` 7、`verifyVmBytecode` 131,329、`verifyTypedAdapter` 7、`verifyModeOptions` 全過；`check-correctness-guards.py` 於 Java 8 與 17 全過。
  - C／Zig 驗證（`check-native-reference-table.py`）：66,602 項全過（含 C11 RFC 8439 §2.8.2 KAT、密文／AAD／tag 竄改不解密拒載與 key unmask 核對）。
  - 聚焦 8 案例（`loader-lifecycle`、`constructor-access`、`arena-recursion-depth`、`typed-protected-receiver`、`typed-fields`、`vm-value-semantics`、`native-value-semantics`、`lifter-edge-semantics`）× 3 模式於 `fresh/legacy` 與 `arena/typed-auto` 加 `-Xverify:all` 皆 **8/8 match**，兩組 Java 8 replay 全數 match（`vm-value-semantics` 的 `native`/`vm-native` 為預期 skip）。
  - 實機二進位檢核（`diff-fresh/lifter-edge-semantics/native.jar` 與其 `-O2 -Wl,-s` `native.dll`，55,808 bytes）：確認無 `META-INF/lira/seed.bin`、外層標頭為 `FNJ2`、`native.dll` 內含 0 筆 `LifterEdge`/`fnj_strs`/`fnj_reg_names`/`fnj_exec`/`fnj_chacha20` 明文洩漏，且翻轉 1 bit 密文於 Java 8 實機立即以 `blob authentication failed` 拒載。
- **限制**：本次為 S2 聚焦功能與安全驗證，尚未執行乾淨 commit 重建凍結工具、完整 53-fixture 三模式矩陣、Tenacity 整包驗證、正式 JMH／JFR 效能對照或 P7 防護實測；不授予全域 promotion 資格。

### 2026-11-26 S3 階段：P3 共用 SSA IR、Tier 1 直接 Native C 後端、間接 JNIEnv 與 Windows 反射式 PE32+ 載入

- 獨立分支 `codex/s3-ir-and-direct-native-20261126` 由 S2 `144c6ce` 建立（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）。
- **S3-1（共用型別化 SSA IR、前端與嚴格 Verifier）**：
  - 新增 `net.allenpixel.protectir`（`model/`、`frontend/`、`analysis/`、`backend/`）：實作不可變 `IrMethod`、`BasicBlock`、`Instruction`、`Value`、`ExceptionSite`、`Effect`、`MethodIdentity` 與單調性 `PolicyMetadata`（來源 PC 聯集、義務聯集、最低保護等級收緊、允許後端交集、v1 禁止跨 `policyDomain` 合併）。
  - `BytecodeToIr.java`：從已驗證 `ClassFile.CodeAttr` 建置型別化 SSA CFG，於 `try` 區間 `mayThrow` 指令邊界切分基本塊、區分 `(pc, isHandler)` 入口、以 block-parameter PHI 處理所有合流點與例外邊、完整模擬 category-2 stack 操作與 uninitialized object 生命週期，對 `jsr`/`ret`/`invokedynamic`/`monitor`/signature-polymorphic 明確以 `CapabilityRejected` 拒絕。
  - `IrVerifier.java`：以 Cooper-Harvey-Kennedy 演算法計算 dominator tree，驗證定義支配使用、PHI 前驅完備性與型別一致性、terminator／`ExceptionSite` 邊一致性及 policy 不降級契約，並以 `VerifiedIr` 見證型別限制後端輸入；新增 `:verifyProtectIr`（10 項正向與反例測試）納入 `:check`。
- **S3-2（Tier 1 直接 Native C11 後端與抗靜態還原強化）**：
  - 新增 `net.allenpixel.obfuscator.nativeaot`（`DirectNativeMode`、`DirectCBackend`），並於 `Main`、`ProtectionRequest`、`ProtectionProcessor`、`JarRewriter`、`CEmitter`、`Policy`、`ConversionReport`、`scripts/classfile_inspect.py`、`scripts/differential-check.py` 串接 `--native-mode legacy|direct-auto|direct-required`（預設維持 `legacy` 確保既有契約 100% 相容）與 `--native-seed`。
  - `DirectCBackend` 將 `VerifiedIr` 直接降低為原生 C11 `fnj_fn_<defIdx>`（消滅解譯迴圈與原始 JVM bytecode 殘留）：採用無號二補數 wrapping 算術與精確 JVM 浮點／div／rem helper、cycle-safe parallel copy PHI lowering、被動解析多型 `catch` 分派、每建置／每常數點輕量 MBA 編碼（搭配 `fnj_aot_mba_zero()` 防止 `-O2` 折疊回明文）、基本塊物理佈局洗牌，以及迴圈物件配置方法的有界 local-ref sweep（`fnj_aot_sweep`）。
  - `jnic_interp.h`／`jnic_interp.c`：實作間接遮罩 `JNIEnv` 函式表（`g_jtbl` + 執行期動態 `g_jmask` 打破固定偏移特徵）、弱引用 `g_owner_loader` 的 owner-ClassLoader `FindClass` fallback、跨平台原生 Agent／除錯器模組偵測（Windows `instrument.dll`/`jdwp.dll`/`attach.dll`/`dt_socket.dll`/`IsDebuggerPresent`；Linux `/proc/self/maps`；macOS dyld image）與執行期 64-bit `g_integrity_token` 狀態記錄。
- **S3-3（Windows 反射式記憶體 PE32+ 載入器與暫存檔去指紋）**：
  - 新增 `src/main/resources/nativetool/lira_reflect.c`（W^X 分區權限映射、Base Relocation、IAT／Export 解析、記憶體內 `MZ` 魔數清零、`DllMain`／`JNI_OnLoad`／`JNI_OnUnload` 與 `VirtualFree` 完整生命週期）；`Toolchain.compileReflectBootstrap` 為 `windows-x64` 產出零業務邏輯之 20 KB bootstrap stub（以 `FNJ2` AEAD 封裝為 `native_x64_windows_boot.bin`）。
  - `NativeLoader.java`（`--release 8`）：移除固定 `"fnj"` 暫存檔前綴改用熵衍生前綴；Windows x64 優先於記憶體反射式載入核心 DLL（核心 0 bytes 落地 `%TEMP%`、不進 PEB 模組表）並立即清零 Java buffer，失敗或設 `-Dlira.native.noReflect=true` 時自動透明回退隔離暫存檔 `System.load`。
- **實作與驗證中發現之失敗與修復紀錄（只追加）**：
  1. 初次冒煙測試（`s3-20261126`）在 Windows 反射式載入下發生 `ACCESS_VIOLATION`：因手動 PE 映射不經 `LdrLoadDll`，`_Thread_local g_context` 隱式 TLS 槽未初始化；改於 `_WIN32` 使用顯式 Win32 TLS API（`TlsAlloc`/`TlsGetValue`/`TlsSetValue`/`TlsFree`）後解決。
  2. `class-initialization` 編譯失敗（多處 `THROW` 同作用域重複宣告 `ex_`）：於 `DirectCBackend.emitThrowJump` 補齊區塊 `{ ... }` 後解決。
  3. Java 8 `-Xcheck:jni` 重播 `reference-roots`（40,000 次迴圈＋1,250 次 catch）出現 local-ref 容量警告：因初始 `PushLocalFrame(128)` 小於 sweep 閾值 `192`、例外 handle 未納入 sweep，且 `fnj_catch_class` 於 `g_context == NULL` 時未釋放局部 `owner` `jclass`；改為 `PushLocalFrame(512)`、寫入前 sweep `ex_` 並於 `fnj_catch_class` `cleanup` 釋放 `owner` 後歸零。
  4. 全套 53-fixture 矩陣（`s3-20261126-v3`）在 `resolution-order` 發生 1 筆語意差異：因 `fnj_aot_new_obj` 直接走 `fnj_class` 導致 abstract class 拋 `InstantiationException` 而非 `InstantiationError`，且 `FindClass` 的 `ExceptionInInitializerError` 誤入 owner-ClassLoader fallback；改為比照 `jnic_interp.c` `case 0xBB` 被動載入＋`getModifiers() & 0x600` 檢核，並限定 fallback 僅針對 `NoClassDefFoundError` 觸發後於 `v5` 雙 JDK 全過。
- **驗證證據與實測數據**：
  - Java／雙 JDK 合約測試：`:verifyContracts` (75)、`:verifyAeadPacker` (30)、`:verifyProtectIr` (10)、`:verifyModeOptions`、`:verifyRuntimeSelection`、`:verifyFrameArena`（JDK 17／8 各 598）、`:verifyProgramState`（JDK 17／8 各 290）、`:verifyRuntimeLifecycle`（JDK 17／8 各 12/12）、`:verifyRuntimeInjection` (192)、`:verifyCodeRemapper` (700)、`:verifyStubEmitter` (1,361)、`:verifyBridgePlan` (7)、`:verifyVmBytecode` (131,329)、`:verifyTypedAdapter` (7) 全過。
  - C／Zig 驗證（`check-native-reference-table.py`）：66,618 項全過（含間接 `JNIEnv` 遮罩表、`fnj_detect_agents`、MBA runtime zero、AOT div/rem/shift/f2i/d2l 與 `fnj_aot_sweep`）。
  - Loader Context 契約（`check-native-loader-context.py`）：JDK 17 與 Java 8 雙平台 6/6 全過（`same-loader`/`mixed-loader`/`mixed-artifact`）。
  - 全套 53-fixture `--native-mode direct-auto` + `-Xverify:all` 雙分片矩陣（凍結 `v3` `.evidence/native-optimize/s3-20261126-v3/lira.jar`，SHA-256 `a68dee114b0c6cf99ec4e5095cff3ab528cd21775517c1e7d537cb6a68e60d69`）：Shard 1 **26/26 match**、Shard 2 **26/27 match**（唯一 mismatch `resolution-order` 與 Java 8 `reference-roots` 警告均於修復後以最終凍結 `v5` `.evidence/native-optimize/s3-20261126-v5/lira.jar`（SHA-256 `b6f8e219e4c7a4879162275ad12a6896b056eeedcff8347dd2643694a687a5d3`）跑 `--native-mode direct-required` 實測 `resolution-order`/`reference-roots`/`loader-lifecycle`/`lifter-edge-semantics` 於 JDK 17 與 Java 8 **4/4 雙 JDK 全過且 0 warning**）。
  - 安全與效能基準（`scripts/check-s3-security-and-perf.py`，凍結 `v5` JAR，200,000 次迴圈 × 7 輪中位數，checksum `-8843681405655117749` 全一致）：
    - 靜態防還原全過：`noSeedBin=true`、`FNJ2` 雙封裝、核心 DLL（67,072 B）僅 3 個最小匯出且 0 明文類名／方法名／字串、0 bytes legacy bytecode 殘留、啟用輕量 MBA 與間接 `RegisterNatives`、20,480 B bootstrap 零業務字串、1-bit 竄改於 Java 8 被 `blob authentication failed` 拒絕、雙 JDK 均驗證 `reflective=true` 且 `-Dlira.native.noReflect=true` fallback 輸出逐位元等價。
    - 效能實測：Plain JDK 17 `1.21 ms`、Legacy Native `21.22 ms`（`17.47×` Plain）、**Tier 1 Direct Native（反射式 PE + MBA + 間接 JNI）`0.29 ms`（`0.24×` Plain，比 Legacy Native 快 `72.09×`）**；Java 8 上 Plain `1.06 ms` vs Direct Native `0.41 ms`（`0.39×` Plain）。
- **限制**：本次為 S3 開發分支驗證，尚未於乾淨提交後重建單一凍結 JAR 重跑全套 53-fixture 三模式、Linux／macOS 實機執行、Tenacity 整包驗證、正式 JMH／JFR 效能評測或 P7 紅隊評測；`--native-mode` 預設仍維持 `legacy`，不授予全域 promotion 資格。

### 2026-11-27 S4 階段：Tier 2 原生 Register VM（FNJV）、跨層能力信封、靜默金鑰毒化與 P7 防護實測

- 獨立分支 `codex/s4-native-vm-and-coupling-20261127` 由 S3 `7c8802a` 建立（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）；並順手移除根目錄未追蹤之 Eclipse/VS Code 遺留建置輸出 `bin/` 與 `benchmark/bin/`。
- **S4-1（Tier 2 原生 Register VM：`FNJV` ABI v1）**：
  - 新增 `net.allenpixel.obfuscator.nativevm`（`NativeVmIsa`、`NativeVmProgram`、`NativeVmBackend`、`NativeVmSerializer`），直接由 `VerifiedIr` 降階至 85-opcode 原生暫存器指令集（含 16 個 superinstructions：`IADD_IMM`～`LXOR_IMM` 立即值折疊、`IADD_MUL`／`IMUL_ADD`／`IXOR_ADD` 三元融合、`IF_ICMP_IMM` 與 `IINC_IFLT` 計數迴圈融合）。
  - 採版本化 little-endian `FNJV` 二進位格式、每建置 256-entry 雙射 opcode 置換、每方法滾動 XOR 金鑰流與 RFC 8439 ChaCha20-Poly1305 AEAD 封裝，並以 `--native-mode native-vm-auto|native-vm-required` 串接 `DirectNativeMode`、`JarRewriter`、`ProtectionProcessor`、`CEmitter`、`ConversionReport`、`Main`、`ModeOptionCheck`、`scripts/classfile_inspect.py` 與 `scripts/differential-check.py`（預設維持 `legacy`）。
  - `jnic_interp.h`／`jnic_interp.c` 新增 `fnj_nvm_load_buffer`（兩趟載入期靜態驗證：邊界 bitset、跳轉／switch／handler 目標與全 85-opcode 暫存器／常數索引界限）、`fnj_nvm_exec`（原生 C stack `uint64_t w[]`／`jobject r[]` 暫存器庫、呼叫期短暫解碼至 C stack 並於返回時 `fnj_wipe` 抹除使 heap 全程維持滾動密文、GCC/Clang/Zig computed-goto threaded dispatch 與可攜式 `switch` fallback、有界 local-ref sweep 與多型 `catch` 分派）及 `fnj_nvm_dispose`。
- **S4-2（跨層能力信封、靜默金鑰毒化與 `CodePool` 去指紋）**：
  - `CEmitter` 匯出 `NativeLoader_envelope0` 並計算位元精確之 `fnj_expected_integrity_token`（綁定 `codeMask`／`strMask`／`nvmMask`）；`lira_reflect.c` 同步轉發 `reflectEnvelope`；`NativeLoader.java` 於 `load0()` 後以單一 `volatile long envelope` 發佈 `NativeLoader.capabilityEnvelope()`（熱路徑零 JNI 呼叫）。
  - 當偵測到真實 Agent／除錯器（`fnj_detect_agents() != 0`）或初始化狀態遭干擾時，`g_integrity_token` 自動偏離預期值：Native VM 於解碼流中無分支折入毒化差值並靜默回傳錯誤結果（不崩潰、無顯性 tamper 警告）；跨層耦合之 `CodePool` 亦將 `NativeLoader.capabilityEnvelope()` 折入 `CODE`／`HANDLERS`／`PCMAPS`／`SITES` 解密金鑰，阻斷離線單層求解。
  - `CodePoolGen.java` 隨機化全部 11 個內部 static 欄位名與批次初始化方法名（改為 `private static`），消除 `WCOUNTS`／`RCOUNTS`／`CHECKSUMS`／`EXCREG`／`PCMAPS`／`HANDLERS`／`ADPTS` 明文結構指紋。
- **實作與驗證中發現之問題與修復紀錄（只追加）**：
  1. `s4-20261127-v1`／`v2` P7 二進位靜態掃描揭露 Clang `-O2` 將 `vaad[0..3] = 'F','N','J','V'` 合併為 32-bit 立即值且 LLVM GlobalOpt 針對 `static _Atomic(uint32_t) g_mba_zero` 恆 0 進行常數折疊，導致 `.text` 殘留 `FNJV`／`FNJC`／`FNJS`；改為 `static volatile uint32_t g_mba_zero` 搭配執行期遮罩解碼後，`v3`／`v4` 二進位掃描 0 殘留，同時補強 Tier 1 MBA 抗折疊能力。
  2. `s4-20261127-v3` 初版 `fnj_nvm_exec` 逐指令重算 `fnj_nvm_ks()` 與查表導致 200k 迴圈耗時 `29.53 ms`（`44.53×` Plain，超出 20× 預算）；於 `v4` 實作載入期全 85-opcode 暫存器驗證＋呼叫期 C stack 短暫解碼與返回 `fnj_wipe` 抹除後，降為 **`8.87 ms`（提速 `3.33×`）**。
- **驗證證據與實測數據（凍結工具 `s4-20261127-v4/lira.jar`，SHA-256 `68babacdb9aeeaef121a0da9f612f23dd8dd2fdb6202d0b5f11eff6174446a6e`）**：
  - Java／雙 JDK 單元與合約測試：新增 `:verifyNativeVm`（106 項檢查，含 `loop fusedSuperinsns=5`、`FNJV` 跨 seed 多樣化、AEAD 1-bit 拒載與 `CodePool` 零靜態指紋）連同 `:verifyProtectIr` (10)、`:verifyAeadPacker` (30)、`:verifyModeOptions`、`:verifyContracts` (75)、`:verifyRuntimeSelection`、`:verifyRuntimeInjection` (192)、`:verifyCodeRemapper` (700)、`:verifyStubEmitter` (1,361)、`:verifyBridgePlan` (7)、`:verifyTypedAdapter` (7)、`:verifyProgramState` (290)、`:verifyFrameArena` (598)、`:verifyRuntimeLifecycle` (12/12)、`:verifyVmBytecode` (131,329) 全數通過。
  - C／Zig 驗證（`check-native-reference-table.py`）：**66,624 項全過**（含惡意 `FNJV` 短包／錯 magic／非指令起點跳轉／越界暫存器拒載、permuted superinstruction 精確執行與 1-bit token 靜默毒化）。
  - P7 防護與五組效能配對基準（`scripts/check-s4-native-vm-and-p7.py`，200,000 次迴圈 × 7 輪中位數，相同 checksum `-8843681405655117749`，證據 `.evidence/native-optimize/s4-20261127-v4/p7-and-perf/summary.json`）：
    - 靜態 P7：核心 DLL（91,648 B）僅 4 個最小 JNI 匯出（`JNI_OnLoad`、`JNI_OnUnload`、`registerNatives1`、`envelope0`）、0 明文業務字串與 0 `FNJV`/`FNJC`/`FNJS` 魔術字、`fnj_blob_len = 4`（0 原始 JVM bytecode）、跨 seed 建置完全多樣化、`CodePool` 零舊指紋且耦合 `capabilityEnvelope`、Java 8 1-bit 外層 AEAD 篡改必拒。
    - 動態 P7（掛載真實 `-javaagent:dummy-agent.jar` 觸發 `instrument.dll`）：乾淨信封 `4ebabba3fa9fbb0f` vs 毒化信封 `d08cc21a85d5c71a`；Native VM 乾淨 1k 結果 `-7897995216975814403` vs 毒化結果 `-3419161818658925357`（0 崩潰、無顯性警告）；跨層耦合 `vm + native-vm` 乾淨雙 JDK 全匹配且 `-javaagent` 成功阻斷；雙 JDK 均驗證 `reflective=true` 與 `-Dlira.native.noReflect=true` 位元等價。
    - 五組效能實測（JDK 17）：Plain `0.848 ms` | Legacy Native `17.686 ms`（`20.86×`） | Legacy `vm-native`（縮放） `11.352 ms` | **Tier 1 Direct Native `0.290 ms`（`0.34×` Plain）** | **Tier 2 Native Register VM `8.874 ms`（`10.46×` Plain，落入 20× 預算內且快過 Legacy Native `1.99×`）**；Java 8：Plain `0.426 ms` | Direct Native `0.420 ms` | Native Register VM `8.891 ms`。
  - 雙 JDK 差分驗證（`-Xverify:all`）：
    - 16 個核心語意 fixtures × `--native-mode native-vm-required`（`super-call`, `super-bridge-collision`, `super-retarget`, `pop-reference`, `new-object-args`, `overflow-wrap`, `wide-params`, `deep-array`, `local-refs`, `reference-roots`, `exception-fields`, `class-initialization`, `resolution-order`, `loader-lifecycle`, `native-value-semantics`, `lifter-edge-semantics`）：**JDK 17 16/16 match + Java 8 replay 16/16 match**（`.evidence/native-optimize/s4-20261127-v4/diff-nvm16` 及 `diff-nvm16-java8`）。
    - 4 個核心語意 fixtures × `vm,vm-native`（驗證跨層耦合與 `CodePool` 隨機指紋無回歸）：**JDK 17 4/4 match + Java 8 replay 4/4 match**（`.evidence/native-optimize/s4-20261127-v4/diff-coupled4` 及 `diff-coupled4-java8`）。
- **限制**：本次為 S4 開發分支驗證，尚未於乾淨提交後重跑完整 53-fixture × 3-mode 矩陣、Linux／macOS 實機執行、Tenacity 整包與正式 JMH／JFR 效能評測；前端 `core/` 的控制流視窗化／`invokedynamic` 耦合與預設模式切換留待後續階段；`--native-mode` 預設仍維持 `legacy`，不授予全域 promotion 資格。

### 2026-11-27 S5 階段：混合 Tier 1+2 單 DLL、編譯器 Profile、安全快取與三維驗收評估

- 獨立分支 `codex/s5-tiered-mix-opt-and-qual-20261127` 由 S4 `e1ac9c3` 建立（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）。詳盡數據與回滾步驟見 [11-S5-Qualification-and-Promotion-Report.md](11-S5-Qualification-and-Promotion-Report.md)。
- **S5-1（混合分流、編譯器 Profile 與安全 Zig 快取）**：
  - `ProtectionRequest`、`Main`、`ProtectionProcessor`、`JarRewriter` 新增 `--native-vm-select`（與 `--select` 共存於單一原生庫，重疊即 fail-closed 拒絕）、`--native-opt-profile balanced|speed|size`（`NativeOptProfile`）與 `--native-cache-dir`／`LIRA_ZIG_CACHE_DIR`（`Toolchain.resolveZigCacheDir` 依 compiler 身分雜湊隔離 Zig 基礎庫快取，輸出原生庫永不快取）；新增 `:verifyCompilerProfile`（18 項檢查）納入 `build.gradle` `check`。
- **S5-2（三平台交叉編譯、編譯器 Profile 與快取失效實測）**：
  - 凍結工具 `.evidence/native-optimize/s5-20261127-v1/lira.jar`（SHA-256 `8d1afe7e2b8b4c2da2936cd6624f95315883d1ee1cf10edc8e5f72cc3c85672f`）。
  - `scripts/check-s5-profiles-and-crossplatform.py` 全過：`windows-x64`（91,648 B PE32+）、`linux-x64`（79,600 B ELF64）、`macos-x64`（68,022 B Mach-O 64）三平台一次交叉編譯均 0 明文業務／`FNJ*` 殘留；單 DLL 混合 Tier 1 + Tier 2 於雙 JDK 皆 `reflective=true` 且 `-javaagent` 成功靜默毒化。
  - 三組 Profile 實測：安全暖快取將單次 `balanced` 建置壓至 **`1.02 s`**（提速 ~35×）；`size`（`-Os --gc-sections`）將 DLL 縮減 31.3% 至 **`62,976 B`** 且在 Tier 2 Native VM 跑出全場最快 `2.260 ms`（優於 `speed` `-O3` 的 `2.655 ms`）；快取失效負例確認換 seed／換 profile 均產出不同 DLL 雜湊。
- **S5-3（全 53-Fixture 雙 JDK 矩陣與上下文隔離）**：
  - 全 53 fixtures × `--native-mode direct-auto`：JDK 17 **53/53 match**、Java 8 replay **52/52 match**（1 項 `error-observation` 為 Java 8 vs JDK 17 `plain` 訊息差異之 `plain oracle-mismatch`）、`check-native-loader-context.py` 雙 JDK **6/6 passed**。
  - 全 53 fixtures × `--native-mode native-vm-auto`：JDK 17 **53/53 match**、Java 8 replay **52/52 match**（同上）、`check-native-loader-context.py` 雙 JDK **6/6 passed**。
- **S5-4（正式 JMH 1.37 雙 JDK 7-Workload 5-Backend 基準與 Tenacity 158 MB 整包只讀驗證）**：
  - `scripts/run-s5-jmh-and-tenacity.py`（7,168 案例 SHA-256 `110f6ee2...` 全部 10/10 一致，`-prof gc`）：
    - JDK 17 `loop`：Plain `121.69 ns` | **Tier 1 Direct Native `139.12 ns`（`1.14×` Plain，0 B/op，比 Legacy 快 36.8×、比 Java VM 快 57.7×）** | **Tier 2 Native VM `2,069.15 ns`（`17.0×` Plain，比 Java VM 快 3.88×）** | Legacy Native `5,125.65 ns` | Java VM `8,023.78 ns`。`tiny` Direct Native `7.42 ns`（0 B/op）；`authorization` Native VM `9.44 μs`。
    - Java 8 `loop`：Plain `120.51 ns` | **Tier 1 Direct Native `139.83 ns`（`1.16×`）** | **Tier 2 Native VM `1,985.54 ns`（`16.5×`）** | Legacy Native `5,003.89 ns` | Java VM `8,006.73 ns`。`tiny` Direct Native `8.50 ns`。
  - Tenacity 158 MB（23k+ classes）只讀整包驗證（現存 11 方法，不含已移除之 `downloadDiscordImages`）：① 單 DLL 混合 Tier 1（5 戰鬥方法）＋ Tier 2（6 安全／金鑰方法）`11/11` `validated-candidate`（`170 KB` DLL、`40.04 s`）；② 跨層耦合 9 Java VM + 2 Tier 2 Native VM `11/11` `validated-candidate`（`53.14 s`）。
- **Promotion 決策與限制**：維持 `--native-mode legacy` 為預設值（opt-in 啟用新後端）；Linux／macOS 實體機執行、第二台機器／第二 session JMH 重現、Tenacity 實機遊戲幀時間／長時 GC 與乾淨無 dirty 工作樹建置完成前，不授予全域 promotion 資格。

### 2026-11-27 S5b 補強：前端 `core/` 控制流指令數視窗化與 `invokedynamic`／不透明謂詞能力信封耦合

- 獨立分支 `codex/s5b-core-windowing-and-envelope-20261127` 由 S5 `baf63a9` 建立（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）。
- **S5b-1（前端控制流指令數視窗化，opt-in 預設關閉）**：
  - 新增 `CoreHardeningConfig`（動態讀取 `LIRA_FLOW_MIN_INSTRUCTIONS`／`LIRA_FLOW_MAX_INSTRUCTIONS`，預設皆為 `0` 不啟用，保持既有 `.lira` 腳本 100% 相容；負值或 `min > max` 立即 fail-closed 拒絕）。
  - `MethodBytecode`／`CodeAttributeBody`／`MethodInfo` 新增 `getExecutableInstructionCount()`（僅計實際 JVM 指令、排除 label），`ProgramClass.obfuscateFlow` 與 `obfuscateFlowForParameterChanges` 於落出視窗 `[min..max]` 時跳過控制流混淆（顯式方法級 `@LiraMethodLevel(obfuscateFlow=...)` 仍具覆寫優先權）。
- **S5b-2（前端 `core/` ↔ Native 跨層能力信封耦合，opt-in 預設關閉）**：
  - `CEmitter` 新增確定性遮罩派生 `deriveEnvelopeMasks(long)` 與 `expectedIntegrityTokenForSeed(long)`（僅對齊 32-bit 遮罩決定 64-bit 能力信封 token，ChaCha20 金鑰與 nonce 仍全程維持 `SecureRandom` 獨立熵）；`ProtectionRequest`／`Main`／`ProtectionProcessor` 新增 `--native-envelope-seed <long|0xhex>` 並在 `capability-report.json` 記錄 `nativeEnvelopeSeedSupplied`。
  - `ConstantPool` 新增 `getOrAddUnresolvedMethodRef(...)` 使前端 `core/` 無需於前端 classpath 載入 `NativeLoader.class` 即可寫出 `invokestatic NativeLoader.capabilityEnvelope()J`。
  - 啟用 `LIRA_NATIVE_ENVELOPE_SEED`（可細部以 `LIRA_NATIVE_ENVELOPE_COUPLE_INDY`／`LIRA_NATIVE_ENVELOPE_COUPLE_FLOW` 切換）時：
    - `ReferenceObfuscator.buildCallSiteInvokerCode`、`StringEncryptor.buildCallSiteTargetBody`、`IntegerConstantEncryptor.buildCallSiteTargetBody`、`LongConstantEncryptor.buildCallSiteTargetBody` 於 `MutableCallSite` 首次解析時將 `(NativeLoader.capabilityEnvelope() ^ expectedEnvelope)` 以 `lxor` 混入 64-bit 金鑰（乾淨期差值為 `0L`，綁定後穩態零額外 JIT 開銷）。
    - `StringEncryptor.buildLookupMethodBody` 於非 DES `enhanced` 字串查詢的 cache-miss 首解路徑以無分支 `lcmp; iconst_1; iand; ixor` 混入 256-way shuffle-table 選擇位元（cache hit 零開銷）。
    - `MethodBytecode.insertOpaquePredicateInit` 以無分支 64-bit 精確比對 `lcmp; iconst_1; iand` 驅動 `int`/`boolean` 不透明謂詞 `<clinit>` 初始化（零分支、零新增 local、零 StackMapTable 負擔；任何 1-bit 偏差皆 100% 確定反轉謂詞真值）。
- **驗證證據（凍結工具 `.evidence/native-optimize/s5b-20261127-v2/lira.jar`，SHA-256 `606e915350676fcf42fd36ba592f8c465513993a3718a1ba00b33ad161189e41`）**：
  - 單元與既有合約：新增 `:verifyCoreHardening`（42 項檢查）納入 `build.gradle` `check`，連同 `:verifyModeOptions`（含 `--native-envelope-seed` 檢核）、`:verifyCompilerProfile` (18)、`:verifyNativeVm` (106)、`:verifyProtectIr` (10)、`:verifyAeadPacker` (30)、`:verifyContracts` (75) 與 `scripts/check-frontend-contracts.py`（JDK 17／Java 8 全過）皆綠燈。
  - 端對端驗證（`scripts/check-s5b-core-windowing-and-envelope.py`，證據 `.evidence/native-optimize/s5b-20261127-v2/e2e-run-v4/summary.json`）：
    - 視窗 `[18..120]`：`tinyMethod`（`7 B` 未動）、`hugeMethod`（`444 B` 未動 vs 無視窗 `572 B`）、`mediumMethod`（`54 B -> 81 B` 正常混淆）；雙 JDK `-Xverify:all` 輸出與明文完全一致。
    - 跨層耦合（共享 seed `0x55B1C0DECAFE4242`、混配 Tier 1 Direct + Tier 2 Native VM）：`javap` 驗證產出 4 處 `NativeLoader.capabilityEnvelope()J` 呼叫點（含 `ReferenceObfuscator` indy 解析、`StringEncryptor` lookup cache-miss、`Extra.<clinit>` 不透明謂詞）；離線 stubbed `NativeLoader`（回傳 `0L`）毒化失敗（exitCode 1）；乾淨狀態於 JDK 17 與 Java 8 雙平台之 Reflective PE、`-Dlira.native.noReflect=true` 及 `--frontend-only` 皆 `-Xverify:all` 通過且逐字匹配明文；掛載真實 `-javaagent` 執行 `--frontend-only`（未呼叫任何 native 方法）於 JDK 17 與 Java 8 均自動觸發 `NativeLoader` 並毒化前端 `invokedynamic` 查詢（`ArrayIndexOutOfBoundsException: 162002` at `fixture.a.a`）。
- **限制**：所有 S5b 強化皆維持 opt-in（預設關閉）；Tenacity 實際整包混淆與實機遊戲驗證待使用者端環境整理就緒後接續進行。

### 2026-11-28 PR #2 全面審查修復（Critical C1–C7、High H1–H10、Medium M1–M10 及前端／合併補強）

- 於既有 PR #2 分支 `codex/s5b-core-windowing-and-envelope-20261127` 針對跨模組程式碼審查所列全部 Critical、High、Medium 缺陷完成修復（既有未提交之 `.gitignore` 與三份 `P3-*.md` 維持不動）。
- **主要修復範圍**：
  - **ProtectIR 前端與驗證器（C1、H7、M6）**：為 PC-0 迴圈自動插入無前驅的合成進入區塊 Block 0；`IrVerifier` 改用不可偽造 `Seal`、補齊入口前驅／唯一指令 ID／主體禁止 `IrOp.PARAM`／`INVOKE_*` 參數與 fail-closed `default` 檢查、迭代式支配樹與 handler PHI 同區塊定義嚴格早於 throwing 指令之驗證；`BytecodeToIr` 拒絕 `<init>` 與 caller-sensitive 呼叫、修復 `policyForPc`、刪除帳本 $O(N)$ 建構、`REF` 合併寬化、常數池／位元組邊界檢查、`anewarray` 描述符與 Category-2 寬局部變數清除；`IrMethod.computeHash()` 涵蓋完整語意欄位。
  - **Tier 1 DirectC 與 Tier 2 NativeVM（C2、C3、C4、H1、H3、M5、M7）**：修復 `NativeVmBackend` 三重以上算術融合鏈被覆蓋缺陷（C2）；以專屬 `excInReg` 搭配獨立 `excTrampDefs` 確保異常邊 PHI 複製早於寫入 `exceptionValue`（H3）；集中定義並於前後端與序列化器 fail-closed 驗證 FNJV ABI 上限（M5）；`DirectCBackend` 以含全寬度 `fnj_mz` 之非結合 MBA 抗編譯器常數摺疊（H1）、納入異常後繼迴圈判定（M7）、補齊 `JNICALL` 與指令級 policy 檢核。
  - **C11 Native Runtime、反射式 PE32+ 載入器、`CEmitter` 與 `NativeLoader`（C3–C6、H4–H6、H8–H9、M1–M4）**：以動態 `fnj_ref_tracker` 取代固定 256 上限局部參考表（C3）；新增 `fnj_ctx_suspend`／`fnj_ctx_restore` 保護重入 legacy ↔ DirectC／NativeVM 呼叫上下文（C4）；實作完整 FNJV 靜態驗證器與邊界檢查（C5）；硬化 `lira_reflect.c`（嚴格 W^X、防溢位區間與字串檢查、無轉發匯出、無未對齊 UB、未重定位 fail-closed、`.pdata` 註冊／解除、強制 `coreEnv0` 與同步卸載，C6／H6）；重構 `fnj_init` 回滾與 `fnj_dispose` 上鎖清零（H4／H5）；縮減 `fnj_nvm_exec` C 堆疊並抽出 `FNJ_NOINLINE` 輔助函式（H9）；補齊 macOS `P_TRACED` 與 Linux `/proc/self/status`＋重疊緩衝 `/proc/self/maps` 偵測與週期複查（M1）；`CEmitter` 消除 `registerNatives1` 明文字串並守衛空表（M4）；`NativeLoader` 改用 `Locale.ROOT`、反射式載入 AEAD 驗簽失敗 fail-closed 不降級、於 `finally` 抹除緩衝並支援 `-Dlira.native.tmpDir` 與 POSIX 擁有者權限（H8／M3）。
  - **前端 `core/` 硬化（H2、M2 及額外審查項目）**：以不可逆 64-bit Davies-Meyer 壓縮取代 bytecode 中的明文 `expectedEnvelope` 常數並調升對應 `maxStack`（H2）；補齊環境變數 fallback 與嚴格 seed 解析（M2）；小 JAR 亦於啟用 `isFlowEnvelopeCoupled()` 時發射耦合不透明謂詞並限定基本型別 `I`/`Z` 欄位避免參考型別跳過；快取轉換前原始指令數防止 Pass 1／Pass 2 視窗漂移；保護 `ConstantPool.findPendingMemberRef` 轉型。
  - **管線、CLI、報告與驗證腳本（C7、H10、M10）**：強化 `--native-mode`／`--native-seed`／`--native-cache-dir` 檢核與 `SELECTION_CONFLICT` 拒絕；`--merge` 身分收據涵蓋模式／profile／`natRt`／`coupleEnvelope`／seed／兩組選取區段與 `windows-x64` `reflect.bin` 雜湊，且 VM+native 合併強制要求 `--native-envelope-seed`（C7a）；`JarRewriter` 在 strict-IR 模式下不靜默回退 legacy，並對 auto-runtime 方法進行 `NativeSemantics` 前後雙階段可行性預篩／修剪避免孤兒橋接（C7b）；修補 `ConversionReport` 後端歸類、`Toolchain` Zig 快取鍵隔離、補齊多平台／3-profile 交叉測試、`lifter-edge-semantics` 納入 `verifyDifferential`、補齊 S5 報告 53-fixture 分母及 Python 測試腳本 Windows UTF-8 編碼處理。
- **驗證歷程與最終凍結身分**：
  - 首輪凍結版 `.evidence/native-optimize/pr2-review-fixes-20261127/lira.jar`（SHA-256 `77c15fb54fda6ca55e49ee31cbf484bafca87d070271aaa6217fcb80e7e1a79d`）通過全部單元檢查與 S5／S5b／S3／S4 套件，但於自訂回歸探針 C7(b)（`--vm-nativeize-runtime --native-mode direct-required`）抓出 `JarRewriter` 預掃描未過濾 strict-IR auto-runtime 導致 `Bridge source was not converted` 缺陷；原凍結檔與失敗紀錄保留。
  - 修正 `JarRewriter` 後重新建置並凍結最終候選 `.evidence/native-optimize/pr2-review-fixes-20261127/lira-v2.jar`（SHA-256 **`7db11b4aa73a10d872fa040bbc7291a05232929fdf34f1de07c3c66d7aed9a81`**）；另因新增 `differential-check.py` `mode <NATIVE_MODE>` 斷言與中文 Windows `javap` 輸出解碼問題，先後修正 `scripts/test-differential-harness.py` 與 `scripts/lira-parameter-annotations-check.py`（未改動 production source，凍結雜湊不變）。
  - **對同一最終凍結版 `7db11b4a...` 之完整驗證結果**：
    - 完整單次 Gradle `:check`（`-Pp2Java8=... -PliraToolJar=...lira-v2.jar`，log `full-check-v2-clean.out.log`）：**BUILD SUCCESSFUL（6m 44s、45 tasks、0 failures）**，含 `:verifyDifferential` **28/28 match**（含 `lifter-edge-semantics`）、`:verifyP2Fresh` 6/6、`:verifyP2Arena` 6/6、`:verifyNativeReferenceTable` **67,151**、`:verifyProtectIr` **19**、`:verifyNativeVm` **113**、`:verifyCompilerProfile` **27**、`:verifyCoreHardening` **112**、`:verifyAeadPacker` **32**、`:verifyContracts` **75**、`:verifyReportContracts` **23/23**、`:verifyHarness` **11/11**、`:verifyUnifiedPackaging`（`java17: 1612, java8: 20`）、`:verifyFrontendContracts`、`:verifyParameterAnnotations` 及雙 JDK `ProgramState`（290）／`FrameArena`（598）／`RuntimeLifecycle`（12/12 weak roots）。
    - 自訂 PR #2 實機回歸探針（`regressions-v2/summary.json`，雙 JDK `-Xverify:all`）：C1（PC-0 迴圈）、C2（3/4 運算融合鏈）、C3（350 同步存活局部參考）、C4（legacy → DirectC／NativeVM → legacy 重入）、H1（`balanced`/`speed`/`size` 三檔 DLL 皆無明文常數摺疊）、H3（NativeVM handler PHI 與異常暫存器順序）、C7(a)（`--merge` 正例＋6 項篡改／失配拒收）、C7(b)（`--vm-nativeize-runtime + direct-required` 轉出 77 直譯方法且 0 legacy 回退）、S5b 小 JAR 預設流混淆耦合與無明文信封**全數 PASS**。
    - 端對端套件（同凍結版 `7db11b4a...`）：`s5-v2`（3 profile × 3 平台共 9 份交叉編譯原生庫全過、0 禁用字串、雙 JDK 反射式載入與 `-javaagent` 靜默毒化）、`s5b-v2`（視窗化 `[18..120]`、9 處 `capabilityEnvelope` 耦合點、`javap -v` 0 明文 `expectedEnvelope`、離線 stub 與雙 JDK `-javaagent` 前端毒化全過）、`s3-v2`（4 項最小匯出、0 明文、Java 8 AEAD 篡改拒收、Direct Native 0.283–0.431 ms）、`s4-v2`（P7 靜態／動態與雙 JDK 跨層耦合全過）。
- **限制**：本次驗證尚未涵蓋全 53-fixture × 3-mode 矩陣重跑、Linux／macOS 實體機執行、正式 JMH 雙 session 基準重測與 Tenacity 實機遊戲驗證；`--native-mode` 預設維持 `legacy`，不授予全域 promotion 資格。尚未建立新 commit、push 或合併至 `main`。

### 2026-11-28 PR #2 複審 9 項建議補強（P2×8 + P3×1）與凍結版 `lira-v3.jar` 重驗

- 依第二輪獨立程式碼審查的 9 項建議完成全面補強，並以追加事件更正前則紀錄中之兩處口徑（S5b 呼叫點數原含常數池 `Methodref`、`:verifyDifferential` 原僅記 fixture 彙總而未列 56 模式案例分母；歷史行維持不改寫）。
- **修復項目（9/9 採納並實作）**：
  1. **VM + Native `--merge` 確定性身分（`VmRewriter.java`、`ProtectionProcessor.java`）**：寫出 `vm-stage.jar` 時固定 `JarEntry` 時間戳（`2020-01-01T00:00:00`），且 `ProtectionProcessor` 改採依 entry 名稱排序之 `(name, bytes)` 正規化 JAR 摘要計算 `identity`，消除跨秒 ZIP 時間戳漂移。
  2. **後端政策強制守衛（`DirectCBackend.java`、`NativeVmBackend.java`）**：`analyze()` 補齊對 `ir.params`、`b.exceptionValue`、`b.phis`、`b.instructions`（含 void 指令本身與 `result`）及 `b.terminator` 之 `allowedBackends` 檢查；`DirectCBackend.lower()` 與 `NativeVmBackend.compileProgram()` 入口皆強制執行 `analyze(ir, null)`，不符即拋 `CapabilityRejected`。
  3. **`VerifiedIr`／`Instruction` 深不可變（`Instruction.java` 等）**：將 `phiPredBlocks`、`rawUtf8`、`targets`、`switchKeys` 四組公開陣列收斂為 `private final`，僅暴露索引讀取器與防禦性複本方法，封堵驗證後竄改破口。
  4. **FNJV 靜態簽章驗證（`jnic_interp.c`）**：`fnj_nvm_load_buffer` 對 `CALL`（op 58）新增 `fnj_desc_type_sort` 完整比對 `fnj_mrefs[w1].kind == rsort` 與 `g_strs[mr->descStr]` 參數數量／逐參數 sort／回傳 sort；並同步對 `GETFIELD`/`PUTFIELD`/`GETSTATIC`/`PUTSTATIC`（op 56/57）驗證 `fnj_frefs[w2].kind` 與欄位描述符 sort 一致。
  5. **PE 反射式載入器 `.pdata` fail-closed（`lira_reflect.c`）**：僅於 `VirtualAddress == 0 && Size == 0`（未宣告異常目錄）時跳過註冊；任何非零但未對齊、大小無效或越界之 `.pdata` 目錄皆立即 `break` 並清理映像拒載。
  6. **POSIX 暫存庫原子權限（`NativeLoader.java`）**：改以 Java 8 `java.nio.file.Files.createTempFile` 搭配 `PosixFilePermissions.asFileAttribute("rwx------")` 原子建檔、顯式設定並驗證權限為 `rwx------`（非 POSIX view 時逐一核對全部 `set*` 回傳值），任一步失敗即刪除暫存檔並中止載入。
  7. **S5b 呼叫點精確閘門（`scripts/check-s5b-core-windowing-and-envelope.py`）**：僅統計 bytecode 中實際 `invokestatic ... NativeLoader.capabilityEnvelope:()J` 指令（排除常數池 `Methodref`），並逐一斷言 `flowClinit`、`indyResolver`、`stringLookup` 三條路徑皆 `>= 1`。
  8. **精確分母口徑（`11-S5-Qualification-and-Promotion-Report.md` 與本紀錄）**：補齊 S5 報告 Java 8 replay 逐模式分母（`plain` 52 match + 1 `oracle-mismatch`；`native` 40 match + 2 `expected-reject` + 10 `not-selected` + 1 `oracle-mismatch`），本輪差分亦以 fixture 與模式案例雙口徑呈現。
  9. **可重跑回歸入口與收據（`scripts/check-pr2-regressions.py`）**：將原對話暫存探針收編至 repo，納入跨 2.2 秒 VM + Native `--merge` 正例與 `--vm-seed` 失配第 7 項負例，並於輸出目錄寫出含完整命令、runner／工具／各產物雜湊與 JDK／OS 資訊之 `summary.json` 及 `SHA256SUMS.txt`。
- **最終凍結工具與統一驗證結果**：
  - 凍結工具：`.evidence/native-optimize/pr2-review-fixes-20261127/lira-v3.jar`（SHA-256 **`22e5d5e16401493181fc8e13eae731178f01841f5927442a951f5139a6053dee`**）。
  - **完整單次 Gradle `:check`**（`full-check-v3.out.log`）：**BUILD SUCCESSFUL（9m 7s、45 tasks、0 失敗）**：
    - `:verifyDifferential`（`check-1795833268827/report.json`）：28 fixtures 彙總全過；**56 模式案例** = **44 執行相符**（`vm` 26 + `native` 18）+ **3 預期拒絕**（`vm` 2 + `native` 1）+ **9 跳過**（`native` vm-only）、0 失敗。
    - `:verifyP2Arena`（`p2-check-arena-1795833566001/report.json`）與 `:verifyP2Fresh`（`p2-check-fresh-1795833668603/report.json`）：各 6 fixtures / **18 模式案例** = **16 執行相符**（`vm` 6 + `native` 5 + `vm-native` 5）+ **2 跳過**（`typed-interface-caller` `native`/`vm-native`）、0 失敗。
    - 單元與合約：`:verifyNativeReferenceTable` **67,156**（含 5 項新增 FNJV `CALL`/`FIELD` ABI 測試）、`:verifyProtectIr` **20**（含不可變性測試）、`:verifyNativeVm` **118**（含 `analyze()`/`lower()` 政策守衛測試）、`:verifyCompilerProfile` **27**、`:verifyCoreHardening` **112**、`:verifyAeadPacker` **32**、`:verifyContracts` **75**、`:verifyReportContracts` **23/23**、`:verifyHarness` **11/11**、`:verifyUnifiedPackaging`（`java17: 1612, java8: 20`）、`:verifyFrontendContracts`、`:verifyParameterAnnotations` 及雙 JDK `ProgramState`（290）／`FrameArena`（598）／`RuntimeLifecycle`（12/12 weak roots）全過。
  - **可重跑 PR #2 回歸套件**（`scripts/check-pr2-regressions.py`，證據 `regressions-v3/summary.json`、`SHA256SUMS.txt`）：C1–C4、H1（三檔 profile）、H3、C7a（Native-only ＋ 跨 2.2 秒 VM+Native `--merge` 正例 ＋ 7 項 fail-closed 負例）、C7b（77 直譯、0 legacy 回退）與 S5b 小 JAR 耦合於雙 JDK `-Xverify:all` 全數 PASS。
  - **S5b／S5／S3／S4 套件（同凍結版 `22e5d5e1...`）**：`s5b-v3` 精確驗證 **5 條 `invokestatic`**（`flowClinit: 2`、`indyResolver: 1`、`stringLookup: 2`，0 常數池計入）且 0 明文 `expectedEnvelope`、雙 JDK `-javaagent` 毒化全過；`s5-v3`（3 profile × 3 平台共 9 份原生庫全過）、`s3-v3`、`s4-v3` 全過。
- **限制**：同前輪，全 53-fixture × 3-mode 矩陣重跑、Linux／macOS 實體機執行（含 POSIX 權限路徑實機驗證）、正式 JMH 雙 session 重測與 Tenacity 實機遊戲驗證尚未於本輪執行；`--native-mode` 預設維持 `legacy`，不授予全域 promotion 資格。尚未建立新 commit、push 或合併至 `main`。

### 2026-11-28 PR #2 再複審修復與驗證

- VM + Native `--merge` 在建立工作目錄前要求重用原建置的 `--vm-seed` 與 `--native-envelope-seed`，兩項要求已列入 CLI 說明。僅用 `--native-vm-select` 時可顯式傳 `--native-mode legacy`。
- ProtectIR 對一般指令、終止指令及 PHI 的 operand 核對同 ID 定義的型別、初始化資訊與政策。FNJV 載入器依生成的 `fnj_mdefs` 核對入口參數與回傳型別、`static` 旗標及 receiver，並驗證 `SWITCH` 鍵值嚴格遞增與陣列描述符的 255 維上限。
- PR #2 runner 顯式傳入 `--cc` 並記錄編譯器路徑、版本與 SHA-256。C7b 逐項查核自動選取與實際後端。S5b 與小 JAR 探針共用 `javap` 指令解析器，雜湊清單所列工具、runner 與依賴一併封存。
- 凍結工具為 `.evidence/native-optimize/pr2-rereview-fixes-f20e896a/lira.jar`，SHA-256 `9359bbfbcc8a2050724afce4675a35ff7cd4d02649622e92e6aa1c30ca4474d7`。其 1,667 個 provenance 檔案與目前來源逐檔相符。
- 針對性驗證通過。CLI 選項、ProtectIR 25 項、NativeVM 118 項與 C 端 67,169 項皆通過。Windows x64 的 `entry-abi` 以顯式 `legacy` 模式轉出 3 個 NativeVM 方法，涵蓋實例與靜態入口、混合 JNI 參數、負鍵值 `switch`，Java 8 與 JDK 17 的 `-Xverify:all` 輸出逐位元組符合明文。省略 VM 種子的合併探針在建立工作目錄及產物之前退出。
- 同一凍結工具的 PR #2 回歸套件六組通過。C7b 的 121 個自動選取中有 76 個 DirectC、45 個具理由拒絕，加上明選的 DirectC 方法共轉出 77 個，legacy 回退為 0。主 S5b 證據有 5 條實際呼叫，小 JAR 的 `<clinit>` 有 2 條。回歸清單的 138 筆相對路徑均可讀取且雜湊相符。原始資料見同目錄 `regressions/summary.json`、`regressions/SHA256SUMS.txt`、`s5b/summary.json` 與 `entry-abi/`。
- 完整 Gradle `:check` exit 0，共 45 個任務，38 個執行、7 個 up-to-date，耗時 40m 7s。主差分 `check-1795835423978/report.json` 有 28 fixtures、56 模式案例，包含 44 個執行相符、3 個預期拒絕與 9 個跳過。P2 `p2-check-arena-1795836723681/report.json`、`p2-check-fresh-1795837230929/report.json` 各有 6 fixtures、18 模式案例，包含 16 個執行相符與 2 個跳過。三份 report 都綁定上述凍結工具。完整輸出見同目錄 `full-check.log`。
- **驗證範圍**：Windows x64、Java 8 與 JDK 17。本次結果限於上述測試與矩陣，53-fixture × 3-mode、Linux／macOS 實機、正式 JMH 與 Tenacity 整包驗收仍待獨立驗證。
