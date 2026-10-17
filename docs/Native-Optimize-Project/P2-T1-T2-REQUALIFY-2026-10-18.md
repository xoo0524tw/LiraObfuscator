# P2-T1／T2 資格重驗記錄（2026-10-18）

T1 邊界 corpus 與 T2 `FrameArena` v1 提交之後，`5c76ae7` 修正了 `Renamer` 未涵蓋 `FrameArena`／`Frames` 的注入命名缺陷，`a1cae6c` 把 JDK 8 跨模式 oracle 從一次性腳本提升為 `scripts/` 的正式工具。兩者都動到 runtime 打包與驗證路徑，依 [P2 開發計畫](P2-DEVELOPMENT-PLAN.md) §15，受影響的資格必須對新工具身分重跑，不得沿用舊產物。本檔記錄那次重跑。

## 1. 身分

| 項目 | 值 |
| --- | --- |
| 分支／HEAD | `codex/native-optimize-project-p2` ／ `a1cae6cb2d7a10cbe96399b645ecce3beab77869` |
| 工具 SHA-256 | `70d3c2cce99edf7310c906002e9ac1d53744bf8e38659cb69cb5be62fa4c8569` |
| 建置來源 | `sourceHead` = `a1cae6cb2d7a10cbe96399b645ecce3beab77869`，`dirtyStatus` = 空字串，43 個來源檔 |
| 建置前後工作區 | `git status --porcelain=v1 -uall` 皆為空 |
| 凍結副本 | `.evidence/native-optimize/p2-t1t2-rerun-a1cae6c/facet-native.jar`，hash 與 `facet-native/build/libs/facet-native.jar` 相等 |
| 工具鏈 | JDK 17.0.20.1（Temurin）、zig 0.15.2、Python 3.14.7、Gradle 8.14.5 |
| 時間 | `:facet-native:check` 完成於 2026-10-17T20:45:29Z，矩陣完成於 2026-10-17T21:26:28Z |

`writeBuildProvenance` 設 `outputs.upToDateWhen { false }`，jar 位元組不可重現，所以凍結副本是身分錨點。P1 的凍結工具 `153693d9` 同時記在 `matrix-env.txt` 的 `frozenP1CopySha256`，兩個身分並存、不可互相替代。

## 2. gradle `:facet-native:check`

BUILD SUCCESSFUL in 12m35s，17 個 task（14 executed、3 up-to-date），exit 0。含 `verifyRuntimeInjection` 印出的 `Runtime injection naming checks passed: 128 (8 loader classes x 4 seeds)`，這是 `5c76ae7` 那條修正的閘門：8 個 loader class 含新增的 `FrameArena` 與 `Frames`，4 個 seed 各驗一次。

## 3. 46 fixture × 3 模式矩陣

命令 `python -X utf8 scripts/differential-check.py --modes vm,native,vm-native --tool-jar facet-native/build/libs/facet-native.jar --out differential/build/p2-t1t2-rerun-46x3-20261017-70d3c2cc`，exit 0。

| 分母 | 值 |
| --- | --- |
| fixture | 46／46 |
| 模式 | `vm,native,vm-native` |
| cell | 138／138 |
| `counts`（以 fixture 為單位） | `{"match": 46}` |
| `outcomes` | executionMatch 110、expectedRejection 14、incompleteSelection 0，另有 14 個 skip |
| 逐模式 | vm match 40／reject 6；native match 36／reject 2／skip 8；vm-native match 34／reject 6／skip 6 |

三個分母互相一致：逐模式 match 加總 110 等於 `outcomes.executionMatch`，reject 加總 14 等於 `expectedRejection`，skip 加總 14，110＋14＋14 = 138。infrastructure failure 為 0，沒有任何 fixture 以縮小選取的方式被「修好」。

T1 新增的邊界 fixture 全數在分母內並全部 match：`arena-recursion-depth`、`arena-alternating-shape`、`arena-callback-reentry`、`arena-exception-roots`、`arena-return-shapes`。T2 的 `FrameArena` v1 預設關閉，這些 fixture 走的是既有 fresh-frame 路徑，所以這次矩陣證明的是「arena 程式碼進入 runtime 之後沒有回歸」，不是「arena 已啟用且正確」。

