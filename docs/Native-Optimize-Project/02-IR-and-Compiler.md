# 共用 IR 與編譯管線

## 1. 實作邊界與檔案配置

現有 `Lifter` 直接輸出 `VmMethod.program`，Native 則由 `Serializer` 保存 JVM bytecode。新設計在這兩條管線前加入共用的型別化 IR，避免每個後端自行重做型別、例外與資料流分析。

第一版在 `facet-native/src/main/java/net/allenpixel/protectir/` 建立工具端套件，避免同時新增大型 Gradle 模組。建議包含 `model/`、`frontend/`、`analysis/`、`passes/`、`backend/`、`policy/`。這些是待新增位置。模型穩定後才評估抽成模組。

保留既有 `Lifter`、`VmMethod`、`Serializer`、`CEmitter` 的 legacy 入口。新前端從解析過的 `ClassFile`／`CodeAttr` 建立 IR；不要把已混淆的 VM word stream 反向還原成主要 IR，也不要先改寫主專案全部 classfile 模型。

## 2. 模型契約

IR 工具端可使用 Java 17，但序列化格式及注入類別必須獨立於工具端類別。禁止把 record、sealed class 等 Java 17 runtime 依賴注入 Java 8 產物。

| 模型 | 必須包含的內容 |
| --- | --- |
| `MethodIdentity` | owner、name、完整 descriptor、原始與改名後身份、flags；不得只用方法名稱 |
| `IrMethod` | format version、參數／回傳型別、block 表、handler 表、來源定位、policy、分析結果 |
| `Value` | 唯一 ID、I32/I64/F32/F64/REF 型別、originSet／policyDeps；REF 的 verifier type；未初始化物件另外標示 |
| `BasicBlock` | 穩定 ID、參數／phi、指令、terminator、正常／例外 successors |
| `Instruction` | opcode、typed inputs/results、originSet／policyDomain／policyDeps、source PC、可能拋出例外、副作用、解析／初始化需求 |
| `ExceptionSite` | 原始 PC、有效 handler 順序、原始 try 範圍；融合後仍辨識內部 fault site |
| `CallSite` | invoke kind、owner/name/desc、caller 身份、caller-sensitive 分類、target flags／synchronized gate、receiver 型別、access bridge、解析狀態需求 |
| `Effect` | heap read/write、volatile、monitor、class resolution/init、Java callback、allocation、mayThrow |
| `ProtectionPolicy` | 區域 ID、最低保護等級、允許後端、必要驗證、額外明文資料限制 |

bytecode 的 `long/double` category-2 slot 只由前端處理，IR 中各是一個值。boolean、byte、short、char 的運算採 JVM int 規則，儲存、引數及回傳邊界保留精確 descriptor。

本文的「原始 PC」是此後處理器輸入 class 的 Code attribute bytecode PC，通常已經過 Facet；不是 Java 原始碼行號，也不是 Facet 前的 PC。region policy 綁定輸入方法內容 hash，輸入變更後重新分析／產生規則；禁止把舊 PC 規則套到新方法。若需跨 Facet pass 的來源定位，另實作來源映射並驗證，不能由名稱猜測。

模型對外盡量不可變；pass 產生新版本或透過受控 builder 修改，之後執行 verifier。IR hash 對內容、政策與語意版本敏感。debug dump 屬建置期資料，不進 release jar。

## 3. 前端建立流程

1. 驗證完整 bytecode 邊界、branch target、switch alignment、exception table、maxStack/maxLocals 與 CP 類型。明確拒絕不合法或未支援輸入。
2. 建 CFG。入口、跳躍目標、handler 入口、try 範圍邊界及會改變 exceptional successor 的位置必須保留。
3. 以工作佇列求各 block 的 locals／operand stack verifier state，檢查 category-2、dup 類指令、合流型別及未初始化物件流向。
4. 將 stack 值轉成 typed value；合流點加入 phi／block parameter。handler 入口 operand stack 只有例外物件，locals 按可到達例外邊合流。
5. 為 mayThrow 指令留下精確 source PC 及 handler 列表。呼叫、field、array、class resolution、monitor、allocation 均不能被當成純算術。
6. 在任何最佳化前附上每個原始操作及值的來源與政策，計算後端能力。對 strict 方法，所有區域必須有符合最低保護要求的可用後端，否則在寫出產物前失敗。
7. 執行 IR verifier，再交給 reference executor／後端。初期只對已宣告支援的子集啟用新前端。

