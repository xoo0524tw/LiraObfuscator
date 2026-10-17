# ADR-003：呼叫、monitor、constructor 與固定緩衝區的實際支援狀態

> 本 ADR 保留決策與當時驗證依據；目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準，不將歷史狀態作現行待辦。

> 2026-10-15：前文歷史稽核結果保留；當前 S8／解析／存取與生命週期結論以本文件末段及 [歷史修復摘要](../P0-P1-REVIEW-ARCHIVE.md) 為準。

日期／phase／status：2026-10-14／P1／accepted。本 ADR 依 [ADR-001](ADR-001-baseline-and-budgets.md) 第〈取代／被取代的 ADR〉節的要求撰寫，並回頭修訂該 ADR 的 invoke 與 exceptions 預算判定依據。

## 要解決的問題

[00-Baseline-and-Goals](../00-Baseline-and-Goals.md) 第 1 節與 [08-Roadmap-and-Tasks](../08-Roadmap-and-Tasks.md) P1-T1 要求逐項稽核 legacy 後端的 monitor、Unsafe allocation、class 名稱 cache、JNI pending exception 與固定大小工作陣列，報告實際支援狀態，並規定「發現不等價就明確拒絕或獨立修復」。

[ADR-001](ADR-001-baseline-and-budgets.md) 第〈Java 語意影響〉節已明令不得把既有後端當成語意 oracle。當時的依據是閱讀程式碼。本 ADR 的依據是可重現測試：`scripts/differential-check.py` 以未修改的 plain 執行結果作 oracle，逐 fixture 比對 stdout＋stderr 與 exit code，並以逐身份的方式核對工具實際轉換了哪些方法。

調整門檻必須在測量前留下 ADR。本文件先固定判定與門檻，實作在其後。

## 稽核方法與範圍

| 項目 | 值 |
| --- | --- |
| harness | [scripts/differential-check.py](../../../scripts/differential-check.py)，僅用 Python 標準程式庫 |
| fixture 清單 | [differential/fixtures.json](../../../differential/fixtures.json)，14 項 |
| oracle | 同一份 fixture 以同一個 JDK 未修改執行 |
| 比對範圍 | 正規化後的 stdout＋stderr 逐位元組，加上 exit code |
| 覆蓋率斷言 | `[facet-vm] virtualized N methods` 對比選取數，加上 `work/conversion-report.txt` 的逐身份 `original => dest` 行；分母為選取檔的請求數 |
| 建置 JDK | Temurin 17.0.20.1 |
| 注入 runtime | 以 `--release 8` 編譯 |
| C 編譯器 | Zig 0.15.2，`FACET_CC` |
| VM seed | `--vm-seed 20261012` |
| 目標平台 | windows-x64 |

覆蓋率斷言是本輪新增的。在此之前 harness 只比對執行輸出，而工具在被 lifter 拒絕時仍 exit 0 並只印一行 `[facet-vm] skipped ...`，所以選取被跳過幾項都不會影響判定。`clinit-order` 在 2026-10-14 的第一輪（`differential/build/smoke-vm/`）就以這個方式誤判通過，實際狀況是 5 項選取中 4 項被 S6 跳過、只 virtualize 1 項；`pop-reference` 同樣是 6 項中 2 項被跳過。`scripts/build-benchmarks.ps1` 第 32～33 行早就有等價斷言，本 ADR 把它複製到差異 harness。

未納入本輪範圍：GC 與 classloader 互動、`Thread.holdsLock`、reflection 對轉換後方法的觀察、多執行緒競態的統計性驗證。`local-refs` 以 `-Xcheck:jni` 執行但未觸發 `PushLocalFrame(1024)` 的累積上限，該項記為 not-evaluated。

## 實測結果

下表為 2026-10-14 修正前的完整矩陣，原始資料在 `differential/build/matrix-pre-fix/`。`incomplete` 表示工具回報的 converted 數低於請求數。

| fixture | 稽核目標 | vm | native |
| --- | --- | --- | --- |
| super-call | invokespecial 非虛擬分派 | match | match |
| super-bridge-collision | super bridge 命名與去重 | mismatch | match |
| pop-reference | 0x57／0x58 捨棄 reference | incomplete | match |
| new-object-args | `new X(objectArg)` 建構子解析 | run-failed | match |
| monitor-identity | monitor 以物件身分為鍵 | mismatch | match |
| monitor-mixed | 受保護與未受保護程式碼的互斥 | mismatch | match |
| monitor-wait-notify | 轉換後 synchronized 內的 wait／notify | mismatch | match |
| monitor-reentrant | 重新進入與例外釋放 | run-failed | match |
| clinit-order | 類別初始化時點 | incomplete | match |
| overflow-wrap | 二補數回繞、MIN／-1、位移遮罩、窄化 | match | match |
| wide-params | 41 個參數的被呼叫端 | match | run-crashed |
| deep-array | 2／16／17 維 multianewarray | mismatch | mismatch |
| local-refs | JNI local reference 累積 | match | match |

`super-call` 在修正前即通過，原因已查明，不是運氣。`Lifter.java:1051` 把 owner 與 invokespecial 目標不同的 0xB7 歸為 `Isa.CALL_SUPER`，`Lifter.java:1076-1079` 不直接引用 super 目標，而是登記一個合成 bridge `v$N` 並以 `out.owner#v$N#desc` 建 CP 項；`VmRewriter.addBridges` 把該 bridge 以真實 bytecode 寫進被轉換的類別，body 就是 `aload_0; <params>; invokespecial <原目標>; <ret>`。VM 執行期以一般方法解析 `v$N`，非虛擬分派由 JVM 自己完成。設計正確，缺陷只在 bridge 的命名與去重。

下表為 S1～S7 的語意修正加上 S5 門檻與 strict 選取之後的同一矩陣，原始資料在 `differential/build/matrix-post-fix/`。此時 S9 的門檻尚未加入。`reject` 表示工具以非零 exit 拒絕，是 S5 門檻的預期行為，不是失敗。

