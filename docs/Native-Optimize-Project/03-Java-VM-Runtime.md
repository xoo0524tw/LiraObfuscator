# Java VM 執行期與型別化橋接

## 1. 主要修改位置

2026-10-17 補充：逐步實作與驗收以 [P2 詳細開發計畫](P2-DEVELOPMENT-PLAN.md) 為準；本文件保留初始架構方向。P1 已建立 caller ClassValue／實際 Pool 的 Context 隔離，第 4 節的全域 cache 描述屬初始動機，不是目前仍未修改的狀態。

現有 [Frame.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/Frame.java)、[VM.java](../../facet-native/src/main/loaderjava/net/allenpixel/vmrt/VM.java)、[VmRewriter.java](../../facet-native/src/main/java/net/allenpixel/vmtool/VmRewriter.java)、[CodePoolGen.java](../../facet-native/src/main/java/net/allenpixel/vmtool/CodePoolGen.java) 是 P2 的入口。第一版不需要等待完整 IR；P3 後沿用相同生命週期與 bridge 契約。

## 2. 可重入的 Frame 儲存空間

新增 `FrameArena` 與 `InvocationContext`，由每執行緒持有不同的 arena。arena 按呼叫深度取得 frame，不能每執行緒只放一個 frame，否則遞迴及 Java callback 重入會覆寫外層資料。

`acquire(methodShape)` 檢查容量並取得 depth 對應的 frame，初始化 `returned`、`ret`、`retW`、monitor／scratch／fault state。必要時擴充陣列，既有 frame 不可在仍使用時被借給其他呼叫。第一版深度上限與快取容量由設定固定，超出時使用可控配置或明確資源例外，不能覆寫。

stub 取得 frame 後直接填 primitive raw bits 及 references，呼叫 VM。回傳時先讀取結果到 JVM local，再在 finally 釋放 frame。所有正常 return、throw 與 bridge 失敗都要走 cleanup；產生 bytecode 後必須重新計算或正確生成 exception table／StackMapTable。

以下為設計偽碼，並非現有 API。

```java
Frame f = arena.acquire(shape);
try {
    writeParameters(f);
    vm.run(context, codeId, f);
    return readTypedResult(f);
} finally {
    arena.release(f);
}
```

`release` 清除實際使用過的 references、reference return、scratch、例外及 monitor 記錄。敏感 primitive slot 按政策清除。不能每次完整清除巨型快取陣列，也不能只重設 depth 卻留下強參照。

零初始化可省略的條件是 verifier 證明每個 slot 在讀取前已有定義，包含 handler 路徑；未證明時必須維持正確初值。回收順序必須 LIFO，depth／owner 檢查失敗立即報錯。

限制每執行緒保留 bytes、depth 與單一大 frame 的容量，超過限制的 frame 不保留。ThreadLocal 不得持有跨 classloader 的長期靜態根；context 與 arena 要有清楚的釋放策略。用長迴圈、執行緒池、遞迴及 classloader 卸載測試檢查保留量。

## 3. 呼叫橋接

現有 VM.INVOKE 建立 `Object[]`，primitive 裝箱後交給 `asSpreader` 形狀的 MethodHandle。新設計依 callsite 或簽名生成 `TypedInvoker`，直接從 frame 讀取 primitive／reference，直接把結果寫回 typed slot。

初期採 callsite 生成 Java bridge，bridge 的 Java 方法 descriptor 固定，例如 `(Frame)V`；bridge 內部以 JVM typed instructions 呼叫原目標，或使用具有精確 MethodType 的 `invokeExact`。bridge 本身可有 Frame 引數，但不建立引數 `Object[]`，不因通用入口而將 primitive 轉成 Object。

為控制 class 數量，同簽名可共用讀寫模板；不同 caller access context、invoke kind 及目標解析需求不能錯誤共用。橋接表把 callsite ID 對應至已安裝 adapter，第一次解析與每次呼叫的成本分開測量。

生成 bridge 時檢查以下情況。

| 路徑 | 實作要求 |
| --- | --- |
| invokevirtual/interface | 維持 receiver 的動態 dispatch；不能僅依宣告 owner 直接呼叫保護方法 |
| invokespecial／super | 在具合法 caller 身份的類別生成橋接，維持非虛擬語意；不要用普通 virtual invocation 代替 |
| static | 維持 target class 初始化時點與失敗語意，不在整個 pool 初始化時預先觸發所有目標 |
| private／package access | 依原 caller 權限建立；禁止靠全域 setAccessible 擴大存取能力 |
| primitive | descriptor 精確區分 boolean／byte／char／short；float／double 使用 raw bits 轉換 |
| reference | 型別檢查、null 與回傳 cast 在正確位置執行，保留可觀察例外 |
| target exception | 傳回／拋出原 Throwable；若使用反射相容路徑，不能把 InvocationTargetException 當原例外 |
| caller-sensitive | 保留原 caller class／defining loader／必要 Lookup 身份；共用 helper 不能代替原呼叫者 |

