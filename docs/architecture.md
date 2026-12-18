# Lira Architecture Overview

LiraObfuscator (**Lira**) packages its bytecode obfuscation frontend, register-based VM protector, and JNI native protector into a single executable artifact (`build/libs/lira.jar`) under the `net.allenpixel.obfuscator` package root.

## 1. Entry Points and Dispatch Chain

```text
java -jar lira.jar
  ├─ [no args / script path / frontend]
  │    └─ net.allenpixel.obfuscator.Lira
  │         └─ net.allenpixel.obfuscator.core.Engine        (Frontend: GUI & CLI script engine)
  └─ [protect ...]
       └─ net.allenpixel.obfuscator.nativetool.Main         (Post-processing: VM & Native protector)
```

Supported interfaces:
- **GUI**: Launched with no arguments (`core/ui/`), providing Swing wizards, class browsers, and mapping utilities.
- **CLI (Frontend Script)**: Runs `Engine.executeScript` with flags including `-p` (parse only), `-v` (verbose), `-l`/`-tl` (log files), `-de`/`-dte`/`-dpe`/`-dpo` (default exclusion files), and `-dd` (default directory).
- **CLI (Protection Pipeline)**: Invoked via the `protect` subcommand or directly through `net.allenpixel.obfuscator.nativetool.Main` to apply VM virtualization, native protection, or both in sequence.
- **Programmatic & Build Integration**: Exposes Ant tasks (`net.allenpixel.obfuscator.LiraTask`, `LiraPGTask`) and an embedded Java API (`core/engine/LiraApiBase`), plus ProGuard configuration translation.

## 2. Module and Package Layout

### 2.1 Bytecode Obfuscation Frontend (`net.allenpixel.obfuscator.core.*`, Java 17)

| Package | Responsibility | Key Classes |
|---------|----------------|-------------|
| `core.classfile` | Self-contained classfile model | `ClassFileBase`, `ProgramClass`, `MethodInfo`, `FieldInfo`, `constpool/`, `attribute/` |
| `core.classfile.insn` | Instruction IR and CFG analysis | `MethodBytecode`, `BasicBlock`, `MethodFlowAnalyzer` |
| `core.classfile.hierarchy` | Classpath and hierarchy resolution | `LiraClasspath` (JDK 9+ `jrt:/` aware), `ClassPathResolver`, `ClassRepository`, `ClassResolver` |
| `core.engine` | Orchestration and pass scheduling | `Engine`, `ObfuscationEngine`, `LiraApiBase` |
| `core.script` | Script preprocessing and parsing | `ScriptPreprocessor`, `LiraScriptParser`, `ast/` |
| `core.obfuscator.*` | Obfuscation and trimming passes | `rename/`, `flow/`, `string/`, `constants/`, `exceptions/`, `references/`, `parameters/`, `trim/`, `reflection/` |
| `core.archive` | Archive I/O and manifest handling | `ClassArchiveSaver`, `ManifestHandler` |
| `core.changelog` | Change logs and deobfuscation utilities | `ChangeLogWriter`, `StackTraceTranslator`, `LiraStackTraceTranslate`, `LiraProGuardTranslate` |
| `core.xml` | XML class reference rewriting | Updates references in `web.xml`, Spring, Hibernate, FXML, and similar descriptors |
| `core.ui` | Swing GUI | `LiraMainWindow`, wizards, dialogs |
| `core.config` | Option flags and intensity levels | `ObfuscateOptions`, `HiddenOptionFlags` |

### 2.2 VM and Native Protection Pipeline (Java 17 Host)

| Package | Responsibility | Key Classes |
|---------|----------------|-------------|
| `vmtool` | Bytecode lifting, custom ISA encoding, and stub emission | `Lifter`, `VmEncoder`, `VmRewriter`, `CodeRemapper`, `CodePoolGen`, `StubEmitter`, `TypedAdapterEmitter`, `BridgePlan` |
| `nativetool` | Protection orchestration, capability contracts, and native compilation | `Main`, `ProtectionProcessor`, `ProtectionRequest`, `ProtectionResult`, `Selection`, `CapabilityRejected` |

### 2.3 Injected Runtime and Annotations (Java 8 Compatible)

Compiled independently with `--release 8` so protected applications remain compatible with Java 8+ runtimes:

- `src/main/java/net/allenpixel/obfuscator/annotation/`: `@Virtualize`, `@DoNotVirtualize`, `@LiraClassLevel`, `@LiraMethodLevel`, `FlowObfuscationPolicy`, `ExceptionObfuscationPolicy`.
- `src/main/loaderjava/net/allenpixel/obfuscator/vmrt/`: Pure Java 8 register-based VM runtime (`VM`, `Frame`, `FrameArena`, `Frames`, `Isa`, `Pool`, `ProgramState`, `RuntimeAbi`, `SiteSpec`, `AdapterEntry`, `Context`).
- `src/main/loaderjava/net/allenpixel/obfuscator/nativeloader/`: Native library decryption, extraction, loading, and JNI registration (`NativeLoader`).

## 3. End-to-End Protection Pipeline

### Frontend Obfuscation Stage
1. Build `LiraClasspath` and `ClassRepository` to resolve target and library classes.
2. Expand `${property}` placeholders via `ScriptPreprocessor` and parse script statements.
3. `open`: Parse classes from input archives into mutable `ProgramClass` models.
4. `trim`: Run reachability analysis and strip unused classes, methods, and fields.
5. `obfuscate`: Execute passes in order: renaming (classes → methods → fields) → control-flow & exception obfuscation → string encryption → long/integer constant encryption → reference obfuscation → parameter obfuscation → debug attribute processing → `StackMapTable` recomputation → preverification.
6. `saveAll`: Write output archives, emit change logs, and rewrite manifests, `META-INF/services`, and XML references.

### Post-Processing Protection Stage (`protect`)
1. Select target methods via whitelist files (`--vm-select` / `--select`, optionally resolved through a frontend change log) or annotations (`--vm-annotation`).
2. Enforce explicit capability checks per method: unsupported instructions or boundary conditions (such as `invokedynamic`, `JSR/RET`, or unsupported constructor/resource patterns) fail cleanly with a named capability rejection code rather than emitting broken bytecode.
3. Apply VM transformation (code pool generation, encrypted instruction streams, stubs, and runtime injection) followed by native transformation (method serialization, encrypted packaging, native compilation, and loader injection).
4. Write the protected JAR and machine-readable protection receipts.

## 4. Runtime Class Resolution (JDK 9+)

`LiraClasspath.locateRuntimeClasses` locates core JDK classes in the following order:
1. Direct lookup of `java/lang/Object` via `ClasspathClassLoader`.
2. Inspecting classpath entries for `lib/jrt-fs.jar` to mount the corresponding `jrt:/` filesystem.
3. Legacy fallback to `JAVA_HOME/lib/rt.jar` or `classes.zip`.
4. Mounting the host JVM's `FileSystems.getFileSystem("jrt:/")`.

## 5. Build Provenance and Configuration

- **Version & Provenance**: Managed in `gradle.properties` and embedded into the JAR manifest alongside `nativetool/build-provenance.json` (generated by `writeBuildProvenance`).
- **Configuration Keys**: Uses `lira.properties` and `LIRA_*` system properties / environment variables.
- **Debugging & Determinism**: `HiddenOptionFlags` provides developer flags such as `DETERMINISTIC_OUTPUT` (stable collection ordering for reproducible diffs), `PARSE_ONLY`, and `DEBUG_REDIRECT_OUT`.
