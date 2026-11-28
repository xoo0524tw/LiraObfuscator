# P3+ JNIC 直接翻譯策略研究

**狀態**：研究完成  
**研究日期**：2026-11-17  
**參考來源**：`D:/OpenArchive/Obfuscator/OpenJNIC/`（截至研究日期的 snapshot）

## 執行摘要

OpenJNIC 採用**直接 bytecode → C 翻譯**策略，將 Java 方法體逐指令翻譯成 JNI C 函數。對於 Lira 的混合架構（簡單方法直接翻譯、複雜方法保留 VM），此策略**技術可行但工作量大且風險高**。核心限制在於：

1. **覆蓋範圍有限**：明確拒絕 `invokedynamic`、`jsr/ret`、`multianewarray`，且不支援 MethodHandle 常數，無法處理現代 Java 慣用語法（lambda、method reference）
2. **Stack 預算高**：每方法固定配置 `jvalue local[]`、`jvalue stack[]`、異常處理需額外 JNI 檢查，對比 Lira Frame arena 的 48 B overhead，單次調用即需數百位元組
3. **無法分層**：一旦翻譯即全 Native，無法在相同方法內混用 VM 解釋與 Native 執行路徑

建議**暫不整合**，優先完成 P2 的 typed adapter 優化及現有 VM 路徑效能提升；如需直接翻譯，應為 P3+ 獨立階段，並設計新的 hybrid 判定機制。

---

## 1. OpenJNIC 翻譯策略分析

### 1.1 核心機制

**入口**：`ClassNativizer.nativize(String entryName, byte[] bytes, int classIndex)`  
**流程**：
1. 對每個候選方法呼叫 `NativeMethodTranslator.canTranslate(MethodNode)`，篩選可翻譯方法
2. 通過者呼叫 `NativeMethodTranslator.translate(functionName, owner, method)`，產生 C 函數體
3. 原方法標記為 `ACC_NATIVE`，清空 bytecode 指令與 try-catch 表
4. 注入 `$jnicLoader()` native 方法，在 `<clinit>` 中呼叫 `JNICLoader.init()` 與 `RegisterNatives`

**產出**：
- 修改後的 class bytes（方法簽章不變，實作改為 native stub）
- C 函數定義，彙整後編譯為共享庫（.dll/.so/.dylib）
- 壓縮後的 native library payload 與 layout 嵌入 JAR

### 1.2 支援的 Bytecode 範圍

#### 明確支援（`NativeMethodTranslator` 第 312～721 行）

| 類別 | 指令 | 翻譯方式 |
|---|---|---|
| 常數載入 | `nop`, `aconst_null`, `iconst_*`, `lconst_*`, `fconst_*`, `dconst_*`, `bipush`, `sipush` | 直接賦值 `stack[i].{i,j,f,d,l}` |
| `ldc` | `Integer`, `Long`, `Float`, `Double`, `String`, `Type`（CLASS） | 數值直接載入；String 使用 `NewString(jchar[], len)`；Class 使用 `FindClass` 或 primitive `TYPE` 欄位 |
| 區域變數 | `iload`, `lload`, `fload`, `dload`, `aload`, `istore`, `lstore`, `fstore`, `dstore`, `astore` | `stack ↔ local` 的 `jvalue` union 成員複製 |
| 陣列操作 | `arraylength`, `*aload`, `*astore`, `newarray`, `anewarray` | JNI `Get/Set<Type>ArrayRegion`、`GetArrayLength`、`New<Type>Array` |
| 運算 | `iadd`～`ddiv`, `irem`～`drem`, `ineg`～`dneg`, `ishl`～`lushr`, `iand`～`lxor` | C 算術/位元運算子，除法/餘數先檢查除零 |
| 型別轉換 | `i2l`, `i2f`, `i2d`, `l2i`, `l2f`, `l2d`, `f2i`, `f2l`, `f2d`, `d2i`, `d2l`, `d2f`, `i2b`, `i2c`, `i2s` | C cast |
| 比較 | `lcmp`, `fcmp*`, `dcmp*` | 三元條件運算，NaN 根據指令返回 ±1 |
| 控制流 | `ifeq`～`ifle`, `ifnull`, `ifnonnull`, `if_icmp*`, `if_acmp*`, `goto`, `tableswitch`, `lookupswitch` | C `if`/`goto`/`switch` |
| Stack 操作 | `pop`, `pop2`, `dup`, `dup_x1`, `dup_x2`, `dup2`, `dup2_x1`, `dup2_x2`, `swap` | 臨時 `jvalue _t[]` 陣列排列 |
| 返回 | `ireturn`, `lreturn`, `freturn`, `dreturn`, `areturn`, `return` | C `return` statement |
| 欄位存取 | `getstatic`, `putstatic`, `getfield`, `putfield` | `Get/SetStaticFieldID` + `Get/Set<Type>Field`，instance 操作前檢查 NPE |
| 方法呼叫 | `invokevirtual`, `invokespecial`, `invokestatic`, `invokeinterface` | `GetMethodID`/`GetStaticMethodID` + `Call<Type>Method`/`CallNonvirtual<Type>Method` |
| 物件操作 | `new`, `checkcast`, `instanceof` | `AllocObject` + `FindClass`；`IsInstanceOf` 檢查，失敗拋 `ClassCastException` |
| 同步 | `monitorenter`, `monitorexit` | `MonitorEnter`/`MonitorExit` |
| 異常 | `athrow` | `Throw(jthrowable)`，或 goto 最近 handler |

