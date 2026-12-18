# Lira Register-Based VM Protection (`vmtool` / `vmrt`)

Lira's VM protection module lifts selected JVM stack-based methods into a custom register-based instruction set architecture (ISA), encrypts and packs the bytecode streams into generated code pools, and interprets them at runtime through an injected pure Java 8 virtual machine.

## 1. Scope and Intended Use

- **Zero Native Runtime Dependencies**: The VM interpreter is pure Java 8 bytecode, allowing protected JARs to run across platforms and architectures without shipping native shared libraries.
- **Target Methods**: Designed for small, high-value logic such as license verification, key derivation, protocol checks, and core algorithms.
- **Performance Trade-off**: Interpretation introduces dispatch overhead (varying by workload and JVM version; see [benchmark/README.md](../benchmark/README.md)). Avoid virtualizing hot inner loops.

## 2. Compilation and Transformation Pipeline (`vmtool`)

```text
Input JAR ──> Method Selection (whitelist / annotations) ──> Capability Checks
                                                                  │
                                                                  ▼
                                                     Lifter (Stack -> Register IR)
                                                                  │
                                                     ├─ Immediate folding (--vm-no-fold to disable)
                                                     ├─ Basic-block shuffling (--vm-no-shuffle to disable)
                                                     └─ Per-method register base randomization
                                                                  │
                                                                  ▼
                                                     VmEncoder (per-build opcode mask + ChaCha20)
                                                                  │
                                                                  ▼
                                                     CodePoolGen + StubEmitter + TypedAdapterEmitter
                                                                  │
                                                                  ▼
                                                     Output JAR (method stubs + randomized vmrt)
```

### 2.1 Stack-to-Register Lifting (`Lifter`)
- Local variable slots and operand stack depths map directly to statically typed register banks (primitive wide slots vs. object reference slots), eliminating runtime type tags and redundant load/store pairs.
- Control-flow merge points emit parallel-move sequences to align incoming register states; exception handler entries strictly follow JVM semantics (only the exception object register is live).
- Supports immediate-folding superinstructions (fusing constant loads into subsequent arithmetic or conditional branch operations) and basic-block layout shuffling (while keeping the entry block pinned at virtual `pc = 0`).

### 2.2 Encoding and Hardening (`VmEncoder` / `CodePoolGen`)
- **Per-Build Opcode Masking**: Each build derives an independent opcode mask from its build seed, avoiding static decode tables.
- **Encrypted Code Streams**: Instruction streams are encrypted with ChaCha20 and stored in generated `CodePool` classes, then decoded during class initialization.
- **Randomized Runtime Naming**: Injected `vmrt` packages and class names are randomized per build. An optional `--vm-nativeize-runtime` switch can move eligible VM runtime methods into the native layer.
- **Integrity Sampling**: Code pools embed checksum metadata so the runtime periodically validates active method streams.

### 2.3 Bridging and Stub Emission (`StubEmitter` / `BridgePlan` / `TypedAdapterEmitter`)
- Emits bridge plans for access-controlled members, `super` invocations, and protected receivers while preserving JVM access checks, class initialization order, and linkage error semantics.
- Uses typed invocation adapters and raw primitive return slots to minimize boxing overhead on call and return boundaries.

## 3. Runtime Architecture (`src/main/loaderjava/.../vmrt`)

- **Java 8 Compatibility**: Compiled independently with `--release 8` and verified on a real Java 8 JVM with `-Xverify:all`.
- **Unboxed Frames and `FrameArena`**: Separates primitive values (`long[]` raw bits) from object references (`Object[]`), supporting both `fresh` and `arena` frame strategies. Classloader unloading and GC reclamation are verified by `RuntimeLifecycleCheck`.
- **Single `int switch` Dispatch**: Avoids megamorphic handler-array dispatch so HotSpot JIT can optimize the interpreter loop effectively.

## 4. Capability Boundaries and Explicit Refusals

Lira refuses unsupported constructs explicitly rather than silently emitting broken bytecode:

- `<init>` (constructors) and `<clinit>` (static initializers) are not virtualized.
- Methods containing `invokedynamic` (note: Java 9+ string concatenation compiles to `invokedynamic`, whereas `--release 8` targets use `StringBuilder` chains and virtualize cleanly) or `JSR`/`RET` are rejected or left in Java.
- Oversized constants, resource-limit violations, and unsupported `monitor` patterns are explicitly rejected by capability checks.
- Unit and lifecycle checks live under `src/test/java/net/allenpixel/obfuscator/vmtool/` and `vmrt/` and run via `./gradlew :unitCheck :java8RuntimeCheck`.
