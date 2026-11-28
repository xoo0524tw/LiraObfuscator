# P3：K-OTP 多層 VM 架構研究

最後更新：2026-11-17。本文檔研究 kboxObfuscator 的多層虛擬機策略，評估 Lira 是否需要類似設計。

---

## 1. 架構對比

### 1.1 Lira 當前架構（P2）

```
Java Bytecode
    ↓
Register VM (自定義 ISA)
    ↓ (vm-native 模式)
Native Code (C interpreter)
    ↓
x86-64 Machine Code
```

**特點**：
- 單層虛擬化：JVM bytecode → Register VM
- VM 使用 register-based ISA，非 stack-based
- Native 層是 C interpreter，執行 VM ISA
- Frame lifecycle 使用 arena 或 fresh 模式
- Typed adapter 直接索引（PC-based），無二分查表

### 1.2 kboxObfuscator 多層架構

```
Java Bytecode
    ↓
VMP (Virtual Machine Protection)
    ↓
BFVM (Brainfuck VM) / BrainfuckShield
    ↓
K-OTP (One-Time Pad Layer)
    ↓
Native Code
```

**四層說明**：

#### 第一層：VMP (Virtual Machine Protection)
- 方法體翻譯為自定義 stack-based bytecode
- 常量池按方法獨立編碼，執行前按 key 解密
- 使用 `VmpInterpreter` 執行（Java + 原生雙路徑）
- 類解析使用聲明類的 loader（JVM 語義一致）

#### 第二層：BFVM / BrainfuckShield
- **BFVM**：方法體 → Brainfuck 方言，由 `VmCore` 解釋執行
- **BrainfuckShield**：對 VMP 方法再做 ChaCha20 加密 + 方言解釋
- 形成二次虛擬化：VMP → BFVM 包裝
- 支援物件／陣列／異常／反射

#### 第三層：K-OTP (One-Time Pad)
- `P = compile(method)`
- `A = P XOR ks(seed, site, epoch, chain)`
- 執行時還原 `P`，隨後用時間／執行緒／參數指紋重算 `A`
- **靜態產物沒有穩定方法體**
- 每次執行後就地重隨機

#### 第四層：Native (JNIC + kboXShield)
- **JNIC**：方法翻譯為 C，編譯為共享庫，`RegisterNatives` 綁定
- **kboXShield**：PE 壳（全節 ChaCha20、合成導入表、函數級虛擬化、指令變異、平坦化）

---

## 2. 複雜度分析

### 2.1 Lira P2 複雜度

| 項目 | 當前狀態 |
|---|---|
| VM 層數 | 1（Register VM） |
| ISA 指令數 | 161（含 TYPED_FIELD、TYPED_INVOKE） |
| Frame 模式 | fresh (預設) / arena |
| Adapter | typed（PC 直接索引）/ legacy（opcode） |
| 每 64 次 entry | integrity check (checksum) |
| Native runtime | 可選（預設 Java） |
| 分發機制 | switch-case 或函數指標表 |

**語意保證**：
- Frame lifecycle 嚴格遵守 ADR-005（acquire/release/borrow）
- Site binding 固定（ABI、Pool、codeId 驗證）
- Typed adapter 的 descriptor 精確到 `(Frame)V`
- 失敗路徑可重試（ProgramState lazy row alias）

### 2.2 kboxObfuscator 複雜度

| 項目 | 狀態 |
|---|---|
| VM 層數 | 1–4（VMP / BFVM / BrainfuckShield / K-OTP 可組合） |
| 差異化機制 | per-build seed、handler 布局置換、opcode 映射、分發表重建 |
| 加密層 | AES-256-CTR (字串)、ChaCha20 (節、OTP) |
| 密鑰派生 | `SHA-256(hwFingerprint || buildSeed || domainTag || salt)` |
| 靜態分析對抗 | 方法拆分、不透明狀態機、蜜罐、反反編譯器 |
| 運行時對抗 | 反調試金絲雀、完整性檢查、反射白名單門 |

**每次建置變化的結構**：
1. 構建種子（`--shield-seed` 固定則可復現）
2. 處理函數表布局（handler 索引／順序）
3. 操作碼映射（虛擬指令的 opcode 經置換）
4. 分發表（運行期重建：旋轉／掩碼／間接表）
5. IR 變異（`--shield-ir` 控制層級）
6. CFG 平坦化（基本塊順序與派發器數量）

