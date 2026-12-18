# Lira 暫存器 VM 保護設計（`vmtool` / `vmrt`）

Lira 的 VM 保護模組將選定方法的 JVM 棧式位元組碼提升（lift）為自訂暫存器指令集（ISA），加密打包至自動生成的程式池類別中，並於執行期由注入的純 Java 8 虛擬機解譯執行。

## 1. 定位與適用場景

- **跨平台零原生依賴**：執行期為純 Java 8 位元組碼，目標程式無需額外動態庫即可跨作業系統與架構執行。
- **適用目標**：授權檢核、金鑰推導、核心協議與演算法等**小而關鍵**的方法。
- **效能考量**：解譯執行必然帶來額外分派開銷（實際倍率依工作負載與 JVM 版本而異，詳見 [benchmark/README.md](../benchmark/README.md)），不建議套用於高頻熱迴圈。

## 2. 編譯與轉換管線（`vmtool`）

```text
輸入 JAR ──> 方法選取（白名單 / 註解）──> 能力檢查（Capability Check）
                                              │
                                              ▼
                                    Lifter（棧式 → 暫存器 IR）
                                              │
                                    ├─ 立即值折疊（可由 --vm-no-fold 關閉）
                                    ├─ 基本塊重排（可由 --vm-no-shuffle 關閉）
                                    └─ 每方法暫存器基址隨機化
                                              │
                                              ▼
                                    VmEncoder（per-build opcode 遮罩 + ChaCha20 加密）
                                              │
                                              ▼
                                    CodePoolGen + StubEmitter + TypedAdapterEmitter
                                              │
                                              ▼
                                    輸出 JAR（原方法替換為 stub + 注入隨機化命名之 vmrt）
```

### 2.1 棧式至暫存器提升（`Lifter`）
- 區域變數槽與運算元堆疊深度直接映射至靜態決定型別（primitive wide 槽 vs reference 槽）的暫存器段，消除執行期型別標籤與不必要的 load/store 對。
- 在控制流合流點自動產生平行搬移（parallel move）序列對齊入口暫存器狀態；例外處理器入口嚴格遵循 JVM 語意（僅保留例外物件暫存器）。
- 支援立即值折疊 superinstruction（將常數載入與後續運算／條件分支融合以減少分派次數）及基本塊物理重排（入口區塊維持在虛擬 `pc = 0`）。

### 2.2 編碼與防護機制（`VmEncoder` / `CodePoolGen`）
- **Per-build 指令遮罩**：每次建置以種子推導獨立的 opcode 遮罩，避免固定解碼表外洩。
- **加密程式流**：指令流經 ChaCha20 加密並編碼存入自動生成的 `CodePool` 類別，於類別初始化期解密載入。
- **隨機化執行期命名**：注入的 `vmrt` 套件與類別名稱隨每次建置隨機化，並支援可選的 `--vm-nativeize-runtime` 將部分執行期方法進一步轉入 Native 層。
- **完整性抽檢**：程式池附帶校驗資訊，執行期定期抽檢當前方法指令流完整性。

### 2.3 呼叫橋接與 Stub（`StubEmitter` / `BridgePlan` / `TypedAdapterEmitter`）
- 針對原方法的存取權限、父類 `super` 呼叫與受保護成員存取產生對應橋接計畫，保留 JVM 原始的存取檢查、類別初始化與連結錯誤順序。
- 透過型別特化配接器與原始位元回傳槽降低呼叫與回傳路徑的裝箱成本。

## 3. 執行期設計（`src/main/loaderjava/.../vmrt`）

- **Java 8 相容**：獨立以 `--release 8` 編譯，並在驗證階段於真實 Java 8 JVM 上搭配 `-Xverify:all` 測試。
- **無裝箱 Frame 與 FrameArena**：Frame 分離 `long[]`（所有 primitive 原始位元）與 `Object[]`（物件參考），並支援 `fresh` 與 `arena` 兩種 frame 管理模式；配合 `RuntimeLifecycleCheck` 驗證多 classloader 卸載與 GC 回收不外洩。
- **單一 `int switch` 分派**：避免巨多形 handler 陣列呼叫，保留 HotSpot JIT 內聯與最佳化機會。

## 4. 能力邊界與明確拒絕契約

Lira 採取**不靜默損壞語意**的原則：超出支援邊界的方法會回報明確的能力拒絕碼並保留原 Java 實作，或於嚴格模式下中止轉換：

- 不虛擬化 `<init>`（建構子）與 `<clinit>`（靜態初始化器）。
- 含 `invokedynamic`（如 Java 9+ 字串串接或 lambda，若目標以 `--release 8` 編譯則字串串接走 `StringBuilder` 可正常虛擬化）與 `JSR/RET` 的方法會被拒絕或留於 Java。
- 超大常數或超出執行期資源上限的方法、以及不支援的 `monitor` 路徑均由能力檢查明確攔截。
- 相關單元與回歸驗證位於 `src/test/java/net/allenpixel/obfuscator/vmtool/` 與 `vmrt/`，可透過 `./gradlew :unitCheck :java8RuntimeCheck` 執行。
