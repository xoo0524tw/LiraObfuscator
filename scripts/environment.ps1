$ErrorActionPreference = 'Stop'
$FacetRoot = Split-Path $PSScriptRoot -Parent

function Enable-FacetEnvironment {
    param([string]$JdkHome = $env:FACET_JAVA_HOME)
    if (-not $JdkHome) {
        $candidates = @(Get-ChildItem (Join-Path $env:USERPROFILE '.jdks') -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '17' -and (Test-Path (Join-Path $_.FullName 'bin\javac.exe')) } |
            Sort-Object Name -Descending)
        if ($candidates.Count) { $JdkHome = $candidates[0].FullName }
    }
    if (-not $JdkHome -or -not (Test-Path (Join-Path $JdkHome 'bin\javac.exe'))) {
        throw 'Set FACET_JAVA_HOME to a JDK 17+ installation, then run scripts/setup-env.ps1.'
    }
    $env:JAVA_HOME = (Resolve-Path -LiteralPath $JdkHome).Path
    $env:GRADLE_USER_HOME = Join-Path $FacetRoot '.tools\gradle-home'
    $env:TEMP = Join-Path $FacetRoot '.tools\temp'
    $env:TMP = $env:TEMP
    New-Item -ItemType Directory -Force -Path $env:TEMP | Out-Null
    $zigDir = Join-Path $FacetRoot '.tools\zig-x86_64-windows-0.15.2'
    $env:FACET_CC = Join-Path $zigDir 'zig.exe'
    $env:PATH = "$($env:JAVA_HOME)\bin;$zigDir;$env:PATH"
    $cachedGradle = @(Get-ChildItem (Join-Path $env:USERPROFILE '.gradle\wrapper\dists\gradle-8.14.5-bin') -Recurse -Filter gradle.bat -ErrorAction SilentlyContinue)
    $script:FacetGradle = if ($cachedGradle.Count) { $cachedGradle[0].FullName } else { Join-Path $FacetRoot 'gradlew.bat' }
}

function Invoke-FacetGradle {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$GradleArguments)
    Push-Location $FacetRoot
    try {
        & $script:FacetGradle @GradleArguments
        if ($LASTEXITCODE -ne 0) { throw "Gradle failed: $LASTEXITCODE" }
    } finally { Pop-Location }
}

Enable-FacetEnvironment
