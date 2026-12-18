# Lira Bytecode Obfuscation Passes

> All frontend passes reside under `src/main/java/net/allenpixel/obfuscator/core/` and are scheduled in `engine/ObfuscationEngine.java` in the following order:
> `renameClasses` → `renameMethods` → `renameFields` → `obfuscateFlowAndExceptions` → `encryptStrings` → `encryptLongConstants` → `encryptIntegerConstants` → `obfuscateReferences` → `obfuscateMethodParameters` → `processLocalVariables` → `computeStackMapFrames` → `updatePreverification`.

## 1. Renaming

- **Implementation**: `obfuscator/rename/` (`ClassNameGenerator`, `MethodNameAssigner`, `FieldNameAssigner`, `PackageNameGenerator`, `ClassRenameClashChecker`).
- **Behavior**: Assigns compact identifiers and rewrites constant pools and all references; supports overload merging, `aggressiveMethodRenaming`, `hideFieldNames`, and `hideStaticMethodNames`.
- **Common Options**: `newNamesPrefix`, `newNameCharacters`, `newClassNameFile`, `mixedCaseClassNames`, `uniqueClassNames`, `uniqueMethodNames`, `collapsePackagesWithDefault`, `makeClassesPublic`, `legalIdentifiers`.
- **Compatibility Guards**: `keepGenericsInfo`, `keepInnerClassInfo`, `existingSerializedClasses`, `fixedClasses`.
- **Reflection Support**: `obfuscator/reflection/AutoReflectionHandler` scans string constants passed to reflection APIs (`Class.forName`, `getMethod`, etc.) to keep names synchronized or emit hash-based lookup stubs (`autoReflectionHandling=auto`).

## 2. Control-Flow Obfuscation

- **Implementation**: `obfuscator/flow/FlowObfuscationManager`, `OpaquePredicateField`, and `classfile/insn/MethodBytecode.planFlowObfuscationJumps`.
- **Behavior**: Reconstructs basic-block control-flow graphs and injects opaque-predicate branches, synthetic loop back-edges, and unconditional jump indirection; higher levels split multi-successor blocks further.
- **Levels** (`obfuscateFlow`): `none` < `light` < `normal` < `aggressive` < `extraAggressive`.
- **Fine-Grained Control**: Script directives `obfuscateFlowExclude` / `obfuscateFlowUnexclude` and annotations `net.allenpixel.obfuscator.annotation.LiraClassLevel` / `LiraMethodLevel` with `FlowObfuscationPolicy`.
- **Known Limitation**: Applying `normal` or higher to legacy bytecode lacking modern `StackMapTable` frames may trigger a stack-type merge mismatch in the flow analyzer; prefer Java 7+ bytecode or `light` for legacy inputs.

## 3. Exception Obfuscation

- **Implementation**: `obfuscator/exceptions/ExceptionObfuscator`.
- **Behavior**: Merges overlapping `catch` types to a common supertype and introduces static rethrow helpers; `heavy` wraps additional synthetic `try/catch` regions.
- **Configuration**: `exceptionObfuscation=none|light|heavy`, with per-class/method overrides via `ExceptionObfuscationPolicy`.

## 4. String Encryption

- **Implementation**: `obfuscator/string/StringEncryptor` and `StringEncryptionTechnique`.
- **Techniques**: Local/field bit-manipulation arrays, dedicated decryption helpers, label-jump decoders, lookup/DES decryption, and `invokedynamic` bootstrap decoders selected and layered automatically.
- **Configuration**: `encryptStringLiterals=none|normal` with `stringEncryptionExclude` / `stringEncryptionUnexclude`.

## 5. Integer and Long Constant Encryption

- **Implementation**: `obfuscator/constants/IntegerConstantEncryptor`, `LongConstantEncryptor`.
- **Behavior**: Replaces `int` and `long` constants (including `switch` dispatch keys) with encrypted forms decoded at runtime via XOR, lookup arrays, DES, or `invokedynamic`.
- **Configuration**: `encryptIntegerConstants` and `encryptLongConstants` (`none` / `normal`) with dedicated exclude rules.

## 6. Reference Obfuscation

- **Implementation**: `obfuscator/references/ReferenceObfuscator`, `LookupClassFactory`, `SyntheticClassFactory`.
- **Behavior**: Hides field, method, and class references inside generated lookup and synthetic classes and rewrites call sites to `invokedynamic` indirection.
- **Configuration**: `obfuscateReferences` and `obfuscateReferenceStructures` with include/exclude rules.

## 7. Method Parameter Obfuscation

- **Implementation**: `obfuscator/parameters/MethodParameterChanger`, `MethodParameterObfuscator`.
- **Behavior**: Reorders parameters and injects keyed synthetic parameters while updating all call sites consistently.
- **Configuration**: `methodParameterChanges=none|normal|random|flowObfuscate` and `obfuscateParameters=none|normal` with include/exclude rules.

## 8. Trimming

- **Implementation**: `obfuscator/trim/TrimProcessor`, `RemoveMethodCallsHandler`, and `CodeAttributeBody.removeDeadInstructions`.
- **Behavior**: Performs whole-repository reachability analysis to remove unused classes, methods, and fields while preserving serialization and RMI entry points.
- **Configuration**: `trim`, `trimExclude` / `trimUnexclude`, `removeMethodCalls`, and `delete*Attributes` options (`deleteSourceFileAttributes`, `deleteAnnotationAttributes`, `deleteDeprecatedAttributes`, etc.).

## 9. Debug Attributes and Change Logs

- **Debug Metadata**: `lineNumbers`, `localVariables`, and `methodParameters` each support `keep`, `delete`, or `scramble`.
- **Incremental Obfuscation**: Write mappings with `changeLogFileOut` and feed them back with `changeLogFileIn` (optionally with `deriveGroupingsFromInputChangeLog`) to preserve stable symbol names across builds.
- **Utilities**: `LiraStackTraceTranslate` for stack-trace restoration and `LiraProGuardTranslate` for ProGuard mapping and configuration conversion.

## 10. Extension Points and Pipeline Ordering

- **Adding a Frontend Pass**: Insert new passes at the end of `ObfuscationEngine` **before `computeStackMapFrames`** (or recompute frames within the pass). Operate on the `classfile/insn` instruction model using `BasicBlock` and `MethodFlowAnalyzer`.
- **Composing with VM / Native Protection**: Run frontend renaming and standard obfuscation first with `changeLogFileOut`, then pass the resulting JAR and change log into `lira.jar protect` so VM and JNI native registration bind against the final renamed symbols.
