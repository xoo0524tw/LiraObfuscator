param([switch]$SkipBuild)
. (Join-Path $PSScriptRoot 'environment.ps1')
$version = '0.15.2'
$sha256 = '3a0ed1e8799a2f8ce2a6e6290a9ff22e6906f8227865911fb7ddedc3cc14cb0c'
if (-not (Test-Path -LiteralPath $env:FACET_CC)) {
    $downloads = Join-Path $FacetRoot '.tools\downloads'
    New-Item -ItemType Directory -Force -Path $downloads | Out-Null
    $archive = Join-Path $downloads "zig-$version.zip"
    if (-not (Test-Path -LiteralPath $archive)) {
        Invoke-WebRequest -Uri "https://ziglang.org/download/$version/zig-x86_64-windows-$version.zip" -OutFile $archive
    }
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant() -ne $sha256) {
        throw 'Zig archive SHA-256 mismatch. Remove the archive and retry.'
    }
    Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $FacetRoot '.tools') -Force
}
& $env:FACET_CC version
if ($LASTEXITCODE -ne 0) { throw 'Zig verification failed' }
& (Join-Path $env:JAVA_HOME 'bin\java.exe') -version
if (-not $SkipBuild) { Invoke-FacetGradle --no-daemon :facet-native:jar :benchmark:jar :benchmark:payloadJar }
Write-Output 'Ready. Activate in another PowerShell session with: . ./scripts/environment.ps1'
