# ADR-005：FrameArena 與 bridge 生命週期

> 本 ADR 固定 P2 的設計契約。目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準；設計脈絡與雷點清單見 [P2 開發計畫](../P2-DEVELOPMENT-PLAN.md) §3～§9、§11。stub 位元組的產生方式另由 [ADR-006](ADR-006-asm-tree-stub-generation.md) 固定，兩者可獨立 revert。

日期：2026-10-18。狀態：採用，部分實作。本 ADR 在 P2 第一個實作 commit 之前固定契約，實作不得先於它。

實作範圍以 `f69150257797aba2f12c321e1de1c2c23b06bc41`（P2-T2）為準：§2.1 的命名與 API、§2.3 的三個保留預算、§2.4 的 acquire／release 順序與契約違反拒絕、§2.5 的高水位清除、§2.6 的弱 ThreadLocal 與卸載均已實作。尚未實作的是 §2.2 的轉換期 shape 驗證、§2.7 的 runtime ABI 與 feature mask、§2.8 的 adapter 與 bridge 生命週期、§2.9 的 integrity tick，以及 §10 的 frame／invoke／field 模式旗標；arena 目前沒有任何生成路徑引用，實質 frame mode 仍是 `fresh`。§2.4 列出的五個 OOME 注入點以兩個覆蓋，理由記在該 commit body。

2026-10-18 修訂：§3 的 fixture 分母由 41 改為 46，因為 P2-T1（`93cf463a3b68def284a3cde393e1a049527ddc76`）新增了 5 個 arena 邊界 fixture。這是分母成長，不是縮小；P1 以 41 個 fixture 驗收的歷史記錄不受影響，仍以 [P1 收尾 index](../P1-CLOSEOUT-INDEX-2026-10-18.json) 為準。

基準來源為 `c2bd8313fe40c0ff34c4ca940f703d428450eec6`，工具 SHA-256 `153693d905851d67e04da8d4477870dd4ed9c25e50e58414f53cc15a8433a61b`，jar 內 `build-provenance.json` 的 `dirtyStatus` 為空字串。P2 的每個功能宣告都要能追回這組身分或更新的一組。

## 1. 要解決的問題

`Frame` 目前每次 invocation 都由 stub 直接 `new`（`VmRewriter.replaceWithStub`），兩個 payload 陣列 `long[] w` 與 `Object[] r` 隨之配置。`VM` 的 INVOKE dispatch 每次再配置一個 `Object[] args`，並對每個 primitive 參數裝箱，最後經 `asSpreader` handle 呼叫 `mh.invoke(args)`。field get／put 全部經 `Object` 進出。

這三處配置與裝箱是純 overhead：它們不承載任何保護語意，卻落在最熱的路徑上。P2 要消除它們，但不能因此犧牲 P1 已驗的語意等價，也不能讓 Frame 變成跨呼叫、跨執行緒的共享狀態。

## 2. 決策

### 2.1 命名與 API

runtime 新增 `net.allenpixel.vmrt.FrameArena`，並提供無狀態 facade `net.allenpixel.vmrt.Frames` 作為 stub 的靜態入口。facade 的存在理由是 stub 的 bytecode 只需要兩個固定 descriptor 的靜態呼叫，不需要在 stub 內取得 arena 實例。

```java
// Frames：stub 的唯一入口，皆為 static
static Frame acquire(int wordCount, int referenceCount, int clearPolicy);
static void  release(Frame frame);
```

`FrameArena` 上的對應方法簽章相同。`clearPolicy` 是 int 位元旗標，編碼見 §2.5。

v1 不配置每次 invocation 的 Lease 物件。Frame 本身攜帶 `active`、`owner`、`depth`、`generation` 四個欄位，避免為了追蹤租借而再引入一次配置。

兩個類別都必須注入 payload loader，並以 `--release 8` 編譯成 major 52。不得引用 `privateLookupIn`、`VarHandle`、record、sealed class 等 Java 8 沒有的 API。`VmRewriter.runtimeClasses()` 的必要資源清單要同步加入這兩個 class，缺檔必須在轉換期失敗而不是執行期 `NoSuchMethodError`。

### 2.2 shape 的來源與驗證

`acquire` 的 `wordCount`／`referenceCount` 必須來自已驗證的 program metadata，涵蓋 paramMap、excReg、正常與 handler 路徑的 register，以及 typed adapter 的 input／destination register。禁止從原方法的 `maxLocals` 推導 VM register 數，兩者不是同一個座標系。

