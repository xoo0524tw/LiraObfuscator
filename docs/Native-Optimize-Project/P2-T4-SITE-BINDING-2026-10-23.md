# P2-T4 site metadata、runtime ABI 與 adapter cache 基礎（2026-10-23）

`713daa2` 完成 P2-T4 的 site metadata／ABI／cache 基礎：每個動態 invoke／field 指令記錄一個穩定 `BridgePlan`，program pool 產生版本化 site table，runtime 以 caller `Context`、實際 `Pool`、`codeId` 與 ABI 為 key 驗證該 table，並持有 lazy immutable adapter entry。全部 site 仍只走既有 legacy opcode；typed invoke／field 留待 T5／T6，cache 淘汰、卸載與 integrity 留待 T7。這是 **T4 的限定功能驗證**，P2 仍 in progress，效能與防護未評估。

## 1. 來源與工具

| 項目 | 身分 |
| --- | --- |
| 分支 | `codex/native-optimize-project-p2` |
| implementation／verification source | `713daa27d84d3f7de401a238eb1461ce5cdaf85d`，獨立乾淨 detached checkout |
| 凍結工具 SHA-256 | `43e108929a043bc7c2acbccf7b9fe3fcb0f581f4e5d6d9e4d195d7a5bf4f72f5` |
| 工具副本 | `.evidence/native-optimize/p2-t4-tool-43e10892/facet-native.jar` |
| 乾淨 checkout | `.evidence/native-optimize/p2-t4-clean-source-20261023`，矩陣執行時 `status` 為空 |
| check 凍結入口 | `6e5c718`；內建矩陣也明確傳 `--tool-jar` |
| 工具鏈／範圍 | Temurin 17.0.20.1、Temurin 1.8.0_504、Zig 0.15.2、Gradle 8.14.5；單一 windows-x64、seed 20261012 |

工具 jar 的 provenance 為 `facet-tool-build/1`，`sourceHead` = `713daa2…`、`dirtyStatus` 空字串、51 個來源檔，compiler 17.0.20.1、ASM 9.8。正式 fresh／arena run 的 `report.json` 都記錄 `source.head` = `713daa2…`、`source.status` = `""`、`toolJarSha256` = `43e10892…`，執行輸入的 jar 與凍結副本同 hash。

乾淨 checkout 的 `:facet-native:check` 也在同一來源執行：`report.json` 記 `source.head` = `713daa2…`、`source.status` = `""`，`toolBuild` 同為 clean，內建矩陣 jar 是 check 時重建的 `5743479f…`。該 jar 的 provenance 與正式凍結工具 `43e10892…` 不同，只用於契約與內建矩陣，不替換正式工具身分。commit 前的 check（provenance 記 `cf9c951`、dirtyStatus 列出 T4 變更）只作開發期證據；其 51 個來源檔在 CRLF 正規化後與 `713daa2` 完全相同（0 mismatch，見 `.evidence/native-optimize/p2-t4-check-source-equivalence.txt`）。

## 2. 實作範圍

