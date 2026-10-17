# ADR-001：基線、代理產品清單與效能／防護預算

> 本 ADR 保留決策與當時驗證依據；目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準，不將歷史狀態作現行待辦。

日期／phase／status：2026-10-14／P0／accepted。產品端欄位與原生靜態分析工具欄位為 blocked，見〈尚未取得而必須記錄的缺口〉。

後續輸入（2026-10-14）：使用者已提供 `C:/Users/USER/IdeaProjects/Tenacity`，位置與現有選取／artifact hash 已記於 [inventory](../TENACITY-INVENTORY-2026-10-14.json)，產品定位的 blocked 已解除。本文原始決策與代理預算保留；正式產品政策、匹配 build provenance及新基線由 [產品／基線交付摘要](../P0-P1-REVIEW-ARCHIVE.md) 以 superseding ADR 完成，不能把資料清點當成產品驗收。

本輪後續決策已交付於 [ADR-012](ADR-012-product-and-corrected-baseline.md)：正式 Tenacity inputs／敏感候選政策與新 66 點 baseline 已補齊。本文仍保留舊代理、舊數字及當時 deferred 紀錄，不回寫成當時已完成。

## 來源 commit 與現況證據

| 項目 | 值 |
| --- | --- |
| baseline commit | `712fc5a8ff3ac9bec38fe6e23dad65cda07b9404` |
| baseline tag | `native-opt/baseline-2026-10-14` |
| 實作分支 | `codex/native-optimize-project` |
| 分支點 | `d0667cd9c80cb8c3dd6a092f1f04e44d94937b8f`（`main`） |
| 既有效能證據 | [benchmark/results/2026-10-13](../../../benchmark/results/2026-10-13/report.md)，88 組比較、264 個 fork、1,320 輪 |
| 前置狀態 snapshot | `.evidence/native-optimize/20261014-001847-d0667cd9/`（git-ignored） |
| 建置 JDK | Temurin 17.0.20.1，`C:\Users\USER\.jdks\temurin-17.0.20.1` |
| 注入 runtime | Java 8u504，harness 與 payload 以 `--release 8` 編譯 |
| 建置工具 | Gradle 8.14.5、Python 3.14.7、JMH 1.37 |
| C 編譯器 | Zig 0.15.2，`FACET_CC`，archive SHA-256 `3a0ed1e8799a2f8ce2a6e6290a9ff22e6906f8227865911fb7ddedc3cc14cb0c`，`-O1` |
| 參考機器 | Windows 11、AMD Ryzen 7 7735HS（8 核心／16 執行緒）、電源計劃 Silent（GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3`） |

snapshot 內含 523 個 frozen 檔與 378 個 untracked 複製，SHA-256 全部核對通過，並保存 `git/tracked.diff` 與工具鏈身份。

## 要解決的問題

[00-Baseline-and-Goals](../00-Baseline-and-Goals.md) 第 3 節要求 P0 把具體產品方法清單與預算寫入版本化設定，並規定門檻若要調整，必須在測量前留下 ADR，不能看到結果後修改標準。目前有三項阻礙。

第一，沒有產品資料。本輪未取得 Tenacity 或任何產品的原始碼、目標 jar 與方法清單，無法列出真實敏感方法與區域。

第二，基線測量有環境斷層。使用者已決定本輪不重測，而 2026-10-13 的一般矩陣完成於使用者通知 Kaspersky 排除之前，Native VM 子集完成於之後，該報告明令不得跨這兩個時段推算純演算法改善率。

第三，本機沒有任何原生靜態分析工具。[07-Verification-and-Benchmarks](../07-Verification-and-Benchmarks.md) 第 7 節的靜態產物、final DLL 檢查與通用解碼工具三項都要求解包並檢視二進位，這在本機無法執行。

本 ADR 固定現在能固定的部分，為無法取得的部分指定代理並明確標記，其餘記為 blocked。目的是讓 P1 之後的階段有可判定的分母與門檻，而不是留著未綁定的倍率繼續開發。

## 候選方案及實測／限制

### 方法清單的來源

| 方案 | 可執行性 | 限制 | 判定 |
| --- | --- | --- | --- |
| 採用 00 的倍率門檻，不綁定方法 | 立即可用 | 無法逐方法驗收；00 第 3 節明令不得用分母效應隱藏退步，07 第 5 節禁止用未加權平均倍率宣稱加速 | 拒絕 |
| 以 8 個 benchmark 方法作代理清單，用實測 plain ns/op 作分母 | 立即可用，分母具 99.9% 信賴區間 | 合成 kernel，不代表產品方法與輸入分布；00 第 3 節警告不得只對合成算術最佳化 | 採用，並全程標示為代理 |
| 等待 Tenacity 清單 | 不可執行 | 無工程理由地停擺 P1～P9；[09-Handoff](../09-Handoff.md) 第 3 節規定不以「待決」作永久停工理由 | 拒絕 |
| 只固定倍率，不固定絕對 ns | 立即可用 | 三個微方法的 plain 為 1.13～1.37 ns，倍率預算失去意義；00 第 3 節要求另設絕對 ns 預算與產品總成本 | 拒絕 |

### 預算分母

| 方案 | 限制 | 判定 |
| --- | --- | --- |
| 本輪重新測量後再固定預算 | 使用者已裁定本輪不重測 | 記為 P0 未完成缺口 |
| 以 2026-10-13 的 Java 17 plain ns/op 作分母 | plain 不載入 DLL，受防毒排除變更的影響小於 native 與 vm-native 模式，但影響不是零；重新測量前不得當成跨時段可比 | 採用 |
| 以同一份證據的 native／vm 數字作分母 | 這些模式載入 DLL，正好橫跨防毒設定變更 | 拒絕 |

## 選擇與理由

代理產品清單採用 [benchmark/methods.txt](../../../benchmark/methods.txt) 的 7 個 `Kernel` 身份與 [benchmark/immediate-methods.txt](../../../benchmark/immediate-methods.txt) 的 1 個 `ImmediateKernel` 身份，合共 8 項。選擇它們的理由是這 8 項有完整的語意校驗（一般矩陣每變體 7,168 組、融合專項 1,024 組）、有 Java 8 與 17 兩個 JDK 的成對測量，且 plain 分母帶信賴區間。

這份清單只供工具開發與門檻判定，不是產品保護政策。P10 之前必須以真實產品清單取代，取代時本 ADR 的代理層級作廢，不沿用到產品 artifact。

`712fc5a` 是回滾基線，不是測量基線，也不是 promotion 候選。目前沒有 `last-release-good` artifact。

## Java 語意影響

本 ADR 不含產品程式碼變更，不改變任何 Java 語意。

它也不授權把既有後端當成語意 oracle。[00-Baseline-and-Goals](../00-Baseline-and-Goals.md) 第 1 節指出 `VM` 的 `WeakHashMap<Object, ReentrantLock>` monitor、Unsafe allocation、class 名稱 cache、JNI pending exceptions 與 `jnic_interp.c` 的固定大小工作陣列都尚未通過完整驗收；P1-T1 仍須逐項稽核並產出可重現測試。代理清單通過語意校驗只表示這 8 個 kernel 的輸出在測試輸入下與 plain 一致。

## 效能目標與預算

### 分母

下表為 2026-10-13 的 Java 17 第一輪結果，單位 ns／operation，取自 [summary.csv](../../../benchmark/results/2026-10-13/summary.csv) 的 general 與 immediates suite。誤差為 JMH 99.9% 信賴區間。

| 代理方法 | 身份 | plain ns/op | ± |
| --- | --- | --- | --- |
| tiny | `benchpayload/Kernel#tiny#(JI)J` | 1.372 | 0.013 |
| loop | `benchpayload/Kernel#loop#(JI)J` | 113.542 | 1.602 |
| invoke | `benchpayload/Kernel#invoke#(JJ)J` | 1.269 | 0.005 |
| array | `benchpayload/Kernel#array#([II)J` | 24.129 | 0.210 |
| strings | `benchpayload/Kernel#strings#(Ljava/lang/String;I)Ljava/lang/String;` | 27.641 | 1.350 |
| authorization | `benchpayload/Kernel#authorization#(Ljava/lang/String;JI)Z` | 38.409 | 0.228 |
| exceptions | `benchpayload/Kernel#exceptions#(II)I` | 1.128 | 0.013 |
| immediates | `benchpayload/ImmediateKernel#immediates#(II)I` | 194.456 | 3.421 |

