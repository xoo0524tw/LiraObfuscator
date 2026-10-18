# P2-T3 ASM tree stub 記錄（2026-10-18）

T3 依 [ADR-006](adr/ADR-006-asm-tree-stub-generation.md) 把 stub 產生從自製直線 emitter 換成 ASM tree，並讓每條出口路徑都 release Frame。同一輪把 `--vm-frame-mode` 接進差分矩陣，`fresh` 與 `arena` 兩種 stub 政策因此第一次各自跑完整 46 fixture × 3 模式。fresh 全綠，逐項與 [T1／T2 重驗](P2-T1-T2-REQUALIFY-2026-10-18.md) 的基線相同；arena 有一個 vm-native cell 以 `StackOverflowError` 失敗，實測範圍見第 7 節。

## 1. 身分

| 項目 | 值 |
| --- | --- |
| 分支／HEAD | `codex/native-optimize-project-p2` ／ `c2c1038dbd92635fe72a4c1f96a2e6ebdd983666` |
| 工具 SHA-256 | `05631d0d0a006f1ab80c20a01e5f2242714a9bee9cc50fd43a8887c5eada68f4` |
| 建置來源 | `toolBuild.sourceHead` = `c2c1038dbd92635fe72a4c1f96a2e6ebdd983666`，`dirtyStatus` = 空字串，46 個來源檔 |
| 執行期來源 | 兩個矩陣 report 的 `source.head` 都是 `c2c1038…`，`source.status` 空字串，`source.diff` 長度 0 |
| 凍結副本 | `.evidence/native-optimize/p2-t3-tool-05631d0d/facet-native.jar`，hash 與 `facet-native/build/libs/facet-native.jar` 相等 |
| 工具鏈 | JDK 17.0.20.1（Temurin）建置與執行、JDK 1.8.0_504（Temurin）重播與 oracle、zig 0.15.2、Python 3.14.7、Gradle 8.14.5、Windows 11 build 26300 |
| 時間 | fresh 矩陣 `generatedUtc` 2026-10-17T23:50:34Z，arena 矩陣 2026-10-18T00:29:52Z，封存 2026-10-18T10:12:24+0800 |

`writeBuildProvenance` 設 `outputs.upToDateWhen { false }`，jar 位元組不可重現，凍結副本仍是身分錨點。P1 的 `153693d9` 與 T1／T2 的 `70d3c2cc` 都在原地，三個身分並存、不可互相替代。

封存 manifest 的 `facetCc` 是 null，因為歸檔那個 shell 沒有匯出 `FACET_CC`；權威值在每個 report 的 `facets.FACET_CC`，兩次矩陣都記 `.tools/zig-x86_64-windows-0.15.2/zig.exe`。

## 2. 改動

| commit | 內容 |
| --- | --- |
| `24336db` | `ClassFile.addConstant` 對 long／double 回傳常數自己的 index，而不是 8 位元組佔用的第二個 slot |
| `a12ddc8` | stub 改以 `MethodNode` 產生；`StubEmitter.FrameMode` 分成 `FRESH`／`ARENA`；ARENA 走 `Frames.acquire`／`release`，用 catch-all handler 加產生的 StackMapTable 保證每條出口都 release |
| `28ec939` | donor seed class 保留 `BootstrapMethods`。JVMS 4.7.23 規定 pool 內有 tag 17／18 就必須有該 attribute，ASM `ClassReader` 在 `ClassReader.java:3511` 丟沒有訊息的 `IllegalArgumentException`，lambda fixture 因此掛掉 |
| `781727c` | `verifyCodeRemapper` 與 `verifyStubEmitter` 兩個 gradle 閘門，掛在 `check` 上 |
| `c2c1038` | `scripts/differential-check.py` 新增 `--vm-frame-mode`，report 記 `vmFrameMode`，並用工具自己印出的 `frame-mode <ENUM>` 反查旗標有沒有被吃掉 |

`c2c1038` 的 body 有一個簡體字「变成」，應為「變成」。依「往前修，不改寫歷史」的決定與 `fec6d18` 的先例不 amend，在此登記更正。

