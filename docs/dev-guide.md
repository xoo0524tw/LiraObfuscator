# Lira Developer and Usage Guide

## 1. Prerequisites

- **Required**: JDK 17+ to build and run the tool (Gradle Wrapper 8.14.5 is bundled).
- **Optional (Full Integration & Native Verification)**:
  - **JDK 8**: Used to verify the `--release 8` injected runtime and annotation surfaces (configured via `LIRA_JAVA8` or `-Pp2Java8=<path-to-java8>`).
  - **Zig or C Compiler**: Required for native protection mode to compile the shared C interpreter library (discovered via `LIRA_CC` or `zig` on `PATH`).
  - **Python 3** (standard library only): Runs packaging contract checks, differential semantic verification, and benchmark summary scripts.

## 2. Building and Testing

### JDK 17 Only (Out-of-the-Box)

```bash
./gradlew :compileJava     # Fast compilation check
./gradlew :jar             # Build build/libs/lira.jar
./gradlew :unitCheck       # Run all 12 pure JDK 17 unit checks
```

### Java 8 Runtime and Unified Packaging Checks

```bash
# Linux / macOS
export LIRA_JAVA8=/path/to/jdk8/bin/java
./gradlew :java8RuntimeCheck :verifyUnifiedPackaging

# Windows PowerShell
$env:LIRA_JAVA8 = 'C:\path\to\jdk8\bin\java.exe'
.\gradlew.bat :java8RuntimeCheck :verifyUnifiedPackaging
```

### Windows Environment Helper Scripts

```powershell
# Detect JDK 17, download and verify Zig, and build the tool + benchmark suite
./scripts/setup-env.ps1

# Activate JAVA_HOME, LIRA_CC, and helper functions in a new PowerShell session
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :unitCheck

# Full verification suite (requires Java 8 and Zig)
Invoke-LiraGradle :check --no-daemon '-Pp2Java8=<path-to-java8>'
```

> To isolate Gradle caches and temporary files under `.tools/`, set `$env:LIRA_ISOLATE_TOOLS = '1'` before sourcing `scripts/environment.ps1`.

## 3. Frontend Obfuscation Usage

```bash
# Launch Swing GUI
java -jar build/libs/lira.jar

# Run an obfuscation script (-v prints full resolved options and detailed logs)
java -jar build/libs/lira.jar -v myscript.lira

# Validate script syntax without executing
java -jar build/libs/lira.jar -p myscript.lira

# Write execution and trim logs
java -jar build/libs/lira.jar -l build/run.log -tl build/trim.log myscript.lira
```

### Script Highlights
- Statements are semicolon-terminated, use `key=value` options, support `//` and `/* */` comments, and expand `${property}` placeholders.
- Common `obfuscate` options: `obfuscateFlow`, `exceptionObfuscation`, `encryptStringLiterals`, `encryptIntegerConstants`, `encryptLongConstants`, `obfuscateReferences`, `methodParameterChanges`, `changeLogFileIn`/`changeLogFileOut`, `lineNumbers`, `localVariables`, `methodParameters`, `newNamesPrefix`, `collapsePackagesWithDefault`, `autoReflectionHandling`.
- For reflection-heavy or serialized applications, protect reflection surfaces with `exclude`, preserve serialized types with `existingSerializedClasses`, and enable `autoReflectionHandling=auto`.
- Standalone helper entry points: `net.allenpixel.obfuscator.LiraStackTraceTranslate` (stack-trace deobfuscation) and `net.allenpixel.obfuscator.LiraProGuardTranslate` (ProGuard mapping conversion).

## 4. VM and Native Protection Pipeline (`protect`)

The `protect` subcommand applies VM virtualization, native protection, or both in one invocation (explicit main class: `net.allenpixel.obfuscator.nativetool.Main`):

```bash
# VM virtualization only (whitelist selection)
java -jar build/libs/lira.jar protect \
  --in input.jar \
  --out protected.jar \
  --vm-select vm-methods.txt

# VM virtualization via @Virtualize / @DoNotVirtualize annotations
java -jar build/libs/lira.jar protect \
  --in input.jar \
  --out protected.jar \
  --vm-annotation net.allenpixel.obfuscator.annotation.Virtualize

# Combined VM -> Native protection on a frontend-obfuscated JAR (using change log for original names)
java -jar build/libs/lira.jar protect \
  --in obf.jar \
  --out protected.jar \
  --vm-select vm.txt --vm-mapping change.log \
  --select native.txt --mapping change.log \
  --targets windows-x64 --cc <path-to-zig-or-cc>

# Generate candidate method suggestions without writing an output JAR
java -jar build/libs/lira.jar protect --in input.jar --vm-suggest
```

### Selection and Runtime Options
- **Whitelist Format**: One signature per line in `ClassName#methodName#descriptor` form (nested classes use `$` binary names). Unmatched whitelist entries fail the build to prevent silent under-protection.
- **Annotation Selection**: Supports class- and method-level `@Virtualize`, with method-level `@DoNotVirtualize` opt-out.
- **VM Flags**:
  - `--vm-no-shuffle`: Disable basic-block shuffling (enabled by default).
  - `--vm-no-fold`: Disable immediate-folding superinstructions (enabled by default).
  - `--vm-nativeize-runtime`: Additionally protect eligible VM runtime methods via the native backend (disabled by default).
- For architectural details and capability boundaries, see [vm-protection.md](vm-protection.md) and [native-protection.md](native-protection.md).

## 5. Differential Verification and Debugging

- **Differential Verification**: `scripts/differential-check.py` uses unmodified plain JVM runs as the oracle and compares exit codes, contract lines, and exact output across protection modes (see [differential/README.md](../differential/README.md)).
  ```bash
  python scripts/differential-check.py --modes vm,native --out build/diff-run
  ```
- **Benchmarks**: JMH 1.37 microbenchmarks compare plain, VM, native, and combined modes (see [benchmark/README.md](../benchmark/README.md)).
- **Frontend Debug Flags**: `HiddenOptionFlags` (`core/config/HiddenOptionFlags.java`) exposes `DETERMINISTIC_OUTPUT`, `PARSE_ONLY`, and `DEBUG_REDIRECT_OUT`.
- **IDE Integration**: Gradle project name is configured in `settings.gradle` (`LiraObfuscator`); an IntelliJ IDEA run configuration is provided at `.idea/runConfigurations/start.xml` (`:runJar`).
