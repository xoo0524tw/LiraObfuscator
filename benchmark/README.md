# Native & VM Benchmarks

[Full benchmark report and raw evidence (2026-10-13)](results/2026-10-13/report.md).

This suite compares **plain Java**, **Native**, **VM**, **VM without immediate folding (`vm-nofold`)**, and **VM with native-protected runtime (`vm-native`)** across identical workloads using JMH 1.37. Benchmark payloads and injected runtimes target Java 8, while the build and protection toolchain runs on JDK 17.

## Environment and Execution

```powershell
# First-time setup: detect JDK 17, download and verify Zig 0.15.2, and build the tool + JMH suite
./scripts/setup-env.ps1

# Activate Java, Zig, and Gradle helpers in a new PowerShell session
. ./scripts/environment.ps1
Invoke-LiraGradle :jar :unitCheck

# Full verification suite (requires a Java 8 path via -Pp2Java8 or $env:LIRA_JAVA8)
Invoke-LiraGradle :check '-Pp2Java8=<path-to-java8>'

# Quick smoke check across all five variants on Java 8 / 17 (not valid as formal benchmark evidence)
./scripts/run-benchmarks.ps1 -Profile Smoke

# Formal measurement: two JDKs, five modes, seven workloads
./scripts/run-benchmarks.ps1 -Profile Full

# Validate fork completeness/correctness from raw JSON and emit CSV, JSON, and Markdown reports
python ./scripts/summarize-benchmarks.py <results-directory>
```

For JDKs not installed under `~/.jdks`, set `$env:LIRA_JAVA_HOME = 'C:\path\to\jdk-17'` before sourcing `environment.ps1`. First-time setup requires internet access to download Zig and Maven Central dependencies; subsequent benchmark builds run with `--offline`.

## Benchmark Design

- **Formal Profile**: 3 independent JVM forks, 3 warmup iterations, 5 measurement iterations (500 ms each), single-threaded, fixed 256 MiB heap, Serial GC, with JMH GC profiler enabled.
- **Workloads**: Seven kernels covering tiny arithmetic, 64-iteration arithmetic loop, two Java helper calls, 64-element array traversal, 32-character string transformation, 32-character authorization-style check, and 1/16 divide-by-zero exception handling.
- **Targeted Protection**: JMH wrappers and helpers stay in plain Java; only the seven kernel methods listed in `methods.txt` are protected so JMH harness loops remain unmodified.
- **Semantic Gate**: Every mode is verified against plain Java across 7,168 deterministic inputs via SHA-256 before benchmarking; any mismatch aborts immediately so invalid fast results are never reported.
- **Variant Failure Handling**: Optional `vm-native` failures are recorded in `failures.json` and excluded; failures in any of the four primary modes abort immediately. Pass `-RequireAllVariants` to require all five modes.
- **Reproducibility**: `vm` and `vm-nofold` share `--vm-seed`. Cold startup latency (5 fresh JVMs) is recorded separately in `startup.csv`; steady-state JMH runs pre-initialize loaders during setup.
- **Provenance**: `environment.json` records CPU, OS, power plan, Git base/diff, source/artifact hashes, JDK versions, and measurement settings alongside per-fork JMH JSON and logs.

To inspect per-call latency distributions (kept separate from `AverageTime` throughput runs):

```powershell
./scripts/run-benchmarks.ps1 -Profile Full -MeasurementMode sample -Include 'bench.ProtectionBenchmark.(tiny|authorization|strings)' -SkipBuild
```

## Interpretation Limits

These are reproducible synthetic microbenchmarks and do not replace end-to-end startup, throughput, concurrency, or full application profiling. The current native backend is a shared C opcode interpreter rather than a direct machine-code JIT/AOT compiler. Allocation measurements cover Java heap only, and cold-process timings may reflect warm OS file caches.

JMH reports 99.9% confidence intervals; slowdowns are ratios of point estimates. Large intervals or cross-fork variance warrant longer measurement times or more forks.

### Dedicated Immediate-Folding Target

```powershell
./scripts/build-benchmarks.ps1 -SelectionFile benchmark/immediate-methods.txt -Modes plain,native,vm,vm-nofold
./scripts/run-benchmarks.ps1 -Profile Full -SkipBuild -Modes plain,native,vm,vm-nofold -Include 'bench.ImmediateBenchmark.*' -VerificationMain bench.ImmediateVerify -VerificationCases 1024 -StartupMain bench.ImmediateStartup
```

### Diagnostic Allocation Probes & Supported Native-VM Subset

Run `./scripts/run-allocation-probes.ps1 -ResultDirectory <general-results-directory>` for raw UTF-16 verification and same-thread allocation diagnostics (not to be mixed with JMH throughput numbers).

Because JNI `MethodHandle.invoke` currently throws `UnsupportedOperationException` in `vm-native` mode, full-mode failures are preserved and only the supported arithmetic, array, and exception subset is measured for `vm-native`:

```powershell
./scripts/build-benchmarks.ps1
./scripts/run-benchmarks.ps1 -Profile Full -SkipBuild -Modes plain,vm,vm-native -Include 'bench.NativeArithmeticBenchmark.(tiny|loop|array|exceptions)' -VerificationMain bench.NativeArithmeticVerify -VerificationCases 4096
```

Use `-WarmupIterations 5 -IterationTime 1s` for extended warmup, or `scripts/repeat-vm-loop.ps1` to re-measure arithmetic loops against previously frozen JARs without regenerating code.

References: [OpenJDK JMH](https://github.com/openjdk/jmh), [Zig Download Index](https://ziglang.org/download/index.json).
