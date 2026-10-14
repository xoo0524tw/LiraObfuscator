# Facet VMP 式位元組碼虛擬化實作計畫(facet-vm)

> 2026-10-14 新狀態：P0 completed、P1 partial。20 fixture 三模式雙 JDK、10 seed bridge、JNI local handles／並行 cache 與原子 output 已補驗；[收尾結果](Native-Optimize-Project/CLOSEOUT-RESULTS-2026-10-14.md) 列出剩餘 lifecycle／report／產品人工門檻。partial runtime 的 super-call artifact auto Native 為 31，run／fieldGet／fieldPut 及部分 lookup helpers 留 Java；不是完整 runtime 隱藏或 P7 新原生 ISA。

> **驗證補充（2026-10-13）**：已建立 JMH 多工作負載、Java 8／17、三個獨立 JVM 的效能證據，
> 見 [benchmark/README.md](../benchmark/README.md) 與 [本次報告](../benchmark/results/2026-10-13/report.md)。
> 過去的 607→404–491 ns 為歷史小方法測試，不代表整體已達「≤20 倍」門檻。
> `--vm-nativeize-runtime` 的 Pool 介面自動選取問題已修正；JNI 執行 `MethodHandle.invoke` 仍會拋出
> `UnsupportedOperationException`，因此包含該路徑的方法尚不能視為已通過 Native VM 語意驗收。

> **歷史紀錄(2026-09-29)：當時 Phase 0-3 的實作與測試範圍，現況以上方新驗證為準。** 當時 Phase 3 功能：
> - **特化回傳入口**:primitive 回傳走 `Frame.retW` 原始位元槽,stub 直接讀取——回傳路徑
>   零裝箱、零配置(Integer/Long/Float/Double.valueOf 全數消失);
> - **XOR 分派**:opcode 遮罩從隨機排列表改為 per-build XOR 金鑰(整數空間上的雙射,防護力
>   等價、無表可偷),每條指令省一次陣列載入;
> - **立即值折疊 superinstruction**:ICONST/LCONST 與後續運算/比較融合為 *_I/IF_IMM_* 變體
>   (17 個新 opcode),每組合省一次分派+一次暫存器往返;`--vm-no-fold` 可關;
> - **基本塊重排**:`--vm-no-shuffle` 可關(預設開),物理佈局不再映射源碼順序,零執行期成本
>   (入口區塊固定於 vpc 0);
> - **完整性抽檢**:每方法串流校驾和入池,執行期每 64 次呼叫驗證一次現行方法,慣付成本近零;
> - **每方法暫存器編號隨機化**:temp 基址隨機位移,跨方法暫存器模式相關性消除;
> - **`--vm-nativeize-runtime`**(預設關):部分 VM 執行期方法經 facet-native 進 DLL；
>   完整隱藏與防護強度未驗收，逐方法覆蓋率以最新 receipt 為準;
> - 微基準:小方法每次呼叫 607→404-491ns(約 20-30% 進步);三管線(白名單/註解/三層組合)
>   24 條檢查全過。
> - 其餘(Phase 3 內):惰性 handlers/excReg/key(每次呼叫再省 3 次介面呼叫)。
>
> 2026-09-28 基於兩個參考實作的原始碼研究撰寫:
> - `D:\AwaMC 原始碼庫\Tools\BytecodeVM`(約 3.7 萬行,結構變化最豐富的 Java 虛擬化混淆器)
> - `D:\AwaMC 原始碼庫\Tools\kboxObfuscator` 的 VMP(約 2000 行執行期,自訂 ISA + 逐方法加密路線)
>
> **決策記錄(2026-09-28,已與擁有者確認)**:v1 直接上**暫存器機**(最強防護路線);
> 選取採**白名單 + 註解雙軌**;VM 執行期類別 v1 保持純 Java(native 化留 Phase 3 開關,預設關);
> 目標位元組碼 **Java 8 相容**(與 facet-native loader 一致);主要保護標的為**授權驗證**,
> 字串解密是否進 VM 由 Phase 2 微基準決定(卡頓即不採)。

## 0. 目標與定位

把 jar 中選定的少量關鍵方法,翻譯成 **自訂暫存器指令集的虛擬機程式**,方法體消失;執行期由注入的
純 Java VM 解譯執行。與 facet-native 的分工:

| | facet-native(JNIC 式) | facet-vm(VMP 式,本計畫) |
|---|---|---|
| 執行者 | 原生動態庫(需要 zig/cl.exe) | 純 Java(免編譯器、跨平台) |
| 倒出後的形態 | 原樣 JVM bytecode,可被 decompile/lift | 自訂暫存器 ISA + 加密 + 重排,不可直接利用 |
| 適合目標 | 大型、計算密集、可承受 native 依賴的方法 | 授權驗證、金鑰推導、協議核心等**小而關鍵**的方法 |
| 效能 | 共用 C 直譯器，仍有分派與 JNI 成本；依工作負載驗證 | 開銷依工作負載與 JDK 而異；目前不能宣稱整體 ≤20 倍，勿用於熱迴圈 |

兩者可疊加:先虛擬化關鍵邏輯,再對其餘方法做 native 化;VM 執行期類別本身日後可選擇性進 native 化
(Phase 3 開關,預設關,見 §5)。

## 1. 兩個參考實作的實證比較(讀原始碼得到的,不是文件說的)

| 面向 | BytecodeVM | kbox VMP |
|---|---|---|
| 指令集 | JVM opcode **1:1 重貼標籤**(約 44 個 VM 操作覆蓋全部 JVM opcode),保護力靠隨機編號/運算元加密/結構變化,本質仍是「JVM 語意的解譯器」 | **自訂 ISA**(自己的編號),並由 per-method 金鑰 K 衍生 256 條 opcode 重排 + slot 重排 + micro-op 重排,更接近真 VMP 理念 |
| 程式儲存 | 拆成 4 條平行 int[](opcode/operand/layout/block),int 打包成 2 個 char 存進 String 常數(4096 字元分段),clinit 時用隨機 key 依索引混淆解回;常數池在 clinit 逐項建構 | 逐方法 byte[] 密文 + wrappedK,建構時解密;常數池 lazy 解析 + 快取 |
| 執行期 | 每次呼叫:new frame(含 5 條陣列)+ 參數全裝箱進 Object[] + arraycopy;**每條指令**有 instructionIndex、decodeOperand、syncState 三次靜態呼叫;堆疊是 4 條平行陣列(types/widths/words/refs)每次 push/pop 全維護;invoke 走 MethodHandle(有 Map 快取);monitor 用 ReentrantLock 模擬;批次核心每 32 條指令重入(為避開 JVM 64KB 方法上限) | Object[] 裝箱堆疊(每個 primitive 都裝箱)、**lambda handler 陣列分派**(巨多形呼叫點,JIT 難優化)、invoke 走 java.lang.reflect.Method(比 MethodHandle 慢) |
| 防護層 | 17 種 VM 結構、完整性檢查 VM(二段虛擬化)、super instruction 融合、虛擬 CFG、動態狀態鍵鏈 | 極簡,靠 per-method 金鑰 |
| 效能 | 官方自認「可慢數百倍」;瓶頸在每指令 3 次輔助呼叫 + 4 陣列堆疊 + 型別分支 | 同量級差;瓶頸在裝箱 + handler 陣列分派 + 反射 |
| 規模 | 3.7 萬行,17 個結構產生器 | 執行期約 2 千行 |

**結論**:取 kbox 的自訂 ISA 理念(且比它更進一步:**棧式升級為暫存器機**,連「堆疊」這個概念都從
ISA 裡拿掉,反編譯者連原方法的棧結構都對不上)+ BytecodeVM 的工程養分(字串化 int 流、批次上限
處理);執行期一律以 JIT 友善為第一原則,這是兩個參考者共同的最大缺口。

## 2. 暫存器機設計(v1 核心)

### 2.1 lifting:JVM 棧式 bytecode → 暫存器碼

- **暫存器配置**:區域變數槽直接佔用固定暫存器段(含 receiver/參數),運算元堆疊的每個深度位置
  對應另一段暫存器;一條 JVM 指令的 push/pop 直接換成「值在哪些暫存器」的讀寫,產生的程式**沒有
  load/store 對**(比 dex 式轉換更省指令)。
- **合流點處理**(這是暫存器路線的主要工):以基本塊為單位轉換;某塊首次被轉換時,其入口堆疊狀態
  固定為一組入口暫存器;其餘前驅在跳轉前產生**平行搬移序列**(以一個暫存 temp 避免互相覆蓋),
  把自己的現值搬進該塊的入口暫存器。例外處理器入口語意照 JVM:堆疊只剩一個例外 → 固定一個
  例外暫存器,其他皆死。
- **堆疊型別追蹤**:facet-native 的序列化器已經在算每條指令的堆疊效應與型別,直接擴充成完整
  dataflow 走訪,不必重寫。JSR/RET、invokedynamic 一律拒絕(留 Java)。
- **驗證面**:基本塊合流的不同前驅堆疊深度、例外處理器、switch——demo 測試程式加專門標靶。