轉換期要驗證每個 index 屬於正確的 w／r 家族、非負、且容量計算的乘加不溢位。損壞的 shape 或 site metadata 必須在執行前拒絕，不得讓它退化成 `ArrayIndexOutOfBoundsException` 或配置一個巨型陣列。

### 2.3 保留預算

arena 依 depth 保留 Frame。cache key 只包含 register 容量與 clear policy，不包含方法 Class、Pool 或 Lookup。

| 預算 | 值 | 超出時的行為 |
| --- | --- | --- |
| 每執行緒 cached depth | 16 | 使用獨立 spill Frame，返回後不保留 |
| 單一 cached slot payload | 64 KiB | 使用一次性 Frame，不擠掉小型熱點 cache |
| 每執行緒 cached payload 合計 | 1 MiB | 以固定 LIFO 與容量規則退還 idle slot |

payload 以 `8L * wordCapacity + 8L * referenceCapacity` 保守計帳，所有運算先用 long 檢查再決定是否溢位。這個數字不是精確的 live heap 上限；實作要另外回報實測的 JVM layout、陣列與物件 overhead，兩者不得互相冒充。

Frame 的 `w` 與 `r` 保留 `final`。容量不足時配置一個替代 Frame，成功之後才替換該 idle depth 的 cache slot。不得為了省一次配置而搬動仍在使用中的外層 Frame。

**cache depth 上限不是執行支援上限。** 第 17 層以上的合法遞迴繼續走 spill Frame 並正常執行，直到 JVM 本身或明列的資源政策限制為止。不得在 depth 16 的邊界改拋任何新例外。

### 2.4 acquire 與 release 的順序

`acquire` 的順序固定為：檢查輸入與乘加溢位 → 選取容量與保留策略 → 完成所有必要配置 → 重設 state → 最後才提交 active stack 與 depth。

任一配置失敗都不得留下半個 lease。以 OOME 注入測試每個配置點（arena 本身、Frame、`w`、`r`、active stack 成長），注入關閉後的下一個呼叫要恢復正常，且既有外層 invocation 仍能完整 unwind。

`release` 的正常路徑不得配置記憶體、不得解析類別、不得呼叫使用者程式、不得執行 integrity work。它只做 §2.5 的清除與 LIFO 退還。

重複 release、跨執行緒 release、非 LIFO release 都是明確的 runtime 契約違反，必須可觀察地失敗，不得靜默吞掉。

### 2.5 重設與清除政策

v1 保守保留 fresh Frame 的初值語意。`release` 清除：

- `r` 的使用高水位範圍，以及 `ret`、`mons`／`monCount`、scratch 與 exception references。
- `w` 的使用範圍與 `retW` 清零。

高水位必須覆蓋曾經寫入過的最大 shape，不只清目前這個較小方法的範圍。交替大小 shape 是這項的專用反例：小 shape 接在大 shape 之後時，只在 handler 路徑寫入的 reference 也要被清掉。

v1 直接按已驗證的 shape 與高水位清理，不為每次 register 寫入加上 dirty-tracking barrier。單一 cached Frame 的容量受 §2.3 限制，因此不會每次清一個無上界的巨型陣列。只有在資料流驗證同時涵蓋正常與 handler 路徑之後，才可另案省略非敏感 primitive 的清零；P2 不假設未初始化的 register 永遠不會被讀。

`clearPolicy` 的位元旗標編碼、以及每種 policy 對應的清除範圍，要寫進 runtime ABI（§2.7），因為它決定產物與 runtime 是否可互換。

明確的 monitor opcode 仍然拒絕。`release` 不接手模擬鎖，也不能拿清空 `mons` 取代解鎖。任何 monitor cleanup 的既有契約由原路徑完成之後才歸還 Frame。

### 2.6 ThreadLocal 與 loader 卸載

使用 `ThreadLocal<WeakReference<FrameArena>>`。ThreadLocal 的 value 必須真的是 JDK 的 `java.lang.ref.WeakReference`，不得再包一層由 payload loader 定義的 holder class；否則即使 reference 指向 arena 是弱的，holder 的 Class 仍會留住整個 loader。

acquire 取得 arena 之後，由 active Frame 與 stub 的 JVM local 強持有到 release 為止，GC 不得回收仍存活的 lease。arena 若記錄 owner thread，只用不會延長該 thread 生命週期的身分檢查，且不儲存 caller、Pool 或 Lookup。

