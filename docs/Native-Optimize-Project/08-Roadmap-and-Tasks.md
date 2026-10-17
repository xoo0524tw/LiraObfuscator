# 分階段實作與完成條件

各階段先交付可測的垂直路徑，再擴充能力。以下是工作拆分，不是已完成紀錄；當前狀態以 [PROGRESS.md](PROGRESS.md) 為準。功能驗證、效能、保護 profile 與 promotion 分開記錄；不得以單一 verified 模糊表示全部通過。

相依階段通常需要指定能力的 `function-verified`：語意、ABI／格式安全、政策傳遞與必要拒絕規則通過。效能尚未達標或防護仍需強化的路徑可作明確隔離的實驗，不能成為 release／default。語意錯誤或政策降級則阻止相關相依路徑。

## P0：獨立分支、保全與新基線

- 依 [Git 規範](01-Git-and-Delivery.md) 檢查修改、保存 ignored artifacts，先建立 `codex/native-optimize-project`。
- 分組檢查並提交上一輪已確認的環境、修正、benchmark／證據與計劃。記錄未知／外部修改。
- 重新確認 JDK、Gradle、Zig 與工具 hash；建立乾淨 baseline commit／tag。
- 在固定防毒／電源條件下保存新基線。既有 general、immediate、runtime-supported 各用其正確 selection／verifier，保留舊 runtime 全功能失敗。
- 固定實際產品方法／敏感區域清單、效能預算、初始 protection test budget；記錄尚無產品環境的缺口。

完成條件為分支已存在且正確、可還原 baseline、必要構建／既有正確性通過、新 run 可追到 source/artifact hash。P0 以前不得開始產品重構。

回滾保留新分支、snapshot 與原始證據；不要刪除上一輪成果。建議 commit 分組為 env、baseline fixes、bench、docs。

## P1：語意檢查、政策與能力報告

- 新增 plain JVM 差異 corpus／failure minimization，先覆蓋 overflow、exception order、invoke／field、monitor、clinit、GC／classloader。
- 核對 legacy 的 monitor、Unsafe allocation、class 名稱 cache、JNI pending exceptions 與固定 buffer 限制；報告實際支援狀態。發現不等價就明確拒絕或獨立修復。
- 定義 policy schema、strict selection 與 per-method capability report；所有選取缺漏可機讀。
- 在 capability 中明列 synchronized target 禁止 internal／AOT body call，以及 caller-sensitive 的 caller／Lookup 身份要求；加入錯誤橋接負例。
- 固定各 protection profile 的工具能力、時間／人工預算、holdout 與硬性失敗條件，後續細化以版本化 ADR 處理。
- 在寫出／替換最終 jar 前完成轉換、資源、policy coverage 驗證；失敗不留下看似成功的 release artifact。
- 核對 Main 現有的提前刪除 output 行為，改為唯一 candidate 完成驗證後才原子替換；失敗保留既有有效 output，不覆寫來源、其他 run 或唯一的 last-good。
- 固定 initial ADR，並把必要檢查接入 Gradle check。

完成條件為宣告支援與未支援可區分、strict 缺漏必失敗、已知限制有可重現測試、legacy 不被當成唯一 oracle。

回滾單位為 capability gate、policy parser／CLI、語意修正各自獨立。新增測試通常保留；若 runtime revert，保留揭露缺陷的報告，不能刪測試掩蓋問題。

## P2：Frame 與 typed bridge

詳細設計、P1 開工條件、P2-T0～T10、雷點與 qualification 矩陣見 [P2 開發計畫](P2-DEVELOPMENT-PLAN.md)。本節保留階段概要；計畫已撰寫不等於 P2 已開始。

- 實作 `FrameArena` 深度堆疊、容量限制及 reference／敏感 slot 清理。
- 改 `VmRewriter` stub 的 acquire／typed result／finally release，重新生成正確 bytecode metadata。
- 逐批增加 typed invoke、typed field，維持 access、dispatch、clinit 與目標例外。
- caller-sensitive bridge 留在原 caller class，MethodHandle Lookup 身份另外檢查；以不同 loader 的同名類別及 private access 驗證。
- 把共享 pool／cache 改成適當的 per-context state，修復重入／併發發佈。
- 加入 arena-only、typed-only、combined 的消融 mode 與配置量檢查。

功能完成條件為 recursion／callback／throw／thread／classloader／caller-sensitive 測試與政策檢查通過。配置量與 invoke／field 成本另列 performance 結果；只有達到其預設啟用門檻才 promotion。未達標可標 function-verified 並供後續橋接開發使用，保持 experimental，不宣稱效能已通過。

建議至少五個獨立 commit：arena、stub cleanup、invoke、field、context/cache。回滾單項時核對 bridge ABI 與生成器相依關係。

## P3：IR 模型與前端