- **`BridgePlan`／穩定身分**：`Lifter` 對每個 `0xB2`～`0xB9` 指令記錄一個 site，`siteId` 就是原始 bytecode PC，因此 lift、block shuffle 與 stub emission 後仍可辨識。`patch()` 依 `siteId` 排序並驗證相鄰性、opcode 與 constant 對齊；`shuffleRanges` 將每個 program word 映回 `opVpc`，site 的 `dst`／`inputs` 以 packed register（`(reg << 1) | isPrimitive`）保存實際 program 順序。
- **pool site table**：`CodePoolGen` 產生 `abi()`／`features()`／`generator()`、`wCount`／`rCount`、`WCOUNTS`／`RCOUNTS` 與 `SITES`；site table 為固定 8-word row（`siteId, opVpc, vmOpcode, constIndex, dstReg, dstKind, inputOffset, inputCount`）加連續 packed inputs，以 `m.key + 3` 解密。legacy opcode 與既有常數解析完全不變。
- **runtime 驗證與 cache**：`RuntimeAbi` 固定 `MAJOR=1`、`FEATURE_SITES=1`，保留 `FEATURE_TYPED_INVOKE`／`FEATURE_TYPED_FIELD` 位元但 `SUPPORTED` 只有 sites；`FRAME_LAYOUT`／`SITE_LAYOUT`／`ARENA_CLEAR_POLICY` 各為 1，generator 為 `facet-vm/2`。`ProgramState` 在 `Context.program(pool, codeId)` 建立（synchronized 建立、執行路徑 lock-free），檢查 ABI／generator、Pool 與 Frame 的 class loader 一致、w/r 下限、table 標頭與 row 連續性、`siteId` 嚴格遞增、`code[opVpc] ^ opcodeKey` 等於 `vmOpcode`、常數與目的／輸入 register 界線；`checkFrame` 允許較寬的 leased frame。`AdapterEntry` 欄位全為 final，透過 `AtomicReferenceArray` 的 CAS 發布，尚未有 typed payload。
- **報告**：`ConversionReport` 新增 `vmRuntimeAbi`／`vmRuntimeFeatures`／`vmRuntimeGenerator`、`vmSiteLayout`、`vmFrameLayout`、`vmArenaClearPolicy`、`vmFrameMode`、`vmInvokeMode`／`vmFieldMode`（皆 `legacy-resolved-handles`）、逐 site `vmSites` 與 `vmRequestedSiteCount`／`vmTypedSiteCount`／`vmLegacySiteCount`／`vmRefusedSiteCount`／`vmInvokeSiteCount`／`vmFieldSiteCount`。
- **開發中發現並修正的缺陷**：T4 初版在 erased putfield bridge 分支把 operand 排成 (value, receiver)，與 bridge descriptor `(Object, field)V` 相反，導致 legacy dispatch 以 value 當 receiver（`bad kind 9`）。最終 commit 改回 receiver-first，且 `recordSite` 記錄的 inputs 與實際 program 順序一致。`BridgePlanCheck` 現在同時斷言 direct `PUTF_*`（plain register word）與 erased bridge（packed INVOKE_V operand）的 operand 佈局；`ProgramStateCheck` 覆蓋 table 驗證、ABI 拒絕與 cache CAS。
- **明確不在本輪**：typed invoke／field adapter（`vmTypedSiteCount` 全 0、`vmRefusedSiteCount` 全 0）、cache 淘汰／loader 卸載／integrity（T7）、跨工具鏈與 Native 資格矩陣（T8）、效能或防護評估（T9／P7）。

## 3. 實際驗收分母

乾淨來源 `:facet-native:check`（BUILD SUCCESSFUL，13m 58s，23 actionable tasks 全部執行）涵蓋 75 contracts、700 remapper、1361 stub、593 arena、66,594 項 Native C root／entry 合約、192 injection、23 report cases、9 output transaction cases，以及新增的 BridgePlan（7 sites：3 erased、4 direct）與 ProgramState 檢查。內建矩陣 25 fixture 全部 match，39 execution match、3 expected reject、0 incomplete selection；其分母另列，不代替完整 46×3。commit 前的同內容 check 另行保留（見 §5）。

完整 fresh 與 arena 矩陣各 46 fixture，頂層各 46 match；兩者都是 110 execution match、14 expected reject、14 skip、0 incomplete selection。

| frame | 後端 | execution match | expected reject | skip |
| --- | --- | --- | --- | --- |
| fresh | vm | 40 | 6 | 0 |
| fresh | native | 36 | 2 | 8 |
| fresh | vm-native | 34 | 6 | 6 |
| arena | vm | 40 | 6 | 0 |
| arena | native | 36 | 2 | 8 |
| arena | vm-native | 34 | 6 | 6 |

每個成功 vm-native 格（fresh／arena 各 34 格）逐項檢查 vm-stage capability report：ABI=1、features=1、generator=`facet-vm/2`、site／frame／arena layout=1、frameMode 與 run 相符、invoke／field mode 皆 `legacy-resolved-handles`、typed=refused=0、legacy=requested，且 site id 與 original PC 相同、嚴格遞增。兩個 run 各 396 個 site（297 invoke、99 field）全部走 legacy；檢查腳本輸出同為 `capability report check passed: 34 vm-native cells, 396 sites (297 invoke, 99 field)`。

## 4. JDK 8 重播

fresh run 的 JDK 8 原始重播 exit 1：184 列中 152 match、14 expected-reject-no-runtime-artifact、14 not-selected-no-runtime-artifact、4 oracle-mismatch。四項 mismatch 都是 `error-observation` 的 plain／vm／native／vm-native，來源是與 JDK 17 相比的兩行 ClassCastException 文字；原始非零結果保留，沒有改標為通過。

