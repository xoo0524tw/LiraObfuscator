# P2-T5 typed invoke（2026-10-25）

`1ed87e5`＋`9145d97`＋`36959d6`＋`d9936c3`＋`267be11`＋`e8ae29f` 完成 P2-T5 typed invoke：支援的 invoke site 以原 caller class 內每站一個 static synthetic `(Frame)void` adapter 執行整個單一操作呼叫，dispatch 端以 `MethodHandle.invokeExact(frame)` 呼叫——全程無 `Object[]`、無裝箱。全部 site 預設仍走 legacy opcode；typed 路徑是 `--vm-invoke-mode` 的 opt-in 能力。這是 **T5 的限定功能驗證**：P2 仍 in progress，typed field（T6）、cache 淘汰／卸載／integrity（T7）、效能與防護（T9／P7）不在本輪。

## 1. 來源與工具

| 項目 | 身分 |
| --- | --- |
| 分支 | `codex/native-optimize-project-p2` |
| implementation／verification source | `e8ae29fa5b7e1e08f90e797d70f46c476920193dc7d5b35d073a4d39a95ed433` 之前的 `267be11` 加上 `e8ae29f`；矩陣與 check 皆在 `e8ae29f` |
| 凍結工具 SHA-256 | `f82a375ec90e163d0cf6d5a2fcdcc1086755cba579ae552e34f1e9767ec08048` |
| 工具副本 | `.evidence/native-optimize/p2-t5-tool-f82a375e/facet-native.jar`（provenance `sourceHead`=`e8ae29f`、`dirtyStatus` 空、52 來源檔） |
| 乾淨 checkout | `.evidence/native-optimize/p2-t5-clean-source-20261024`（detached worktree @ `e8ae29f`，矩陣與 check 執行時 status 空） |
| 工具鏈／範圍 | Temurin 17.0.20.1、Temurin 1.8.0_504、Zig 0.15.2、Gradle 8.14.5；單一 windows-x64、seed 20261012 |
| hash index | `.evidence/native-optimize/p2-t5-f82a375e-SHA256SUMS.txt`，10,750 檔，`sha256sum -c` 全 OK |

正式矩陣一律以 `--tool-jar` 指向凍結副本；四個矩陣 report 的 `toolJarSha256` 皆為 `f82a375e…`、`source.status` 空。

## 2. 實作範圍