| fixture | vm | native | vm-native |
| --- | --- | --- | --- |
| super-call | match | match | run-failed（S9） |
| super-bridge-collision | match | match | run-failed（S9） |
| pop-reference | match | match | run-failed（S9） |
| new-object-args | match | match | run-failed（S9） |
| monitor-identity | reject | match | reject |
| monitor-mixed | reject | match | reject |
| monitor-wait-notify | reject | match | reject |
| monitor-reentrant | reject | match | reject |
| clinit-order | match | match | run-failed（S9） |
| overflow-wrap | match | match | match |
| wide-params | match | match | run-failed（S9） |
| deep-array | match | match | match |
| local-refs | match | match | run-failed（S9） |

`overflow-wrap` 與 `deep-array` 是 vm-native 唯二通過的兩項，因為它們的 VM program 不含任何呼叫。這個對照把 7 項 run-failed 收斂到單一根因 S9，而不是 7 個獨立問題。

下表為 S9 門檻之後的最終矩陣，含新增的 `method-handle-call`，共 14 項，原始資料在 `differential/build/matrix-post-sp-gate/`，tool jar sha256 前 12 碼 `2514e7a1283b`。harness exit 0。

| 模式 | match | reject（門檻預期） | 其他 |
| --- | --- | --- | --- |
| vm | 9 | 5 | 0 |
| native | 13 | 1 | 0 |
| vm-native | 9 | 5 | 0 |

vm 與 vm-native 的 5 項 reject 是 `monitor-*` 四項（S5）加 `method-handle-call`（S9）。native 的 1 項 reject 只有 `method-handle-call`，因為 native 以真實 JNI monitor 執行，四項 monitor fixture 全數 match。

`--vm-nativeize-runtime` 的執行期 native 化覆蓋率由 harness 的 `nativeRuntime` 欄位量測，`super-call` 為 `native 40 / nativeReported 3 / nativeRuntime 37`，與上表推算的 40 → 37 一致，原始資料在 `differential/build/runtime-coverage/report.json`。

## 確認的不等價項目

以下每一項都有可重現測試支持，嚴重度依「是否靜默」與「是否為記憶體安全」排序。

### S1 native 呼叫參數陣列溢位，JVM 崩潰

`jnic_interp.c:176-198` 的 `fnj_pop_args` 宣告 `jint kinds[40]` 並以 `kinds[n++]` 累加，沒有任何邊界檢查；三個呼叫點各自宣告 `jvalue args[40]`（`jnic_interp.c:662、672、686`）。被呼叫端的描述符有 41 個以上參數時，兩個陣列都寫越界。

`wide-params` 的 40 參數對照組印出 `at40=41` 後正常，41 參數組令 JVM 以 `EXCEPTION_ACCESS_VIOLATION (0xc0000005)` 終止，problematic frame 為 `C [fnj14925131055073091480.dll+0x4f36]`，Java frame 為 `j diff.WideParams.call41(I)I+0`，完整 `hs_err_pid` 保存在 `differential/build/full-native/wide-params/run-native/`。

`JarRewriter.eligible` 的 `maxStack > 254 || maxLocals > 254` 上限管不到這裡。該上限約束的是被轉換方法自己的 frame，而 `kinds`／`args` 的大小取決於被呼叫端的描述符。呼叫端只有 1 個 local，被呼叫端有 41 個參數，兩邊都完全合法。`Serializer.scan` 也不檢查描述符的參數數量。

本輪只證明它會崩潰，未證明可控制指令指標。不得宣稱可遠端利用。

### S2 native multianewarray 維度加倍，並寫越界

`jnic_interp.c:768-778` 以 `fnj_clss[r & 0x0FFFFFFF]` 取得 CP 中的陣列類別，直接當成 `Array.newInstance` 的 component type。CP 項存的是完整陣列類別（`Serializer.java:114` 的 `scanClassRef` 未剝除維度），所以 `new int[a][b]` 得到 4 維陣列。

`deep-array` 的 plain 為 `d2=2/int`、`d16=16/int`、`d17=17/int`，native 為 `4`、`32`、`34`。

同一個 case 宣告 `jint dims[16]`，而 `nd = code[pc + 2]` 是位元組，合法範圍 1～255。`nd = 17` 時 `dims[16]` 寫越界一個 `jint`；`nd = 255` 時寫越界 239 個 `jint`。本次 `nd = 17` 未崩潰，越界寫入落在未使用的 stack 空間，這是建置佈局的偶然，不是安全保證。

17 維陣列是合法 Java，javac 直接產出。這不是畸形 class 才能觸發的路徑。

### S3 VM multianewarray 維度加倍

`VM.java` 的 `Isa.MULTINEWARR` handler 以 `r[d] = Array.newInstance(classAt(cp, i), dims)` 傳入完整陣列類別。與 S2 同一個根因、同一個症狀，兩個後端各自獨立犯錯。

`deep-array` 的 vm 結果與 native 相同：`4`、`32`、`34`。

### S4 VM paramClasses 保留物件描述符的 `L` 與 `;`

`VM.java:590` 的 `out.add(classFor(desc.substring(i, end + 1)))` 在 `'L'` 分支保留頭尾兩個字元。`classFor` 接著呼叫 `Class.forName("Ljava.lang.String;")`，`ClassNotFoundException` 被重拋為 `NoClassDefFoundError`。

只有 `CALL_NEW` 走這條路徑。`resolveCall` 對 static 與 virtual 呼叫以描述符字串呼叫 `findMethod`，不經過 `paramClasses`，所以同樣的型別當建構子參數會壞、當靜態方法參數沒事。