### 耗時預算

倍率門檻沿用 00 第 3 節，未放寬：主要計算熱點的直接 Native 以 plain 的 2～5 倍作初始預算，原生 VM 以 20 倍作初始上限，逐方法驗收。微方法另設絕對 ns 預算。

| 代理方法 | 分類 | 直接 Native 預算 | 原生 VM 預算 | 目前最佳實測 |
| --- | --- | --- | --- | --- |
| loop | 熱點 | ≤567.7 ns（目標 ≤227.1） | ≤2,270.8 ns | native 3,886.5 |
| immediates | 熱點 | ≤972.3 ns（目標 ≤388.9） | ≤3,889.1 ns | vm 3,824.6 |
| authorization | 熱點 | ≤192.0 ns（目標 ≤76.8） | ≤768.2 ns | vm-nofold 2,330.9 |
| strings | 熱點 | ≤138.2 ns（目標 ≤55.3） | ≤552.8 ns | vm 1,300.5 |
| array | 熱點 | ≤120.6 ns（目標 ≤48.3） | ≤482.6 ns | vm-nofold 2,499.7 |
| tiny | 微方法 | ≤15 ns（絕對） | ≤25 ns（絕對） | vm 83.9 |
| invoke | 微方法 | ≤15 ns（絕對） | ≤25 ns（絕對） | vm-nofold 72.3 |
| exceptions | 微方法 | ≤15 ns（絕對） | ≤25 ns（絕對） | vm-nofold 22.9 |