### 2.2 指令集(每組 VM 隨機重排編號,約 60~80 個 opcode)

由表機械產生,分組:常數(CONST/CONST_WIDE/CONST_STR/CONST_CLASS/CONST_TYPE)、搬移(MOVE/
MOVE_WIDE)、算術(ADD/SUB/MUL/DIV/REM/NEG/SHL/SHR/USHR/AND/OR/XOR,i/l/f/d 各型別獨立
opcode)、轉換、比較(CMP 系)、分支(IF 系/IFZ 系/GOTO/SWITCH)、呼叫(INVOKE{kind, 常數池索引,
參數暫存器表, 結果暫存器}——結果暫存器直接綁在呼叫指令上,不做 dex 式的 move-result 排程約束)、
欄位(IGET/IPUT/SGET/SPUT)、陣列(AGET/APUT 各型別/ALEN/NEW_ARRAY/NEW_INSTANCE/MULTI_NEW_ARRAY)、
型別(CHECKCAST/INSTANCEOF)、監視器(MONITOR_ENTER/EXIT)、例外(THROW/RETURN 系)。

### 2.3 編碼與儲存

- 程式流 = int 陣列:一個 opcode word + N 個運算元 word(暫存器/常數池索引/虛擬 pc 各佔一 word);
  opcode 經 per-VM-set 隨機重排,呼叫類運算元表變長(先給數量再給暫存器),解碼表(每 opcode 的
  運算元數)為 VM 類別內的 int 陣列查表,**不做位元級裝箱**——解碼快、產生器簡單。
- 儲存沿用 BytecodeVM 已驗證的做法:int 流打包成 2 個 char 存 String 常數(4096 字元分段),
  clinit 用隨機 key 依索引混淆解回;程式流再加一層 XOR keystream(沿用 facet-native 的 Keystream
  設計,Java 端已雙向鏡像);常數池在 clinit 逐項建構,字串常數先經 Facet 風格加密、使用點解密。
- 跳轉目標一律用虛擬 pc(經 layout 映射),與原方法偏移無關。

### 2.4 執行期 frame 與解譯核心(效能第一原則)

1. **frame 只有三樣**:long[](所有 primitive 的原始位元,float/double 存 raw bits)+ Object[]
   (reference)+ 程式計數器。**零裝箱**:stub 按靜態型別把參數直接寫進對應陣列;暫存器的
   wide/ref 歸屬由 lifting 靜態決定,執行期**完全沒有型別標籤**(兩個參考者都有型別標籤或全裝箱,
   這裡是最大效能差)。
2. **分派**:單一大 int switch;若超 JVM 64KB 方法上限,opcode 分 2~4 個 shard 方法各持一個 switch,
   外層一次整數位運算選 shard——仍是 int switch,絕不用 handler 陣列/物件分派(kbox 的教訓)。
3. **每指令輔助呼叫歸零**:運算元解碼、pc 推進在產生期內聯進 handler;狀態鍵只在基本塊邊界更新
   (BytecodeVM 每指令呼叫三個輔助方法的教訓)。
4. **invoke**:MethodHandle(publicLookup) + 產生期指派的陣列槽位快取(不用 HashMap 查表);
   建構子走 Unsafe.allocateInstance 後呼真正建構子(NEW 的身分從一而終);enum/record/abstract
   的 NEW 拒絕該方法留 Java。monitor 用 ReentrantLock 模擬。
5. **例外**:單一 try/catch 包住 handler 本體;命中時查例外表(沿用 facet-native 已驗證的四欄位
   表格式)、清暫存、設例外暫存器、跳 handler 虛擬 pc——與 C 直譯器同一套語意。
6. 效能驗收:demo 計算迴圈微基準,**v1 目標 ≤ 20 倍慢、期望 ≤ 10 倍**(參考者是數百倍)。

## 3. 系統組成(facet-vm,放進 facet-native 子專案的新套件)

```
facet.jar(已混淆) ──> 選取器(白名單 + 註解,雙軌)
                          │
                          ├─ lifting:JVM bytecode → 暫存器碼(dataflow 走訪 + 合流搬移)
                          ├─ 加密器:程式流 XOR keystream + per-VM 隨機 key/opcode 重排
                          ├─ 產生器:VM 執行期類別(解譯核心)+ CodePool 類別(clinit 解密建構)
                          └─ 改寫器:方法體換 stub(型別化參數直寫暫存器)+ 註冊 codeId
```

