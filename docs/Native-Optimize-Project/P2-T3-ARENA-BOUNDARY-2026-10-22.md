# P2-T3 arena／Native 邊界修正（2026-10-22）

修正來源為 `8f1943314c6b58212f8795f98c09dc362f1b4d1b`，接續 `7d2d7d8` 記錄的 arena × vm-native 遞迴失敗。決策追加於 [ADR-005 §6](adr/ADR-005-frame-arena-and-bridge-lifecycle.md)。`Frames` 與 `FrameArena` 在 arena 模式保留 Java，以免生命週期 helper 巢狀進入固定大 stack 的 C interpreter；fresh 的自動選取與所有業務方法的明確選取維持原行為。

## 1. 工具與來源身分

| 項目 | 值 |
| --- | --- |
| 工作分支 | `codex/native-optimize-project-p2` |
| implementation source | `8f1943314c6b58212f8795f98c09dc362f1b4d1b` |
| 工具 SHA-256 | `3ac4bfd6fdb2afaa0167b38f1525c35dcc851dcba4f172e94c01bd1ce6a647cf` |
| 凍結副本 | `.evidence/native-optimize/p2-t3-tool-3ac4bfd6/facet-native.jar` |
| 建置來源 | `.evidence/native-optimize/p2-t3-clean-source-20261022/`，獨立 detached checkout，provenance `dirtyStatus` 空字串 |
| 原工作區 | 開工時已有 `.gitignore` 修改及未追蹤的 `AGENTS.md`、`opencode.json`；皆未納入本次實作 commit，也未改寫 |
| 工具鏈 | Temurin 17.0.20.1、Temurin 1.8.0_504、Zig 0.15.2、Gradle 8.14.5；單一 windows-x64 主機 |
| seed | `20261012`；不等於 P2 最終要求的 10 seed qualification |

所有獨立矩陣都明確以 `--tool-jar` 指向凍結副本。建置副本、凍結副本與各 run 的輸入副本逐項核對 SHA-256；不依賴 jar 位元組可重現性。驗收結果將由 `build-results.py` 從原始報告及產物 hash 推導成機讀 index。

正常 `:check` 在 `8f19433` 的乾淨 checkout 先行啟動，其既有 25 × 2 內建矩陣仍沿用直接讀 `build/libs` 的舊入口；它只作既有閘門結果，不代替本輪明確凍結的完整矩陣。發現這項落差後，另以 `6e5c718` 加入 `freezeDifferentialTool`，令內建矩陣也明確傳 `--tool-jar`。實際凍結任務與接線 probe 通過，probe 沒有執行矩陣。其工具 `379bdd9d…` 是 dirty tree 建置，只作接線測試，不換成本輪的正式工具身分；與 `3ac4bfd6` 比較，只有 jar 內的 build provenance 不同，程式及 runtime 內容相同。

## 2. 失敗機制與邊界

原 C interpreter 的診斷編譯在 prologue 配置 12,488 B，另 push 八個 8 B 暫存器，加上 return address，每次 entry 至少 12,560 B。原失敗 trace 中 `Frames.acquire → arena → peek` 同時存活的三層 interpreter，僅此就增加至少 37,680 B 的瞬間 stack 用量，尚未計入 JNI／Java bridge。helper 返回會退棧，不能把這三層視為每層遞迴永久累加。

這份組合語言是用原 run 的 generated C 及相同 compiler／target／O1 重新編譯，並非對原 DLL 的反組譯。fresh 的 `Frame.<init>` 只配置兩個陣列，initializer 原本就不參與 Native 自動選取；其 JVM frame 大小尚未逐位元組量測。來源副本、hash、組合語言、42 次雙 JDK stack 掃描與命令均保存在 `.evidence/native-optimize/p2-t3-stack-cost-20261022/`。

邊界以 `vmRuntimeOrigins` 的原始 runtime identity 對應改名後 class，沒有對 payload 類別名稱作前綴猜測。12 個原本可轉換的生命週期方法逐項記 `JAVA_ONLY_FRAME_LIFECYCLE`；三個 initializer 維持 `INELIGIBLE_MEMBER`。明確要求將邊界方法轉成 Native 時，在 NativeSemantics 改寫及候選發布前，以相同 capability code 精確拒絕。

新舊凍結工具的 C interpreter／header 與 `vmrt/loader-classes/` 所有 class 的 SHA-256 完全相同（`tool-runtime-comparison.json`）。本次修改的是工具的 Native 自動選取邊界，沒有改寫 FrameArena 的租借／清除演算法或 C interpreter。

## 3. focused 與負例

原失敗 fixture `arena-recursion-depth × vm-native` 在新 arena 模式使用預設 stack，完整輸出與 plain 相符；JDK 8 重播相符。新 fresh 的同一 focused 案例也相符。這些 run 是獨立的小分母，不能代替完整矩陣。

`verifyRuntimeSelection` 包含 class bytes 保留、逐方法理由、明確選取拒絕、既有 output 保全、精確 runtime origin 及 fresh 選取不變的回歸；`verifyFrameArena` 通過 593 個斷言。另有四個實際 CLI 負例：兩個 runtime class 的 acquire × 既有／不存在 output，全部以 `eligibility / JAVA_ONLY_FRAME_LIFECYCLE` 拒絕，未覆寫舊輸出、未發布新輸出，candidate 暫存檔已移除。故意指定不存在的 compiler，仍先得到邊界拒絕，證明檢查早於編譯。

