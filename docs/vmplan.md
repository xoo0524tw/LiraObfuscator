# Facet VMP 式位元組碼虛擬化實作計畫(facet-vm)

> 2026-09-28 基於兩個參考實作的原始碼研究撰寫:
> - `D:\AwaMC 原始碼庫\Tools\BytecodeVM`(約 3.7 萬行,結構變化最豐富的 Java 虛擬化混淆器)
> - `D:\AwaMC 原始碼庫\Tools\kboxObfuscator` 的 VMP(約 2000 行執行期,自訂 ISA + 逐方法加密路線)
>
> 定位:與 facet-native(JNIC 式 native 化)互補的第二條高強度路線。純 Java 執行期、免編譯器、跨平台;
> 保護力來自「自訂指令集 + 加密程式流」,補上 JNIC 的最大弱點(倒出來的是標準 JVM bytecode,可被直接抬起)。

## 0. 目標與定位

把 jar 中選定的少量關鍵方法,翻譯成 **自訂指令集的虛擬機程式**,方法體消失;執行期由注入的純 Java
VM 解譯執行。與 facet-native 的分工:

| | facet-native(JNIC 式) | facet-vm(VMP 式,本計畫) |
|---|---|---|
| 執行者 | 原生動態庫(需要 zig/cl.exe) | 純 Java(免編譯器、跨平台) |
| 倒出後的形態 | 原樣 JVM bytecode,可被 decompile/lift | 自訂 ISA + 加密 + 重排,不可直接利用 |
| 適合目標 | 大型、計算密集、可承受 native 依賴的方法 | 授權驗證、金鑰推導、協議核心等**小而關鍵**的方法 |
| 效能 | 接近原生(實測可接受) | 慢 10~100 倍,絕不可用於熱迴圈 |

兩者可疊加:先虛擬化關鍵邏輯,再對其餘方法做 native 化;VM 執行期類別本身日後也可進 native 化(Phase 3 再議)。

## 1. 兩個參考實作的實證比較(讀原始碼得到的,不是文件說的)

| 面向 | BytecodeVM | kbox VMP |
|---|---|---|
| 指令集 | JVM opcode **1:1 重貼標籤**(約 44 個 VM 操作覆蓋全部 JVM opcode),保護力靠隨機編號/運算元加密/結構變化,本質仍是「JVM 語意的解譯器」 | **自訂 ISA**(自己的編號),並由 per-method 金鑰 K 衍生 256 條 opcode 重排 + slot 重排 + micro-op 重排,更接近真 VMP 理念 |
| 程式儲存 | 拆成 4 條平行 int[](opcode/operand/layout/block),int 打包成 2 個 char 存進 String 常數(4096 字元分段),clinit 時用隨機 key 依索引混淆解回;常數池在 clinit 逐項建構 | 逐方法 byte[] 密文 + wrappedK,建構時解密;常數池 lazy 解析 + 快取 |
| 執行期 | 每次呼叫:new frame(含 5 條陣列)+ 參數全裝箱進 Object[] + arraycopy;**每條指令**有 instructionIndex、decodeOperand、syncState 三次靜態呼叫;堆疊是 4 條平行陣列(types/widths/words/refs)每次 push/pop 全維護;primitive 靠 long[] 副本避免裝箱但 pop 時仍要型別分支;invoke 走 MethodHandle(有 Map 快取);monitor 用 ReentrantLock 模擬;批次核心每 32 條指令重入(為避開 JVM 64KB 方法上限) | Object[] 裝箱堆疊(每個 primitive 都裝箱)、**lambda handler 陣列分派**(巨多形呼叫點,JIT 難優化)、invoke 走 java.lang.reflect.Method(比 MethodHandle 慢) |
| 防護層 | 17 種 VM 結構、完整性檢查 VM(二段虛擬化)、super instruction 融合、虛擬 CFG、動態狀態鍵鏈 | 極簡,靠 per-method 金鑰 |
| 效能 | 官方自認「可慢數百倍」;瓶頸在每指令 3 次輔助呼叫 + 4 陣列堆疊 + 型別分支 | 同量級差;瓶頸在裝箱 + handler 陣列分派 + 反射 |
| 規模 | 3.7 萬行,17 個結構產生器 | 執行期約 2 千行 |

**結論**:採「kbox 的自訂 ISA 理念 + BytecodeVM 的工程養分(字串化 int 流、型別化堆疊、批次上限處理)」,
但**執行期一律以 JIT 友善為第一原則**,這是兩個參考者共同的最大缺口,也是這次效能可控的關鍵。

## 2. 效能設計原則(針對參考實作的每一個實證瓶頸,逐條反制)

1. **分派:單一大 switch,不用 handler 陣列/物件**。若產生的 switch 超 64KB 方法上限,把 opcode 分成
   2~4 個 shard 方法、各持一個 switch,外層用一次整數位運算選 shard——仍是 int switch,不是介面分派。
2. **堆疊:型別化雙軌**,long[] 孫 primitive + Object[] 存 reference,寬度用程式靜態資訊而非執行期標籤。
   我們的序列化器本來就在算每條指令的堆疊效應,handler 產生時**已知型別**,push/pop 不做型別分支、
   不維護 types/widths 陣列(BytecodeVM 每次推彈要寫 4 條陣列再分支型別,這是它最貴的地方之一)。
3. **區域變數:同樣雙軌(long[] + Object[])**,參數由 stub 直接以正確型別寫入,**全程零裝箱**
   (兩個參考者都在 stub 把參數裝箱成 Object[],這是每次呼叫的固定稅)。
4. **每指令輔助呼叫歸零**:運算元解碼、pc 推進在產生期直接內聯進 handler;狀態鍵只在**基本塊邊界**更新,
   不在每條指令後同步(BytecodeVM 每指令呼叫 syncState + instructionIndex)。
