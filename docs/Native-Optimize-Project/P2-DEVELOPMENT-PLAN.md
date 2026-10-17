# P2 開發計畫：Frame 重用與型別化橋接

日期：2026-10-17。狀態：in progress，五項入口條件於 2026-10-18 全部成立，實作尚未開始。本檔供後續工作模型直接拆分實作，補充 [03 Java VM runtime](03-Java-VM-Runtime.md) 與 [08 roadmap](08-Roadmap-and-Tasks.md) 的 P2。本文新增的類別、API、CLI、report 欄位與 task 名稱均是待實作設計，不能當成目前已存在的能力。已固定的契約以 [ADR-005](adr/ADR-005-frame-arena-and-bridge-lifecycle.md) 與 [ADR-006](adr/ADR-006-asm-tree-stub-generation.md) 為準，兩者與本檔衝突時以 ADR 為準。

## 1. 目標、範圍與開工條件

P2 要消除 Java VM 呼叫邊界的重複配置與 primitive 裝箱，保住 P1 已建立的 Java 語意、政策、精確選取及產物保全。交付包含可重入 FrameArena、stub 的必經清理、typed invoke／field adapters，以及現有 context 的安全快取與相容性契約。P3 可沿用這些生命週期及 bridge 契約。

P2 不實作原生 register ISA、不導入 SSA／全套 IR、不重做 P7 加密封裝，也不承諾所有方法立刻達到 15／25 ns。`vm-native` 仍是部分 Java VM runtime 再 Native 化的既有路徑，不能改名成新的原生 VM。

本計畫可先完成設計與契約討論。修改 P2 產品程式、測試框架或建置前，必須完成以下入口檢查。五項於 2026-10-18 全部成立：第 1～3 項的逐項證據在 [P1 收尾 index](P1-CLOSEOUT-INDEX-2026-10-18.json)，第 4～5 項在分支 `codex/native-optimize-project-p2` 上以純文件 commit 完成。

1. 先讀 [P0／P1 歸檔](P0-P1-REVIEW-ARCHIVE.md)、[目前進度](PROGRESS.md)、PROGRESS 與 [Git 規範](01-Git-and-Delivery.md)。**已成立**：P1 為 function-verified，不再是 partial；A1～A4 的限定通過沒有被當成整階段完成，整階段另以 41 fixture × 3 模式矩陣驗收。
2. **已成立**：從乾淨來源重建工具。`p1BaseSource` = `c2bd8313fe40c0ff34c4ca940f703d428450eec6`，`p1BaseToolSha256` = `153693d905851d67e04da8d4477870dd4ed9c25e50e58414f53cc15a8433a61b`，jar 內 provenance 的 `dirtyStatus` 為空字串。完整三模式 41 fixture（123 列：95 execution match、14 expected reject、14 not selected、0 incomplete selection）、JDK 8 重播、產品轉換、ProtectedLaunch 啟動 smoke 與 retention 均已補齊，evidence manifest 在 `.evidence/native-optimize/p1-closeout-20261017/`。`07f6b21` 的分組提交偏差以 `a6f0cac`／`df597d1`／`c2bd831` 前進修正，未改寫已推送歷史。受審工具 `2c59c9ac` 建於 dirty tree（其 report.json 記 `source.head` 為 `16c76a2`），已被取代，只作歷史記錄。
3. P1 的指定語意、能力／政策及證據契約通過後才開始相依 P2 實作。效能或 P7 防護尚未達標可維持 experimental，不能阻止功能已合格的 P2 研發，也不能藉此宣稱 release 合格。**目前狀態**：語意與政策已合格；效能未重測、P7 防護未評估，兩者都不是 P2 開工的阻礙，但 P2 不得宣稱 release 合格。
4. 在乾淨、驗證過的 P1 commit 上，先建立獨立分支 `codex/native-optimize-project-p2`。**已成立**：分支於 2026-10-18 以 `git switch -c codex/native-optimize-project-p2 0f77e81` 建立，建立前已確認本地與 origin 都沒有同名分支，未使用 `switch -C`。tag `native-opt/p1-function-verified-2026-10-18` 打在 `c2bd831`，因為那是實際被驗證的建置來源；分支 base 是收尾 commit `0f77e81`，兩者不必同點。
5. 在 P2 第一個實作 commit 前建立 `adr/ADR-005-frame-arena-and-bridge-lifecycle.md`，固定本檔提出的 arena 保留上限、ThreadLocal 策略、ABI／能力範圍與驗收分母。**已成立**：[ADR-005](adr/ADR-005-frame-arena-and-bridge-lifecycle.md) 以純文件 commit `e00c595` 提交；[ADR-006](adr/ADR-006-asm-tree-stub-generation.md) 另以 `a600f20` 提交，固定 stub 改以 ASM tree 產生，它與 arena 的風險獨立，所以分開成檔以便單獨 revert。兩份 ADR 引用的行號與程式碼事實已逐項對照 `0f77e81` 的樹確認。數值若需調整，先以 prototype 測量並記錄理由，不在看到失敗後回改門檻。

## 2. 已核對的目前程式碼

設計依據為 `07f6b21`，A1～A4 修復已包含在內。2026-10-18 於 `c2bd831` 重新確認：`git diff --name-status 07f6b21 c2bd831` 的非刪除項只有 `.gitignore` 與五份文件，`facet-native/src`、`benchmark/src`、`scripts`、`differential` 零變更，所以下表的現有行為仍然成立。以下是現有行為，不把早期設計文字當作現在的缺陷。