`new-object-args` 的 5 個對照組全數通過：無參數、`(I)V`、`([C)V`、`([Ljava/lang/String;)V`、以及 static `(Ljava/lang/String;)`。3 個物件參數建構子全數失敗，stack trace 為 `classFor(VM.java:377) ← paramClasses(VM.java:590) ← resolveCall(VM.java:435) ← run(VM.java:230)`，訊息 `java.lang.NoClassDefFoundError: Ljava.lang.String;`。

原始碼層級的描述符陣列（`[C`、`[Ljava/lang/String;`）本來就是合法的 `Class.forName` 名稱，所以只有 `'L'` 分支需要修正。這與 `monitor-reentrant` 的失敗是同一個根因，該 fixture 的觸發點是 `throw new IllegalStateException("inside")`。

### S5 VM monitor 模擬與 JVM monitor 不等價

`VM.java:28-29` 的 `MONITORS` 是 `Collections.synchronizedMap(new WeakHashMap<Object, ReentrantLock>())`。三個獨立證明：

| 性質 | JVM monitor | WeakHashMap＋ReentrantLock | fixture |
| --- | --- | --- | --- |
| 鍵 | 物件身分 | `equals`／`hashCode` | monitor-identity：兩個相等但不同物件的 `new String("shared-key")` 共用一把鎖，`bIndependent` 為 `false`，plain 為 `true` |
| 與未受保護程式碼互斥 | 是 | 否 | monitor-mixed：plain Java 的 `synchronized(KEY)` 不排除解譯中的 `synchronized(KEY)`，`javaBlocked` 為 `false`，plain 為 `true` |
| `Object.wait`／`notify` | 支援 | 拋 `IllegalMonitorStateException` | monitor-wait-notify：`wait=IllegalMonitorStateException`，plain 為 `waited` |

第二項是最嚴重的：互斥在受保護與未受保護程式碼之間靜默失效。這正是產品場景，因為一次轉換只會涵蓋部分方法。

native 後端四項 monitor fixture 全數 match，因為 `jnic_interp.c` 的 monitorenter／monitorexit 使用真實 JNI monitor。

純 Java 執行期無法同時滿足這三項。`WeakHashMap` 可換成 `IdentityHashMap` 修掉第一項，但第二與第三項需要真正的 JVM monitor，而那需要 native 支援。`--vm-nativeize-runtime` 不能替代，它轉換的是 VM 執行期類別本身，monitor 仍是 `ReentrantLock`。

### S6 Lifter 拒絕捨棄 reference，靜默失去覆蓋率

`Lifter.java:251` 的 `case 0x57: return pop(sk, kd, 5);` 要求運算元 kind 恰為 5（int）。`pop` 在 kind 不符時回傳負值，walker 轉成 `LiftFail`。任何捨棄 reference 回傳值的方法（`sb.append(x);`、`map.put(k,v);`）都被拒絕。`case 0x58`（pop2）的兩個 cat-1 分支有同一個缺陷；它的 cat-2 分支正確，因為它先看 `sk[kd-1]` 是否為 6 或 8。

`pop-reference` 6 項選取中 2 項被跳過，log 為 `stack type error at pc 7 op=0x57 inKinds=[9]` 與 `stack type error at pc 10 op=0x57 inKinds=[9]`，工具 exit 0。`clinit-order` 5 項中 4 項以同一原因被跳過。

native 後端不受影響，`Serializer.scan` 透過 `ONE_BYTE` 表接受 0x57 與 0x58，兩項 fixture 都 match。

這直接違反 P1-T3 的「strict 缺漏必失敗」。目前它既不失敗也不報錯。

### S7 super bridge 去重鍵不含目標，靜默改派

`VmRewriter.addBridges:315` 的 `String key = b[3] + "#" + b[2];` 只含 bridge 名稱與描述符，不含目標 owner `b[0]` 與目標名稱 `b[1]`。`Lifter.java:1077` 的 bridge 名稱是 `"v$" + out.superBridges.size()`，而 `superBridges` 是 `VmMethod` 的實例欄位，所以每個被轉換方法的第一個 super 呼叫都叫 `v$0`。

同一個類別中兩個方法各呼叫不同的 super 方法且描述符相同時，第二個 bridge 被 `continue` 丟棄，但它的 VM program 仍引用 `owner#v$0#desc`，於是執行第一個方法的目標。

`super-bridge-collision` 的 plain 為 `useAlpha=base-alpha`／`useBeta=base-beta`，vm 為 `useAlpha=base-alpha`／`useBeta=base-alpha`。不同類別的 `soloBeta` 正確，確認碰撞範圍是單一 ClassFile。native 不用 bridge，match。

只把目標加進 key 不足以修好：兩個同名同描述符的 method 會造成 `ClassFormatError`。bridge 名稱必須在類別層級唯一。

### S9 signature-polymorphic 呼叫在兩個後端都於執行期失敗

`MethodHandle.invoke`、`MethodHandle.invokeExact` 與 `VarHandle` 的 access mode 方法是 signature polymorphic（JVMS 2.9.3）。javac 為每個 call site 產出該次呼叫形狀的描述符，MethodHandle 的宣告回傳 Object，VarHandle access mode 的宣告可回傳 primitive 或 void，參數則為 Object varargs，兩者只有靠 JVM 的特殊連結規則才接得起來。

兩個後端都以 (name, descriptor) 解析，失敗方式取決於 call site 的形狀是否恰好等於宣告形狀：

| 情境 | 解析路徑 | 實測結果 |
| --- | --- | --- |
| native，call site 為 `(II)I` | `fnj_call` → JNI `GetMethodID(owner, name, callSiteDesc)` | `NoSuchMethodError: Ljava/lang/invoke/MethodHandle;.invokeExact(II)I` |
| vm，call site 為 `(II)I` | `VM.findMethod` 走訪 `getDeclaredMethods()` 比對描述符字串 | `NoSuchMethodError: java.lang.invoke.MethodHandle.invokeExact(II)I`，位置 `VM.java:478` |
| vm-native，call site 為 `([Ljava/lang/Object;)Ljava/lang/Object;` | `GetMethodID` 找得到宣告方法，JNI 接著走 reflective 路徑 | `UnsupportedOperationException: MethodHandle.invoke cannot be invoked reflectively` |
| vm-native，call site 為 `(Ljava/lang/Object;)Ljava/lang/Object;` | `GetMethodID` 找不到 | `NoSuchMethodError` |

