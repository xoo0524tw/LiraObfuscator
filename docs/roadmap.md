# Facet Roadmap

## 近期(修復與清掃)

1. **修 flow=normal 的 stack mismatch bug**:重現方式見 dev-guide(SnakeGame.jar + obfuscateFlow=normal)。方向:檢查 `classfile/insn/MethodBytecode.planFlowObfuscationJumps` 與 `MethodFlowAnalyzer` 在「無 stack map frames 的舊位元組碼 + 迴圈變形」路徑上的型別合併邏輯;可能是反編譯重建時的細微錯誤。修好前,Tenacity 先用 light 級驗證。
2. **trim 的 javax.* 雜訊**:提供 repo 內建的 `-de` 預設排除檔(刪掉 JavaEE 註解相關規則)或在 JDK11+ 時跳過這些規則。
3. **清掃**:刪根目錄舊日誌(ZKM_log.txt 等)、移除 build.gradle 尾端 entry-times.tsv 時間戳步驟、決定 demo/ 是否保留原名。
4. **把 smoke.facet 升級為正式測試**:加入 none/light/normal 三級跑法與輸出 jar 的基本驗證(可載入、manifest 保留)。

## 對 Tenacity 上線

1. 先 `obfuscateFlow=light + encryptStringLiterals=normal + lineNumbers=delete` 跑通、可啟動。
2. 盤點反射/序列化/資源路徑接觸面 → `exclude` 或 `autoReflectionHandling=auto`。
3. 逐級加強(normal/aggressive、字串加密升級、參考混淆),每級都做啟動+功能煙霧測試。
4. 建立增量混淆流程(保存 changelog,`changeLogFileIn` 餵回),讓多次混淆的名稱穩定。

## 新保護功能(下一階段)

> **JNIC 式 native 化的詳細實作計畫已完成**:見 [docs/jnic-plan.md](jnic-plan.md)(2026-09-28,基於 OpenPhantomShield 與 kboxObfuscator 原始碼研究;結論:採「序列化位元組碼 + 共用 C 直譯器」路線,分 4 階段)。以下為原草案摘要。

### JNIC 式 native 化(方法體 → native)
- 形態:**獨立後處理工具**(吃 facet 輸出的 jar),與主混淆器解耦。
- 流程:選方法(排除反射/序列化/JNI 觸點)→ 抽方法體 → 轉譯 C/C++ → 原方法改 `native` 宣告 → 注入動態庫載入器與註冊邏輯 → 打包 so/dll。
- 注意:與 flow/exception 混淆的相容性(先 facet 混淆、後 native 化,或反之,需測試疊加順序)。

### VMProtect 式虛擬化(自訂 VM 直譯器)
- **詳細實作計畫已完成並定案**:見 [docs/vmplan.md](vmplan.md)(2026-09-28,基於 BytecodeVM 與 kbox VMP 原始碼研究;擁有者已定案:v1 直接上**暫存器機**、白名單+註解雙軌選取、VM 執行期 v1 純 Java、Java 8 相容、主保護授權驗證;分 4 階段)。以下為原草案摘要。
- 形態:做成 Facet 的 pass(優勢:可直接操作 `classfile/insn` 指令物件模型與現成的資料流分析)。
- 流程:選方法 → 把方法體編譯成自訂指令集(編碼+加密)→ 注入直譯器類別(每專案隨機指令編碼)→ 原方法體替換為分派呼叫。
- 插入點:`ObfuscationEngine` 序列尾端、`computeStackMapFrames` 之前;需自帶排除清單與強度參數(比照 `obfuscateFlow` 的 Exclude 語句)。

### 其他可考慮
- 資源字典化(字串集中加密表)與部分模擬(部分求值)式變換。
- 輸出確定性:`DETERMINISTIC_OUTPUT` 開關 + 固定時間戳,做可重現建置。

## 使用者提供的參考實作

> 待補:使用者另有已實作相關功能的專案包,取得路徑後分析其 JNIC/VM 實作,評估移植或整合方式,並更新本文件。
