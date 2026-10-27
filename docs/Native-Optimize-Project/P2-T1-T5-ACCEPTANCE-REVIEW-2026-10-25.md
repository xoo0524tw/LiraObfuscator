# P2-T1～T5 驗收審查（2026-10-25）

結論：**T5 尚未達標，不能維持未附反例限制的 function-verified 判定。** T1～T4 的既有交付範圍有對應證據，本次聚焦合約重跑通過；T5 在已宣告支援的 virtual invoke 路徑有可重現回歸。完整矩陣成功仍保留，但其 corpus 沒有涵蓋這個合法輸入。

本次只驗收 T1～T5，不將 T6～T10 的 field、卸載、正式效能、多 seed qualification、產品或 promotion 當成本輪必須完成的工作。沒有修改產品程式、正式 fixture 或歷史收據。

## 1. 受審身分與方法

- 分支 `codex/native-optimize-project-p2`，審查開始 HEAD `33d4b2c`，工作樹乾淨。
- 凍結工具 SHA-256 `f82a375ec90e163d0cf6d5a2fcdcc1086755cba579ae552e34f1e9767ec08048`。
- 實際 provenance sourceHead 為 `e8ae29fa5b7ef3d8950421cfc448fa2658b14a1b`，dirtyStatus 空，52 個來源檔。該 commit 至 HEAD 只有兩份文件變更。
- 依 P2 計畫 §4～6、§9～12、§14 與 ADR-005／006 核對；結構查詢使用 codebase-memory Tier 2，generation `2026-10-25T02:04:41Z`。15 個依賴路徑檢查 coverage，build.gradle 的 partial 行 29、33、35、68 已直接讀取，其餘沒有 recorded issue。圖譜只作定位，關鍵行為另讀來源及實測。
- 重算原始四矩陣及 JDK 8 重播的分母，重算 hash index 的 **10,750 個檔案，0 缺失、0 hash mismatch**。這證明封存一致，不代替功能證明。

## 2. 阻擋驗收的缺陷

### R1／高優先：typed adapter 遺失 protected receiver 的驗證型別

位置：`facet-native/src/main/java/net/allenpixel/vmtool/TypedAdapterEmitter.java:118–122`；路由入口為 `Lifter.java:1400–1405`。

`TypedAdapterEmitter` 對 receiver 一律 `checkcast plan.targetOwner`。但跨套件 protected instance 呼叫要求 receiver 在 verifier 中仍為 caller subclass 或其子類；symbolic owner 可以合法地是 declaring superclass。原方法已通過 verifier，不代表把 receiver 重新轉成 symbolic owner 仍合法。

本次以 ASM 產生 Java 8 classfile 反例：`base.Base` 宣告 protected `value()I`，`sub.Sub extends Base` 的 `call(Sub)` 載入參數，再以 `invokevirtual base/Base.value()I` 呼叫。兩個類別都在 payload，所以 `needsMethodBridge` 不要求 erased bridge，T5 將該 site 選為 typed。

| 實測 | 結果 |
| --- | --- |
| plain，JDK 17，`-Xverify:all` | exit 0，輸出 `42` |
| plain，JDK 8，`-Xverify:all` | exit 0，輸出 `42` |
| 同一凍結工具，legacy VM 轉換 | exit 0 |
| legacy VM，JDK 17／8，`-Xverify:all` | 兩者 exit 0，輸出 `42` |
| 同一凍結工具，fresh＋typed-auto | 轉換 exit 1，candidate verification 失敗；重跑同樣失敗 |
| 同一凍結工具，arena＋typed-auto | 轉換 exit 1，同樣失敗 |

JVM 診斷為 `VerifyError: Bad access to protected data in invokevirtual`，adapter 的 stack receiver 是 `base/Base`，但須可指派給 `sub/Sub`。候選產物驗證有阻止錯誤 jar 發布；因此本次觀察是合法輸入在新路徑轉換失敗，沒有觀察到錯誤成品發布。這不是已宣告的 special／constructor／erased legacy 邊界。

證據在 `.evidence/native-optimize/p2-t1-t5-review-probe/`，包含 `Generate.java`、plain／legacy jar、selection、fresh／arena 轉換 log、candidate、JDK 8 log 與 `verdict.txt`。產生器使用凍結工具內附 ASM；fixture major 52，不依賴不合法輸入或缺失相依。

修復應沿用 declaring-aware receiver 決策，保存合法且可存取的 verifier receiver 型別，或在 typed-auto 以明確理由保留合格 legacy 路徑；不能全面轉成 caller／owner。typed-required 對未支援路徑須有明確拒絕。補正式 corpus 後，對修復的新凍結工具重跑此反例、既有 protected／hidden receiver 案例、雙 JDK 及受影響矩陣，再恢復 T5 資格。

### R2／中優先：T5 驗收文件分母與來源 SHA 不正確