第三與第四列解釋了 `docs/vmplan.md` 2026-10-13 記錄但從未示範的限制。`--vm-nativeize-runtime` 之下 `VM.run` 的 spread handle 以宣告形狀呼叫，得到 UOE；`VM.fieldGet` 以單參數形狀呼叫，得到 `NoSuchMethodError`。同一個根因，兩種症狀。

`method-handle-call` fixture 的 plain 為 `ordinary=5`／`exact=5`／`invoke=5`。修正前 native 與 vm 都只印出 `ordinary=5` 然後拋 `NoSuchMethodError`，工具 exit 0。兩個對照組通過：`add` 是被呼叫端本身，`addOrdinary` 是一般 static 呼叫，確認觸發條件是 signature-polymorphic call site，不是 `MethodHandle` 型別的欄位或參數。

vm-native 的 7 項 run-failed（super-call、super-bridge-collision、pop-reference、new-object-args、clinit-order、wide-params、local-refs，原始資料在 `differential/build/matrix-post-fix/`）全部是這個根因，不是各 fixture 自己的語意問題。`overflow-wrap` 與 `deep-array` 通過，因為它們的 VM program 不含任何呼叫。這也說明該限制不是邊角案例：任何會呼叫方法或存取欄位的 VM program 在 `--vm-nativeize-runtime` 之下都壞。

### S8 閱讀發現，尚無測試支持

以下項目由閱讀程式碼得出，本輪未建立可重現測試，不得當成已證實的缺陷。已修復的兩項（invokespecial 的 null receiver、`fnj_class` 的越界 strIdx）已移至上方修復表的 D1 與 D2。

| 項目 | 位置 | 狀態 |
| --- | --- | --- |
| `fnj_find_handler` 以 `ExceptionClear` 吞掉 `NoClassDefFoundError` 後 `continue` | `jnic_interp.c` | 未證實可達 |
| 0xC0 checkcast 拋 `ClassCastException` 時訊息為 NULL | `jnic_interp.c` | 可達但只影響訊息文字 |
| 0xBB 以 `AllocObject` 建立 abstract／interface 時不拋 `InstantiationError` | `jnic_interp.c` | 未證實可達 |
| int／long 算術為 ISO C 有號溢位 UB | `jnic_interp.c` | `overflow-wrap` 25 項全數 match，此建置未顯現；仍為 latent |
| 0xC4 wide 的 16-bit 索引未對 `maxLocals` 驗證 | `jnic_interp.c`、`Serializer.scan` | `stripCode` 移除 Code attribute，原始 bytecode 從未被 JVM 驗證 |
| `CLASSES` 為 strong `HashMap`，pin 住所有解析過的類別 | `VM.java:26-27` | classloader 洩漏；屬 [ADR-001](ADR-001-baseline-and-budgets.md) 指派的 ADR-008 範圍 |
| `Serializer.scan` 不驗證分支目標、switch padding 邊界、exception table 範圍 | `Serializer.java` | `g4(c, p+4)` 可讀越 `c.length` |
| `st`／`va` 的索引 `sp` 與 local 編號沒有任何邊界檢查 | `jnic_interp.c:385`，`fnj_slot st[FNJ_MAX_SLOTS], va[FNJ_MAX_SLOTS]` | `JarRewriter.eligible` 以 `maxStack > 254 || maxLocals > 254` 擋下宣告值過大的方法，但宣告值與實際深度是否一致從未被驗證：`stripCode` 移除 Code attribute，JVM 的 verifier 永遠看不到原始 body。一個宣告 `maxStack = 2` 而實際推入 300 層的 class 會寫越界。與 S1 同型，但 S1 的越界來自合法 javac 輸出，這一項需要手工構造的 class |

## 決定

### 修復

| 項 | 修法 | 驗證 |
| --- | --- | --- |
| S4 | `paramClasses` 的 `'L'` 分支改為 `substring(i + 1, end)`；primitive 與 array 分支不動，已實測正確 | new-object-args vm → match |
| S3 | `MULTINEWARR` 在呼叫 `Array.newInstance` 前對 component type 呼叫 `getComponentType()` `nd` 次 | deep-array vm → match |
| S6 | `applyShape` 的 0x57 與 0x58 改為檢查 cat-1 類別（kind 5、7、K_A）而非恰為 5；cat-2 分支不變 | pop-reference 與 clinit-order vm → 6/6 與 5/5 |
| S7 | bridge 名稱改為類別層級唯一；去重鍵改為目標三元組 `owner#name#desc` | super-bridge-collision vm → match，且同名方法不得重複安裝 |
| S2 | `dims[16]` 改為 `dims[FNJ_MAX_DIMS]`（255），`nd` 越界或 `nd > sp` 時拋 `InternalError` 後 `goto dispatch`；component type 剝除 `nd` 層，以 init 時 cache 的 `Class.getComponentType()` jmethodID 執行 | deep-array native → match |
| S1 | `fnj_pop_args` 增加 `env` 與容量參數，邊界檢查在描述符掃描階段完成，越界時拋 `InternalError` 並返回 -1，`*sp` 不被動過；`kinds` 與三個呼叫點的 `args` 一律放大到 `FNJ_MAX_ARGS`（256） | wide-params native → match，且不得出現 `hs_err_pid` |
| D1 | `fnj_class` 對越界 strIdx 改為拋 `InternalError` 後返回 NULL | 無 dedicated fixture，理由見下 |
| D2 | 0xB7 invokespecial 的 `if (selfv)` 靜默跳過改為 `FNJ_NULL_CHECK`，位置在 owner 解析之後，符合 JVM 的解析先於 null 檢查 | 無 dedicated fixture，理由見下 |

