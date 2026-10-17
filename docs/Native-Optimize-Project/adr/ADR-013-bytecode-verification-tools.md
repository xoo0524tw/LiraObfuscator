# ADR-013：原始 bytecode 驗證工具

> 本 ADR 保留決策與當時驗證依據；目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準，不將歷史狀態作現行待辦。

日期：2026-10-14。狀態：採用；工具只在 JDK 17+ 的 converter／測試 agent 使用，不注入正式 Java 8 loader／VM runtime。

原始 bytecode 在 Code 移除前，先由隔離 URLClassLoader 以 initialize=false 載入並觸發 JVM linkage／verification，再以 ASM Analyzer／BasicVerifier 核對 stack／locals 及控制流。這補強既有 serializer 只看 opcodes／宣告容量的風險；缺外部依賴必須透過 `--classpath` 補齊，不能當成合法 capability reject。

固定 ASM 9.8，來源為 Maven Central 的 `org.ow2.asm`（[官方專案](https://asm.ow2.io/)、[analysis API](https://asm.ow2.io/javadoc/org/objectweb/asm/tree/analysis/package-summary.html)）。依賴經 Gradle 固定版本、併入 standalone tool；建置 metadata 記錄來源檔與依賴 hashes。這是 Java bytecode 驗證工具，沒有提供原生反組譯、final DLL 保護強度或 decoder resistance 的證據。

| 依賴 | SHA-256 |
| --- | --- |
| `asm-9.8.jar` | `876eab6a83daecad5ca67eb9fcabb063c97b5aeb8cf1fca7a989ecde17522051` |
| `asm-analysis-9.8.jar` | `e640732fbcd3c6271925a504f125e38384688f4dfbbf92c8622dfcee0d09edb9` |
| `asm-tree-9.8.jar` | `14b7880cb7c85eed101e2710432fc3ffb83275532a6a894dc4c4095d49ad59f1` |

43 個 contract／malformed body 反例在正常 check 執行，覆蓋 underflow、假 maxStack、越界 locals、錯誤 operand kind、branch／handler；不把它們當成任意 JNI／binary tamper 的全面安全證明。詳細 source、tool identity 與範圍見 [歷史交付摘要](../P0-P1-REVIEW-ARCHIVE.md)。
