# 原生自訂 VM、ABI 與 JNI

## 1. 新路徑與 legacy 路徑

新後端從 Verified IR 生成自訂 register program，原生 runtime 直接執行該 ISA。不得透過 Native 轉換 Java `VM.run` 來實現新後端；既有 `--vm-nativeize-runtime` 保留為 legacy 功能及比較對象。

建議新增工具端 `nativevm/NativeVmEmitter`、`NativeVmSerializer`、`BridgeEmitter`，以及 `src/main/resources/nativevm/` 的 C runtime／ABI header。先沿用既有 Toolchain／打包 infrastructure，避免同時重寫整個 JNI loader。新增程式名稱屬待實作設計。

原生數值 register、PC、call stack、fault map 都位於 native storage。REF register 保存受管理的 JNI reference handle，不是 Java `Object[]` 的索引讀寫代理。每條 primitive 指令不呼叫 JNI、不讀取 Java register array。

## 2. ABI v1

第一版採固定 endian 的版本化 binary schema 與 x64 target。所有欄位明確規定位寬、對齊、長度、上下限，不能直接序列化 C struct 的 padding。建議序列化 little-endian、u32 索引、u64 primitive bits，載入時解成驗證過的 native 結構。

| 結構 | 欄位／約束 |
| --- | --- |
| artifact header | magic、ABI major/minor、target、build ID、policy hash、ISA schema ID、總長度 |
| method record | 精確 identity hash、code offset/size、W/R register counts、parameter layout、return kind、region policy |
| handler／fault map | instruction site 到原始 PC，handler 順序、範圍及 catch type token |
| callsite record | invoke kind、typed signature、合法 bridge、lazy resolution slot、可能內部目標 |
| native frame | method/context token、PC、fault site、primitive bank、REF bank、parent、return／throw state |
| runtime context | 驗證過的 program、不可變政策、weak class cache、bridge table、生命週期 state |

輸入所有 offset/length 以 checked arithmetic 驗證，確認 branch 落在指令起點、register 在範圍內、program 終止條件合理。未知 ABI major、目標不符、hash／驗證失敗，均在執行前拒絕。

context handle 採 opaque ID＋generation／lease 檢查，不把未檢查的任意 `jlong` 當指標解參照。只有合法 stub 能取得 context，但 runtime 仍要防止已釋放 handle、跨 context 及重複釋放。

Java stub 的第一版按方法簽名生成 typed native entry。輸入直接使用 JNI primitive 型別及 jobject；內部轉為 native frame，不建立 boxed argument array。大量方法造成 code-size 問題時可改共用 entry／signature adapter，但不能退回逐指令 Java heap register 存取。

## 3. dispatch 與 internal call