Java 方法參數上限為 255，陣列維度上限為 255，所以 256 是可證明的充分大小，不是猜測的餘裕。`jvalue args[256]` 增加 2 KB stack，相對於 `fnj_slot st[256]` 與 `va[256]` 既有的 4 KB 屬同量級。

S1 與 S2 的邊界檢查即使不可達也保留。描述符與維度位元組都來自 class file 的 constant pool，而 `stripCode` 移除 Code attribute 之後原始 bytecode 從未經 JVM 驗證，所以「javac 不會產出」不構成安全論證。

D1 與 D2 原屬 S8，在實作 S1／S2 時一併修掉。兩者都沒有可重現的觸發測試，修復理由是它們與緊鄰程式碼的既有契約不一致，而不是因為觀察到失敗：`fnj_class` 的註解宣稱「On failure the JNI exception is left PENDING」，越界分支卻沒有留下任何 exception，於是 `dispatch:` 在無 pending exception 時被抵達，`uncaught` 回傳 `res.threw = 1` 而 Java 端 `ExceptionOccurred` 為 NULL；0xB6 有 `FNJ_NULL_CHECK`，0xB7 沒有。不得把這兩項當成已證實的缺陷修復，也不得引用它們作為記憶體安全證據。

### strict 選取

S5 的門檻需要一個比 `skipped` log 更強的失敗路徑。`VmRewriter.run` 現在區分兩類選取來源：

| 來源 | 被拒絕時的行為 |
| --- | --- |
| `--vm-select` 明確列出 | 收集到 `explicitRejected`，掃描結束後拋 `IllegalArgumentException`，列出每個身份與原因，exit 非零 |
| `--vm-annotation` 或類別層級註解 | 仍記入 `result.skipped`，因為註解選取是發現過濾器而不是請求 |

這比 S5 本身更寬：任何原因的拒絕（monitor、`too large`、`initializer`、`LiftFail`、internal error）在明確選取下都變成 hard error。依據是 P1-T3 的「strict 缺漏必失敗」，以及 `VmRewriter.run` 既有的 `Unmatched vm selections` 先例。`--vm-suggest` 在 `if (suggestOnly) return result;` 提前返回，不受影響。

`scripts/build-benchmarks.ps1` 第 32 行的 `virtualized $selectionCount methods` 斷言在這個變更之後仍成立，因為 benchmark 的 8 個 kernel 不含 monitor。若日後 payload 加入 monitor 方法，該 script 會以 hard error 失敗，而不是靜默通過一個不完整的產物。

實測的拒絕訊息為單行 `IllegalArgumentException`，列出全部身份與原因：

```
Explicitly selected methods cannot be virtualized: [diff/MonitorReentrant#nested#(Ljava/lang/Object;)I:
uses monitors; the VM backend's lock emulation is not JVM-equivalent, use the native backend,
diff/MonitorReentrant#throwInside#(Ljava/lang/Object;)I: uses monitors; ...]
```

目前它以未捕捉例外與 stack trace 的形式離開 `Main`。P1-T4 的 per-method capability report 必須把它改成結構化輸出，本 ADR 不提前規定其格式。

### 明確拒絕

| 項 | 門檻 | 理由 |
| --- | --- | --- |
| S5 | VM 後端拒絕任何 Code 含 monitorenter（0xC2）或 monitorexit（0xC3）、或 access flags 含 `ACC_SYNCHRONIZED` 的方法。拒絕必須是 hard error，不是 `skipped` log | 純 Java 執行期無法同時提供身分鍵、與未受保護程式碼互斥、以及 `wait`／`notify`。native 後端四項全 match，所以 monitor 的能力歸屬 native |
| S9 | 兩個後端都拒絕 body 含 signature-polymorphic 呼叫的方法。native 側加在 `Serializer.scanMethod`，vm 側加在 `VmRewriter.eligible`；共用判定在 `net.allenpixel.nativetool.classfile.SignaturePolymorphic` | 沒有任何後端能連結它，所以不像 S5 有「改用 native」的選項。方法只能留為 bytecode，而工具必須在轉換期說出來，而不是交出一個 exit 0 然後執行期拋錯的 jar |

判定集合不靠手寫清單。`MethodHandle` 只有 `invoke` 與 `invokeExact` 兩個 signature-polymorphic 方法，`invokeWithArguments` 是普通方法、兩個後端都能執行，因此不得一併拒絕。`VarHandle` 的 signature-polymorphic 方法恰好是它的 access mode，所以名稱集合由 `VarHandle.AccessMode.values()` 的 `methodName()` 取得。工具以 Java 17 編譯，這個 enum 一定在。

S9 的門檻加在 native 側之後，`--vm-nativeize-runtime` 的行為跟著改變，而且方向是變好。VM 執行期共有三個 signature-polymorphic call site，全部在 `VM.java`：

| 行 | 原始碼 | call site 描述符 | 門檻前的失敗 |
| --- | --- | --- | --- |
| 239 | `mh.invoke(args)`，位於 `run` 的 CALL 分派 | `([Ljava/lang/Object;)Ljava/lang/Object;` | `GetMethodID` 找到宣告方法，JNI 走 reflective 路徑 → `UnsupportedOperationException` |
| 522 | `mh.invoke(recv)`，位於 `fieldGet` | `(Ljava/lang/Object;)Ljava/lang/Object;` | `GetMethodID` 找不到 → `NoSuchMethodError` |
| 532 | `mh.invoke(recv, v)`，位於 `fieldPut` | `(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;` | `GetMethodID` 找不到 → `NoSuchMethodError` |

`VM.java:638` 的 `Method.invoke` 是普通方法，不在判定集合內，不受影響。

