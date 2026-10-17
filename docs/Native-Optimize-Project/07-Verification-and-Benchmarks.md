# 正確性、效能與防護驗收

## 1. 三組門檻

每個後端的結果分別標示 correctness、performance、protection。三者都滿足該方法／區域的要求才合格。功能未支援、結果不一致、missing artifact、未實際執行平台或未完成防護測試，都標示缺口；不能填零耗時或填通過。

開發進度另外記錄 `implementationStatus`、`functionVerification` 與 `promotionStatus`。`function-verified` 表示指定能力的語意、ABI／格式安全與政策傳遞檢查通過，可以供相依階段實驗；不表示效能或逆向抵抗力通過。`promotion-ready` 必須對明確的 backend／policy／平台組態同時通過 correctness、performance、protection 及必要產品門檻。任何「verified」標籤都須註明是哪個維度。

未取得效能收益的安全 pass 保持關閉或 explicit opt-in，後端可使用未最佳化／已驗證的 IR 繼續開發。20% 改善門檻用於效能啟用／promotion，不用來阻止所有相依階段；語意不等價、ABI 不安全或政策傳遞錯誤則必須阻止相依路徑。

目前 `:facet-native:check` 包含 `verifyRuntimeSelection`、`verifyContracts`、`verifyHarness`、`verifyDifferential` 與 `verifyOutputTransaction`，核心 corpus／refusals／profile／舊 output 快速矩陣必跑。里程碑另跑完整多 JDK／seed／Native／產品矩陣；核心通過不代表完整 JVM 語意或 release 驗收。任一工具／compiler 缺失須失敗，不以 skip 當完整通過。

## 2. plain JVM 差異測試

plain payload 是主要 oracle。每個變體在獨立 JVM／classloader 執行相同輸入，比較 typed 結果、例外種類、必要訊息、UTF-16 code units、side-effect trace 與初始化順序。原版與受保護版都使用相同的合理 JIT 最佳化，不為了美化 Native 倍率強行停用 plain 的內聯。

測試 corpus 含固定邊界值與 deterministic fuzz，保存 seed 及最小失敗案例。第一輪每個宣告支援 backend 至少測十個 diversification seed；例行快速測試使用較小固定集合，里程碑再執行完整集合。seed 測試不是密碼強度證明。

| 功能 | 必測案例 |
| --- | --- |
| primitive | 0、±1、MIN/MAX、overflow、所有 shift 邊界、MIN/-1、除零、narrowing |
| 浮點 | NaN、±0、±∞、subnormal、轉型上下界、cmp/remainder、raw bits；不對規範未保證的 NaN payload 作錯誤假設 |
| CFG／SSA | diamond、loop、irreducible CFG、switch 空洞、phi cycle、wide locals、category-2 dup |
| 政策傳遞 | critical folding 成常數／立即值、跨 domain CSE／copy 拒絕、phi／控制依賴、pool 去重／rematerialization；衍生值與敏感來源不降級 |
| 例外 | nested try、finally、catch order、handler local state、部分副作用後 throw、跨 VM/internal call unwind |
| 呼叫／field | virtual override、interface、super、private、static、volatile、boolean/char 引數、回傳 cast、目標例外 |
| caller-sensitive | 不同 loader 的同名 Class.forName 目標、Lookup.lookupClass／private access、共用 helper 的錯誤身份負例；Java VM／Native VM／AOT 分別驗證 |
| 陣列 | 各 primitive/object 型別、null、bounds、ArrayStoreException、alias、部分寫入、大小梯度 |
| 字串 | NUL、unpaired surrogate、成對 surrogate、UTF-16 長度、空字串與不可替換的錯誤順序 |
| 初始化 | static first-use、失敗 clinit、後續使用、lazy resolution、不同執行緒同時初始化 |
| 同步 | static／instance／final／private synchronized、monitor、wait/notify、重入、Java/VM 混合鎖及例外釋放；internal／AOT call 必經同步入口，unsupported 則驗證拒絕 |
| 生命週期 | recursion、Java callback 重入、執行緒池、context close、GC 壓力、local refs 長迴圈、classloader 卸載 |
| 安全拒絕 | unsupported opcode／ABI、損壞 program、容量溢位、錯 loader／target／context、strict 覆蓋缺漏 |

