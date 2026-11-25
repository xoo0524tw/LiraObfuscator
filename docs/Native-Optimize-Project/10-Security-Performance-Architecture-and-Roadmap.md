# LiraObfuscator 安全與效能並重架構建議與未來路線

建立日期：2026-11-25  
適用範圍：`LiraObfuscator`（前端 Bytecode 混淆 + Java Register VM + Native 後端）  
定位：基於「**保護強度極高，但不嚴重傷害運行時效能**」開發初衷的長期架構指南與階段重排建議。本檔內容屬**設計與路線規劃**，實作狀態與驗證資格一律以 [PROGRESS.md](PROGRESS.md) 為唯一權威。

---

## 1. 核心初衷與設計公理

做一個「安全極強、又不傷效能」的 Java 混淆器，本質上是在對抗一條工程定律：**沒有任何單一保護技術能在所有方法上同時達成極強抗逆向與近零開銷**。

- 純 Bytecode 混淆對 JIT 友善，但單層存在固定指紋時容易被離線靜態去混淆器整批還原。
- Java Bytecode VM 抗靜態反編譯能力強，但放在每幀熱路徑會帶來數十倍至百倍的效能損耗。
- 未混淆的直接 Java→C 轉譯跑得快，但靜態 x86-64 lifter 可以透過明文 `JNINativeMethod[]` 與固定 `JNIEnv` 偏移量把 C 函式直接還原回 Java。

因此，Lira 的核心設計公理必須是：

1. **三層分級（Match Cost to Hotness）**：按方法的「敏感度 × 呼叫頻率」精確分流至不同保護層，熱路徑零虛擬化、敏感計算走強化原生、極機密冷路徑進客製 VM。
2. **跨層耦合（Cross-Layer Coupling）**：單層保護永遠容易被單一工具各個擊破；讓 Bytecode 層的金鑰與哨兵依賴 Native／VM 層產生的執行期能力信封，才能迫使攻擊者無法離線單層求解。
3. **靜默毒化優於顯性崩潰（Silent Key Poisoning）**：完整性、反附加與反篡改檢查不寫明顯的 `if (tampered) exit()`，而是將驗證結果折進金鑰派生；一旦遭竄改，後續解密與狀態機自然產出錯誤結果。
4. **正確性與證據優先（Fail-Closed & Oracle-Verified）**：所有保護強化必須受 plain-JVM 雙 JDK 差分測試、能力邊界拒絕碼與獨立效能／防護驗收約束；不宣稱本機程式「絕對不可破解」，目標是把靜態還原、動態擷取與跨建置工具重用的成本拉到極高。

---

## 2. 現有技術框架診斷（截至 2026-11-25）

目前 `LiraObfuscator` 已整合為單一 `lira.jar`（工具 JDK 17；`loaderjava` 與 `annotation` 維持 `--release 8`），內部由三條管線組成：

