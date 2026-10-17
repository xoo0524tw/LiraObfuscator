# ADR-006：stub 改用 ASM tree 產生

> 本 ADR 固定 P2 stub 位元組的產生方式與它必須守住的既有契約。arena 與 bridge 生命週期見 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md)，兩者可獨立 revert。目前進度以 [PROGRESS](../PROGRESS.md) 為準。

日期：2026-10-18。狀態：採用，P2-T3 已實作，見 §6。

2026-10-18 修訂：§3 的完整分母由 41 fixture 改為 46，跟隨 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md) §3 與 P2-T1（`93cf463a3b68def284a3cde393e1a049527ddc76`）新增的 5 個 arena 邊界 fixture。分母成長，不是縮小。

2026-10-18 修訂：新增 §6，記錄實作期間固定下來的六項細化、一項與 §2.5 原文的刻意偏離、三個由 §3 要求的單元測試找出的既有原始碼缺陷，以及 A6 legacy 等價證明的有效範圍。§6 是實作紀錄，不改寫 §1～§5 的決策文字；兩者衝突時以 §6 為準並在此說明理由。

2026-10-18 修訂：新增 §6.11，記錄 seed 還必須帶 `BootstrapMethods` 這條 JVMS 4.7.23 的條件性要求。它是實作期間唯一一個由 gradle `check` 而非 §3 的單元測試抓到的缺陷，原因正是那套測試的 corpus 是合成的，這個教訓與缺陷本身同樣值得留。

## 1. 要解決的問題

P2 的 stub 必須在每一條離開路徑上歸還 Frame，這需要 catch-all handler，因此 stub 不再是直線程式碼。而現有產生器的整個前提就是直線：`vmtool/Asm.java:8-9` 明寫「Everything emitted is branch-free, so no StackMapTable is ever needed」。

`VmRewriter.replaceWithStub` 在 `:474-478` 建一個全新的 `ClassFile.CodeAttr`，`maxStack` 硬編碼為 8（`:475`），`exceptions` 與巢狀 attributes 都是空的，然後 `m.code = code`（`:478`）。`ClassWriter.writeAttrs`（`classfile/ClassWriter.java:52-63`）只要看到 method 有 `code`，就用 `serializeCode`（`:65-74`）從 model 重新序列化整個 Code attribute，包括 `exceptions`（`:70`）與巢狀 attributes（`:72`）。

所以現在的行為是：原方法的 StackMapTable、LineNumberTable、LocalVariableTable 在 stub 化時被靜默丟棄。對直線 stub 這是安全的，因為沒有分支就不需要 frame。對有 handler 的 stub 這不成立，缺 StackMapTable 會在 `-Xverify:all` 下直接驗證失敗。

手寫 frame 不是不能做，這個 stub 只有一個 handler 進入點，需要的是一個 `same_locals_1_stack_item_frame`（delta 超過 63 時用 extended form 247）。但手寫等於把 JVMS 4.7.4 的 offset 計算、delta 編碼與 verification type info 自己重刻一遍，而專案裡已經有一個經過驗證的實作。

## 2. 決策

**stub 的控制流、stack-map frames 與 maxStack 由 ASM tree 產生，`org.objectweb.asm.tree.MethodNode` 是 stub 的唯一來源。**

`asm-tree:9.8` 與 `asm-analysis:9.8` 已經是 `facet-native` 的 `implementation` 相依，但目前只用於 Java 17 的驗證端，只有 `classfile/BytecodeGuard.java` 與 `rewrite/NativeSemantics.java` 兩處引用。從 P2 開始它們也用於生成。版本與 SHA-256 已在 [ADR-013](ADR-013-bytecode-verification-tools.md) 固定，不另引入新版本。

`vmtool/Asm.java` 只從 **stub 產生**這條路退休。`CodePoolGen` 的直線 body、`VmRewriter` 其他仍為直線的 helper（`:335`、`:390`、`:550`、`:716`）不受影響，因為它們的前提仍然成立。

### 2.1 產生流程

