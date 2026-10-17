# LiraObfuscator 專案長期筆記

## 專案概要
- Facet／LiraObfuscator：Java 混淆／保護工具；`facet-native` 子專案含 VM 後端（`net.allenpixel.vmtool`）與 Native 後端（`net.allenpixel.nativetool`）。工具 JDK 17（source/target 17），注入 runtime 為 Java 8（`src/main/loaderjava`，`options.release = 8`）。
- 重構計劃文檔在 `docs/Native-Optimize-Project/`（P0～P10 階段）；進度入口 `PROGRESS.md`，事件紀錄只追加不改寫、不覆蓋失敗事件、不動歷史 tags／封存收據。
- 工作分支：`codex/native-optimize-project`（禁止在 main 實作）。每項修正以可回滾、可驗證的 commit 交付，不使用 `git add -A`。

## 驗證慣例（差分 harness）
- 語意驗收以 plain JVM 為 oracle：`python scripts/differential-check.py --modes vm|native|vm-native --fixtures ... --out <dir>`，fixture 定義在 `differential/fixtures.json`＋`differential/fixtures/<id>/`；fixture 以 `--release 8` 編譯；dep-src fixture 轉換時 `--classpath dep.jar`、執行時 extra_cp 帶 dep.jar。
- replay 跨 JDK：`python scripts/replay-differential.py --run <run> --java <java.exe> --out <dir>`。
- 合約：`gradlew :facet-native:jar :facet-native:verifyContracts --no-daemon --rerun-tasks`（2026-10-16 為 51 contracts）。
- 轉換拒絕必須有明確 capability code；宣稱不得超出證據（涵蓋率以 selection 分母、拒絕不算成功執行）。

## 環境（Windows）
- 工具 JDK 17：`C:/Users/USER/.jdks/temurin-17.0.20.1`；Java 8：`C:/Users/USER/.jdks/temurin-1.8.0_504`。
- Gradle（bash）：`JAVA_HOME=<jdk17> GRADLE_USER_HOME=<repo>/.tools/gradle-home cmd //c "gradlew.bat ..."`；或 PowerShell dot-source `scripts/environment.ps1` 後用 `Invoke-FacetGradle`。FACET_CC＝`.tools/zig-x86_64-windows-0.15.2/zig.exe`（native 模式需要）。
- Harness Python：`C:/Users/USER/.workbuddy-ai/binaries/python/versions/3.13.12/python.exe`（僅標準庫）。
- 證據放 git-ignored 的 `.evidence/native-optimize/`，另封存 `D:/OpenArchive/LiraObfuscator/native-optimize/`；快照工具 `scripts/snapshot-evidence.py`。
- 語言：文檔與回覆用正體中文；審核工具版本以 SHA-256 綁定，dirty build receipt 不改標。

## 進行中（2026-10-16 暫停點）
- R10／R11 修正：R10 已完成未提交（erased bridge 的 verifier receiver 重建），R11 做到一半（replay 依賴＋oracle）。詳見 `docs/Native-Optimize-Project/PAUSED-R10-R11-FIX-2026-10-16.md` 與每日日誌 2026-10-16。