- **runtime（`1ed87e5`）**：`Isa.TYPED_INVOKE = 159`，唯一 operand 是原始 bytecode PC（siteId）。pool 宣告 `RuntimeAbi.FEATURE_TYPED_INVOKE` 時必須提供 `Pool.adapters(codeId)`：每個 site row 一個以 method key+4、row index 為 salt 加密的 adapter 名稱（legacy row 為空字串）。`ProgramState` 建立時驗證名稱表長度與每列契約（typed 站點需非空且僅 `[A-Za-z0-9_$]`，legacy 站點必須為空）；未宣告 feature 的 pool 出現 typed 站點即拒絕。`siteIndexOf` 二分搜尋把 operand 映回 row。首次 dispatch 由 `resolveAdapter` 以原 caller `Lookup.findStatic` 解析精確 `(Frame)V` handle，CAS 發佈完整 `AdapterEntry`；連結失敗照 JVM invoke-site 語意拋出且不快取。`VM.run` 以 `invokeExact(f)` 呼叫，目標例外沿 TYPED_INVOKE word 的原始 PC 進入既有 handler lookup。Runtime ABI 維持 MAJOR 1／generator `facet-vm/2`（T4 的 feature-gating 慣例）；未宣告 feature 的舊 pool 不受影響。
- **工具端（`9145d97`）**：`Lifter` 在 typed-auto／typed-required 模式下把「virtual／interface／static 且無 erased bridge」的 invoke 站點路由為 `TYPED_INVOKE siteId`；constructor、super/private、erased bridge 保持 legacy。`typed-required` 對任何不符站點以 `LiftFail`（`typed-required: pc … cannot take the typed route`）在發佈前拒絕轉換；每個 site 的 `routeReason` 記錄分流理由。`TypedAdapterEmitter` 在原 caller class 產生 adapter（class caller `PRIVATE|STATIC|SYNTHETIC`、interface caller `PUBLIC|STATIC|SYNTHETIC`）：reference 輸入 `f.r[reg]`＋對原 verifier 已證可指派型別的 checkcast、primitive 輸入 `f.w[reg]` raw bits 轉換（與 stub 參數／`unboxKind` 慣例一致）、以原始 opcode 與 reference tag 執行單一操作、成功後才寫入目的 register。容量閘（CP u2、methods u2、code_length u2）以 `ADAPTER_CAPACITY` 精確拒絕，不靜默 fallback。`CodePoolGen` 產生 ADPTS 表與條件 feature 位元；`VmRewriter.InvokeMode`（legacy／typed-auto／typed-required）為 opt-in，預設 legacy。
- **CLI 與報告（`36959d6`）**：`--vm-invoke-mode` 傳遞並驗證實際套用模式；report 記 `vmInvokeModeRequested` 與 `vmInvokeMode`（legacy 保留 T4 標籤 `legacy-resolved-handles`）、逐 site `adapterName`／`adapterDesc`／`adapterBodyHash`；harness `--vm-invoke-mode` 記入 run report。
- **corpus（`d9936c3`）**：新增 `typed-interface-caller` fixture（46→47），覆蓋 interface caller 的 PUBLIC adapter 形狀——`interface-caller` 的唯一站點是 super 呼叫，原 corpus 未觸及該形狀。`Greeter` 不選取，使 adapter 呼叫未虛擬化目標。
- **report feature mask（`e8ae29f`）**：轉換 report 原記 `Result` 初始值 `FEATURE_SITES`，即使 pool 實際要求 `FEATURE_TYPED_INVOKE`。`CodePoolGen.featureMask` 改為 package-visible，`VmRewriter` 在產生 pool 後記錄同一遮罩；`BridgePlanCheck` 增加遮罩跟隨路由的斷言。此缺陷由 capability checker 對正式矩陣核對時發現（218 個 typed site 執行中 report 卻稱 features=1），僅影響報告欄位，runtime 從 `pool.features()` 讀實際值。
- **harness 修正（`267be11`）**：`VM_INVOKE_MODE` 補模組層預設，`check-name-capacity.py` 直接呼叫 `convert()` 時不再 NameError。
- **nativeize 邊界**：無需新邊界。`VM#run` 自 T4 起在 nativeize 階段即被既有 `SIGNATURE_POLYMORPHIC` 規則精確拒絕（`ACCESS_CLASS.invokeExact` 所致），T5 dispatch 位於同一方法自動落入同一邊界；正式矩陣 capability report 逐項核對。

## 3. 乾淨來源 `:facet-native:check`

`e8ae29f` 乾淨 worktree 的 `:facet-native:check` BUILD SUCCESSFUL 16m 52s，24 actionable tasks 全執行（`--rerun-tasks`），內建差分 run `report.json` 記 `source.head`=`e8ae29f…`、`source.status`=""、check-time jar `845f67ca…`（與凍結工具並存、角色不同）。分母：75 contracts、700 CodeRemapper、1361 StubEmitter（12 shapes × 2 frame modes＋coverage floor＋選項詞彙＋lift-mismatch 拒絕）、593 FrameArena、66,594 Native C root/entry 合約、192 injection、23 report cases、9 output cases、BridgePlan（7 sites：3 erased／4 direct＋typed-auto 路由＋typed-required 拒絕＋feature mask）、ProgramState（adapter 名稱契約＋typed resolve/invokeExact）、TypedAdapter（7 adapters）、harness 10 tests、內建矩陣 25 match／39 execution match／3 expected reject／0 incomplete。

check 前兩次嘗試保留原樣、不重新標記：attempt1（head `a8ef6c3` 之前身、harness 模組層 NameError）與 attempt2（head `267be11`、untracked check log 造成 dirty provenance）；同日第一次通過版（head `267be11`／`e8ae29f`）因 check 自身 log 寫在 worktree 內使其差分證據 `source.status` 非空，以 log 樹外的方式重跑取得上述乾淨記錄。教訓與 dirty-source 事件同源：**任何樹內新檔案都會進入 provenance**。

## 4. 完整矩陣（凍結工具 `f82a375e`，47 fixture × vm,native,vm-native）

