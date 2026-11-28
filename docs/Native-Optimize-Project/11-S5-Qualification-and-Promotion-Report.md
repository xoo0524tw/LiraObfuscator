# Stage S5 驗收、編譯器 Profile 與 Promotion 評估報告

- 建立日期：2026-11-27
- 分支：`codex/s5-tiered-mix-opt-and-qual-20261127`
- 凍結測試工具：`.evidence/native-optimize/s5-20261127-v1/lira.jar`
- 工具 SHA-256：`8d1afe7e2b8b4c2da2936cd6624f95315883d1ee1cf10edc8e5f72cc3c85672f`
- 本報告遵循 [07-Verification-and-Benchmarks.md](07-Verification-and-Benchmarks.md) 的三維分離口徑（`correctness` / `performance` / `protection`）與 `function-verified` ≠ `promotion-ready` 原則。

---

## 1. S5 階段新增能力總覽

1. **單一 DLL 混合三層保護（`--select` + `--native-vm-select`）**
   - 同一份受保護 JAR 與同一顆反射式 PE32+（或 ELF64／Mach-O）原生庫可同時承載：
     - **Tier 1 Direct Native（`--select --native-mode direct-required`）**：高頻純計算／控制流直接編譯為原生 C11 函式。
     - **Tier 2 Native Register VM（`--native-vm-select`）**：極機密冷路徑進入客製 `FNJV` 暫存器 VM，共用 AEAD 字串表與跨層能力信封。
     - **Tier 0 / Java VM（`--vm-select`）**：可選配 Java Register VM（`arena`/`typed-auto`）並耦合 `NativeLoader.capabilityEnvelope()`。
   - 重疊選取同一方法於 `--select` 與 `--native-vm-select` 時採 fail-closed 立即拒絕。
2. **編譯器最佳化組態（`--native-opt-profile balanced|speed|size`）**
   - `balanced`（預設）：`-O2 -std=c11 -fvisibility=hidden` ＋ 符號剝離（`-Wl,-s`／`-Wl,-x`）。
   - `speed`：`-O3 -funroll-loops` ＋ 符號剝離。
   - `size`：`-Os -ffunction-sections -fdata-sections` ＋ 區段回收（`-Wl,--gc-sections`／`-Wl,-dead_strip`）＋ 符號剝離。
3. **安全隔離的 Zig 基礎庫快取（`--native-cache-dir` / `LIRA_ZIG_CACHE_DIR`）**
   - 以編譯器路徑與檔案身分雜湊隔離 `ZIG_GLOBAL_CACHE_DIR`，僅重用 Zig 內容定址的編譯器／sysroot 基礎快取；每建置生成的 `jnic_data.c`（含 AEAD 金鑰與多樣化置換）一律於獨立 `workDir` 重新編譯，絕不快取輸出原生庫。

---

## 2. 跨平台交叉編譯、編譯器 Profile 與快取失效實測

證據目錄：`.evidence/native-optimize/s5-20261127-v1/profiles-and-xplat/summary.json`（腳本 `scripts/check-s5-profiles-and-crossplatform.py`）。

### 2.1 三平台交叉編譯（單一混合 Tier 1 + Tier 2 產物，Zig 0.15.2）

| 目標平台 | 產出檔案 | 大小 | 二進位魔術標頭 | 明文業務／`FNJ*` 殘留 | 實機執行狀態 |
| --- | --- | ---: | --- | ---: | --- |
| `windows-x64` | `native.dll` | `91,648 B` | `MZ`（PE32+） | `0` | 已實機驗證（JDK 17 & Java 8，Reflective PE + `-javaagent` 靜默毒化） |
| `linux-x64` | `native.so` | `79,600 B` | `\x7fELF`（ELF64） | `0` | 僅完成交叉編譯與靜態二進位驗證；**尚未於 Linux 實體機執行** |
| `macos-x64` | `native.dylib` | `68,022 B` | `\xcf\xfa\xed\xfe`（Mach-O 64） | `0` | 僅完成交叉編譯與靜態二進位驗證；**尚未於 macOS 實體機執行** |

### 2.2 三組編譯器最佳化 Profile 對照（Windows x64，共享安全 Zig 快取）

