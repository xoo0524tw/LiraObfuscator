# Lira Engineering Roadmap

This document tracks implemented capabilities and planned technical work for LiraObfuscator.

## 1. Implemented Capabilities

- **Unified Distribution**: Single executable `lira.jar` combining the bytecode obfuscation frontend, register-based VM protector, and JNI native protector (JDK 17 host; Java 8 compatible injected runtimes and annotations).
- **Register-Based VM Protection**: Stack-to-register lifting, per-build opcode masking, immediate-folding superinstructions, basic-block shuffling, unboxed `Frame`/`FrameArena`, and ChaCha20-encrypted code pools.
- **Native JNI Protection**: Bytecode serialization, constant-pool remapping, encrypted native payloads, shared C interpreter compilation via Zig/C toolchains, and classloader-aware registration.
- **Verification & CI**: 12 pure JDK 17 unit checks (`:unitCheck`), Java 8 runtime verification (`:java8RuntimeCheck`), multi-mode differential semantic verification (`differential/`), JMH 1.37 benchmarks (`benchmark/`), and cross-platform GitHub Actions CI.

## 2. Near-Term Priorities

1. **Cross-Platform Native Targets & Expanded CI**
   - Broaden verified native compilation and loading tests to Linux (`.so`) and macOS (`.dylib`), and integrate selected differential smoke suites into CI.
2. **Frontend Flow Analysis & Modern JDK Hygiene**
   - Fix stack-type merging in `obfuscateFlow=normal` loop transformations on legacy bytecode without `StackMapTable` frames.
   - Skip removed JavaEE default exclusion rules (`javax.xml.bind`, `javax.persistence`, `javax.ejb`) automatically when running on JDK 11+.
3. **Deterministic & Reproducible Builds**
   - Tighten archive entry timestamps and ordering under deterministic output mode for reproducible builds.

## 3. Medium-to-Long-Term Evolution

1. **VM Performance & Semantic Coverage**
   - Further optimize register allocation, merge-point parallel moves, and typed call adapters to reduce interpreter overhead.
   - Expand supported JVM instruction and edge-case coverage while preserving strict capability refusal contracts.
2. **Native Backend Improvements**
   - Reduce dispatch and JNI lookup overhead in the shared C interpreter and explore direct AOT native compilation paths for hot method groups.
   - Expand native support for advanced reflection and `MethodHandle` invocation paths.
3. **Developer Experience**
   - Expand curated configuration templates, CLI diagnostics, and API documentation for external integrators and researchers.
