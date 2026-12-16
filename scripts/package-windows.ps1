# Run from the repository root on Windows. Preserve usable output if WiX fails.
param([switch]$RequireInstallers)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$versionMatch = [regex]::Match((Get-Content composeApp/build.gradle.kts -Raw), 'versionName\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+)"')
if (!$versionMatch.Success) { throw 'Cannot determine package version' }
$version = $versionMatch.Groups[1].Value
$base = 'composeApp/build/compose/binaries/main'
$dist = Join-Path (Get-Location) 'dist'
New-Item -ItemType Directory -Force $dist | Out-Null
if (Get-ChildItem -LiteralPath $dist -Force) { throw 'dist must be empty to prevent uploading stale builds' }
function Show-PackagingLogs([string]$task) {
    $dir = "composeApp/build/compose/logs/$task"
    if (Test-Path $dir) {
        Get-ChildItem $dir -File -Filter '*.txt' | Sort-Object Name | ForEach-Object {
            Write-Host "::group::$task $($_.Name)"
            Get-Content -LiteralPath $_.FullName -Tail 200
            Write-Host '::endgroup::'
        }
    }
}
# Compile once before attempting packaging; compilation failures must fail CI.
& gradle --no-daemon --stacktrace :composeApp:compileKotlinDesktop
if ($LASTEXITCODE -ne 0) { throw 'Kotlin desktop compilation failed; packaging was not attempted' }
$missing = @()
foreach ($format in @('Msi','Exe')) {
    $task = "package$format"
    $suffix = $format.ToLowerInvariant()
    $folder = Join-Path $base $suffix
    # Clean only this task's installer output, not shared compilation outputs.
    if (Test-Path $folder) { Remove-Item $folder -Recurse -Force }
    & gradle --no-daemon --stacktrace --info ":composeApp:$task"
    $code = $LASTEXITCODE
    $files = @(Get-ChildItem "$folder/*.$suffix" -File -ErrorAction SilentlyContinue)
    if ($code -ne 0 -or $files.Count -ne 1 -or $files[0].Length -eq 0) {
        Show-PackagingLogs $task
        Write-Host "::warning::$task failed (exit $code or installer absent)."
        $missing += $format
    } else {
        Copy-Item -LiteralPath $files[0].FullName -Destination (Join-Path $dist "PatternForge-$version-Windows-x64.$suffix")
    }
}
if ($missing.Count -gt 0 -and $RequireInstallers) { throw "Required release installers missing: $($missing -join ', ')" }
if ($missing.Count -eq 2) {
    Write-Host 'Both native installers failed; building an installer-free application image.'
    $image = Join-Path $base 'app/PatternForge'
    if (Test-Path $image) { Remove-Item $image -Recurse -Force }
    & gradle --no-daemon --stacktrace --info :composeApp:createDistributable
    if ($LASTEXITCODE -ne 0) { Show-PackagingLogs 'createDistributable'; throw 'Windows application image failed' }
    foreach ($required in @('PatternForge.exe','app/PatternForge.cfg','runtime/release')) {
        if (!(Test-Path (Join-Path $image $required) -PathType Leaf)) { throw "Application image missing $required" }
    }
    if (!(Get-ChildItem (Join-Path $image 'app') -Filter '*.jar' -File)) { throw 'Application image missing JARs' }
    if (!(Get-ChildItem (Join-Path $image 'runtime') -Filter 'jvm.dll' -File -Recurse)) { throw 'Application image missing JVM' }
    $zipPath = Join-Path $dist "PatternForge-$version-Windows-x64-portable.zip"
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory((Resolve-Path $image).Path, $zipPath, [IO.Compression.CompressionLevel]::Optimal, $true)
    $archive = [IO.Compression.ZipFile]::OpenRead($zipPath)
    try {
        $names = @($archive.Entries | ForEach-Object { $_.FullName.Replace('\','/') })
        foreach ($required in @('PatternForge/PatternForge.exe','PatternForge/app/PatternForge.cfg','PatternForge/runtime/release')) {
            if ($names -notcontains $required) { throw "Portable ZIP missing $required" }
        }
    } finally { $archive.Dispose() }
    Write-Host '::warning::Portable Windows ZIP generated; MSI and EXE installers remain unavailable.'
}
$files = @(Get-ChildItem -LiteralPath $dist -File)
if (!$files.Count) { throw 'No usable Windows output' }
$files | ForEach-Object { "$((Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())  $($_.Name)" } | Set-Content -Encoding ascii (Join-Path $dist 'Windows-SHA256SUMS.txt')
if ($env:GITHUB_STEP_SUMMARY) {
    Add-Content $env:GITHUB_STEP_SUMMARY "### Windows packaging`n`nNative installer failures: $($missing -join ', ')`n`nOutputs: $($files.Name -join ', ')`n`nNo runtime installation test was performed."
}