---

## 3. 效能影響評估

### 3.1 Lira P2 效能基線（2026-10-29）

**invokeField benchmark**（工具 SHA-256 `3651da20...`）：
- 正式兩輪共 800 fork、200 verification、2,000 startup、2,100 allocation
- **combined 對 P1 耗時比**：
  - JDK 8：session1 `0.69341 [0.67064, 0.71072]`、session2 `0.68758 [0.61498, 0.76125]`
  - JDK 17：session1 `0.75505 [0.74160, 0.76684]`、session2 `0.77159 [0.76033, 0.78166]`
- **改善幅度**：22.8%～31.2%（達 ≤0.8 門檻）
- **配置殘餘**：JDK 8 約 24 B/op、JDK 17 約 32 B/op（非零配置）

**Stack budget**（arena-recursion-depth）：
- fresh 模式：960k～1024k 最小 `-Xss`
- arena 模式：1024k～1056k（acquire 三層增加約 37,680 B）
- C interpreter entry 至少 12,560 B

### 3.2 多層 VM 的效能代價推估

**假設情境 1：VMP 單層**
- Stack-based VM 通常比 register-based 慢 1.5–3× （文獻共識）
- 常量池解密（每次執行前）：額外開銷
- 若 Lira 改為 stack VM，預估 P1 的 1.5–2× 耗時（未實測）

**假設情境 2：VMP + BFVM 雙層**
- Brainfuck 方言解釋：每個 Java opcode 可能對應數十個 BF 操作
- 二次虛擬化：外層 VMP interpreter 呼叫內層 BFVM interpreter
- 預估總耗時：P1 的 3–10× （高度推測）

**假設情境 3：VMP + BrainfuckShield + K-OTP 三層**
- K-OTP 每次執行：XOR 還原 `P`、執行、重算 `A`、就地覆寫
- ChaCha20 解密開銷
- 預估總耗時：P1 的 5–15× （高度推測）

**假設情境 4：加上 kboXShield Native 壳**
- PE 全節 ChaCha20 解密（載入時一次）
- 函數級虛擬化、指令變異、CFG 平坦化
- 預估額外開銷：10–30%（載入時）+ 執行期開銷視變異程度

**結論**：
- Lira P2 已達 22.8%～31.2% 改善，超越 P1 基線
- 多層 VM 會犧牲 3–15× 效能（推測），可能回到 P1 以下
- **除非產品需求明確要求「最大化靜態分析對抗」而非「生產可用效能」，否則不建議採用**

### 3.3 Stack budget 風險

| 模式 | 最小 stack | 風險 |
|---|---|---|
| Lira fresh | 960k～1024k | 可接受（JVM 預設 1MB） |
| Lira arena | 1024k～1056k | 邊界值，需明確文件 |
| + VMP 層 | 推估 +200k～500k | 可能需 1.5MB |
| + BFVM 層 | 推估 +300k～800k | 可能需 2MB+ |
| + K-OTP 層 | 推估 +100k～300k | 未知 |

**註**：kboxObfuscator 文檔未披露其 stack budget 實測值。

---

## 4. 防護強度對比

### 4.1 Lira P2 防護機制

| 機制 | 狀態 |
|---|---|
| JVM bytecode 隱藏 | ✅ 轉換為 Register VM ISA |
| Native interpreter | ✅ C interpreter（可選） |
| ISA 自定義 | ✅ 161 opcode，非 JVM 標準 |
| Typed adapter | ✅ PC 直接索引，descriptor `(Frame)V` |
| Frame lifecycle | ✅ arena/fresh，acquire/release 契約 |
| Site binding | ✅ ABI、Pool、codeId 驗證 |
| Integrity check | ✅ 每 64 次 entry checksum |
| 常量加密 | ❌ 未實作（constants 明文在 ProgramState） |
| 控制流混淆 | ❌ 未實作 |
| 反調試 | ❌ 未實作 |
| 反完整性檢查 | ❌ 未實作 |

**已有能力邊界**（PROGRESS.md §能力邊界）：
- Monitor 明確拒絕
- Signature-polymorphic 呼叫拒絕
- Caller 身分敏感操作按 capability 拒絕
- Synchronized target 經 JVM entry，禁止直接 body call

### 4.2 kboxObfuscator 防護機制