`781727c` 的 body 宣稱 `verifyReportContracts` 有 23 個 case，實際是 21。兩次 check log（`12m 32s` 與 `12m 18s`）都印出 21 行 `PASS`，另 9 行屬於 `verifyOutputTransaction`，全檔 `PASS` 合計 30。那個數字不影響任何分母，但已提交的 body 同樣不改寫，在此登記更正。

## 3. gradle `:facet-native:check`

BUILD SUCCESSFUL in 12m 18s，19 個 actionable task（16 executed、3 up-to-date），exit 0。

| 閘門 | 結果 |
| --- | --- |
| `verifyCodeRemapper` | 700（256 opcode × length／whitelist／cp、12 項具名 policy 拒絕、StackMapTable frame walk 與 cp 轉譯） |
| `verifyStubEmitter` | 1361（12 shape × 2 frame mode，加 coverage floor、選項詞彙、lift 不符拒絕，以及一個 pool 內含 invokedynamic site 的 target） |
| `verifyFrameArena` | 593 |
| `verifyRuntimeInjection` | 128（8 loader class × 4 seed） |
| `verifyContracts` | 75 |
| `verifyReportContracts` | 21 項全 PASS，含先前失敗的 `discovery` |
| `verifyDifferential` | 25 fixture × `vm,native`，`totals: match=25` |
| `verifyOutputTransaction` | 9 項全 PASS |
| `verifyHarness` | 5 個刻意的 `CONVERT-FAILED` 負向控制：ClassNotFoundException、Compiler not found、Missing resource、Invalid argument、internal error |

`verifyStubEmitter` 的 1361 是 T3 的主要單元證據。它拿一個含真實 `LineNumberTable`、未知 `FacetOpaque` Code attribute、exception table 與 member-level `Deprecated` 的 donor class 做 round trip 逐位元組比對，而不是只檢查產生器有沒有丟例外。

## 4. fresh 46 × 3 矩陣

命令 `python -X utf8 scripts/differential-check.py --modes vm,native,vm-native --vm-frame-mode fresh --tool-jar facet-native/build/libs/facet-native.jar --out differential/build/p2-t3-fresh-05631d0d`，exit 0。

| 分母 | 值 |
| --- | --- |
| fixture | 46／46，`counts {"match": 46}` |
| cell | 138／138 |
| `outcomes` | executionMatch 110、expectedRejection 14、incompleteSelection 0，另 14 個 skip |
| 逐模式 | vm match 40／reject 6；native match 36／reject 2／skip 8；vm-native match 34／reject 6／skip 6 |
| 記錄產物 | 1604 |

三個分母互相一致：40＋36＋34 = 110 = `executionMatch`，6＋2＋6 = 14 = `expectedRejection`，8＋6 = 14 skip，110＋14＋14 = 138。infrastructure failure 0，沒有任何 fixture 以縮小選取的方式被修好。14 個 reject 全對應 fixture 自己宣告的 `expect: reject`，落在 monitor 四例、`method-handle-call` 與 `caller-sensitive`。

這組數字與 T1／T2 基線（工具 `70d3c2cc`）逐項相同，連 1604 個產物筆數也相同。stub 產生路徑整段換掉之後 fresh 模式的可觀察行為沒有變化，這比只跑遷移 driver 強。

## 5. JDK 8 重播與跨模式 oracle

`scripts/replay-differential.py` 對凍結 manifest 重跑，exit 1。184 列（46 fixture × `native,plain,vm,vm-native`）的組成為 match 152、expected-reject-no-runtime-artifact 14、not-selected-no-runtime-artifact 14、oracle-mismatch 4。

exit 1 的唯一原因是那 4 個 oracle-mismatch，全部落在 `error-observation` 一個 fixture 的四個模式，包含未混淆的 `plain`。`replay-differential.py` 在 plain oracle 不符時短路，三個混淆模式在 JDK 8 沒有被重播執行。