1. 以 ASM tree API 建立 stub 的 `MethodNode`：明確的 `LabelNode`、`TryCatchBlockNode`（catch type 為 `java/lang/Throwable`）、區域變數與指令。
2. 用 `ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS)` 把該 MethodNode 寫進一個只含這個方法的 donor class。
3. 用既有的 `ClassReader.parse` 解析 donor bytes，取出它的 `CodeAttr`，此時 `maxStack`、`maxLocals`、`code`、`exceptions` 與 ASM 算出的 `StackMapTable` 巢狀 attribute 都是正確的。
4. 以 §2.2 的 remapper 把 donor 的 CP index 換成目標 class CP-seeded pool 的 index。
5. 把 remap 後的 `CodeAttr` 指派給 `m.code`，並在 `VmRewriter.java:223` 的 `result.stubs.put(identity, target.code.code.clone())` 記錄**實際指派出去的那份位元組**。

### 2.2 CP remap 是本 ADR 最高風險的新組件

donor class 有自己的 constant pool，index 與目標 class 的 CP-seeded pool 不同。remapper 要改寫三處：

- code bytes 中帶 CP index 的 operand：`ldc`、`ldc_w`、`ldc2_w`、`getfield`、`putfield`、`getstatic`、`putstatic`、`invokevirtual`、`invokespecial`、`invokestatic`、`invokeinterface`、`checkcast`、`instanceof`、`new`、`anewarray`、`multianewarray`。
- `Code.exceptions` 每筆的 `catchType`（`ClassWriter.java:70`）。
- `StackMapTable` 巢狀 attribute 內 `verification_type_info` 的 `Object_variable_info`（tag 7）與 `Uninitialized_variable_info`（tag 8）的 cp_index。

remapper 需要一張 JVM 指令長度與 operand 表才能正確走過 code bytes。這張表必須：

- 以白名單限制可出現的 opcode。stub 的指令集是已知且小的，遇到表外 opcode 直接失敗，不猜長度。
- 對 `wide`、`tableswitch`、`lookupswitch` 的變長編碼有明確處理或明確拒絕。
- 每個被 remap 的 index 都要在目標 pool 建立對應 entry，沿用既有的 `cf.addUtf8`／`cpClass`／`cpFieldRef`／`cpMethodRef`／`addConstant`，不另建一套 pool 邏輯。

### 2.3 CP seed 與未修改方法

原 `ClassReader.parse(data)`（`VmRewriter.java:127`）的輸出繼續作為 writer 的 CP seed。既有 CP index 與未修改方法的 `Code` 及 opaque attributes 必須原樣存活。`ClassWriter.write(cf)`（`:229`）的路徑不變。

不得整類交給 ASM 重寫，也不得整類重新計算 frames。那會改掉未修改方法的位元組，連帶破壞 exact-byte receipt 與既有 CP index。

### 2.4 receipt 契約

`contract/ConversionReport.java:151` 的檢查是

```java
if (!(natives.contains(resolved) && isNative)
        && (m.code == null || !Arrays.equals(m.code.code, vm.stubs.get(resolved))))
    throw new IllegalStateException("VM stub mismatch: " + resolved);
```

保法是讓 `vm.stubs` 記錄實際指派給 `m.code` 的那份位元組，也就是 remap 之後、序列化之前的 code bytes，不是 ASM 尚未 remap 的 donor 輸出，也不是 model 的其他表示。同一份 bytes 也繼續餵給 `stubSha256` 與 `codeId`。

### 2.5 hierarchy provider

`COMPUTE_FRAMES` 會讓 `ClassWriter` 呼叫 `getCommonSuperClass`。預設實作對兩個型別都 `Class.forName`，這在本專案是不可接受的：

- 它會在轉換期初始化 payload 類別，違反「static 目標的 clinit 留到原操作應執行的時點」。
- optional dependency 的型別在轉換期可能根本不可解析，預設實作會拋 `ClassNotFoundException` 並把合法的 optional 語意變成轉換失敗。

必須覆寫 `getCommonSuperClass`，提供一個受控、不初始化、保留 optional 語意的 hierarchy provider：只讀已載入的 metadata 與工具端既有的 declaring-aware 決策，未知 metadata 一律失敗，不得回傳 `java/lang/Object` 讓非法程式通過。

這個 stub 的 frame 實際上只需要 `Frame`、結果 local 的型別與 `Throwable`，所以 provider 需要處理的型別對是有限且可列舉的。若某條路徑真的需要不可得的 common superclass，該 site 退回合格 legacy 路徑並逐 site 記 reason，不猜。

### 2.6 handler 的受保護區域

