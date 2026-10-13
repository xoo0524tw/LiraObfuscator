# 直接 Native、區域切分與編譯器

## 1. 後端定位

直接 Native 後端把 IR 編譯成 C／機器碼，消除逐指令 VM dispatch。v1 選擇生成 C，由現有 Zig／C toolchain 編譯；先完成語意與效能，再評估直接 LLVM IR。不要同時開發兩個 AOT codegen。

新後端不能取代所有強保護區域。政策將方法分成 performance、protected、critical 三種區域：performance 可用直接 Native，protected 至少使用指定的虛擬化／多樣化，critical 採受限融合及更嚴格的明文／驗證要求。這是策略分類，不是已證明的安全等級。

先從完整 primitive 方法開始，再處理 method 內 region。保留 legacy Native 與原生 VM 作比較及回退。新工具端套件建議為 `nativeaot/`，與 `nativevm/` 共用 IR、語意 helper、bridge ABI、fault metadata 及政策。

## 2. C codegen

IR value 對應 typed C local，block 對應 label，phi 以 edge parallel copy lowering。使用 `uint32_t/uint64_t` 表達 wrapping arithmetic，將 raw bits 明確轉成 Java 有符號語意；禁止依 C signed overflow 或超出範圍 cast 的偶然行為。

| Java 運算 | 必須實作的規則 |
| --- | --- |
| int／long add/sub/mul/neg | 二補數 wrapping；不得產生 signed overflow UB |
| shift | int 距離 mask 31，long mask 63；signed right shift 與 unsigned right shift 分開實作 |
| div／rem | 除零拋 Java 例外；MIN/-1 的 JVM 結果需特別處理，避免 C trap／UB |
| float／double bits | 使用 memcpy 或合法 bitcast，避免 strict aliasing 違規 |
| 浮點轉整數 | NaN、上下界及截斷依 JVM helper，不直接依賴 C 超界轉型 |
| cmp／remainder | 保留 NaN 的比較方向及 Java 浮點餘數語意 |
| boolean／char 等 | JVM int 運算，邊界依 descriptor 正確縮窄與零／符號延伸 |

v1 禁用 fast-math、任意 reassociation 及會改變 rounding 的 FMA contraction。Java 8／17 浮點語意按實際支援範圍測試；不以數值「大致相同」取代必要的 bit／行為比較。

mayThrow 操作前寫入 fault site。Java callback／field／array 操作透過合法 caller 的 bridge 或已驗證 JNI helper，保持副作用順序；內部 native call 僅在 dispatch、class init、access、caller-sensitive、同步與政策皆符合時直接呼叫。v1 禁止直接呼叫 ACC_SYNCHRONIZED body，改走保留方法級鎖的 JVM 入口；未知 target flags 不放行。caller-sensitive 呼叫沿用 03 的規則，不能用合法 access 取代 caller 身份驗證。

## 3. 區域切分與 ABI

region boundary 由敏感政策、effects、控制流及 profile 共同決定。初期只允許單一入口／可列舉出口、未跨 monitor、class init 或未初始化物件生命週期的區域；跨 try 的區域在精確 fault map 已完成後才開啟。

每個 region 明確列出 live-in、live-out、reference roots、fault site、出口種別與最低保護要求。C／VM 邊界傳 raw primitive 及有效 REF handles；正常、branch、return、throw 使用明確 exit reason，不透過 Object 裝箱編碼控制結果。

關鍵區域始終由符合政策的 VM 承接。AOT 熱迴圈呼叫 VM 區域時，entry／exit 數量要量測；若每個 iteration 都跨界，可能抵消收益。可以把連續 VM 區域合併，但不得將 critical 敏感 body 直接編譯成 AOT。

region selection report 保存原始 PC 範圍、後端、原因、成本估計與實際覆蓋。自動 profile 只能選擇符合最低保護要求的策略，不能自行降級 critical。

## 4. 陣列／字串批次處理

第一版先做純 primitive、無 Java callback、可證明無外部可觀察中間寫入的區域。字串用 UTF-16 code units，避免用 modified UTF-8／UTF-8 轉換替代 charAt 語意，尤其 surrogate、NUL 及 supplementary characters。

陣列可選 Region copy、Get<Type>ArrayElements 或經嚴格限制的 critical access。預設保守 helper；批次化需分析 alias、讀寫方向、共享性、例外與原程式副作用。object[] 不適用 primitive critical API。

copy-in/copy-out 改變中間可見寫入、部分寫入後 throw 與 callback 讀到的內容，因此不能通用替換 Java array loop。只有具有已驗證前提的區域使用；前提不成立走等價的保守路徑，不忽略前提。

