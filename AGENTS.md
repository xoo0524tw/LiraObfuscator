# AGENTS.md — LiraObfuscator / Lira

Java 混淆／保護工具（Lira）。本檔只放**常駐規則與入口**；狀態、進度與證據一律以文件為準，不在這裡複述。

## 語言

文檔、commit 以外的說明與回覆一律用**正體中文（繁體）**。程式碼、識別字、commit message 依既有慣例（英文、Conventional Commits 前綴）。

## 專案結構

- `lira-native/`：VM 後端（`net.allenpixel.obfuscator.vmtool`）與 Native 後端（`net.allenpixel.obfuscator.nativetool`）。
- `src/main/java/`：前端與 GUI，編譯目標 Java 8；`lira-native/src/main/java/` 為 JDK 17 後處理工具；`lira-native/src/main/loaderjava/` 為 Java 8 注入 runtime。不要把 Java 17 的 API 帶進前端或 runtime。
- `scripts/`：差分 harness 與證據工具。`differential/`：fixture 定義與素材。`.evidence/`：git-ignored 證據區。
- 重構計劃文檔在 `docs/Native-Optimize-Project/`（P0～P10 階段）。

## 開工前必讀

1. `docs/Native-Optimize-Project/PROGRESS.md` — **唯一狀態權威**：目前階段、已驗證範圍、判讀限制、下一步。歷史缺陷看 `P0-P1-REVIEW-ARCHIVE.md`。
2. `docs/Native-Optimize-Project/01-Git-and-Delivery.md` — 分支、提交與回滾規範。
3. `docs/Native-Optimize-Project/07-Verification-and-Benchmarks.md` — 驗收方法與分母定義。
4. 改名、套件、工具位置或設定介面變更前讀 `docs/Lira-Rebrand/PLAN.md`；現行建置與驗證命令見 `docs/Lira-Rebrand/VERIFICATION.md`。舊階段文件中的命令屬歷史版本。

## 硬性規則

- **分支**：任何實作或驗證框架改造都在獨立分支；本次名稱遷移使用 `codex/lira-rebrand`。**禁止在 `main` 實作**。每個修正都要可回滾、可驗證。
- **工具位置**：Python 使用 `scripts/tool_paths.py`，PowerShell 使用 `Resolve-LiraTool`；預設位置集中於 `tool-layout.json`，可由 `LIRA_FRONTEND_JAR`／`LIRA_BACKEND_JAR` 覆寫。未來合併模組時只調整這個入口。
- **提交**：不用 `git add -A`／`git add .`；以具體路徑分組提交，提交前檢查 `git diff --cached --check` 與 staged diff。一個 commit 對應一個可辨識的行為／介面／驗證改變。
- **事件紀錄只追加**：`PROGRESS.md` 等事件紀錄不覆寫、不刪除失敗事件；歷史 tag 與封存收據（`*RECEIPT*.json`、`*INDEX*.json`、`MANIFEST.json`、`SHA256SUMS`）不改寫。
- **證據不得超出宣稱**：宣稱必須有對應 run 與分母；skip ≠ 通過、expected reject 是能力邊界而非成功執行；轉換拒絕必須帶明確 capability code。`function-verified` ≠ `promotion-ready`。
- **凍結工具身分**：`writeBuildProvenance` 使 jar 不可重現，任何矩陣 run 一律用 `--tool-jar` 指向 `.evidence/native-optimize/` 下的凍結副本，並記錄其 SHA-256。
- **`D:/OpenArchive`** 只是參考代碼／資源封存庫：不得修改、不當工作資料夾；取回資料需明確指示，流程為「複製 → 驗證 → 刪原件」。

## 常用指令（PowerShell，Windows）

```powershell
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :lira-native:jar --no-daemon --rerun-tasks
Invoke-LiraGradle :check :lira-native:check --no-daemon '-Pp2Java8=C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe'

# 矩陣中的工具須先凍結；以下路徑換成實際凍結副本。
python scripts/differential-check.py --tool-jar '<frozen-tool.jar>' --modes vm,native,vm-native --out '<new-run-directory>'
python scripts/replay-differential.py --run '<run-directory>' --java 'C:/Users/USER/.jdks/temurin-1.8.0_504/bin/java.exe' --out '<new-replay-directory>'
```

- Java 8（runtime／replay）：`C:/Users/USER/.jdks/temurin-1.8.0_504`。
- `LIRA_CC` 指向 `.tools/zig-x86_64-windows-0.15.2/zig.exe`（native 模式需要）。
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
