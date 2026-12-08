# Focused check of the topic mastery thresholds. No server, no data files.
#   powershell -ExecutionPolicy Bypass -File tests\run_mastery_check.ps1
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $classes = 'build\test-classes'
    $checks = 'build\test-classes-checks'
    foreach ($dir in @($classes, $checks)) {
        if (Test-Path $dir) { Remove-Item -Recurse -Force $dir }
        New-Item -ItemType Directory -Force $dir | Out-Null
    }
    & javac -encoding UTF-8 -d $classes (Get-ChildItem -Recurse src -Filter *.java).FullName
    if ($LASTEXITCODE -ne 0) { Write-Host "Compilation failed."; exit 1 }
    & javac -encoding UTF-8 -cp $classes -d $checks "$PSScriptRoot\java\MasteryThresholdCheck.java"
    if ($LASTEXITCODE -ne 0) { Write-Host "Compilation of the check failed."; exit 1 }
    & java -cp "$classes;$checks" MasteryThresholdCheck
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
