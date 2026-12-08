# Runs the backend API tests against an isolated, throwaway data folder.
#   powershell -ExecutionPolicy Bypass -File tests\run_api_tests.ps1
# Uses build\test-data (wiped first) and a config path that never exists, so the AI is always
# offline here and your real data\ folder and config.txt are never touched.
# Steps: compile -> start server -> api_compat.ps1 -> api_features.ps1 -Phase 1
#        -> restart server on the same data -> api_features.ps1 -Phase 2 -> compare HTTP codes.
param([int]$Port = 8091, [switch]$UpdateExpected)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $data = 'build\test-data'
    $work = 'build\test-work'
    $out = 'build\test-output'
    $classes = 'build\test-classes'
    foreach ($dir in @($data, $work, $out, $classes)) {
        if (Test-Path $dir) { Remove-Item -Recurse -Force $dir }
        New-Item -ItemType Directory -Force $dir | Out-Null
    }
    $noConfig = Join-Path $work 'no-config.txt'          # never created: AI offline on purpose

    Write-Host "Compiling..."
    $sources = (Get-ChildItem -Recurse src -Filter *.java).FullName
    & javac -encoding UTF-8 -d $classes $sources
    if ($LASTEXITCODE -ne 0) { throw "Compilation failed." }

    function Stop-TestServer {
        Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
            Where-Object { $_.CommandLine -like "*--port=$Port*" -and $_.CommandLine -like "*test-data*" } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
        Start-Sleep -Milliseconds 800
    }

    function Start-TestServer([string]$log) {
        if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) {
            throw "Port $Port is already in use. Stop that program or pass -Port <other>."
        }
        Start-Process java -ArgumentList '-cp', $classes, 'smartquizstudytutor.SmartQuizStudyTutor', '--server',
            "--port=$Port", "--data=$data", "--config=$noConfig" -RedirectStandardOutput "$out\$log.log" `
            -RedirectStandardError "$out\$log.err" -WindowStyle Hidden | Out-Null
        for ($i = 0; $i -lt 30; $i++) {
            Start-Sleep -Milliseconds 500
            $health = & curl.exe -s "http://localhost:$Port/api/health"
            if ($health -like '*"ok":true*') { return }
        }
        throw "Server did not start. See $out\$log.log"
    }

    # Extracts the HTTP status codes, in order, from a script's output.
    function Get-Codes([string]$file) {
        Get-Content $file | ForEach-Object {
            if ($_ -match '^HTTP (\d{3})$') { $Matches[1] }
            elseif ($_ -match '^=== .* -> HTTP (\d{3})$') { $Matches[1] }
        }
    }

    Stop-TestServer
    Start-TestServer 'server-run1'
    & "$PSScriptRoot\api_compat.ps1" -Port $Port *>&1 | Out-File "$out\compat.txt" -Encoding utf8
    & "$PSScriptRoot\api_features.ps1" -Port $Port -Phase 1 *>&1 | Out-File "$out\features-phase1.txt" -Encoding utf8
    Stop-TestServer
    Write-Host "Restarting the server on the same data..."
    Start-TestServer 'server-run2'
    $env:FULL = '1'
    & "$PSScriptRoot\api_features.ps1" -Port $Port -Phase 2 *>&1 | Out-File "$out\features-phase2.txt" -Encoding utf8
    $env:FULL = ''
    Stop-TestServer

    $failed = 0
    foreach ($name in @('compat', 'features-phase1', 'features-phase2')) {
        $actual = @(Get-Codes "$out\$name.txt")
        $expectedFile = "$PSScriptRoot\expected\$name.codes.txt"
        if ($UpdateExpected) {
            New-Item -ItemType Directory -Force "$PSScriptRoot\expected" | Out-Null
            Set-Content $expectedFile $actual -Encoding ascii
            Write-Host "UPDATED $name ($($actual.Count) requests)"
            continue
        }
        $expected = @(Get-Content $expectedFile)
        $diff = Compare-Object $expected $actual -SyncWindow 0
        if ($expected.Count -eq $actual.Count -and -not $diff) {
            Write-Host "PASS $name ($($actual.Count) requests, status codes as expected)"
        } else {
            $failed++
            Write-Host "FAIL $name - expected $($expected.Count) codes, got $($actual.Count). Compare $out\$name.txt with $expectedFile"
        }
    }
    foreach ($check in @(
            @('features-phase1', '>> next question differs from wrong one: True'),
            @('features-phase1', ">> mistake notebook top entry: Q001 answer 'zzz wrong'"),
            @('features-phase2', 'QZ00001 PRACTICE WIX1002'),
            @('features-phase2', 'Recurring mistakes / possible misconceptions'))) {
        if (Select-String -Path "$out\$($check[0]).txt" -SimpleMatch $check[1] -Quiet) {
            Write-Host "PASS content: $($check[1])"
        } else {
            $failed++
            Write-Host "FAIL content: '$($check[1])' not found in $($check[0]).txt"
        }
    }
    Write-Host "Full outputs: $root\$out"
    if ($failed -gt 0) { Write-Host "$failed check(s) FAILED"; exit 1 }
    Write-Host "ALL API TESTS PASSED"
}
finally {
    Pop-Location
}
