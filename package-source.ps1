[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$projectRoot = [IO.Path]::GetFullPath($PSScriptRoot)
$distRoot = Join-Path $projectRoot 'dist'
[IO.Directory]::CreateDirectory($distRoot) | Out-Null
$output = Join-Path $distRoot 'dual-music-source.zip'
# Explicit source directories exclude local signing keys, tool runtimes and generated packages.
$entries = @()
foreach ($directory in @('app','tests','device-tests','libs','licenses','docs')) {
    $path = Join-Path $projectRoot $directory
    if (Test-Path -LiteralPath $path -PathType Container) {
        $entries += @(Get-ChildItem -LiteralPath $path -File -Recurse)
    }
}
$entries += @(Get-ChildItem -LiteralPath $projectRoot -File | Where-Object {
    $_.Extension -in @('.md','.ps1') -or $_.Name -eq 'LICENSE'
})
$entries = @($entries | Where-Object { $_.Extension -notin @('.apk','.class','.keystore','.jks') } | Sort-Object FullName -Unique)
Add-Type -AssemblyName System.IO.Compression
$stream = [IO.File]::Open($output,[IO.FileMode]::Create,[IO.FileAccess]::Write)
try {
    $archive = [IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create,$false)
    try {
        foreach ($file in $entries) {
            $relative = [IO.Path]::GetRelativePath($projectRoot,$file.FullName).Replace('\','/')
            if ($relative.StartsWith('../')) { throw 'Source package path escaped the project.' }
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$file.FullName,$relative,[IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally { $archive.Dispose() }
} finally { $stream.Dispose() }
Write-Host "Source: $output ($($entries.Count) files)"
Write-Host "SHA256: $((Get-FileHash -LiteralPath $output -Algorithm SHA256).Hash)"