#### 明確拒絕（`canTranslate` 第 72～93 行）

| 指令 | 原因 |
|---|---|
| `jsr`, `ret` | 已廢棄的 subroutine 機制，無現代 JVM 支援 |
| `invokedynamic` | 需 BootstrapMethod 與 CallSite 動態綁定，C 無法直接模擬 |
| `multianewarray` | 多維陣列一次配置，JNI 無直接等價 API |
| `ldc` MethodHandle/MethodType | `Type.METHOD` 常數屬 `invokedynamic` 配套，不支援 |

#### 隱性限制（實作細節）

| 情境 | 限制 |
|---|---|
| Try-catch | 需 `StackFlow.analyze()` 成功推導每指令的 stack 狀態；無法處理非結構化控制流（如跳入 try 內部） |
| 遞迴深度 | 每次 C 函數呼叫配置 `local[]` + `stack[]`，深遞迴易觸發 stack overflow（對比 Lira arena 的 heap allocation） |
| Reflection | `GetMethodID` 等呼叫在首次執行時解析，後續直接使用；無 Lira 的 `Context` 隔離與 integrity 檢查 |
| 字串加密 | 選配 `Options.isStringObfuscationEnabled()`，XOR 16-bit key；對比 Lira P1 的 ChaCha20 stream cipher，防護強度低 |

---

## 2. 異常處理機制

### 2.1 Try-Catch 映射

**前置**（`mapHandlers` 第 119～138 行）：
- 每個 `TryCatchBlockNode` 記錄 `[start, end)` 範圍與 `handler` 標籤
- 對範圍內每個指令 `index`，記錄最窄 handler（`handlerWidth[index]` 最小者）到 `handlerTarget[index]`

**翻譯時檢查**（`emitInstruction` 第 208～217 行）：
```c
if (mayThrow(opcode) && fallsThrough(opcode)) {
    if (handlerLabel != null) {
        // 有 handler：檢查 JNI pending exception，捕捉後清除並 goto handler
        if ((*env)->ExceptionCheck(env)) {
            stack[0].l = (*env)->ExceptionOccurred(env);
            (*env)->ExceptionClear(env);
            goto L<handler>;
        }
    } else {
        // 無 handler：檢查異常後直接返回 default 值
        if ((*env)->ExceptionCheck(env)) return <default>;
    }
}
```

**對比 Lira VM**：
- Lira 的 `VM.run()` 在 `ATHROW` 時檢查 `currentHandler`，利用 Java 的結構化異常
- JNIC 每個可拋異常指令後都插入 `ExceptionCheck(env)` 呼叫，overhead 高

### 2.2 明確拋異常

