# 分支、提交與回滾規範

## 1. 分支是開工前置條件

任何產品實作、驗證框架改造或新的實作 commit，必須位於獨立分支。預設使用 `codex/native-optimize-project`。這份文件中的命令供接手者執行，本次建立文件不會自動執行它們。

先確認工作目錄，再逐條執行並檢查 exit code。

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git branch --list 'codex/native-optimize-project'
# 確認不存在同名分支後執行；會保留目前工作區修改。
git switch -c codex/native-optimize-project
git branch --show-current
```

若分支已存在，先讀取該分支的紀錄與工作區，不以 `-C` 覆蓋分支。延續本計劃可切回既有分支；獨立的新實驗使用 `codex/native-optimize-project-<具體目的>`。有未提交檔案時先完成清點；遇到 checkout 衝突不可強制覆蓋。

## 2. 清點現有修改與建立基線

2026-10-13 已知工作區包含 `.gitignore`、三份既有開發文件、`facet-native/build.gradle`、`JarRewriter`、`Lifter`、`VmRewriter`、`settings.gradle` 的修改，以及 `benchmark/`、`scripts/`、`facet-native/src/test/` 未追蹤內容。接手時重新確認，不把這個歷史清單當成完整現況。

P0 保存以下資料至不會被建置清除的專用位置，建議 `D:/OpenArchive/LiraObfuscator/native-optimize/<時間與來源 SHA>/`。

- 目前分支、HEAD、`git status --porcelain=v1 -uall`、tracked binary diff。
- 經檢查的未追蹤原始碼、文件、結果與 SHA-256 清單；不要只保存 `git diff`，它不含未追蹤檔案。
- 既有 frozen benchmark jar／DLL／log 的實際路徑與雜湊。這些多位於 ignored build 目錄，普通 commit／stash 不會保存。
- `.tools` 工具版本、官方取得位置與 hash；可重新取得的工具不必全部複製，但須能還原環境。

複製前解析絕對來源／目的路徑，核對範圍與剩餘空間；保留 Windows 已載入 DLL 的鎖定問題。禁止為了騰出空間先刪除唯一的證據副本。

接著逐一檢查並提交屬於本計劃前置工作的內容，通常拆成環境、正確性修正、benchmark／證據、計劃文件數個 commit。外部或來源不明的使用者修改保留原樣，先確認歸屬；不要用 `git add .`／`git add -A` 混入無關內容。使用具體路徑，然後檢查 staged diff。

```powershell
# 此例只提交本目錄；其他基線內容需另外清點後分組提交。
git add -- docs/Native-Optimize-Project
git diff --cached --stat
git diff --cached --check
git diff --cached
git commit -m 'docs(native-opt): define implementation and verification plan'
git rev-parse HEAD
```

完成已確認的基線提交與檢查後，建立 `native-opt/baseline-<日期>` annotated tag，將 SHA 更新至 `PROGRESS.md`。不得把未知 SHA 寫成已通過的 last-good。標籤應指向包含所有前置工作且已驗證的 commit；若工作區仍有無關修改，必須額外記錄，正式驗收用乾淨 checkout。

## 3. commit 大小與內容

一個 commit 對應可辨識的行為、介面或驗證改變。先有測試／契約，再實作，再附證據；可以分成相依 commit，但每個可交付的里程碑末端必須能建置、通過其驗收。

推薦的拆分單位如下。

| 變更 | commit 範例 |
| --- | --- |
| 語意契約與支援檢查 | `test(native-opt): cover exception order and capability rejection` |
| Frame 重用 | `perf(vm): reuse reentrant frames with bounded retention` |
| 型別化橋接 | `perf(vm): generate typed invocation adapters` |
| IR 模型／前端 | `feat(ir): preserve typed values and exceptional edges` |
| 單項最佳化 | `perf(ir): coalesce primitive registers` |
| 原生 ISA／Java 互動 | `feat(native-vm): execute register ISA without JVM interpreter` |
| 保護／封裝 | `feat(protection): version authenticated block envelopes` |
| 驗收證據 | `bench(native-opt): record P5 paired measurements` |
| 預設值變更 | `feat(native-opt): enable verified backend policy` |

禁止把大規模更名、格式整理、語意修正與效能變更混在同一 commit。生成的大型二進位檔一般保存於證據封存位置，用 manifest 追蹤；可檢查的結果 JSON／log／報告按既有 benchmark 慣例保存。

commit body 至少寫問題、行為、相依 commit、已執行驗證、未支援範圍與回滾方式。聲稱改善時連到具 artifact hash 的原始證據；不只貼平均值。

## 4. 每個里程碑的檢查點

里程碑開始記錄 base SHA；結束記錄 implementation SHA、verification SHA、政策／artifact hash、各維度狀態與 last-good SHA。功能檢查通過可建立 `native-opt/p<N>-function-verified-<日期>` tag；效能、防護與產品門檻全部通過的組態另外建立 `native-opt/p<N>-promotion-ready-<日期>` tag，記錄 backend／policy／target。禁止用未限定維度的 verified tag 暗示全部通過。

tag 指向已包含相關證據與進度紀錄的乾淨狀態，不能指向尚未驗證的 WIP。記錄 `last-function-good` 與 `last-release-good` 時分清用途；只具功能證據的產物不能作為發佈回滾候選。效能未達標可供相依階段實驗，語意或政策傳遞未通過則阻止相關路徑。

更新 `PROGRESS.md` 的事件紀錄。實作狀態用 planned／in-progress／implemented；功能、效能、防護及 promotion 各自記錄 passed／failed／not-evaluated 等結果，並列出 blocked／reverted 原因。使用者尚未提供的產品環境可標為 blocked；不可用未執行代替通過。

## 5. 回滾策略

先停用失敗的新選項或退回 last-good 發佈產物，保存失敗證據。這是操作上的止損，不會自動代表保護政策符合要求。若某方法要求原生虛擬化，回退到無保護 Java 必須被政策拒絕。

共享、已交付或有人接手的分支採 `git revert <bad-commit-sha>`。存在相依 commit 時依依賴順序回滾，必要時形成數個 revert commit；不要盲目 revert 橫跨無關工作的整段範圍。回滾後重跑相關建置、正確性及最小載入驗證，記錄原因與恢復的 SHA。

```powershell
git status --short
# 確認工作區與相依關係後，用實際的失敗 commit SHA。
git revert <bad-commit-sha>
# 解決衝突後重新驗證，不能把 revert 命令成功當成恢復成功。
```

若要比對舊版本，使用獨立 checkout／worktree 與獨立產物目錄，保存舊、新 SHA。既有 ignored 工具與 frozen artifacts 不會自動跟著 worktree 出現，按環境說明補齊。不能讓 A/B 的 DLL、jar 或 cache 互相覆寫。

`git reset --hard`、`git clean -fd/-fdx`、刪分支、強制推送與覆寫標籤均不得作為本計劃的一般回滾方法。需要這類破壞性動作時，另取得明確授權並先保存可恢復副本。也不要只靠 `git stash` 作唯一備份。

## 6. 合併與品質

P10 通過後產生可供審查的差異與完整驗收報告。合併前重跑最終組態，確保最後一次 compiler／policy 調整已被測試。使用者未授權時不自動合併、推送或發佈。

保留各里程碑的 commit／tag 及外部 artifact manifest。若整理提交歷史，原始實驗分支仍須可查，不把已交付的 rollback SHA 抹除。另一系列模型接手時，能只靠 Git、`PROGRESS.md` 與證據定位可用版本。
