$ErrorActionPreference = 'Stop'
$LiraRoot = Split-Path $PSScriptRoot -Parent

function Enable-LiraEnvironment {
    param([string]$JdkHome = $(if ($env:LIRA_JAVA_HOME) { $env:LIRA_JAVA_HOME } else { $env:JAVA_HOME }))
    if (-not $JdkHome -or -not (Test-Path (Join-Path $JdkHome 'bin\javac.exe'))) {
        $candidates = @(Get-ChildItem (Join-Path $env:USERPROFILE '.jdks') -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '17' -and (Test-Path (Join-Path $_.FullName 'bin\javac.exe')) } |
            Sort-Object Name -Descending)
        if ($candidates.Count) { $JdkHome = $candidates[0].FullName }
    }
    if (-not $JdkHome -or -not (Test-Path (Join-Path $JdkHome 'bin\javac.exe'))) {
        throw 'Set LIRA_JAVA_HOME or JAVA_HOME to a JDK 17+ installation, then run scripts/setup-env.ps1.'
    }
    $env:JAVA_HOME = (Resolve-Path -LiteralPath $JdkHome).Path
    $localGradleHome = Join-Path $LiraRoot '.tools\gradle-home'
    if ($env:LIRA_ISOLATE_TOOLS -eq '1' -or (Test-Path -LiteralPath $localGradleHome)) {
        $env:GRADLE_USER_HOME = $localGradleHome
        $env:TEMP = Join-Path $LiraRoot '.tools\temp'
        $env:TMP = $env:TEMP
        New-Item -ItemType Directory -Force -Path $env:TEMP | Out-Null
    }
    $zigDir = $null
    if ($env:LIRA_CC -and (Test-Path -LiteralPath $env:LIRA_CC)) {
        $zigDir = Split-Path (Resolve-Path -LiteralPath $env:LIRA_CC).Path -Parent
    } else {
        $zigCmd = Get-Command zig -ErrorAction SilentlyContinue
        if ($zigCmd) {
            $env:LIRA_CC = $zigCmd.Source
            $zigDir = Split-Path $zigCmd.Source -Parent
        } else {
            $zigCandidates = @(Get-ChildItem (Join-Path $LiraRoot '.tools') -Directory -Filter 'zig-*' -ErrorAction SilentlyContinue |
                Where-Object { Test-Path (Join-Path $_.FullName 'zig.exe') } |
                Sort-Object Name -Descending)
            if ($zigCandidates.Count) {
                $zigDir = $zigCandidates[0].FullName
                $env:LIRA_CC = Join-Path $zigDir 'zig.exe'
            }
        }
    }
    $pathPrefix = @("$($env:JAVA_HOME)\bin")
    if ($zigDir) { $pathPrefix += $zigDir }
    $env:PATH = ($pathPrefix -join ';') + ";$($env:PATH)"
    $cachedGradle = @(Get-ChildItem (Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-8.14.5-bin') -Recurse -Filter gradle.bat -ErrorAction SilentlyContinue)
    $script:LiraGradle = if ($cachedGradle.Count) { $cachedGradle[0].FullName } else { Join-Path $LiraRoot 'gradlew.bat' }
}

function Invoke-LiraGradle {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$GradleArguments)
    Push-Location $LiraRoot
    try {
        & $script:LiraGradle @GradleArguments
        if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" }
    } finally { Pop-Location }
}

function Resolve-LiraTool {
    param([ValidateSet('frontend', 'backend')][string]$Kind)
    $variable = 'LIRA_' + $Kind.ToUpperInvariant() + '_JAR'
    $configured = [Environment]::GetEnvironmentVariable($variable)
    if ($configured) { return [IO.Path]::GetFullPath($configured) }
    $layout = Get-Content -LiteralPath (Join-Path $LiraRoot 'tool-layout.json') -Raw | ConvertFrom-Json
    if ($layout.schema -ne 'lira-tool-layout/1') { throw 'Unsupported Lira tool layout' }
    return [IO.Path]::GetFullPath((Join-Path $LiraRoot $layout.$Kind))
}

function Get-LiraBackendArguments {
    param([Parameter(Mandatory = $true)][string]$ToolJar)
    @('-cp', $ToolJar, 'net.allenpixel.obfuscator.nativetool.Main')
}

Enable-LiraEnvironment