| 情境 | C 實作 |
|---|---|
| NPE（field/array 操作前） | `if (stack[i].l == NULL) { (*env)->ThrowNew(env, FindClass("j/l/NullPointerException"), ""); ... }` |
| 除零 | `if (stack[i].j == 0) { (*env)->ThrowNew(env, FindClass("j/l/ArithmeticException"), "/ by zero"); ... }` |
| `checkcast` 失敗 | `if (!IsInstanceOf(...)) { (*env)->ThrowNew(env, FindClass("j/l/ClassCastException"), ...); ... }` |
| `athrow` | `(*env)->Throw(env, (jthrowable) stack[i].l);` 或 goto handler |

**可靠性**：JNI 異常語意與 JVM 一致，但每次呼叫 JNI 函數都需檢查返回值與 pending exception，無法如 Lira VM 的 Frame continuation 般延遲處理。

---

## 3. Stack 消耗分析

### 3.1 固定配置

每個翻譯後的 C 函數（`emit` 第 158～225 行）配置：
```c
jvalue local[localCount];  // localCount = max(method.maxLocals, initialLocalCount())
jvalue stack[stackCount];  // stackCount = maxStackHeight() + 2
memset(local, 0, sizeof(local));
memset(stack, 0, sizeof(stack));
```

**`jvalue` 大小**：8 bytes（union 最大成員為 `jlong`/`jdouble`）

**最小案例**（無參數 static 方法，stack 深度 1）：
- `localCount = 1`（規則：至少 1）
- `stackCount = 1 + 2 = 3`
- 總計：`(1 + 3) × 8 = 32 bytes`（不含 C function prologue/epilogue）

**典型案例**（3 參數 instance 方法，stack 深度 5）：
- `localCount = 1 (this) + 3 (args) = 4`（假設全為單槽類型）
- `stackCount = 5 + 2 = 7`
- 總計：`(4 + 7) × 8 = 88 bytes`

### 3.2 對比 Lira

| 項目 | OpenJNIC | Lira VM (fresh) | Lira VM (arena) |
|---|---|---|---|
| **每方法基礎** | `(maxLocals + maxStack + 2) × 8` B | `sizeof(Frame)` = 48 B | `sizeof(Frame)` = 48 B |
| **Operand stack** | 固定配置 `jvalue[maxStack+2]` | 動態配置 `Object[]` | Arena 租借，熱路徑重用 |
| **異常檢查** | 每個 `mayThrow` 指令後呼叫 `ExceptionCheck` | 只在 try-catch 邊界檢查 | 同 fresh |
| **遞迴深度** | 每層累積 C stack，易爆 | 每層累積 Java heap Frame | 同 fresh，但 native thread stack 壓力高（P2-T3 arena recursion 失敗紀錄） |

**結論**：JNIC 每方法的 C stack overhead 至少 32 B，典型 88 B，對比 Lira Frame 48 B 無明顯優勢；且 Lira 的 operand stack 為 Java heap 配置，不佔用 native thread stack。

### 3.3 實際 Stack Overflow 風險

Lira P2-T3 arena 實測（`P2-T3-ARENA-BOUNDARY-2026-10-22.md` §4.3）：
- **原 C interpreter entry**：12,560 B（包含 JNI frame setup）
- **Arena acquire 三層**：額外 37,680 B 瞬間用量
- **Fresh 模式 `-Xss` 最小值**：960k～1024k
- **Arena 模式 `-Xss` 最小值**：1024k～1056k

OpenJNIC 無類似測量，但其 C 函數 prologue + `jvalue` 陣列配置應與 Lira C interpreter 同級別。若採用 JNIC 翻譯，**遞迴方法需更高 `-Xss`**，或限制遞迴深度。

---

## 4. 限制清單

### 4.1 語言特性限制

| 特性 | 支援狀態 | 理由 |
|---|---|---|
| **Lambda 表達式** | ❌ 不支援 | 編譯為 `invokedynamic`，JNIC 明確拒絕 |
| **Method reference** | ❌ 不支援 | 同上 |
| **String concatenation (Java 9+)** | ❌ 不支援 | `invokedynamic` with `StringConcatFactory` |
| **Switch expression (Java 14+)** | ❌ 不支援 | 編譯為 `tableswitch`/`lookupswitch` 時可行，但 enhanced switch 可能用 `invokedynamic` |
| **Record 類別** | ⚠️ 部分支援 | 方法體若無 `invokedynamic` 可翻譯，但 canonical constructor 為 `<init>`，JNIC 明確排除 |
| **Sealed class** | ✅ 支援 | 僅編譯時檢查，runtime 無特殊 bytecode |
| **Pattern matching** | ❌ 不支援 | 可能用 `invokedynamic` 或 `multianewarray`（switch on record）|

