# Lira 1.0.0 改名結果（2026-11-02）

已完成 Lira／LiraObfuscator 的名稱、套件、設定與格式遷移，並移除工具自身的授權機制。本輪結論限於下述功能、契約與 Windows 產品場景；效能、防護強度及全域 promotion 不在通過範圍內。

## 來源與產物

使用者授權的原工作分支已快轉併入本機 main，基線為 `2f729d8be133ca71701412c9c864cd769fa77347`；改名實作在 `codex/lira-rebrand`。main 未納入後續改名提交，未推送或發行。

正式工具來源為乾淨的 `75765683bbe77afaa3732bc7e729816dda9e25be`。後續 `3fa7939` 只修正報告契約測試素材與追加說明，production source／資源／建置／版本沒有變更，工具不重建。

| 產物 | SHA-256 |
| --- | --- |
| build/libs/lira.jar | 7cdcf851adf8f6e7ff741d329243053582c9b00dc004c26a5a14a10bfe86bada |
| lira-native/build/libs/lira-native.jar | b7892f4ade2ffb70226e5bc54e06449362b827cafe1032824cffedda3a7f5723 |

所有自有工具、註解與注入 runtime 的原始套件統一為 `net.allenpixel.obfuscator`。模組為 lira／lira-native，腳本採 `.lira`，設定採 `LIRA_*`／`lira.properties` 與新設定目錄。API、類別、資源、schema、generator 及 JNI 名稱同步遷移；不提供舊入口或設定轉接，也未匯入或刪除原使用者設定。`tool-layout.json` 集中解析兩個工具位置，保留後續合併模組的入口。

## 授權機制

已移除到期／時間戳檢查、授權資料及例外、edition／評估版 UI、相關繼承、JAR 時間戳重寫與工具自身的固定繼承鏈簽章檢查。輸入 digest／重複類別判定，以及輸出政策、ABI、完整性、loader 身分契約保留。

## 前端與必要檢查

- 以正式新工具與原凍結基線各自產生 none／light payload，在 JDK 8／17 執行共八格，均與 plain 一致；parse-only、新註解消費、明確系統選項、新設定檔、JAR 改名及時間戳改動均通過。
- 參數註解序列／平行兩輪通過；實際 Swing 主視窗、About 與圖示已啟動並檢查。CLI 與 GUI 的版本都來自 1.0.0 manifest。
- 新套件的 API、Ant task、mapping reader、stack trace translation、ProGuard translation 及 mapping conversion 通過。WTK 只驗證介面連結，未執行外部 SDK packager。
- 必要 check 的 28 個驗證項目皆有通過結果：原 aggregate 通過 20 項後，因測試誤讀歷史 profile schema 而失敗；修正後 23 個報告契約案例通過，並以 JDK 8／17 各自比對 plain 與轉換後 payload，剩餘七個 Gradle task 亦通過。`CHECK-COVERAGE-RECEIPT.json` 對照 task graph 與工具 hash。**原 aggregate 仍為 exit 1**，沒有將合併證據說成單次完整成功。

## 三模式與跨 JDK

各 run 使用相同凍結後處理工具。下表只計 VM／Native／vm-native 的轉換格，plain 另作 oracle。

| JDK 17 run | fixture | 執行 match | 預期拒絕 | 未選取 |
| --- | ---: | ---: | ---: | ---: |
| fresh | 6 | 16 | 0 | 2 |
| arena | 6 | 16 | 0 | 2 |
| matrix | 50 | 120 | 14 | 16 |

JDK 8 原始重播保留原退出碼與狀態；以下 match 計數包含 plain。拒絕及未選取沒有 runtime artifact，不計入成功執行。

| JDK 8 run | 原退出碼 | match（含 plain） | 預期拒絕／無包 | 未選取／無包 | oracle-mismatch |
| --- | ---: | ---: | ---: | ---: | ---: |
| fresh | 0 | 22 | 0 | 2 | 0 |
| arena | 0 | 22 | 0 | 2 | 0 |
| matrix | 1 | 166 | 14 | 16 | 4 |

全量重播的既有 `error-observation` 因 JDK 8／17 例外文字不同而出現原始 oracle-mismatch；獨立版本 oracle 重新執行同一組 plain／VM／Native／vm-native，核對 Java 8 內四種輸出完全一致、completion contract 成立，並記錄對 JDK 17 的逐行差異。原始失敗未改標，亦未任意正規化其他錯誤。

