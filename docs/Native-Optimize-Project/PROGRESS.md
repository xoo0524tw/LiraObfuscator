# Native／VM 重構進度

最後更新：2026-10-14。

## 當前狀態

計劃文件已建立，並依 Astra 的審查修訂；產品重構尚未開始。本次只新增／修訂本目錄文件，沒有建立實作分支、提交上一輪工作或更改產品預設值。

初版文件檢查已通過：12 份 Markdown 的 code fence／尾端空白、34 個本機檔案連結、P0～P10 階段完整性與 `git diff --check`。修訂後重新檢查，結果見審查紀錄。本次沒有執行產品建置或新的 benchmark；前置成果的驗證結果見原報告。

- 文件建立時分支：`main`。
- 文件建立時 HEAD：`d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`。
- 實作分支：未建立；P0 預設 `codex/native-optimize-project`。
- 新計劃 baseline commit／tag：未建立。
- 本計劃 implementation／verified／last-good SHA：未建立。
- 前置成果：[2026-10-13 benchmark 報告](../../benchmark/results/2026-10-13/report.md)；目前有未提交的環境、測試、結果及修正，接手時必須重新清點。

## 階段表

下表是實作排程；執行時功能、效能、防護及 promotion 各自記錄。P5 依賴 P3 的已驗證子集，可使用未最佳化 IR，不要求 P4 先在 legacy Java 後端達到效能門檻。

| 階段 | 狀態 | 證據／剩餘工作 |
| --- | --- | --- |
| 計劃與交接文件 | completed | 本目錄；這只表示文件交付，不表示實作驗收 |
| P0 分支與新基線 | planned | 清點／snapshot、獨立分支、前置成果 commit、重新測量 |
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

1. 讀取 [Git 與交付規範](01-Git-and-Delivery.md)，保留 tracked、untracked 及 ignored frozen artifacts。
2. 在產品實作前建立獨立分支，完成 P0 baseline。
3. 讀取 [任務分解](08-Roadmap-and-Tasks.md) 與 [交接格式](09-Handoff.md)，固定 P1 範圍。

## 已知限制

舊 Native VM 的 invoke／strings／authorization 會在 MethodHandle 路徑失敗；算術子集很慢。monitor、classloader、constructor、pending exceptions 等不能依既有少量測試宣稱完整等價。一般 loop 融合效果不穩定；早期／晚期防毒設定不宜混算。

真實產品方法、完整產品環境、其他平台及正式 signing 身份尚未納入本計劃的新驗收；需要時保存缺口，不標為通過。

## 事件紀錄

| 日期 | 事件 | source／evidence／rollback |
| --- | --- | --- |
| 2026-10-13 | 建立完整重構計劃、Git 規範與交接文件 | 產品未變更；新基線與 rollback SHA 待 P0 建立 |
| 2026-10-13 | 採納 Astra 五項契約補強與排程修正 | [審查紀錄](REVIEW-2026-10-13.md)；僅修改文件，實作／驗收狀態未提前通過 |
| 2026-10-14 | 修訂文件複查完成 | 13 份 Markdown、64 個本機連結、P0～P10、R1～R6 及必要契約對應檢查通過；產品未變更 |

後續每個 task 完成、驗證失敗、revert 或模型交接都在此追加紀錄，並連到具體 commit 與原始證據。不要覆蓋先前失敗事件。
