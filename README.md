# LiraObfuscator (Lira)

LiraObfuscator (**Lira**) is a multi-layer JVM bytecode protection and obfuscation toolkit. It combines classic bytecode transformations, a custom register-based virtual machine (VM) protector, a JNI native protection pipeline, and a multi-mode differential verification framework in a single distribution.

- **Host Toolchain**: Requires JDK 17+ to build and run the tool (Gradle Wrapper 8.14.5 included).
- **Target Runtime Compatibility**: Injected VM/native runtime classes and annotations are compiled separately with `--release 8` so protected JARs run on Java 8 and newer JVMs.
- **Package Namespace**: `net.allenpixel.obfuscator`.

## Key Capabilities

| Area | Highlights |
|------|------------|
| **Renaming & Trimming** | Class, method, and field renaming (custom character sets, package flattening, overload merging), reachability-based trimming, and automatic reflection string handling |
| **Control Flow & Exception Obfuscation** | Multi-level control-flow flattening (`none` / `light` / `normal` / `aggressive` / `extraAggressive`), opaque predicates, and exception handler merging |
| **String & Constant Encryption** | String encryption (bit-array decoders, helper methods, DES, `invokedynamic`) and integer/long constant encryption (including `switch` indices) |
| **Reference & Parameter Obfuscation** | Lookup-table reference indirection, method signature rewriting, and synthetic key parameter injection |
| **VM Virtualization** | Lifts selected JVM methods into a custom register-based ISA with per-build opcode masking, immediate folding, basic-block shuffling, ChaCha20-encrypted code pools, and an unboxed Java 8 interpreter |
| **Native Protection** | Serializes and encrypts selected method bodies into a compiled native library loaded and registered via JNI at class initialization |
| **Tooling & Integration** | Incremental change logs, stack-trace translator, ProGuard mapping/config converter, Ant tasks, and Swing GUI |

## Quick Start

### Build and Run Unit Checks (JDK 17 Only)

```bash
# Build the standalone executable JAR (build/libs/lira.jar)
./gradlew :jar

# Run pure JDK 17 unit checks (no Java 8, Python, or Zig required)
./gradlew :unitCheck
```

On Windows PowerShell:

```powershell
.\gradlew.bat :jar :unitCheck
```

### Basic Usage

```bash
# Launch the Swing GUI
java -jar build/libs/lira.jar

# Execute an obfuscation script
java -jar build/libs/lira.jar myscript.lira

# Parse and validate a script without executing
java -jar build/libs/lira.jar -p myscript.lira

# Apply VM and/or Native protection (--vm-select for VM, --select for Native; combinable)
java -jar build/libs/lira.jar protect --in input.jar --out protected.jar --vm-select vm.txt
```

> If a script filename collides with a subcommand (such as `protect`), invoke `java -jar build/libs/lira.jar frontend <script>` to force frontend script mode.

### Example Obfuscation Script

```text
open        "input.jar";
trim        deleteSourceFileAttributes=true;
obfuscate   obfuscateFlow=light
            encryptStringLiterals=normal
            lineNumbers=delete
            changeLogFileOut="ChangeLog.txt";
saveAll     archiveCompression=all "output.jar";
```

## Verification & Benchmarks

- **Core Unit Checks**: `./gradlew :unitCheck` runs 12 pure JDK 17 checks covering bytecode remapping, bridge planning, VM encoding, `FrameArena`, and classloader lifecycle GC.
- **Java 8 Runtime & Packaging Checks**: Set `LIRA_JAVA8` (or pass `-Pp2Java8=<path-to-java8>`) and run `./gradlew :java8RuntimeCheck :verifyUnifiedPackaging`.
- **Differential Semantic Verification**: See [differential/README.md](differential/README.md) for oracle-based cross-mode verification across plain, VM, native, and combined modes.
- **Performance Benchmarks**: See [benchmark/README.md](benchmark/README.md) for JMH 1.37 throughput and allocation measurements.

## Documentation

- [docs/architecture.md](docs/architecture.md) — System architecture, module layout, and execution pipeline
- [docs/dev-guide.md](docs/dev-guide.md) — Development setup, build/test tiers, CLI, and protection workflows
- [docs/passes.md](docs/passes.md) — Bytecode obfuscation passes and extension points
- [docs/vm-protection.md](docs/vm-protection.md) — Register-based VM protection architecture and capability boundaries
- [docs/native-protection.md](docs/native-protection.md) — Native JNI protection pipeline and constraints
- [docs/roadmap.md](docs/roadmap.md) — Engineering roadmap and planned improvements