| Profile | 暖快取建置耗時 | 核心 DLL 大小 | Tier 1 Direct Native（200k 迴圈） | Tier 2 Native VM（50k 迴圈） | 明文殘留 |
| --- | ---: | ---: | ---: | ---: | ---: |
| `balanced` (`-O2`) | **`1.02 s`** | `91,648 B` | **`0.286 ms`** | `2.384 ms` | `0` |
| `speed` (`-O3 -funroll-loops`) | `2.02 s` | `91,648 B` | `0.286 ms` | `2.655 ms` | `0` |
| **`size` (`-Os --gc-sections`)** | `29.70 s`（首次 `-Os` 冷編 sysroot） | **`62,976 B`（-31.3%）** | `0.297 ms` | **`2.260 ms`（最快）** | `0` |

- **工程結論**：
  - 開啟安全 Zig 基礎庫快取後，單次 Windows x64 暖快取建置由原先 `~35 s` 降至 **`1.02 s`（提速 ~35×）**。
  - `-O3 -funroll-loops`（`speed`）對 computed-goto 解譯器反而輕微增加 I-cache 壓力；`-Os --gc-sections`（`size`）不只縮減 DLL 體積 **31.3%**，更因指令快取緊湊而在 Tier 2 Native VM 跑出全場最快速度。預設維持 `balanced`（建置最快且最穩），`size` 適合作為發佈縮體積選項。
- **Cache Invalidation 負例**：同一 `--native-cache-dir` 下切換 3 組 profile 與切換 `--native-seed`（`5001` vs `99999`）均產出完全相異的 DLL SHA-256，無任何舊產物重用。

---

## 3. 全套 53-Fixture 雙 JDK 差分矩陣與上下文隔離

使用同一凍結工具 `s5-20261127-v1/lira.jar` 驗證（註：獨立安全／效能／耦合腳本 S3／S4／S5／S5b 均顯式附加 `-Xverify:all`，全套 53-fixture 差分矩陣採預設 harness 參數執行）：

| 測試矩陣 | JDK 17 分母明細（總計 53） | Java 8 Replay 結果 | `check-native-loader-context.py` | 證據位置 |
| --- | --- | --- | --- | --- |
| 全 53 fixtures × `--native-mode direct-auto` | **37** `direct-native` match + **4** monitor `legacy-native` fallback match + **2** `expected-reject` + **10** vm-only `skip`（**0 失敗**） | `plain`：**52** match + **1** `oracle-mismatch`；`native`：**40** match + **2** `expected-reject` + **10** `not-selected` + **1** `oracle-mismatch`（`error-observation`，註 1） | **6 / 6 passed**（雙 JDK） | `.evidence/native-optimize/s5-20261127-v1/full53-direct*` |
| 全 53 fixtures × `--native-mode native-vm-auto` | **37** `native-vm` match + **4** monitor `legacy-native` fallback match + **2** `expected-reject` + **10** vm-only `skip`（**0 失敗**） | `plain`：**52** match + **1** `oracle-mismatch`；`native`：**40** match + **2** `expected-reject` + **10** `not-selected` + **1** `oracle-mismatch`（`error-observation`，註 1） | **6 / 6 passed**（雙 JDK） | `.evidence/native-optimize/s5-20261127-v1/full53-nvm*` |
| 單元與合約（`:verifyCompilerProfile` 等 + C 端） | 全綠（Java 單元／合約 + C 參考檢查） | — | — | Gradle / `.evidence/native-optimize/` |

> **註 1**：`error-observation` 在 Java 8 replay 標記 `plain oracle-mismatch`，係因 Java 8 與 JDK 17 的 **未混淆 `plain` 本身** 對連結例外訊息格式不同所致，非受保護後端語意誤差。`skip`（vm-only）與 `expected-reject`（能力邊界）依規範不計入成功轉換。

---

## 4. 正式 JMH 1.37 雙 JDK 7-Workload 5-Backend 配對基準

- 證據目錄：`.evidence/native-optimize/s5-20261127-v1/jmh-run/summary.json`（腳本 `scripts/run-s5-jmh-and-tenacity.py`）。
- 設定：JMH 1.37、`-bm avgt -tu ns -f 2 -wi 3 -w 500ms -i 4 -r 500ms -prof gc`、固定 `-Xms256m -Xmx256m -XX:+UseSerialGC`、Java 8 與 JDK 17 模式順序反轉。
- **前置 Oracle 驗證**：全部 5 種變體 × 2 JDK（10 組）在 `bench.Verify` 的 **7,168 個案例**全數輸出一致 SHA-256 `110f6ee277a3c6d76ff2a55c21cbc7afa65d8f930f5769d30af821f9d53ce14f`。