受保護區域從**成功 acquire 並 `astore` Frame 之後**開始，涵蓋：參數填入、Lookup 與 Context 取得、`VM.run`、回傳值讀取、必要的 cast。

正常路徑的 `release` 與 handler 內的 `release` 都放在該區域**之外**，避免 cleanup 自己再被自己的 handler 捕捉而 double release。acquire 本身也在區域之外，因此 acquire 失敗時 handler 不會讀一個未初始化的 Frame local。

### 2.7 結果 local

每種返回 descriptor 都先把結果存進 JVM local，再 `release`，再 return：

| 返回型別 | local slot 數 |
| --- | --- |
| `Z`／`B`／`C`／`S`／`I` | 1 |
| `F` | 1 |
| `J`／`D` | 2 |
| reference（`L…;`／`[…`） | 1 |
| `void` | 0 |

`Throwable` 用獨立 local。reference 結果與 Throwable 都不得在 `release` 清空 `Frame.ret`／`r` 之後才讀，否則正要返回的物件會失根。

`maxLocals` 由 ASM 計算，不再沿用 `frameSlot + 1`。

### 2.8 保留的非 Code metadata

原 descriptor、access flags、`ACC_SYNCHRONIZED`、`Exceptions`、annotations 與其他非 Code metadata 全部保留。instance 方法的 `this` 與 category-2 參數照 JVM slot 規則配置，不得把 VM register index 當 JVM local index。

原始 Code 的 handler 與 debug PC 資訊不得誤套在新 stub 上。來源映射另外保留於 receipt。

## 3. 驗收

以下每一項都要有實際測試，文件提醒不算通過。

- **round-trip 斷言**：產物經既有 `ClassReader.parse` 重新解析後，stub 方法的 `Code.exceptions` 有一筆 catch-all handler，且 `StackMapTable` 巢狀 attribute 存在；未修改方法的 code bytes hash 與輸入相同。
- **CP 完整性**：remap 後的每個 index 都指向目標 pool 內語意相符的 entry；donor pool 的 entry 不得殘留在目標 pool。
- **雙 JDK 驗證**：`-Xverify:all` 在 JDK 8 與 17 都通過。
- **bytecode inspection**：handler 範圍、release 位置、結果 local 的 slot 數與型別逐項核對。
- **完整分母**：[ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md) §3 的 46 fixture × 3 模式 × 雙 JDK，逐模式分列。
- **receipt tamper 負例**：竄改 stub bytes 或 codeId 必須被 `ConversionReport` 抓到。

remapper 的白名單與指令長度表要有獨立的單元測試，涵蓋每個支援的 opcode、`wide` 前綴、以及表外 opcode 的拒絕路徑。

## 4. 回滾

本 ADR 的實作集中在 stub 產生路徑，可單獨 revert 回直線 emitter，前提是 arena 的 release 同時退回「不需要 handler」的形式（例如把 release 放在直線尾端並接受例外路徑不歸還 Frame 的已知限制）。兩個 ADR 的 commit 必須分開，讓這條回滾路真的存在。

不得以 `reset --hard`、`clean -fdx`、覆寫 tag 或刪除失敗 evidence 作為 rollback。

## 5. 本 ADR 不涵蓋

- typed invoke／field adapter 的 body 產生：adapter 也是 ASM tree 產物，但其 descriptor、access flags 與 site 身分契約在 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md) §2.8 與 P2 計畫 §6～§7。
- `CodePoolGen` 的直線 body：前提未變，不改。
- P7 的實際防護強度：未執行攻測。

## 6. 實作記錄與修訂（2026-10-18）

§1～§5 是決策文字，原樣保留。本節記錄 P2-T3 實作時固定下來的細化、一項刻意偏離、以及新測試找出的既有缺陷。實作落在 `vmtool/StubEmitter.java`、`vmtool/StubHierarchy.java`、`vmtool/CodeRemapper.java`，`VmRewriter.replaceWithStub`（`:408-409`）只剩對 `StubEmitter.emit` 的委派。

### 6.1 §2.3 細化：donor 由目標 pool 的逐字複製來 seed