depth 歸零時所有參照資料清乾淨，arena 只透過弱快取保留。停用 arena 時呼叫 `ThreadLocal.remove()` 清除 entry，不留空殼。

這個方案容許 GC 回收 idle arena，因此「暖機後零額外配置」只對仍存活的 arena、穩定 shape 與指定量測區間成立。GC 後的重建成本必須另列 cold cost 並同時回報，不得只挑沒有 GC 的區間量測。

不得一面要求 child loader 可卸載，一面用長命 thread 的強 ThreadLocal value 永久保留 child-defined 的 Frame。若要更強的保留能力，另用已證明可卸載的 parent runtime 或 JDK-only buffer 設計，並另立 ADR。

### 2.7 Runtime ABI 與 feature mask

P2 新增結構化的 runtime ABI 與 feature mask，至少綁定：Frame layout、Pool 介面、typed opcode 與 operand layout、adapter descriptor、arena clear policy、生成器版本。

版本存在於產物 manifest 與 pool metadata，stub 在取得 context 或呼叫 run 之前可驗證。每個新 program 執行前核對。以下情況必須明確拒絕，不得降級執行：

- 未知的 ABI major。
- 缺少必要 feature。
- 同名但來自不同 loader 的 `Frame`。
- 混用舊 Pool 與新 VM。

相同 seed 不表示不同 ABI 可以混用。若宣稱新 runtime 可承接舊 Pool，必須有明確的 adapter 與測試；不得拿 `NoSuchMethodError` 當相容性策略。

### 2.8 adapter 與 bridge 生命週期

typed site 的 adapter descriptor 固定為 `(L<renamed-Frame>;)V`，`renamed-Frame` 是 Renamer 實際輸出的內部名。VM 取得精確相同 MethodType 的 handle，以 `invokeExact(frame)` 執行。

Frame 不得靜態視為 `Object`，void 不得寫成 `Object` 回傳。不使用 `asSpreader`、`invokeWithArguments`，不配置新的 `Object[]`。descriptor 錯配必須在測試中失敗，不得改成 `invoke` 掩蓋。

一般 class caller 的 adapter 為 `private static synthetic`。介面 caller 沿用既有合格 interface helper 的 `PUBLIC | STATIC | SYNTHETIC` 形狀，保留正確的 InterfaceMethodref 並使用原 caller 的 Lookup；新增 public synthetic member 的可見性要列入 profile 與 receipt，指定政策不允許時該 typed 子能力拒絕或明列沿用合格 legacy，不得搬到另一個 helper class 假裝 caller 身分相同。

adapter 的所有參數與結果都在該次 Frame 內，不得存放共享 entry 的 scratch 或 args。cache 以每 Pool identity 與 codeId 的 ProgramState 持有 immutable BridgeSpec；v1 可用 `AtomicReferenceArray` 發佈完整的 AdapterEntry。

第一次 miss 可在鎖外建立候選 metadata 與 handle，再以 CAS 發佈。重複解析只允許不執行使用者副作用的工作。執行 adapter、target clinit、callback 或任何 Java invocation 時不得持有 Context 或全域 cache 鎖。失敗不得發佈半成品；v1 只快取成功的 adapter，不快取 target 每次拋出的 Throwable。

新的 cache 不使用全域 `Map<String, Class>` 或 `Map<String, MethodHandle>`，也不以 WeakHashMap 的弱鍵當免責，因為 value → Lookup／Class／Pool → key 的回路仍可能留住 loader。

### 2.9 integrity tick

若隨 Context 重構 integrity tick，先在實作前固定：每 program 首用檢查一次，之後的 entry 間隔、併發計數方式與實測成本。第一版可用 per-program `AtomicLong`，先量 contention。

不得刪掉既有的 streamSum 檢查，不得以 no-check mode 當正式加速結果，也不得以非同步的資料競態換取較快的數字。這只保留並明確化既有檢查，不宣稱解決任意執行中 patch；完整格式與時間窗仍屬 P7。

## 3. 驗收分母

功能驗收沿用 P1 已建立的完整分母，不得縮小：

- P1 建立的 41 個 fixture differential corpus。P2-T1 另加 5 個 arena 邊界 fixture，P2 的分母因此是 46 個，41 個是它的子集。
- 三個模式：`vm`、`native`、`vm-native`。
- 兩個 JDK：17 與 8（JDK 8 以 `replay-differential.py` 從凍結 manifest 重播）。
- 逐模式分列 executionMatch、expectedReject、notSelected、infrastructureFailure。