微方法判定依據是 plain 可被 JIT 內聯至約 1～2 ns，tiny、invoke、exceptions 三項皆落入此範圍。對這三項，20 倍換算為 22.6～27.4 ns，25 ns 絕對上限落在該區間內，與倍率上限不衝突，並以絕對值作為具約束力的門檻；2～5 倍換算為 2.3～6.9 ns，低於任何 Java 與原生之間的轉換成本，因此不適用於微方法。

25 ns 的依據是目前實測最便宜的 VM 呼叫，exceptions 的 24.292 ± 1.859 ns。P2 的 FrameArena 與 typed bridge 至少要把每個微方法降到這個水準，因為現有 VM 已經在最便宜的案例做到。15 ns 是設計目標，前提是移除解碼與分派但保留轉換邊界；目前沒有任何直接 Native 微方法的實測值，現有 native 模式落在 85.9～251.0 ns，這個數字沒有實測基礎，P5 或 P8 取得第一個實測值後必須以新 ADR 重新推導。

exceptions 的 24.292 ns 與 tiny 的 83.860 ns 之間有 3.5 倍差距，兩者都是小型方法，差距目前沒有解釋。P1-T2 的差異 corpus 與 P2 的 arena 消融必須先解釋這個差距，才能把 25 ns 視為定案。若解釋後顯示 24.292 ns 不是可達的微方法成本，以新 ADR 修訂，不得直接放寬。

所有情況都同時報告絕對 ns/op、對 plain 的倍率與單次 operation 的實際內容，不以其中一項取代另一項。

### 配置預算

以 plain 的實測配置劃分目標。獨立執行緒測量的底噪為 0.00096 B/op，所以「0 B/op」一律判定為「與 plain 底噪不可區分」，門檻為額外配置 ≤1 B/op。

| 代理方法 | plain B/op | 目前 vm B/op | 額外 | 目標 |
| --- | --- | --- | --- | --- |
| tiny | 0.00096 | 224.002 | 224.001 | ≤1 B/op，未達 |
| loop | 0.00096 | 176.002 | 176.001 | ≤1 B/op，未達 |
| invoke | 0.00096 | 376.002 | 376.001 | ≤1 B/op，未達 |
| array | 0.00096 | 240.002 | 240.001 | ≤1 B/op，未達 |
| authorization | 0.00096 | 1,760.002 | 1,760.001 | ≤1 B/op，未達 |
| exceptions | 0.00096 | 203.000 | 202.999 | ≤1 B/op，未達 |
| immediates | 0.00096 | 208.002 | 208.001 | ≤1 B/op，未達 |
| strings | 232.001 | 528.002 | 296.001 | 不超過 plain 的必要配置，未達 |

