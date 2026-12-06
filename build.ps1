[CmdletBinding()]
param([switch]$ToolsOnly)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$projectRoot = $PSScriptRoot
$tools = & (Join-Path $projectRoot 'prepare-tools.ps1')
$java = Join-Path $tools.JavaRoot 'bin\java.exe'
$javac = Join-Path $tools.JavaRoot 'bin\javac.exe'
$jar = Join-Path $tools.JavaRoot 'bin\jar.exe'
$keytool = Join-Path $tools.JavaRoot 'bin\keytool.exe'
$aapt2 = Join-Path $tools.BuildToolsRoot 'aapt2.exe'
$zipalign = Join-Path $tools.BuildToolsRoot 'zipalign.exe'
$d8Jar = Join-Path $tools.BuildToolsRoot 'lib\d8.jar'
$signerJar = Join-Path $tools.BuildToolsRoot 'lib\apksigner.jar'

function Invoke-BuildTool {
    param([string]$Program, [string[]]$ToolArguments)
    & $Program @ToolArguments
    if ($LASTEXITCODE -ne 0) { throw "Build tool failed ($LASTEXITCODE): $Program" }
}

Invoke-BuildTool $java @('-version')
Invoke-BuildTool $aapt2 @('version')
Invoke-BuildTool $java @('-cp', $d8Jar, 'com.android.tools.r8.D8', '--version')
Invoke-BuildTool $java @('-jar', $signerJar, 'version')
if ($ToolsOnly) { Write-Host 'Portable Android build tools verified.'; return }

$manifest = Join-Path $projectRoot 'app\src\main\AndroidManifest.xml'
$sourceRoot = Join-Path $projectRoot 'app\src\main\java'
$resourceRoot = Join-Path $projectRoot 'app\src\main\res'
$assetsRoot = Join-Path $projectRoot 'app\src\main\assets'
if (-not (Test-Path -LiteralPath $manifest -PathType Leaf)) { throw "Missing manifest: $manifest" }
[xml]$manifestXml = Get-Content -LiteralPath $manifest -Raw
$packageName = [string]$manifestXml.manifest.package
if ($packageName -ne 'app.dualmusic') { throw "Unexpected package name: $packageName; expected app.dualmusic." }
$sources = @(Get-ChildItem -LiteralPath $sourceRoot -Filter '*.java' -File -Recurse | Sort-Object FullName)
if ($sources.Count -eq 0) { throw 'No Java application sources were found.' }

$localRoot = Join-Path $projectRoot '.local-build'
$runName = 'run-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$runRoot = Join-Path $localRoot $runName
$classesRoot = Join-Path $runRoot 'classes'
$generatedRoot = Join-Path $runRoot 'generated'
$dexRoot = Join-Path $runRoot 'dex'
$distRoot = Join-Path $projectRoot 'dist'
foreach ($directory in @($runRoot, $classesRoot, $generatedRoot, $dexRoot, $distRoot)) {
    [IO.Directory]::CreateDirectory($directory) | Out-Null
}

$unsignedApk = Join-Path $runRoot 'unsigned.apk'
$alignedApk = Join-Path $runRoot 'aligned.apk'
$outputApk = Join-Path $distRoot 'dual-music-debug.apk'
$linkArguments = @('link', '-I', $tools.AndroidJar, '--manifest', $manifest,
    '--min-sdk-version', '26', '--target-sdk-version', '35', '--java', $generatedRoot,
    '-o', $unsignedApk)
if ((Test-Path -LiteralPath $resourceRoot -PathType Container) -and
        @(Get-ChildItem -LiteralPath $resourceRoot -File -Recurse).Count -gt 0) {
    $compiledResources = Join-Path $runRoot 'resources.zip'
    Invoke-BuildTool $aapt2 @('compile', '--dir', $resourceRoot, '-o', $compiledResources)
    $linkArguments += $compiledResources
}
# Windows AAPT2 can emit backslashes inside nested asset names. Add assets with
# the JDK ZIP writer below so Android AssetManager receives canonical paths.
Invoke-BuildTool $aapt2 $linkArguments

$libraryRoot = Join-Path $projectRoot 'libs'
$runtimeJars = @()
if (Test-Path -LiteralPath $libraryRoot -PathType Container) {
    # Android supplies org.json. Its desktop test implementation must not enter the APK.
    $runtimeJars = @(Get-ChildItem -LiteralPath $libraryRoot -Filter '*.jar' -File |
        Where-Object { $_.Name -notmatch '^json-' } | Sort-Object Name | ForEach-Object { $_.FullName })
}
$compileClasspath = (@($tools.AndroidJar) + $runtimeJars) -join [IO.Path]::PathSeparator
$allSources = @($sources | ForEach-Object { $_.FullName }) +
    @(Get-ChildItem -LiteralPath $generatedRoot -Filter '*.java' -File -Recurse | ForEach-Object { $_.FullName })
