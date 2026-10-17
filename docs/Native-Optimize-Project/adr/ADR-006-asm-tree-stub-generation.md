# ADR-006：stub 改用 ASM tree 產生

> 本 ADR 固定 P2 stub 位元組的產生方式與它必須守住的既有契約。arena 與 bridge 生命週期見 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md)，兩者可獨立 revert。目前進度以 [PROGRESS](../PROGRESS.md) 為準。

日期：2026-10-18。狀態：採用，尚未實作。

2026-10-18 修訂：§3 的完整分母由 41 fixture 改為 46，跟隨 [ADR-005](ADR-005-frame-arena-and-bridge-lifecycle.md) §3 與 P2-T1（`93cf463a3b68def284a3cde393e1a049527ddc76`）新增的 5 個 arena 邊界 fixture。分母成長，不是縮小。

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
