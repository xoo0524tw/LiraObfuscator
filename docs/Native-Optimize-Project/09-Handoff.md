# 接手指南、決策與紀錄範本

目前入口為 [2026-10-14 收尾結果](CLOSEOUT-RESULTS-2026-10-14.md)。P0 completed、P1 partial；先補 T2／T4 及人工／外部資料驗收，不提前進 P2。精確 artifacts 在本地 evidence 與 OpenArchive，舊 baseline tag 不覆寫。

## 1. 接手模型的第一輪工作

閱讀 README、PROGRESS 及 Git 規範，再讀負責階段的技術文件與相依階段。確認 repo、HEAD、分支、dirty/untracked 檔案、已提交／未提交證據及 applicable instructions。

如果尚未完成 P0，第一項動作是保全目前成果並建立獨立分支。不能因上一個模型已寫出本計劃，就推論分支或基線 commit 已完成。

以原始紀錄核對宣稱完成的項目：commit 是否存在、source／artifact hash 是否對應、命令是否實際成功、full capability／policy 是否驗收。對話中的「應該可以」「預期更快」不算通過。

閱讀 [2026-10-13 審查紀錄](REVIEW-2026-10-13.md)。尤其核對 synchronized 目標是否經 JVM 入口、caller-sensitive 是否保留原 caller／Lookup、IR 衍生政策是否完整，以及 cache 是否包含生成內容與多樣化身份。`function-verified` 可以供相依開發，不能當成 promotion-ready；P5 不必等待 P4 在 legacy Java 後端取得 20% 收益。

接手時輸出簡短工作範圍，再執行下一個可驗證 task。不要一輪全面重寫全部後端。若既有實作與計劃有差異，保存證據，修改 ADR／任務再動工。

## 2. 已固定的初始方向

| 決策 | 初始方案 | 變更要求 |
| --- | --- | --- |
| 分支 | `codex/native-optimize-project`，實作前建立 | 延續／後綴先確認 existing branch，不覆蓋 |
| IR | 同一 facet-native 模組的新 protectir 套件 | 有模組邊界需求才拆新 Gradle module |
| Native VM | 直接 register ISA；switch 第一版 | 不用原生化 Java VM runtime 代替 |
| AOT | 先生成 C，之後才評估 LLVM IR | 不同時維護兩個初版後端 |
| 注入 runtime | Java 8，`--release 8` | 改最低版本需另訂產品相容性 ADR |
| 首要平台 | Windows x64，Java 8／17 | 其他 target 實際驗收後才宣稱支援 |
| bridge | typed Java bridge／invokeExact；caller-sensitive 身份獨立檢查 | 泛用 Object[] 僅可作明確相容路徑，錯 caller／Lookup 明確拒絕 |
| internal／AOT call | v1 禁止 ACC_SYNCHRONIZED body call，經 JVM 入口 | 擴充鎖語意須新 ADR 與完整同步驗收 |
| IR policy | 最佳化前綁定 originSet／policyDeps，v1 禁跨 domain 合併 | 來源／義務不完整就拒絕，敏感常數不降級 |
| object cache | 生成器／seed domain／mapping／完整 code＋header hash | 未證明 seed-independent 不跨 seed 共用 object |
| policy | precise identity、region、strict、機讀 coverage | 不依效能結果自動降低敏感政策 |
| parser／ABI | 版本化、限制長度、未知 major 拒絕 | 生成器／runtime 成套變更 |
| 發佈 | 新功能 opt-in，最後單獨改 defaults | 不提早刪 legacy，不自動合併 |

## 3. 尚需固定的 ADR

這些決策有預設方向，接手者在所列階段前透過本機能力檢查與小型驗證固定細節；不以「待決」作永久停工理由。涉及真實產品資料、正式私鑰或使用者未授權的外部契約才請求必要資訊。

