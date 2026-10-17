# Native／VM 重構目前進度

最後更新：2026-10-17。本檔只記目前狀態、仍需交付的內容與對應證據；歷史缺陷整理在 [P0／P1 摘要](P0-P1-REVIEW-ARCHIVE.md)，不再列出過期 review 或中途暫停任務。

## 當前狀態

**P0 基線交付保留；P1 partial；P2 planned。** A1～A4 的限定範圍修復與獨立複核已通過，目前沒有把這四項原始反例再列為待修缺陷。P1 整體仍缺乾淨來源身分與完整 qualification，不能以限定測試宣告整階段完成。

- 分支：`codex/native-optimize-project`。
- A1～A4 修復與正式測試已提交於 `07f6b21`。該 commit 另混入 79 個建置產物、agent 中介檔與 11 份 review／closeout 文件刪除，且 body 空白，不符合 [Git 規範](01-Git-and-Delivery.md) 的分組提交要求；已用 `a6f0cac`、`df597d1` 前進修正，未改寫已推送歷史。
- 受審工具 SHA-256 `2c59c9acf12ccf18d4ea0ff5dc013d16b5050463bcf754c9c1a90e94aa2cde21` 建於 dirty tree：其 report.json 記 `source.head` 為 `16c76a2`，`source.status` 列出 10 個修改檔，且只涵蓋 3 個 fixture × 3 模式。這個身分不能當作乾淨來源工具，`p1BaseSource`／`p1BaseToolSha256` 未建立。
- P2：[詳細開發計畫](P2-DEVELOPMENT-PLAN.md) 已備妥，實作尚未開始；先完成其 P1 開工條件，再建立獨立 P2 分支。
- last-release-good／promotion 候選：未建立。功能、效能、防護與 promotion 分開判定。

## 最新已驗證範圍

| 證據 | 已完成內容 | 判讀限制 |
| --- | --- | --- |
| 10/17 獨立複核 | 75 contracts、10 harness tests、8 VM fixtures；同批 VM JAR 在 Java 8 重播相符 | 不是完整三模式獨立重跑 |
| 新增三個案例 | hidden-receiver／optional-caller／wide-receiver 的 VM／Native／vm-native frozen 產物，在 Java 8／17 重播均相符 | 限定三個案例，不能擴張到全部 Native 能力 |
| 開發者完整 VM corpus | 兩個 JDK 各 41 fixtures：35 executions match、6 expected reject | 本次獨立複核核對封存，沒有重新執行整批 |
| 開發者正常 check | 75 contracts、10 harness tests；25 fixtures × VM／Native 為 39 executions、3 rejects、8 skips | 不等於完整 41-fixture 三模式矩陣 |
| 證據身分 | 開發封存 10,645 個檔案重新核對零不符；受審來源一致 | hash 完整性、來源可重建與功能成功是不同證據 |

## P1 仍需完成

1. 在乾淨來源重建工具，固定實際 `p1BaseSource`／`p1BaseToolSha256`／provenance 與 rollback 配套。修復與 fixture 已提交，但 `07f6b21` 未按分組提交，該偏差以前進 commit 修正並記錄於此，不改寫已推送歷史。
2. 以該工具補完整 corpus 的三模式、雙 JDK 驗收，依各 backend 的精確 selection／capability／預期拒絕核對，分列 execution／reject／skip／infra failure。
3. 補目前工具下受影響的產品選取、ProtectedLaunch 與必要 loader／生命週期／retention 證據。若沿用不受影響的歷史證據，須列明來源差異及沿用理由，不能直接換標籤。
4. 更新當次機讀 index／receipt、精確產物封存與 last-function-good，再判定 P1 結案。效能改善及 P7 實際防護評估各自驗收，不新增為 P1 的純效能結案條件。

## 能力邊界

VM 明確 monitor 與兩後端無法承載的 signature-polymorphic 呼叫仍拒絕；無法保留 caller 身分的操作按 capability 拒絕。synchronized target 經 JVM entry，禁止直接 body call 繞過鎖。