§2.3 只說目標 class 的 pool 是 writer 的 CP seed，沒說 donor 怎麼取得那個 pool。實作是 `writeDonor`（`StubEmitter.java:448-467`）另建一個 `ClassFile`，`seedCf.cp.addAll(cf.cp)` 逐 index 複製，連 long／double 的 gap slot 一起複製，`thisClass` 與 `superClass` 都指向目標自己既有的 entry，再用既有 `ClassWriter.write` 序列化，把位元組交給 `org.objectweb.asm.ClassReader` 與 `new StubHierarchy(cr, COMPUTE_FRAMES)`。

這條路的後果比原文強。ASM 的 `SymbolTable` 會保留被複製進來的 index，所以一個已 seed 的常數在 donor 裡的 index 就是它在目標 pool 裡的 index。seed 邊界以下的 remap 是恆等映射，`ldc` 也永遠不需要因為 index 超過 255 而放寬成 `ldc_w`，因為放寬會位移後續每一個 PC。`CodeRemapper.remap(cf, donorCf, seedCount, code)` 拿 `seedCount` 當邊界，`mapIndex` 的 by-content 路徑（`:166`）因此只服務 donor 自己附加的常數，而 §6.1 下面那條斷言保證附加數為零，所以它在轉換路徑上不會執行。by-content 路徑本身有獨立單元測試，不是死碼，只是不在這條路上。

`emit` 在 `writeDonor` 之後立刻比對 `donor.cpCount != seedCount`（`:133-142`），不等就拋 `IllegalStateException`，訊息用 `CodeRemapper.describe` 逐一列出 ASM 附加了哪些常數。這是本 ADR 對「CP 完整性」的主要保障形式：不做事後比對，而是讓任何未 seed 的常數在轉換當下就變成失敗。

### 6.2 §2.5 的刻意偏離：fail-closed tripwire，不是 provider，也沒有逐 site fallback

§2.5 要求一個會回答的 hierarchy provider，並規定無法取得 common superclass 的 site 退回合格 legacy 路徑。實作兩者都沒有。`StubHierarchy.getCommonSuperClass` 只做兩件事：遞增計數器，然後拋例外並在訊息裡點名兩個型別。它永不回傳。

理由是這個查詢不會發生。stub 每一個 label 都只有一個前驅：handler label 只由隱式例外邊到達，join label 只由那一條 `goto` 到達，其餘指令都不分支。沒有 merge 就不會要求 common superclass。`HandlerFrameProbe` 直接量過，arena 形狀配 long 結果、區域外指派的 Frame local 與 handler 內的 Throwable local，產出兩個 StackMapTable entry 與零次 `getCommonSuperClass`。`StubEmitterCheck` 對 12 個 descriptor 形狀 × 2 種 frame mode 全部斷言 `hierarchyQueries == 0`，把那次量測從一次性觀察變成持續成立的性質。P2-T3 的 46 fixture 遷移驅動也記下 232 個方法、464 個 arena 形狀、零次查詢。

不實作 fallback 是刻意的。有 fallback 就有兩條路要各自驗證，而這條路永遠不會被走到，等於要求一套無法測試的死碼。改成靜默 fallback 更糟，形狀變化正是需要重新推論的信號，吞掉它就吞掉了那個信號。§2.5 對 `Class.forName` 與回傳 `java/lang/Object` 的兩條禁令仍然嚴格成立，成立的方式是這個 override 根本沒有回傳路徑。

### 6.3 `MethodNode.accept` 會自己 finalize

`MethodNode.accept(MethodVisitor)` 恰好呼叫一次 `visitMaxs` 與一次 `visitEnd`。`COMPUTE_FRAMES` 的 StackMapTable 是在 `visitMaxs` 裡面算出來的，所以再呼叫一次 `cw.visitMaxs(...)` 或 `mn.accept(cw)` 會讓 frame 偏移量重複累加。第一版這麼做，得到 5 個 StackMapTable entry 而不是 2 個，接著在序列化時拋 `ArrayIndexOutOfBoundsException: Index 65536`。

正確寫法是 `accept` 之後只補 `cw.visitEnd()`（`StubEmitter.java:464-467`），因為 `toByteArray` 需要 class 層級的結束事件，而 `accept` 只驅動到 method 層級。這一行旁邊留了註解說明為什麼不能重複。

### 6.4 §2.2 細化：seed 的範圍是 frame 會點名的常數，不只是指令會點名的

§2.2 列的 remap 目標是 code bytes 的 operand、`Code.exceptions` 的 `catchType`，以及 `verification_type_info` 的 tag 7 與 tag 8。這份清單對 remapper 是完備的，但對 seeding 不完備。

