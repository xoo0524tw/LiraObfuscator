# Lira 位元組碼混淆 Pass 手冊

> 本手冊涵蓋前端位元組碼變換（套件根目錄 `src/main/java/net/allenpixel/obfuscator/core/`）。Pass 排程位於 `engine/ObfuscationEngine.java`，順序為：
> `renameClasses` → `renameMethods` → `renameFields` → `obfuscateFlowAndExceptions` → `encryptStrings` → `encryptLongConstants` → `encryptIntegerConstants` → `obfuscateReferences` → `obfuscateMethodParameters` → `processLocalVariables` → `computeStackMapFrames` → `updatePreverification`。

## 1. 改名（Rename）

- **實作**：`obfuscator/rename/`（`ClassNameGenerator`、`MethodNameAssigner`、`FieldNameAssigner`、`PackageNameGenerator`、`ClassRenameClashChecker`）。
- **行為**：依序產生短名稱並同步重寫常數池與所有引用；支援 overload 同名合併、`aggressiveMethodRenaming`、`hideFieldNames`、`hideStaticMethodNames`。
- **常用參數**：`newNamesPrefix`、`newNameCharacters`、`newClassNameFile`、`mixedCaseClassNames`、`uniqueClassNames`、`uniqueMethodNames`、`collapsePackagesWithDefault`、`makeClassesPublic`、`legalIdentifiers`。
- **相容性保護**：`keepGenericsInfo`、`keepInnerClassInfo`、`existingSerializedClasses`、`fixedClasses`。
- **反射安全網**：`obfuscator/reflection/AutoReflectionHandler` 會掃描傳入 `Class.forName` / `getMethod` 等 API 的字串常數，自動同步名稱或產生雜湊查找樁（`autoReflectionHandling=auto`）。

## 2. 控制流混淆（Flow）

- **實作**：`obfuscator/flow/FlowObfuscationManager`、`OpaquePredicateField`；位元組碼變換位於 `classfile/insn/MethodBytecode.planFlowObfuscationJumps`。
- **行為**：重建基本區塊控制流圖，插入由不透明述詞欄位驅動的假分支、迴圈回跳與假無條件跳轉；高強度等級會進一步切分多後繼基本區塊。
- **強度等級**（`obfuscateFlow`）：`none` < `light` < `normal` < `aggressive` < `extraAggressive`。
- **細粒度控制**：支援腳本語句 `obfuscateFlowExclude` / `obfuscateFlowUnexclude`，以及註解 `net.allenpixel.obfuscator.annotation.LiraClassLevel` / `LiraMethodLevel` 搭配 `FlowObfuscationPolicy`。
- **已知限制**：對缺乏現代 `StackMapTable` 的極舊位元組碼使用 `normal` 以上等級時，可能觸發流程分析堆疊型別合併異常，建議優先針對 Java 7+ 位元組碼或在舊位元組碼上使用 `light`。

## 3. 例外混淆（Exception）

- **實作**：`obfuscator/exceptions/ExceptionObfuscator`。
- **行為**：合併重疊的 `catch` 型別為共同父類別、產生靜態 rethrow 輔助方法；`heavy` 等級會額外包裹合成的 `try/catch` 結構。
- **參數與註解**：`exceptionObfuscation=none|light|heavy`，並可搭配 `ExceptionObfuscationPolicy` 進行類別／方法級覆寫。

## 4. 字串加密（String Encryption）

- **實作**：`obfuscator/string/StringEncryptor`、`StringEncryptionTechnique`。
- **技術組合**：包含區域／欄位位元運算解密陣列、獨立解密輔助方法、標籤跳轉解密、查表／DES 解密與 `invokedynamic` 引導解密；引擎會依設定自動選擇與疊加。
- **參數**：`encryptStringLiterals=none|normal`，搭配 `stringEncryptionExclude` / `stringEncryptionUnexclude`。

## 5. 整數與長整數常數加密（Constants）

- **實作**：`obfuscator/constants/IntegerConstantEncryptor`、`LongConstantEncryptor`。
- **行為**：將 `int` / `long` 常數（含 `switch` 跳轉索引）替換為加密形式，於執行期經由 XOR、查表陣列、DES 或 `invokedynamic` 還原。
- **參數**：`encryptIntegerConstants`、`encryptLongConstants`（`none` / `normal`）與各自 Exclude 語句。

## 6. 參考混淆（References）

- **實作**：`obfuscator/references/ReferenceObfuscator`、`LookupClassFactory`、`SyntheticClassFactory`。
- **行為**：將欄位、方法與類別引用隱藏至自動生成的查表與合成類別中，並將呼叫點改寫為 `invokedynamic` 間接分派。
- **參數**：`obfuscateReferences`、`obfuscateReferenceStructures` 與對應 Include／Exclude 語句。

## 7. 方法參數混淆（Method Parameters）

- **實作**：`obfuscator/parameters/MethodParameterChanger`、`MethodParameterObfuscator`。
- **行為**：重排方法參數並注入帶金鑰的額外參數，同步改寫所有呼叫點。
- **參數**：`methodParameterChanges=none|normal|random|flowObfuscate`、`obfuscateParameters=none|normal` 與對應 Include／Exclude 語句。

## 8. 程式碼修剪（Trim）

- **實作**：`obfuscator/trim/TrimProcessor`、`RemoveMethodCallsHandler`；死碼清除位於 `CodeAttributeBody.removeDeadInstructions`。
- **行為**：執行全類別庫可達性分析，刪除未被引用的類別、方法與欄位；內建序列化與 RMI 保護規則。
- **參數**：`trim`、`trimExclude` / `trimUnexclude`、`removeMethodCalls`，以及 `deleteSourceFileAttributes`、`deleteAnnotationAttributes`、`deleteDeprecatedAttributes` 等屬性清除選項。

## 9. 除錯資訊與變更對照表

- **除錯屬性**：`lineNumbers`、`localVariables`、`methodParameters` 均支援 `keep` / `delete` / `scramble`。
- **增量混淆**：透過 `changeLogFileOut` 輸出變更對照表，後續建置以 `changeLogFileIn` 讀回即可保持既有改名穩定（可搭配 `deriveGroupingsFromInputChangeLog`）。
- **工具整合**：內建 `LiraStackTraceTranslate`（堆疊還原）與 `LiraProGuardTranslate`（ProGuard mapping 互轉與設定轉譯）。

## 10. 新增 Pass 與後處理協作建議

- **前端新 Pass 插入點**：放在 `ObfuscationEngine` 排程尾端，且**必須位於 `computeStackMapFrames` 之前**（或於 Pass 內自行維護 StackMapTable）。建議直接操作 `classfile/insn` 指令模型與 `BasicBlock` / `MethodFlowAnalyzer`。
- **與 VM／Native 保護疊加**：建議先執行前端改名與常規混淆並輸出 `changeLogFileOut`，再將產出的 JAR 與對照表交由 `protect` 子命令執行 VM 虛擬化與 Native 保護，確保 JNI 註冊與方法選取使用最終改名後的符號。