配置欄取 `independent_allocation_bytes_per_op`。JMH GC profiler 在 Java 17 大致與獨立測量一致，exceptions 與 strings 兩項不一致（GC profiler 分別為 168.00 與 552.01）。門檻判定一律採用兩者中較大者，兩個數字都必須保存。Java 8 的 GC profiler 配置量與 GC 次數及同執行緒 MXBean 讀值矛盾，原報告已標為不採用，本 ADR 不以其作門檻依據。

原生配置另記 malloc／free 次數、allocated、retained 與 peak bytes，自 P5 起隨原生 ISA 一併量測。診斷 counter 的成本與正式 throughput 組態分開保存。

### 改善與退步判定

沿用 07 第 5 節，未放寬。階段目標工作負載的耗時減少至少 20%，以 fork 為獨立單位的 95% 信賴區間支持改善方向，並在第二次獨立 session 重現。其他重要工作負載退步超過 5% 需查出原因、政策收益與產品影響；要接受退步以新 ADR 記錄。樣本不足或區間跨 1 時，結論是尚未確立。

## 保護政策／殘餘可見形式

### 代理保護層級

層級名稱沿用 [06-Protection-and-Packing](../06-Protection-and-Packing.md) 第 2 節的 `performance`／`protected`／`critical`。以下指派是工具開發輸入，讓 P1-T3 的 policy parser、P1-T4 的 capability report 與 P1-T5 的 profile 契約有具體輸入可測，不是產品政策。

| 代理方法 | 代理層級 | 指派依據 |
| --- | --- | --- |
| authorization | critical | 授權風格判定，對應產品的敏感控制流 |
| strings | protected | 字串轉換，含 reference 與必要配置 |
| immediates | protected | 立即值密集，融合與多樣化的主要觀察對象 |
| loop | performance | 純計算熱點，預算判定用 |
| array | performance | 陣列存取與 JNI 邊界成本判定用 |
| tiny | performance | 微方法分派成本判定用 |
| invoke | performance | 呼叫邊界成本判定用 |
| exceptions | performance | 例外路徑與 pending exception 判定用 |

三個層級都要出現在代理清單中，否則 P1-T3 的重疊規則、允許後端交集與空集合拒絕無法用真實輸入測試。critical 只指派一項，符合 06 第 2 節的預設，即 critical 只允許已完成 P7 的 native-vm。

### 防護測試預算

