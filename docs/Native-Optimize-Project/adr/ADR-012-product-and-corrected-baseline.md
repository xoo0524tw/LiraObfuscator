# 真實產品輸入、敏感政策與新基線

> 本 ADR 保留決策與當時驗證依據；目前進度、工具身分及仍需處理的工作以 [PROGRESS](../PROGRESS.md) 為準，不將歷史狀態作現行待辦。

> 2026-10-15：本 ADR 末段的新基線／產品證據取代前文當前分母與 pending 狀態；10/14 的原始觀察與工具身份保留。

本 ADR 取代 ADR-001 的「只有八個合成 kernel 代理產品」部分；保留 ADR-001 與 2026-10-13 的原始數字、標籤及當時未重測的紀錄。效能設計目標與 release／防護門檻分開，不因建立新基線就宣稱提升或符合強防護。

Tenacity 來源為 `b72f8d6ed33ee822c105d9767ba47350ef3cf251`，原 checkout 的未追蹤文件與 run 資料保留。測試使用 Git archive 的隔離快照及原本的 Java 8 相容 Via* libs，Maven 3.9.16／JDK 8u504 編譯，JDK 17.0.20.1 執行 Facet。plain 與 Facet 建置的 plain JAR 各 entry 完全相同。Facet input、mapping、選取、設定、依賴與新工具均凍結並逐檔記 hash。

既有 VM 六項維持 SecureNames key／putLong／get、Tenacity.getVersion、SilentRotationController.update、ProtectedLaunch.downloadDiscordImages；Native 兩項維持 SecureNames.keyPartA／keyPartB。ProtectedLaunch.start 是正常 Minecraft 啟動入口與額外 strict probe，不加入正式 release 選取。八項身份與完整 descriptor 可由產品 manifest／選取檔還原，不降低產品 CI 門檻。

SecureNames 五項 key chain 為敏感候選，critical candidate 固定要求 native-vm。實際產品負例已確認：即使五項都轉成 Java VM，也因最低要求不符而拒絕，舊 output hash 保持不變。legacy-validation 用於本輪差分，不是 critical 的替代品。

plain、Facet-only、Facet＋VM、Facet＋Native、Facet＋VM＋Native 使用同一 frozen input／dependency classpath。五模式各在 fresh JVM／sanitized gameDir 正常由 Minecraft Main 啟動；觀察到 ProtectedLaunch.start 正常返回及 CustomMainMenu.drawScreen 正常返回。observer 只插入進出紀錄，不替換被保護方法。視覺畫面、世界／旋轉與 Discord 正向外部資料仍分開列 pending。start 的兩個整方法 probe 均精確拒絕 invokedynamic，不能把啟動成功稱為 start 已保護。

產品啟動觀察包含 instrumentation，OS cache 未控制；只能用於初始成本拆分與預算討論，不是無觀察器的延遲驗收，也不是純 VM 演算法測量。DLL 載入、bootstrap 與主選單階段另列。SecureNames 內容與 key 值不輸出到報告。