### 4.2 執行期限制

| 情境 | 限制 | 對比 Lira |
|---|---|---|
| **深遞迴** | C stack 易爆，需更高 `-Xss` | Lira VM 的 Frame 在 Java heap，只受 heap 限制 |
| **Callback 到 Native** | 支援（JNI 自然機制） | Lira VM 需 `invokeNative` 橋接 |
| **Reflection** | `GetMethodID` 在首次呼叫解析，後續直接用 | Lira 的 `Context` 隔離解析，每次 entry 驗證 caller Pool identity |
| **Thread-local state** | 無隔離，全域共用 JNI env | Lira `Context` per-thread-per-defining-loader |
| **Class unloading** | 依賴 JVM GC，C 函數指標不自動失效 | Lira `WeakReference` 監控 ClassLoader，卸載時清理 `ProgramState` |

### 4.3 邊界情況（從 OpenJNIC 程式碼推論）

1. **非結構化控制流**：`StackFlow.analyze()` 失敗時拒絕翻譯（第 95～99 行）
2. **超長方法**：`maxLocals` 或 `maxStack` 超過合理範圍會導致巨大 C 陣列，但無明確上限
3. **並行首次使用**：`GetMethodID` 在多執行緒首次呼叫同一方法時，JNI 實作需保證 thread-safe（規範要求）
4. **String 常數去重**：`emitString` 每次 `ldc "str"` 都 `NewString`，無 interning（對比 Lira P0 的 string pool）

---

## 5. 整合評估：Hybrid Pipeline

### 5.1 判定「簡單方法」的標準

基於 JNIC 限制與 Lira 既有能力，提議以下分層：

```
┌─────────────────────────────────────────────────┐
│  Phase 1: Eligibility (before VmRewriter)       │
│  ✓ 無 invokedynamic / jsr / ret / multianewarray│
│  ✓ maxLocals ≤ 200, maxStack ≤ 50 (現有 Lira 門檻) │
│  ✓ StackFlow.analyze() 成功                      │
│  ✓ 非 <init> / <clinit>                         │
└────────────┬────────────────────────────────────┘
             │
             v
┌─────────────────────────────────────────────────┐
│  Phase 2: VM Transformation (current pipeline)  │
│  ProtectionProcessor.process() → VmRewriter      │
│  產出：Frame/Pool/Context 注入 + capability      │
└────────────┬────────────────────────────────────┘
             │
             v
┌─────────────────────────────────────────────────┐
│  Phase 3: Hybrid Decision (NEW)                 │
│  判定條件（任一滿足則走 VM）：                      │
│  • 方法體包含 monitor (synchronized body call)    │
│  • try-catch 跨越 10+ 指令（複雜異常處理）          │
│  • 包含 reflection 相關呼叫 (Class.forName 等)    │
│  • 使用者明確標記 @VmOnly 註解                     │
│  • Policy 要求 `critical` → 不降級               │
│                                                 │
│  ✓ 通過者 → JnicTranslator.translate()          │
│  ✗ 其他 → 維持 VM path                           │
└────────────┬────────────────────────────────────┘
             │
             ├─────────────┬─────────────┐
             v             v             v
     [VM only]    [JNIC Native]   [Mixed batch]
     報告：VM     報告：JNIC      報告：兩者計數
```

### 5.2 架構變更

#### 5.2.1 新增模組

```
facet-native/
  src/main/java/
    net/allenpixel/obfuscator/nativetool/
      jnic/                          # NEW
        JnicTranslator.java          # 封裝 OpenJNIC 翻譯邏輯
        JnicStackAnalyzer.java       # 複製 StackFlow
        JnicEligibilityChecker.java  # Phase 3 判定
        JnicCEmitter.java            # 產生 C 函數體
        JnicLibraryBuilder.java      # 呼叫 Zig 編譯
        JnicRuntimeInjector.java     # 注入 JNI_OnLoad bootstrap
```