### 4.1 JDK 17 穩態平均耗時（`ns/op`）與堆配置量（`B/op`）

| 工作負載 | Plain | **Direct Native (Tier 1)** | **Native VM (Tier 2)** | Java VM (`arena`/`typed`) | Legacy Native |
| --- | ---: | ---: | ---: | ---: | ---: |
| `tiny` | `1.44` (0 B) | **`7.42`** (`5.2×`, 0 B) | `140.68` (0 B) | `145.49` (0 B) | `146.43` (0 B) |
| `loop` (64 iters) | `121.69` (0 B) | **`139.12`** (**`1.14×`**, 0 B) | **`2,069.15`** (**`17.0×`**, 0.02 B) | `8,023.78` (`65.9×`) | `5,125.65` (`42.1×`) |
| `invoke` (2 calls) | `1.33` (0 B) | `291.83` (0 B) | `379.24` (0 B) | **`65.37`** (0 B) | `378.89` (0 B) |
| `exceptions` (1/16 div0) | `1.28` (0 B) | `269.39` (53 B) | `338.96` (53 B) | **`42.68`** (0 B) | `316.46` (53 B) |
| `array` (64 elems) | `28.63` (0 B) | `3,479.64` (0.04 B) | `4,742.88` (0.05 B) | `4,131.30` (0.05 B) | `4,174.96` (0.05 B) |
| `authorization` (32 chars) | `31.03` (0 B) | `8,062.32` (0.09 B) | `9,440.83` (`9.4 μs`, 0.11 B) | **`3,142.84`** (0.04 B) | `9,098.43` (0.10 B) |
| `strings` (32 chars) | `28.04` (232 B) | `6,090.79` (776 B) | `6,928.63` (776 B) | **`3,606.54`** (280 B) | `6,154.07` (776 B) |

### 4.2 Java 8 穩態平均耗時（`ns/op`）

| 工作負載 | Plain | **Direct Native (Tier 1)** | **Native VM (Tier 2)** | Java VM (`arena`/`typed`) | Legacy Native |
| --- | ---: | ---: | ---: | ---: | ---: |
| `tiny` | `2.64` | **`8.50`** (`3.2×`) | `140.41` | `124.97` | `131.68` |
| `loop` (64 iters) | `120.51` | **`139.83`** (**`1.16×`**) | **`1,985.54`** (**`16.5×`**) | `8,006.73` (`66.4×`) | `5,003.89` (`41.5×`) |
| `invoke` (2 calls) | `2.40` | `359.38` | `477.10` | **`64.20`** | `468.00` |
| `exceptions` (1/16 div0) | `2.13` | `343.45` | `406.27` | **`40.82`** | `385.00` |
| `array` (64 elems) | `27.89` | `3,035.26` | `4,296.63` | `3,613.17` | `3,841.91` |
| `authorization` (32 chars) | `33.93` | `9,637.97` | `11,498.19` (`11.5 μs`) | **`2,744.20`** | `11,057.02` |
| `strings` (32 chars) | `29.10` | `27,536.27` | `28,714.20` | **`2,139.89`** | `27,963.59` |

### 4.3 由實測數據確立的三層分流選型指南

- **純計算／熱路徑敏感演算法（`tiny`/`loop`）→ Tier 1 Direct Native**：`loop` 僅 **`1.14×`（JDK 17）／`1.16×`（Java 8）Plain**，比 Legacy Native 快 **36×**、比 Java VM 快 **57×**，零堆配置，且具備反射式 PE＋間接 JNIEnv＋輕量 MBA 抗靜態還原。
- **極機密冷路徑（授權／金鑰拼裝／反破解決策）→ Tier 2 Native Register VM (`FNJV`)**：純計算迴圈 **`16.5×–17.0×` Plain**（穩進 20× 預算，比 Java VM 快 4×），授權類冷呼叫僅 **`9.4–11.5 μs`**（遠低於 `< 0.1 ms` 門檻），兼具客製 ISA、每建置置換、superinstructions、堆上零明文與靜默金鑰毒化。
- **高頻物件呼叫／Java 字串密集方法（`invoke`/`strings`/`exceptions`）→ Java VM（`arena` + `typed-auto` + 跨層能力信封）**：避開逐字元／逐元素 JNI 往返，並藉由跨層能力信封鎖死離線單層求解。若未來需進一步加速原生陣列／字串熱點，再按 P8 導入 `GetPrimitiveArrayCritical` 批次化。