| 子系統 | 現有實作 | 核心優勢 | 結構性痛點（安全／效能） |
| --- | --- | --- | --- |
| **前端混淆器**（`core/`） | ZKM 血統引擎（改名、流程、例外、字串／常數、`invokedynamic`、參數鍵鏈） | 成熟穩定、對 JIT 友善、已能整包處理 23k+ classes（Tenacity） | ① 與 `vmtool`/`nativetool` 完全解耦（只靠讀 `ChangeLog`）；② 保留 ZKM 模板指紋，若無外部金鑰耦合易遭靜態模板去混淆。 |
| **Java Register VM**（`vmtool/` + `vmrt/`） | 161 指令自訂暫存器 ISA、分離 `Frame.w`/`Frame.r`、立即值融合、基本塊洗牌、`FrameArena`、P2 typed `(Frame)V` adapter | 工程正確性極高（caller `ClassValue<Context>` 隔離、可卸載弱引用、primitive 免裝箱）；在既有測試中速度與正確率均優於封存版 JNT3 | ① **安全薄弱**：`CodePool` 公開明文 `"lira-vm/2"`、`opcodeKey()`、`KEYS[]` 與成員名稱，opcode 只剩單一 XOR 常數；② **殘餘效能瓶頸**：stub 每次呼叫 `MethodHandles.lookup()`（24～32 B/op）、`ProgramState.enter()` 全域 `AtomicLong` RMW 與每 64 次雙重全串流校驗。 |
| **Legacy Native**（`nativetool/` + `jnic_interp.c`） | C11 JVM bytecode 直譯器 + `NativeSemantics`（將成員／呼叫／轉型降成原類 `__fnj_sem$N` Java helper） | 語意與存取權相容性高，能通過完整差分測試 | **安全與效能雙輸的過渡架構**：① 每條欄位／呼叫都要 `C → JNI → Java helper → C` 往返，且每次呼叫 `calloc(fnj_str_count)`、每次 `new` 跑未快取反射；`vm-native` 更是雙層解譯（慢 65～112x）；② `__fnj_sem$N` 留在 JAR 明文、`fnj_strs[]`/`fnj_key`/`fnj_nonce` 留在 DLL `.rdata` 明文、外層 `FNJL` 標頭自帶 mask+key 且無 AEAD 認證、Windows DLL 直接落地 `%TEMP%`。 |
| **差分與證據體系**（`scripts/`、`differential/`、`benchmark/`） | 50+ fixtures × JDK 8/17 oracle、`ConversionReport`、凍結工具 SHA-256、配對 JMH | 業界罕見的嚴格驗證紀律，是後續激進演進不破壞產品的最大護城河 | 需補上「實際防護強度（P7）」的自動化靜態／動態解包測試，避免密碼學升級淪為表象。 |

---

## 3. 參考專案對照與反混淆事後解剖（`OpenArchive/Obfuscator`）

對照存檔內 9 個代表性專案（`ZelixKlassMaster 27`、`ZKM-FlowDeobfuscator`、`OpenJNIC 3.7.0`、`OpenJNIC-Deobfuscator`、`BytecodeVM`、`kboxObfuscator`、`OpenPhantomShield`、`Skidfuscator Enterprise`、`OpenAllatori`），最關鍵的情報來自兩套**純靜態反混淆器**的突破口與失敗邊界：

### 3.1 反混淆器如何打穿常見保護（絕對避開的坑）

1. **`ZKM-FlowDeobfuscator`（打穿純 Bytecode 混淆）**
   - **突破口**：固定模板簽章（如 `(IJ)String`、`(IJ)I`、`Cipher.getInstance("DES/CBC/...")`）、可由 `<clinit>`／繼承鏈靜態推導的 `long` 金鑰、單一寫入區域變數守衛與無副作用 identity-rethrow try-catch。
   - **明確無法突破的邊界**：依賴真實執行期／Native 狀態的可變哨兵、無法從 `LDC`/`SourceInterpreter` 反推的動態金鑰、以及無共用 decryptor 模板的 per-site 異質多態解碼。
2. **`OpenJNIC-Deobfuscator`（把 Native DLL 靜態還原回 Java 原始碼）**
   - **突破口**：未加密或自帶金鑰的原生 payload（如明文 `layout.txt`）、PE 導出的 `Java_*` 註冊 stub、`.rdata` 裡的明文 `JNINativeMethod[]` 結構、以及未混淆 `clang -O2` x86-64 搭配固定的 `JNIEnv` 函式表偏移（`call [rax + offset]`）。
   - **直接放棄（`Bail`）的邊界**：動態解密建構 `JNINativeMethod[]` 並於單一不透明入口完成註冊、`JNIEnv` 函式指標間接化／XOR 遮罩、原生層間接跳轉／位元旋轉與進位運算／複雜 CFG phi、以及對關鍵邏輯套用原生 VM。

### 3.2 各參考專案值得吸收與應避免的設計

