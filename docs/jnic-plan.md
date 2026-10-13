# Facet JNIC 式 Native 化實作計畫

> **效能驗證補充（2026-10-13）**：Windows Zig 環境與 JMH 基準已補齊，見
> [benchmark/README.md](../benchmark/README.md) 與 [本次報告](../benchmark/results/2026-10-13/report.md)。
> 本版仍為共用 C 直譯器，正式測量顯示明顯的分派／JNI 開銷；「Native」不能直接解讀為接近原 Java JIT 的效能。

> **狀態更新(2026-09-28):Phase 0-2 已完成並驗證通過!** `facet-native` 子專案已可運作:
> 序列化+共用 C 直譯器路線、clinit 重建、加密 blob、zig 編譯、loader 注入全部落地。
> 驗證:demo 測試程式 22 條檢查全過;「Facet 混淆 → facet-native」完整管線 22 條檢查全過。
> 剩餘:Phase 3 強化(見 §4)、Linux/macOS 目標、`--exclude` 介面完善。
>
> 2026-09-28 基於兩個參考實作的原始碼研究撰寫:
> - `D:\AwaMC 原始碼庫\Tools\OpenPhantomShield`(逐方法生成 C 程式碼路線)
> - `D:\AwaMC 原始碼庫\Tools\kboxObfuscator`(序列化位元組碼 + 共用 C 直譯器路線,附 DevLog 實戰教訓)

## 0. 目標

把 Facet 輸出 jar 中選定的方法,轉成 **ACC_NATIVE 方法**:方法體從 jar 消失、邏輯移進編譯後的動態庫,執行期由注入的載入器解密、載入、註冊。反編譯器只能看到 native 宣告,看不到任何實作。成功標準:Tenacity 以 light 級 Facet 混淆 → 經本工具 → 在 Windows 正常啟動且功能正常,反編譯產物中選定方法無任何可讀邏輯。

## 1. 兩條技術路線的比較(來自實測,不是理論)

| 面向 | OpenPhantomShield:逐方法生成 C | kboxObfuscator:序列化 + 共用直譯器 |
|------|------|------|
| 原理 | 每個方法生成一個 C 函式,運算元堆疊/區域變數在轉換期算好 slot 編號(`jvalue` 陣列),控制流用 goto | 方法體序列化成位元組陣列 + 常數池重映射成連續陣列,共用一個 ~200 個 handler 的 C 直譯器執行真正的 JVM opcode |
| 執行期效能 | 快(直接執行) | 有直譯開銷(實測可接受) |
| 穩健性 | 對非平凡方法**頻繁編譯失敗**(kbox 走過這條路後棄用,改直譯器) | 高——語言面只寫一次,方法內容只是資料 |
| 開發成本 | 高(每 opcode 的程式碼片段模板、slot 追蹤) | 中(一個直譯器 + 序列化器) |
| 反逆向 | 生成碼可讀性低 | 位元組流可再加密、隨機 symbol 名 |
| 已知限制 | `<init>` 不可 native、介面方法需代理、indy 要先降級 | maxStack/maxLocals 上限(固定 C 陣列)、JSR/RET 拒絕、indy 預設排除 |

**結論:採 kbox 路線(序列化 + 直譯器)為主體**。kbox 的 DevLog 是最有價值的情報——逐指令譯碼路線被他們實測淘汰;直譯器路線在 203 類別的 jar 上做到 49 秒全流程。若日後對熱點方法要極致效能,再按 PhantomShield 的模板法做第二後端(Phase 4)。

## 2. Facet 的既有優勢(比兩個參考者都強的起點)

- **自家 class 檔解析器**(`core/classfile/`)可直接讀寫 jar 內的 class 與常數池——兩個參考者都得依賴 ASM;我們序列化方法體、重映射常數池、改寫 ACC_NATIVE、注入載入器類別,全部用自家模型完成,不需要 ASM。
- 現成的 archive 讀寫(`core/archive/`)、註解基礎設施(`net.allenpixel.annotation/`)、jar 對照表與測試樣本(demo/SnakeGame.jar)。
- Facet 先跑完改名與輕度混淆再交給 native 後處理——註冊時用的是改名後的名字,順序天然正確(kbox 的鐵律:native pass 必須在改名之後)。

## 3. 系統組成(facet-native 後處理器)

```
facet.jar(已混淆) ──> 選取器 ──> 序列化器 ──> C 直譯器(共用,手寫一次)
                          │            │              │
                          │            │         編譯器整合(cl.exe / gcc,分片並行,-O1)
                          │            ▼
                          │      KBNL blob(加密 + 自訂 magic + 隨機 symbol)
                          ▼
               jar 改寫:方法體移除 + ACC_NATIVE + <clinit> 注入載入呼叫
                         + 注入載入器/執行期類別 + native.bin 資源
```