新的 general 56 點與 immediate 10 點已完成。兩組均為 Full、Java 8／17、3 forks、5 warmup＋5 measurement、500 ms、256 MiB heap、Serial GC、Zig 0.15.2／C O1；同一 Ryzen 7 7735HS／Windows 11 主機、Silent 電源 GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3`，前後 Kaspersky／Defender productState 為 266240／393472。未修改防毒／電源；具體排除表未獨立查詢，不能宣稱已固定所有背景因素。原始逐 fork／iteration、控制快照、固定 JAR 與 typed／UTF-16／allocation crosscheck 皆保存。

General source 為 `b5f5872`，immediate source 為 `d2f4ea1`，開始時兩者 Git diff 均空。測量工具由乾淨 `51ac0eb` 建置，SHA-256 `fc36978f9ec70ea1d48288d37260a6bf393f9d983d6c3302ad6971e134066c5b`。post-measurement allocation helper 修正只改測試參數，沒有重建測量 JAR。current tool `ab2adc65…` 與測量工具只有 build-provenance.json 不同；性能數字仍只歸屬原 frozen artifacts，不改標到另一份二進位。

微方法分母改用本輪資料。Java 17 tiny 的 plain／legacy Native／Java VM／partial vm-native 為 2.465／286.163／175.510／1945.858 ns；Java 8 為 4.762／272.796／280.475／1886.100 ns。完整誤差與工作負載見 [general 報告](../../../benchmark/results/2026-10-14/general/report.md) 及 [immediate 報告](../../../benchmark/results/2026-10-14/immediate/report.md)。20 個 allocation 讀值與同執行緒計數器衝突，報告已標為不採用，不能宣稱零配置。

15 ns 直接 Native／25 ns 原生 VM 仍是未達成的設計目標；不能拿目前 JNI opcode interpreter 的數字當成直接機器碼或 P7 新 ISA，也不跨 2026-10-13 的不同環境計算改善率。後續 P2／P5 的 20% 目標用本輪相應模式／工作負載作固定分母，仍遵守原 roadmap 的驗收規則。

產品初始工程預算固定為 fresh-process 主選單 30 s、ProtectedLaunch.start 3 s、NativeLoader.load0 100 ms。此分配由實際 plain 啟動約 17.838 s／bootstrap 1.577 s 加上餘裕建立，作後續測試的設計上界；單次、帶 observer、未控制 OS cache 的觀察不能證明 p95／p99 已達標。五模式觀察 wall 為 13.367～18.179 s，bootstrap 1.200～1.577 s，兩個 Native 模式 load0 為 7.529／9.956 ms。這些區間可能重疊，不相加為總耗時。SilentRotation.update 的遊戲輸入與呼叫頻率尚未驗收，先保留每 tick 一次、50 μs 的工程分配假設（50 ms tick 的 0.1%），不稱為實測 SLO；P10 用真實分布再定。

P0 的資料、重建與新基線缺口已補齊。P1 的剩餘驗收仍見 [歷史交付摘要](../P0-P1-REVIEW-ARCHIVE.md)；baseline 完成不等於 performance／protection／promotion passed。


## 2026-10-15 新基線與產品補驗

General 56 點、Immediate 10 點均完成 Full JMH：Java 8／17、3 forks、每 fork 5 輪暖機＋5 輪測量、每輪 1 s、單執行緒、256 MiB／Serial GC、Zig 0.15.2／C O1、seed 20261012。原始資料皆通過 3×5 結構核對；每模式／JDK 另有 10 個 fresh JVM，兩套共 180 個啟動觀察。typed／raw UTF-16 比對與同執行緒配置探針完成，20 個 allocation 值（General 17、Immediate 3）因矛盾標為不採用，原值保留。

General source 為乾淨 `b03e918`，Immediate 為乾淨 `4980ff7`；兩者使用同一 canonical tool。General 預備 plain JAR 與最終重建 payload 的完整 JAR hash 不同，但 6 個 ZIP entry bytes 完全相同，獨立比較見 `general-payload-equivalence-20261015.json`，沒有改標成相同 JAR。凍結後各 fork 只讀結果目錄的 artifacts；後續重建 variants 不影響已測產物。

同一 Ryzen 7 7735HS／Windows 主機，前後 Kaspersky／Defender productState 為 266240／393472，Silent 電源 GUID `64a64f24-65b9-4b56-befd-5ec1eaced9b3`。未修改設定，具體防毒排除表未獨立查詢；計時期間沒有其他本輪驗證、遊戲或 C 編譯。完整 control snapshots、環境與 artifact hash 皆保留。

Java 17 tiny 的 plain／Native／VM／partial vm-native 為 2.071／248.572／152.515／3250.672 ns；Java 8 為 3.529／272.777／267.933／4226.577 ns。逐 fork 與信賴區間見 [General](../../../benchmark/results/2026-10-15/general/report.md)／[Immediate](../../../benchmark/results/2026-10-15/immediate/report.md)。部分區間較寬，不以本次點估計宣稱穩定改善或作單項成本歸因。

本輪 supersedes 10/14 作後續相同 JDK／模式／工作負載的基線分母，不跨不同環境直接計算版本收益。15 ns 直接 Native／25 ns 原生 VM 仍未達成；P2／P5 的效能門檻、P7 防護與 P10 promotion 分開驗收。產品初始工程預算維持主選單 30 s、bootstrap 3 s、Native load 100 ms、rotation 每 tick 一次 50 μs；本次 rotation 語意已驗，50 μs 仍不是實測 SLO。



`product-menu-0eae4fa-20261015` 另測 fresh-process 主選單成本，與世界場景總耗時分開：

| 模式 | 觀察程序秒 | bootstrap ms | Native load ms |
| --- | --- | --- | --- |
| plain | 15.359 | 1542.683 | — |
| facet-only | 14.149 | 1044.866 | — |
| facet-vm | 13.157 | 1133.756 | — |
| facet-native | 13.353 | 1073.940 | 8.228 |
| facet-vm-native | 13.953 | 1160.881 | 8.225 |

每模式一個新 JVM，含 observer、polling／終止成本，OS cache 未控制；到 draw 返回後由 harness 結束程序，不作完整關閉流程或啟動 p95／p99 驗收。各區間可能重疊，不相加為總耗時。

五模式實際 world／rotation／listener／config、Discord 正向與 error branches 及十張 framebuffer 已補驗；相關選取語意 completed。完整 KillAura／外部 Via server／跨主機及無 observer 的 SLO 留 P10，未擴張本輪範圍。完整身份與原始資料見 [歷史交付摘要](../P0-P1-REVIEW-ARCHIVE.md)。