| 參考專案 | 值得吸收的設計 | 明確不採用的部分 |
| --- | --- | --- |
| **OpenJNIC 3.7.0** | `ClassCacheEntry` 的 lock-free `_Atomic`（`relaxed` 載入 + `__builtin_expect` + CAS + `NewGlobalRef`）搭配 `__attribute__((const))` 讓編譯器把 JNI 查表提到迴圈外。 | 未接線的重複 `FindClass` 翻譯、缺多型 catch 分派、明文 `layout.txt` 與落地 temp DLL。 |
| **BytecodeVM** | ① **二階 `IntegrityVM` 能力信封**：冷路徑驗證雜湊並發布單一 `volatile long`，熱路徑只付 1 次 volatile read，篡改時靜默污染金鑰；② **2～5 指令 superinstruction 融合**減少 dispatch 次數並隱藏標準 JVM 形態。 | 17 種極端 dispatch 與 `Object[]` 全裝箱造成的 100x+ 慢速（不可上熱路徑）。 |
| **kboxObfuscator** | ① **per-site MBA 常數合成**（無共用常數表可 batch dump）；② **控制流平坦化指令數視窗**（16～256 insn 避免傷 JIT）；③ Windows **反射式記憶體 PE32+ 載入器**（DLL 不落地 `%TEMP%`、不進 PEB 模組表，失敗時保留 fallback）；④ 原生模組掃描 `instrument.dll`/`jdwp.dll`/`attach.dll`（可抓動態 Attach API）；⑤ 滾動視窗解密（不明文常駐整段碼）。 | 多層 VM 疊加（VMP + BFVM + BrainfuckShield + K-OTP）與每次呼叫重配 256-entry handler table 的極端效能懲罰。 |
| **OpenPhantomShield** | Owner-ClassLoader fallback（`Class.forName(name, false, ownerLoader)`）解決自訂／模組 ClassLoader 下 JNI `FindClass` 失效。 | 每呼叫配置 `std::unordered_set<jobject>`；依賴 `gHotSpotVMStructs` 跨 JDK 版本脆弱性。 |
| **Skidfuscator Enterprise** | SSA CFG 上將基本塊 predicate 種子串在邊上，以及 per-site 可逆多態變換鏈。 | 每次欄位／方法存取重做 `FindClass`/`GetMethodID`；`fork` IPC 反除錯。 |

---

## 4. 目標三層保護架構與跨層耦合模型

```mermaid
flowchart TD
    IN["輸入 JAR + 方法政策 / @PerFrame / @Virtualize"] --> FRONT["Tier 0：前端 Bytecode 混淆<br/>改名 + 視窗化控制流 + per-site MBA + 冷點 indy"]
    FRONT --> SPLIT{"敏感度 × 頻率分流"}

    SPLIT -->|"95%+ 一般與每幀熱路徑"| T0["保留於 JVM JIT<br/>效能損耗目標 < 2~5%"]
    SPLIT -->|"高頻敏感計算 / 封包 / 金鑰拼裝"| T1["Tier 1：強化直接 Native C（P3 IR → C）<br/>lock-free Atomic JNI 快取 + 加密註冊表<br/>間接 JNIEnv + 輕量 MBA/間接分支 + -O2 -s"]
    SPLIT -->|"極機密冷路徑（授權 / 防篡改主門）"| T2["Tier 2：強化客製 Register VM<br/>原生自訂 ISA（取代雙層解譯）<br/>per-build opcode 置換 + superinstructions + 滾動解密"]

    T1 <-->|"能力信封（volatile long）<br/>原生反附加 / 完整性檢查"| ENV["跨層金鑰與狀態耦合"]
    T2 <-->|"異常時靜默污染金鑰<br/>不走顯性 exit 分支"| ENV
    ENV -->|"執行期動態注入解密金鑰與流控哨兵"| T0
```

### 各層職責與目標指標

1. **Tier 0（全庫／每幀熱路徑，目標穩態開銷 < 2～5%）**
   - 嚴格留在 JVM JIT 執行，透過 `@PerFrame` 等註解排除高開銷轉換。
   - 在現有前端上逐步強化：控制流套用指令數視窗（避免大方法去最佳化）、導入 per-site MBA 常數（消滅可批次抽取的常數池表）、冷呼叫點使用 `invokedynamic`（`ConstantCallSite` 在暖機後可由 JIT 內聯）且金鑰改由跨層能力信封派生。