| 位置 | 現有行為 | P2 修改責任 |
| --- | --- | --- |
| [Frame.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/Frame.java) | 每個 Frame 建立 long[] w、Object[] r；primitive 回傳已有 retW，reference 用 ret，另有 returned／monitor state | 重用儲存空間、重設／清除與 lease 身分；維持 raw bits 回傳 |
| [VmRewriter.replaceWithStub](../../facet-native/src/main/java/net/allenpixel/vmtool/VmRewriter.java) | 每次 new Frame；參數直接寫 w／r，入口已避免裝箱；直線返回，沒有 arena finally | 改 acquire／try／result local／release；重建 Code、handler 與 StackMapTable |
| [VM.run](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java) | 以 caller ClassValue 找 Context；INVOKE 建 Object[]，由 asSpreader handle 呼叫；primitive field 經 Object | 保留解譯控制流程，增加 typed site dispatch，移除已支援 site 的額外配置 |
| [Context.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/Context.java) | 已有 caller Lookup；依實際 Pool 身分與 codeId 複製並快取常數列 | 延伸每 program／site 的不可變解析 entry，不重做成全域字串 cache |
| [Pool.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/Pool.java)、[CodePoolGen.java](../../facet-native/src/main/java/net/allenpixel/vmtool/CodePoolGen.java) | Pool 提供 program／pcMap／handlers／checksum；install$ 目前只是觸發 pool 的 clinit | 增加版本、shape、adapter metadata；bootstrap 不解析所有外部目標 |
| [Lifter.java](../../facet-native/src/main/java/net/allenpixel/vmtool/Lifter.java)、[VmMethod.java](../../facet-native/src/main/java/net/allenpixel/vmtool/VmMethod.java) | 已有 program、opcodeWords、pcMap、paramMap；bridge metadata 仍有 String[] | 建立具名 BridgePlan／CallSiteId，保住原始引用、PC 與政策，避免再擴充魔術索引 |
| [Renamer.java](../../facet-native/src/main/java/net/allenpixel/vmtool/Renamer.java)、VmRewriter.runtimeClasses | Renamer 明列 Isa／Pool／Frame／VM／Context；runtimeClasses 掃注入資源並檢查必要類別 | 新 runtime 類別及 inner classes 一起改名、注入、版本核對 |
| [BytecodeGuard.java](../../facet-native/src/main/java/net/allenpixel/nativetool/classfile/BytecodeGuard.java)、[NativeSemantics.java](../../facet-native/src/main/java/net/allenpixel/nativetool/rewrite/NativeSemantics.java) | 原始與 candidate 驗證、receiver 分析及 JVM 語意 helpers 已有多輪修正 | 不重新引入全 caller 反射列舉、hidden subtype cast 或 optional eager resolution |
| [Main.java](../../facet-native/src/main/java/net/allenpixel/nativetool/Main.java)、[JarRewriter.java](../../facet-native/src/main/java/net/allenpixel/nativetool/rewrite/JarRewriter.java) | VM 先轉換，再視設定執行 Native；具 policy／report 與 candidate 交易流程 | 解析新選項，報告實際路徑與拒絕；維持失敗不覆蓋 output |

目前 Context 的隔離已存在；[03](03-Java-VM-Runtime.md) 描述「全域 pool／字串 class cache」的段落是原始重構動機，不是本次現況。P2 以此表與開工時程式碼為準。

## 3. 預定架構與不變條件

```text
原 caller 的 JVM stub（保留 synchronized／原 descriptor）
  → runtime.acquire(shape) → 該執行緒、該深度的 Frame
  → 填參數 → VM.run(codeId, frame, pool, originalLookup)
      → 原解譯器控制流程／pcMap／exception handlers
      → typed site：從 caller Context 取得 (Frame)void 的 adapter handle
          → 原 caller 內的 static adapter（class caller 預設 private）
          → 讀 w／r，以原 opcode 或既有合格 JVM helper 執行單一操作
          → 成功後寫回目的 register
  → 結果先存 JVM local → release(frame) → typed return
  → 任一 Throwable：release(frame) → 拋出同一個 Throwable
```

以下不變條件適用所有消融模式。

- 同時存活的 invocation 使用不同 Frame；Frame 不跨執行緒共用，release 嚴格 LIFO。
- frame／scratch 不擁有 Pool、Lookup、Class、MethodHandle 或使用者 Throwable 的跨呼叫快取；解析資料由 Context 擁有。
- supported method 的 virtual dispatch、special／private、volatile、初始化與例外順序，與原 plain 呼叫一致。
- 不將 critical 控制流程搬回完整 Java body；adapter 僅處理單一已宣告的 JVM 互動。policy 不允許的後端仍拒絕。
- 失敗保留有效 output；不省略 checksum、coverage、candidate verifier 或已固定的 capability gate。

## 4. FrameArena 與 lease 的實作

### 4.1 建議 API 與資料

新增 runtime `FrameArena`，可用無狀態 `Frames` facade 提供 stub 的靜態入口；命名在 ADR-005 固定。v1 不另配置每次 invocation 的 Lease 物件，讓 Frame 本身攜帶必要的 active／owner／depth／generation 資訊。

```java
// 待實作介面示意；實際 descriptor 須納入 runtime ABI。
Frame acquire(int wordCount, int referenceCount, int clearPolicy);
void release(Frame frame);
```

acquire 使用的 shape 必須由已驗證的 program metadata 取得，涵蓋 paramMap、excReg、正常／handler register 與 typed adapter input／destination。驗證所有 index 與 w／r 家族、負值及容量乘加溢位，不能從原 maxLocals 猜 VM register 數。損壞的 shape／site metadata 必須在執行前拒絕，不讓它變成 ArrayIndexOutOfBoundsException 或配置巨型陣列。

arena 依 depth 保留 Frame，形狀只包含 register 容量與清除政策，不按方法 Class／Pool 作 key。Frame 既有陣列可保留 final：容量不足時，先配置替代 Frame，成功後再替換該 idle depth 的 cache slot。不要為省一次配置而搬動仍在使用的外層 Frame。

acquire 的順序為檢查輸入及乘加溢位、選取容量／保留策略、完成所需配置、重設 state，最後才提交 active stack／depth。任一配置失敗不得留下半個 lease；測 OOME 注入後，既有外層 invocation 仍可清理。release 正常路徑不得配置、解析類別、呼叫使用者程式或執行 integrity work。

### 4.2 cache 限制與深度

ADR-005 的初始建議值如下，屬待 prototype 確認的保留預算，不是執行支援上限。

| 預算 | 初始建議 | 超出時 |
| --- | --- | --- |
| 每執行緒 cached depth | 16 | 深層使用獨立 spill Frame，返回後不保留 |
| 每個 cached Frame slot payload | 64 KiB | 超大 shape 使用一次性 Frame，不擠掉全部小型熱點 cache |
| 每執行緒 cached slot payload 合計 | 1 MiB | 以固定 LIFO／容量規則退還 idle slot；不能保留無上界的大陣列 |

slot payload 以 `8 * wordCapacity + 8 * referenceCapacity` 保守計帳，另報實測 JVM layout／陣列與物件 overhead；不能把它宣稱成精確 live heap 上限。所有運算先用 long 檢查。cache depth 上限不等於合法遞迴深度上限，不能在第 17 層任意改拋新例外。原本可執行的深度仍走 spill，直到 JVM 本身或明列資源政策的限制。

### 4.3 ThreadLocal 與 loader 卸載

第一版建議使用 `ThreadLocal<WeakReference<FrameArena>>`。ThreadLocal 的 value 必須真的是 JDK `WeakReference`，不能再包一層由 payload loader 定義的 holder；否則即使 reference 指向 arena 是弱的，holder 的 Class 仍可能留住整個 loader。

acquire 取得 arena 後，由 active Frame／stub local 強持有至 release；GC 不得回收仍存活的 lease。arena 如需記錄 owner thread，用不會額外延長 thread 生命週期的身分檢查；不儲存 caller／Pool／Lookup。depth 歸零時所有參照資料清乾淨，arena 只透過弱快取保留，或明確 remove。禁用 arena 時也清除其 ThreadLocal entry。

