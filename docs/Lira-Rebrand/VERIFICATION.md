# Lira 建置與驗證

前端與注入 runtime 編譯目標為 Java 8；Native／VM 工具本體需要 JDK 17。版本由 `gradle.properties` 提供，JAR manifest 為執行時的版本來源。

```powershell
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :lira-native:jar --offline --no-daemon --rerun-tasks

# 核心前端、後端與既有驗證門檻。Java 8 位置依本機環境調整。
Invoke-LiraGradle :check :lira-native:check --offline --no-daemon '-Pp2Java8=C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe'
```

`tool-layout.json` 集中定義前端與後端 JAR 位置。Python 從 `tool_paths.tool_jar` 解析；PowerShell 使用 `Resolve-LiraTool`。`LIRA_FRONTEND_JAR`／`LIRA_BACKEND_JAR` 可覆寫位置；未來兩者可指向同一合併產物，消費端不必依賴 Gradle 模組名稱。

正式矩陣需先從乾淨提交建置並凍結兩個 JAR、記錄 SHA-256；後續使用 `--tool-jar`。`writeBuildProvenance` 每次都會執行，不能重建 JAR 後繼續沿用原工具 hash。若完整 check 使用已凍結的產物，明確排除對應 jar／provenance task，並於開始與結束核對原始及凍結 JAR 的 hash。

`scripts/check-frontend-contracts.py` 驗證 parse-only、產品版本、註解消費、JAR 改名與時間戳變更，以及 none／light 在 JDK 8／17 的 plain oracle。`scripts/lira-parameter-annotations-check.py` 額外驗證序列／平行的參數註解與反射值。它們會拒絕覆寫已存在的輸出目錄。

`scripts/check-branding.py` 比對凍結舊基線與新發行物，檢查套件、品牌、manifest、乾淨來源 provenance 與維護中來源。歷史例外只有腳本內列出的目錄與遷移紀錄；歷史證據不改寫。舊政策、舊 runtime 或舊設定不屬於新產品的相容契約。

JDK 差分、能力拒絕、政策覆蓋與跨 loader 驗收沿用既有語意要求。功能通過、產品場景、效能與全域 promotion 分開記錄；未執行項目維持未驗證。