這三個方法走 auto 選取，`JarRewriter.process` 對 auto 的拒絕是 `continue` 而不是 throw，於是它們不再被 native 化，保留原本的 Java body，其餘執行期方法照常轉換。`VM.run` 回到 Java 之後 spread handle 由 JVM 自己連結，UOE 消失。實測的執行期 native 化數量由 40 降為 37，每個 fixture 一致：

| fixture | 門檻前 converted | 門檻後 converted | 選取數 | 執行期 native 化 |
| --- | --- | --- | --- | --- |
| super-call | 43 | 40 | 3 | 40 → 37 |
| super-bridge-collision | 43 | 40 | 3 | 40 → 37 |
| pop-reference | 46 | 43 | 6 | 40 → 37 |
| new-object-args | 49 | 46 | 9 | 40 → 37 |

`super-call` 與 `super-bridge-collision` 在加門檻後 vm-native 由 run-failed 轉為 match。

這不等於 `--vm-nativeize-runtime` 已通過驗收。它現在是部分 native 化，三個最熱的方法（`run` 的呼叫分派、`fieldGet`、`fieldPut`）留在 Java，而這三個正好是 VM 執行期最頻繁走的路徑。語意正確，效能未測。`docs/vmplan.md` 第 20 行宣稱的「測試通過」在效能量化之前不得沿用。P1-T4 的 capability report 必須回報 VM 執行期實際被 native 化的方法數，harness 已以 `nativeRuntime` 欄位記錄該值。

這會減少 VM 後端目前接受的方法集合。`Serializer.scan` 現在透過 `ONE_BYTE` 接受 0xC2／0xC3，native 路徑必須繼續接受。門檻只加在 VM 側。

依 P1-T3，explicit `--vm-select` 指到這類方法時必須以非零 exit 失敗並列出身份；`--vm-annotation` 與 auto 選取則把它們排除在候選之外，不計入請求分母。

### 不在本輪處理

S8 全項、`local-refs` 的 `PushLocalFrame` 累積、以及 GC／classloader 互動。`CLASSES` 的 strong cache 屬 ADR-008。

`--vm-nativeize-runtime` 在當時 S9 門檻之後已量化為 37（前文表格及 runtime-coverage/report.json）；原「未量化」句子有誤。讓 VM 執行期的橋接呼叫真正可被 native 化，需要把 `VM.run` 的 MethodHandle 分派換成 JNI 可直接呼叫的形式，那是後端設計變更，不是 P1 的修復範圍。

## Java 語意影響

S1～S4、S6、S7 的修復方向都是讓轉換後的行為更接近 plain JVM，沒有引入新語意。S5 與 S9 的門檻減少被接受的輸入，不改變已被接受方法的行為。

S9 的門檻對既有產物有一個可觀察的副作用：`--vm-nativeize-runtime` 的輸出 jar 中，VM 執行期含 signature-polymorphic 呼叫的方法不再被標記為 `ACC_NATIVE`，因此輸出的 class file 位元組與門檻之前不同。這些方法是 `ACC_PRIVATE | ACC_SYNTHETIC` 或執行期內部方法，外部程式碼無法引用，不構成 ABI 變更。

修復後 `overflow-wrap` 的 25 項與 `super-call` 的 3 項必須繼續 match，`monitor-*` 四項在 native 必須繼續 match。任何一項退步即為 regression，不得以「本來就壞」為由接受。

bridge 名稱變更會改變輸出的 class file 位元組。這不是 ABI 變更：`v$N` 是 `ACC_PRIVATE | ACC_SYNTHETIC`，`JarRewriter.eligible` 拒絕 `ACC_SYNTHETIC`，外部程式碼無法引用。但 [ADR-001](ADR-001-baseline-and-budgets.md) 的 `--vm-seed 20261012` 可重現性檢查（`RuntimeSelectionCheck`）比對的是 `program`、`wCount`、`rCount`、`pcMap`，不含 bridge 名稱，所以該檢查不受影響。

## 對 ADR-001 預算的修訂

[ADR-001](ADR-001-baseline-and-budgets.md) 第〈效能目標與預算〉節的 invoke 與 exceptions 兩項以 2026-10-13 的實測值作依據，而那輪測量的 payload 不含任何物件參數建構子、multianewarray、monitor，或捨棄 reference 的呼叫。本輪證明這四類在 VM 後端分別是硬失敗（S4）、靜默錯誤（S3）、語意不等價（S5）與靜默跳過（S6）。

因此 ADR-001 的 `tiny`、`invoke`、`exceptions` 三個微方法預算仍對其自身 payload 有效，但不得被引用為「VM 後端呼叫成本已定案」。P2 的 typed bridge 必須在 S4 修復後重新測量含物件參數建構子的呼叫成本，屆時以新 ADR 修訂 25 ns 上限。

`array` 的 240.002 B/op 與 vm-nofold 的 2,499.7 ns 取自不含 multianewarray 的 payload。S3 修復後 `array` 必須重測。

## 必要驗證及其原始資料

