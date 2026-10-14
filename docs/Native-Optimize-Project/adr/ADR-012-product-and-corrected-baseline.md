# 真實產品輸入、敏感政策與新基線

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

P0 的資料、重建與新基線缺口已補齊。P1 的剩餘驗收仍見 [收尾結果](../CLOSEOUT-RESULTS-2026-10-14.md)；baseline 完成不等於 performance／protection／promotion passed。