`scripts/jdk8-cross-mode-oracle.py` 補上這個洞，exit 0，verdict `jdk8-cross-mode-equivalent; strict byte oracle is JDK-version sensitive`。四個模式在 JDK 8 的 normalized 輸出逐位元組相同，SHA-256 `fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82`，與 P1 收尾和 T1／T2 記錄的值一致；completion contract 在 JDK 8 的四個模式與 JDK 17 的 oracle 都成立。與 JDK 17 只差兩行 `ClassCastException` 文字，JDK 9+ 在 `getMessage()` 加入 `class` 前綴與 module／loader 描述。報告在 `.evidence/native-optimize/p2-t3-jdk8-cross-mode-oracle-20261018/`。

那個 hash 與前兩次相同，代表 stub 換成 ASM tree 之後，`error-observation` 在 JDK 8 的可觀察輸出沒有任何位元組改變。

## 6. arena 46 × 3 矩陣：45 match、1 run-failed

同一支凍結工具，只把旗標換成 `--vm-frame-mode arena`，`--out differential/build/p2-t3-arena-05631d0d`，exit 1。

| 分母 | arena | fresh 對照 |
| --- | --- | --- |
| `counts` | `{"match": 45, "run-failed": 1}` | `{"match": 46}` |
| `outcomes` | executionMatch 109、expectedRejection 14、incompleteSelection 0 | 110／14／0 |
| vm | match 40／reject 6 | 相同 |
| native | match 36／reject 2／skip 8 | 相同 |
| vm-native | match 33／reject 6／skip 6／run-failed 1 | match 34／reject 6／skip 6 |
| 記錄產物 | 1604 | 1604 |

唯一差異是 `arena-recursion-depth` 的 vm-native cell。同一 fixture 的 plain、vm、native 三格在 arena 模式都 match，vm 與 native 的 coverage 也與 fresh 相同（`requested 4`、`nativeRuntime 46`）。兩次矩陣的轉換輸出印的是同一個 pool `fqL9w/e6WKX/daiv`、同一個 seed 20261012，只有 `frame-mode ARENA` 與 `frame-mode FRESH` 不同；該 fixture 的 `plain.normalized.txt` 與 `native.normalized.txt` 在兩次 run 的 SHA-256 也相同。兩支 jar 的差異因此被限制在 stub 的 frame 政策。

## 7. `arena-recursion-depth` 的失敗範圍（實測）

fixture 輸出 13 行，契約要求其中 11 行，涵蓋深度 1、16（ADR-005 §2.3 的 cached budget 邊界）、17（超過一格）、64，加上 mutual recursion 與 unwind。arena × vm-native 印出 `descend1=1`、`descend16=136`、`descend17=153` 之後丟 `java.lang.StackOverflowError`，exit 1，其餘行全部缺席。深度 1／16／17 都通過，包含 spill 路徑，失敗點在 `descend(64)`。

stack trace 完整未被截斷，198 個 frame：64 個 `diff.ArenaRecursionDepth.descend(Native Method)`、63 個 `fqL9w.e6WKX.QyZ.run(VM.java:273)`、63 個 `diff.ArenaRecursionDepth.__fnj_sem$6`、底部一個 `main`，頂端是當下的 acquire 鏈六格。

```
at fqL9w.e6WKX.M2QLVU5.peek(Native Method)
at fqL9w.e6WKX.M2QLVU5.__fnj_sem$10(Frames.java)
at fqL9w.e6WKX.M2QLVU5.arena(Native Method)
at fqL9w.e6WKX.M2QLVU5.__fnj_sem$0(Frames.java)
at fqL9w.e6WKX.M2QLVU5.acquire(Native Method)
at diff.ArenaRecursionDepth.__fnj_sem$1(ArenaRecursionDepth.java)
```

每層的穩定成本是三格 Java frame。arena 多出來的是 acquire 鏈：`Frames.acquire`、`FrameArena.arena`、`FrameArena.peek` 三個 runtime 方法都被 nativeize，每一次各自進 C interpreter 並帶一個 `__fnj_sem$N` Java bridge frame。標著 `(Native Method)` 的 C 活化不出現在 Java trace，但和 Java frame 共用同一條 thread stack。fresh 沒有丟 trace 所以它的逐層結構無法直接觀察，`descend → run → __fnj_sem$6` 這三格來自 VM dispatch 與遞迴呼叫本身、與 frame 政策無關，屬於推論而非觀測。