P2 另加自己的分母，三者不得互相替代：

- method strict selection coverage。
- site typed coverage（requested／typed／legacy／refused，逐 site 記 reason）。
- policy backend coverage。

§2.3 的三個預算值是待 prototype 確認的保留預算。要調整必須先以 prototype 量測並記錄理由，不得在看到失敗之後回改門檻。

## 4. 回滾

frame、invoke、field 三個模式可獨立停用，這是止損的最小單位。操作回滾使用成套的工具、JAR／DLL、ABI、policy 與 manifest，不能只換 `VM.class` 或 `Frame.class`。

程式碼依相依順序 revert：先停用新模式並還原生成器與 runtime 的成套 API，再處理 typed field／invoke、site schema、stub、arena；具體順序以實際 commit DAG 為準。測試與失敗案例保留。

release policy 不允許的 fallback 必須拒絕，不得用裸 Java 方法應急冒充原保護。

## 5. 本 ADR 不涵蓋

- stub 位元組的產生方式與 StackMapTable：見 [ADR-006](ADR-006-asm-tree-stub-generation.md)。
- 效能門檻與啟用判準：屬 P2-T9，需同批 8 組配對量測與正式統計。
- P7 的實際防護強度：未執行攻測，`passed` 只表示這套固定測試未突破門檻。
- caller-sensitive API 的支援擴充：v1 保留現行的 CALLER_SENSITIVE 拒絕，擴充須另立 ADR 並附雙 loader／Lookup corpus。
- `last-release-good` 與 promotion：未建立。功能合格不等於 release 合格。

## 6. Superseding decision：arena 生命週期保留 Java（2026-10-22）

來源為 `7d2d7d8` 的 T3 失敗與凍結工具 `05631d0d`。以相同 Zig 0.15.2、windows-x64、`-O1` 編譯原失敗 run 的 `jnic_interp.c`，`fnj_exec` prologue 配置 12,488 B，另 push 八個 8 B 暫存器；連同 return address，每次 entry 至少 12,560 B，尚未包含 JNI／Java bridge。組合語言保存在 `.evidence/native-optimize/p2-t3-stack-cost-20261022/jnic_interp.s`。原 trace 的 `Frames.acquire → arena → peek` 三層 interpreter 同時存活，因此只算這三次 entry 就增加至少 37,680 B 的瞬間 stack 高水位。這不是每層遞迴都永久累加三次 acquire：helper 返回後會退棧。fresh 的 `Frame.<init>` 只配置兩個陣列，initializer 不參與 Native 自動選取，因此沒有對應的三層 interpreter entry；其 JVM 成本尚未逐位元組量測。

採用 T3 §8 的方向一。在 `arena` 模式，注入的 `Frames`、`FrameArena` 整個類別保留 Java，涵蓋 acquire／release／clear／spill／disable，避免生命週期路徑再繞進固定大 stack 的 C interpreter。邊界以 runtime origin 對應改名後的精確 class identity，不能用 payload 類別名稱猜測。fresh 模式保留既有選取。

每個原本可轉換的方法在 `autoRuntimeMethods` 列出 `JAVA_ONLY_FRAME_LIFECYCLE`；initializer 等原本不合格的方法維持 `INELIGIBLE_MEMBER`。明確要求 Native 的方法若命中邊界，必須以相同 capability code 拒絕，不能自動降級。此檢查位於 NativeSemantics 改寫與候選產物寫入之前。業務方法的明確 VM／Native 選取及既有 strict policy 不變；partial vm-native 的 runtime Native 方法數須重新量測，不沿用 46。

驗收要求為原 arena 46 × 3、JDK 8 重播與版本化 oracle、邊界方法逐項 report／Java Code 保留，以及明確選取邊界的拒絕負例。預設仍是 fresh；這項決策不宣稱效能通過、完整 Native VM 或 promotion-ready。回滾須連同選取邊界與其證據一起處理，不能恢復失敗組態後仍沿用 arena 的功能資格。

## 7. Superseding finding：固定 Native reference table 仍超出 stack 預算（2026-10-22）

§6 的 Java-only 邊界與 focused 成功並不足以建立完整資格。`3ac4bfd6` 的兩個完整 46 × 3 run 都在 `arena-recursion-depth` 的 vm-native cell 失敗，位置為 `unwind(64) → VM.run → Pool.code(Native Method)`；當時 `descend64` 與 `mutual64` 都已完成。這次保留兩個失敗 run，不能把它們換成 focused 成功或先前的 fresh 成功紀錄。