handler entry 的 frame 要列出區域進入點上所有活著的 local 型別，而參數也是 local。reference 型別的參數在 frame 裡是一個 tag 7 `Object_variable_info`，帶一個 Class constant 的 cp_index，而沒有任何指令點名那個型別。四個含 reference 參數的形狀因此在零成長斷言上失敗，直到 `seed` 加了 `for (String t : refParamTypes(vm.desc)) cls(cf, t)`（`:207-209`）。

規則要這樣記：seed 必須涵蓋 ASM 的 frame 計算會引用的每一個常數，指令清單只是其中一部分。tag 8 `Uninitialized_variable_info` 帶的是 bytecode offset 而非 cp_index，`new` 的 Class constant 已由指令本身涵蓋，所以這一類不需要額外 seed。

### 6.5 §2.8 點名的最高風險點不需要改 `ClassWriter`

§2.8 與 §1 都指出 `ClassWriter.serializeCode` 會從 model 重新序列化 Code attribute，擔心 stub 化路徑把 `exceptions` 與巢狀 attributes 覆寫掉。讀完 `classfile/ClassWriter.java:65-74` 之後確認這個擔心不成立：`serializeCode` 本來就寫 `c.exceptions`（`:70`）與 `c.attributes`（`:72`）。丟棄發生在舊的 `replaceWithStub` 建了一個空的 `CodeAttr`，不是發生在 writer。改用 ASM 之後 `StubEmitter` 交出的 `CodeAttr` 本身帶 handler 與 StackMapTable，`ClassWriter` 一行都不用改。

`StubEmitterCheck.roundTrip` 把這條釘住。它造的 target class 除了 stub 還有一個旁觀方法，Code 裡有自己的 `RuntimeException` handler、一份合法 `LineNumberTable`、一個未知的 `FacetOpaque` attribute，method 上另有一個非 Code 的 `Deprecated` attribute。write 再 parse 之後，旁觀方法的 code bytes、maxStack、maxLocals、handler 表與全部 attributes 逐位元組相同；stub 的 handler catch type 以名稱而非 index 比對，因為 seeding 會位移 index。

### 6.6 §2.7 的 `maxStack` 與 `maxLocals` 由兩條獨立路徑核對

§2.7 說 `maxLocals` 由 ASM 計算。實作不止於接受 ASM 的數字。`StubEmitterCheck` 另寫了一個 fixed-point operand-stack 模擬器 `simulateMaxStack`，從 `CodeRemapper.walk` 的完整解碼建 pc 對映表，`depth[0] = 0`，每個 handler entry 設 `depth[handlerPc] = 1`，逐指令取 `max(depthBefore, depthBefore - pop + push)`，沿 fallthrough 與分支目標傳播，然後斷言結果等於 `code.maxStack`。pop／push 用 range-based 表填，型別轉換另列 `CONV_SRC`／`CONV_TGT` 兩行，因為 0x85～0x93 的來源與目標寬度不規則。

`maxLocals` 依 mode 分兩式。ARENA 是 `frameSlot + resultWidth + 2`，多出的兩格是 Frame local 與 Throwable local；FRESH 沒有 handler，也直接把結果從 frame 上返回而不先存 local，所以是 `frameSlot + 1`。§2.7 的結果 local 表格只適用於 ARENA，這一點原文沒有區分。FRESH 另有一條負向斷言，確認它沒有把結果存進 local。

### 6.7 §3 的 legacy 等價證明是遷移期證據

§3 要求 46 fixture × 3 模式 × 雙 JDK 的完整分母，而 A6 那一項的原文含意是 FRESH 模式的產物要與舊直線 emitter 逐位元組相同。這項證明只在遷移當下有意義，因為它比的對象是已被這次 commit 刪掉的 `replaceWithStub` 舊碼。

證據存在 `.evidence/native-optimize/p2-t3-migration-20261018/`，`drive.log` 的 SHA-256 是 `887c10f4e388101457aafc8f4f1f9662c640d232e6925cc31aa5478116367b34`，同目錄的 `SHA256SUMS` 涵蓋驅動器、執行腳本與選取清單，五個檔案 `sha256sum -c` 全 OK。內容是 46 fixture、51 個被驅動 class、232 個被驅動方法、解碼 frame 數 FRESH 0 與 ARENA 464、零個缺 `plain.jar` 的 fixture、9 個工具端拒絕（都是既有的 monitor／method-handle／caller-sensitive 政策）、0 個失敗。

