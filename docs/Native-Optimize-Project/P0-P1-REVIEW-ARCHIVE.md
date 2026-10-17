# P0／P1 缺陷審核歸檔摘要

整理日期：2026-10-17。本檔是目前文件樹唯一的歷次 review 摘要。表中缺陷已修復或已有明確能力邊界，不能當成目前仍存在的 bug 清單。過期的獨立 review、暫停點、修復過程及收尾報告已刪除；原件保存在 Git 與文件快照，失敗反例、機讀收據及二進位證據不變。

## 最新判定

**P0 基線交付保留，P1 為 partial，P2 為 planned。** R1～R11 及 A1～A4 的已知原始反例已有修復與對應回歸證據；最新 A1～A4 的限定範圍獨立複核通過。這不代表目前工具已完成整體 P1 驗收。

目前來源為 `16c76a2` 加未提交修復。最新受審工具 SHA-256 為 `2c59c9acf12ccf18d4ea0ff5dc013d16b5050463bcf754c9c1a90e94aa2cde21`；它的 41 個來源雜湊相符，但不能改稱為乾淨 HEAD 建置。當前狀態與待辦統一以 [PROGRESS](PROGRESS.md) 為準。

P1 尚需提交目前修復、從乾淨來源建立工具身分，補完整三模式與受影響產品／生命週期驗收，再建立配套 index／receipt。歷史 `0eae4fa` 的產品、retention、效能與 tags 保留其原身分。純效能目標、P7 實際防護攻測及 promotion 與 P1 功能結案分開，不新增為 P1 的效能阻擋。

## 缺陷是如何一路收斂的

| 審核階段 | 簡要發現 | 後續結果 |
| --- | --- | --- |
| 初始 legacy 稽核，S1～S9 | Native 固定引數／維度陣列越界、VM 陣列維度與 descriptor／pop／bridge 錯誤；自製 monitor、signature-polymorphic 不等價；S8 最初只有閱讀證據 | 修復已支援路徑；VM 明確 monitor 與兩後端 signature-polymorphic 保持拒絕；S8 後來補解析／存取／例外／生命週期實測 |
| 10/14 初次獨立 audit，F1～F6 | super bridge 名稱串連覆寫；失敗刪舊 output；任意 converter 錯誤可冒充 expected reject；Java 8 JNI refs 累積；只有 hash 沒保存完整產物；runtime 部分 Native 化被過度解讀 | 納入 C1～C12 收尾；新增原子輸出、精確拒絕契約、roots／loader 測試及完整產物保全。部分 Native 化仍不能稱原生 ISA VM |
| 10/14 收尾複查，R1～R4 | 成員解析、caller loader 與初始化語意仍錯 | 改用原 caller Lookup／ClassValue context 與原 caller JVM 語意 helpers，保留雙 JDK 回歸 |
| 10/15 完成宣稱複核，R5／R6 | 單字元類別名誤當 primitive；optional method return type 被提早解析 | 原始反例修復，隨後發現 erased bridge 新回歸 |
| 10/16 R5／R6 複核，R7～R9 | 暫名誤傷使用者方法、介面 CP tag 遺失、super helper receiver 不合法 | 原始反例修復，補正式 bridge fixtures 與收據 |
| 10/16 R7～R9 複核，R10／R11 | protected receiver 被過度縮窄／繼承 owner 判錯；replay 漏依賴，將共同失敗列 match | receiver 決策與依賴／來源 oracle 修復；後續再查同類邊界 |
| 10/16 系統性檢查，A1～A4 | inferred hidden subtype 不可存取；baseline 未證明真的完成；caller 反射列舉提早載入 optional signature；ldc2_w mapping 失效 | 10/17 修復與限定範圍獨立複核通過；完整 P1 qualification 尚未完成 |

## 後續開發必須保留的反例

以下編號沿用各原報告。`REVIEW-2026-10-13.md` 的 R1～R6 是設計審查編號，與開發缺陷 R1～R11 不同；C1～C12 是收尾任務，並非另一組十二項新缺陷。原報告標示的 P1／P2 嚴重度也不同於開發階段 P1／P2。

