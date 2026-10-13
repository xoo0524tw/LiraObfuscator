# 保護政策、多樣化與封裝

## 1. 威脅與驗收目標

假設分析者能取得 jar／DLL、反編譯、執行及觀察自己控制的行程。強化目標是增加靜態還原、動態擷取、修改關鍵決策及跨 build 重用工具的成本。所有保護設計都要指出可觀察的剩餘形式，不能用「native」「加密」「沒有原 bytecode」推論安全。

至少用自有測試產物評估三種路徑：jar／資源靜態解包；native code／handler 分析；執行後 program、register、callsite 及區域輸出擷取。此計劃不要求修改防毒設定、隱藏惡意行為或新增反除錯看門狗；防毒狀態只作環境紀錄。

## 2. 版本化保護政策

P1 定義 schema version 1 的工具端 policy 設定，建議採 JSON，由經驗證且版本鎖定的 parser 讀取，拒絕未知欄位、重複 identity、衝突規則及不合法 enum。設定不是注入 runtime 的任意字串指令。

每方法使用 `Class#name#descriptor` 精確身份；mapping 解析保持現有 Selection 的 overload 要求。region 以原始方法 identity＋PC／穩定 block ID 表示，不以生成後的 vpc 作唯一政策定位。

必要欄位如下。

| 欄位 | 語意 |
| --- | --- |
| `minimumProtection` | performance／protected／critical 的最低政策 |
| `allowedBackends` | 明確允許的後端集合，不由效能結果自動擴大 |
| `strictSelection` | 選取但未能滿足政策時阻止產物生成 |
| `regionRules` | 更嚴格的敏感區域、融合上限與邊界要求 |
| `integrityProfile` | 載入驗證、entry／block／runtime 檢查策略與時間預算 |
| `plaintextCacheBudget` | 最大 bytes、數量、敏感區域保留方式 |
| `diversificationProfile` | per-build／per-method 語意與布局多樣化策略 |
| `debugArtifacts` | 是否允許 IR／mapping／seed report，release 預設禁用 |

新增 CLI 的設計名稱可為 `--backend`、`--protection-policy`、`--strict-selection`、`--compiler-profile`。它們目前不存在。新增選項必須改 Main 的 valid／help、參數衝突檢查、報告及 benchmark mode 建置；禁止只更新文件。

工具 report 列出 requested、resolved、eligible、converted、rejected、fallback，逐方法附理由與實際 backend／policy。strict 覆蓋率由 requested 集合計算，不能用 eligible 集合作分母美化結果。

schema v1 的初始預設為：performance 允許 direct-native／native-vm／java-vm；protected 允許具要求的 native-vm／java-vm；critical 預設只允許已完成 P7 的 native-vm。所有 strict selected 方法都不允許 plain fallback。legacy 只用於明確 legacy policy／比較，不能自動滿足新 critical 要求。

多條規則重疊時取較嚴格的最低要求與允許後端交集；空集合直接拒絕。方法的預設與 region 規則一併保存在 report。方法內容 hash 不符、來源映射缺失或沒有覆蓋 critical region，均視為政策無法成立，而非重新選取較容易處理的位置。

## 3. ISA 多樣化

build 先以 SecureRandom 取得足夠的隨機來源，按用途分離 compiler diversification 與加密 key。benchmark 固定 seed 僅用於編譯布局重現，不從固定 seed 派生 release 加密金鑰，也不把敏感 seed／key 放進 release report。

每方法可生成不同的 opcode 映射、operand layout、register encoding、handler 子集及融合語意。語意變體由已驗證模板生成，例如相同 wrapping 運算採不同資料表示或計算分解，再用 plain oracle 驗證多 seed。限制變體數、code size 與 register traffic，避免無限制 MBA／垃圾分支。

program 與 handler 必須配對同一 schema ID；把另一方法／build 的資料替換進來應在執行前拒絕。單純 per-method opcode 編號不同只能算編碼多樣化，不能報為語意多樣化。

critical 區域保留多段受政策控制的執行單位，不把整段敏感演算法融合成明顯的單一 AOT handler。融合上限、可靜態看到的 semantics、動態復原結果都列入防護驗收；block 數量本身不是安全證明。

## 4. 加密與驗證格式