---

## 5. Tenacity 真實產品整包只讀保護驗證（158 MB、23,000+ Classes）

證據目錄：`.evidence/native-optimize/s5-20261127-v1/tenacity-run-v2/summary.json`（完全只讀複製 `input.jar`，零寫入 Tenacity 倉庫；註：現有 `input.jar` 不含舊清單中的 `ProtectedLaunch#downloadDiscordImages`，其餘 11 個現存方法全數參與驗證）。

| 保護組態 | 轉換方法分佈 | 狀態與計數 | 核心 DLL 大小 | 總耗時 |
| --- | --- | --- | ---: | ---: |
| **單 DLL 混合 Tier 1 + Tier 2** | 5 個 20 Hz 戰鬥方法（Direct Native）＋ 6 個安全／金鑰方法（Native VM） | `validated-candidate`（`11/11` converted，`0` rejected，`0` legacy） | `170,496 B`（166.5 KB） | `40.04 s` |
| **跨層耦合 Java VM + Tier 2 Native VM** | 9 個 Java VM 方法（`arena`/`typed-auto`＋`crossLayerEnvelopeCoupled=true`）＋ 2 個金鑰方法（Native VM） | `validated-candidate`（`11/11` converted，`0` rejected） | — | `53.14 s` |

---

## 6. 三維資格判定、殘餘限制與 Promotion 決策

| 維度 | 狀態 | 說明 |
| --- | --- | --- |
| **Correctness（Windows x64，JDK 8 & 17）** | **Passed（Scoped）** | 全 53-fixture `direct-auto` 與 `native-vm-auto` 雙 JDK、JMH 7,168 案例 SHA-256、loader-context 6/6、單元＋C 端 66,624 項全過。 |
| **Performance（Windows x64，JDK 8 & 17）** | **Passed（Compute / Cold-Auth）** | Tier 1 `loop` `1.14×`、Tier 2 `loop` `16.5×–17.0×`、冷授權 `~10 μs`；高頻逐元素 JNI `array`/`strings` 仍受 JNI 邊界限制（見 §4.3）。 |
| **Protection（P7 自動化驗證）** | **Passed（Automated P7）** | 零明文業務／魔術字、最小匯出、跨 seed 多樣化、AEAD 1-bit 拒載、Windows Reflective PE、真實 `-javaagent` 動態靜默金鑰毒化與跨層耦合皆通過。 |
| **全域 Promotion / 預設值切換** | **Hold（維持 opt-in）** | **維持 `--native-mode legacy` 為預設值**，原因如下（誠實揭露缺口）：① 尚未於 Linux／macOS 實體機執行原生庫；② 尚未於第二台目標機器及第二獨立 session 重現 JMH；③ 尚未在 Tenacity 實機遊戲場景量測完整幀時間與長時 GC；④ 本機工作樹尚含先前未提交之 `.gitignore` 與三份 `P3-*.md` 草案（`dirtyStatus` 非空）。 |

---

## 7. `last-release-good` 與回滾步驟

- **既有穩定預設基線（`last-release-good`）**：`main` 分支（`c13f42d`）及不帶 `--native-mode`／`--native-vm-select` 之預設 `legacy` 管線。
- **零破壞切回／回滾步驟**：
  1. **執行期／建置期即時切回**：於 CLI 移除 `--native-mode`、`--native-vm-select`、`--native-opt-profile`（或顯式指定 `--native-mode legacy --native-opt-profile balanced`），即可 100% 回到 legacy 行為；Windows 若遇環境不相容反射式載入，附加 `-Dlira.native.noReflect=true` 即可透明退回隔離暫存檔載入。
  2. **程式碼層獨立回滾**：S1～S5 均位於獨立分支且每個能力以獨立 commit 分組（S5 編譯器 profile／快取／混合選取可獨立 `git revert` 而不影響 S3/S4）。
