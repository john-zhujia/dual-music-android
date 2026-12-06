[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$projectRoot = $PSScriptRoot
$workspaceRoot = Split-Path -Parent $projectRoot

function Test-TestJavaRoot {
    param([string]$Candidate)
    if ([string]::IsNullOrWhiteSpace($Candidate) -or -not (Test-Path -LiteralPath $Candidate -PathType Container)) {
        return $false
    }
    return (Test-Path -LiteralPath (Join-Path $Candidate 'bin\java.exe') -PathType Leaf) -and
           (Test-Path -LiteralPath (Join-Path $Candidate 'bin\javac.exe') -PathType Leaf)
}

function Resolve-TestJavaRoot {
    if (Test-TestJavaRoot $env:JAVA_HOME) {
        return [IO.Path]::GetFullPath($env:JAVA_HOME)
    }

    $portableJdkDir = Join-Path $workspaceRoot '.rea-lab\jdk'
    $preferred = Join-Path $portableJdkDir 'jdk-21.0.12.1+1'
    if (Test-TestJavaRoot $preferred) {
        return $preferred
    }
    if (Test-Path -LiteralPath $portableJdkDir -PathType Container) {
        foreach ($dir in @(Get-ChildItem -LiteralPath $portableJdkDir -Directory -Filter 'jdk*' | Sort-Object Name -Descending)) {
            if (Test-TestJavaRoot $dir.FullName) {
                return $dir.FullName
            }
        }
    }

    $javacCmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($null -ne $javacCmd) {
        $binDir = Split-Path -Parent $javacCmd.Source
        $fromPath = Split-Path -Parent $binDir
        if (Test-TestJavaRoot $fromPath) {
            return $fromPath
        }
    }

    throw 'JDK 17/21+ was not found. Please install JDK 21 (or 17+) and set JAVA_HOME (or add bin\javac.exe to PATH).'
}

$javaRoot = Resolve-TestJavaRoot
$java = Join-Path $javaRoot 'bin\java.exe'
$javac = Join-Path $javaRoot 'bin\javac.exe'
$testsRoot = Join-Path $projectRoot 'tests'
$libraryRoot = Join-Path $projectRoot 'libs'
foreach ($required in @($java, $javac, (Join-Path $libraryRoot 'json-20240303.jar'),
        (Join-Path $libraryRoot 'zxing-core-3.5.3.jar'))) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing test prerequisite: $required" }
}
if (-not (Test-Path -LiteralPath $testsRoot -PathType Container)) { throw "Missing tests directory: $testsRoot" }
$allTests = @(Get-ChildItem -LiteralPath $testsRoot -Filter '*.java' -File -Recurse | Sort-Object FullName)
$entryTests = @($allTests | Where-Object {
    $_.Name -like '*Test.java' -and
    (Get-Content -LiteralPath $_.FullName -Raw) -match 'public\s+static\s+void\s+main\s*\('
})
if ($entryTests.Count -eq 0) { throw 'No *Test.java classes with public static void main were found.' }

$sourceFiles = @()
foreach ($sourcePackage in @('core', 'providers')) {
    $sourceRoot = Join-Path $projectRoot "app\src\main\java\app\dualmusic\$sourcePackage"
    if (Test-Path -LiteralPath $sourceRoot -PathType Container) {
        $sourceFiles += @(Get-ChildItem -LiteralPath $sourceRoot -Filter '*.java' -File -Recurse |
            Sort-Object FullName | ForEach-Object { $_.FullName })
    }
}
$themeSource = Join-Path $projectRoot 'app\src\main\java\app\dualmusic\android\HarborTheme.java'
if (Test-Path -LiteralPath $themeSource -PathType Leaf) { $sourceFiles += $themeSource }
$sourceFiles += @($allTests | ForEach-Object { $_.FullName })
$testRun = 'tests-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$runRoot = Join-Path (Join-Path $projectRoot '.local-build') $testRun
$classesRoot = Join-Path $runRoot 'classes'
[IO.Directory]::CreateDirectory($classesRoot) | Out-Null
$jars = @(Get-ChildItem -LiteralPath $libraryRoot -Filter '*.jar' -File | Sort-Object Name | ForEach-Object { $_.FullName })
$classpath = $jars -join [IO.Path]::PathSeparator
$sourceList = Join-Path $runRoot 'java-sources.txt'
$quotedSources = @($sourceFiles | ForEach-Object { '"' + $_.Replace('\', '/') + '"' })
[IO.File]::WriteAllLines($sourceList, $quotedSources, [Text.UTF8Encoding]::new($false))
& $javac --release 8 -Xlint:-options -encoding UTF-8 -classpath $classpath -d $classesRoot ('@' + $sourceList)
if ($LASTEXITCODE -ne 0) { throw "Test compilation failed ($LASTEXITCODE)." }
$testClasspath = (@($classesRoot) + $jars) -join [IO.Path]::PathSeparator
$passed = 0
foreach ($test in $entryTests) {
    $testText = Get-Content -LiteralPath $test.FullName -Raw
    $packageMatch = [regex]::Match($testText, '(?m)^\s*package\s+([\w.]+)\s*;')
    $className = $test.BaseName
    if ($packageMatch.Success) { $className = $packageMatch.Groups[1].Value + '.' + $className }
    Write-Host "RUN $className"
    & $java -ea -cp $testClasspath $className
    if ($LASTEXITCODE -ne 0) { throw "Test failed ($LASTEXITCODE): $className" }
    $passed++
}
Write-Host "PASS: $passed Java test entry points."
