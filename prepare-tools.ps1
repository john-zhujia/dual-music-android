[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$projectRoot = $PSScriptRoot
$workspaceRoot = Split-Path -Parent $projectRoot
$labRoot = Join-Path $workspaceRoot '.rea-lab'

function Test-JavaRoot {
    param([string]$Candidate)
    if ([string]::IsNullOrWhiteSpace($Candidate) -or -not (Test-Path -LiteralPath $Candidate -PathType Container)) {
        return $false
    }
    foreach ($javaTool in @('java.exe', 'javac.exe', 'jar.exe', 'keytool.exe')) {
        if (-not (Test-Path -LiteralPath (Join-Path $Candidate "bin\$javaTool") -PathType Leaf)) {
            return $false
        }
    }
    return $true
}

function Resolve-JavaRoot {
    if (Test-JavaRoot $env:JAVA_HOME) {
        return [IO.Path]::GetFullPath($env:JAVA_HOME)
    }

    $portableJdkDir = Join-Path $labRoot 'jdk'
    $preferred = Join-Path $portableJdkDir 'jdk-21.0.12.1+1'
    if (Test-JavaRoot $preferred) {
        return $preferred
    }
    if (Test-Path -LiteralPath $portableJdkDir -PathType Container) {
        foreach ($dir in @(Get-ChildItem -LiteralPath $portableJdkDir -Directory -Filter 'jdk*' | Sort-Object Name -Descending)) {
            if (Test-JavaRoot $dir.FullName) {
                return $dir.FullName
            }
        }
    }

    $javacCmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($null -ne $javacCmd) {
        $binDir = Split-Path -Parent $javacCmd.Source
        $fromPath = Split-Path -Parent $binDir
        if (Test-JavaRoot $fromPath) {
            return $fromPath
        }
    }

    throw 'JDK 17/21+ was not found. Please install JDK 21 (or 17+) and set JAVA_HOME (or add bin\javac.exe to PATH).'
}

function Find-BuildToolsDir {
    param([string]$SdkCandidate)
    $btParent = Join-Path $SdkCandidate 'build-tools'
    if (-not (Test-Path -LiteralPath $btParent -PathType Container)) { return $null }

    $preferred = Join-Path $btParent '35.0.0'
    $dirs = @()
    if (Test-Path -LiteralPath $preferred -PathType Container) {
        $dirs += Get-Item -LiteralPath $preferred
    }
    $dirs += @(Get-ChildItem -LiteralPath $btParent -Directory -Filter '35.*' | Where-Object { $_.Name -ne '35.0.0' } | Sort-Object Name -Descending)

    foreach ($dir in $dirs) {
        $ok = $true
        foreach ($req in @('aapt2.exe', 'zipalign.exe', 'lib\d8.jar', 'lib\apksigner.jar')) {
            if (-not (Test-Path -LiteralPath (Join-Path $dir.FullName $req) -PathType Leaf)) {
                $ok = $false
                break
            }
        }
        if ($ok) { return $dir.FullName }
    }
    return $null
}

function Test-AndroidSdkRoot {
    param([string]$Candidate)
    if ([string]::IsNullOrWhiteSpace($Candidate) -or -not (Test-Path -LiteralPath $Candidate -PathType Container)) {
        return $false
    }
    $androidJar = Join-Path $Candidate 'platforms\android-35\android.jar'
    if (-not (Test-Path -LiteralPath $androidJar -PathType Leaf)) {
        return $false
    }
    return $null -ne (Find-BuildToolsDir $Candidate)
}

function Expand-VerifiedSdkArchive {
    param([string]$Archive, [string]$Sha1, [string]$Destination, [string[]]$RequiredFiles)
    if (-not (Test-Path -LiteralPath $Archive -PathType Leaf)) {
        throw "Missing SDK archive: $Archive. Install Android SDK Platform 35 and Build Tools 35.0.0 and set ANDROID_HOME as described in README.md."
    }
    $actualHash = (Get-FileHash -LiteralPath $Archive -Algorithm SHA1).Hash
    if ($actualHash -ne $Sha1) { throw "SDK checksum mismatch: $Archive" }

    $allPresent = $true
    foreach ($required in $RequiredFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Destination $required) -PathType Leaf)) { $allPresent = $false }
    }
    if ($allPresent) { return }

    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $destinationPrefix = [IO.Path]::GetFullPath($Destination).TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    $workspacePrefix = [IO.Path]::GetFullPath($workspaceRoot).TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if (-not $destinationPrefix.StartsWith($workspacePrefix, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'SDK extraction must remain within the workspace.'
    }
    [IO.Directory]::CreateDirectory($Destination) | Out-Null
    $archiveFile = [IO.Compression.ZipFile]::OpenRead($Archive)
    try {
        foreach ($entry in $archiveFile.Entries) {
            $name = $entry.FullName.Replace('\', '/')
            $separator = $name.IndexOf('/')
            if ($separator -lt 0) { continue }
            $relative = $name.Substring($separator + 1)
            if ($relative.Length -eq 0) { continue }
            $target = [IO.Path]::GetFullPath((Join-Path $Destination $relative))
            if (-not $target.StartsWith($destinationPrefix, [StringComparison]::OrdinalIgnoreCase)) {
                throw "Unsafe SDK archive entry: $name"
            }
            if ($name.EndsWith('/')) { [IO.Directory]::CreateDirectory($target) | Out-Null; continue }
            [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target)) | Out-Null
            [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
        }
    } finally { $archiveFile.Dispose() }
    foreach ($required in $RequiredFiles) {
        if (-not (Test-Path -LiteralPath (Join-Path $Destination $required) -PathType Leaf)) {
            throw "SDK archive did not provide required file: $required"
        }
    }
}

$javaRoot = Resolve-JavaRoot

$sdkRoot = $null
foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)) {
    if (Test-AndroidSdkRoot $candidate) {
        $sdkRoot = [IO.Path]::GetFullPath($candidate)
        break
    }
}