1. **選取器**:v1 用設定檔(`Class#name#desc` 白/黑名單 + 自動啟發式:≥10 條指令、上限、由大到小);之後加 `@Native`/`@NotNative` 註解。排除:`<init>`/`<clinit>`、abstract、bridge、invokedynamic 方法、JSR/RET、maxStack/maxLocals 超限(>256)。
2. **序列化器**:走訪 Facet 的 `MethodInfo`/`insn` 模型 → 輸出「opcode 流 + 平行常數池陣列(類別/欄位/方法/字串/int/long/float/double 各自 0-based 索引)」;LDC_W/LDC2_W 正規化、WIDE 支援;位元組流做 per-pc 加密(key 混淆,参照 kbox 的 FNV 式 keystream,與 C 端鏡像)。
3. **C 直譯器**(唯一手寫的 C 核心,約 2000 行):handler 表 + computed goto(gcc/clang)/函式指標表(MSVC);union slot 堆疊;例外表完整映對 JVM athrow 語意(清空堆疊→壓入例外→跳 handler,含 0xFFFFFFFF 全捕哨兵);所有 JNI 呼叫經類別/方法/欄位/字串快取(依呼叫者的 classloader 解析)。
4. **編譯器整合**:偵測順序 cl.exe → mingw gcc → gcc → clang;MSVC 需自動推導 INCLUDE/LIB(kbox 踩過「stdio.h not found」);gcc 路線把 stub 分片成每核心一檔、平行 `-c`、單次連結,**用 -O1 不用 -O2**(kbox:monolithic -O2 編了 50 分鐘;O1 快 2-3 倍、執行速度相同)。無編譯器時優雅降級(方法留在 Java),`failOnError` 可選。
5. **blob 打包與載入**:DEFLATE → 加密 → 自訂(偽裝過的)magic + salt/nonce/domainTag 標頭;**金鑰不放在 jar 裡**——執行期由硬體指紋 + domainTag 推導(kbox 的 KBNL 設計),解密失敗計數做枚舉保險絲;載入器靜態區塊解壓→暫存檔→System.load→刪除暫存(Windows 用改名再刪),進階模式可做記憶體內 PE 映射;註冊走 `JNI_OnLoad → RegisterNatives`,外加匯出 `registerNatives0(Class)` 兜底(自訂 classloader 下 FindClass 會失敗,這是 kbox 實測的坑);**每個帶 native 的類別其 `<clinit>` 都觸發載入**,不是只靠入口類別。
6. **jar 改寫**:方法體清空 + ACC_NATIVE + clinit 注入;載入器與執行期類別(ChaCha20、key 推導)以資源類別注入;注入的執行期類別必須以 `--release 8` 編譯(kbox 踩過:plain target=8 仍連結到 Java 9+ 符號,舊 JVM NoSuchMethodError)。

## 4. 分階段里程碑

- **Phase 0(半天)**:建 `facet-native` 專案骨架(Java 主體 + C 直譯器目錄),定設定檔格式;決策點見 §6。
- **Phase 1(核心 MVP,約 1-2 週)**:opcode 安全子集(算術/載入儲存/常量/基本 invokes 與欄位/基本陣列)端到端打通:SnakeGame 全流程 → 生成 blob → 載入 → 註冊 → 正確執行。不支援的 opcode 直接降級留在 Java。
- **Phase 2(穩健性,約 1-2 週)**:例外語意完整映對、MONITOR、全部陣列 opcode、字串池、寬索引;最大測試面:Tenacity 以 light 級 Facet 輸出後全量 native 化(排除 Mixin 相關類別——kbox 的 Mixin 崩潰教訓)。
- **Phase 3(強化,約 1 週)**:無金鑰 blob(硬體指紋推導)、暫存檔清除、C 原始碼層字面值加密與 IAT 手動化(選做)、執行期自我完整性檢查(選做,Windows)。
- **Phase 4(選做)**:PhantomShield 式逐方法 C 生成後端(熱點方法)、VMP 式自訂 VM(參照 kbox `kbox_vmp_core.c` 的兩態 XOR 分派)、對接 Themida/VMProtect。

## 5. 從參考實作直接繼承的設計決策

1. 序列化 + 直譯器,不逐方法生成 C(kbox 的實測結論)。
2. 註冊用改名後的名字、native pass 在改名之後;overload 的短/長 JNI symbol 取決於整個方法表,需預先計算(kbox `JnicOrchestrator`)。
3. 例外分派嚴格映對 JVM 語意(handler 進入時堆疊只有一個例外物件)。
4. 金鑰不落地 jar;錯誤解密觸發保險絲。
5. 任何環節失敗 → 該方法留在 Java,整體永不失敗(除非明確要求 abort)。

## 6. 待決策(需要你的輸入)

1. **目標平台**:只做 Windows(.dll)起步,還是第一版就要 linux/mac?.so 沒多太多工(gcc 路線順手),mac/.dylib 稍麻煩。
2. **建置機的編譯器**:你有 MSVC 還是裝 mingw/gcc?(決定 Phase 1 的編譯路線優先順序)
3. **Tenacity 的架構**:Fabric/Forge?有無 Mixin?(決定排除清單的設計)
4. **介面方法與 lambda**:v1 一律留 Java(kbox 因 JVM crash 而禁止 indy 進 native),你是否接受?
5. 反除錯/反注入(kbox 的看門狗那套)要不要納入 Phase 3,還是之後再說?

## 7. 已知的坑清單(寫程式前先讀,來自 kbox DevLog 與兩份原始碼)

- indy/lambda 進 native 曾造成 JVM 硬崩潰(v1 禁止)。
- JVMTI `GetBytecodes` 收 jmethodID 不是 jclass。
- 自訂 classloader 下 FindClass 會失敗 → 必須有 `registerNatives0(Class)` 兜底。
- fixed C 陣列必須在序列化時強制檢查 maxStack/maxLocals,否則緩衝區溢位。
- indy 邊界的裝箱要按 descriptor 精確型別(Integer 當 Boolean 用會崩)。
- 打包器漏帶一個執行期資源 → NoClassDefFoundError 被全域 catch 吞掉 → 字串全變亂碼的無聲故障;每個必帶資源要有自我檢查。
- C 版 AES 的 ShiftRows 位元組序要照教科書 4x4,別用 word-based。
- `System.load` 的暫存檔清除在 Windows 要「改名再刪」,且是 best-effort。
- 混淆器自己也要被保護的類別(keepPrefix 類)仍會被抽方法體——「改名保留」不等於「native 保留」,要用 body 級的 gate。