`jsr/ret`、不明 invokedynamic bootstrap、未支援 constant dynamic、未初始化物件跨複雜控制流、constructor／clinit、monitor 等，初期在 capability report 明確拒絕。日後逐類加入，不因 parser 能讀取就宣稱可轉換。

## 4. IR verifier

每個 pass 後檢查定義支配使用、phi predecessor 對應、型別與 descriptor、terminator、所有邊、handler 順序及 fault site 完整性。也檢查 policy 不被 pass 降級，原始敏感區域不能因 DCE 而無聲消失。

無副作用且不可到達的程式可以刪除；保護要求本身不能被當成程式語意而隨意刪除。若敏感區域確實不可到達，report 記錄證明與原因，不計作「成功虛擬化了敏感運算」。

暫存器／scratch 容量及序列化大小使用 checked arithmetic。輸入程式很大時，傳回資源限制診斷，不能截斷索引或寫出未完成 artifact。

### 4.1 最佳化中的政策傳遞

`originSet` 保存被改寫的原始操作集合，來源身份至少含輸入方法 hash 與 PC。`policyDomain` 辨識原始 region 與其約束；同為 critical 但屬不同 region 的兩個操作，不能只因等級相同視為同一 domain。`policyDeps` 保存衍生值的資料／必要控制依賴及最低後端要求，不能只從改寫後指令的單一 PC 重算政策。

新操作的 originSet 至少包含被替換／合併操作的聯集；衍生值保留輸入值及必要控制條件的 policyDeps。最低保護要求取較嚴格者，allowedBackends 取交集，完整性／明文／融合等義務累積。無法同時滿足的義務直接拒絕，不能由 pass 任選一項捨棄。

v1 禁止跨 policyDomain 的 CSE、融合、code motion、hoisting 與 copy substitution。不同 domain 的資料流使用顯式 region 邊界／帶政策的值傳遞，不能以跨界 MOV 刪除順便消除約束。phi／select 合流保留各來源與控制條件的政策，lowering 只能選符合其共同要求的後端；無可用後端就拒絕或保持未最佳化路徑。

| 改寫情況 | 政策要求 |
| --- | --- |
| constant folding | 新 Constant value／立即值保留完整來源及義務；critical 計算折成常數後，常數仍不得無聲成為較弱後端的明文字面值 |
| copy propagation | 同 domain 才可替換，依賴與 provenance 一併傳遞至每個 operand／use；不能只替換 value ID |
| CSE | v1 僅同 block、同 domain；相同表達式但不同敏感區域不能共用較弱定義 |
| phi／select | 保留合流來源與必要控制政策；不因某個 performance 分支被選中就移除其他可能來源的限制 |
| rematerialization／constant pool | 重建與去重都須 policy-aware；相同數值的 critical／performance 常數不得因全域池共用而降級 |
| DCE | 保存刪除理由與來源 ledger；對敏感操作的結果、控制或可觀察副作用，必須證明均無使用，才可列為消除，不能列為成功保護 |

verifier 檢查每個 rewrite 的來源對應、policyDeps、義務聯集及後端交集，並獨立核對 origin coverage／刪除 ledger。metadata 缺失、來源被截斷或無法驗證的 rewrite 不放行。originSet 可以使用 ranges／interned IDs 控制體積，不能為省記憶體丟失限制。

這是編譯與後端選擇的政策契約，不宣稱已實作跨整個程式的資訊流保密。v1 遇到無法分析的 alias／外部效果或跨政策依賴時採保守拒絕／保留邊界。若允許特定結果降低要求，須在最佳化前以明確的 policy release 規則及 ADR 固定可釋出的值／用途，不能由 optimizer 自動決定。

## 5. pass 順序與安全限制

推薦順序為前端驗證 → CFG／SSA 與來源／政策綁定 → 保守常數傳播 → dead pure instruction → copy propagation → liveness → register allocation → 依保留的政策切分區域 → superinstruction 選取 → 後端 lowering → encoding／多樣化／封裝。

