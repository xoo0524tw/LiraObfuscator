# Native／VM benchmark

[2026-10-13 完整效能報告與原始證據](results/2026-10-13/report.md)。

以相同工作負載比較 plain Java、Native、VM、關閉立即值融合的 VM，以及 VM runtime Native 化。使用 JMH 1.37，工作負載與注入的 runtime 編譯為 Java 8，建置工具使用 JDK 17。

## 環境與執行

```powershell
# 首次使用；偵測 ~/.jdks 中的 JDK 17，下載並驗證 Zig 0.15.2，建置工具與 JMH
./scripts/setup-env.ps1

# 新 PowerShell 工作階段啟用 Java、Zig 與輔助函式
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :unitCheck
# 完整驗證套件（需提供本機 Java 8 路徑或設定 $env:LIRA_JAVA8）
Invoke-LiraGradle :check '-Pp2Java8=<path-to-java8>'

# 快速驗證五種變體與 Java 8／17；Smoke 結果不得用作正式效能證據
./scripts/run-benchmarks.ps1 -Profile Smoke

# 正式測量：兩個 JDK、五種模式、七種工作負載
./scripts/run-benchmarks.ps1 -Profile Full

# 從原始 JSON 驗證完整 fork／正確性，輸出 CSV、JSON 與 Markdown 報告
python ./scripts/summarize-benchmarks.py <results-directory>
```

非 IntelliJ 管理的 JDK 可先設定 `$env:LIRA_JAVA_HOME = 'C:\path\to\jdk-17'`。環境腳本使用已快取的 Gradle 8.14.5；未快取時使用專案 wrapper。首次建置需要連線至 Zig 官方站與 Maven Central，之後 benchmark 建置使用 `--offline`。

## 測試設計

- Full 每項三個獨立 JVM、三輪暖機、五輪測量，每輪 500 ms；單執行緒、固定 256 MiB heap、Serial GC，附加 JMH GC profiler。
- 七種工作負載為小型算術、64 輪算術、兩次 Java helper 呼叫、64 元素陣列、32 字元轉換、32 字元授權風格計算，以及 1/16 比例的除零例外。
- JMH wrapper 與 Helpers 保持 Java，只有 `methods.txt` 指定的七個 Kernel 方法被轉換；不混淆 JMH 產生的測量迴圈。
- 資料由固定種子建立，測量時以變動索引選取；每個 benchmark 回傳計算結果，交由 JMH 消費，避免死碼移除。除零與授權成立／不成立比例固定。
- 所有模式先與 plain 比對 7,168 個結果的 SHA-256；失敗就停止，不能把語意錯誤產生的快數字列入報告。
- 可選的 runtime-native 模式若無法執行，會記錄於 `failures.json` 並排除該模式；其他四種主要模式失敗仍直接停止。使用 `-RequireAllVariants` 可要求五種模式全部通過。
- VM／nofold 使用相同 `--vm-seed`；Lifter 的暫存器位移與基本塊重排已改用受 seed 控制的隨機來源。
- runtime-native 模式以 `runtime-native-methods.txt` 中未使用的 marker 啟動 Native pass，再自動 Native 化注入的 runtime。Kernel 仍維持 VM stub；這不是把 Kernel 再次直接 Native 化。
- 五個新 JVM 的首次呼叫／程序時間另存 `startup.csv`；正式 JMH 在 setup 預先初始化所有路徑，不將 DLL 載入混入穩態耗時。
- `environment.json` 保存 CPU、OS、電源方案、Git 基底與差異、原始碼／artifact 雜湊、JDK 路徑和測量設定；JDK 版本另存檔。每種模式的 JSON 保存逐 fork／iteration 數字，log 保存 JMH 完整輸出。

想觀察單次呼叫延遲分布，可另外執行以下命令。SampleTime 與 AverageTime 分開解讀，不能把平均時間測試的 iteration 分布當成單次呼叫 p95／p99。

```powershell
./scripts/run-benchmarks.ps1 -Profile Full -MeasurementMode sample -Include 'bench.ProtectionBenchmark.(tiny|authorization|strings)' -SkipBuild
```

## 判讀限制

這是可重現的合成微基準，不能直接替代實際大型應用程式的啟動、吞吐、併發與端對端工作負載。Native 仍是共用 C opcode 直譯器，不是直接生成機器碼的熱點後端。配置量僅包含 Java heap；冷程序測量可能受已暖的 OS 檔案快取影響。模式順序會在第二個 JDK 反轉，但尚未跨多台機器或電源配置測試。

JMH 報告的誤差使用 99.9% 信賴區間；倍率為耗時點估計的比值。區間大或 fork 間差異大時，應增加測量時間／fork，不能只取最漂亮的數字。

對立即值融合另有專用整數標靶。先跑完一般矩陣，再建置與測量它；各次 run 會保存自己的 jar，避免後續建置覆寫證據。

```powershell
./scripts/build-benchmarks.ps1 -SelectionFile benchmark/immediate-methods.txt -Modes plain,native,vm,vm-nofold
./scripts/run-benchmarks.ps1 -Profile Full -SkipBuild -Modes plain,native,vm,vm-nofold -Include 'bench.ImmediateBenchmark.*' -VerificationMain bench.ImmediateVerify -VerificationCases 1024 -StartupMain bench.ImmediateStartup
```

可用 `./scripts/run-allocation-probes.ps1 -ResultDirectory <general-results-directory>` 補做原始 UTF-16 校驗及同執行緒配置量檢查。這是診斷測試，不將其耗時當成 JMH 基準。Java 8 的部分 JMH 配置量若與此讀值及 GC 次數矛盾，報告會標示不採用。

2026-10-13 的測試另確認 Native VM 的 `MethodHandle.invoke` 路徑會經 JNI 拋出 `UnsupportedOperationException`。
對該模式只能使用以下受支援的算術、陣列及例外子集；全功能模式的錯誤會保留，不能把這個子集的成功解讀為全部功能已通過。

```powershell
./scripts/build-benchmarks.ps1
./scripts/run-benchmarks.ps1 -Profile Full -SkipBuild -Modes plain,vm,vm-native -Include 'bench.NativeArithmeticBenchmark.(tiny|loop|array|exceptions)' -VerificationMain bench.NativeArithmeticVerify -VerificationCases 4096
```

需要延長暖機時可加 `-WarmupIterations 5 -IterationTime 1s`。`scripts/repeat-vm-loop.ps1` 可以用既有 run 的保存 jar 重測算術迴圈，避免把重新生成的程式混入同一次比較。

參考：[OpenJDK JMH](https://github.com/openjdk/jmh)、[Zig 官方下載索引](https://ziglang.org/download/index.json)。
