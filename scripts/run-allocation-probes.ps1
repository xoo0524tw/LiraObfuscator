param([Parameter(Mandatory=$true)][string]$ResultDirectory)
. (Join-Path $PSScriptRoot 'environment.ps1')
$ResultDirectory = [IO.Path]::GetFullPath($ResultDirectory)
$metadata = Get-Content (Join-Path $ResultDirectory 'environment.json') -Raw | ConvertFrom-Json -AsHashtable
$original = Join-Path $ResultDirectory 'artifacts'
$classes = Join-Path $ResultDirectory 'supplementary-classes'
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$classpath = "$(Join-Path $original 'harness.jar');$(Join-Path $original 'plain.jar')"
$immediate = $metadata.verificationCases -eq 1024
$arithmetic = $metadata.verificationCases -eq 4096
$verificationMain = if($immediate){'bench.ImmediateVerify'}elseif($arithmetic){'bench.NativeArithmeticVerify'}else{'bench.Verify'}
$probeMain = if($immediate){'bench.ImmediateAllocationProbe'}else{'bench.AllocationProbe'}
$sourceNames = if($immediate){@('ImmediateVerify.java','ImmediateAllocationProbe.java')}elseif($arithmetic){@('NativeArithmeticVerify.java','AllocationProbe.java')}else{@('Verify.java','AllocationProbe.java')}
$sources = $sourceNames | ForEach-Object { Join-Path $FacetRoot "benchmark\src\main\java\bench\$_" }
& "$env:JAVA_HOME\bin\javac.exe" --release 8 -proc:none -cp $classpath -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Supplementary verifier compilation failed' }
$verified = @(); $probes = @()
foreach ($runtime in $metadata.runtimes.Keys) {
    $java = $metadata.runtimes[$runtime]
    $baseline = $null
    foreach ($mode in $metadata.availableModes[$runtime]) {
        $classpath = "$classes;$(Join-Path $original 'harness.jar');$(Join-Path $original "$mode.jar")"
        $path = Join-Path $ResultDirectory "java-$runtime-$mode-binary-verify.txt"
        & $java @($metadata.jvmArguments) -cp $classpath $verificationMain *> $path
        $code = $LASTEXITCODE; $result = (Get-Content $path -Raw).Trim()
        if ($code -ne 0) { throw "Supplementary verification failed: $runtime $mode" }
        if ($mode -eq 'plain') { $baseline=$result }
        elseif($result -ne $baseline){throw "Binary result mismatch: $runtime $mode"}
        $verified += [ordered]@{runtime=$runtime; mode=$mode; exitCode=$code; result=$result}
        $workloads = if($immediate){@('immediates')}elseif($arithmetic){@('tiny','loop','array','exceptions')}else{@('tiny','loop','invoke','array','strings','authorization','exceptions')}
        foreach($workload in $workloads) {
            $path = Join-Path $ResultDirectory "java-$runtime-$mode-$workload-allocation-probe.txt"
            # A scalar string splatted into a native command is enumerated as characters.
            # Keep the single-workload branch an actual argument array as well.
            [string[]]$probeArguments = @($workload)
            if ($arithmetic) { $probeArguments += 'native-arithmetic' }
            & $java @($metadata.jvmArguments) -cp $classpath $probeMain @probeArguments *> $path
            if ($LASTEXITCODE -ne 0) { throw "Allocation probe failed: $runtime $mode $workload" }
            $probe = Get-Content $path -Raw | ConvertFrom-Json -AsHashtable
            $probe.runtime=$runtime; $probe.mode=$mode; $probes += $probe
        }
        Write-Output "Verified raw UTF-16 and allocation counters: Java $runtime $mode"
    }
}
[ordered]@{encoding='typed-binary-utf16'; verifierSourceSha256=(Get-FileHash $sources[0] -Algorithm SHA256).Hash; originalHarnessSha256=(Get-FileHash (Join-Path $original 'harness.jar') -Algorithm SHA256).Hash; results=$verified} | ConvertTo-Json -Depth 6 | Set-Content (Join-Path $ResultDirectory 'supplementary-verification.json') -Encoding utf8
$probes | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $ResultDirectory 'allocation-probes.json') -Encoding utf8