2. **Tier 1（敏感計算與業務邏輯，目標 1x～4x 原生速度）**
   - 以 P3 共用型別化 IR 產生直接 C 程式碼，取代現有慢速的 `jnic_interp.c` 解譯器。
   - **效能必備**：`ClassCacheEntry` 風格的 lock-free `_Atomic` 類別／成員快取（搭配 owner-ClassLoader fallback 與安全的類別卸載生命週期）、原始型別無裝箱、按需批次陣列處理、`-O2 -Wl,-s`。
   - **抗靜態還原必備（正面擊敗 `OpenJNIC-Deobfuscator`）**：
     - 消滅逐類 `Java_*` 導出與明文 `.rdata` `JNINativeMethod[]`；僅留單一隨機化名稱入口，於 `JNI_OnLoad` 動態解密字串／註冊表、完成 `RegisterNatives` 後立刻清零緩衝區。
     - `JNIEnv` 函式表複製並以執行期遮罩間接派發，打破固定偏移識別。
     - 對關鍵算術與分支導入可驗證的輕量 MBA、間接跳轉與加密字串表。
     - 外層封裝改為標準 **AEAD**（ChaCha20-Poly1305 或 AES-128-GCM），AAD 綁定版本／目標平台／build ID／policy hash；Windows 優先使用反射式記憶體 PE 載入（失敗再降級至隔離暫存檔），並於 native 層掃描 `instrument.dll`/`jdwp.dll`/`attach.dll`。
3. **Tier 2（極機密冷路徑，目標穩態冷呼叫 < 0.1 ms）**
   - 針對授權、反破解決策、核心狀態機等少量冷方法，採用**原生自訂 Register VM**（直接把既有 161-opcode Register ISA 或其 P3 IR 後繼版本下沉為原生 C 執行，徹底取代「C 解譯 JVM bytecode 去跑 Java VM」的雙層 `vm-native`）。
   - 安全強化：真正 per-build／per-method opcode 置換與 handler 多樣化、2～5 指令 superinstruction 融合、分段／滾動解密、移除 `CodePool` 明文指紋（`"lira-vm/2"`、固定欄位／方法名），並整合能力信封式完整性驗證。

---

## 5. 對既有 P3 草案與階段順序的務實調整

對照工作樹內三份研究草案（[P3-ENCLAVE-EXECUTION.md](P3-ENCLAVE-EXECUTION.md)、[P3-JNIC-DIRECT-TRANSLATION.md](P3-JNIC-DIRECT-TRANSLATION.md)、[P3-K-OTP-MULTI-LAYER.md](P3-K-OTP-MULTI-LAYER.md)）與原 [08-Roadmap-and-Tasks.md](08-Roadmap-and-Tasks.md)，建議採納以下調整：

1. **確認否決 SGX／SEV Enclave**：桌面端已棄用 SGX、ECALL/OCALL 成本高達數千週期、硬體部署門檻與本專案客群（含終端客戶端）不符，短期與中期皆不投入。
2. **確認否決 K-OTP／BFVM 多層 VM**：3～15× 效能懲罰與 2 MB+ stack 預算直接違背低開銷初衷；應透過單層客製 ISA + 多樣化 + 跨層耦合達到高防護，而非盲目堆疊直譯層數。
3. **縮短 P3～P8 瀑布鏈**：不必等 P4 全套資料流最佳化與 P6 全功能 Native VM 全部收尾才碰直接 Native。當 **P3 最小化共用 SSA IR**（含精確例外表、verifier 與 policy 標記）通過 plain-JVM oracle 後，應並行推進兩條窄垂直切片：
   - **切片 A（Tier 1 原型）**：純計算 + lock-free JNI 快取 + 完整多型 catch 分派 + 加密註冊表的直接 C codegen，用來替換 Legacy `jnic_interp.c` 並與現有 Java VM／JNT3 跑同組 benchmark；
   - **切片 B（Tier 2 原型）**：把現有 Register VM ISA 直接下沉為原生 C 解譯器（原生 `w[]`/`r[]` frame，不經過 `fnj_exec`），立即消滅 65～112x 的雙層解譯瓶頸。

---

## 6. 分階段落地路線與驗收門檻