VM 以原 caller Lookup、ClassValue Context 與實際 Pool 隔離解析。Native 的原 opcode helpers 保留 JVM access／初始化／錯誤順序；Native target 與 loader 的同 defining loader、非空 CodeSource URL 限制由註冊檢查執行。partial vm-native 不是原生 ISA VM，也不代表整個 runtime 已隱藏。

profile-contract 與實際保護強度分開；critical 的 backend 要求不因效能或 fallback 降級。新 runtime／生成器／配置變更後重新驗證相關路徑，不沿用不同產物的資格。

## 階段表

| 階段 | 狀態 | 下一步 |
| --- | --- | --- |
| P0 分支與基線 | completed | 保留既有基線、matching inputs 及可還原證據 |
| P1 語意／policy | partial | 完成本檔列出的四項剩餘交付 |
| P2 Frame／bridge | planned | 按詳細計畫的入口條件及 T0～T10 實作 |
| P3 IR | planned | P2 之後的模型／前端／驗證與 adapter |
| P4 IR 最佳化 | planned | passes／配置與消融，功能與效能分開 |
| P5 原生 ISA | planned | 已驗證 IR 子集、ABI 與 primitive 垂直切片 |
| P6 Java 互動 | planned | references／JNI／exceptions／loader／cleanup |
| P7 多樣化／封裝 | planned | crypto／integrity／實際防護評估 |
| P8 AOT／regions | planned | C codegen／mixed ABI／batch |
| P9 compiler | planned | LTO／PGO／cache identity |
| P10 產品／promotion | planned | 完整產品／平台／第二台機器／defaults／rollback |

## 證據與文件入口

開發證據一律放在專案內 gitignored 的 `.evidence/native-optimize/`。`D:/OpenArchive/` 只放參考資料，不是 work folder，目前不含任何 Lira 開發證據。

- 14 個封存目錄位於 `.evidence/native-optimize/openarchive-return-20261017/`，包含 `fix-a1-a4-20261017`、`audit-a1-a4-20261017`、`docs-p2-planning-20261017`、`fix-r10-r11-20261016`、`closeout-*`、`audit-p1-*`、`recheck-feacc03-20261014`。
- 最新開發封存：`.evidence/native-optimize/openarchive-return-20261017/fix-a1-a4-20261017/`。暫放在 `docs/a4-fix-20261017/` 的 78 MB 產物已移入其下 `docs-a4-fix-20261017/`。
- 最新獨立複核封存：`.evidence/native-optimize/openarchive-return-20261017/audit-a1-a4-20261017/`。暫放在 `docs/a4-final-20261017/` 的 11 MB 產物已移入其下 `docs-a4-final-20261017/`，含記錄 `2c59c9ac` 工具身分的 schema-3 `report.json`。
- 文件整理前快照：`.evidence/native-optimize/openarchive-return-20261017/docs-p2-planning-20261017/`；原始 review／暫停／收尾報告已從目前文件樹刪除，需要追溯時查該快照及 Git。
- `AUDIT-P1-A1-A4-2026-10-17.md` 與 `FIX-A1-A4-RESULTS-2026-10-17.md` 僅存於封存，不在目前文件樹。
- 日期化 JSON index／receipt 內記錄的 `D:/OpenArchive/LiraObfuscator/native-optimize/<dir>` 是搬回專案之前的位置，對應現在的 `.evidence/native-optimize/openarchive-return-20261017/<dir>`。那些 receipt 是固定身分的歷史記錄，含檔案 hash 與 binding，不改寫路徑字面。
- [歸檔摘要](P0-P1-REVIEW-ARCHIVE.md)、[P2 開發計畫](P2-DEVELOPMENT-PLAN.md)、[Git 與 rollback 規範](01-Git-and-Delivery.md)、[產品／基線 ADR](adr/ADR-012-product-and-corrected-baseline.md)。

保留的日期化 JSON index／receipt、inventory 與 ADR 是固定身分的歷史證據或設計決策，不作目前進度宣告。過期 review 的刪除不表示新的功能／效能驗收通過。本次除了文件更正，也把 `docs/` 底下 89 MB 未追蹤二進位產物移入對應封存，讓 `docs/` 只留追蹤中的文件。沒有修改 runtime、fixture、harness 或既有 Git tags。
