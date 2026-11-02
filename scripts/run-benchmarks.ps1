param(
    [ValidateSet('Smoke','Full')][string]$Profile = 'Full',
    [string[]]$Runtimes = @('17','8'),
    [string[]]$Modes = @('plain','native','vm','vm-nofold','vm-native'),
    [string]$Include = 'bench.ProtectionBenchmark.*',
    [ValidateSet('avgt','sample')][string]$MeasurementMode = 'avgt',
    [string]$VerificationMain = 'bench.Verify',
    [int]$VerificationCases = 7168,
    [string]$StartupMain = 'bench.Startup',
    [int]$Forks = 3,
    [int]$WarmupIterations = 3,
    [int]$MeasurementIterations = 5,
    [ValidateRange(1,100)][int]$StartupForks = 10,
    [string]$IterationTime = '500ms',
    [string]$AntivirusContext = 'Not recorded',
    [switch]$SkipBuild,
    [switch]$RequireAllVariants,
    [string]$ResultDirectory
)
. (Join-Path $PSScriptRoot 'environment.ps1')
if (-not $SkipBuild) { & (Join-Path $PSScriptRoot 'build-benchmarks.ps1') }
if (-not $ResultDirectory) { $ResultDirectory = Join-Path $LiraRoot ('benchmark\build\results\' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + $Profile.ToLowerInvariant()) }
$ResultDirectory = [IO.Path]::GetFullPath($ResultDirectory)
if (Test-Path (Join-Path $ResultDirectory 'environment.json')) { throw 'Result directory already contains a run. Use a fresh directory to avoid mixing evidence.' }
New-Item -ItemType Directory -Force -Path $ResultDirectory | Out-Null
$harness = Join-Path $LiraRoot 'benchmark\build\libs\harness.jar'
$variantDir = Join-Path $LiraRoot 'benchmark\build\variants'
$artifactRecords = @(Get-Content (Join-Path $variantDir 'artifacts.json') -Raw | ConvertFrom-Json)
foreach($mode in $Modes) {
    $record = $artifactRecords | Where-Object mode -eq $mode
    if (-not $record -or (Get-FileHash (Join-Path $variantDir "$mode.jar") -Algorithm SHA256).Hash -ne $record.sha256) { throw "Missing or modified artifact: $mode. Rebuild variants." }
    if ($mode -ne 'plain' -and $record.identities) {
        $expectedOwner = if($VerificationMain -eq 'bench.ImmediateVerify'){'benchpayload/ImmediateKernel#'}else{'benchpayload/Kernel#'}
        if (@($record.identities | Where-Object { $_.StartsWith($expectedOwner) }).Count -ne $(if($VerificationMain -eq 'bench.ImmediateVerify'){1}else{7})) {
            throw "Artifact selection does not match this benchmark suite: $mode. Rebuild with the correct selection file."
        }
    }
}
$artifactDir = Join-Path $ResultDirectory 'artifacts'
New-Item -ItemType Directory -Force -Path $artifactDir | Out-Null
Copy-Item -LiteralPath $harness -Destination $artifactDir -Force
foreach ($mode in $Modes) {
    Copy-Item -LiteralPath (Join-Path $variantDir "$mode.jar") -Destination $artifactDir
    $buildLog = Join-Path $variantDir "$mode-build.log"
    if (Test-Path -LiteralPath $buildLog) { Copy-Item -LiteralPath $buildLog -Destination $artifactDir }
}
Copy-Item -LiteralPath (Join-Path $variantDir 'artifacts.json') -Destination $artifactDir -Force
# Freeze this run's binaries: later rebuilding variants must not change fork classpaths.
$harness = Join-Path $artifactDir 'harness.jar'
$variantDir = $artifactDir
$runtimePaths = [ordered]@{}
foreach ($runtime in $Runtimes) {
    if ($runtime -eq '17') { $runtimePaths[$runtime] = Join-Path $env:JAVA_HOME 'bin\java.exe' }
    elseif ($runtime -eq '8') {
        $homes = @(Get-ChildItem (Join-Path $env:USERPROFILE '.jdks') -Directory | Where-Object { $_.Name -match '(1\.8|jdk-?8)' } | Sort-Object Name -Descending)
        if (-not $homes.Count) { throw 'Java 8 not found in ~/.jdks' }
        $runtimePaths[$runtime] = Join-Path $homes[0].FullName 'bin\java.exe'
    } else { throw "Unsupported runtime: $runtime" }
}
$cpu = Get-CimInstance Win32_Processor | Select-Object Name,NumberOfCores,NumberOfLogicalProcessors
$os = Get-CimInstance Win32_OperatingSystem | Select-Object Caption,Version,BuildNumber,TotalVisibleMemorySize
$metadata = [ordered]@{
    startedAt=(Get-Date -Format o); gitCommit=(& git -C $LiraRoot rev-parse HEAD); gitDiff=(& git -C $LiraRoot diff | Out-String);
    profile=$Profile; modes=$Modes; include=$Include; measurementMode=$MeasurementMode; verificationEncoding='typed-binary-utf16'; verificationMain=$VerificationMain; verificationCases=$VerificationCases; startupMain=$StartupMain; antivirusContext=$AntivirusContext; cpu=$cpu; os=$os; runtimes=$runtimePaths;
    powerPlan=(& powercfg /getactivescheme | Out-String).Trim(); zig=(& $env:LIRA_CC version | Out-String).Trim();
    harnessSha256=(Get-FileHash $harness -Algorithm SHA256).Hash;
    artifacts=(Get-Content (Join-Path $variantDir 'artifacts.json') -Raw | ConvertFrom-Json);
    forks=$(if($Profile -eq 'Full'){$Forks}else{1}); warmupIterations=$(if($Profile -eq 'Full'){$WarmupIterations}else{1}); measurementIterations=$(if($Profile -eq 'Full'){$MeasurementIterations}else{1}); iterationTime=$(if($Profile -eq 'Full'){$IterationTime}else{'100ms'});
    jvmArguments=@('-Xms256m','-Xmx256m','-XX:+UseSerialGC','-Dfile.encoding=UTF-8'); threads=1; startupForks=$StartupForks
}
$sourcePaths = @(& rg --files (Join-Path $LiraRoot 'benchmark') (Join-Path $LiraRoot 'scripts') (Join-Path $LiraRoot 'src') -g '*.java' -g '*.ps1' -g '*.gradle' -g '*.txt' -g '*.c' -g '*.h')
$sourcePaths += @('build.gradle', 'settings.gradle', 'gradle.properties', 'tool-layout.json') | ForEach-Object { Join-Path $LiraRoot $_ }
$metadata.sourceFiles = @($sourcePaths | ForEach-Object { [ordered]@{path=[IO.Path]::GetRelativePath($LiraRoot,$_); sha256=(Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash} })
$metadata | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $ResultDirectory 'environment.json') -Encoding utf8
$startup = @()
$failures = @()
$availableModes = [ordered]@{}
foreach ($runtime in $Runtimes) {
    $java = $runtimePaths[$runtime]
    & $java -version 2> (Join-Path $ResultDirectory "java-$runtime-version.txt")
    $baseline = $null
    $availableModes[$runtime] = @()
    # Always use plain correctness as the reference, even when not timing plain.
    foreach ($mode in @('plain') + @($Modes | Where-Object { $_ -ne 'plain' })) {
        $classpath = "$harness;$variantDir\$mode.jar"
        $verifyPath = Join-Path $ResultDirectory "java-$runtime-$mode-verify.txt"
        & $java '-Xms256m' '-Xmx256m' '-XX:+UseSerialGC' '-Dfile.encoding=UTF-8' '-cp' $classpath $VerificationMain *> $verifyPath
        if ($LASTEXITCODE -ne 0) {
            if ($mode -eq 'vm-native' -and -not $RequireAllVariants) {
                $failures += [ordered]@{runtime=$runtime; mode=$mode; stage='preflight'; exitCode=$LASTEXITCODE; log=$verifyPath; error=(Get-Content $verifyPath -Raw)}
                Write-Output "Unavailable Java $runtime ${mode}; failure recorded, no timing will be reported."
                continue
            }
            throw "Correctness failed: Java $runtime $mode. See $verifyPath"
        }
        $verification = (Get-Content $verifyPath -Raw).Trim()
        if ($verification -notmatch "VERIFY cases=$VerificationCases ") { throw "Missing verification coverage: $runtime $mode" }
        if ($mode -eq 'plain') { $baseline = $verification }
        elseif ($verification -ne $baseline) { throw "Result mismatch: Java $runtime $mode" }
        if ($mode -in $Modes) { $availableModes[$runtime] += $mode }
        Write-Output "Verified Java $runtime ${mode}: $VerificationCases cases"
    }
    foreach ($mode in $availableModes[$runtime]) {
        $classpath = "$harness;$variantDir\$mode.jar"
        foreach ($attempt in 1..$StartupForks) {
            $clock = [Diagnostics.Stopwatch]::StartNew()
            $startupPath = Join-Path $ResultDirectory "java-$runtime-$mode-startup-$attempt.txt"
            & $java '-Xms256m' '-Xmx256m' '-XX:+UseSerialGC' '-Dfile.encoding=UTF-8' '-cp' $classpath $StartupMain *> $startupPath
            $clock.Stop()
            if ($LASTEXITCODE -ne 0) { throw "Startup failed: Java $runtime $mode" }
            $text = Get-Content $startupPath -Raw
            if ($text -notmatch 'FIRST_CALL_NS=(\d+) RESULT=(-?\d+)') { throw "Missing startup measurement: $mode" }
            $startup += [pscustomobject]@{runtime=$runtime; mode=$mode; attempt=$attempt; processMilliseconds=$clock.Elapsed.TotalMilliseconds; firstCallNs=[long]$Matches[1]; result=$Matches[2]}
        }
    }
}
$startup | Export-Csv (Join-Path $ResultDirectory 'startup.csv') -NoTypeInformation -Encoding utf8
ConvertTo-Json -InputObject @($failures) -Depth 5 | Set-Content (Join-Path $ResultDirectory 'failures.json') -Encoding utf8
$metadata.availableModes = $availableModes
$metadata | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $ResultDirectory 'environment.json') -Encoding utf8
# Rotate variant order between runtimes to reduce ordering bias; every benchmark forks.
$ordinal = 0
foreach ($runtime in $Runtimes) {
    $available = @($availableModes[$runtime])
    $orderedModes = if ($ordinal++ % 2 -eq 0) { $available } else { @($available[($available.Count - 1)..0]) }
    foreach ($mode in $orderedModes) {
        $classpath = "$harness;$variantDir\$mode.jar"
        $json = Join-Path $ResultDirectory "java-$runtime-$mode.json"
        $log = Join-Path $ResultDirectory "java-$runtime-$mode.log"
        $arguments = @('-Dfile.encoding=UTF-8','-cp', $classpath, 'org.openjdk.jmh.Main', $Include, '-bm',$MeasurementMode,'-tu','ns','-t','1',
            '-f', "$($metadata.forks)", '-wi', "$($metadata.warmupIterations)", '-i', "$($metadata.measurementIterations)",
            '-w', $metadata.iterationTime, '-r', $metadata.iterationTime, '-prof','gc','-foe','true', '-rf','json','-rff',$json,
            '-jvm', $runtimePaths[$runtime], '-jvmArgs', ($metadata.jvmArguments -join ' '))
        Write-Output "Measuring Java $runtime $mode ($Profile); log: $log"
        & $runtimePaths[$runtime] @arguments *> $log
        if ($LASTEXITCODE -ne 0) { throw "JMH failed: Java $runtime $mode. See $log" }
        $scores = @(Get-Content $json -Raw | ConvertFrom-Json)
        if (-not $scores.Count -or @($scores | Where-Object { $_.primaryMetric.score -le 0 }).Count) { throw "Invalid JMH results: $json" }
        Write-Output "Completed Java $runtime ${mode}: $($scores.Count) benchmarks"
    }
}
Write-Output "Results: $ResultDirectory"
