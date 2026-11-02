param([switch]$SkipBuild, [string]$BuildTag = (Get-Date -Format 'yyyyMMdd-HHmmss'),
    [string]$SelectionFile, [string[]]$Modes = @('plain','native','vm','vm-nofold','vm-native'))
. (Join-Path $PSScriptRoot 'environment.ps1')
if (-not (Test-Path -LiteralPath $env:LIRA_CC)) { throw 'Run scripts/setup-env.ps1 first.' }
if (-not $SkipBuild) { Invoke-LiraGradle --offline --no-daemon :jar :benchmark:jar :benchmark:payloadJar }
$output = Join-Path $LiraRoot 'benchmark\build\variants'
New-Item -ItemType Directory -Force -Path $output | Out-Null
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$tool = Resolve-LiraTool backend
$payload = Join-Path $LiraRoot 'benchmark\build\libs\payload.jar'
$selection = if($SelectionFile){[IO.Path]::GetFullPath($SelectionFile)}else{Join-Path $LiraRoot 'benchmark\methods.txt'}
$selectionCount = @(Get-Content $selection | Where-Object { $_.Trim() -and -not $_.Trim().StartsWith('#') }).Count
$identities = @(Get-Content $selection | Where-Object { $_.Trim() -and -not $_.Trim().StartsWith('#') } | ForEach-Object { $_.Trim() })
$marker = Join-Path $LiraRoot 'benchmark\runtime-native-methods.txt'
$records = @()
foreach ($mode in $Modes) {
    $jar = Join-Path $output "$mode.jar"
    $timer = [Diagnostics.Stopwatch]::StartNew()
    if ($mode -eq 'plain') { Copy-Item -LiteralPath $payload -Destination $jar -Force }
    else {
        $arguments = @(Get-LiraBackendArguments -ToolJar $tool) + @('--in', $payload, '--out', $jar, '--work', (Join-Path $output "$mode-work-$BuildTag"))
        if ($mode -eq 'native') { $arguments += @('--select', $selection) }
        else {
            $arguments += @('--vm-select', $selection, '--vm-seed', '20261012')
            if ($mode -eq 'vm-nofold') { $arguments += '--vm-no-fold' }
            if ($mode -eq 'vm-native') { $arguments += @('--vm-nativeize-runtime', '--select', $marker) }
        }
        if ($mode -in @('native', 'vm-native')) { $arguments += @('--targets', 'windows-x64', '--cc', $env:LIRA_CC) }
        & $java @arguments *> (Join-Path $output "$mode-build.log")
        if ($LASTEXITCODE -ne 0) { throw "Conversion failed: $mode. See $output\$mode-build.log" }
        $log = Get-Content (Join-Path $output "$mode-build.log") -Raw
        if ($mode -ne 'native' -and $log -notmatch "virtualized $selectionCount methods") { throw "Incomplete VM selection: $mode" }
        if ($mode -eq 'native' -and $log -notmatch "converted $selectionCount methods") { throw 'Incomplete native selection' }
    }
    $timer.Stop()
    $records += [ordered]@{ mode=$mode; path=$jar; sha256=(Get-FileHash $jar -Algorithm SHA256).Hash; bytes=(Get-Item $jar).Length; buildMilliseconds=$timer.Elapsed.TotalMilliseconds; selectionFile=$selection; identities=$identities; vmSeed=20261012 }
    Write-Output "Built $mode in $([math]::Round($timer.Elapsed.TotalSeconds, 2))s"
}
$records | ConvertTo-Json -Depth 4 | Set-Content (Join-Path $output 'artifacts.json') -Encoding utf8