| 機制 | 狀態 |
|---|---|
| 多層 VM | ✅ VMP / BFVM / BrainfuckShield / K-OTP 可組合 |
| 每次建置差異化 | ✅ seed、handler 布局、opcode 映射、分發表 |
| 常量加密 | ✅ AES-256-CTR、密鑰表 KBNL 盲化 |
| 字串加密 | ✅ AES-256-CTR，域分離密鑰派生 |
| K-OTP 動態變異 | ✅ 靜態產物無穩定方法體，執行後重隨機 |
| 控制流混淆 | ✅ CFG 平坦化、不透明狀態機、異常跳轉 |
| 反調試 | ✅ 反調試金絲雀、完整性檢查 |
| 反反編譯器 | ✅ 方法拆分、蜜罐、哨兵交錯 |
| 反射白名單門 | ✅ `Class.forName` 白名單 |
| Native 壳 | ✅ kboXShield（PE 全節加密、導出表重建、異常展開） |

**差異化可度量性**（KBOXSHEID-DIFFERENTIATION.md）：
- 同輸入不同 seed：產物 SHA-256 必然不同
- 相同 seed 重複建置：位元組一致（可復現性）
- 跨建置迁移率：手工標注的 handler 語義表在另一建置的複用比例（越低越好）

**誠實口徑**：
- 文檔明確寫「不能聲稱強度超過 Themida/VMProtect」
- 尚無公開的第三方分析報告
- 只提供可執行的度量協議與工具入口

---

## 5. 建議

### 5.1 Lira 是否需要多層 VM？

**不建議採用**，理由如下：

#### 5.1.1 效能優先原則
- Lira P2 已達 22.8%～31.2% 改善（對 P1）
- 多層 VM 預估耗時 P1 的 3–15×，會**抵銷所有效能改善**
- 產品目標（Tenacity）需要生產可用效能，非純對抗場景

#### 5.1.2 Stack budget 風險
- Lira arena 模式已需 1056k stack
- 每增加一層 VM，stack 需求可能增加 200k–800k
- 多層情境可能需 2MB+ stack，超出 JVM 預設值，影響部署

#### 5.1.3 複雜度與維護成本
- Lira P2 已有 161 opcode、typed adapter、site binding、integrity check
- 再增加 BFVM / K-OTP 層會大幅增加：
  - 測試矩陣（50 fixture × 3 模式 × 多層組合）
  - 除錯難度（多層 interpreter 互相巢套）
  - 回滾與驗證成本

#### 5.1.4 現有機制已足夠
- Register VM ISA 已非 JVM bytecode，需要專用 deobfuscator
- Native interpreter 隱藏了 ISA 執行邏輯
- Typed adapter 與 site binding 提供語意保證
- Integrity check 每 64 次 entry 防篡改

### 5.2 可選的增強方向（若需提升防護）

**優先順序由高到低**：

#### 5.2.1 常量加密（P7 範圍）
- 目前 ProgramState 的 constants 為明文
- 可參考 kbox 的 AES-256-CTR + 域分離密鑰派生
- **影響**：中等複雜度，效能開銷小（lazy 解密）

#### 5.2.2 控制流混淆（P4 範圍）
- IR 最佳化階段引入控制流變換
- 參考 kbox 的 CFG 平坦化、不透明謂詞
- **影響**：需要 IR passes 基礎建設

#### 5.2.3 Per-build 差異化（P7 範圍）
- 引入建置種子，讓 opcode 映射、handler 布局可變
- 參考 kbox 的 `--shield-seed` 機制
- **影響**：需要可復現建置基礎建設

#### 5.2.4 反調試與完整性檢查（P7 範圍）
- 運行期金絲雀、checksum 驗證
- 參考 kbox 的 `AntiDebug`、`IntegrityChecker`
- **影響**：獨立模組，可漸進式加入

#### 5.2.5 K-OTP 風格動態變異（研究階段）
- 最高複雜度，需要：
  - 執行後就地重寫 ProgramState
  - 時間／執行緒／參數指紋計算
  - 保證語意不變的 XOR keystream 生成
- **影響**：極高複雜度，效能開銷大，除非明確需求否則不實作

### 5.3 P3 實作建議

**若 P3 定義為「IR 前端與最佳化」**（如 PROGRESS.md §階段表所示）：
- 建立 IR 模型（SSA / 基本塊 / CFG）
- 實作 IR passes（常量傳播、死碼消除、控制流簡化）
- 保持 Register VM 作為 IR 的 lowering target
- **不引入多層 VM**