| pass | 實作細節 | 不可跨越的界線 |
| --- | --- | --- |
| 常數傳播 | 以 JVM wrapping、shift、比較規則計算；浮點另用已驗證規則 | 不能折掉本來會 throw、resolve 或初始化類別的操作 |
| DCE | 只刪除未使用且無副作用、不可拋例外的指令 | 有效 array load／除法不能只因結果不用就刪除 |
| copy propagation | 用 def-use 消除中間 MOV，更新 debug／fault map | 不把未初始化 REF 與已初始化 REF 合併 |
| CSE | 先只做同 block 的純 primitive 表達式 | 不跨 volatile、heap write、callback、class init 等 effects |
| register allocation | primitive／reference 分別配置；liveness 與 handler 邊一起計算 | 同一型別值不能在仍可能供 handler 使用時被覆寫 |
| bounds/null 檢查 | 第一版維持原位置；只在有證明與獨立測試後減少 | 不改第一個可觀察例外及前面的副作用 |
| loop 最佳化 | 先處理純 primitive 迴圈及可證明不溢位的 induction analysis | 不把 Java 可觀察操作跨迴圈／try 邊界移動 |

register allocation 先採簡單 linear-scan 或 block 層級分配，保留禁用開關與前後容量統計。phi lowering 使用 parallel copy 並正確處理 cycle，不能依序 MOV 覆蓋來源。

## 6. 融合與例外定位

第一版只在單一 block 內融合純 primitive 序列，限制最大長度及每方法生成數量。之後加入 branch、array、invoke 時，handler 在每個 mayThrow 子操作前設定 fault site；失敗時復原當時有效的 register state，按原 handler 順序分派。

例子 `load → add immediate → xor → store` 可以降低四次 dispatch 為一次。若其中的 load 是 Java 陣列存取，就必須保留 null／bounds 例外與其 source PC；不可將例外全部歸到融合指令的第一個 PC。

按 profile 的頻率與減少的 dispatch/register traffic 選取候選，並計算 code-size 成本。禁止無限制生成所有組合。保護較強的區域限制融合範圍，避免把完整敏感演算法變成容易辨認的單一機器碼 handler。

## 7. 後端介面及版本

建議工具端介面為 `Backend.analyze(IrMethod, Target, Policy)` 與 `Backend.lower(VerifiedIr, BackendPlan)`。analyze 回傳支援範圍、拒絕原因、需要的 bridge、資源上限；lower 只能接受通過 verifier 的 IR。

回傳 `CompiledMethod`，包含 identity、實際 backend、policy hash、register counts、callsite 表、fault map、handler 表、program／code、schema version 與生成統計。產物 metadata 檢查其 backend／ISA／bridge ABI 是否相容。

初期實作 IR reference executor 作診斷工具，以及把新 IR lowering 到 legacy Java ISA 的 adapter。最終語意 oracle 仍是原始 plain JVM，reference executor 的通過不能取代差異測試。

任何 ABI 不相容變更提升 major version；未知 major 必須在執行前拒絕。不要讓不同格式共用一個未版本化的 `int[]` 或依 class 名稱猜版本。

## 8. 最小交付與回滾

P3 先交付 primitive、branch、switch、精確例外位置與 Java VM adapter，通過後 P4 才加入 pass。前端、各 pass、後端選擇分別有開關及 report。

P5 可直接使用 P3 已通過語意及政策驗證的未最佳化 IR。P4 未取得 Java legacy 後端的 20% 收益不阻止 P5；未驗證或有退步的 pass 保持關閉。功能驗證、效能驗證及 promotion 分開記錄。

回滾到 legacy Lifter 時仍要核對該模式是否符合原政策；strict 區域不能因新前端拒絕就靜默走 legacy 或 plain。所有失敗保留方法 identity、來源 PC、pass、seed、最小重現案例與前後 IR hash。

語意依據以 [JVMS 指令規範](https://docs.oracle.com/javase/specs/jvms/se17/html/jvms-6.html)為準。浮點版本差異、classfile 功能與 Java 8 相容性另於驗收矩陣記錄。