$sourceList = Join-Path $runRoot 'java-sources.txt'
$quotedSources = @($allSources | ForEach-Object { '"' + $_.Replace('\', '/') + '"' })
[IO.File]::WriteAllLines($sourceList, $quotedSources, [Text.UTF8Encoding]::new($false))
Invoke-BuildTool $javac @('--release', '8', '-Xlint:-options', '-encoding', 'UTF-8', '-classpath', $compileClasspath,
    '-d', $classesRoot, ('@' + $sourceList))
$appClasses = Join-Path $runRoot 'app-classes.jar'
Invoke-BuildTool $jar @('--create', '--file', $appClasses, '-C', $classesRoot, '.')
$dexArguments = @('-cp', $d8Jar, 'com.android.tools.r8.D8', '--release', '--min-api', '26',
    '--lib', $tools.AndroidJar, '--output', $dexRoot, $appClasses) + $runtimeJars
Invoke-BuildTool $java $dexArguments
$dexFiles = @(Get-ChildItem -LiteralPath $dexRoot -Filter 'classes*.dex' -File | Sort-Object Name)
if ($dexFiles.Count -eq 0) { throw 'D8 did not generate classes.dex.' }
# Only DEX bytecode is added from dependencies, never their META-INF signatures.
$updateArguments = @('--update', '--file', $unsignedApk)
foreach ($dexFile in $dexFiles) { $updateArguments += @('-C', $dexRoot, $dexFile.Name) }
if (Test-Path -LiteralPath $assetsRoot -PathType Container) {
    Copy-Item -LiteralPath $assetsRoot -Destination (Join-Path $runRoot 'assets') -Recurse
    $updateArguments += @('-C', $runRoot, 'assets')
}
Invoke-BuildTool $jar $updateArguments
Invoke-BuildTool $zipalign @('-f', '4', $unsignedApk, $alignedApk)

$keystore = Join-Path $localRoot 'debug.keystore'
if (-not (Test-Path -LiteralPath $keystore -PathType Leaf)) {
    # Workspace-local test key, not a release identity or a music-account credential.
    Invoke-BuildTool $keytool @('-genkeypair', '-keystore', $keystore, '-storepass', 'android',
        '-keypass', 'android', '-alias', 'androiddebugkey', '-dname', 'CN=Dual Music Local Debug',
        '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-storetype', 'JKS', '-noprompt')
}
Invoke-BuildTool $java @('-jar', $signerJar, 'sign', '--ks', $keystore,
    '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
    '--out', $outputApk, $alignedApk)
Invoke-BuildTool $java @('-jar', $signerJar, 'verify', '--verbose', '--print-certs', $outputApk)
Invoke-BuildTool $zipalign @('-c', '4', $outputApk)
$entryNames = @(& $jar --list --file $outputApk)
if ($LASTEXITCODE -ne 0 -or @($entryNames | Where-Object { $_.Contains('\') }).Count -gt 0) {
    throw 'Generated APK contains unreadable or noncanonical ZIP paths.'
}
if (Test-Path -LiteralPath $assetsRoot -PathType Container) {
    $assetsPrefix = [IO.Path]::GetFullPath($assetsRoot).TrimEnd('\', '/') + [IO.Path]::DirectorySeparatorChar
    foreach ($asset in @(Get-ChildItem -LiteralPath $assetsRoot -File -Recurse)) {
        $expected = 'assets/' + [IO.Path]::GetFullPath($asset.FullName).Substring($assetsPrefix.Length).Replace('\', '/')
        if ($entryNames -notcontains $expected) { throw "Missing packaged asset: $expected" }
    }
}
$badging = & $aapt2 dump badging $outputApk
if ($LASTEXITCODE -ne 0) { throw 'Unable to inspect generated APK.' }
if (-not (($badging -join "`n") -match "package: name='app\.dualmusic'")) {
    throw 'Generated APK package identity did not match app.dualmusic.'
}
if (-not (($badging -join "`n") -match "(?m)^(?:minSdkVersion|sdkVersion):'26'\s*$") -or
        -not (($badging -join "`n") -match "(?m)^targetSdkVersion:'35'\s*$")) {
    throw 'Generated APK must declare minSdk 26 and targetSdk 35.'
}
$badging | Select-String -Pattern "^package:|^(?:minSdkVersion|sdkVersion):|^targetSdkVersion:|^launchable-activity:"
$apkInfo = Get-Item -LiteralPath $outputApk
Write-Host "APK: $($apkInfo.FullName) ($($apkInfo.Length) bytes)"
Write-Host "SHA256: $((Get-FileHash -LiteralPath $outputApk -Algorithm SHA256).Hash)"
