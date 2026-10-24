# AGENTS.md — LiraObfuscator / Facet

Java 混淆／保護工具（Facet）。本檔只放**常駐規則與入口**；狀態、進度與證據一律以文件為準，不在這裡複述。

## 語言

文檔、commit 以外的說明與回覆一律用**正體中文（繁體）**。程式碼、識別字、commit message 依既有慣例（英文、Conventional Commits 前綴）。

## 專案結構

- `facet-native/`：VM 後端（`net.allenpixel.vmtool`）與 Native 後端（`net.allenpixel.nativetool`）。
- `src/main/loaderjava`：注入 runtime，`options.release = 8`；工具本體 JDK 17（source/target 17）。**不要**把 Java 8 語法帶進工具、也不要把 17 的 API 帶進 runtime。
- `scripts/`：差分 harness 與證據工具。`differential/`：fixture 定義與素材。`.evidence/`：git-ignored 證據區。
- 重構計劃文檔在 `docs/Native-Optimize-Project/`（P0～P10 階段）。

## 開工前必讀

1. `docs/Native-Optimize-Project/PROGRESS.md` — **唯一狀態權威**：目前階段、已驗證範圍、判讀限制、下一步。歷史缺陷看 `P0-P1-REVIEW-ARCHIVE.md`。
2. `docs/Native-Optimize-Project/01-Git-and-Delivery.md` — 分支、提交與回滾規範。
3. `docs/Native-Optimize-Project/07-Verification-and-Benchmarks.md` — 驗收方法與分母定義。

## 硬性規則

- **分支**：任何實作或驗證框架改造都在獨立分支（預設 `codex/native-optimize-project`，P2 在 `codex/native-optimize-project-p2`）。**禁止在 `main` 實作**。每個修正都要可回滾、可驗證。
- **提交**：不用 `git add -A`／`git add .`；以具體路徑分組提交，提交前檢查 `git diff --cached --check` 與 staged diff。一個 commit 對應一個可辨識的行為／介面／驗證改變。
- **事件紀錄只追加**：`PROGRESS.md` 等事件紀錄不覆寫、不刪除失敗事件；歷史 tag 與封存收據（`*RECEIPT*.json`、`*INDEX*.json`、`MANIFEST.json`、`SHA256SUMS`）不改寫。
- **證據不得超出宣稱**：宣稱必須有對應 run 與分母；skip ≠ 通過、expected reject 是能力邊界而非成功執行；轉換拒絕必須帶明確 capability code。`function-verified` ≠ `promotion-ready`。
- **凍結工具身分**：`writeBuildProvenance` 使 jar 不可重現，任何矩陣 run 一律用 `--tool-jar` 指向 `.evidence/native-optimize/` 下的凍結副本，並記錄其 SHA-256。
- **`D:/OpenArchive`** 只是參考代碼／資源封存庫：不得修改、不當工作資料夾；取回資料需明確指示，流程為「複製 → 驗證 → 刪原件」。

## 常用指令（Git Bash，Windows）

```bash
# 工具 JDK 17 + 專案內 gradle home
export JAVA_HOME="C:/Users/USER/.jdks/temurin-17.0.20.1"
export GRADLE_USER_HOME="$PWD/.tools/gradle-home"
cmd //c "gradlew.bat :facet-native:jar :facet-native:verifyContracts --no-daemon --rerun-tasks"

# 差分驗收（plain JVM 為 oracle）
C:/Users/USER/.workbuddy-ai/binaries/python/versions/3.13.12/python.exe \
  scripts/differential-check.py --modes vm,native,vm-native --fixtures <ids> --out <dir>

# 跨 JDK 重播
C:/Users/USER/.workbuddy-ai/binaries/python/versions/3.13.12/python.exe \
  scripts/replay-differential.py --run <run> --java "C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe" --out <dir>
```

- Java 8（runtime／replay）：`C:/Users/USER/.jdks/temurin-1.8.0_504`。
- `FACET_CC` 指向 `.tools/zig-x86_64-windows-0.15.2/zig.exe`（native 模式需要）。
- fixture 一律以 `--release 8` 編譯；dep-src fixture 轉換時帶 `--classpath dep.jar`、執行時 extra_cp 帶 `dep.jar`。
- 大量檔案刪除在 Windows 上用 PowerShell＋`robocopy /MIR` 空目錄映照法；`rm -rf` 與 `cmd //c rd /s /q` 在含空白／長路徑時不可靠。
- Harness 只依賴 Python 標準庫；不要為它引入第三方套件。

## 記憶慣例（OpenCode 無內建記憶）

- `.opencode/memory/MEMORY.md`：跨 session 的長期事實（環境路徑、慣例變更、使用者決策）。
- `.opencode/memory/YYYY-MM-DD.md`：每日工作日誌，**只追加**。完成實質工作後補記：做了什麼、怎麼驗、證據在哪、留下什麼風險。
- `.opencode/memory/` 已列入 `.gitignore`（與原本 `.workbuddy-ai/memory/` 相同理由：per-session 產物，不記產品行為）。
- 進入專案先讀 `MEMORY.md`；狀態仍以 `PROGRESS.md` 為準，兩者衝突時信 `PROGRESS.md`。

## 工具提示

- 代碼探索優先用 `codebase-memory-mcp` 的 `search_graph`／`trace_path`／`get_code_snippet`；字串、設定檔、非程式碼檔案再用 grep/glob。
- 需要反編譯／位元組碼分析時用 `jd-mcp-duo`、`recaf`；原生二進位用 `rea`；本機動態除錯用 `x64dbg`（需 x64dbg 端服務在跑）。
- 逆向類任務先載入 `reverse-engineer-anything` skill。