這個方案容許 GC 回收 idle arena，所以「暖機後零額外配置」只對仍存活的 arena、穩定 shape 與指定量測區間成立；GC 後重建另列 cold cost。不能一面要求 child loader 可卸載，一面用長命 thread 的強 ThreadLocal value 永久保存 child-defined Frame。若要更強的保留能力，另用已證明可卸載的 parent runtime／JDK-only buffer 設計與 ADR，不直接改成強快取。

[ThreadLocal 官方文件](https://docs.oracle.com/javase/8/docs/api/java/lang/ThreadLocal.html) 說明資料與執行緒生命週期及 remove；這裡的弱快取與 loader 邊界是本計畫的工程選擇，仍須用長命 thread pool 實測。

### 4.4 重設與清除

第一版保守保留 fresh Frame 的初值語意。進入前及返回後檢查 returned、ret、retW、monCount／mons 與新增 scratch／fault state。release 清空 r 的使用高水位、ret、monitor／scratch／exception references；primitive w 的使用範圍與 retW 清零。高水位覆蓋曾寫入的最大 shape，不只清目前較小方法的範圍。

v1 可直接按已驗證的 shape／高水位清理，避免每次 register 寫入增加 dirty-tracking barrier。限制單個 cached Frame 容量，避免每次清整個無上界巨型陣列。只有資料流驗證涵蓋正常及 handler 路徑後，才可另案省略非敏感 primitive 清零；P2 不假設未初始化 register 永遠不會讀。

reference result 先轉存 stub 的 JVM local，再 release；被清掉的 Frame.ret／r 不得令正要返回的物件失根。Throwable 同樣先保留 local，再清理，最後原樣重拋。Java 陣列覆寫只能提出可觀察的清除／retention 證據，不能宣稱 JVM／JIT 下的密碼級可靠零化。

明確 monitor opcode 仍拒絕；arena.release 不接手模擬鎖，也不能拿清空 mons 取代解鎖。任何 monitor cleanup 既有契約由原路徑完成後才歸還 Frame。

## 5. stub 的 finally 與 bytecode

現有 Asm 以直線 bytecode 為前提，不能只加幾個 op 然後沿用 maxStack=8／無 StackMapTable。第一版建議以 ASM tree 生成新的 stub MethodNode，明確建立 labels、catch-all handler、locals 與 stack-map frames，再嵌回原 class model。

推薦流程是以原 ClassReader 作為 writer 的 CP seed，保留既有 CP index 與未修改方法的 Code／opaque attributes；僅替換 stub 及新增 helpers。產物再由既有 ClassReader／ClassWriter round-trip，驗證 Code.exceptions 與 nested attributes 沒遺失。不要整類重新計算 frames 後無聲改掉既有 stub receipt 或不可得 optional hierarchy。

不直接使用預設 ClassWriter.getCommonSuperClass 去 Class.forName 全部型別。此 stub 的新 handler locals 主要是 Frame、結果與 Throwable，優先明確生成可證明的 frames；若使用 COMPUTE_FRAMES，必須有受控、不初始化且保留 optional 語意的 hierarchy provider。未知 metadata 不可偷用 Object 讓非法程式通過。驗證依 [JVMS StackMapTable](https://docs.oracle.com/javase/specs/jvms/se8/html/jvms-4.html#jvms-4.7.4)。

handler 的受保護區域從成功 acquire 並 astore Frame 之後開始，涵蓋參數填入、Lookup／Context 取得、VM 執行、回傳值讀取及必要 cast；正常 release 與 handler 的 release 均放在該區域之外，避免 cleanup 再被自己的 handler 捕捉而 double release。

每種返回 descriptor 都先存 local：I 類一格、J／D 兩格、F 一格、reference 一格、void 不需 result local；Throwable 使用獨立 local。保留原 descriptor、access flags、ACC_SYNCHRONIZED、Exceptions、annotations 與其他非 Code metadata。instance 的 this 與 category-2 參數照 JVM slot 規則配置，不能把 VM register index 當 JVM local index。原始 Code 的 handler／debug PC 資訊不得誤套在新 stub；來源映射另外保留於 receipt。

新增 helper 的 finally 不應遮蔽原始 target Throwable。正常 release 必須是經測試的無配置、無失敗路徑；重複／跨執行緒／非 LIFO release 屬明確 runtime 契約違反，測試必須能抓出，不能靜默吞掉。

## 6. BridgePlan 與 typed invoke

### 6.1 先固定轉換期的身分

新增具名的轉換期 `BridgePlan`／`CallSiteId`，只使用工具端 Java 17 API；注入 runtime 仍以 Java 8 編譯。不要讓新版 record／sealed class 等類別誤進 runtime。

每個 plan 至少保存下列欄位，並能由 receipt 追回原始輸入。

| 類別 | 必須保存 |
| --- | --- |
| 原始身分 | input class hash、owner／method／descriptor、original bytecode PC、穩定 siteId |
| 呼叫語意 | opcode、CP reference tag、invoke／field kind、symbolic owner／name／descriptor、已知 access flags |
| register | 每個 input 的 w／r index 與 kind、目的 register／void、原 exception site |
| 存取決策 | caller／loader domain、declaring metadata 的可得性、receiver 決策與依據、是否沿用 P1 合格 helper |
| 保護與產物 | policy ID/hash、允許 backend、adapter 身分、生成器／ABI 版本、產出 code hash、實際 typed 或 legacy 路徑及理由 |

不可變原始身分與最終生成名稱分開。siteId 在同一方法內唯一，runtime cache key 還必須包含 caller Context、實際 Pool、codeId 與 ABI，不能單靠 siteId／字串 owner。若 adapter 內嵌 register 編號，兩個同 target／descriptor 的不同 register 配置不能直接共用同一 body。

先為所有 site 決定名字，再以明確 constant／site 引用一次改寫，保留 R7 的 generated-reference marker。先建兩種 plan：LegacyPlan 與 TypedPlan，讓報告能解釋分流；不要同時重寫全部 legacy bridge。第一版不做跨 caller／跨 policy／跨 loader 的 adapter body 去重。

### 6.2 v1 選用原 caller 的 `(Frame)void` adapter

每個支援的 site 在原 caller class 生成 static synthetic adapter；一般 class caller 預設 private。方法 descriptor 固定為 `(L<renamed-Frame>;)V`；VM 取得精確相同 MethodType 的 handle，以 `invokeExact(frame)` 執行。Frame 不裝成 Object，不使用 asSpreader、invokeWithArguments 或新 Object[]。

adapter 內嵌該 site 的 input／destination registers，從 w／r 讀出對應 primitive／reference，以原 opcode 或 P1 已驗證的單操作 helper 呼叫原目標。結果在操作成功後才寫入 destination；void 不寫結果。呼叫拋出例外時，沿原 source PC 進入 VM 的既有 handler lookup，不在 adapter 先改寫目的值或包成 InvocationTargetException。

由於固定 descriptor 不包含外部參數／回傳類別，安裝 adapter 時不必為每個 target 建立完整 MethodType。外部 optional 型別的解析留在原操作實際執行時；優先包裝現有合格 erased／single-op helper，不憑空新增一組不同順序的 checkcast。不能因為 bridge 在原 caller 內，就直接假設所有 linkage／null／access 順序已等價。

介面 caller 另有 access flags／constant-pool 規則，不直接套一般 class 的 private 模板。第一版沿用現有合格 interface helper 的 `PUBLIC | STATIC | SYNTHETIC` 形狀，保留正確 InterfaceMethodref 並用原 caller Lookup；必須在 Java 8／17 實測。新增 public synthetic member 的可見性要列入 profile／receipt，若指定政策不允許，該 typed 子能力拒絕或明列沿用合格 legacy，不能搬到另一個 helper class 假裝 caller 身分相同。介面方法不能任意加 final／synchronized／native flags，相關規則見 [JVMS method flags](https://docs.oracle.com/javase/specs/jvms/se8/html/jvms-4.html#jvms-4.6)。

每 site 生成 adapter 會增加方法、CP 與 code size。生成前檢查 u2 計數、constant pool 與單方法 code_length 等 classfile 上限，加入大型多 site／名字碰撞負例。超限應有穩定 capability／capacity reason，strict 不產出成功 artifact；不能移動敏感操作到錯 caller 的 class 來規避限制。可分拆的是 pool metadata 初始化／查表方法，原 caller access-bound 操作仍遵守原邊界。

新增 typed opcode 或版本化等價 site dispatch，初版可用 `TYPED_OP siteId` 表示整個單操作呼叫。必須同步更新 Isa、Lifter、opcodeWords／permutation、VmEncoder、instruction length、pcMap、handlerVpc、checksum 與損壞 stream 拒絕。每個 typed op 映射到原操作 PC；bytecode offset、ASM instruction index 與 VM word offset 是三種不同座標，不能混用。

第一批先支援原政策允許、可精確保留的 primitive／reference virtual、interface、static 呼叫。special／private／super 優先沿用已驗證的 P1 helper 身分，通過專用 corpus 後加入。constructor／未初始化物件、invokedynamic、signature-polymorphic 與新增 caller-sensitive 支援不混入這批；保留現有可用 legacy 路徑及拒絕規則，逐 site 報告。

[MethodHandle 官方文件](https://docs.oracle.com/javase/8/docs/api/java/lang/invoke/MethodHandle.html) 要求 invokeExact 的實際 descriptor 精確相符，包含參數與回傳型別。這裡唯一熱點呼叫形狀為 `(Frame)void`；若 helper 或生成碼將 frame 靜態視為 Object，或把 void 寫成 Object return，即應在測試中失敗，不准改成 invoke 來掩蓋錯配。

### 6.3 型別、access 與同步邊界

| 操作 | 必須維持的行為 |
| --- | --- |
| Z／B／C／S／I | descriptor 保留各自 kind，按原 JVM 操作處理窄化與回傳；不能以統一 Number.intValue 猜測 boolean／char |
| J／D | JVM operand/local 為 category-2，VM raw register 是一個 long；slot 數與參數數分開 |
| F／D | Float／Double raw bits 轉換，測 ±0、NaN、∞、subnormal；只要求規範保證的 NaN 行為 |
| invokevirtual／invokeinterface | receiver 的動態 dispatch 不變，不提前綁成宣告方法 body；保留 Methodref／InterfaceMethodref |
| invokespecial／private／super | adapter 位於合法 caller，保留原 special 目標；不能換成 virtual，不能一律 cast symbolic owner |
| protected／hidden receiver | 不能一律 cast caller、owner 或最精確資料流型別；沿用並擴測 P1 的 declaring-aware 決策、runtime package／loader 與可存取性 |
| static | 安裝表時不執行目標 clinit；初始化與失敗留到原操作應執行的時點 |
| synchronized target | 必須真正呼叫原 JVM 方法／stub，保留 flags 與 JVM monitor；即使 static／final／private 可直接解析，也禁止直接 body call |
| caller-sensitive | v1 保留現行 CALLER_SENSITIVE 拒絕；支援擴充須另 ADR 與雙 loader／Lookup corpus。原 caller class 的 helper 不自動證明所有 stack-sensitive API 等價 |
| 可見例外 | 重拋原 Throwable，保留使用者訊息與 side effects；不同 JDK 診斷只能事前分類，不准刪掉新 bridge 錯誤字串讓比較通過 |

## 7. Typed field 與記憶體模型

沿用同一 BridgePlan 與 `(Frame)void` adapter，分別生成 getfield／putfield／getstatic／putstatic。getter 直接寫入 w／r，setter 從對應 slot 讀 primitive／reference；primitive 不經 wrapper Object。boolean／byte／char／short 的欄位型別、long／double raw bits 與 null receiver 各自測試。

volatile 欄位仍由 JVM 真正的 field opcode 執行；不能換成普通 Java 陣列、Unsafe plain access 或額外快取欄位值。static field 由真正 declaring class／interface 的 JVM 規則初始化；不預先初始化 symbolic owner 或整張欄位表。

final field 只允許既有能力與合法原 opcode 的範圍，不能新增 setter 放寬 JVM 的寫入限制。putfield 的 value、receiver 與副作用順序照原程式；例如 null receiver 與 value 計算先拋 ArithmeticException 的案例，不能被新 checkcast／null check 改序。

先接 primitive instance get／put，再加 static、reference 與 volatile，每一批各有實際 corpus／吞吐測量。不要把 typed field 的 0 boxing 預期擴張成「任意使用者 target 零配置」。

## 8. Context、安全發佈與 integrity

保留既有 `ClassValue<AtomicReference<Context>>` 的 caller Class 擁有關係與原 Lookup。新增每 Pool identity／codeId 的 ProgramState，裡面有 immutable BridgeSpec 與 adapter cache；v1 可用 AtomicReferenceArray 發佈完整的 AdapterEntry。所有參數／結果都在該次 Frame，不存共享 entry 的 scratch／args。

第一次 miss 可在鎖外建立候選 metadata／handle，再 CAS 發佈；重複解析只允許不執行使用者副作用的工作。執行 adapter、target clinit、callback 或 Java invocation 時不得持有 Context／全域 cache 鎖，避免重入與跨 loader 死鎖。失敗不得發佈半成品，不快取 target 每次拋出的 Throwable。若快取 linkage failure，須先證明與 JVM CP 的 sticky failure 及可觀察例外一致；v1 寧可只快取成功 adapter。

新的 cache 不使用全域 `Map<String, Class/MethodHandle>`，也不以 WeakHashMap 的弱鍵當作免責：value→Lookup／Class／Pool→key 的回路仍可能留住 loader。Context 的 ClassValue 生命週期與 arena 的 ThreadLocal 是兩個問題，分別用共享 parent runtime＋多 child loader、長命 thread pool、reference queue 與 heap retention 驗證。

目前 integrity 用全域 tick 抽樣檢查 streamSum；P2 不刪掉檢查、不用 no-check mode 當正式加速結果。若隨 Context 重構 tick，先在 ADR 固定「每 program 首用及之後的 entry 間隔」、併發計數與成本。第一版可用 per-program AtomicLong，先量 contention；不能以非同步資料競態換取較快數字。這只保留／明確化既有檢查，不宣稱解決任意執行中 patch；完整格式與時間窗仍屬 P7。

## 9. Runtime ABI、注入與 Native 互通

P2 新增結構化 runtime ABI／feature mask，至少綁定 Frame layout、Pool 介面、typed opcode／operand layout、adapter descriptor、arena clear policy 與生成器版本。每個新 program 在執行前核對；未知 major、缺少必要 feature、同名但不同 loader 的 Frame、混用舊 Pool／新 VM 均須明確拒絕。相同 seed 不表示不同 ABI 可以混用。

版本存在於產物 manifest／pool metadata，stub 取得 context 或呼叫 run 前可驗證；legacy artifact 依原成套 runtime 執行。若宣稱新 runtime 可承接舊 Pool，必須有明確 adapter 與測試，不能藉 `NoSuchMethodError` 充當正式相容性策略。

同步修改 Renamer 的類別清單、inner-class 規則、runtimeClasses 必要資源檢查、Gradle compileLoader／processResources、CodePoolGen descriptor 與報告中的 renamed identity。注入類別仍 major 52；Java 17 的 BytecodeGuard 可使用較新 API，但新增 runtime 不可引用 privateLookupIn、VarHandle、record 等 Java 8 沒有的 API。

既有 `--vm-nativeize-runtime` 可能自動掃新增方法。含 invokeExact 的 dispatch、原 caller Lookup bridge、必要 JVM 語意 helpers 都要有明確 Java-only 邊界／能力拒絕；不得繞過 S9 把它們交給 C 反射入口。新增方法後重新量每方法 converted／refused／Java body，不沿用歷史 33／37／40 數字。

P2 不更動 NativeLoader 的同 loader／CodeSource／artifact precondition。完整 vm-native 回歸要確認 arena 的 try/finally 與新 typed bridge 在 Native pass 下沒有被漏轉、重複轉或失去 cleanup；不支援時在 candidate 發佈前精確拒絕，不能悄悄弱化原 policy。

## 10. 模式、報告與保護要求

建議新增兩組工具選項，以下名稱待實作，現在不能直接執行。

- Frame：`fresh`／`arena`。
- Invoke：`legacy`／`typed-auto`／`typed-required`；field 同樣分開選擇。

`typed-auto` 只對已驗證 site 用 typed，其餘保留已合格 legacy，並逐 site 記 reason；`typed-required` 遇到任何不支援 site 在發佈前失敗。method strict selection、site typed coverage、policy backend coverage 是三個分母，不能互相替代。v1 預設仍是原組態；改預設值留給另個通過門檻的 commit。

conversion report 至少增加 runtime ABI、frame mode、invoke／field mode、requested／typed／legacy／refused sites、site original PC、adapter body hash、receiver 決策、原始／實際 native 覆蓋與 fallback reason。來源 body、改寫後 method、單操作 helper 與完整業務控制流程分開記錄，不能把「有 bridge」當作「原方法未受保護」。

產物檢查必須確認原方法控制流程仍在指定 VM，敏感選取沒有因 typed 化流回完整 Java，policy hash／原始 input hash 不變，opcode mapping／checksum／helper hash 與實際產物配對。debug 不輸出 key、明文 program、敏感引數或完整映射；測試 counters 與 release 組態分開記身分。

即使效能更好，critical profile 要求 native-vm 時，Java typed bridge 或 partial vm-native 也不能冒充達成。防護契約通過、P7 實際攻測未執行、promotion blocked 可以同時成立。

## 11. 雷點與對應驗收

下表每列都要落到測試 ID、來源 selection 與 report；文件提醒本身不算通過。

| 雷點 | 常見錯法／後果 | 實作與驗收要求 |
| --- | --- | --- |
| 遞迴／Java callback 重入 | 每 thread 只放一個 Frame，覆寫外層 r／w／ret | 同方法、跨方法與跨 Pool 重入，外層哨兵／返回值／exception registers 不變 |
| callback 轉執行緒 | 把外層 Frame 或 arena 當共享 context 傳過去 | 子 thread 自行 acquire；跨 thread release 必拒絕；測 barrier 與並行回呼 |
| acquire 半途 OOME | 先 depth++ 再配置，之後永遠錯一層 | allocation fault injection 涵蓋新 arena、Frame、兩陣列及 active stack 成長，外層仍可 unwind |
| 返回值清太早 | release 後才讀 ret／retW，回傳 null／0 或失根 | 每種 return 先存 JVM local；reference／Throwable 在強制 GC 中仍存活 |
| 小 shape 接在大 shape 後 | 只清本次 rCount，舊引用留在後段 | 交替大小 shape，含只在 handler 寫入的 r，檢查高水位與 post-GC retained heap |
| 永久強 ThreadLocal | 空 Frame 的 Class 仍留住 child loader | 長命固定 thread pool 不退出，撤掉所有 payload roots 後仍可卸載 |
| 弱快取誤報零配置 | GC 後 arena 消失，測量只挑沒有 GC 的一段 | 同時報 warm stable 與 forced-GC 後重建，揭露 WeakReference 策略成本 |
| cache limit 變語意上限 | cache depth 16 就拒絕第 17 層合法遞迴 | cache 內／界外／深 spill 全測，容量上限只限制保留，不覆寫 active Frame |
| finally handler 範圍錯 | acquire 失敗使用未初始化 local，或 release 又被捕捉一次 | bytecode inspection＋雙 JDK -Xverify:all；正常與所有 Throwable 只 release 一次 |
| Code metadata／CP 重排 | ASM 全類重寫破壞 StackMap、opaque attributes 與 exact-byte receipt | seeded CP、未改方法 code hashes、exceptions／nested attrs round-trip 與 tamper negative |
| 介面 caller／產物容量 | 直接套 private class 模板、helper 數／CP／code_length 超限 | 沿用合格介面 flags／reference tag，雙 JDK 驗證；public helper 可見性列政策，超限精確拒絕 |
| ABI 或 runtime 改名漏檔 | 新 FrameArena／inner class 沒注入，或舊 Frame 混新 VM | 打包白名單、major 52、缺資源／錯版本／同名異 loader 負例，發佈前拒絕 |
| bridge 去重只看 descriptor | 不同 receiver／target／register／policy 共用錯 body | 同 descriptor 多 target、重複 register、真實 c$0／v$N／t$N、不同 seed 與超長 owner |
| protected／hidden subtype | 把 inferred type 直接放 CP，或所有 site cast caller | R9／R10／A1 原例、同套件非 subclass、跨套件、繼承 owner、null 與 argument error |
| optional descriptor | 安裝時列舉全部 methods，或為 target 建 MethodType | R6／A3 缺失 field／return／param／ctor signature；未用正常、實際用到才按 plain 失敗 |
| 介面身分／PC 座標遺失 | opcode 推 CP tag、LDC2_W／WIDE／switch 後 pcMap 錯位 | R8／A4；interface static／default super、wide locals、long／double LDC、branch merge 與 handler |
| invokeExact descriptor 錯 | Frame 寫成 Object、void 寫成 Object，改 invoke 暫時過關 | inspected bytecode 精確為 `(Frame)V`；錯 descriptor fixture 必失敗 |
| 同步被直接 body call 繞過 | static／final／private 被視為可無鎖直呼 | synchronized JVM stub flags、Thread.holdsLock、重入、Java 混合、正常／例外釋放 |
| 提早 clinit／錯 declaring owner | bootstrap 解析並初始化所有 targets；field 初始化 symbolic class | R3／R4、interface field、失敗 initializer 首次／再次使用與 trace |
| volatile／final／dispatch | 普通儲存取代 volatile，直接綁 base body，任意 final setter | 受控 publication／barrier、override／interface、合法及非法 field shape |
| cache entry 含 invocation state | 共享 args／scratch，或鎖內執行 user target | 同 site 多 thread／多 loader 首次解析競爭、callback 重入、故意阻塞 clinit |
| error handling 變弱 | catch Exception 漏 Error、包裝 Throwable、helper PC 對錯 handler | Throwable／Error／nested finally／catch order；原 Throwable 身分及 side-effect trace |
| vm-native 自動多轉或少轉 | 新 invokeExact 被 C 反射執行，或少轉卻沿用舊覆蓋率 | 每方法 converted／refused 清單、Java-only 邊界與 strict policy 負例 |
| 完整流程洩回 Java | 為速度生成整方法 Java adapter | adapter 單操作／code hash 靜態檢查、原始 body 缺失、critical policy 必拒絕弱後端 |
| false pass 再出現 | plain／variant 都缺依賴或沒走測試；reject 吃掉 tool crash | schema 3 completion、frozen deps、錯 main／吞錯／tamper／infra 故障全部非零 |
| 版本／測量換標籤 | dirty 工具算 clean、Native 化數不同仍直接比速度 | 每組 source／tool／JAR／DLL／selection／ABI／policy hash；只比同等覆蓋 |

## 12. 測試與資格矩陣

### 12.1 先建立 P2 邊界 corpus

新增正式 fixtures，不覆蓋 P1 失敗原件。每個 fixture 事先寫 completion contract、精確選取與 backend expectation；失敗縮減要保留 baseline 完成及同一產品錯誤，不能把缺 main／缺編譯器縮成反例。

| 測試群 | 最低案例 |
| --- | --- |
| arena lifecycle | primitive／reference／void return，使用者 Throwable／Error，遞迴深度 1／16／17／更深 spill，callback、巢狀 handler、交替大小 shape、clear policy |
| exceptional entry | acquire 各配置點故障、參數填入／context／bridge／result cast 失敗、不可重複 release，測試關閉故障後下一呼叫恢復正常 |
| references／unload | invocation 中強制 GC、回傳 alias、exception root；固定 thread pool 存活時釋放多個 child loader；共享 parent runtime 與獨立 runtime 各測 |
| typed calls | 所有 primitive kind／reference／array／void，mixed／wide params、null、override、interface、super／private、varargs 既有規則、使用者例外 |
| fields／synchronization | 四種 get／put、primitive／reference／volatile／final 範圍、static／instance synchronized、wait/notify 的已支援路徑與 monitor 拒絕 |
| legacy defects | 歸檔摘要中 S／F／R／A 各家族正式回歸；特別保留 hidden receiver、optional signatures、介面 tag、真實 bridge 暫名與 pcMap |
| runtime／artifact | wrong ABI／feature／Pool／Frame loader、缺注入類別、錯 adapter hash、損壞 site index、checksum／policy tamper、既有 output 不變 |
| infrastructure | 錯 main、空／錯依賴、有效 hash 但無完成事件、timeout／crash、converter 故障、舊 schema、基線失敗不得變 valid oracle |

資源／GC 類測試記錄 JDK、GC 條件、deadline、reference queue／loader 數量及 heap／程序記憶體。沒有觀察到足夠 GC 或測試未完成，標 inconclusive／失敗，不把沒有輸出當成功。診斷 assertions 可以讀 test-only counters；正式產物仍要以實際執行、weak roots 與記憶體證據驗收。

### 12.2 例行與里程碑分開

| 層級 | 範圍 | 結果要求 |
| --- | --- | --- |
| 每個 commit | 受影響 contracts、P2 focused fixtures、Java 17，另做 Java 8 的載入／返回／例外 smoke | 相關能力與 cleanup 全過；尚未完整驗收明列 implemented-unverified |
| 每個行為里程碑 | P1 全部 corpus（目前 41，之後只增不縮）＋P2 新案例；fresh-legacy 與 combined；宣告支援的 VM／Native／vm-native；Java 8／17 | 逐 identity 比 plain；execution／reject／skip／infra 分開，沒有未解釋 mismatch |
| P2 Java VM qualification | P2 邊界 corpus 的 8 組消融，兩 JDK、至少 10 個固定 diversification seed | 所有已宣告能力與政策通過；不能只對最快 seed 驗收 |
| Native 互通 qualification | Native 控制組＋legacy／combined vm-native 的受影響 P2 corpus；兩 JDK、至少 10 seed | 所有實際 Native／Java-only 身分與預期拒絕正確；不把未選取列算執行 |
| 長時／產品 | loader／thread pool／retention／memory-model，多 fresh JVM；同一 Tenacity inputs／selection 的 ProtectedLaunch 既有場景 | 目前工具證據，包含輸出、生命週期與必要產品觀察；未做完整 P10 明列範圍 |

8 組消融是 Frame fresh／arena × invoke legacy／typed × field legacy／typed。尚未完成的 typed 子能力不得先報 8 組全支援；用同一支援子集比較，逐列揭露 legacy fallback。

每批先建立 frozen payload／variants，再讓同一批 JAR／DLL 在雙 JDK 執行，避免一邊測另一邊重建。跨 JDK 的已知錯誤文字差異，依既有診斷分類或新增、版本化的 target-JDK plain oracle 處理；任何 harness 擴充獨立提交並有共同失敗負例。不得全面去除 Exception／Error 文字，也不得只因 variant 與壞 plain 相同就通過。

`-Xverify:all` 用於 bytecode／語意 qualification；`-Xcheck:jni` 用於 JNI 診斷，依既有規則分類 JDK 自身警告。這些診斷參數與正式吞吐組態分開記錄。

## 13. 效能證據與啟用門檻

### 13.1 正確分母與消融

A/B baseline 必須是 P2 開工時功能已驗證的 P1 工具，對同批 input、selection、policy、seed、fold／shuffle／compiler flags 建立的 `fresh + legacy invoke + legacy field`。10/15 的 66 個 Full points 僅保留歷史參考；它們不能替代目前 P1 工具的當次分母。

先量純進出 stub／算術、只 invoke、只 field、invoke＋field、例外／finally、遞迴／callback，再量既有 tiny／loop／invoke／array／strings／authorization／exceptions／immediates 與實際產品熱點。加入可控制的 callsite 數／多型程度／不同 shape／thread 數，確認大量 adapter 的 code size、JIT 編譯及 instruction cache 成本。原 target 的合法配置成本與 runtime 額外成本分開。

新的 mode 必須貫穿 build、exact verifier、allocation probe、startup main、summary 與 exporter，不能只在 CLI 加選項。所有 8 組都保持相同保護方法與可比較的 typed coverage；Native／vm-native runtime 覆蓋不同時另列成本，不能把少保護造成的加速歸給 arena。

### 13.2 配置與保留量

機制目標是：在已建立且仍存活的 arena、穩定 shape／深度下，額外 Frame／w／r 配置不再隨呼叫數線性增加；typed site 每次執行不建立引數 Object[] 或 primitive wrappers。冷解析、WeakReference／arena 被 GC 後重建、spill、大 shape 與使用者 target 配置另列，不能宣稱所有路徑零配置。

JMH GC profiler 與同執行緒 ThreadMXBean 交叉量測，保存 profiler 可用性、thread identity、raw allocated bytes 與操作數。計數器不可用或與 GC／heap 矛盾時標不採用；過去 20 個被排除的 allocation 值不拿來補新結果。debug allocation counters 作機制佐證，不取代 profiler，也不放進正式 throughput 組態。

長時測量記錄 cached slot payload、高水位、spill、Frame／array 建立次數、post-GC live heap 與程序 private bytes／working set。程序指標包含 JVM／JIT／OS，不聲稱只有 native heap。暖機穩態與強制 GC 後的 cold rebuild 各自繪表。

### 13.3 正式執行與判讀

沿用 [07 驗收規範](07-Verification-and-Benchmarks.md)：至少 3 forks、5×1s warmup＋5×1s measurement；以 fork 為獨立單位、保持 session／seed 配對，不把所有 iterations 當獨立樣本。效能至少 5 seed、平衡且保存 A/B 排程；固定 heap／GC／threads、電源／溫度／防毒設定。第二次獨立 session 重現才作啟用依據。

對事前指定的 arena／invoke／field 目標工作負載，啟用門檻為耗時點估計至少減少 20%，95% 比例區間支持改善方向；配置機制與 bounded retention 同時通過。其他工作負載退步超過 5% 觸發調查，先查 clearing、CAS contention、code size、JIT、cold linking 與分支；接受取捨須 ADR，不直接刪除不利樣本。

冷啟動／首次 arena／首次 adapter resolution 另外至少 10 個 fresh JVM，記錄 wall time 與階段時間；fresh JVM 不當成冷 OS。p95／p99 需 SampleTime 或產品延遲資料，不能從 fork 平均數推導。

功能通過、收益不足的能力可標 function-verified 並維持 opt-in；不阻止後續 P3，但不改 defaults。15／25 ns 與原生 VM 倍率仍是整體計畫目標，P2 不得以新口徑自行宣稱達成或放寬。P10 第二台機器與正式 promotion 要求保持，P2 單機結果不冒稱跨機穩定。

## 14. 實作任務、相依與 commit

每個 task 可以拆成「契約／反例 → 實作 → 證據」數個 commit。禁止一個 commit 同時重構全部 bridge、arena、ISA、policy 與 benchmark；每個可交付里程碑都要能建置並有對應回歸。

| 任務 | 相依與檔案責任 | 可交付結果／commit 建議 |
| --- | --- | --- |
| P2-T0 入口／ADR／基線 | 先關閉 P1 指定驗收；Git／ADR-005／PROGRESS／機讀 index | 乾淨 base、獨立 P2 branch、精確 baseline、fixture／預算／支援範圍；`docs(p2): pin baseline and lifecycle contracts` |
| P2-T1 邊界 corpus | T0；differential fixtures、contracts、必要 harness／report tests | 原例與新增 cleanup／ABI／unload 負例、completion contract；`test(vm): define arena and typed-site semantics` |
| P2-T2 arena | T1；Frame.java、新 FrameArena／Frames 及聚焦測試 | transactional acquire、弱 ThreadLocal、LIFO／spill／清理／上限；`perf(vm): add reentrant bounded frame arena` |
| P2-T3 stub cleanup | T2；VmRewriter.replaceWithStub、新 stub emitter、ClassFile round-trip tests | typed result local、catch-all release、frames／attributes；`feat(vm): release frames on every stub exit` |
| P2-T4 site metadata／ABI／cache 基礎 | T1；VmMethod／Lifter／CodePoolGen／Pool／Context／Renamer／Isa | BridgePlan、穩定身分、版本、lazy immutable adapter entry，保留 legacy；`refactor(vm): bind typed sites to caller and program` |
| P2-T5 typed invoke | T4；VM dispatch／caller adapter emitter／coverage | primitive＋reference invocation，精確 Frame invokeExact，special 逐批支援；`perf(vm): execute typed call-site adapters` |
| P2-T6 typed field | T5 的共用 adapter 契約；getter／setter emitter／VM | instance／static／volatile、原始錯誤順序；`perf(vm): add typed field adapters` |
| P2-T7 cache／unload／integrity 完整驗收 | T2～T6；Context／VM／新 runtime／GC／concurrency fixtures | 雙 loader、first-use races、thread-pool 卸載、counter 成本；`fix(vm): bound adapter and frame lifetimes` |
| P2-T8 工具鏈／Native／資格矩陣 | T3／T5／T6／T7；Main／report／Gradle／runtime packaging／Native selection | CLI、Java-only 邊界、wrong ABI 拒絕、完整三模式與雙 JDK；`test(p2): qualify packaged and nativeized runtimes` |
| P2-T9 效能與消融 | 功能已通過；benchmark／build-run／allocation／summary scripts | 同批 8 組、正式統計、冷啟動與 retention；`bench(p2): record paired frame and bridge costs` |
| P2-T10 收尾／回滾演練 | T8／T9；PROGRESS、P2 results／index／receipt／archive | 各維度狀態與精確 rollback；`docs(p2): publish scoped verification and rollback` |

T2／T3 與 T4 在責任上可獨立設計，但本計畫不要求啟動多代理；有多人接手時先固定檔案 ownership 與介面，相互保留修改，於整合前建立共同驗證點。開工模型不得為了平行而讓兩個工作者同時任意改 VmRewriter／VM／Isa。

每次使用具體路徑 stage，查看 `git diff --cached --stat`、`--check` 與完整 staged diff，才 commit。commit body 記 base／相依 commit、行為、實測命令、未驗範圍、evidence manifest 與 rollback。binary 一般保存在專案內 gitignored 的 `.evidence/native-optimize/`，版本控制內保存可讀 index／receipt；含未追蹤來源的證據另保存，不能只備份 git diff。

## 15. 執行指引與證據目錄

以下是現有可用的命令形式，須在 P2 分支與已完成的實作上執行；路徑占位值換成新的、不存在的輸出目錄。新增的 P2 CLI／task 要在實作完成後才寫成可直接執行的命令。

```powershell
. ./scripts/environment.ps1
Invoke-FacetGradle :facet-native:check --no-daemon --console=plain
python -X utf8 scripts/test-differential-harness.py
python -X utf8 scripts/differential-check.py --modes vm,native,vm-native --out <new-run>
python -X utf8 scripts/replay-differential.py --run <new-run> --java <java8.exe> --out <new-replay8>
```

實作 P2-T8 時把 P2 fast checks 接入正常 `:facet-native:check`；完整 qualification 另有可重跑入口。缺 JDK／compiler／DLL、基線未完成或 infrastructure 故障都必須非零，不能用 skip 補齊 full matrix。Zig cache 與防毒問題先查實際環境，不自行關閉防毒或覆寫產品；沿用使用者已設定的排除條件並記錄本次狀態。

每個 run 使用獨立目錄，建議 `.evidence/native-optimize/p2-<日期>-<source短碼>-<runId>/`。保存 tool／plain／variants／DLL、來源 tar／dirty patch／untracked source、selection／policy／ABI／profile、fixtures／harness／compiler hashes、JDK、命令／exit、raw stdout＋stderr、報告、GC／allocation 與效能原始資料。Zig cache 非必要，不先刪唯一證據以騰空間。`.evidence/` 不受版本控制，`git clean` 不得指向該樹，例行清理也不得把它當建置產物刪除。

結果至少包含以下鍵，名稱可依既有 schema 調整，但資訊不得省略。

```text
phase / task / baseSource / implementationSource / sourceClean
verificationSource / toolSha256 / artifactHashes / runtimeAbi
policyHash / selectionHash / fixtureManifestHash / seed / jdk / target
frameMode / invokeMode / fieldMode / typedSiteCoverage / nativeCoverage
implementationStatus / functionVerification / performance / protection / promotion
executionMatch / expectedReject / notSelected / infrastructureFailure
commandsAndExitCodes / rawEvidence / unresolved / rollbackSourceAndArtifacts
```

runtime／ABI／flags 最後再改一次就重新跑受影響資格及性能，不能沿用前一組工具報告。原始 failed／inconclusive 留存，新 run 不覆寫。檔案 hash 驗證與來源可重建、功能成功是三項不同證據。

## 16. 回滾與完成條件

以可單獨停用的 frame／invoke／field 模式止損，先保存失敗與對應產物。操作回滾使用成套工具、JAR／DLL、ABI、policy 與 manifest，不能只換 VM.class／Frame.class。release policy 不允許的 fallback 必須拒絕，不用裸 Java 方法應急冒充原保護。

程式碼依相依順序 revert：先停用新模式並還原生成器／runtime 成套 API，再處理 typed field／invoke、site schema、stub、arena；具體順序以實際 commit DAG 為準。測試與失敗案例保留。禁止以 reset --hard、clean -fdx、覆寫 tag 或刪失敗 evidence 作一般 rollback。

T10 至少演練一次由 candidate 切回已驗證 P1／P2 last-function-good 成套產物，跑 baseline 的 smoke、policy／output 與產品必要入口；記錄結果。last-function-good 不是 last-release-good，沒有 release 驗收就保持未建立。

| 維度 | 可標通過的條件 |
| --- | --- |
| implementation | 本檔宣告的子能力已實作、可 opt-in、report／capability 與實際支援一致；未支援有精確理由 |
| functionVerification | P1 原回歸與 P2 arena／typed／ABI／錯誤順序／雙 JDK／多 seed／Native 互通／產品必要路徑與 policy 均通過，沒有未處理 accepted-input 錯誤或漏選 |
| performance | 宣告 workload 的 paired 門檻、配置機制與 bounded retention 通過；收益、退步及不確定性公開 |
| protection | 至少政策／覆蓋／helper 可見範圍／既有 tamper 契約保持；P7 的實際抵抗評估沒跑就 not-evaluated，不能沿用 profile-contract 當實際強度 |
| promotion | 各指定組態所需效能、防護、產品與平台驗收全過才可另案調預設；本計畫不授權自動 push／merge／release |

P2 可以只先交付 function-verified 的 experimental 組態供 P3 使用；不能把它寫成所有欄位 completed。未實作的 typed constructor／caller-sensitive 新能力及原生 ISA 明列後續階段，不縮小已承諾 P1 能力讓新模式看似全綠。

## 17. 接手模型的起始任務

> 先讀 PROGRESS、P0-P1-REVIEW-ARCHIVE.md、P2-DEVELOPMENT-PLAN.md、01／03／07／08／09 及 AGENTS.md，核對當前 Git 與未提交來源。先完成 P1 剩餘資格與乾淨工具身分；未具備入口條件時繼續收尾，不把本文件當成 P1 完成證明。入口通過後，從實際已驗證 P1 commit 建立獨立 codex/native-optimize-project-p2 分支，固定 ADR-005 與 P2-T0／T1 契約，再逐 task 實作。每個里程碑保留反例、具體路徑 stage、檢查 staged diff、commit、凍結精確工具及雙 JDK 證據。優先保住重入／finally／loader／optional resolution／protected receiver／同步與政策；收益未證明維持 opt-in，不繞過 gate、不刪驗證、不改 defaults。收尾交付 results／index／receipt、未支援清單、回滾演練與可執行的下一步。

## 18. 本計畫的依據與限制

程式結構查詢使用 codebase-memory Tier 2，專案 `D-Allenpixel-ClientCenter-IdeaProjects-LiraObfuscator`，索引 generation `2026-10-17T09:25:29Z`。已查 Frame／Context／Pool／VM／VmRewriter／CodePoolGen 及相關符號；本次依賴的 12 個路徑 coverage 除 build.gradle 的 partial ranges 外沒有 recorded issue，該檔相關原始碼已直接閱讀。這是 best-effort 結構證據，不是全庫完整性證明。其餘具體生成與 Code attribute 行為另以來源核對。

本次只撰寫文件與整理索引，沒有開始 P2、修改 runtime／fixture／harness、執行新的功能矩陣或 benchmark。預算、API 與 task 名稱均為待實作契約；收益是要驗證的目標，不是已量得的結果。
