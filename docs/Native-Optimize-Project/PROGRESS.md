# Native／VM 重構進度

最後更新：2026-10-14。

## 當前狀態

P0 的可交付項目已完成，P1 尚未開始。實作分支已建立，上一輪未提交的環境設定、修正、benchmark 與計劃文件已分組提交，前置狀態已封存，基線 tag 與 ADR-001 已交付。本計劃的新產品程式碼尚未動手；已提交的兩項產品修正是上一輪的成果，在 P0 完成提交。

P0 的完成條件尚未全部滿足。基線重新測量經使用者裁定本輪不執行，因此現有 2026-10-13 的數字只能作預算分母，不能當成乾淨基線；該批資料的一般矩陣完成於使用者通知 Kaspersky 排除之前，Native VM 子集完成於之後，原報告禁止跨這兩個時段推算純演算法改善率。這項記為 P0 未完成缺口，不以既有數字填補。

本機沒有任何原生靜態分析工具，PATH、Python 與 Zig 子命令逐項檢查後確認。07 第 7 節的靜態產物、final DLL 檢查與通用解碼工具三項因此只能標為 not-evaluated。安裝工具需使用者明確授權並固定版本與 SHA-256。

- 文件建立時分支：`main`。
- 文件建立時 HEAD：`d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。
- 實作分支：`codex/native-optimize-project`，分支點 `d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。
- 新計劃 baseline commit／tag：`712fc5a8ff3ac9bec38fe6e23dad65cda07b9404`／`native-opt/baseline-2026-10-14`。
- 本計劃 implementation SHA：未建立，尚無本計劃新產品程式碼。
- 本計劃 functionVerification SHA：未建立。
- 本計劃 last-function-good SHA：`712fc5a8ff3ac9bec38fe6e23dad65cda07b9404`，僅供開發相依，其 `verifyRuntimeSelection` 是選取與 seed 回歸檢查，不是 JVM 語意測試。
- 本計劃 last-release-good SHA／artifact：未建立，尚無任何 promotion 候選。
- 前置成果：已提交並封存，snapshot 位於 `.evidence/native-optimize/20261014-001847-d0667cd9/`（git-ignored）；測量證據見 [2026-10-13 benchmark 報告](../../benchmark/results/2026-10-13/report.md)。

## 階段表

下表是實作排程；執行時功能、效能、防護及 promotion 各自記錄。P5 依賴 P3 的已驗證子集，可使用未最佳化 IR，不要求 P4 先在 legacy Java 後端達到效能門檻。

狀態欄使用 completed／partial／in-progress／planned／blocked。partial 表示階段內有項目已交付並留下證據，但 [08-Roadmap-and-Tasks](08-Roadmap-and-Tasks.md) 的完成條件尚未全部滿足，剩餘項目寫在第三欄；不得讀成可跳過。

| 階段 | 狀態 | 證據／剩餘工作 |
| --- | --- | --- |
| 計劃與交接文件 | completed | 本目錄；這只表示文件交付，不表示實作驗收 |
| P0 分支與新基線 | partial | 分支、清點、snapshot、分組提交、工具鏈核對與 baseline tag 已完成；基線重新測量 deferred，產品方法清單 blocked |
| P1 語意／policy | planned | plain corpus、legacy 限制、strict capability report |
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
2. 讀取 [任務分解](08-Roadmap-and-Tasks.md) 與 [交接格式](09-Handoff.md) 的 P1 段落，以 ADR-001 的代理清單與預算為輸入，執行 P1-T1。
3. 需要原生靜態分析時先取得使用者授權並固定工具版本與 SHA-256；未到位前相關防護項目一律標 not-evaluated，不得推定通過。
4. 重新測量基線時須在同一防毒與電源條件下成對執行，並保留 2026-10-13 的原始結果，不以新輪取代不利數字。

## 已知限制

舊 Native VM 的 invoke／strings／authorization 會在 MethodHandle 路徑失敗；算術子集很慢。monitor、classloader、constructor、pending exceptions 等不能依既有少量測試宣稱完整等價。一般 loop 融合效果不穩定；早期／晚期防毒設定不宜混算。

真實產品方法、完整產品環境、其他平台及正式 signing 身份尚未納入本計劃的新驗收；需要時保存缺口，不標為通過。

基線重新測量經使用者裁定本輪不執行，2026-10-13 的數字因此只能作 ADR-001 的預算分母，不能當成乾淨基線，也不能跨防毒設定變更時段比較。本機沒有反組譯或反編譯工具，原生側的靜態產物檢查、final DLL 檢查與通用解碼工具測試全部只能標 not-evaluated；工具能力契約在 P1-T5 可以寫出欄位，但不能宣稱已評估。ADR-001 的 15 ns 直接 Native 微方法預算與 25 ns 原生 VM 微方法預算都是設計目標，沒有實測基礎，取得第一個實測值後需以新 ADR 重新推導。exceptions 與 tiny 的 VM 成本有 3.5 倍差距且尚無解釋，P1-T2 與 P2 必須先解釋它。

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

後續每個 task 完成、驗證失敗、revert 或模型交接都在此追加紀錄，並連到具體 commit 與原始證據。不要覆蓋先前失敗事件。
