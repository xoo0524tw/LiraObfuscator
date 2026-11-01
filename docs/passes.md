# Lira 混淆 Pass 手冊

> 路徑以 `src/main/java/net/allenpixel/obfuscator/core/` 為根。排程位置:`engine/ObfuscationEngine.java`(`renameClasses` / `renameMethods` / `renameFields` / `obfuscateFlowAndExceptions` / `encryptStrings` / `encryptLongConstants` / `encryptIntegerConstants` / `obfuscateReferences` / `obfuscateMethodParameters` / `processLocalVariables` / `computeStackMapFrames` / `updatePreverification`)。

## 1. 改名(Rename)

- 實作:`obfuscator/rename/`(`ClassNameGenerator`、`MethodNameAssigner`、`FieldNameAssigner`、`PackageNameGenerator`、衝突檢查 `ClassRenameClashChecker`)。
- 行為:依序產生 a,b,c… 名稱重寫常數池與所有引用。同名合併 overloads、`aggressiveMethodRenaming` 更激進、`hideFieldNames`/`hideStaticMethodNames` 用極小名稱池。
- 常用參數:`newNamesPrefix`、`newNameCharacters`、`newClassNameFile` 等名稱來源、`mixedCaseClassNames`、`uniqueClassNames/MethodNames`、`collapsePackagesWithDefault`(套件攤平)、`makeClassesPublic`、`legalIdentifiers`。
- 相容開關:`keepGenericsInfo`、`keepInnerClassInfo`、`existingSerializedClasses`(序列化過的類別不改名)、`fixedClasses`(完全不改)。
- 安全網:`obfuscator/reflection/AutoReflectionHandler` 會掃描字串常量中餵給 `Class.forName`/`getMethod` 的名稱,保持一致或生成 hash 查找樁(`autoReflectionHandling=auto`,搭配 `autoReflectionPackage/Hash`)。

## 2. 流程混淆(Flow)

- 實作:`obfuscator/flow/FlowObfuscationManager`、`OpaquePredicateField`;位元組碼層在 `classfile/insn/MethodBytecode.planFlowObfuscationJumps`(約 6100 行起)。
- 行為:重建基本區塊圖 → 插入「不透明述詞」驅動的假分支(述詞欄位藏在同類或 `groupings` 指定的跨套件類別,由 static initializer 初始化)→ 迴圈回跳、假無條件跳轉、高強度時切分所有多重後繼區塊。
- 等級(`obfuscateFlow`):`none` < `light`(只插 goto)< `normal`(自然迴圈變形)< `aggressive` < `extraAggressive`。
- **已移除原版限制**:原版每類只挑最大的幾個方法處理(git 歷史 "remove flow limit",`ProgramClass.obfuscateFlow` 內兩處上限已改為無限)。
- 已知問題:normal 級在無 stack map frames 的古董位元組碼上會誤報 stack mismatch(見 dev-guide)。
- 排除:`obfuscateFlowExclude/Unexclude`;註解 `net.allenpixel.obfuscator.annotation.ZKMClassLevel/ZKMMethodLevel`(保留原名)可對個別類別/方法指定 FlowObfuscationPolicy / ExceptionObfuscationPolicy。

## 3. 例外混淆(Exception)

- 實作:`obfuscator/exceptions/ExceptionObfuscator`。
- 行為:重疊的 catch 區塊型別合併成共同父類,處理流程導向生成的靜態 helper rethrow;`heavy` 額外包合成 try/catch。等級:`exceptionObfuscation=none|light|heavy`。

## 4. 字串加密(String Encryption)

- 實作:`obfuscator/string/StringEncryptor`(約 3000 行)、技術枚舉 `StringEncryptionTechnique`。
- 技術:LOCAL/FIELD_ARRAY_AND_INDEX(位元運算解密陣列)、SEPARATE_METHODS(生成解密 helper)、LABEL_JUMP、LOOKUP_METHOD_AND_INDEX(+DES 變體,真的用 javax.crypto DES)、INDY_ENTRY_AND_INDEX(invokedynamic 引導方法隱藏)。引擎依強度自動選擇與疊加。
- 參數:`encryptStringLiterals=none|normal`;排除:`stringEncryptionExclude/Unexclude`。

## 5. 常數加密(Integer/Long)

- 實作:`obfuscator/constants/IntegerConstantEncryptor`、`LongConstantEncryptor`。
- 行為:把 int/long 常量(含 switch 索引)換成加密值,執行期用 XOR/查找陣列/DES/indy 還原。
- 參數:`encryptIntegerConstants`、`encryptLongConstants`(none/normal)+ 各自 Exclude。

## 6. 參考混淆(References)— 最重的變換之一

- 實作:`obfuscator/references/ReferenceObfuscator`、`LookupClassFactory`、`SyntheticClassFactory`。
- 行為:把欄位/方法/類別引用藏進自動生成的查表類別與加密常量結構,呼叫點改經 `invokedynamic` 間接層。
- 參數:`obfuscateReferences`、`obfuscateReferenceStructures` + Include/Exclude。

## 7. 參數混淆(Method Parameters)

- 實作:`obfuscator/parameters/MethodParameterChanger`、`MethodParameterObfuscator`。
- 行為:改寫方法簽名——重排參數、塞入帶 key 的假參數,呼叫點同步改寫。
- 參數:`methodParameterChanges=none|normal|random|flowObfuscate`、`obfuscateParameters=none|normal` + Include/Exclude。

## 8. 修剪(Trim)

- 實作:`obfuscator/trim/TrimProcessor`、`RemoveMethodCallsHandler`;不可達位元組碼刪除在 `CodeAttributeBody.removeDeadInstructions`。
- 行為:全類別庫可達性分析,刪除未引用的類別/方法/欄位;內建 RMI/序列化/MIDlet 保護名單。
- 參數:`trim`、`trimExclude/Unexclude`、`removeMethodCalls`(砍日誌呼叫用)、各種 `delete*Attributes`(source/annotation/deprecated/unknown/exception…)。

## 9. 除錯資訊與對照表

- `lineNumbers=keep|delete|scramble`(打亂仍可翻譯,對照表會記錄重映射)、`localVariables`、`methodParameters` 同型參數。
- 對照表:`changeLogFileOut` 輸出;`changeLogFileIn` 餵入舊表做**增量混淆**(名稱保持穩定);`deriveGroupingsFromInputChangeLog` 沿用舊的分組。
- 工具:stack trace 翻譯(`LiraStackTraceTranslate` + `core/changelog/StackTraceTranslator`)、ProGuard mapping 互轉與 ProGuard 設定檔轉 Lira 腳本(`LiraProGuardTranslate`、`core/proguard/`)。

## 10. 新增 Pass 的插入點

- 標準插入點:`ObfuscationEngine` 的 pass 序列尾端,且**必須在 `computeStackMapFrames` 之前**(或 pass 內自行重算);行號處理之類的後處理順序也要一起考量。
- 位元組碼操作建議走 `classfile/insn` 的指令物件模型(有現成 `BasicBlock`、`MethodFlowAnalyzer` 資料流分析),不要直接改位元組陣列。
- 排除機制比照現有 pass 做 `xxxExclude/Unexclude` 語句:改 `core/script/parser/`(JavaCC 語法 + `ast/` 節點)+ `core/config/ObfuscateOptions`。
- JNIC 式 native 化建議做成**獨立後處理工具**(吃 lira 輸出 jar),耦合最低;VM 虛擬化則適合做為 pass 整合(詳見 roadmap.md)。