| 矩陣 | 頂層 | execution match | expected reject | skip | exit |
| --- | --- | --- | --- | --- | --- |
| fresh-legacy（預設） | 47 match | 111 | 14 | 0 | 0 |
| fresh-typed-auto | 47 match | 111 | 14 | 0 | 0 |
| arena-legacy | 47 match | 111 | 14 | 0 | 0 |
| arena-typed-auto | 47 match | 111 | 14 | 0 | 0 |

逐模式與 T4 相同形狀：vm 40/6/0、native 36/2/8、vm-native 34/6/6（match/reject/skip）。capability 檢查（`.evidence/native-optimize/p2-t5-check-capability.py`，已存證據區）對四個矩陣全過：34 個成功 vm-native cells、396 sites（297 invoke、99 field）；typed 矩陣 218 typed（全部帶 adapterName／adapterDesc／adapterBodyHash，descriptor 皆 `(L<renamed Frame>;)V`）＋178 legacy（皆有 routeReason、無 adapter 欄位）；legacy 矩陣 0 typed。feature 位元 per-pool 核對：7 個無 typed site 的 payload（super-bridge-collision、overflow-wrap、deep-array、isolated-loaders、optional-caller、wide-receiver、arena-alternating-shape）正確發佈 SITES-only pool。

## 5. JDK 8 重播與獨立 oracle

四個矩陣的 JDK 8 原始重播皆 exit 1：188 列中 154 match、14 expected-reject-no-runtime-artifact、16 not-selected-no-runtime-artifact、4 oracle-mismatch。四項 mismatch 全在 `error-observation`（與 JDK 17 相比的兩行 ClassCastException 版本文字），原始非零結果保留、未改標。

獨立 `jdk8-cross-mode-oracle.py` 對四個矩陣皆 exit 0：verdict `jdk8-cross-mode-equivalent; strict byte oracle is JDK-version sensitive`，四模式 normalized 輸出 SHA-256 皆為 `fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82`（與 P1／T1～T4 相同值），completion contract 在 JDK 17 oracle 與 JDK 8 四模式皆成立。

## 6. 限制與下一步

本輪只建立 T5 的限定功能證據：typed field 未實作（`vmFieldMode` 全 `legacy-resolved-handles`、field site 全 legacy）；adapter cache 無淘汰／卸載／integrity 驗證（T7）；typed-required 模式只有 BridgePlanCheck 的拒絕測試，未跑完整矩陣；未重跑正式 paired benchmark、產品啟動、retention、多 seed、第二台主機或 P7 攻測。效能與防護 **not-evaluated**、promotion **not-established**；`FrameArena` 仍預設關閉、invoke 預設 legacy。typed 矩陣的 nativeRuntime 覆蓋與 legacy 相同邊界（T3 的 12 個 Java-only 方法），覆蓋差異須帶入後續效能與防護比較。

開發期事件（全部保留原樣、不入分母）：`p2-t5-fresh-typedauto-b98826e1-dirty-source`（草稿文件放入 docs/ 造成 dirty source，重跑）、`p2-t5-arena-legacy-b98826e1-dirty-interrupted`（同鏈中止）、三個 `p2-t5-*-b98826e1-stale-report-features`（舊工具身分 `b98826e1` 的矩陣，top-level 與 execution 結果有效但 feature 欄位失真，由 `e8ae29f` 修正後以 `f82a375e` 重跑）、`p2-t5-fresh-legacy-f82a375e-nativeconvert-transient`（memory-model×native 的 zig spawn 暫態 SystemResources，同 fixture 的 vm-native 在同一 run 內成功編譯）、`p2-t5-fresh-legacy-f82a375e-killed-unknown`（外部 SIGKILL，跑至 monitor-iteration 附近，原因不明）。另有一次同機 DLL 載入暫態拒絕事件（2026-10-24 dev 期間，`UnsatisfiedLinkError: 存取被拒`），同位元組 DLL 於專案目錄／%TEMP%（含 `fnj` 命名）皆可載入、T4 凍結工具當日新編譯產物亦通過，判定為掃描期間的環境暫態；正式 run 未再現。

下一步：T6 typed field（共用 `BridgePlan`／`AdapterEntry` 契約與 `(Frame)void` adapter 形狀），之後 T7 cache／unload／integrity 完整驗收。回滾以 `e8ae29f` 辨識：typed 路徑為 opt-in，revert 個別 commit 後需以成套工具／JAR／DLL 重驗，不能沿用本輪資格。
