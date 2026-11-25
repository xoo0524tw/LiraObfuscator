# Native／VM 效能與防護重構計劃

2026-10-17 文件入口已整理為 [P0／P1 缺陷審核歸檔摘要](P0-P1-REVIEW-ARCHIVE.md) 與 [P2 詳細開發計畫](P2-DEVELOPMENT-PLAN.md)。**P0 基線交付保留；P1 partial；P2 planned。** A1～A4 的限定修復已通過複核，範圍見 [目前進度](PROGRESS.md)，目前仍為 `16c76a2` 加未提交修復；乾淨來源與完整三模式／受影響產品及生命週期驗收尚待收尾。P2 計畫已備妥，實作須先符合其開工條件，不代表已啟動。過期審核／收尾報告已從目前文件樹刪除；歷史 tags 與外部封存保留其原身分；沒有 release／promotion 候選。當前狀態見 [PROGRESS](PROGRESS.md)。

建立日期：2026-10-13。現行待辦統一以 PROGRESS 為準；歷史原件只在 Git／外部快照追溯，不以舊 completion 宣告取代目前資格驗收。

歷次缺陷與修復教訓統一閱讀 [歸檔摘要](P0-P1-REVIEW-ARCHIVE.md)，不再以過期 review 或 C1～C12 中途清單作現行待辦。新的真實產品／基線決策見 [ADR-012](adr/ADR-012-product-and-corrected-baseline.md)，不以歷史 2026-09 的 Phase 命名代替本計劃 P0～P10 狀態。

本目錄位於 LiraObfuscator 專案的 `docs/Native-Optimize-Project`。專案中的工具名稱為 Facet；本文的 Native 與 VM 指 `facet-native` 現有後處理器及自訂 VM，不表示已整合商用 VMProtect／Themida。

## 目標

大幅降低受保護程式的穩態耗時、配置量、JNI 往返與啟動成本，同時保留指定敏感區域的保護要求，提高通用解虛擬化與批次還原的成本。允許重構中間表示、後端、執行期及封裝格式；Java 語意、保護覆蓋與證據可信度是發佈門檻。

主要架構採用共用型別化 IR，支援 Java VM、原生自訂 VM、直接 Native 三種後端。依方法及區域設定敏感程度與效能預算。原生自訂 VM 直接執行客製 ISA，取代把 Java VM runtime 再交給 C JVM 解譯器的雙層路徑。直接 Native 僅用於政策允許且已驗證的區域。

使用者接受大幅程式碼調整，不代表允許以漏轉換、靜默回到 Java、錯誤結果、關閉驗證或移除敏感區域虛擬化換取較快數字。效能及防護必須分別提出證據；不承諾本機執行的程式無法被觀察或還原。

## 開工前的強制要求

1. 實作任何產品、測試框架或建置流程變更前，先閱讀本目錄全部文件與當時適用的 `AGENTS.md`。
2. 必須先建立獨立分支，預設名稱為 `codex/native-optimize-project`；禁止在 `main` 上實作。若該分支已存在，先確認是否為本計劃的延續，再決定沿用或使用有意義的後綴。
3. 工作區若含尚未提交的前置工作（benchmark、環境設定、修正），先清點、保留並建立可重現基線，不能把當時的 HEAD 當成已包含這些工作的基線。
4. 每項變更以可驗證、可回滾的 commit 交付。每個里程碑保存 last-good SHA、正確性結果、效能證據及保護驗收結果。詳細流程見 [Git 與交付規範](01-Git-and-Delivery.md)。
5. 新後端先以明確選項啟用。通過各項門檻後，才由獨立 commit 調整預設值；禁止直接刪除既有後端。

上述第 2 與第 3 項已於 2026-10-14 的 P0 執行：分支 `codex/native-optimize-project` 已建立，上一輪的環境設定、修正、benchmark 與計劃文件已分組提交，前置狀態已封存到 git-ignored 的 `.evidence/`。第 5 項尚未適用，新後端還沒有實作。目前資格與證據入口見 [PROGRESS.md](PROGRESS.md)，歷史基線決策見 [ADR-001](adr/ADR-001-baseline-and-budgets.md)。

## 文件導覽

目前狀態與待辦見 [PROGRESS](PROGRESS.md)；歷史缺陷只保留 [單份摘要](P0-P1-REVIEW-ARCHIVE.md)。

Tenacity／ProtectedLaunch 的產品與基線決策見 ADR-012；[日期化 inventory](TENACITY-INVENTORY-2026-10-14.json) 只記錄當時盤點身分，不是最新功能驗收。保留的 JSON 收據亦不可代替目前進度。

