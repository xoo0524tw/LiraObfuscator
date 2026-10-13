param([Parameter(Mandatory=$true)][string]$OriginalResults, [Parameter(Mandatory=$true)][string]$ResultDirectory)
. (Join-Path $PSScriptRoot 'environment.ps1')
$OriginalResults=[IO.Path]::GetFullPath($OriginalResults)
$ResultDirectory=[IO.Path]::GetFullPath($ResultDirectory)
New-Item -ItemType Directory -Force -Path $ResultDirectory | Out-Null
$java=Join-Path $env:JAVA_HOME 'bin\java.exe'
$artifacts=Join-Path $OriginalResults 'artifacts'
[ordered]@{originalResults=$OriginalResults; startedAt=(Get-Date -Format o); forks=3; warmupIterations=5; measurementIterations=5; iterationTime='1s'; include='bench.ProtectionBenchmark.loop'; java=$java; artifacts=@(Get-ChildItem $artifacts -Filter '*.jar' | ForEach-Object {@{file=$_.Name;sha256=(Get-FileHash $_.FullName -Algorithm SHA256).Hash}})} | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $ResultDirectory 'environment.json') -Encoding utf8
foreach($mode in @('vm-nofold','vm')) {
    $classpath="$(Join-Path $artifacts 'harness.jar');$(Join-Path $artifacts "$mode.jar")"
    $json=Join-Path $ResultDirectory "$mode.json"
    Write-Output "Longer warmup repeat: $mode"
    & $java -cp $classpath org.openjdk.jmh.Main 'bench.ProtectionBenchmark.loop' -bm avgt -tu ns -t 1 -f 3 -wi 5 -i 5 -w 1s -r 1s -prof gc -foe true -rf json -rff $json -jvm $java -jvmArgs '-Xms256m -Xmx256m -XX:+UseSerialGC -Dfile.encoding=UTF-8' *> (Join-Path $ResultDirectory "$mode.log")
    if($LASTEXITCODE -ne 0){throw "Repeat failed: $mode"}
}