| 階段 | 目標工作項 | 必要驗收門檻 |
| --- | --- | --- |
| **S1：止血與正確性收斂（立即）** | ① 合併 `codex/vm-native-correctness-fixes` 恢復 `main` 的 Native 建置；② 修復 `Lifter` 靜默算錯（`dconst_1`、`ldc` fold 順序、`dup` 折疊、平行搬移環、分支／switch join moves）；③ 移除生產執行期 `fvm.debug` 後門與全域鎖；④ 修補 `jnic_interp.c` 弱引用卸載、`fnj_init` 同步、`boolean` 遮罩與 `CEmitter` C11 字面值／`NativeLoader` 資源上限。 | 全套 Gradle 驗證（JDK 8/17 + C 合約）通過；新增 `lifter-edge-semantics` 差分回歸在三模式全綠。 |
| **S2：Java VM 效能收尾與真封裝強化（短期）** | ① Stub 內 `MethodHandles.lookup()` 改為每類快取 `private static final Lookup`，將 combined 配置壓向近 0 B/op；② `ProgramState.enter()` 改用能力信封 + 低頻取樣，消滅多執行緒 `AtomicLong` 爭用；③ 將 `BlobPacker`／`NativeLoader` 升級為真正 AEAD，移除無用 `META-INF/lira/seed.bin`；④ `Renamer` 涵蓋 `Pool` 成員名與 `NativeLoader`，加密 `fnj_strs[]` 與註冊表，升級 `-O2 -Wl,-s`。 | 固定 JMH profile 雙 JDK 達標且無退步；新增自動化靜態解包負例測試（驗證靜態腳本無法直接從 header／`.rdata`／`Pool` 提取明文）。 |
| **S3：P3 最小共用 SSA IR + Tier 1 直接 Native 原型（中期）** | ① 依 [02-IR-and-Compiler.md](02-IR-and-Compiler.md) 建立型別化 SSA IR、verifier 與 policy 傳遞；② 實作 Tier 1 直接 C codegen（lock-free `_Atomic` JNI 快取、owner-ClassLoader fallback、完整 catch 型別分派、間接 `JNIEnv`、輕量 MBA／間接跳轉）；③ 實作 Windows 反射式記憶體 PE 載入（附 temp fallback）與原生 agent 模組偵測。 | 50+ fixtures 雙 JDK 語意等價；對照 `OpenJNIC-Deobfuscator` 類靜態還原測試無法自動還原；純計算熱點達 plain 的 2～5 倍內。 |
| **S4：Tier 2 原生 Register VM + 跨層耦合（中長期）** | ① 將 Register ISA 下沉為原生 C 解譯器（原生 frame + bounded local ref arena + superinstructions + 滾動解密）；② 實作前端 `invokedynamic`／流控哨兵與 Native／VM 能力信封的跨層金鑰耦合與靜默毒化；③ 執行 [07-Verification-and-Benchmarks.md](07-Verification-and-Benchmarks.md) 定義的正式 P7 防護 profile。 | 徹底取代雙層 `vm-native`；原生 VM 穩態速度進入 plain 的 20 倍預算內；跨建置通用還原工具在固定預算內失敗。 |
| **S5：編譯器最佳化與產品 Promotion（長期）** | 評估 O2/O3、LTO、PGO、object cache invalidation、Linux／macOS 實機執行與 Tenacity 完整幀時間／長時 GC 驗收，確認無回歸後以獨立 commit 調整預設值。 | 多平台、多機器、雙 session 效能與產品場景全過，建立 `last-release-good` 與回滾演練收據。 |

---

## 7. 誠實的邊界與不宣稱範圍

- 本機執行的客戶端軟體，只要執行在使用者完全控制的機器上，任何金鑰與解密後指令在理論上都能透過足夠時間的動態除錯／硬體追蹤被觀察。
- 本架構的目標是：**讓現成通用靜態去混淆器與自動化腳本完全失效，把逆向成本從「幾分鐘跑腳本」拉升到「需要針對單一版本進行昂貴的跨層動態逆向」，同時維持客戶端實戰幀率與啟動速度。**
- 在各階段尚未完成對應的差分測試、配對效能與 P7 防護實測前，不得以本文件作為已達成資格的宣稱。