| 文件 | 接手時要解決的問題 |
| --- | --- |
| [P0-P1-REVIEW-ARCHIVE.md](P0-P1-REVIEW-ARCHIVE.md) | 歷次缺陷、修復教訓與外部原件追溯方式 |
| [P2-DEVELOPMENT-PLAN.md](P2-DEVELOPMENT-PLAN.md) | P2 開工條件、Frame／typed bridge 實作、雷點、任務、驗收與回滾 |
| [00-Baseline-and-Goals.md](00-Baseline-and-Goals.md) | 現有證據、問題、範圍、成功標準 |
| [01-Git-and-Delivery.md](01-Git-and-Delivery.md) | 分支、基線、commit、rollback、發佈 |
| [02-IR-and-Compiler.md](02-IR-and-Compiler.md) | 型別化 IR、資料流、最佳化、後端契約 |
| [03-Java-VM-Runtime.md](03-Java-VM-Runtime.md) | Frame、型別化橋接、快取、Java VM |
| [04-Native-VM-and-JNI.md](04-Native-VM-and-JNI.md) | 原生 ISA、ABI、物件根、JNI、例外 |
| [05-Native-AOT-and-Regions.md](05-Native-AOT-and-Regions.md) | 直接 Native、區域切分、批次陣列、編譯器 |
| [06-Protection-and-Packing.md](06-Protection-and-Packing.md) | 保護政策、ISA 多樣化、加密驗證、載入 |
| [07-Verification-and-Benchmarks.md](07-Verification-and-Benchmarks.md) | 語意、效能、防護、平台驗收及證據格式 |
| [08-Roadmap-and-Tasks.md](08-Roadmap-and-Tasks.md) | P0～P10 任務、依賴、完成條件、回滾單位 |
| [09-Handoff.md](09-Handoff.md) | 接手步驟、決策紀錄、交接與報告範本 |
| [10-Security-Performance-Architecture-and-Roadmap.md](10-Security-Performance-Architecture-and-Roadmap.md) | 安全與效能並重之三層架構建議、OpenArchive 反混淆對照與分階段落地路線 |
| [adr/ADR-001-baseline-and-budgets.md](adr/ADR-001-baseline-and-budgets.md) | 已固定的基線 SHA、代理產品清單、ns 與配置預算、防護測試預算與 blocked 缺口 |
| [PROGRESS.md](PROGRESS.md) | 本計劃當前進度，持續更新的交接入口 |

## 目標資料流

```mermaid
flowchart TD
    A[Facet 輸出與精確方法選取] --> B[Bytecode 前端與語意檢查]
    B --> C[型別化 IR 與例外邊]
    C --> D[資料流最佳化與敏感區域政策]
    D --> E[Java VM 後端]
    D --> F[原生自訂 ISA 後端]
    D --> G[直接 Native 後端]
    F --> H[每方法 ISA 與融合 handler]
    E --> I[版本化 artifact 與覆蓋報告]
    H --> I
    G --> I
    I --> J[正確性、效能與防護驗收]
```

這是待實作的架構。文件中新增的類別、格式、CLI 選項及 Gradle task 都是設計名稱，除非明確標為「現有」，不得直接當成可用功能。

## 執行順序

P0 建立分支與基線；P1 補齊語意檢查與保護政策；P2 實作 Frame 與橋接；P3 建立 IR；P4 加入資料流最佳化；P5 打通原生 ISA；P6 完成 Java 互動與生命週期；P7 實作多樣化、驗證與封裝；P8 增加直接 Native 與區域切分；P9 調整編譯器；P10 驗收真實產品並決定預設值。

此順序表達工作範圍，不把每階段的效能門檻串成開發阻擋。P5 可在 P3 的指定 IR 子集通過語意／政策驗證後開始，使用未最佳化 IR；P4 的 pass 逐項驗證、未證明收益則保持關閉。進度分成功能、效能、防護與 promotion，只有正確性、效能、防護及必要產品門檻全部符合的組態才能改預設值／發佈。

效能測量、覆蓋報告及保護測試隨各階段加入，不能全部留到 P10。不同模型接手時以 `PROGRESS.md` 與 Git 證據判定進度，不以對話記憶判定。

## 既有依據

- [2026-10-13 效能報告](../../benchmark/results/2026-10-13/report.md)
- [benchmark 操作與判讀](../../benchmark/README.md)
- [現有 Native 計劃](../jnic-plan.md)、[現有 VM 計劃](../vmplan.md)、[開發環境](../dev-guide.md)

舊文件中的設計願望與本計劃的實作證據分開判讀。涉及本重構的分支、保護政策及新後端規範，以本目錄為準；遇到當前程式碼與本文不一致，先留下證據與決策紀錄，再更新設計。