**若 P3 需要防護提升**：
- 優先實作 §5.2.1（常量加密）與 §5.2.2（控制流混淆）
- 延後 K-OTP 至明確產品需求出現時

---

## 6. OpenPhantomShield 與 Skidfuscator Enterprise 簡評

### 6.1 OpenPhantomShield
- **來源**：`D:/OpenArchive/Obfuscator/OpenPhantomShield/README.md`
- **架構**：Transformer 模式，支援 `string_obfuscation`、`native_obfuscation` 等
- **特點**：
  - 配置驅動（YAML）
  - Filter 支援（`+`/`-` 規則）
  - Transformer 可組合
- **缺少**：README 未描述多層 VM 或 K-OTP 類似機制
- **評價**：通用混淆器框架，無特殊多層 VM 設計

### 6.2 Skidfuscator Enterprise
- **來源**：`D:/OpenArchive/Obfuscator/Skidfuscator Enterprise/README.md`
- **內容**：僅有標題與 Discord 連結，無技術文件
- **評價**：無法評估，文檔不足

### 6.3 對 Lira 的啟發

**OpenPhantomShield**：
- Transformer 架構可參考（已在 P2 實作為獨立 pass）
- Filter 規則可參考（Lira 已有 policy 機制）

**Skidfuscator Enterprise**：
- 文檔不足，無法提取有效設計

**kboxObfuscator**：
- 多層 VM 設計精細，但效能代價高
- 密鑰派生與域分離機制可參考
- Per-build 差異化機制可參考
- 誠實度量協議值得學習

---

## 7. 結論

### 7.1 架構選擇
- **Lira 當前架構（單層 Register VM + Native interpreter）已足夠**
- 不建議引入 BFVM / K-OTP 多層虛擬化
- 效能與可維護性優先於最大化靜態分析對抗

### 7.2 後續方向
- P3 專注於 IR 前端與最佳化基礎建設
- P4 引入 IR passes（常量傳播、控制流變換）
- P7 加入常量加密、per-build 差異化、反調試
- K-OTP 風格動態變異列為長期研究項目，非近期實作

### 7.3 效能基準
- 維持 P2 的 22.8%～31.2% 改善（對 P1）
- 任何新機制必須通過效能門檻（≤ 0.8 ratio）
- Stack budget 控制在 1.5MB 以內

### 7.4 驗證要求
- 新機制需完整矩陣（50 fixture × 3 模式 × 雙 JDK）
- 效能需兩輪 formal session（各 400 fork）
- 產品需受控場景與回滾演練
- 遵循既有驗證協議（docs/Native-Optimize-Project/07-Verification-and-Benchmarks.md）

---

## 附錄 A：參考文獻

- `D:/OpenArchive/Obfuscator/kboxObfuscator/docs/KBOXSHEID-DIFFERENTIATION.md`
- `D:/OpenArchive/Obfuscator/kboxObfuscator/docs/KBOXSHEID.md`
- `D:/OpenArchive/Obfuscator/kboxObfuscator/docs/ARCHITECTURE.md`
- `D:/OpenArchive/Obfuscator/OpenPhantomShield/README.md`
- `D:/OpenArchive/Obfuscator/Skidfuscator Enterprise/README.md`
- LiraObfuscator `docs/Native-Optimize-Project/PROGRESS.md`
- LiraObfuscator `docs/Native-Optimize-Project/P2-SCOPED-DELIVERY-2026-10-30.md`

## 附錄 B：術語對照

| 術語 | Lira | kboxObfuscator |
|---|---|---|
| 虛擬機 | Register VM (ISA) | VMP (stack-based) |
| 第二層 | — | BFVM / BrainfuckShield |
| 動態變異 | — | K-OTP |
| Native 層 | C interpreter (optional) | JNIC + kboXShield |
| Frame 管理 | arena / fresh + acquire/release | — |
| Site binding | ABI + Pool + codeId | — |
| Adapter | typed (PC-indexed) / legacy | — |
| 完整性檢查 | 每 64 次 entry checksum | AntiDebug + IntegrityChecker |
| 常量加密 | 未實作 | AES-256-CTR + KBNL |
| 差異化 | 未實作 | per-build seed + opcode 映射 |