| 項目 | 固定值 |
| --- | --- |
| 每個宣告後端的 diversification seed 數 | ≥10，跨 build 取樣 |
| 其中 holdout seed 數 | 3，在相關工具開發前封存，SHA-256 記於 profile |
| 通用 decoder 的 wall-time 預算 | 每產物 30 分鐘單執行緒 CPU |
| 通用 decoder 的 CPU 預算 | 單執行緒，不得平行化後宣稱符合 wall-time |
| holdout-specific 人工語意分析預算 | 0 小時 |
| 參考機器 | Ryzen 7 7735HS、Windows 11、電源計劃 Silent（GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3`） |
| 工具能力契約 | blocked，見下節 |

wall-time 預算必須與機器規格一同記錄，換機器即失效。人工分析預算為 0 小時不是估計值，而是 07 第 7.1 節第三行門檻的定義本身，即固定 decoder 或重建流程在預算內、無須 holdout-specific 人工語意分析就完成任一指定 holdout critical 流程的還原時，該 profile 必須標為 failed。

### 成功 oracle

「完整 critical 流程還原」指可獨立執行或可檢查的重建表示，包含指定的敏感控制流與資料流，並通過預先固定的 holdout correctness corpus。以下兩者都不算完成：再次呼叫原產物的 critical body；只重播有限的 I/O 記錄。判定範圍與 corpus 在測試前固定，不能在看到成果後重定義。

### 硬性失敗條件

沿用 07 第 7.1 節的四行契約，未放寬。

| 門檻 | 必須標為 failed 的情況 |
| --- | --- |
| 所有 strict profile | requested 或 critical 覆蓋缺漏、衍生政策降級、未驗證資料執行、錯 ABI／schema／context 未拒絕 |
| protected 與 critical 的格式要求 | 固定竄改集合中任何應拒絕案例被接受；不得用成功案例比例掩蓋單一漏檢 |
| critical 通用工具抵抗 | 固定 decoder 或重建流程在預算內、無 holdout-specific 人工語意分析即完成任一指定 holdout critical 流程的還原 |
| 宣告的 runtime integrity | 預定需偵測的 memory patch 超過 profile 既定時間窗仍未偵測；未宣告支援的 patch 不可算成通過證據 |

結果只能標為 passed、failed 或 not-evaluated／inconclusive。工具 crash、未跑完、holdout 不合法或關鍵項缺失不能當 passed。opcode 或 DLL hash 不同、handler 多樣化、如實揭露限制都不能覆蓋 critical 的通用工具抵抗失敗。

### 殘餘可見形式

本機程式的金鑰、解密後資料與機器碼可被具備本機控制權的人觀察。防護目標是提高還原、修改與跨版本工具重用的成本，不承諾不可破解。機器碼可見不自動算安全，靜態產物檢查必須記錄可見形式與可直接還原的內容。

## ABI／相容性／依賴

本 ADR 不引入 ABI 變更。它固定的分母與預算綁定下列條件，任一條件改變即需重新測量並修訂本 ADR。

| 依賴 | 綁定值 |
| --- | --- |
| 平台 | Windows x64 |
| JDK | 建置 Temurin 17.0.20.1，注入 runtime Java 8u504，跨 JDK 絕對數值分開分析 |
| benchmark 規格 | 3 forks、5 輪 1 s warmup、5 輪 1 s measurement、256 MiB heap、Serial GC、單執行緒、AverageTime |
| C 編譯 | Zig 0.15.2，`-O1` |
| VM 布局 seed | `--vm-seed 20261012` |
| 防毒 | Kaspersky 專案排除生效中，一般矩陣完成於通知前，runtime 子集完成於通知後 |
| 電源 | Silent，GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3` |

p95 與 p99 不在本預算範圍內。AverageTime 不產生單次呼叫分位數，summary.csv 的該兩欄為空；尾延遲另跑 SampleTime 或產品延遲儀表。

## 尚未取得而必須記錄的缺口

| 缺口 | 狀態 | 解鎖條件 |
| --- | --- | --- |
| 真實產品方法與敏感區域清單 | blocked | 取得 Tenacity 原始碼或目標 jar；P10 在此之前保持未完成 |
| 產品效能預算（啟動、幀時間、CPU、授權流程） | blocked | 同上，需產品端基線測量 |
| 原生靜態分析工具 | blocked | 見下 |
| 基線重新測量 | deferred，P0 未完成缺口 | 使用者已裁定本輪不重測；重測須在同一防毒與電源條件下成對執行 |

### 原生靜態分析工具

2026-10-14 在本機逐項檢查，下列工具全部不存在。

PATH 中沒有 `ghidra`、`ghidraRun`、`ida`、`ida64`、`radare2`、`r2`、`rizin`、`objdump`、`nm`、`readelf`、`strings`、`dumpbin`、`llvm-objdump`、`otool`、`binwalk`。Python 3.14.7 沒有 `capstone`、`lief`、`pefile`、`elftools`、`angr`、`unicorn`、`frida`、`keystone`。Zig 0.15.2 提供 `ar`、`cc`、`c++`、`dlltool`、`lib`、`ranlib`、`objcopy`、`rc`，不提供 `objdump`。

可用的只有 JDK 17.0.20.1 的 `javap`、Python 3.14.7 標準程式庫，以及 `zig ar` 與 `zig objcopy`。這些足以檢查 jar 內的 class 與資源，不足以反組譯或反編譯 DLL。

