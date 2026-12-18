# Lira Native JNI 保護設計（`nativetool` / `nativeloader`）

Lira 的 Native 保護模組將選定方法轉為 `ACC_NATIVE` 宣告，將原方法體序列化並加密打包進原生動態庫，於執行期由注入的 Java 8 載入器解密載入並透過 JNI 完成原生方法註冊。

## 1. 定位與使用順序

- **與前端混淆協作**：JNI 註冊依賴類別與方法的最終符號名稱，因此建議先執行前端改名與混淆（輸出 `changeLogFileOut`），再透過 `protect` 子命令帶入 `--mapping` 執行 Native 保護。
- **與 VM 保護組合**：可在單次 `protect` 呼叫中同時指定 `--vm-select` 與 `--select`，依序套用 VM 與 Native 兩層保護。
- **效能特性**：目前 Native 後端採用序列化位元組碼搭配共用 C 直譯器的架構，存在 JNI 邊界與直譯分派開銷（詳見 [benchmark/README.md](../benchmark/README.md)），目標是隱藏方法體實作而非取代 HotSpot JIT 加速熱迴圈。

## 2. 系統管線（`nativetool`）

```text
輸入 JAR ──> 方法選取（--select / --mapping）──> 能力檢查（CapabilityRejected）
                                                     │
                                                     ▼
                                           方法體序列化 + 常數池重映射
                                                     │
                                                     ▼
                                           ChaCha20 加密打包（build seed 推導）
                                                     │
                                                     ▼
                                           Zig / C 工具鏈編譯共用 C 直譯器（.dll / .so）
                                                     │
                                                     ▼
                                           JAR 改寫：清空方法體 + ACC_NATIVE
                                                    + <clinit> 載入觸發 + NativeLoader 注入
```

### 2.1 方法選取與能力檢查
- 透過白名單（`ClassName#methodName#descriptor`）選取目標方法，可搭配前端對照表以原始名稱進行匹配。
- `<init>`、`<clinit>`、`abstract`、`bridge`、含 `invokedynamic` / `JSR` / `RET`、或超過固定堆疊／區域變數上限的方法會觸發明確的能力拒絕，確保不會產生不安全的原生緩衝區存取或損壞 JVM 語意。

### 2.2 序列化與共用 C 直譯器
- 將選定方法的指令流與精簡常數池（類別、欄位、方法、字串與各數值常數索引）序列化為緊湊格式並加密。
- 共用 C 直譯器（`nativetool/jnic_interp.c` / `.h`）負責解譯執行、維護與 JVM 一致的例外表分派語意，並依呼叫端 classloader 快取 JNI 符號查詢結果。
- 透過 `LIRA_CC`（預設支援 Zig 或系統 C 編譯器）建置目標平台動態庫。

### 2.3 載入器注入與類別載入期註冊（`NativeLoader`）
- `src/main/loaderjava/net/allenpixel/obfuscator/nativeloader/NativeLoader.java` 以 `--release 8` 獨立編譯。
- 每個包含受保護原生方法的類別都會在 `<clinit>` 注入載入觸發點，避免因入口順序不同導致 `UnsatisfiedLinkError`。
- 載入器解壓並載入對應平台動態庫後，支援透過 `JNI_OnLoad` 與依類別傳入的顯式註冊函式完成 `RegisterNatives`，確保在自訂 `ClassLoader` 環境下仍可正確綁定。

## 3. 已知限制與驗證

- **平台覆蓋**：目前以 Windows x64（`.dll`）為主要驗證目標；Linux／macOS 目標列於後續擴展項目。
- **JNI 反射／`MethodHandle` 邊界**：部分經由 JNI 呼叫 `MethodHandle.invoke` 的路徑目前仍受限，相關契約由差分測試與能力檢查明確追蹤。
- **驗證方式**：
  - 契約與選項單元檢查：`./gradlew :unitCheck`
  - 端對端多模式差分語意驗證：`python scripts/differential-check.py --modes native,vm-native --out build/diff-run`（需配置 `LIRA_CC` 與 JDK 17）。