| ADR | 時點 | 必須記錄 |
| --- | --- | --- |
| ADR-001 基線／預算 | P0 | baseline SHA、產品方法／區域、ns／產品預算、工具能力／人工及時間預算、holdout 與 fail criteria |
| ADR-002 policy schema | P1 | JSON parser 版本、規則 precedence、input hash binding、default levels、拒絕規則 |
| ADR-003 呼叫／monitor／constructor 支援 | P1／擴充前 | synchronized gate、caller-sensitive／Lookup 身份、拒絕／bridge 方案、驗收集合 |
| ADR-004 IR／fault schema | P3 | 型別、exception site、effects、phi、originSet／policyDeps、跨 domain 限制與版本策略 |
| ADR-005 arena 預算 | P2／P5 | thread/depth/bytes limits、清除／退還策略、原生 root ownership |
| ADR-006 native ABI／loader | P5 | binary fields、signature entry、context token、loader cache／清理 |
| ADR-007 crypto／signing | P7 | pinned dependency/provider、vectors、key／nonce namespace、簽署格式、trust root |
| ADR-008 integrity／cache | P7 | runtime check 覆蓋／時間窗、plaintext budget、失敗方式、預期效能成本 |
| ADR-009 region／intrinsic | P8 | critical 限制、live value ABI、batch 前提／miss 路徑、支援 JDK |
| ADR-010 compiler profile | P9 | flags、PGO training、生成碼／header／generator／seed/schema cache identity、invalidation、final-binary 防護結果 |
| ADR-011 promotion | P10 | final capability、產品／平台證據、defaults、rollback artifact |

可在本目錄建立 `adr/ADR-xxx-<名稱>.md`，ADR 只追加 superseding decision，不無聲重寫已交付的理由。新增檔案後加入 README／PROGRESS 的索引。

## 4. ADR 範本

```markdown
# ADR-xxx：決策名稱
日期／phase／status：
來源 commit 與現況證據：
要解決的問題：
候選方案及實測／限制：
選擇與理由：
Java 語意影響：
效能目標與預算：
保護政策／殘餘可見形式：
ABI／相容性／依賴：
必要驗證及其原始資料：
回滾點與方式：
取代／被取代的 ADR：
```

## 5. 單項任務交接範本

```markdown
## Pn-Tm：任務名稱
實作狀態：planned / in-progress / implemented / blocked / reverted
功能驗證：not-evaluated / failed / function-verified
效能驗證：not-evaluated / failed / inconclusive / passed
防護驗證：profile ID/hash，not-evaluated / failed / inconclusive / passed
Promotion：experimental / blocked / promotion-ready；綁定 backend/policy/target
負責模型／日期：
開始分支與 base SHA：
工作區既有修改與處理：
目的與政策要求：
改動檔案／介面：
implementation SHA：
verification／evidence SHA：
實際命令、exit code、結果及原始資料位置：
正確性／能力／防護：
provenance／同步 gate／caller-sensitive／cache 配對的測試證據：
效能收益、退步與不確定性：
artifact／policy／compiler hashes：
已知限制與失敗重現：
last-good SHA／artifact：
last-function-good 與 last-release-good 的用途區別：
rollback 操作與相依 commit：
下一個可執行步驟：
```

hash／SHA 尚無時寫「未建立」，不要填示例 SHA 冒充。新模型離開時必須留下可執行的下一步與 pending 命令／背景程序資訊；不能只寫「繼續最佳化」。

## 6. 最終驗收報告範本

至少包含選取／敏感政策、支援表、改變的執行架構、plain 與 legacy／新後端成對結果、絕對時間及不確定性、配置／retention、cold start／tail、final artifact 防護、產品結果、平台缺口、source／artifact manifest、last-good 與回滾演練。

公開或提交證據前檢查 key／private key／客戶機密是否進 log。release signing 資料與一般效能 metadata 分開，證據保留可核對的公開身份及簽章結果即可。

## 7. 給下一個模型的起始任務

2026-10-14 P0/P1 已部分實作，最新接手範本改用 [收尾清單第 7 節](P0-P1-CLOSEOUT-2026-10-14.md)。產品位置與 ProtectedLaunch 已提供，先做 C1～C3，保留未提交審核文件與精確產物；下段僅保留初始開工範本作歷史參考。

「在此專案讀取 `docs/Native-Optimize-Project` 全部計劃與 `PROGRESS.md`。先核對工作區及 Git，依 01 文件保全上一輪未提交的環境／benchmark／修正，於實作前建立獨立 `codex/native-optimize-project` 分支。完成 P0 的可重現 baseline 後，執行 P1 語意檢查、policy schema 及 capability report。分段 commit，保存 last-good、原始證據及 rollback；不要開始完整後端重寫，也不要改新後端預設值。」

這段是交接範本，不表示本次已啟動其他模型或已授權自動發佈。