`P2-T5-TYPED-INVOKE-2026-10-25.md` §4 的四組矩陣把 skip 寫成 0，下一段仍用 T4 的 46-fixture 逐模式數字。`PROGRESS.md` 原 T5 追加則寫 14 skip。實際四組都為：

| 後端 | execution match | expected reject | not selected | 合計 |
| --- | ---: | ---: | ---: | ---: |
| vm | 41 | 6 | 0 | 47 |
| native | 36 | 2 | 9 | 47 |
| vm-native | 34 | 6 | 7 | 47 |
| 合計 | 111 | 14 | 16 | 141 |

新增 `typed-interface-caller` 只選 VM，另外兩後端未選取；因此相較 T4 多 1 execution match、2 skip。四組總計 564 格，444 execution match、56 expected reject、64 not selected。沒有發現原始矩陣中的未解釋執行失敗；47 個 fixture 合約 match 不能寫成 141 格全部執行。

T5 文件 §1 的 implementation／verification source 寫成 64 位值 `e8ae29fa5b7e1e08f90e797d70f46c476920193dc7d5b35d073a4d39a95ed433`，與 Git、四份 report 及 jar provenance 不符；正確 40 位 commit 是 §1 所列的 `e8ae29fa5b7ef3d8950421cfc448fa2658b14a1b`。工具 jar SHA-256 正確。

本報告與 PROGRESS 的追加記錄更正判讀；原交付文件與歷史事件保留原樣。

## 3. T1～T5 逐項判定

| 任務 | 本次判定 | 依據與限制 |
| --- | --- | --- |
| T1 邊界 corpus | 既有交付範圍通過；須補 R1 回歸 | 5 個 arena fixtures 已納入後續四矩陣，既有 corpus 未縮小。P2 全部 unload／field corpus 屬後續任務，不冒稱已完整 |
| T2 arena | 限定範圍通過 | 593 合約重跑通過；檢查 transactional acquire、配置／active-stack 成長故障、LIFO、跨 thread 拒絕、spill、上限、高水位清除與弱參照。fresh／arena 封存矩陣均完整；不據此宣稱長命 thread pool 的 loader 卸載或效能已驗完 |
| T3 stub cleanup | 限定範圍通過 | 700 remapper、1361 stub 合約重跑通過；acquire 外、成功 acquire 後涵蓋填參數至結果取得、結果先存 local、正常／例外 release 不在自身 catch 範圍。舊 stack 失敗由後續 Native frame 修正證據取代，不沿用早期失敗身分 |
| T4 metadata／ABI／cache 基礎 | 限定範圍通過 | BridgePlan、ProgramState 與 192 injection 檢查重跑通過；Pool identity／codeId、caller Context、ABI／feature 驗證與 immutable entry CAS 已有基礎。cache 卸載、併發完整 qualification 與 integrity 不在此判定內 |
| T5 typed invoke | **未達標** | 核心合約與現有四矩陣通過，但 R1 證實已宣告支援的 virtual 路徑回歸。typed-required 也僅有有限拒絕測試，不能擴張為全模式資格 |

## 4. 已執行驗證與可追溯證據

本次在 HEAD 重跑下列任務，56 秒、BUILD SUCCESSFUL、12 actionable tasks（9 executed／3 up-to-date）；來源編譯 task 顯示 up-to-date，因此這不是 clean rebuild 宣稱。受測產品來源與 `e8ae29f` 相同。

```powershell
. ./scripts/environment.ps1
Invoke-FacetGradle :facet-native:verifyFrameArena :facet-native:verifyCodeRemapper :facet-native:verifyStubEmitter :facet-native:verifyBridgePlan :facet-native:verifyProgramState :facet-native:verifyTypedAdapter :facet-native:verifyRuntimeInjection --no-daemon --console=plain
```

log：`.evidence/native-optimize/p2-t1-t5-review-20261025-tests.log`。合約涵蓋 593 arena、700 remapper、1361 stub、BridgePlan 7 sites 與 typed 路由／required 拒絕、ProgramState adapter 契約／CAS／invokeExact、TypedAdapter 7 adapters、192 injection。

獨立分母與 hash 稽核程式／結果：`.evidence/native-optimize/p2-t1-t5-review-20261025-audit.py`／`.json`。另讀四份 JDK 8 原始重播，各 188 列為 154 match、14 expected rejection、16 not selected、4 oracle mismatch；四份獨立 oracle 均記 `jdk8-cross-mode-equivalent`。本次核對封存記錄與 hash，沒有重新執行完整四矩陣或全部 JDK 8 重播。

**已觀察**：R1 在相同凍結工具可重現；既有聚焦合約通過；封存 hash 全符；R2 文件錯誤。**推論**：receiver 型別退化是 R1 根因，來源與 verifier 訊息相符。**未知／未評估**：修復是否足以涵蓋全部 protected／hidden receiver 變體、其他未覆蓋輸入、T6 之後能力、效能與防護收益。