先寫可攜的 switch 解譯器，作為 native oracle 與跨平台基線。正確後再比較 computed goto／threaded dispatch、handler 排列、superinstruction。GNU labels-as-values 是 compiler extension，需 toolchain capability 檢查與 switch fallback。[GCC 文件](https://gcc.gnu.org/onlinedocs/gcc/Labels-as-Values.html)

兩個受保護方法之間若可證明 static/private/final 等 dispatch 條件，且位於相同 context、符合 class init、access、caller-sensitive 及同步規則，可用 native VM internal call 推入子 frame。v1 的已解析目標必須不帶 `ACC_SYNCHRONIZED`；flags／實際目標無法確認時走 JVM 入口。子呼叫傳 typed register，正常回傳及 throw 都不經 Java stub。

`static synchronized`、`final synchronized`、`private synchronized` 及其他 synchronized 目標，v1 一律經原方法的合法 JVM invocation／stub，不直接進 native body；AOT body call 套用相同規則。方法級同步由 JVM invocation 管理，繞過 stub 會繞過此保證。[JVMS 同步規範](https://docs.oracle.com/javase/specs/jvms/se17/html/jvms-2.html#jvms-2.11.10)

日後要支援 internal synchronized call，需另建 ADR 與實作 instance receiver／static defining Class monitor、重入、Java 混合呼叫、wait/notify、正常／例外 unwinding 的取得及釋放；在完整驗證前不得放寬 v1 gate。僅呼叫 JNI MonitorEnter 或通過單執行緒 benchmark 不算完成。

一般 virtual/interface call 仍必須保持 JVM 動態 dispatch。不能只因 method table 出現該 owner/name 就直接跳到 native body。需要 guard 的特殊化以實際 receiver class 驗證，miss 回到等價 Java bridge；guard 本身不改保護政策。

保留呼叫深度／arena bytes 上限與 overflow 行為。跨方法 exception unwind 必須先尋找子方法 handler，再回到 caller 的 callsite fault PC。不要用 C stack 無限制遞迴掩蓋資源限制。

## 4. JNI reference 與 GC

REF register 的 handle table 屬當前 JNI 呼叫及執行緒。`0` 表示 null。handle 綁定有效的 jobject local reference、owner generation 及存活狀態。move／phi 可共享 handle；釋放以 liveness／所有權管理，不能在另一個 live register 仍使用時 DeleteLocalRef。

JNI reference 不等於 Java 物件實體地址，不能做裸指標追蹤、跨執行緒保存或用指標相等實現 Java `==`。不同 jobject reference 可能指向同一物件；使用 IsSameObject 或經驗證的身份管理。

JNI entry 建立受控 local frame，處理 PushLocalFrame／EnsureLocalCapacity 失敗。迴圈中新產生的 local references 按死值清理，避免只靠入口一次 PushLocalFrame(1024) 撐住無限迴圈。

第一版 internal VM call 共用頂層 JNI root arena，子 frame 記錄自己新增／持有的 roots，返回時釋放不再存活的 roots。禁止每個 block 隨意 PopLocalFrame，讓 parent 的 live jobject 失效。跨 local-frame 邊界的回傳物件必須以 PopLocalFrame(result) 或明確 promotion 保持有效；其他 live roots 必須一起有合法保存策略。

Java callback 可再次進入 native VM。重入使用新的 invocation arena／lease；外層 references 在 callback 期間仍有效，不共用活動 frame。GC 壓力測試須在 callback、例外及 loop 中觸發。

global reference 僅用於確實需要長期存活的物件，明確列出建立、持有與釋放者。class cache 優先使用 weak global class references，使用前 NewLocalRef pin 住 class；若弱參照失效，重新解析，不能沿用失效 class 對應的 method/field ID。

JNIEnv 僅在當前執行緒／呼叫期間使用；不能存入全域 context 讓其他執行緒取用。v1 不新增原生工作執行緒，所有執行由 Java 呼叫進入。[JNI 設計文件](https://docs.oracle.com/en/java/javase/17/docs/specs/jni/design.html)

## 5. classloader 與 context 生命週期

context 綁定實際 owner class／defining loader，不能以 class 名稱作唯一識別。Java 端 ProgramContext 與注入 stub 隸屬相同受保護產物；原生 cache 不得用強 global owner reference 形成永久 root。

建立 context 時取得 lease。每次 entry 由有效 Java owner/context 物件作 JNI 引數，使該 invocation 期間的 owner 可達，native acquire/release 以原子 state／refcount 管理。清理不允許與 active invocation 同時釋放 program／cache。

Java 8 的非作用中 context 清理可使用 PhantomReference＋ReferenceQueue；cleanup state 只持 native token，不反向引用 referent／loader。先把 state 標為 closing，等待 active lease 為零，再刪除 native weak/global refs 與儲存空間。清理是否實際完成要由反覆建立／釋放 classloader 的測試驗證。

多個 classloader 載入同一 native library 的 JVM 限制須實際測試。v1 沿用各產物獨立注入、按 loader／artifact 分開載入及註冊的方式，不假設全域單 DLL 可以服務任意 loader。DLL 的檔名、暫存路徑、註冊 class 與 context token 都納入身份。

## 6. Java 呼叫、field 與初始化

一般操作優先透過合法 caller context 生成的 typed Java bridge。JNI 使用精確 `Call<Type>MethodA`／static/nonvirtual 類型及 stack/scratch `jvalue`，不裝箱 primitive。bridge 內再依原 bytecode 的 access／dispatch 語意處理。

同步目標的 bridge 必須呼叫保留 ACC_SYNCHRONIZED 的 JVM 入口。caller-sensitive 目標使用 [03 的原 caller 規則](03-Java-VM-Runtime.md)，不能從 native 共用 helper 或錯誤 Lookup 重新建立語意不同的呼叫。

不在整個 context 載入時預先解析所有 class／field／method。GetStaticMethodID 等解析 API 可能涉及初始化，須保留原操作第一次執行的時點；未能證明等價時由 Java bridge 處理。

volatile、monitor、constructor、invokedynamic 初期走已驗證 bridge 或明確拒絕。JNI MonitorEnter/Exit 若加入，需測試與 Java intrinsic monitor、wait/notify 的互通及異常 unwinding；不能只看 JNI API 存在就開啟支援。

constructor 的未初始化物件與 invokespecial 規則另外設計。v1 不以 Unsafe／AllocObject＋任意 constructor 呼叫宣稱支援所有 new。unsupported 方法在產物生成前被拒絕，strict 不 fallback。

## 7. pending exception 狀態機

每個會拋例外的 JNI 操作前記錄 fault site；操作後檢查 pending exception。成功才寫入 result register。不得讀取 JNI 失敗後未初始化的輸出值，也不得在已有 pending exception 時繼續一般 JNI 操作。

取得 Throwable 並在合法時機清除 pending state，按原 handler 表分派。找到 handler 時保持 locals、清空等價 operand state、把 Throwable 放入 exception register；無 handler 就 unwind 或重新 Throw 至 Java caller。

catch type 解析本身失敗、bridge 拋出例外、OOM、class init 失敗等都要依 JVM 規則處理，不吞掉或用任意 IllegalStateException 取代。runtime 格式錯誤與 Java 目標例外分開記錄，避免被應用程式 catch 意外當成正常流程。

## 8. 原生記憶體與故障

primitive frame 使用有上限的 native arena。按深度配置，暖機後重用；記錄 allocate count、retained bytes、峰值與釋放量，Java heap 0 B 不表示 native 零配置。

內部 program 驗證後可減少重複檢查，但仍檢查外部長度、callsite／context 邊界及已釋放 token。以 native 單元測試／fuzz 測不合法 program；可用工具鏈下另跑 ASan／UBSan 等診斷組態，該組態不拿來當正式效能結果。

P5 的 primitive subset 與 P6 的 Java 互動分別交付。保留 legacy runtime，使用獨立 backend 選項與 report；只有新 ABI 且完整通過該能力集合，才允許 P10 調整預設值。
