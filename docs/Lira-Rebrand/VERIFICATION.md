# Lira 建置與驗證

前端與 Native／VM 已併入根模組，工具建置及執行需要 JDK 17；注入 runtime 與註解獨立以 Java 8 編譯。API／Ant 所在 JVM 同樣需要 JDK 17。版本由 `gradle.properties` 提供，JAR manifest 為執行時的版本來源。

```powershell
. ./scripts/environment.ps1
Invoke-LiraGradle :jar --offline --no-daemon --rerun-tasks

# 核心前端、後端與既有驗證門檻。Java 8 位置依本機環境調整。
Invoke-LiraGradle :check --offline --no-daemon '-Pp2Java8=C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe'
```

`tool-layout.json` 的 frontend／backend 均指向 `build/libs/lira.jar`。Python 從 `tool_paths.tool_jar` 解析，後端命令使用 `backend_command`；PowerShell 使用 `Resolve-LiraTool` 及 `Get-LiraBackendArguments`。`LIRA_FRONTEND_JAR`／`LIRA_BACKEND_JAR` 可覆寫位置。後端明確類別入口為 `java -cp lira.jar net.allenpixel.obfuscator.nativetool.Main ...`；互動入口為 `java -jar lira.jar protect ...`。

正式矩陣須從乾淨提交建置並凍結單一 JAR，記錄 SHA-256，後續以 `--tool-jar` 指向該副本。`writeBuildProvenance` 依來源、Git 身分、JDK 與執行時依賴的變動更新紀錄。重建產物須重新核對工具 hash。完整 check 可用 `-PliraToolJar=<frozen-tool.jar>`，此時 `freezeTool` 會直接複製指定副本。驗證前後都須核對原始及凍結 JAR 的 hash，前後端角色須使用同一 hash。

`scripts/check-frontend-contracts.py` 驗證 parse-only、產品版本、註解消費、JAR 改名與時間戳變更，以及 none／light 在 JDK 8／17 的 plain oracle。`scripts/lira-parameter-annotations-check.py` 額外驗證序列／平行的參數註解與反射值。它們會拒絕覆寫已存在的輸出目錄。

`scripts/check-branding.py` 比對凍結舊基線與新發行物，檢查套件、品牌、manifest、乾淨來源 provenance 與維護中來源。歷史例外只有腳本內列出的目錄與遷移紀錄；歷史證據不改寫。舊政策、舊 runtime 或舊設定不屬於新產品的相容契約。

JDK 差分、能力拒絕、政策覆蓋與跨 loader 驗收沿用既有語意要求。功能通過、產品場景、效能與全域 promotion 分開記錄；未執行項目維持未驗證。
