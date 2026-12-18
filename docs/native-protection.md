# Lira Native JNI Protection (`nativetool` / `nativeloader`)

Lira's native protection module converts selected methods into `ACC_NATIVE` declarations, serializes and encrypts their method bodies into a compiled shared library, and injects a Java 8 loader that decrypts, loads, and registers native implementations via JNI at runtime.

## 1. Scope and Pipeline Ordering

- **Run After Frontend Obfuscation**: JNI registration binds against final class and method symbols. Run frontend renaming and obfuscation first (emitting `changeLogFileOut`), then invoke `lira.jar protect` with `--mapping` so selection files continue to reference original names.
- **Composable with VM Protection**: A single `protect` invocation can accept both `--vm-select` and `--select` to layer VM and native protection sequentially.
- **Performance Profile**: The current native backend pairs serialized bytecode with a shared C interpreter, which incurs JNI boundary and interpreter dispatch overhead (see [benchmark/README.md](../benchmark/README.md)). Its purpose is implementation hiding rather than replacing HotSpot JIT on compute-heavy hot loops.

## 2. Transformation Pipeline (`nativetool`)

```text
Input JAR ──> Method Selection (--select / --mapping) ──> Capability Checks (CapabilityRejected)
                                                                │
                                                                ▼
                                                      Method Serialization + Constant-Pool Remapping
                                                                │
                                                                ▼
                                                      ChaCha20 Encryption (build-seed derived)
                                                                │
                                                                ▼
                                                      Zig / C Toolchain Compilation (.dll / .so)
                                                                │
                                                                ▼
                                                      JAR Rewrite: strip body + ACC_NATIVE
                                                                   + <clinit> loader hook + NativeLoader
```

### 2.1 Method Selection and Capability Contracts
- Selects methods via whitelist entries (`ClassName#methodName#descriptor`), optionally resolved through a frontend change log.
- `<init>`, `<clinit>`, `abstract`, `bridge`, methods containing `invokedynamic` or `JSR`/`RET`, and methods exceeding fixed stack/local bounds trigger explicit capability rejections to guarantee memory safety and JVM semantic fidelity.

### 2.2 Serialization and Shared C Interpreter
- Serializes method bytecode streams alongside compacted constant-pool tables (classes, fields, methods, strings, and numeric constants) and encrypts the resulting payload.
- The shared C interpreter (`nativetool/jnic_interp.c` / `.h`) executes instructions, mirrors JVM exception-table dispatch semantics, and caches JNI symbol lookups scoped to the caller's classloader.
- Builds native shared libraries via `LIRA_CC` (supporting Zig or system C toolchains).

### 2.3 Loader Injection and Class-Initialization Registration (`NativeLoader`)
- `src/main/loaderjava/net/allenpixel/obfuscator/nativeloader/NativeLoader.java` is compiled independently with `--release 8`.
- Every class containing native-protected methods receives a `<clinit>` hook triggering library initialization so load order never causes `UnsatisfiedLinkError`.
- Supports both `JNI_OnLoad` registration and explicit per-class registration entry points so binding succeeds even under custom `ClassLoader` hierarchies.

## 3. Current Constraints and Verification

- **Platform Support**: Windows x64 (`.dll`) is the primary verified target today; Linux (`.so`) and macOS (`.dylib`) support are tracked on the roadmap.
- **JNI `MethodHandle` Boundary**: Certain `MethodHandle.invoke` paths across JNI are currently restricted and explicitly tracked by capability checks and differential tests.
- **Verification Commands**:
  - Unit & contract checks: `./gradlew :unitCheck`
  - End-to-end differential semantic verification: `python scripts/differential-check.py --modes native,vm-native --out build/diff-run` (requires `LIRA_CC` and JDK 17).