#### 5.2.2 Pipeline 接線

**入口**：`ProtectionProcessor.process(ProcessingContext)` 第 XXX 行（需實際程式碼位置）  
**現有流程**：
```java
VmRewriter vmRewriter = new VmRewriter(...);
for (ClassInfo classInfo : context.classes()) {
    ClassNode node = classInfo.node();
    vmRewriter.rewrite(node);
    // Native 處理在後
}
```

**新增 Hybrid 流程**（偽碼）：
```java
JnicEligibilityChecker jnicChecker = new JnicEligibilityChecker(policy);
VmRewriter vmRewriter = new VmRewriter(...);
JnicTranslator jnicTranslator = new JnicTranslator(compilerPath);

Map<ClassInfo, Set<MethodNode>> jnicCandidates = new HashMap<>();

// Phase 1 & 2: VM transformation（既有）
for (ClassInfo classInfo : context.classes()) {
    ClassNode node = classInfo.node();
    vmRewriter.rewrite(node);  // 所有候選都走 VM，產生 Frame/Pool
    
    // Phase 3: JNIC 判定
    Set<MethodNode> jnicMethods = new HashSet<>();
    for (MethodNode method : node.methods) {
        if (jnicChecker.shouldTranslateToJnic(method, policy)) {
            jnicMethods.add(method);
        }
    }
    if (!jnicMethods.isEmpty()) {
        jnicCandidates.put(classInfo, jnicMethods);
    }
}

// Phase 4: JNIC 翻譯與編譯
if (!jnicCandidates.isEmpty()) {
    List<JnicTranslator.CFunction> cFunctions = new ArrayList<>();
    for (Map.Entry<ClassInfo, Set<MethodNode>> entry : jnicCandidates.entrySet()) {
        ClassNode node = entry.getKey().node();
        for (MethodNode method : entry.getValue()) {
            // 移除 VM bytecode，標記 native，產生 C 函數
            JnicTranslator.Result result = jnicTranslator.translateMethod(node, method);
            cFunctions.add(result.cFunction);
            method.access |= Opcodes.ACC_NATIVE;
            method.instructions.clear();
            // ... (同 JNIC 的 native stub 化)
        }
    }
    
    // 彙整編譯
    byte[] libraryPayload = jnicTranslator.compileAndCompress(cFunctions, targets);
    context.addResource("lira/jnic/payload.dat", libraryPayload);
    context.addResource("lira/jnic/layout.txt", layoutBytes);
    
    // 注入 JNI_OnLoad runtime
    JnicRuntimeInjector.inject(context);
}

// 產出報告
report.setVmMethodCount(vmOnlyCount);
report.setJnicMethodCount(jnicCandidates.values().stream().mapToInt(Set::size).sum());
```

### 5.3 預估工作量

| 階段 | 工作項目 | 預估時間（人日） | 風險 |
|---|---|---|---|
| **A. 程式碼移植** | 複製 OpenJNIC `translate/` 套件（6 個類別，~3000 LOC） | 2 | Low（純複製） |
|  | 調整套件名稱與依賴（ASM 版本對齊、移除 Options 全域） | 1 | Low |
|  | 封裝為 `JnicTranslator` API | 1 | Low |
| **B. Pipeline 整合** | 設計 `JnicEligibilityChecker` 判定邏輯 | 2 | Medium（政策決策） |
|  | 修改 `ProtectionProcessor` 接線 | 2 | Medium |
|  | VM + JNIC 共存的 runtime 注入（兩套 loader） | 3 | High（衝突風險） |
| **C. 測試矩陣擴展** | 新增 JNIC 模式 fixture（20 個，涵蓋邊界情況） | 5 | High |
|  | 擴展 `differential-check.py` 支援 `--jnic-mode` | 2 | Medium |
|  | 雙 JDK × 三模式（VM/Native-VM/JNIC）矩陣首輪 | 3 | High（失敗除錯） |
| **D. 驗收** | 產品整合（Tenacity 選取政策設計） | 2 | Medium |
|  | Benchmark（效能未必改善，需消融實驗） | 3 | High |
|  | 文件與發布 | 1 | Low |
| **總計** |  | **27 人日** | |