| 檢查 | 命令與結果 |
| --- | --- |
| 工具 jar 與原始碼同步 | `find facet-native/src -newer facet-native/build/libs/facet-native.jar -type f` 回 0 個檔案 |
| native 全矩陣（10 fixture） | `python scripts/differential-check.py --modes native --out differential/build/full-native --keep`，match=8、mismatch=1、run-crashed=1 |
| 新 fixture 雙模式 | `python scripts/differential-check.py --modes vm,native --fixtures super-bridge-collision,pop-reference,new-object-args --out differential/build/new-fixtures --keep` |
| 修正前三模式全矩陣（13 fixture） | `python scripts/differential-check.py --modes vm,native,vm-native --out differential/build/matrix-pre-fix`，tool jar sha256 前 12 碼 `0256986376b7`。vm：match=4、mismatch=5、incomplete-selection=2、run-failed=2。native：match=11、mismatch=1、run-crashed=1。vm-native 全 13 項 incomplete-selection，該欄無效，原因是覆蓋率斷言的分母錯誤，見下 |
| 修正後三模式全矩陣（13 fixture） | `python scripts/differential-check.py --modes vm,native,vm-native --out differential/build/matrix-post-fix --keep`，tool jar sha256 前 12 碼 `dac4c1c6b7aa`。vm：match=9、reject=4。native：match=13。vm-native：match=2、reject=4、run-failed=7 |
| S9 fixture 三模式 | `python scripts/differential-check.py --modes vm,native,vm-native --fixtures method-handle-call --out differential/build/mh-call --keep`（門檻前，run-failed×3）與 `--out differential/build/mh-gate`（門檻後，convert-failed×3，訊息見 S9 節） |
| S9 門檻後三模式全矩陣（14 fixture） | `python scripts/differential-check.py --modes vm,native,vm-native --out differential/build/matrix-post-sp-gate --keep`，tool jar sha256 前 12 碼 `2514e7a1283b`，exit 0。vm：match=9、reject=5。native：match=13、reject=1。vm-native：match=9、reject=5 |
| `--vm-nativeize-runtime` 覆蓋率 | `python scripts/differential-check.py --modes vm-native --fixtures super-call --out differential/build/runtime-coverage --keep`，`nativeRuntime = 37`（門檻前 40） |
| `--release 8` runtime 與 seeded lifting 回歸 | `gradle :facet-native:verifyRuntimeSelection` → `Runtime selection and seeded lifting regressions passed` |
| 崩潰證據 | `differential/build/full-native/wide-params/run-native/hs_err_pid42168.log`，49,358 bytes |

修正前那一輪的 vm-native 欄位不得引用。當時 harness 的 vm-native 模式沒有傳 `--select`，而 `Main.java` 在 `if(!opts.containsKey("select"))` 時直接把 VM 產物搬到目的地，native pass 從未執行。修好之後覆蓋率斷言又以 `[facet-native] converted N methods` 的 N 對比選取數，但 `--vm-nativeize-runtime` 會額外轉換注入的 VM 執行期方法（目前建置約 40 個），分母不是 harness 能知道的值，於是 13 項全數誤判為 incomplete-selection。斷言改為以 `work/conversion-report.txt` 的逐身份 `original => dest` 行比對，該檔案由 `Main.java:100` 從 `selection.resolved` 寫出，只列 explicit selection，永遠不含 auto selection 的執行期方法，所以在三種模式下都是正確的分母。工具自報的 converted 數減掉這份身份清單的長度另記為 `nativeRuntime`，那就是 `--vm-nativeize-runtime` 實際 native 化的執行期方法數。`scripts/build-benchmarks.ps1` 第 32～33 行的既有斷言沒有這個問題，因為它只在 `$mode -eq 'native'` 時檢查 converted 數。

`differential/build/` 為 git-ignored 的產物目錄。上表引用的每一輪都已以 `scripts/archive-differential-evidence.py` 複製到 `.evidence/native-optimize/20261014-023510-f918b119/`，含 1,048 個文字檔、388 KB，其中兩份是 `.gitignore` 的 `hs_err_pid*.log` 規則擋在 git 之外的崩潰日誌；該目錄另有 `MANIFEST.json` 記錄分支、HEAD、11 個 run 與 tool jar SHA-256，`sha256sum -c` 對封存副本與 `differential/build/` 原始樹都是 1,048 個全數相符、exit 0。封存是唯讀複製，未刪除或移動任何來源。jar、DLL 與 class 檔不在封存內，由記錄的 HEAD 加工具 jar hash 重建。P1-T7 要把這個步驟接進流程，本輪先以手動執行留下證據。

本 ADR 未執行任何效能測量。所有 match／mismatch 判定都是語意判定，不是效能判定。

## 回滾點與方式

回滾點為本 ADR 撰寫時的 `codex/native-optimize-project` HEAD。[08-Roadmap-and-Tasks](../08-Roadmap-and-Tasks.md) P1 規定回滾單位是 capability gate、policy parser／CLI 與語意修正各自獨立，本輪不含 policy parser，所以分成四個 commit：

| commit | SHA | 內容 | 檔案 |
| --- | --- | --- | --- |
| 差異 harness 與 corpus | `d185a16` | 測量裝置，不含產品程式碼 | `scripts/differential-check.py`、`scripts/gen-capacity-fixtures.py`、`differential/fixtures.json`、`differential/fixtures/**` |
| 本 ADR | `81cbee8` | 門檻與判定，先於產品程式碼 | `docs/Native-Optimize-Project/adr/ADR-003-*.md` |
| 語意修正 | `9ea2ed6` | S1、S2、S3、S4、S6、S7、D1、D2 | `VM.java`、`Lifter.java`、`jnic_interp.c`、`VmRewriter.java` 的 `addBridges`／`retargetSuperConsts` |
| capability gate | `f918b11` | S5、S9 與 strict 選取 | `SignaturePolymorphic.java`、`Serializer.java`、`VmRewriter.java` 的 `eligible`／`bodyReason`／`explicitRejected` |

`VmRewriter.java` 同時含有語意修正與 gate，因此以 hunk 分離入兩個 commit：`addBridges` 與 `retargetSuperConsts` 屬語意修正，`eligible`、`bodyReason`、`explicitRejected` 與 `SignaturePolymorphic` 的 import 屬 gate。兩個 commit 各自可單獨編譯，revert gate 不會連帶 revert S7 的 bridge 修正。`9ea2ed6` 已以獨立 worktree 建置驗證過這一點。