- 新增 protectir 模型、CFG／verifier states、SSA／phi、effects／fault metadata。
- 加入每 pass verifier、穩定 identity、最佳化前的 originSet／policyDomain／policyDeps binding、hash 與 deletion ledger。
- 建 IR 診斷 executor，primitive／branch／switch／例外子集先對 plain oracle。
- 實作 lowering 到 Java VM 的 adapter，並保留 legacy frontend switch。
- 對 unsupported／非法輸入產生精確診斷與最小重現。

完成條件為未最佳化 IR 與 plain 等價、handler／PC 對應完整、invalid IR 被拒絕、同輸入與 seed 可重現布局。不得以 IR executor 與新 backend 相同結果當成充分證明。

commit 分成 model/verifier、frontend、exception/phi、adapter；回滾時可停用新前端，strict 政策仍生效。

## P4：資料流、暫存器與融合

- 依序加入 pure constant propagation、DCE、copy propagation、liveness、register allocation。
- 每個 rewrite 傳遞來源／資料與必要控制政策、最低要求及後端交集；v1 拒絕跨 domain CSE／copy substitution／搬移。測 critical 常數、phi、pool 去重與 rematerialization。
- 實作 phi parallel copy，檢查 exception-edge live values。
- 對純 primitive block 加入融合，保存 dispatch 次數、register load/store、program bytes、handler bytes 的前後統計。
- 每項 pass 可個別禁用；擴充融合中的 fault map 後才加入 mayThrow 操作。
- 保存多 seed、Java 8／17、general／immediate 的成對比較與 final artifact 檢查。

功能完成條件為各交付 pass 的語意、provenance／policy verifier 及安全拒絕通過。效能啟用條件另要求目標工作負載符合改善門檻、code-size／cold-start 無未解釋退步。單一 immediate 標靶成功不代表全部負載成功；未達標的 pass 關閉，P4 的 performance 欄保留未通過。

P5 的必要 IR 依賴是 P3 的已驗證子集，不是 P4 在 legacy Java 後端取得 20% 改善。P5 可用未最佳化 IR；只有語意與政策已驗證的 P4 pass 才可逐項加入原生後端實驗。P4 完整效能驗收與 P5 架構開發可各自前進。

每個 pass／融合類別獨立 commit，可透過 pass flag 或 revert 定位退步。尚未證明收益的 pass 預設關閉。

## P5：原生 ISA 的 primitive 垂直切片

- 新增 ABI v1、serializer／program verifier、primitive native frame／arena。
- 實作 switch dispatch、typed native stub、branch／switch、primitive return 與 arithmetic exception。
- 支援安全的 internal primitive calls；檢查實際 target flags，synchronized 目標經 JVM 入口，未知 flags 不直接呼叫；記錄 context／lease／depth 上限。
- 新 backend 明確不進入 `fnj_exec` 解譯 Java VM runtime；用 call counter／trace 證明。
- 新增獨立 benchmark mode，與 plain、Java VM、legacy Native、legacy Native VM 比較。

功能完成條件為 subset 在兩 JDK 多 seed 通過、primitive 指令無 JNI/register Java array traffic、native allocation／UB／同步 call gate 診斷通過。效能另按比較門檻評估；未達標可繼續 P6 正確性實驗，但不啟用為預設。artifact 明確標記 subset／experimental，不以此宣告 Java 互動或完整防護支援。

ABI/parser、runtime、stubs、internal calls、bench 分開 commit；ABI 不相容回滾須成套恢復生成器與 runtime。

## P6：原生 VM 的 Java 互動與生命週期

- 實作 native REF handles／root ownership、JNI pending-exception 狀態機、typed bridges。
- 加入 call／field／array／UTF-16 string、例外跨 internal call unwinding。
- 補 classloader cache identity、context lease／cleanup、重入與多執行緒。
- 逐類增加 capability；monitor、constructor、indy、caller-sensitive 等仍需各自證明，無法完成就明確拒絕；synchronized internal call 的 v1 禁令保持有效。
- general 七項中新增後端適用案例全部通過 preflight，不能繼續靠 unsupported 的算術子集替代。

完成條件為支援表與實際轉換一致、原始 MethodHandle 全功能故障有正確新路徑、GC／local refs／卸載／exception order 驗收通過。長時測試無未解釋 native／Java retention。

依 roots、exceptions、calls、fields、arrays/strings、lifecycle 分組提交。關閉新功能時必須重新計算 capability，strict 不放行弱化 fallback。

## P7：多樣化、驗證與封裝

- 固定 crypto dependency／provider／ABI ADR，加入 known-answer／Java-native 交叉向量。
- 實作 per-method ISA／handler 語意變體及上限，分離 diversification seed 與 crypto key。
- 加入 AEAD／版本化 header、AAD binding、loader 驗證與 bounded plaintext cache。
- 明確替換現有 runtime checksum 覆蓋，加入 resource tamper 與 memory patch 測試。
- 若政策要求 issuer 簽章，加入 fixture／release key 區分及離線簽署流程。
- 按事前固定的 profile／工具能力／budget 執行 static、dynamic、跨 seed decoder／holdout；保護與效能各自驗收，不事後更換失敗標準。