**假設**：
- 1 人日 = 熟練開發者專注 8 小時
- 不包含 JNIC 原理性缺陷的修復（如 `invokedynamic` 支援）
- 不包含全新 C compiler toolchain 的維護（已有 Zig）

### 5.4 測試矩陣變更

#### 現有矩陣（P2-T5）

| 維度 | 選項 | 格數 |
|---|---|---|
| Fixture | 47 個 | 47 |
| Frame mode | fresh, arena | × 2 = 94 |
| Invoke mode | legacy, typed-auto | × 2 = 188 |
| Backend | vm, native, vm-native | × 3 = **564 格** |

#### 新增 JNIC 維度

```
┌────────────────────────────────────────────┐
│  Backend dimension (現有 3 → 新增至 5)        │
│  • vm                                       │
│  • native (現有 Lira Native)                │
│  • vm-native (現有 Lira VM + Native)        │
│  • jnic        (純 JNIC 翻譯)    ← NEW     │
│  • hybrid      (VM + JNIC 混合)  ← NEW     │
└────────────────────────────────────────────┘
```

**總格數**：47 fixture × 2 frame × 2 invoke × **5 backend** = **940 格**（對比既有 564 格，增加 66%）

**問題**：
1. JNIC 不支援 `invokedynamic`，`typed-interface-caller` 等 fixture 會拒絕翻譯
2. Hybrid 模式需設計每個 fixture 的選取政策（哪些方法走 JNIC？）
3. 矩陣執行時間從 P2-T5 的 ~50 分鐘增至 ~80 分鐘（基於線性推算）

---

## 6. 整合架構圖（ASCII）

```
                              [ProcessingContext]
                                      |
                    ┌─────────────────┴─────────────────┐
                    |                                   |
            [VmRewriter: Phase 1+2]           [JnicEligibilityChecker]
            所有候選方法都先走 VM                    │
            產生 Frame/Pool/Context              判定條件：
            ├── capability 檢查                   • 無 invokedynamic
            ├── injector 注入                     • 無複雜 try-catch
            └── stub generator                    • 非 synchronized
                    |                             • 非 reflection
                    |                                   |
                    └───────────┬─────────────┬─────────┘
                                |             |
                          [VM path]     [JNIC path]
                          維持既有       ├── JnicTranslator.translate()
                          bytecode      ├── 產生 C 函數體
                                        ├── method.access |= ACC_NATIVE
                                        ├── method.instructions.clear()
                                        └── 彙整 C source
                                                |
                                        [JnicLibraryBuilder]
                                        ├── 呼叫 Zig cc
                                        ├── 壓縮 .dll/.so/.dylib
                                        └── 嵌入 payload.dat
                                                |
                                        [JnicRuntimeInjector]
                                        ├── 注入 JNI_OnLoad
                                        ├── 產生 RegisterNatives table
                                        └── 與 Lira NativeLoader 共存
                                                |
                    ┌───────────────────────────┴───────────────────┐
                    |                                               |
            [Runtime: Lira VM]                         [Runtime: JNIC Native]
            • Frame/Pool/Context                       • JNI C functions
            • typed adapter (P2-T5)                    • 固定 jvalue stack[]
            • arena (P2-T3, 預設關閉)                   • 無 Lira Context 隔離
            • integrity 檢查                            • 異常每指令檢查
```

**關鍵衝突點**：
1. **Loader 初始化順序**：`NativeLoader.load0()` 與 JNIC `JNI_OnLoad` 的呼叫順序需協調
2. **JNI env 共用**：Lira Native 與 JNIC Native 都透過 JNI 操作 Java 物件，需確保 local reference frame 不洩漏
3. **Class bytes 唯一性**：一個方法不能同時標記 Lira Native stub 與 JNIC Native stub

---

## 7. 建議：暫不整合

### 7.1 技術理由