Native 不可透過反射直接呼叫 signature-polymorphic `MethodHandle.invoke/invokeExact`。Java bridge 內的 bytecode 呼叫可承載其精確 descriptor；`invokeWithArguments` 僅能作明確標示的相容性路徑，不作零裝箱熱點目標。[MethodHandle 官方文件](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/lang/invoke/MethodHandle.html)

field 路徑另生成 typed getter／setter，避免 primitive 進出 Object。volatile field 先交給 JVM 執行，直到 Native 後端有證據能保持記憶體模型。

### 3.1 caller-sensitive capability

caller-sensitive 與存取權檢查分開分類。P1 建立依目標 JDK 版本核對的 API 清單及轉換規則，至少涵蓋 `Class.forName(String)`、`MethodHandles.lookup()`；不可只依 JDK 內部註記或類別名稱猜測已支援。未知或無法確認的 caller-sensitive 路徑標為 unsupported，strict 選取在生成前拒絕。

v1 優先在原 caller class 內生成 bridge，讓真正的 caller-sensitive 呼叫指令位於同一 defining class／loader。共用模板可以用於生成程式碼，但執行中的共用 helper／另一個 synthetic class 不能取得原 caller 身份。不能把 `Class.forName(String)` 任意改成只帶 loader 的 overload 就假設初始化、例外與 caller 行為等價。

若透過 MethodHandle 呼叫，需用具原 caller 身份與所需完整權限的 Lookup 建立 target handle。`lookup().in(originalClass)`、publicLookup 或在共用 helper 中建立 Lookup 都不自動等價；runtime/cache key 包含 caller class、loader 與 Lookup 身份／權限，不能只按 target descriptor 共用。[Lookup 官方說明](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/lang/invoke/MethodHandles.Lookup.html)

測試以不同 classloader 定義同名類別，確認 forName 的 Class 身份、初始化及錯誤；另檢查 lookupClass、private member access 與必須拒絕的跨 caller 存取。Java VM、Native VM、AOT 都使用同一 capability gate；reflection／JNI 轉接若改變可觀察 caller 語意且無法證明等價，拒絕該路徑。

## 4. 安裝、快取與併發

現有 VM 有全域 pool／xkey 與字串名稱 class cache。新設計用不可變、版本化 `ProgramContext` 綁定一組受保護產物、owner classloader、政策及 callsite 表。stub 明確取得正確 context，不能讓第二次 install 覆寫第一個產物的 program。

class／method identity 包含 defining loader；同名 class 在不同 loader 不能共用解析結果。快取預設隸屬 context，不以全域 String key 保存強參照。若用 weak map，檢查 value 不會反向強參照 key，造成弱鍵無法回收。

callsite 安裝以安全發佈方式完成，使用 immutable entry、volatile／同步或等價機制；不要在共享 `Object[]` 內以無同步寫入可變型別狀態。解析失敗的快取也需維持 JVM 行為，不能吞例外再改呼叫其他目標。

`tick` 與完整性檢查改成明確的 per-context 策略。P2 不直接刪除檢查；P7 才以新驗證格式取代。debug 開關可在 context 建立時設定，但必須明確區分測試與 release，不能讓測試開關弱化發佈政策。

## 5. monitor 與初始化的前置檢查

現有 ReentrantLock 表不能作為 JVM monitor 等價的證據；WeakHashMap 也使用 equals/hashCode，不能假設符合物件身份鎖的需求。必須以 Java `synchronized`、`wait/notify`、重入、混合 Java／VM 存取及 IllegalMonitorStateException 測試核對。

Java VM 初期拒絕明確 monitorenter/exit 區域。方法本身的 ACC_SYNCHRONIZED 若保留於 JVM stub，可以保留方法級 JVM 鎖，但仍要驗證重入、例外釋放與 Native 邊界。需要 block monitor 時，先做結構化同步區域的 Java bridge 或其他可證明等價路徑；不能用一把自製 lock 宣稱全支援。

此方法級保證只在確實經過 JVM 方法呼叫入口時成立。v1 禁止對 `ACC_SYNCHRONIZED` 目標使用 VM internal call 或 AOT 直接 body call；必須經正確的 JVM invocation／stub，且保留該 flag。不能以 static/private/final 條件免除同步檢查，亦不能由一個未帶鎖的 bridge 直接呼叫 body 來繞過 stub。

constructor、未初始化物件及 clinit 初期使用 capability rejection，保留既有可用路徑的報告。若舊路徑未通過新語意測試，也不得將它列為 strict 的合格 fallback。

## 6. 可交付單位

分開提交 FrameArena、stub finally cleanup、typed invoke、typed field、context／cache。每項新增對應的真實語意測試，不只測新類別本身。

P2 先驗證正常與例外、遞迴、callback 重入、多執行緒及 classloader；再測小型算術、invoke、field、authorization 的配置量與耗時。record 原方法必要配置與執行期額外配置，不能把原本建立 String／Object 的成本算成 Frame 缺陷。

新功能初期各自可禁用，形成 `legacy`、`arena-only`、`typed-call-only`、`combined` 消融比較。消融 artifact 保持相同選取、保護政策及 seed；這些模式只供測試，release 必須符合政策。