這份記錄不得被引用為常設測試。常設的等價證據是 `fresh` 模式的差分矩陣，它更強，因為它真的執行產物而不是只比位元組。

### 6.8 新單元測試找出的既有原始碼缺陷

§3 要求 remapper 的白名單與指令長度表有獨立單元測試。寫那些測試的過程找出三個已在追蹤來源裡的缺陷，全部與本次 stub 改動無關，但都在 remap 路徑上。

`CodeRemapper.Insn.branchTarget()` 對 `goto_w` 用 `pc + o1` 讀無號高位，實際要的是 `pc + ((o1 << 16) | o2)` 的有號 32 位偏移。`CodeRemapper.walk` 對 `invokeinterface` 永不設定 `o2`，因為 `CP2` 分支短路了後面的長度層疊，第一個修正嘗試因此是完全的 no-op，是靠同一則失敗訊息逐字重複才診斷出來的。`ClassFile.addConstant` 在第一次插入 LONG／DOUBLE 時回傳保留的 gap slot，而它的 dedup 路徑回傳常數自己的 index，兩條路對同一個值給出不同答案。

第三項的可達性要說清楚。`grep` 顯示 `Asm.pushLong`、`pushLongBits`、`ldc2`、`pushFloat` 沒有任何外部呼叫者，所以 P1 的綠矩陣與這個缺陷不矛盾，它在 P1 是潛伏的。但 `CodeRemapper.mapIndex:183` 會走到 `addConstant`，所以從 P2 開始它不是潛伏的。修法是把 gap slot 的附加移到 index 取好之後，並留註解說明兩條路必須一致。`ClassFile.addConstant` 的修正是一個可獨立識別的行為變更，依 `01-Git-and-Delivery.md` 自成一個 commit，不與 stub 改動混在一起。

`CodeRemapper` 本身另補兩處防禦。`need(...)` 在讀 operand 前檢查剩餘長度，截斷輸入現在給出可診斷的訊息而非 `ArrayIndexOutOfBoundsException`。`remapStackMap` 拒絕 frame type 128～246，JVMS 4.7.4 未指派這段，猜長度會讓整個 attribute 的走訪失去同步。`wide`（0xC4）也被明確拒絕而非支援，理由寫在訊息裡：`VmRewriter.java:297` 以 `maxLocals > 200` 拒絕方法，而參數佔據 slot 0 到 `frameSlot - 1`，所以 `frameSlot ≤ 200`，ARENA 的 `frameSlot + resultWidth + 2` 上界是 204。256 這個 `wide` 的存在理由在此不可達。

### 6.9 測試與 gradle 接線

`CodeRemapperCheck` 700 個斷言，涵蓋全部 256 個 opcode 的長度與白名單歸屬、12 個具名政策拒絕、StackMapTable frame 走訪與 cp 轉換。`StubEmitterCheck` 1351 個斷言，12 個 descriptor 形狀 × 2 種 frame mode，含 slot 算術的獨立重算、CP 完整性、handler 幾何、disassembly 內容核對與 §6.5 的 round-trip。`StubEmitterCheck` 另有一道 `coverageFloor`，任何一個返回 kind、static／instance、reference 參數、category-2 參數、陣列返回或 synthetic lookup bridge 從 corpus 掉出去就直接失敗，防止日後縮小 corpus 而斷言數照樣綠。

兩個 task 已接進 `check`：`facet-native/build.gradle` 的 `verifyCodeRemapper` 與 `verifyStubEmitter`，都 `dependsOn testClasses` 並跑在 `sourceSets.test.runtimeClasspath`。

斷言能失敗這件事用 mutation 驗過，兩次突變都在驗完之後還原並以 `diff -q` 確認位元組相同。把 `il.add(tryStart)` 從 Frame `astore` 之後移到 `acquire` 之前，得到 `static-void/ARENA region opens after the frame store (startPc 8 > store at 11): expected true`。把正常出口的 `release` 移進受保護區域，得到 `static-void/ARENA release at pc 29 is outside the protected region [12,38): expected true`。兩者分別對應 §2.6 的兩條規定。

### 6.10 CLI