## Tenacity 整合

Tenacity 自乾淨 master `97445d6` 另開 `codex/lira-rebrand`，整合提交為 `b7cff21728067018ee0f32c710fbb9a673e0baf4`，未改 master 或推送。工具鎖 v2 綁定上述兩個 JAR 的版本、套件、來源與 hash；POM、CI、設定、選取註解與輔助腳本同步更新。14 個整合檔案經精確更名比對，四個客戶端 Java 檔僅改註解；ABI 排除及 10 VM／2 Native 選取不變。

完整 Maven package 成功：642 tests、0 failures／errors、1 skipped；23,430 個原始 class 全數輸出，11,786 個分析宣告排除，10 VM／2 Native converted，Windows／Linux／macOS x64 原生編譯成功。管線 19 與效能工具 5 項，共 24／24 passed。

候選整包 hash 為 `b229584c65ca96e5d5df28c159b0117ad2f895bf4c6008085db248225e3d6b85`。明包與相同 hash 的受保護包在 Windows Java 8 通過主選單、95 模組名稱、Discord 分支、單人世界旋轉、事件／設定／指令、Aura／AirPush、協議 GUI／命令／壓縮 callback，以及 1.8 loopback TCP 區塊／聊天；無 linkage error 或新 crash report。原整包與配對 mapping／原觀察器亦通過受控回滾；原整包 hash 為 `9caee1b3646e078839a402e4e674122b4d1df73e752459c335968afca6047df5`。

前端 65 個警告原樣保存：62 個 AutoReflection、2 個反射 hash 弱度提示、1 個分析宣告 grouping 不適用 flow。未觀察到 ignored selector／missing class 警告；受控場景未涵蓋所有第三方反射路徑。

## 證據與限制

主要證據在 `.evidence/native-optimize/lira-rebrand-20261101/`，工具／來源收據為 `formal-tool-7576568/TOOLS-RECEIPT.json`，必要檢查為 `CHECK-COVERAGE-RECEIPT.json`，跨 JDK 為 `CROSS-JDK-RECEIPT.json`，產品為 `tenacity-qualified-candidate/CANDIDATE-RECEIPT.json`。來源、工具與原整包備份均有 SHA-256 綁定；初次編譯、簽章鏈、空目錄封裝、sandbox compiler、歷史 profile 及素材前置條件的失敗留存。工具收據的 dirtyStatus 為 shell 空輸出序列化的 null；內嵌 provenance 與實際來源審查核對的是空字串及乾淨工具來源，未改寫收據。

新版產物未量測配對效能，未執行高版本外部 Via 伺服器、Linux／macOS runtime、外部 WTK SDK 或遠端 CI。三平台編譯不能代替三平台執行；舊效能、歷史防護或 promotion 資格不轉移。歷史事件、tag、收據與失敗不改寫，舊相容資料不進新發行物。建置與重跑方式見 [驗證說明](VERIFICATION.md)。

## 2026-11-02 後續主分支交付

使用者在本輪驗證完成後授權合併。LiraObfuscator 的本機 main 已快轉納入上述 `df632f7`，Tenacity 的本機 master 已快轉納入 `b7cff217`，皆無衝突。此節及狀態紀錄另在改名分支提交後快轉納入 main；工具與候選包不重建，既有驗證及其限制不變。合併後核對收據為同一證據目錄的 `MAIN-MERGE-20261102-RECEIPT.json`；原先「未合回主分支」的敘述保留為當時驗證快照，未推送或發布。

合併後觀察到工作目錄 `build/libs/lira.jar` 的 SHA-256 為 `3168cc88920fe65cda34fb5be5ef0ebe13ec9367c7817c3ab11dd145221ef20e`，與本輪正式凍結前端的 44 個 entry 內容不同，來源及語意差異未確認，保留不覆寫。此檔不沿用前述驗證資格；已驗證前端仍是證據目錄 `formal-tool-7576568/lira.jar` 的 `7cdcf851…`。正式凍結工具、Tenacity 的工具鎖及整包均維持原 hash，來源合併與該 ignored 工作產物分開記錄。
