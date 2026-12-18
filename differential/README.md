# Differential Verification and Replay

`scripts/differential-check.py` uses unmodified plain JVM executions as the semantic oracle, verifying selection coverage, exit codes, and exact output across protection modes. Each run writes to a fresh directory containing the frozen tool reference, fixture sources, configuration, built JARs, transformation receipts, and raw outputs.

## Run Schema 3

`report.json` uses `schemaVersion: 3`. Every fixture entry explicitly declares `runtimeDependencies` (`[]` when none are required), recording relative paths and SHA-256 digests mirrored in top-level `artifacts`. Transformation, plain execution, and all protected variants share the identical dependency classpath.

Each fixture must declare an independent `completion` contract in its manifest, for example:
`{"expectedExitCode": 0, "requiredLines": ["probe=107", "direct=100"]}`.
Exit codes default to `0`; intentional non-zero exits must explicitly specify a value in `0..255`. `requiredLines` must be non-empty, matched line-by-line in order, and authored from fixture semantics rather than auto-generated from a plain run. This contract verifies completion and supplements—rather than replaces—full output comparison.

A plain run must satisfy its completion contract, complete within timeout, and produce no JVM crash artifacts to form a valid oracle. Otherwise it is marked `baseline-invalid`, transformation is skipped, and the runner exits non-zero. Valid oracle entries record `valid`, `expectedExitCode`, `completion`, `normalizedOutput.path`/`sha256`, and `completionRule: fixture-contract-and-exact-output`. Normalization only separates explicitly allowlisted JDK JNI diagnostic lines without altering line endings, whitespace, errors, or program output.

## Replay

```bash
python scripts/replay-differential.py --run <frozen-run> --java <target-java> --out <new-directory>
```

Replay validates hashes for all dependencies, plain/variant JARs, fixture manifests, and source oracles, checks contracts and source outputs, and copies verified inputs into a new output directory. Plain and protected variants share the frozen classpath. A variant is marked `match` only if plain satisfies both the frozen completion contract and exact source output; otherwise the case fails with `oracle-mismatch` and a non-zero exit code. Missing files, hash mismatches, missing receipts, or unsupported schemas fail immediately with `input-invalid`.

`--diagnostic-policy` only permits explicitly allowlisted JDK JNI diagnostic categories. If a fixture observes JDK-version-specific exception message wording (such as module/loader details in `ClassCastException`), exact cross-JDK oracle replay rejects the difference; run an independent source run on the target JDK, verify identical plain class bytes, and validate variants against that JDK's plain oracle.

Legacy schema 1/2 runs lack completion contracts and are not guessed or upgraded by replay. Re-run `differential-check.py` with contract-enabled fixtures to generate schema 3 evidence.

`scripts/test-differential-harness.py` covers positive non-zero exits as well as negative cases (wrong entry point, swallowed exceptions, timeouts, crashes, missing dependencies, and tampered receipts). Shared failures on incomplete fixtures are never treated as matches, and the minimizer refuses to treat `baseline-invalid` runs as reducible product defects.
