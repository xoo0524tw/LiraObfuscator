# Native／VM 效能與防護重構計劃

2026-10-16 最新修復：**P0 基線交付保留；P1 partial**。R10 protected receiver 與 R11 replay 假通過已完成本輪修復及相關驗證；乾淨來源正常 check、雙 JDK 相關六例及 durable 正反例通過，完整跨 JDK oracle 差異另列。先讀 [修復結果](FIX-R10-R11-RESULTS-2026-10-16.md)、[index](FIX-R10-R11-INDEX-2026-10-16.json)、[收據](FIX-R10-R11-RECEIPT-2026-10-16.json) 與 [PROGRESS](PROGRESS.md)。[最新獨立複核](AUDIT-P1-R7-R9-2026-10-16.md) 與 [暫停點](PAUSED-R10-R11-FIX-2026-10-16.md) 保留其歷史狀態。新來源尚未完成完整三模式／產品／retention／效能／防護驗收；[10/15 收尾](CLOSEOUT-RESULTS-2026-10-15.md)、基線、收據及 tags 不改寫。P2 planned，沒有 release／promotion 候選。

建立日期：2026-10-13。各次審核與收尾保留其當時狀態；最新獨立審核優先，不以歷史 completion 取代新增合法輸入的回歸驗證。

[Astra 審查](REVIEW-2026-10-13.md)、[獨立 audit](AUDIT-P0-P1-2026-10-14.md) 與 [原 C1～C12 清單](P0-P1-CLOSEOUT-2026-10-14.md) 保留各自當時的事實。新的真實產品／基線決策見 [ADR-012](adr/ADR-012-product-and-corrected-baseline.md)，不以歷史 2026-09 的 Phase 命名代替本計劃 P0～P10 狀態。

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

上述第 2 與第 3 項已於 2026-10-14 的 P0 執行：分支 `codex/native-optimize-project` 已建立，上一輪的環境設定、修正、benchmark 與計劃文件已分組提交，前置狀態已封存到 git-ignored 的 `.evidence/`。第 5 項尚未適用，新後端還沒有實作。逐項證據見 [PROGRESS.md](PROGRESS.md) 的事件紀錄與 [ADR-001](adr/ADR-001-baseline-and-budgets.md)。

## 文件導覽

實作進度審核另見 [AUDIT-P0-P1-2026-10-14.md](AUDIT-P0-P1-2026-10-14.md)，包含獨立重現、保存產物復驗與下一步建議。

本輪已執行的歷史工作清單是 [P0-P1-CLOSEOUT-2026-10-14.md](P0-P1-CLOSEOUT-2026-10-14.md)，包含 Tenacity／ProtectedLaunch 測試、C1～C12 修正與完成標準；產品只讀盤點見 [TENACITY-INVENTORY-2026-10-14.json](TENACITY-INVENTORY-2026-10-14.json)。

| 文件 | 接手時要解決的問題 |
| --- | --- |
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
| [adr/ADR-001-baseline-and-budgets.md](adr/ADR-001-baseline-and-budgets.md) | 已固定的基線 SHA、代理產品清單、ns 與配置預算、防護測試預算與 blocked 缺口 |
| [PROGRESS.md](PROGRESS.md) | 本計劃當前進度，持續更新的交接入口 |
| [REVIEW-2026-10-13.md](REVIEW-2026-10-13.md) | Astra 意見的判斷、修訂範圍與新增驗收要求 |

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