Java memory model 的併發測試不能靠一次隨機測試宣稱等價；加入受控 barrier、happens-before 驗證及必要的壓力／litmus 測試。JNI／原生診斷另驗證無越界、use-after-free、pending exception 誤用及 UB。[執行緒與鎖規範](https://docs.oracle.com/javase/specs/jls/se17/html/jls-17.html)

object cache 額外驗證相同輸入換 seed、相同 seed 換生成器、換 schema mapping、header／template、flags／PGO profile 的 cold/warm cache 行為。核對實際 object／generated code 與 program schema，不能只看 cache log；seed-independent runtime 共用需與 method-specific object 分開判定。

## 3. 現有 benchmark 的使用

現有工具與操作說明見 [benchmark README](../../benchmark/README.md)。以下命令在專案根目錄執行，逐條檢查 exit code。

```powershell
. ./scripts/environment.ps1
Invoke-FacetGradle :jar :facet-native:check :benchmark:jar :benchmark:payloadJar
./scripts/run-benchmarks.ps1 -Profile Smoke
./scripts/run-benchmarks.ps1 -Profile Full -Modes plain,native,vm,vm-nofold -WarmupIterations 5 -IterationTime 1s -AntivirusContext '記錄本次實際設定'
./scripts/run-allocation-probes.ps1 -ResultDirectory <同一-result-directory>
python ./scripts/summarize-benchmarks.py <新的-result-directory>
```

`<...>` 是須替換的實際路徑。Smoke 只作功能／工具檢查，不作正式效能結論。舊全 runtime Native 化的失敗仍保留。2026-10-14 的 partial vm-native 在 general 7,168 cases 已通過，但以少轉換 caller-sensitive／signature-polymorphic runtime methods 達成，不能稱完整 Native VM。歷史交付範圍見 [歸檔摘要](P0-P1-REVIEW-ARCHIVE.md)，目前資格以 PROGRESS 為準。

新 backend 尚未加入現有 build/run scripts。P2 起加入新 mode、精確 selection、artifact identity、預期正確性案例數與 startup main；不能只在 CLI 加旗標卻沿用錯誤 verifier。每組 unsupported／失敗列入 report，不把模式從圖表無聲消失。

`export-benchmark-evidence.py` 是既有 2026-10-13 的匯出工具，含固定 88 組的本次集合限制。新矩陣需另做一般化 schema／exporter，或明確版本化新計劃；不能為了通過舊工具把新結果湊成 88 組。檢查每個 helper 的假設，不直接複用本次專用腳本。

## 4. 新效能矩陣

正式比較至少包括 plain、legacy Native、legacy Java VM、新 Java VM、新原生 VM、政策允許的直接 Native／混合方法。保留 fusion-off、arena-off、typed-bridge-off、compiler profile 等消融，但一次只改一項。

工作負載保留既有七項與 immediate 專項，再增加：VM-to-VM internal call chain、typed field、深度／callback、批次 array/string、monitor／volatile 的支援路徑、多 context／classloader、cold program cache。加入實際產品方法與輸入分布，避免只對合成算術最佳化。

初始正式規格為每 variant/JDK 至少 3 forks、5 輪 1 s warmup、5 輪 1 s measurement、固定 heap／GC／執行緒。有不穩定或明顯 JIT 編譯活動時延長或增加 forks，保留原結果，不以新輪取代不利結果。

按隨機化、平衡順序排 A/B，保存 schedule；在同機、同電源／溫度條件及同防毒設定下比較。跨 JDK 的絕對數值分開分析，跨 seed 至少測五個相同語意但不同布局的產物。正式 promotion 前，在兩次獨立 session 重現，並至少加入第二台目標機器；缺少時降低證據範圍，P10 不能宣稱跨機穩定。

## 5. 統計與「明顯改善」

JMH 保留平均值、原始 fork／iteration、其原生信賴區間。另以 fork 為獨立單位估計 A/B 耗時比例的不確定性；不同 iteration 不能假裝成獨立 JVM 樣本。成對安排的 session／seed 在分析中保持配對結構。

最佳化啟用／promotion 的初始效能門檻為目標 workload 點估計耗時減少至少 20%，ratio 的 95% 信賴區間支持改善方向，並在第二次 session 重現；這不構成 P5 開發前必須由 P4 在 legacy Java 後端達標的條件。樣本不足或區間跨 1 時，結論是尚未確立，增加測量或保留為實驗。5% regression alert 不是直接自動 revert，需查出原因、政策收益與產品影響；要接受退步以 ADR 記錄。

每個 workload 都報告絕對 ns/op、倍率與單次工作的實際內容。多 workload 不用未加權平均倍率宣稱產品加速；先報逐項，再依事先固定的實際使用權重彙總。各階段速度提升不能簡單相乘。

## 6. 配置、尾延遲與冷啟動

JMH GC profiler 與同執行緒 ThreadMXBean 交叉確認，記錄 profiler／計數器是否啟用及其可信度。與 GC 次數／live heap 矛盾時保留 raw data 並標示不採用，不能挑近零的數字當零配置證明。

native arena 另記 malloc/free count、allocated／retained／peak bytes；偵測穩態配置與 context／thread 釋放。測量診斷 counter 可能增加成本，正式 throughput 與診斷組態分開，保存 flags。

AverageTime 只報平均耗時及不確定性。p95/p99 另跑 SampleTime／產品延遲儀表，報告樣本與量測 overhead，不從 fork 平均值生成單次呼叫分位數。

冷啟動至少十個 fresh JVM，拆分驗證／解密／解壓／檔案／load／註冊／首次解析與總 wall time。說明 OS cache、DLL cache／防毒設定，fresh JVM 不等於冷 OS。冷／暖 program cache 分開保存。

## 7. 防護驗收矩陣

| 測試 | 做法 | 必須記錄的結果 |
| --- | --- | --- |
| 政策覆蓋 | requested identities／region 與實際 backend 對照 | strict 缺漏 0、rejection 原因、沒有靜默 fallback |
| 靜態產物 | 解包 jar／DLL，檢查 original Code、canonical program、IR／mapping／key log | 可見形式與可直接還原內容；機器碼可見不自動算安全 |
| 格式竄改 | bit flip、截斷、換 block／method、錯版本／policy／target | 執行前拒絕、無未驗證明文使用、無 crash／越界 |
| runtime patch | 在自有測試程序修改解密後 program／metadata／critical decision | 是否／何時被偵測、漏檢及可繞過路徑 |
| 通用解碼工具 | 固定一個 build 的 decoder／handler knowledge，對其他 seed 重用 | 哪些可自動還原、失敗原因與所需新人工工作 |
| 動態擷取 | 擷取執行後 blocks、register、bridge targets、AOT code | 是否可組回完整敏感流程、仍暴露的區域 |
| final DLL 檢查 | 檢查 compiler 有無合併／移除多樣化與驗證 | 以最終二進位證據確認，不只看 generated C |

至少十個 seed 作跨 build 防護樣本，其中一部分保留為未參與工具開發的 holdout。每次調整融合、多樣化、LTO／PGO 都重跑相關項目。防護測試的時間預算在 P0／P7 前固定；工具一次失敗不能證明不可破解。

### 7.1 profile 的通過／不通過契約

P1 固定 policy 的防護要求，P7 開始評估前將每個 profile 寫成版本化契約。至少包含工具／版本／hash、允許的靜態及動態能力、training knowledge、holdout 選取與封存方法、每產物 wall-time／CPU／人工分析預算、輸入覆蓋、關鍵流程清單、成功 oracle、必測 failure criteria 與測試基礎設施失敗的處理。seed 清單封存但不要求對本機分析者永久保密。

「完整 critical 流程還原」指可獨立執行或可檢查的重建表示，包含指定敏感控制／資料流程，通過預先固定的 holdout correctness corpus；不得把再次呼叫原產物的 critical body 當成已重建。只重播有限 I/O 記錄也不算完成。判定範圍與 corpus 在測試前固定，不能在看到成果後重定義「完整」。

| 門檻 | 必須標為 failed 的情況 |
| --- | --- |
| 所有 strict profile | requested／critical 覆蓋缺漏、衍生政策降級、未驗證資料執行、錯 ABI／schema／context 未拒絕 |
| protected／critical 的格式要求 | 固定竄改集合中任何應拒絕案例被接受；不能用成功案例比例掩蓋單一漏檢 |
| critical 通用工具抵抗 | 固定 decoder／重建流程在預算內，無 holdout-specific 人工語意分析即完成任一指定 holdout critical 流程的還原 |
| 宣告的 runtime integrity | 預定需偵測的 memory patch 超過 profile 既定時間窗仍未偵測；未宣告支援的 patch 不可算成通過證據 |

動態 tracing／memory dump 允許程度由工具能力契約列出。單純取得某個 block 或觀察一次結果不等於自動判定全流程還原；但在預定能力內能自動組成完整 critical 流程時就失敗。不同 profile 可有不同範圍，critical 的通用重建硬性門檻不能用「已揭露限制」取消。

結果只能標為 passed、failed 或 not-evaluated／inconclusive。工具 crash、未跑完、holdout 不合法或關鍵項缺失不能當 passed；固定條件下的 failed 必須保留。殘餘風險接受須事前 ADR，事後改要求要新 profile/hash、新 run，不能回寫原結果。passed 僅表示這套固定測試未突破其門檻，不表示不可破解。

## 8. 證據保存格式

新的 run 使用獨立不可覆寫目錄，先凍結 tool、harness、payload、各 variant 的 jar／DLL，再測量。保存原始檔 SHA-256 清單，來源 commit、dirty diff（若實驗）、未追蹤來源 hash、policy／selection／IR／ABI／compiler flags／依賴／profile hash、JDK、CPU/OS、電源、防毒及完整命令。

正式 promotion 用乾淨 source commit，若含 dirty 工作區只算探索結果。二進位放專案內 gitignored 的 `.evidence/native-optimize/`，版本化報告附可還原位置；`git clean` 不得指向該樹，也不能只留可能被建置清除的唯一副本。release key／私鑰不進證據。

結果 schema 包含 case ID、identity、backend、policy、seed、JDK/target、implementation／functionVerification／promotion 狀態、correctness／capability／performance／protection 狀態、protection profile/hash／工具 budget、數值／單位、原始來源、failure reason 與 artifact hash。summary 的每一列可追到原始檔，不填缺失數值為零。

## 9. CI 與最終 promotion

每 commit 跑受影響 correctness、loader smoke、schema／policy 驗證；里程碑跑完整能力矩陣與正式 benchmark。效能正式測量需隔離機器或人工受控環境，不讓共享繁忙 CI 的偶發數字直接決定退步。

P10 重跑所有最終 defaults、release packing、簽章要求及實際產品。在場景中比較啟動、steady CPU、幀時間／尾延遲、授權／例外、長時 GC 與多執行緒。整體 benchmark 成功但產品未通過，仍不得 promotion。

驗收報告必須同時列出收益、退步、未支援方法與殘餘防護限制。記錄 last-good artifact 及切回步驟，演練一次正常回滾並驗證產品恢復，再交付合併審查。[JMH 官方專案](https://github.com/openjdk/jmh)