5. **invoke:MethodHandle + 產生期指派的陣列槽位快取**(不是 HashMap 查表);publicLookup 為主,
   特殊情況退回反射。Java 8 相容。
6. **例外:單一 try/catch 包住 handler 本體**,命中時查例外表(格式沿用 facet-native 已驗證的
   四欄位表)、清堆疊、壓入例外、跳 handler pc——與我們 C 直譯器同一套語意,不用重學。
7. **堆疊上限直接查表拒絕**,不採執行期擴張;`NEW` 用 Unsafe.allocateInstance 後走真正建構子,
   enum/record/abstract 直接拒絕該方法(留 Java)。
8. 效能驗收標準:以 demo 測試程式的計算迴圈做微基準,**v1 目標 ≤ 20 倍慢**;開啟防護強化層後允許再降。

## 3. 系統組成(facet-vm,放進 facet-native 子專案的新套件)

```
facet.jar(已混淆) ──> 選取器(沿用 facet-native 規則,另加指令數上限/白名單)
                          │
                          ├─ 編譯器:JVM bytecode → 自訂 ISA 程式(validator 逐指令,不支援即留 Java)
                          ├─ 加密器:程式流 XOR keystream(沿用 Keystream 設計)+ per-VM 隨機 key
                          ├─ 產生器:VM 執行期類別(解譯核心)+ CodePool 類別(clinit 解密建構)
                          └─ 改寫器:方法體換 stub(型別化參數直寫 frame)+ 註冊 codeId
```

1. **指令集(v1:棧式)**:自訂編號的棧機,opcode 為 per-VM-set 隨機重排(30~40 個操作),
   運算元用 int 流;常數引用指向方法自己的平行常數池(字串/型別/成員引用);跳轉目標用虛擬 pc
   (經 layout 流重映射,天然非原方法偏移)。register lowering 留 Phase 3。
2. **CodePool**:每 VM 組一個類別;int 流打包成 char 對、與隨機 key 混淆後存 String 常數分段,
   clinit 解回(bytecodeVM 已驗證的做法,避免巨型 int 陣列常數);字串常數先用 Facet 既有字串加密
   風格處理,使用點再解。VM 類別與成員名用隨機產生器命名。
3. **stub**:保留原方法簽名與修飾,方法體換成「建 frame → 參數按型別直寫 lslots/aslots → 呼叫解譯核心
   → 回傳值裝箱回傳」。遞迴/互相呼叫直接走原符號(與 facet-native 的 clinit 觸發模式同型)。
4. **選取**:預設全關、顯式白名單(`Class#name#desc`)+ 之後加註解標記;自動啟發式(5~50 條指令、
   非建構/類初始化/bridge/indy/JSR,指令數上限約 500)只做建議清單不自動套用。
5. **與既有管線的順序**:Facet 改名與混淆 → facet-vm(虛擬化選定方法)→ facet-native(native 化其餘
   選定方法,排除 VM 執行期類別)。facet-vm 重用 facet-native 的 classfile 讀寫、Conversion 池、
   jar 改寫與測試基建。

## 4. 分階段里程碑

- **Phase 0(約 1 天)**:套件骨架、設定面(facet-native CLI 加 `--vm-*` 或獨立入口)、選取器共用、
  demo 測試程式加 2~3 個虛擬化標靶方法與檢查項。
- **Phase 1(核心 MVP,約 1 週)**:安全子集(算術/常數/載入儲存/基本 invoke 與欄位/基本陣列/簡單例外)
  端到端:編譯 → 加密 → 產生 VM 類別 → stub 改寫 → 執行正確;不支援的 opcode 一律留 Java。
- **Phase 2(完整覆蓋,約 1 週)**:table/lookup switch、完整例外語意、monitor(ReentrantLock 模擬)、
  多維陣列、字串/型別常數全覆蓋、per-method 金鑰與運算元加密;demo 22 條檢查 + 虛擬化標靶全過。
- **Phase 3(強化,選做)**:基本塊重排 + 虛擬 CFG、super instruction 融合(高頻模式)、
  per-signature 免裝箱回傳、register lowering 評估、VM 執行期自身進 native 化、完整性抽檢。
- **Phase 4(選做)**:把 facet-vm 納入 Tenacity 流程(light 混淆 → facet-vm 標記關鍵法 → facet-native 其餘)。

## 5. 已知風險與對策

- JVM 64KB 方法上限:shard 化 switch(見 §2.1);CodePool clinit 過大時分段多個 <clinit> 輔助方法。
- Unsafe.allocateInstance 在新版 JDK 的可近性:單一存取點封裝,失敗即拒絕該方法留 Java,永不炸整包。
- 裝箱回傳值(泛型入口)是 v1 的妥協,量化後在 Phase 3 用常見回傳型別的特化入口補。
- VM 執行期類別會出現在輸出 jar,特徵明顯:隨機命名 + 隨機套件 + 可選整併進宿主類別(Phase 3)。
- 虛擬化方法被 Mixin/反射存取:與 facet-native 同一套 --exclude 保護面,選取器預設保守。

## 6. 待決策(需要你的輸入)

1. v1 棧式 ISA(建議,風險低)還是直接上 register 機(防護更強、工時約 2 倍)?
2. 選取方式:設定檔白名單為主(建議)、註解標記(`@Virtualize`)要不要 v1 就做?
3. VM 執行期類別 v1 是否一併交給 facet-native native 化(建議:不,v1 先純 Java)?
4. 目標位元組碼版本:與 loader 一致押 Java 8 相容(建議)?
5. demo 標靶方法你有没有想特別保護的邏輯型態(授權驗證/字串解密/協議簽章),影響 Phase 1 的測試面。