三個 tool jar hash 對 commit 的可重現性不同，引用測量結果時要分清楚。`2514e7a1283b` 是在 `f918b11` 的樹、工作區乾淨的狀態下建置的，也是封存當時磁碟上的 jar，最終矩陣與 `nativeRuntime = 37` 都以它為準。`dac4c1c6b7aa` 含有 S1～S7 與 S5 門檻但沒有 S9，那個組合是為了先量出 S5 的 reject 行為而暫時存在的，不對應任何單一 commit，checkout `9ea2ed6` 或 `f918b11` 都重建不出來；它支持的判定只有第二張表，而第二張表的結論已由第三張表在 `2514e7a1283b` 上重新量過。`0256986376b7` 是修正前的 jar，其 `facet-native/` 樹與 `d185a16`、`81cbee8` 完全相同（`git diff --stat d185a16 81cbee8 -- facet-native/` 為空），只用於第一張表。

依 P1 的「新增測試通常保留；若 runtime revert，保留揭露缺陷的報告，不能刪測試掩蓋問題」，revert 語意修正或 gate 時 harness 與 fixture 一律保留，`differential/fixtures.json` 的 `expect` 改回反映 revert 後的實際行為，而不是刪除 fixture。

[01-Git-and-Delivery](../01-Git-and-Delivery.md) 禁止把 `git reset --hard`、`git clean -fd`／`-fdx`、刪分支、強制推送與覆寫標籤當成本計劃的一般回滾方法。

## 取代／被取代的 ADR

本 ADR 修訂 [ADR-001](ADR-001-baseline-and-budgets.md) 的 invoke、exceptions 與 array 預算的適用範圍，如〈對 ADR-001 預算的修訂〉節。不取代其分母數值。

| ADR | 時點 | 需修訂本 ADR 的部分 |
| --- | --- | --- |
| ADR-002 policy schema | P1 | S5 的 monitor 門檻與 S9 的 signature-polymorphic 門檻都必須以 schema v1 的 capability 欄位表達，不得只留在程式碼。S9 尤其需要，因為它在兩個後端同時成立，schema 若只表達單後端能力會漏掉 |
| ADR-008 integrity／cache | P7 | S8 的 `CLASSES` strong cache；若改為 weak 或可清除，需重新判定 classloader 洩漏 |
| ADR-005 arena 預算 | P2／P5 | S1 的 `args[256]` stack 成本若改由 arena 支應，需重新判定 |
| 若日後實作 signature-polymorphic 連結 | 未排程 | S9 的門檻應移除，`method-handle-call` 的 expect 由 reject 改回 match，`--vm-nativeize-runtime` 的三個執行期方法可重新 native 化，屆時需重測 VM 呼叫與欄位存取成本 |

## 2026-10-14 收尾補充

前文的本輪指早先 T1 稽核，歷史 source／artifact 及未重現項保留。新 C1 修正 bridge 的串連改名，10 seed 三模式雙 JDK 通過；C4 的 owned-local handles 在別名／handler／callback／GC 下補驗，8 個 JVM 各 400 萬迭代無專案 local-ref warning。Native arithmetic 已改用無 signed-overflow／left-shift UB 的 wrapping 操作，原始 bytecode 先經 JVM linkage 與 ASM 檢查。這些不等於全部 memory-safety 或 lifecycle 驗收。

D1 有實際 C interpreter＋JNI function-table fault injection，驗證越界 class index 保留 pending InternalError；D2 有合法 Java 8 B7／null receiver 專測，三模式雙 JDK 保留 NPE 與先前副作用。D2 僅覆蓋合法可解析 target，其他 resolution-vs-null 順序仍待驗。新並行 spec publication 的 ClassCastException 反例與縮減也已保存並修復。

新增 caller-sensitive gate 後，super-call 的 runtime auto Native 為 31；這不回改歷史 37／40。VM.run、fieldGet／fieldPut、部分 lookup helpers 仍有 Java body。機讀 report 用 actual conversions 與 candidate artifact 檢查，歷史 selection.resolved 計數法不再作充分證據。S8 剩餘訊息／特殊 allocation、shared loader／卸載與受控 litmus 仍使 P1 維持 partial。最新狀態與 hash 見 [歷史交付摘要](../P0-P1-REVIEW-ARCHIVE.md)。

## 2026-10-15 取代當前能力結論

R1／R2 改用原 caller Lookup 與 caller ClassValue／實際 Pool context；R3／R4 與 instance fields／calls、cast、class／constructor access 由原 caller Java helpers 保留 JVM 語意。protected receiver type、已知 null、不可達指令、constructor／NEW 錯誤順序均有正式 fixture。Lookup.in 對合法 shared-loader enclosing metadata 的額外 ICCE 已重現並以 accessClass／Java 8 runtime-package 檢查修正。

S8 不再只有閱讀證據：加入 resolution-order、memory-model、loader-lifecycle、error-observation、protected-access、constructor-access；完整 32 fixtures 雙 JDK 三模式，各 78 執行相符／14 轉換拒絕／4 未選取。weak JNI class cache、per-invocation TLS roots、重入與 unload 清理後，8 JVM 各 4M 迭代的 post-GC heap／程序 private bytes／working set 都通過固定界限。JNI 診斷保留且依明列 JDK first frame 分類；不是全面 memory-safety 或所有環境無洩漏的證明。

Native 註冊名稱已移除 1 KiB buffer，1,039／1,409 bytes ASCII owners 與 interface NEW 的 8 組執行通過。Native loader 同 artifact／loader precondition 由註冊 guard 執行，雙 JDK 6 cases 通過。VM monitor 與兩後端 signature-polymorphic 拒絕保持；synchronized 只走 JVM entry。

本輪 super-call auto runtime 59 列：33 converted、26 refused／Java；歷史 31／37／40 不回改。run、fieldGet／fieldPut 與部分 Lookup helpers 留 Java。新成本已用相同工具的 66 個 Full JMH points 量測，效能與防護分開記錄。上述功能證據關閉本輪 P1 已知缺口；不啟動 P2、不宣稱 P7 或 promotion。
