# P0／P1 收尾複查

審核日期：2026-10-14。被審核 HEAD：`feacc03312e7b3d76e334d335937131ba7c67cbd`，分支 `codex/native-optimize-project`，審核開始時工作區乾淨。

**結論：P0 的新基線與保全交付有證據支持；P1 尚未完成。** 收尾文件與機讀 index 原本也明確標示 P1 partial。新增反例證明，尚有合法且被工具接受的程式在兩個目標 JDK 執行錯誤；不能只以揭露限制或現有 check 通過關閉 P1。本次未修正產品程式、push、merge 或 promotion。

## 阻止 P1 關閉的發現

### R1〔P1〕VM 的介面成員解析不完整

位置：[VM.findMethod](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java#L470) 與 [VM.resolveField](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java#L493)。

新增 `review.Semantics` 以 Java 17 `javac --release 8` 編譯，未手工修改 bytecode。`interfaceField()` 讀取實作類別繼承的介面欄位；`inheritedDefault()` 呼叫繼承自上層介面的 default method。`javap` 確認呼叫點分別是 `getstatic review/Semantics$C.VALUE:I` 與 `invokevirtual review/Semantics$D.answer:()I`。

工具 exit 0，四項選取全部 converted，candidate receipt 通過，但同一 VM JAR 在 Java 8／17 均出現：

| 案例 | plain | Java VM |
| --- | --- | --- |
| 介面欄位 | `field=42` | `field=java.lang.NoSuchFieldError` |
| 多層介面 default method | `default=43` | `default=java.lang.NoSuchMethodError` |

`resolveField` 只走 superclass；`findMethod` 只看各層 class 直接實作介面的 declared methods，未完整處理介面繼承。這是可重現的語意缺陷，並非缺少 runtime dependency。

修正方向：按 symbolic owner、name、descriptor 與 invoke／field kind 實作成員解析及 dispatch，涵蓋遞迴介面、default method 選擇、欄位查找順序與存取／連結錯誤。不能只加一層遞迴就宣稱完整解析等價。若子能力暫不支援，須在產出前精確拒絕，使 capability／strict coverage 與產品影響一致。

驗收：把上述兩項納入正式 corpus，兩 JDK 與相關後端對 plain 比對；加介面菱形、override、繼承 Object method、同名不同 descriptor、衝突／缺少目標負例。分開統計 accepted execution 與 expected refusal。

### R2〔P1〕共用父層 VM runtime 時，解析到錯誤 classloader 的類別

位置：[VM.classFor](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java#L365)，特別是以名稱作 key 的 `CLASSES` 與固定使用 `VM.class.getClassLoader()`。

新增 `review.SharedLoader`：兩個 child-first URLClassLoader 各自載入 Payload／Value，VM runtime 與 program pool 經父層共用。兩個 child 的 `Value.number` 分別設為 11、22；父層同名類別保留初值 1。只保護 `Payload.read()I`。

| Java 8／17 均相同 | plain | Java VM |
| --- | --- | --- |
| loader A | `a=11` | `a=1` |
| loader B | `b=22` | `b=1` |

工具 exit 0、receipt converted，runtime exit 0；錯誤表現是靜默讀取另一份 static state。原 `isolated-loaders` fixture 使用 parent=null，每個 loader 各載一份 runtime，無法證明共用 runtime 情境正確。

修正方向：從原始 caller／實際執行 context 傳遞 loader 與存取身份，讓 class、method、field、program/spec cache 按 context 隔離；不可只把 cache key 加 loader，卻仍以 runtime 自己的 loader 解析。配合可釋放的生命週期設計，避免固定持有 loader。若暫時限制 loader 拓樸，需有可執行、事前明確的限制／拒絕契約；只寫在 README 不能放行這個反例。

驗收：同名類別兩 loader、父層 runtime 共用、callback／重入、交錯／並行呼叫、卸載與 retention；共享 spec 不能在首次解析後永久綁到第一個 caller。

### R3〔P1〕Native 的 class literal 提前執行類別初始化

位置：[ldc handler](../../facet-native/src/main/resources/nativetool/jnic_interp.c#L482) 與 [fnj_class](../../facet-native/src/main/resources/nativetool/jnic_interp.c#L91)。

`classLiteral()` 僅取得 `Literal.class` 並回傳 trace；`Literal.<clinit>` 會在 trace 加上 `L`。plain 與 Java VM 均輸出 `literal=`；Native 在 Java 8／17 均輸出 `literal=L`。轉換與執行皆 exit 0。

目前 class constant 與需初始化的操作共用 `FindClass` 解析路徑，改變可觀察的 `<clinit>` 時機；若 initializer 拋例外，影響也不只多一筆 trace。

修正方向：分開「載入／解析但不初始化」與「該 opcode 應觸發初始化」的路徑，保留原 caller loader 與錯誤順序。可使用原 caller 的 Java bridge／明確 class context，不可全域改成一律 initialize=true 或一律 false。

驗收：class literal、checkcast、instanceof、reference array 與主動使用各自有 trace／失敗 initializer／重複使用案例；以 plain 的順序及例外為 oracle。

### R4〔P1〕Native 經實作類別讀介面 static field 時漏掉初始化

位置：[fnj_fid](../../facet-native/src/main/resources/nativetool/jnic_interp.c#L145) 與 [fnj_get_field](../../facet-native/src/main/resources/nativetool/jnic_interp.c#L310)。

與 R1 相同的 `getstatic C.VALUE:I`，欄位實際宣告於介面 `I`，由 `I.init()` 設成 42，並非可編譯期內嵌常數。Native 在 Java 8／17 均輸出 `field=0`；plain 為 42，轉換與執行皆 exit 0。取得 JNI field ID 不代表已遵循 bytecode 對宣告者的初始化要求。

修正方向：解析出實際 declaring class／interface，按 bytecode 語意初始化正確宣告者，再作讀寫；避免額外初始化 symbolic owner／無關子類別。與 R3 一起設計初始化契約，但分別保留回歸測試，不能靠修一項犧牲另一項。

驗收：介面／superclass 欄位、不同層級 symbolic owner、initializer side effects／失敗重試與存取錯誤順序。

## 已獨立核對的交付

- `:facet-native:check --no-daemon --rerun-tasks` 通過，12 tasks 實際執行，含 43 contracts、核心差分、harness fault injection、9 個 prior-output 快速案例及 seeded selection 檢查。第一次在沙箱內因 Zig cache 寫入 `Unexpected` 失敗；同一 fixture 沙箱外編譯成功後，完整 check 於沙箱外重跑成功。未將環境錯誤列為程式缺陷。
- 保存的最終矩陣 accepted artifacts 在 Java 17／8 **各重新執行 46 項相符**。Java 17 raw 46／46；Java 8 raw 42／46，其餘四組只分離明列的 JDK NetworkInterface 診斷。本次 Java 8 共 56 個可分離診斷，與歷史 52 不同；raw logs 保留，未改稱零警告。14 項 expected rejects 沿用原矩陣證據，replay 不重新轉換，不能算 14 項新執行成功。
- OpenArchive r2 的 **11,702 檔，來源與副本逐檔 SHA-256 全相符**；核對發生在本次新增審核文件及進度註記之前。原 manifest hash `2ee3be4b3be0aa427f0cf680f61a31754e5511d3654598ee2dba06e5444f0e15`，未改寫舊封存。
- general 56＋immediate 10 個 JMH 原始 points 存在；每點 3 forks、5 warmup／5 measurement，raw data 均為 3×5，沒有結構缺漏。本次未重新執行 JMH，不把檢查 raw data 說成重新測量；20 個 allocation 不採用的限制維持。
- 本次重建工具 SHA-256 `3a139d9fd7395cd2f4213502dc36f2dcb4b79fc39b6131e84191f392edf6f3f5`。逐 ZIP entry 與正式矩陣工具 `fc36978f…`、最後 check 工具 `ab2adc65…` 比較，均只有 `nativetool/build-provenance.json` 不同；class／runtime／C template bytes 相同。新增反例適用於被審核 executable 實作，並非另一份 runtime 修改造成。

本次重跑確認先前 bridge 等指定案例通過；沒有因此推論所有 JVM 語意通過，也沒有重新執行 32M retention 或人工遊戲驗收。

## 仍需完成的收尾

先以獨立 commit 修復 R1～R4 或提供涵蓋反例的安全拒絕契約，再補 T2／T4 的既有缺口：S8、例外與解析順序、loader 生命週期／native RSS、受控 concurrency litmus、annotation discovery 拒絕逐列輸出、auto runtime 原身份／中間 input binding、穩定 policy／selection reason codes。

產品 C9 的世界／rotation／listener/config 與受控 Discord 正向／error 分支仍未驗收；本次未啟動 Tenacity，不能補標通過。P1 的 protection profile 契約與 P7 的實際保護評估分開；本次不以「P7 尚未完成」作為 P1 的新增完成條件。

修正後擴充正式 corpus 與正常 check，重跑雙 JDK／相關模式，更新 actual conversion／policy 報告及適用的 baseline。新 runtime bytes 不能沿用舊 artifact 的驗證身分；舊測量可保留作歷史分母。先保存反例與修正前 logs，再逐組提交；測試與證據保留，rollback 不移動舊 tag。現有 `native-opt/p1-core-function-verified-2026-10-14` 只代表原定 corpus，不擴張成完整 P1 保證。

## 本次證據

原始工作根：`build/review-closeout-20261014/`。獨立封存：`.evidence/native-optimize/recheck-feacc03-20261014/`，含工具、原始 Java／class、selection、plain／VM／Native JAR、receipts、raw logs、javap、雙 JDK replay、既有封存核對與 JMH 結構統計；清單與逐檔 hash 由該封存的 `MANIFEST.json` 提供。Zig caches 不納入。沒有改寫先前 run 或外部 r2 archive。

R1／R3／R4 的主要輸出為 `report.json`／`native-report.json`；R2 為 `shared-loader/report.json`。個別被選取方法的結果獨立印出，`newOrder` 的對照案例在兩後端相符，不列為本次發現。