新的封裝使用標準 AEAD，不重寫密碼學 primitive。v1 建議 AES-128-GCM、96-bit nonce、128-bit tag；Java loader 使用明確 `AES/GCM/NoPadding`，實際 provider 支援必須在 Java 8／17 測試。該 transformation 並非所有 Java 8 實作的最低強制集合，缺少支援時明確失敗，不改用未驗證的弱格式。[Cipher 文件](https://docs.oracle.com/javase/8/docs/api/javax/crypto/Cipher.html)

native block 使用鎖定版本、來源與 hash 的成熟密碼函式庫。預設候選為 [Mbed TLS／其密碼元件](https://github.com/Mbed-TLS/mbedtls)，選擇受維護的 release，確認 license、依賴、靜態連結、各 target 與 known-answer vectors。P7 開始前以 ADR 固定確切 release／commit、最小 build configuration 及 Java/native 互通向量；不得跟隨 development branch。若工具鏈不相容，先記錄替代函式庫與相同驗收，不能改成自製 GCM。

header 及 AAD 包含格式版本、artifact/build ID、target、method/region ID、block index、policy hash、ISA／bridge ABI、壓縮方式及宣告長度。所有欄位使用固定 encoding，驗證前只接受有上限的長度與 offset。

每次 build 生成新加密 key，按用途使用獨立 key。相同 key 下 nonce 不重複；可採 key namespace 內受檢查的 96-bit counter，建置增量流程必須保存 counter 狀態或重新換 key。不能只用 block ID 而跨方法／重建重複 nonce。

驗證成功才解壓／解析／執行。任何 tag、版本、target、policy 或長度失敗都拒絕；解壓有輸出長度與 ratio 上限，防止資源耗盡。若 API 在驗證前輸出暫存明文，明文保持隔離，驗證失敗清除，不能交給 VM。

應保存截斷、bit flip、錯 key／nonce、換 method、換 block、重排、重複 nonce、巨大長度及錯版本測試。Java/native known-answer 與交叉加解密結果一致才可發佈。

## 5. 金鑰、簽章與信任邊界

解密 key 最終需要被本機程式使用，key 拆分、masked storage 或本機指紋推導只能增加提取成本，不能宣稱 key 對本機分析者不可取得。現有 BlobPacker 的 mask／maskedKey 不構成外部信任根。

AEAD 可偵測未持 key 的資料竄改，但取到本機 key 的人能重新產生 tag。若需要發行者身份驗證，另加入 detached signed manifest：發佈私鑰留在產物之外，runtime 只保存可信公鑰。Java 8 相容的初始方案可評估 `SHA256withRSA` 與至少 3072-bit RSA，先驗證實際 provider／格式並以 ADR 固定；不可讓使用者提供的 jar 同時任意替換信任公鑰。[JCA 名稱文件](https://docs.oracle.com/javase/8/docs/technotes/guides/security/StandardNames.html)

測試使用明確標記的 fixture key，release build 拒絕 fixture 身份。簽章私鑰不存 Git、jar、log 或 benchmark manifest。沒有正式私鑰時可完成開發與測試，但簽章要求的 release 驗收保持未完成。

簽章可防止未持私鑰的人重簽正規產物，但本機檢查程式仍可能被修改。需要外部強制授權時，必須由已有可信伺服器協定約束；本計劃不自行改變產品網路契約。

## 6. 解密快取與執行期完整性

正常 program 不整批回復成長期共用 canonical JVM bytecode。按 method／block 解密並維持 bounded cache；critical block 可以設定更短明文生命週期。記錄首次 entry、cache hit、miss、eviction 與 retained bytes。

解密後進行 program verifier，program storage 對執行邏輯只讀；可用平台記憶體權限作補強，但 debugger／本機管理權限仍可改動。逐 block 重複解密不是自動更強，會增加執行成本並提供更多觀察機會，須測量。

載入時 AEAD／簽章與解密後記憶體完整性是不同問題。驗證過一次的 ciphertext 不能偵測後來的明文記憶體 patch。P7 必須明確替換現有週期檢查，依 policy 定義 entry／block 的檢查覆蓋、時間窗及快取；不能為了快直接刪除所有執行期檢查。

checksum／keyed hash 的 key 若同樣能被本機取出，也不能保證阻止主動修改。完整性結果需報告哪些修改被偵測、何時被偵測、哪些可繞過。測試中不得把只檢查 resource 的方案當成 memory patch 防護。

敏感 native 暫存區使用函式庫提供或可驗證的 secure clear，確認 final binary 不被 compiler 消除。Java 的物件／GC 不提供相同的確定性清除保證，文件要如實揭露；不要用一個 Java array fill 宣稱資料一定無法擷取。

## 7. 載入與相容性

NativeLoader 應保留合法 System.load／RegisterNatives 路徑，使用 artifact／loader 隔離的暫存目錄與檔名，驗證檔案 hash、完整資源及 target。Windows 載入後檔案鎖定與 best-effort cleanup 納入測試。

載入可先處理當前 target 的必要函式庫，再 lazy 建立方法 program；不要為了啟動時間略過必要驗證。測量驗證、解密、解壓、落地、System.load、RegisterNatives、首次解析的分段耗時。

新舊 blob 使用不同 magic／major，新 runtime 不猜測舊格式。legacy format 只在明確 legacy policy 下可用。runtime 名稱、manifest／服務資源及合法 reflection 引用保持主專案的改名相容性。

## 8. 防護證據與回滾

P1 起保存覆蓋政策；P4／P5 起驗證 final artifact；P7 加入多樣化、格式竄改及動態擷取測試。每份防護報告附明確攻擊前提、方法、花費時間、工具、seed 集合與剩餘可見形式，不用單一「安全分數」取代證據。

每個 protection profile 在測試前固定 profile ID／version／hash、可使用的靜態／動態工具與能力、training／holdout 產物、時間及人工分析預算、可還原內容的判定與硬性 fail criteria。policy 指定的 profile 未定義或未執行，protection 狀態為 not-evaluated，不能算通過。具體契約見 [07 的防護門檻](07-Verification-and-Benchmarks.md)。

critical 的初始硬性門檻包括：未驗證／政策不符資料不得執行；指定的通用 decoder／動態重建工具若在固定預算內無須新增 holdout-specific 人工分析，就能產生可驗證的完整 critical 流程，該 profile 必須失敗。opcode／DLL hash 不同、handler 多樣化或如實揭露限制都不能覆蓋此失敗。

已接受的殘餘風險在測試前列為 profile 的明確範圍及 ADR；測試後新發現的缺陷保存為 failed，若要調整需求則建立 superseding ADR／新 profile version 並重新測試。不得事後排除失敗樣本、縮減工具能力或提高時間上限，使原 run 改標通過。

P7 的功能測試通過可以供後續實驗使用，但指定 protection profile 失敗時，該政策不得 promotion／發佈，也不能標為保護通過。可回到 last-good format，但 strict policy 若已要求新完整性功能，就不能用 legacy 格式發佈。版本、parser、驗證與預設值分開 commit，方便回滾整個格式單位。