if ($null -eq $sdkRoot) {
    $portableSdk = Join-Path $labRoot 'android-sdk'
    if (Test-AndroidSdkRoot $portableSdk) {
        $sdkRoot = $portableSdk
    } else {
        $platformZip = Join-Path $labRoot 'android-platform35.zip'
        $buildToolsZip = Join-Path $labRoot 'android-build-tools35.zip'
        if ((Test-Path -LiteralPath $platformZip -PathType Leaf) -and (Test-Path -LiteralPath $buildToolsZip -PathType Leaf)) {
            $platformRoot = Join-Path $portableSdk 'platforms\android-35'
            $buildToolsRoot = Join-Path $portableSdk 'build-tools\35.0.0'
            Expand-VerifiedSdkArchive -Archive $platformZip `
                -Sha1 '0bb560a90a7a2cbd0dd8348224d518b638fe7949' -Destination $platformRoot `
                -RequiredFiles @('android.jar')
            Expand-VerifiedSdkArchive -Archive $buildToolsZip `
                -Sha1 'af059bb67cf7786f45ee0db85e2d24985df1b4b6' -Destination $buildToolsRoot `
                -RequiredFiles @('aapt2.exe', 'zipalign.exe', 'lib\d8.jar', 'lib\apksigner.jar')
            $sdkRoot = $portableSdk
        }
    }
}

if ($null -eq $sdkRoot) {
    throw 'Android SDK Platform 35 (platforms\android-35\android.jar) and Build Tools 35.0.0 were not found. Please install them via Android SDK Manager and set ANDROID_HOME (or ANDROID_SDK_ROOT).'
}

$buildToolsDir = Find-BuildToolsDir $sdkRoot

[pscustomobject]@{
    JavaRoot = $javaRoot
    AndroidJar = Join-Path $sdkRoot 'platforms\android-35\android.jar'
    BuildToolsRoot = $buildToolsDir
    SdkRoot = $sdkRoot
}