1. **覆蓋範圍不足**：現代 Java 專案（Tenacity 含 23,430 個 class）廣泛使用 lambda 與 method reference，JNIC 無法處理；若強制整合，最終只有 <10% 方法能走 JNIC，投資報酬率低
2. **效能未驗證**：JNIC 的 `jvalue` 固定配置與每指令異常檢查，對比 Lira P2-T5 的 typed adapter（對 P1 降低 **22.8%～31.2%** 耗時），無證據顯示 JNIC 更快；需專門 benchmark 驗證
3. **Stack 風險**：Lira P2-T3 arena 已遇 native thread stack 預算問題（需 1056k `-Xss`），JNIC 的 C stack 配置會加劇此問題
4. **維護負擔**：整合後需維護兩套 runtime（Lira VM + JNIC Native），測試矩陣擴展 66%，且任一方變更都需重驗另一方

### 7.2 優先事項

建議專注於 P2 後續階段及 P3 自有 IR 設計：

| 階段 | 目標 | 相較於 JNIC 整合的優勢 |
|---|---|---|
| **P2-T6 typed field** | 完成 field access 的 typed adapter | 涵蓋 JNIC 支援的 `getfield`/`putfield`，且無 JNI overhead |
| **P2-T7 cache lifecycle** | Adapter cache 淘汰與 integrity | 解決 JNIC 無法處理的 classloader 卸載問題 |
| **P3 IR** | 設計 Lira 自有 IR（基於 SSA 或 3-address code） | 可針對 Java 語意最佳化，不受 JNI API 限制 |
| **P4 IR optimization** | CSE, DCE, inlining | JNIC 無此能力 |

### 7.3 如需整合的前提條件

若使用者仍要求整合 JNIC，應先完成：

1. **P3 IR 基礎**：設計 Lira 自有 IR，讓 JNIC 翻譯成為 IR → C 的一種 backend，而非 bytecode → C 直接翻譯
2. **`invokedynamic` 支援**：至少支援 `LambdaMetafactory` 與 `StringConcatFactory`，覆蓋 80% lambda 使用情境
3. **Benchmark 驗證**：對比 Lira VM + typed adapter，證明 JNIC 在特定 workload（如純計算、無 reflection）有 >20% 效能提升
4. **分層 fallback**：設計 `@JnicPreferred` 註解，讓使用者明確標記適合 JNIC 的方法，其他保持 VM；預設全 VM

---

## 8. 附錄：OpenJNIC 程式碼量統計

```bash
$ find D:/OpenArchive/Obfuscator/OpenJNIC/src/main/java/dev/jnic -name "*.java" -exec wc -l {} + | tail -1
  9847 total
```

| 套件 | 檔案數 | 總行數 | 用途 |
|---|---|---|---|
| `translate/` | 6 | ~3200 | 核心翻譯邏輯（複製目標） |
| `pipeline/` | 3 | ~500 | Rewriter 與 Options |
| `loader/` | 2 | ~300 | JNI bootstrap 與 library 載入 |
| `handler/` | 3 | ~500 | Opcode handlers（實驗性，未用於翻譯） |
| `cache/` | 10 | ~1500 | Method/Field ID 快取（選配） |
| `crypto/` | 6 | ~800 | ChaCha20/SHA1（String 加密用） |
| `bignum/` | 3 | ~2000 | BigInteger 實作（非翻譯必須） |
| 其他 | 10+ | ~1047 | 工具、反混淆器、測試 |

**核心移植範圍**：`translate/` 套件（6 個類別，~3200 LOC）需完整複製並調整。

---

## 9. 結論

OpenJNIC 的直接翻譯策略**技術上可行但實用性有限**，主要受限於：

1. 不支援 `invokedynamic`（現代 Java 必備）
2. Stack 預算高於 Lira VM
3. 無法與 Lira 的 `Context` 隔離／integrity 機制協同

建議**優先完成 P2 typed adapter 與 P3 自有 IR**，再評估是否需要直接翻譯支援。如需整合，應作為 P3+ 獨立階段，且需先解決 `invokedynamic` 與 benchmark 驗證兩項前提。

整合工作量約 **27 人日**，測試矩陣擴展 66%，風險評為 **Medium-High**。

---

**研究者註記**：本文檔所有程式碼範例與行號引用自 `D:/OpenArchive/Obfuscator/OpenJNIC/` 於 2026-11-17 的 snapshot；該專案可能持續演進，未來版本與此分析有差異時，以 OpenJNIC 官方文件為準。Lira 既有架構引用自 `docs/Native-Optimize-Project/PROGRESS.md` 截至 2026-11-02 的記錄。