獨立版本化 oracle 在 JDK 8 實際執行四個 jar，normalized 輸出 SHA-256 都是 `fdb365ae5a69ebde0baea6e5853538f7616fc429b49feadf0174d2cdbb502a82`，exit 0，completion contract 在 JDK 17 plain 與 JDK 8 四模式均成立；與 JDK 17 的差異只有上述兩行版本文字。arena run 的重播與 oracle 結果相同：184 列中 152 match、14 expected reject、14 skip、4 error-observation mismatch，oracle exit 0 且四個 jar 的 normalized hash 同為 `fdb365ae…`。這與 T1～T3 的既有 target-JDK plain oracle 契約一致。

## 5. Arena 與乾淨來源 check

fresh 的第一次啟動在主要工作樹進行，該樹有未提交的 `.gitignore`／`AGENTS.md`／`opencode.json` 變更，`source.status` 非空；發現後停止並將部分產物封存為 `p2-t4-fresh-43e10892-dirty-interrupted`，不列入分母。正式 fresh 與 arena 都由乾淨 checkout 重跑。

arena 矩陣由同一乾淨 checkout 與同一凍結 jar 執行，`report.json` 同樣記 `source.head` = `713daa2…`、`source.status` = `""`、`toolJarSha256` = `43e10892…`、`vmFrameMode` = `arena`。頂層 46 match、110 execution match、14 expected reject、14 skip、0 incomplete；34 個成功 vm-native 格的 capability 檢查與 fresh 相同（396 sites：297 invoke、99 field，全 legacy）。

coverage 的 `nativeRuntime` 在 fresh 為 61、arena 為 49，差 12，對應 T3 已記錄的 Java-only frame 生命週期邊界；這個覆蓋差異必須帶入後續效能與防護比較，不能當成等價。

乾淨來源 `:facet-native:check`：第一次在未設 `FACET_CC` 下執行，16 個 native 轉換 `CONVERT-FAILED`、其餘 9 match，BUILD FAILED；原始 log 保留為 `p2-t4-clean-check-713daa2/attempt1.log`，這是環境設定缺漏，不是程式失敗。設定 `FACET_CC` 後以 `--rerun-tasks` 重跑，23 actionable tasks 全部執行，BUILD SUCCESSFUL 13m 58s；上述分母全部通過，內建矩陣 25 match、39 execution match、3 expected reject、0 incomplete，`report.json` 記 `source.head` = `713daa2…`、`source.status` = `""`。check 時重建的 jar 為 `5743479f…`，與正式凍結的 `43e10892…` 並存但角色不同。

commit 前工作樹的 check（head `cf9c951`、dirtyStatus 列出 T4 變更）亦為 BUILD SUCCESSFUL（14m 46s，17 executed／6 up-to-date）；其 51 個來源檔在 CRLF 正規化後與 `713daa2` 相同，只作為開發期佐證，正式資格以乾淨 check 與兩個完整矩陣為準。

T4 證據的 27 檔 hash index 是 `.evidence/native-optimize/p2-t4-43e10892-SHA256SUMS.txt`，在專案根目錄執行 `sha256sum -c` 全數 OK；乾淨 check 的 report、空的 `source.patch`（clean run 無 diff）、內建矩陣 jar 與兩次 log 另存 `.evidence/native-optimize/p2-t4-clean-check-713daa2/`，該目錄有自身 `SHA256SUMS.txt`。

## 6. 限制與下一步

本輪只建立 T4 的限定功能證據：typed adapter 尚未實作，所有 site 仍為 legacy route；adapter cache 只有發布路徑，沒有淘汰、卸載或 integrity 驗證；未重跑正式 paired benchmark、產品啟動、retention、多 seed、第二台主機或 P7 攻測；沒有新的 promotion／last-release-good 資格。fresh 維持預設，arena 差異必須帶入後續效能與防護比較。下一步是 P2-T5 typed invoke，共用本輪的 site table、`AdapterEntry` 與 `ProgramState` 契約。

回滾以 `713daa2` 辨識；它是單一 commit，含 site metadata、runtime ABI、cache 基礎與 erased putfield operand 修正。回滾後需以完整成套工具／JAR／DLL 重驗，不能沿用本輪資格。