1. **選取(雙軌)**:
   - **白名單**:facet-native CLI 擴充 `--vm-method`(`Class#name#desc` 反覆給定)、`--vm-annotation`;
     排除面沿用既有 `--exclude`。
   - **註解**:`net.allenpixel.annotation` 新增 `@Virtualize`/`@DoNotVirtualize`(CLASS retention),
     沿用 Facet 既有註解基礎設施確保改名後仍可辨識;類級=全方法、方法級=單方法,方法級否決類級。
   - **自動啟發式只產生建議清單**(5~50 條指令、非建構/類初始化/bridge/indy/JSR、上限約 500 條),
     不自動套用。
2. **stub**:保留原方法簽名與修飾,方法體換成「建 frame → 參數按靜態型別直寫 wide/ref 暫存器 →
   呼叫解譯核心 → 回傳值裝箱回傳」;遞迴/互相呼叫直接走原符號。泛型入口的回傳裝箱是 v1 唯一的
   裝箱點,Phase 3 以常見回傳型別的特化入口消除。
3. **順序**:Facet 改名與混淆 → facet-vm(虛擬化選定方法)→ facet-native(native 化其餘選定方法,
   自動排除 VM 執行期類別)。重用 facet-native 的 classfile 讀寫、Conversion 池、jar 改寫與測試基建。
4. **保護標的**:主用於授權驗證類方法。字串解密常規仍由 Facet 既有字串加密負責(Java 層,零 VM
   開銷);「把字串解密整包進 VM」只在 Phase 2 微基準顯示可接受時才考慮,卡頓即放棄(已與擁有者
   約定的門檻規則)。

## 4. 分階段里程碑

- **Phase 0(約 1 天)**:套件骨架、CLI/註解設定面、選取器雙軌、demo 測試程式加授權驗證風格標靶
  方法與檢查項。
- **Phase 1(核心 MVP,約 1.5~2 週)**:dataflow lifting(基本塊 + 合流搬移 + 例外暫存器慣例)、
  暫存器 ISA 編碼器/解碼表、VM 執行期類別產生、CodePool、stub 改寫,安全子集(算術/常數/搬移/
  基本 invoke 與欄位/基本陣列/簡單例外/分支)端到端跑通;不支援的 opcode 一律留 Java。
- **Phase 2(完整覆蓋與強化,約 1 週)**:table/lookup switch、完整例外語意、monitor、多維陣列、
  字串/型別常數全覆蓋、per-method 金鑰與程式流加密;微基準(計算迴圈 + 授權驗證風格方法 +
  字串解密標靶,給出卡頓判斷數據);demo 22 條檢查 + 虛擬化標靶全過。
- **Phase 3(強化,選做)**:per-signature 特化入口(消回傳裝箱)、基本塊重排 + 虛擬 CFG、
  super instruction 融合、VM 執行期類別 native 化開關(預設關)、完整性抽檢、register ISA 的
  深度變異(假分支/等僷變體)。
- **Phase 4(選做)**:納入 Tenacity 流程(light 混淆 → facet-vm 標記授權方法 → facet-native 其餘)。

## 5. 已知風險與對策

- **lifting 正確性是暫存器路線的主要風險**(合流搬移寫錯會產生「偶發」錯值):以基本塊級單元測試 +
  demo 標靶矩陣(合流深度不同/例外/switch/遞迴)覆蓋;任何 lifting 失敗整方法留 Java,永不帶病上線。
- JVM 64KB 方法上限:shard 化 switch;CodePool clinit 過大時分段多個輔助方法。
- Unsafe.allocateInstance 在新版 JDK 的可近性:單一存取點封裝,失敗即拒絕該方法留 Java。
- VM 執行期類別特徵明顯:隨機命名 + 隨機套件;是否整併進宿主類別留 Phase 3。native 化 VM 執行期
  技術上可行(其方法面符合 facet-native 約束),但除錯複雜度倍增,故 v1 純 Java、Phase 3 以
  獨立開關提供(預設關)——這是決策 3 的選擇與理由。
- 虛擬化方法被 Mixin/反射存取:與 facet-native 同一套 --exclude 保護面,選取器預設保守。

## 6. 決策記錄(2026-09-28,擁有者確認)

1. **ISA:v1 直接上暫存器機**(挑戰最強防護;捨棄「先棧式後升級」的保守路線,風險由 §5 的
   測試矩陣承擔)。
2. **選取:白名單與註解雙軌,v1 都做**。
3. **VM 執行期類別:v1 純 Java**,Phase 3 提供獨立 native 化開關(預設關)。
4. **目標位元組碼:Java 8 相容**(與 facet-native loader 一致;產生工具本身仍跑在 Java 17)。
5. **保護標的:授權驗證為主**;字串解密進 VM 與否由 Phase 2 微基準決定,卡頓即不採。