`--vm-frame-mode fresh|arena`，預設 `fresh`，只在 VM 模式下可用（`Main.java:47-50`）。詞彙解析放在 `StubEmitter.FrameMode.fromOption`，不放在 `Main`，這樣拒絕訊息與實際接受的集合不會漂移；空字串、大寫、以及 `reuse`／`none` 這類貌似合理的同義詞都被拒絕，訊息要求 fresh 或 arena。選定的 mode 會印在 `[facet-vm] virtualized …` 那行（`:83`），讓每份證據都記錄它跑的是哪種形狀。

`fresh` 是 P1 的行為，`arena` 才啟用 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md) 的 Frame 重用。預設留在 `fresh` 符合 P2 計畫 §16 對 frame／invoke／field 三者可獨立停用的要求。

### 6.11 seed 還必須帶 BootstrapMethods，這一條是 gradle 抓到的

§6.1 的 seed 只複製 constant pool，§6.4 把它擴及 frame 會點名的 Class constant。兩者都漏了一件事：複製 pool 會讓某些 class 層級 attribute 從「可有可無」變成「必須存在」。

JVMS 4.7.23 規定 pool 裡只要有 `CONSTANT_InvokeDynamic_info` 或 `CONSTANT_Dynamic_info`，class 就必須帶 `BootstrapMethods`。ASM 的 `ClassReader` 在建構子裡執行這條：它掃 pool 時把 `hasBootstrapMethods` 設為真（`ClassReader.java:231`、`:236`），然後在 `:275-276` 呼叫 `readBootstrapMethodsAttribute`，該方法走過 class attributes 找 `BootstrapMethods`，找不到就在 `:3511` 拋一個沒有任何訊息的 `IllegalArgumentException`。

所以 seed 少了那個 attribute，`writeDonor` 就在一個本身完全合法的目標 class 上炸掉。觸發條件不是邊角：INVOKEDYNAMIC 的拒絕是在 eligibility 階段以方法為單位做的，lambda 的 site 留在 pool 裡，同一個 class 的另一個方法照樣可以轉換。契約 corpus 的 `report.Subject` 正是這個形狀，`ok()` 轉換而 `dynamic()` 以 INVOKEDYNAMIC 拒絕，轉換 `ok()` 時 receipt 記 `status: failed`、`failureType: java.lang.IllegalArgumentException`、`convertedCount: 0`。

修法是 `writeDonor` 在序列化 seed 之前把目標 class 上名為 `BootstrapMethods` 的 attribute 原樣加進去，只加這一個。4.7.23 這條「pool 有 X 則 attribute 必須存在」的方向性要求只有它有，`NestHost`、`NestMembers`、`InnerClasses`、`PermittedSubclasses` 都只要求它們引用的 Class entry 存在，而那些 entry 隨 pool 一起複製過來了。

這條值得單獨記，因為它是本 ADR 實作期間唯一一個由 gradle `check` 抓到、而不是由 §3 要求的單元測試抓到的缺陷，而原因正是 §3 那套測試的 corpus 是合成的：12 個 descriptor 形狀全部建在沒有 invokedynamic 的目標 class 上。`StubEmitterCheck` 因此補了 `bootstrapMethodsMustSurviveSeeding()`，它的 `Target` 帶一個正確的 `LambdaMetafactory.metafactory` bootstrap entry（兩個 `REF_invokeStatic` MethodHandle、samMethodType 與 instantiatedMethodType 兩個 MethodType、一個 InvokeDynamic site、`num_bootstrap_arguments` 為 3），讓 ASM 真的走過那一筆而不是只跨過去。修正前它以與產品完全相同的堆疊失敗。

規則要這樣記：seed 的範圍不止是常數，還包括被複製的 pool 變成合法的必要條件。任何日後新增的 pool 複製都要重問一次這個問題。

另有一處已知的不一致被記錄而非修好。ASM 寫回的 donor 帶完整複製過來的 pool 卻沒有 `BootstrapMethods`，因為沒有任何 `visitAttribute` 呼叫，所以 donor 位元組本身不滿足 4.7.23。這是安全的：`emit` 只把那份位元組交給專案自己的 `ClassReader.parse`（`StubEmitter.java:132`），它不做這個檢查，而 donor 從來不進入產品。若日後有任何路徑用 ASM 讀 donor，必須先在 `writeDonor` 重新發出該 attribute。