除生命周期 helper 的瞬間高水位外，所有 Native 呼叫都配置固定 reference table。原容量為 `FNJ_MAX_SLOTS * 3 + 2 = 770` 個 handle；stack 與 locals 各最多 256 個 slot，sweep 完成後最多只可能保留 512 個不同的 owned handle。參數及 class/string cache handles 是借用的，不屬於這張 owned table。每個 bytecode 最多產生兩個 owned handle（包括 `new` 的 class/object 及 exceptional dispatch），sweep 只在 bytecode 邊界發生，維持 callback、引數及 Throwable 的暫存根。

將 sweep 門檻設為 `2 * FNJ_MAX_SLOTS + 2 = 514`，保留原有兩個 overflow-headroom slot，實際 table 容量為 516。滿載 sweep 後仍有至少兩個位置可供下一個 bytecode 使用，且門檻前一格再新增兩個 handle 也不越界。x64 table 空間從 6160 B 降為 4128 B，每層省 2032 B；實際 compiler prologue 另行量測。不改 operand/local slot 上限、不移至 heap、不刪 root、不在 bytecode 中途掃描，也不提高 fixture stack。

驗收新增直接呼叫正式 `fnj_sweep`／`FNJ_OWN` 的 C 合約：512 個同時存活的 handle、門檻前一格加兩個暫存根、反覆回收、不同 alias handle、primitive raw-bit 保守保留及借用根不得被刪除。再跑 JNI reference-roots、遞迴、雙 JDK focused 與全矩陣。§6 的 Java-only v1 邊界仍保留；本次不宣稱它單獨修好了整個 stack 問題。

## 8. Superseding decision：以宣告尺寸配置 C operand／local arrays（2026-10-22）

§7 的小 reference table 原型通過 66,319 項 C 檢查，舊表也在同一測試中因 stack budget 明確失敗；原型來源、exe 與報告均保留於 `.evidence/native-optimize/native-reference-check-9gwlic7c/`、`native-reference-check-sifvb07_/`。但降低 sweep 門檻會讓高 live-set 方法更頻繁掃描，效能尚未量測，因此不將這個原型當成正式修正。

正式方案保留原 reference table 與 sweep 門檻，將固定 256-slot operand／local arrays 改為依 `md.maxStack`／`md.maxLocals` 的有界 C11 VLA，零尺寸各配置一格，並維持整段零初始化。兩個尺寸須先驗證在 0～256 內；無效 metadata 在 VLA 配置前回報 InternalError。Native pass 在 NativeSemantics lowering 後再次執行 BytecodeGuard，原本就驗證實際 body 的 stack／local 界線；不改已接受的方法上限。

小 stub／getter 可省去約 4 KiB 的固定 slot 空間；最大合法 shape 仍保有原容量。JNI roots 的容量、sweep 時點與頻率都不改。以正式 `fnj_exec` 執行 tiny／最大／無效 shape，實測 Native activation 的 stack 範圍；metadata 放在另一個 translation unit，避免測試把 interpreter 特化成 void return 而消掉陣列。另保留 §7 的 root alias／借用根／滿載合約，但不沿用小表的容量宣稱。實際 prologue／動態空間與雙 JDK 遞迴仍須以新凍結工具驗證。

## 9. T7 integrity entry 契約（2026-10-27）

採用每個 caller Context／實際 Pool／codeId 的獨立計數。ProgramState 在發佈前核對 program checksum，使並行首用不會略過初始驗證；之後以 AtomicLong 計算 entry，每累計 64 次 entry 再檢查 streamSum。驗證失敗不得發佈 ProgramState 或執行該次 invocation，不快取使用者 Throwable；計數溢位仍以低 6 位維持固定間隔。release 不執行 integrity 工作。

Pool accessor、adapter 解析與使用者執行均在 Context 鎖外；鎖只保護完整 cache entry 的查找與發佈。Context 仍由原 caller 的 ClassValue 擁有，快取不改成全域 loader map，不新增永久強 ThreadLocal。typed field 使用獨立 feature 位元與 opcode，沿用 site layout 1 及精確 `(Frame)V` descriptor。

本次先開發程式及驗收入口，不執行測試或效能量測；AtomicLong contention、卸載、併發與偵測間隔仍待驗證，不據此宣稱功能或防護通過。