critical access 只用於有時間上限、無 JNI／Java callback、無阻塞、沒有執行期 Java 例外的 native 小區段。null、長度及必要條件先檢查，取得成功後只做純運算，立即 release。無法滿足這些條件時不用 critical access。[JNI 官方限制](https://docs.oracle.com/en/java/javase/17/docs/specs/jni/functions.html#getprimitivearraycritical-releaseprimitivearraycritical)

加入 read-only、in-place、two-array alias、部分寫入後 throw、共享陣列、多執行緒、GC 壓力與大小梯度測試。共享／有資料競爭輸入至少不能產生記憶體不安全；批次語意的適用限制須在 capability report 明確列出。

## 5. intrinsic 與特化

以白名單支援常見運算；每個 intrinsic 附精確 descriptor、receiver 條件、例外／初始化語意、JDK 範圍、baseline 測試與可禁用選項。第一批可選已驗證的 bit operations 與 UTF-16 區域讀取；不要一開始替換整個 Java library。

receiver 特化以 class guard 保護，miss 走語意相同 bridge。不能把可 override 的呼叫當 final；不能僅依類別名稱認定 library 類型。字串內部表示因 JDK 版本不同，不直接假設 char[] backing storage。

## 6. Toolchain、PGO 與保護 pass 順序

現有 `Toolchain.compileTarget` 使用單體生成檔、`-O1`。先新增可記錄的 compiler profile，逐一比較 O1／O2／O3，再加 LTO／PGO。不得先把 O3 寫死成所有模式的預設。

生成檔按 context／方法群分片，限制 translation unit 大小與並行編譯數；採 object cache，key 必須含 IR、policy、ISA／bridge version、compiler hash、target、所有有效 flags、依賴與 profile hash，以及下述生成產物身份。避免 cache 命中舊保護模式、不同 ABI 或不同多樣化布局。

cache key 另納入生成器版本／source hash、compiler diversification seed 的非機密身份、實際 schema mapping hash、每個生成 translation unit 的完整內容 hash，以及所有會影響編譯的生成／傳遞 header、template、macro／include 輸入的內容 hash。可保存完整 preprocessed input hash 作核對，但不能省略 compiler／flags／target 等仍影響結果的資訊。

seed 控制 opcode／handler／register 等生成布局，因此在相關 cache domain 中必須影響 key；不能只 hash seed 而忽略實際 mapping／code，也不能只因 IR 相同就重用 method-specific object。若將完全不依 seed 的 generic runtime 拆成獨立 object，可在 manifest 明確標示該 object 的 independence 及完整 input hash，才允許跨 seed 共用。加密 key／私鑰不記明文；若它們影響生成碼，由完整內容 hash 區分產物。

cache hit 後核對 object manifest 的 generator、input／schema／ABI／policy 及 compiler profile hash，再與本次 program 的 schema binding 檢查；mismatch 拒絕或重新編譯。加入 cold／warm cache 成對驗證：相同輸入換 seed、相同 seed 換生成器、換 schema mapping、換 header／template、換 flags／profile 都須按受影響 object 正確 invalidation。不同 seed 的 method-specific object 不得假 hit；真正不依 seed 的 runtime 共用需有獨立證據。

PGO 用訓練集合建立 profile，效能驗收使用分開的輸入／工作負載。保存 profile provenance，測試 profile 缺失／失效的行為。記錄編譯耗時、峰值記憶體、DLL bytes 與穩態耗時，不能只看 runtime。

保護變換與 optimizer 的先後順序必須在 ADR 固定：一般 IR 最佳化先做，語意／ISA 多樣化後做，再對 final DLL 檢查是否被 compiler 合併／還原成共用 canonical pattern。部分低階保護若被 optimizer 消除，必須調整生成策略及重新驗收，不能只檢查 C 原始碼。

CFI／平台控制流程防護可另作診斷及加固組態，需核對共享函式庫、LTO、computed goto 與 toolchain 的相容性。它防止部分非法控制流程，不能替代反逆向策略。[Clang CFI 文件](https://clang.llvm.org/docs/ControlFlowIntegrity.html)

## 7. 交付與回滾

P8 分成完整 primitive AOT、region ABI、混合方法、批次 array／string 四批 commit。每批保持 policy coverage 及 plain oracle；任何 JNI helper、編譯 flags 變更都要重測語意。

P9 每次只改一種 compiler／dispatch／cache 策略，保留消融數字。未取得顯著收益或產物體積／防護退步時，回到上一個 profile，保存失敗資料。新 AOT 預設值變更留到 P10 獨立提交。