focused 產物中的兩個邊界 class 與 `vm-stage.jar` 逐位元組相同。其 runtime Native 方法數為 34，fresh 為 46。少掉的 12 項是明列的 Java-only 邊界，不是成功的 Native 執行，也不能將兩種不同覆蓋率的耗時直接比較並歸因於 arena。

加上 `-Xverify:all -Xcheck:jni` 的 focused 診斷在 JDK 17 原始輸出相符。JDK 8 原始診斷 exit 0，但因 13 個 JDK `NetworkInterface.getAll` local-ref 警告而不符；原結果保留，再用既有 `jni_diagnostics` 的明確 `JDK8_NETWORKINTERFACE_LOCAL_REFS` 分類獨立確認業務輸出相符。沒有修改 fixture、吞掉 application JNI 警告或覆寫原 log。此診斷不等於完整 corpus 的 JNI qualification。

42 次 stack 診斷另觀察到舊 fresh 在 JDK 17 預設設定的單次 unwind64 失敗，與原 T3 正式 run 的成功不同；新 arena 在兩 JDK 的預設設定均相符。這個不利結果原樣保存，stack bracket 只能描述本機單次 JVM 邊界，不作固定跨執行緒／機器 stack 保證。

## 4. 完整驗收

`:facet-native:check` 已通過，exit 0，19 個 task 全部執行。check 結束後 jar SHA-256 仍為 `3ac4bfd6`，乾淨 checkout 的 git status 仍空白。42m 31s 是多組功能驗收同時執行的 wall time，不作效能證據。

| 閘門 | 實際結果 |
| --- | --- |
| `verifyContracts` | 75 |
| `verifyCodeRemapper` | 700 |
| `verifyStubEmitter` | 1361 |
| `verifyFrameArena` | 593 |
| `verifyRuntimeInjection` | 128（8 class × 4 seed） |
| `verifyHarness` | 10 tests，OK，含刻意的 baseline／converter／replay 故障 |
| `verifyOutputTransaction` | 9 項 PASS |
| `verifyReportContracts` | 23 項 PASS |
| `verifyNameCapacity` | plain／vm／native／vm-native 全 passed |
| `verifyNativeLoaderContext` | same-loader／mixed-loader／mixed-artifact 全 passed |
| `verifyRuntimeSelection` | 邊界、明確拒絕、位元組保留與既有 seeded lifting 回歸通過 |
| check 內建矩陣 | 25 fixture × vm／native，頂層 25 match；不是 46 × 3 分母 |

目前 fresh、arena 各 46 × 3 正式矩陣仍在執行；JDK 8 完整重播與版本化 oracle 尚待矩陣凍結後執行。此草稿不宣稱 arena 已達 function-verified。最終數字必須依機讀 index 及原始報告填入。

## 5. 範圍與下一步

這輪沒有重跑產品啟動、retention、正式 benchmark 或 P7 攻測；沒有建立 last-release-good／promotion 候選，也沒有改 fresh 預設值。部分 vm-native 的 12 方法覆蓋差異須保留在後續效能與防護比較中。

完整驗收完成後才繼續 T4 的 site metadata／ABI／cache 基礎。T4／T5 的 typed adapter 尚未實作，不能由本次 frame 邊界修正推論已完成。回滾以 `git revert 8f19433` 為實作單位，重新驗證成套產物；舊 arena × vm-native 已知會失敗，不可沿用新組態的資格。

## 6. 完整矩陣的失敗追加

上述「仍在執行」是本文件首次提交時的狀態。其後 `3ac4bfd6` 的 fresh、arena 完整矩陣都以 45 match＋1 run-failed 結束，exit 1。兩者均在 `arena-recursion-depth × vm-native` 的 `unwind64` 經 `VM.run` 進入 Native `Pool.code` 時發生 `StackOverflowError`；`descend64` 與 `mutual64` 已先完成。Java-only 生命週期邊界及 focused 的成功不足以完成 T3 資格。

兩個 JDK 8 watcher 都因來源矩陣未全綠而拒絕繼續，沒有產生本工具的完整成功 index 或 tag。失敗收據為 `.evidence/native-optimize/p2-t3-3ac4bfd6-failure-20261022/FAILED-MATRICES-RECEIPT-20261022.json`；原 run、stdout、候選產物與 helper 快照均保留，不能由後續修正重新標成成功。

後續獨立修正 `e22d1a8` 依方法已驗證的 `maxStack`／`maxLocals` 配置 C interpreter 的 operand／locals，保留原 reference sweep 門檻與容量。機制、正式工具及重新驗收結果另列於後續 Native frame 紀錄；本文件的 `3ac4bfd6` 工具身分及失敗判定保持不變。

`ad1058d2` 工具重新驗收的結果見 [Native frame 修正紀錄](P2-T3-NATIVE-FRAME-2026-10-22.md)及 [機讀 index](P2-T3-NATIVE-FRAME-INDEX-2026-10-22.json)。它建立 T3 修正的限定功能證據，不取代本節的 3ac4bfd6 失敗，也不表示整個 P2 已完成。