因此 07 第 7 節的靜態產物、final DLL 檢查與通用解碼工具三項，以及 7.1 節的 critical 通用工具抵抗門檻，在本機全部只能標為 not-evaluated。P1-T5 的 profile 契約可以寫出工具能力欄位，但不能宣稱已評估。

安裝任何工具都需使用者明確授權，並以固定版本與 SHA-256 記錄，比照 [scripts/setup-env.ps1](../../../scripts/setup-env.ps1) 對 Zig 的做法。不得靜默安裝系統依賴。候選為附 SHA-256 的 Ghidra 發行版，或固定版本的 Python `capstone` 與 `pefile`；兩者都需在 P7 之前到位。

## 必要驗證及其原始資料

本 ADR 未執行新的 benchmark。下列是撰寫時實際執行的檢查。

| 檢查 | 命令與結果 |
| --- | --- |
| CSV 分母與配置數字 | `python` 讀取 [summary.csv](../../../benchmark/results/2026-10-13/summary.csv)，篩選 `runtime == "17"`，exit 0；檔案含 UTF-8 BOM，需以 `utf-8-sig` 開啟 |
| 倍率預算換算 | `python` 計算 plain 的 2×、5×、20×，exit 0 |
| 靜態分析工具清單 | PATH 逐項 `command -v`、Python `importlib` 逐項匯入、`zig --help` 搜尋 objdump／disas／readelf／nm／strings，exit 0，全部不存在 |
| 工具鏈版本 | `javap -version` 回 17.0.20.1，`zig version` 回 0.15.2，`python --version` 回 3.14.7 |
| baseline 建置 | P0-T4 以 `--no-daemon --rerun-tasks` 完整重建，13 個 task 全數執行，BUILD SUCCESSFUL，exit 0；`:facet-native:verifyRuntimeSelection` 通過 |
| snapshot 完整性 | 523 個 frozen 與 378 個 untracked 複製以 `sha256sum -c` 核對，0 個不符 |

原始資料位置為 `.evidence/native-optimize/20261014-001847-d0667cd9/` 與 [benchmark/results/2026-10-13](../../../benchmark/results/2026-10-13/)。`verifyRuntimeSelection` 是選取與 seed 可重現性的回歸檢查，不是 JVM 語意測試，不得當成語意等價證據。

## 回滾點與方式

回滾點為 tag `native-opt/baseline-2026-10-14`，指向 `712fc5a8ff3ac9bec38fe6e23dad65cda07b9404`。

本 ADR 只新增文件，回滾方式是把新增與修訂的文件各自 revert，不影響產品程式碼。`.evidence/` 的 snapshot 已加入 `.gitignore`，不在任何 `build/` 目錄下，`gradle clean` 不會移除它；它是前置狀態的唯一副本，任何回滾都不得為了騰出空間而刪除。

[01-Git-and-Delivery](../01-Git-and-Delivery.md) 禁止把 `git reset --hard`、`git clean -fd`／`-fdx`、刪分支、強制推送與覆寫標籤當成本計劃的一般回滾方法。需要這類動作時另取得明確授權，並先保存可恢復副本。

## 取代／被取代的 ADR

尚未取代任何 ADR，也尚未被取代。

後續 ADR 必須回頭修訂本文件的指定欄位，不得另立一套並存的預算。

| ADR | 時點 | 需修訂本 ADR 的部分 |
| --- | --- | --- |
| ADR-002 policy schema | P1 | 代理層級指派改為 schema v1 的實際欄位值與 precedence 規則 |
| ADR-003 呼叫／monitor／constructor | P1 | invoke 與 exceptions 的預算需依實際支援狀態重新判定 |
| ADR-005 arena 預算 | P2／P5 | 配置預算的原生側欄位 |
| ADR-008 integrity／cache | P7 | runtime integrity 的時間窗與 plaintext budget |
| ADR-009 region／intrinsic | P8 | 直接 Native 的 15 ns 微方法設計目標，以第一個實測值重新推導 |
| ADR-011 promotion | P10 | 代理清單整體作廢，改用真實產品方法與產品效能預算 |