用同一支凍結 jar 做 `-Xss` 掃描（JDK 17.0.20.1，完整輸出在 `.evidence/native-optimize/p2-t3-arena-stackdiag-20261018/xss-bracket.log`）：

| `-Xss` | arena exit | fresh exit |
| --- | --- | --- |
| 256k～960k | 1 | 1 |
| 1m | 1 | 0 |
| 1056k、1088k、1120k、1152k、2m、4m、16m | 0 | 0 |

arena 在 `-Xss4m` 與 `-Xss16m` 都印出全部 13 行，含 `descend64=2080`、四個 `mutual*`、`unwind64=bottom`、`ok`，exit 0，而且那 13 行的 SHA-256 是 `7477f4c42d926cb6a3b3937ca257d4a64be705cd4e90ffbf46851ac90346d5c8`，與同一 run 的 `plain.normalized.txt` 逐位元組相同。fresh 的最小值落在 960k 與 1024k 之間，arena 落在 1024k 與 1056k 之間，差距不到 56 KB，換算 64 層約每層 1 KB 以內。平台預設值被這兩組結果夾在 960k 與 1056k 之間（`ThreadStackSize = 0`，即使用平台預設），剛好落進那道縫。

據此可以確定兩件事。arena 在深度 64 的語意是對的，給足夠 stack 就產出與 plain 逐位元組相同的輸出，沒有 frame 洩漏、沒有無界遞迴、沒有 arena 深度算錯。失敗的機制是 thread stack 預算：arena 的 acquire 鏈墊高每層成本，把一個本來就貼著預設 stack 上限的 fixture 推過去。

還沒量的是每層成本的分解：C interpreter 活化的實際位元組數、acquire 鏈三格 native entry 各佔多少、fresh 的 `new Frame(w,r)` 路徑在 nativeize 之後佔多少。沒有這組數字，就不能判斷該降低 acquire 鏈的成本，還是該承認 arena × vm-native 需要更高的 stack 下限並把這件事寫進文件與 capability。

## 8. 兩條候選方向（未決定）

依 [P2 計畫](P2-DEVELOPMENT-PLAN.md) §9，含 `invokeExact` 的 dispatch 與必要 JVM 語意 helpers 都要有明確的 Java-only 邊界或能力拒絕，不得繞過 S9 交給 C 反射入口。

1. 把 arena 熱路徑（`Frames.acquire`／`release`、`FrameArena.*`）排除在 `--vm-nativeize-runtime` 的自動選取之外，當成明確的 Java-only 邊界。§9 本來就為必要 JVM 語意 helpers 保留了這個處理方式。代價是 runtime 原生覆蓋率下降，`nativeRuntime` 不再等於 46，必須逐方法重新量 converted／refused／Java body，不能沿用舊數字。
2. 提高 payload 的 `-Xss`。這條不可接受：plain 與 fresh 都在預設 stack 跑到深度 64，fixture 契約也要求這個深度，加 stack 只是把量測結果調成通過。

§9 另有一條硬性要求：arena × native 若真的不支援，必須在 candidate 發佈前精確拒絕，不能在執行期用 `StackOverflowError` 失敗。目前的行為是執行期失敗，所以無論選哪條方向，精確拒絕這項都還沒做到。

方向 1 是否成立，取決於第 7 節末尾那組未量的分解數字。

## 9. 交接欄位

| 欄位 | 值 |
| --- | --- |
| 實作狀態 | implemented。fresh 與 arena 兩條路徑都接進 `VmRewriter`，`--vm-frame-mode` 可選，預設 `fresh` |
| 功能驗證 | fresh：function-verified。arena：failed，`arena-recursion-depth` × vm-native |
| 效能驗證 | not-evaluated。benchmark 未重跑，[P2-T0 基線](P2-T0-BASELINE-2026-10-18.md) 只是量測分母 |
| 防護驗證 | not-evaluated。本輪沒有跑 profile／policy hash 比對 |
| Promotion | experimental。arena 未達 function-verified，fresh 也只是 function-verified，不等於 promotion-ready |
| implementation SHA | `24336db`、`a12ddc8`、`28ec939` |
| verification／evidence SHA | `781727c`（gradle 閘門）、`c2c1038`（矩陣旗標） |
| last-function-good | `c2c1038` 配工具 `05631d0d`，限 fresh 模式 |
| last-release-good | 未建立 |
| rollback | 逐 commit `git revert`。`c2c1038` 只動 harness，revert 之後矩陣退回固定 fresh；`781727c` 只加測試與 gradle 閘門；`28ec939` 與 `a12ddc8` 是 stub 路徑本體，revert `a12ddc8` 會同時拿掉 arena stub 政策，等於回到 P1 的自製 emitter。不用 `reset --hard`，`07f6b21` 已在 origin，不改寫歷史 |