| 缺陷／家族 | 一句話說明 | P2 要保住的契約 |
| --- | --- | --- |
| S1／S2／S3 | 41 參數令 Native 崩潰，multianewarray 維度錯誤且固定陣列可越界 | descriptor slots、容量與陣列維度逐層檢查，不能只看 caller maxLocals |
| S4／S6 | 物件 descriptor 解析錯、pop shape 拒絕造成漏選 | primitive／reference／category-2 分開；requested 與 converted 逐身份核對 |
| S5／S9 | ReentrantLock 模擬不了 JVM monitor；C 反射呼叫不了 signature-polymorphic | 拒絕規則維持；synchronized 經 JVM 入口；invokeExact bridge 保持 Java |
| S7／F1／R7 | bridge 名稱不是 callsite 或 target 的身分，逐次改名會誤改 | 以明確原始身分一次配置名稱及引用，不以暫名／descriptor 單獨去重 |
| F2／F3 | 失敗毀掉有效 output；工具故障被算成能力拒絕 | candidate 驗證後才替換，拒絕必核對 phase／code／identity，infra failure 非零 |
| F4／S8 | 最後數值正確仍可能累積 JNI roots、錯用 pending exception 或洩漏 loader | alias／exception／重入 roots、JNI 診斷、長時 retention 分開驗收 |
| R1 | 繼承介面欄位與 default method 解析不完整 | 保留原 opcode、symbolic owner、descriptor、dispatch／linkage error |
| R2 | 共用父層 runtime 時讀到另一個 loader 的 static state | caller Class＋實際 Pool 隔離，不按類名全域共用 |
| R3／R4 | Native class literal 多做初始化，介面 static field 又漏初始化 | 依 opcode 初始化真正 declaring owner，不提早初始化整個目標表 |
| R5 | `I` 可能是使用者類別名稱，不能直接當 int descriptor | class identity 與 primitive encoding 分開 |
| R6／A3 | MethodType 或反射列舉，會額外要求未用到的 optional signature 存在 | 不在 bootstrap 列舉／解析所有外部型別；必要依賴與可缺依賴分開測 |
| R8 | static／special 介面呼叫遺失 InterfaceMethodref | 保存原 CP reference tag，不能只按 invoke opcode 猜 class／interface |
| R9／R10／A1 | cast owner、caller、精確 inferred receiver 都可能在不同合法案例出錯 | 同時保留 access context、protected receiver 約束與可存取性；資料流型別不是可直接引用的 class |
| R11／A2 | plain 與 variant 同樣沒啟動、缺依賴或吞錯 exit 0，仍可能看似相符 | frozen dependencies＋事前 completion contract＋有效 plain oracle，才比較 variant |
| A4 | raw ldc2_w 沒正規化成 ASM LDC，receiver 分析整體失效 | 真正 LDC long／double、indexed／WIDE locals 與 PC 對應回歸，不以 fallback 成功代替分析通過 |
| F5／F6 | 檔案 hash 相符不代表來源可重建；Native 方法數不代表整個 runtime 已隱藏 | 記錄精確產物、dirty patch、未追蹤來源與實際 Java／Native 覆蓋，舊 run 不換標籤 |

## 最新證據應怎麼讀

10/17 獨立複核實際重跑 75 項 Java contracts、10 項 harness 測試、8 個 VM fixtures，並在 Java 8 重播同批 VM 產物；三個新增案例的三模式 frozen JAR 也在 Java 8／17 重播相符。

開發者的完整 VM corpus 為兩個 JDK 各 35 個實際執行相符＋6 個預期拒絕；正常 check 的 25 fixtures × VM／Native 為 39 executions＋3 rejects＋8 skips。審核者核對過封存與數字，沒有把它們改稱為自己獨立重跑的完整矩陣，也沒有把 fixture 頂層 match 數當成成功執行數。

過程中曾更正四項報告錯誤：T2 骨架被寫成完成、S5 被歸到錯誤 commit、clinit-order 的 skip 數與 pop-reference 混用，以及臨時 tool JAR 被錯配到單一 commit。完整更正紀錄留在文件快照及 Git；本摘要保留這項教訓，接手時仍須核對 report、artifact 與來源身分。

## 歷史原件的查閱方式

舊報告不再作為目前文件的導覽或待辦入口。需查逐輪重現與原始文字時，使用文件整理前的固定快照：

`.evidence/native-optimize/openarchive-return-20261017/docs-p2-planning-20261017/docs/Native-Optimize-Project/`

該快照含七份 AUDIT、設計 REVIEW、兩份 PAUSED、兩份 FIX RESULTS、兩份 CLOSEOUT RESULTS 與原 C1～C12 清單，共 15 份本次刪除的 Markdown；MANIFEST.json 與 VERIFICATION.json 在快照根目錄。已追蹤原件也可由 Git 查閱。快照只供追溯，不是現行指示。

現行決策與規範保留在 [ADR-003](adr/ADR-003-call-monitor-constructor-support.md)、[產品／基線 ADR](adr/ADR-012-product-and-corrected-baseline.md)、[驗收規範](07-Verification-and-Benchmarks.md) 與 [P2 計畫](P2-DEVELOPMENT-PLAN.md)。設計 review 已採納的 synchronized、caller-sensitive、政策來源、cache 身分與驗收分離要求，仍由這些現行計畫承接。

最新開發封存為 `.evidence/native-optimize/openarchive-return-20261017/fix-a1-a4-20261017/`，獨立複核封存為 `.evidence/native-optimize/openarchive-return-20261017/audit-a1-a4-20261017/`。不改寫這些封存的 manifest。本次刪除過期文件，沒有新增產品測試或重測效能。

後續先完成上述 P1 剩餘驗收，再依 [P2 開發計畫](P2-DEVELOPMENT-PLAN.md) 實作。