功能完成條件為生成器／runtime／格式語意、安全拒絕、政策覆蓋與多 seed 測試通過。保護通過另外要求所有指定 profile 的硬性門檻：任何需拒絕的格式失敗被接受，或固定通用工具在預算內無新增 holdout-specific 人工分析還原完整 critical 流程，均 failed；多樣化證據與風險揭露不能改標 passed。

效能及必要 signing 身份另列結果。function-verified 可供 P8 隔離實驗，但 protection failed／not-evaluated、效能未達標或缺 release key 的要求組態，不得 promotion／發佈。

新 format、parser、loader、runtime verification、diversification 各自提交；format 回滾不得只 revert encoder 留新 decoder。

## P8：直接 Native 與混合區域

- 實作完整 primitive 方法 C codegen，使用共用 Java arithmetic helper。
- 加 region ABI、live-in/out、exit reason、fault/root map，policy 指定 critical 仍在 VM。
- 加 pure hot loop／internal call，測量區域邊界成本。
- 依前提逐項加入 array/string 批次化、intrinsic／receiver 特化。
- 保存 AOT-only、VM-only、hybrid 的相同敏感政策比較；不同政策的數字不得直接宣稱等價加速。

功能完成條件為 JVM 差異／caller-sensitive／同步 gate 測試通過、批次前提可檢查、provenance／critical 覆蓋完整，沒有未揭露的新增明文敏感區域。產品熱點 budget、防護 profile 與 final artifact 另作 promotion 門檻；未達標組態保持 opt-in 實驗。

以 primitive AOT、region lowering、hybrid、各 batch/intrinsic 分組提交；回滾區域策略時保留完整 policy report。

## P9：編譯器、dispatch 與建置成本

- 比較 O1/O2/O3，之後各自評估 LTO、PGO、threaded dispatch／layout。
- 生成器分片、object cache、有限並行編譯；完整 cache identity 與 invalidation 測試。
- cache identity 納入生成器、seed domain、實際 mapping、完整 translation unit／相關 header hash；測換 seed、生成器、schema 與 flags，確認 program／handler 配對及不相依 runtime 共用。
- 使用分離的 PGO 訓練／驗收集合，記錄 profile hash。
- 每一組重新確認 final DLL 的多樣化／驗證及所有 arithmetic 語意，附 build-time／size／startup 數字。

功能完成條件為 compiler／cache profile 可重現、invalidation 正確、語意與政策未退步，不以診斷組態或不相同 flags 混算。啟用門檻另要求實際收益及指定防護 profile 通過，未達標 profile 保持關閉。compiler profile 獨立 commit／rollback。

## P10：產品驗收、預設值與回滾演練

- 建完整 capability／platform／JDK／policy 矩陣，實際執行宣稱支援的平台。
- 在真實 Tenacity／指定產品流程驗證啟動、幀時間、授權、併發、例外與長時 GC。
- 使用 final release 組態重跑 correctness、performance、protection，至少兩 session／第二台目標機器。
- 演練回到 last-good artifact，核對恢復行為及保護政策。
- 以獨立 commit 改 defaults，保留顯式 legacy；整理 release notes、證據、限制及交接。

完成條件為全部必要門檻與產品預算通過、reviewable diff、可回滾產物及 source SHA 完整。未取得產品／其他平台，不宣告整個計劃完成；以明確範圍交付 experimental 或部分支援版本。

不自動合併／推送／發佈。依使用者當時授權處理；本文件要求先完成可供審查的成果。

## 相依關係與工作範圍

```text
P0 -> P1 -> P2
       P1 -> P3 -> P5 -> P6 -> P7
             P3 -> P4（個別已驗證 pass 可供 P5／P8 實驗）
       P3 + P6 + P7 的指定功能驗證 -> P8 -> P9
       最終組態的 correctness + performance + protection -> P10 promotion
P2 的 bridge／context 契約供 P6 重用。
所有階段持續更新 correctness、benchmark、coverage、PROGRESS。
```

P2 可在 IR 成熟前取得收益，但不可與 P3 同時無協調修改同一 stub／ABI。若不同模型負責不同部分，交接先固定 contracts／檔案範圍與 base SHA；共享檔案由同一整合者處理，不讓互不知情的模型同時修改。

## 任務紀錄格式

每個 phase 拆成 `P<N>-T<序號>`。例如 `P2-T1` arena、`P2-T2` stub cleanup、`P2-T3` invoke、`P2-T4` field、`P2-T5` context。每個 task 記錄 owner/model、依賴、base SHA、改動檔案、verification、evidence、implementation SHA、last-good SHA、rollback 及下一步。

階段不能只用「完成百分比」表達。以已驗證的能力與剩餘缺口為準；尚未完成語意檢查標 implemented-unverified，已驗證語意但尚無效能證據標 function-verified＋performance not-evaluated，不能標 promotion-ready。