## 10. 封存

`scripts/archive-differential-evidence.py` 複製 2003 個檔案（1 304 536 B）到 `.evidence/native-optimize/p2-t3-dual-mode-20261018/`，0 error，secret 掃描未命中，`sha256sum -c differential.sha256` 在複製樹執行、無一行非 OK。`MANIFEST.json` 記 `toolJar.sha256` = `05631d0d…`、`head` = `c2c1038…`、`branch` = `codex/native-optimize-project-p2`、三個 run 名稱。兩份矩陣 report 的 `toolJarSha256` 都等於 manifest 的值，也等於凍結副本旁的 `TOOL-SHA256.txt`；`vmFrameMode` 分別記 `fresh` 與 `arena`。

封存是純文字，jar／dll／obj 依設計排除，因為完整三模式矩陣約 1.5 GB，能支撐宣稱的部分不到 0.5 MB。原始 run 仍在 `differential/build/` 底下三個目錄，那是建置目錄，clean 會清掉，所以第 7 節診斷用的兩支 jar 與相關 log 另行複製到 `.evidence/native-optimize/p2-t3-arena-stackdiag-20261018/`，17 個檔案，`sha256sum -c SHA256SUMS.txt` exit 0，含 `xss-bracket.log`、`BYTE-IDENTITY.txt` 與 arena／fresh 各自的 `vm-native.jar`、`vm.jar`、harness log。

失敗的 arena run 原樣保留，沒有重跑覆蓋，也沒有縮小選取。arena 的 JDK 8 重播刻意未執行：那次 run 不乾淨，修好之後會產生新的 arena run 需要新的重播，現在跑是白跑。

## 11. 這份證據不證明什麼

1. 不證明 arena 可以啟用。arena × vm-native 有一個真實失敗，`--vm-frame-mode` 的預設值仍是 `fresh`，改預設留給另一個通過門檻的 commit。
2. 不證明效能改善。benchmark 未重跑，T0 基線不是改善宣告。
3. 不證明產品轉換、啟動 smoke 與 retention。那三項在 P1 收尾以 `153693d9` 驗過，工具身分已換兩次，沿用需要另列來源差異與理由。
4. 不證明 typed adapter（T4）。stub 的呼叫端仍是既有的 `asSpreader`／`Object[]` 路徑，本輪只換 stub 自己的產生方式與 frame 釋放。
5. 不建立 `last-release-good` 或 promotion 候選。
6. 不證明跨機重現性與 jar 位元組可重現性。全部 run 在同一台 windows-x64，`outputs.upToDateWhen { false }` 仍讓 jar 不可重現。
7. 不證明 P7 的實際防護強度。

## 12. 下一步

1. 量第 7 節缺的分解數字：acquire 鏈三格 native entry 與 fresh 的 `new Frame` 路徑各佔多少 stack。做法是對 `-Xss` 做更細的掃描，或直接在 C interpreter 側記 stack pointer。
2. 依量測結果在 §8 的兩條方向中選一條。若選 Java-only 邊界，先在 ADR-005 或 ADR-006 追加 superseding decision，再改 `--vm-nativeize-runtime` 的自動選取，並重新量每方法 converted／refused／Java body。
3. 無論哪條，補上 §9 要求的 candidate 發佈前精確拒絕：arena × vm-native 若不支援，要在轉換期報出來，不能在執行期丟 `StackOverflowError`。
4. 修好之後重跑 arena 46 × 3 與它的 JDK 8 重播，產生新工具身分並重新封存。
5. 之後才進 T4（site metadata／ABI／cache 基礎）。