## 4. 閘門：`.tools/check-p2-report.py`

schema `native-optimize-p2-report-gate/1`，exit 0，`problems 0`，verdict PASS。它獨立核對四件事：分母涵蓋宣稱的 46 × 3、工具身分等於 `70d3c2cc` 且建於 `a1cae6c` 的乾淨樹、1604 個記錄產物全部存在且 hash 未漂移、逐 cell 狀態與產物一致。輸出在 `.evidence/native-optimize/p2-t1t2-rerun-a1cae6c/logs/matrix-report-gate.json`。

## 5. JDK 8 重播與跨模式 oracle

`scripts/replay-differential.py` 對凍結 manifest 重跑，exit 1。184 列（46 fixture × `native,plain,vm,vm-native`）的組成為 match 152、expected-reject-no-runtime-artifact 14、not-selected-no-runtime-artifact 14、oracle-mismatch 4，inline guard 回報 `problems=0`，即組成與已記錄的模式完全相符。

exit 1 的唯一原因是那 4 個 oracle-mismatch，全部落在 `error-observation` 這一個 fixture 的四個模式上，包含未混淆的 `plain`。該 fixture 的目的就是觀察例外文字，而 JDK 9+ 在 `ClassCastException.getMessage()` 加入 module 與 loader 描述，這是 JDK 自身的差異，不是工具行為。`replay-differential.py` 在 plain oracle 不符時短路，所以三個混淆模式在 JDK 8 沒有被重播執行；這個洞由下一段的獨立 oracle 補上。

`scripts/jdk8-cross-mode-oracle.py`（`a1cae6c` 提升）以 harness 自己的 `run_jar`／`jni_diagnostics`／`completion_failure` 在 JDK 8 實際執行四個 frozen jar，exit 0。四份 normalized 輸出逐位元組相同，SHA-256 `fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82`，與 P1 收尾記錄的值一致；completion contract 在 JDK 8 的四個模式與 JDK 17 的 oracle 都成立。

## 6. 封存

`scripts/archive-differential-evidence.py` 複製 1155 個檔案（766.1 KB）到 `.evidence/native-optimize/p2-t1t2-rerun-a1cae6c/differential-runs/`，0 error，secret 掃描未命中。`sha256sum -c` 在複製樹驗證，1155 行全部 OK、無一行非 OK。`MANIFEST.json` 記 `toolJar.sha256` = `70d3c2cc…`、`head` = `a1cae6c`、`branch` = `codex/native-optimize-project-p2`。

封存前先比對過 `facet-native/build/libs/facet-native.jar` 與凍結副本的 hash，兩者相等，所以 manifest 記的 jar 就是閘門驗過的那一個。封存之後才開始 P2-T3 的工作。

原始 run 仍在 `differential/build/p2-t1t2-rerun-46x3-20261017-70d3c2cc/` 與 `…-replay8/`。`differential/build` 是建置目錄，clean 會清掉，權威副本是封存樹。

## 7. 這份證據不證明什麼

1. 不證明 `FrameArena` 啟用後正確。T2 的 arena 預設關閉，本次矩陣走 fresh-frame 路徑。
2. 不證明效能改善。benchmark 未重跑；[P2-T0 基線](P2-T0-BASELINE-2026-10-18.md) 是量測分母，不是改善宣告。
3. 不證明產品轉換、啟動 smoke 與 retention。那三項在 P1 收尾以 `153693d9` 驗過，工具身分已換成 `70d3c2cc`，沿用需要另列來源差異與理由。
4. 不證明 P2-T3 的 ASM tree stub。stub 產生路徑在本次矩陣時仍是既有的自製 emitter。
5. 不建立 `last-release-good` 或 promotion 候選。function-verified 不等於 promotion-ready。
6. 不證明跨機重現性與 jar 位元組可重現性。全部 run 在同一台 windows-x64。
