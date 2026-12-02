# Stop: run `mvn -q test`. On failure, exit 2 with the failing test names so Claude
# keeps working instead of stopping on red tests.
$ErrorActionPreference = 'Stop'

# Safety valve: after this many consecutive blocked stops in one session, let Claude
# stop anyway so a test it can't fix doesn't loop forever.
$MaxConsecutiveBlocks = 3

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json
} catch {
    $payload = $null
}

$projectDir = $env:CLAUDE_PROJECT_DIR
if (-not $projectDir -and $payload) { $projectDir = $payload.cwd }

# No Maven project yet (early spec phase) -> nothing to test.
if (-not (Test-Path (Join-Path $projectDir 'pom.xml'))) { exit 0 }

$sessionId = 'nosession'
if ($payload -and $payload.session_id) { $sessionId = $payload.session_id }
$counterFile = Join-Path $env:TEMP "actiontrack-stop-hook-$sessionId.count"

$started = Get-Date
Push-Location $projectDir
try {
    # PS 5.1 wraps native stderr lines as errors; don't let that abort the script.
    $ErrorActionPreference = 'Continue'
    $output = & mvn -q test 2>&1 | Out-String
    $code = $LASTEXITCODE
} finally {
    Pop-Location
}

if ($code -eq 0) {
    Remove-Item $counterFile -ErrorAction SilentlyContinue
    exit 0
}

$count = 0
if (Test-Path $counterFile) { $count = [int](Get-Content $counterFile -Raw) }
$count++
if ($count -gt $MaxConsecutiveBlocks) {
    Remove-Item $counterFile -ErrorAction SilentlyContinue
    [Console]::Error.WriteLine("mvn test still failing after $MaxConsecutiveBlocks attempts; allowing stop.")
    exit 1
}
Set-Content -Path $counterFile -Value $count

# Collect failing tests from the surefire reports written by this run.
$failed = @()
$reportDir = Join-Path $projectDir 'target\surefire-reports'
if (Test-Path $reportDir) {
    Get-ChildItem $reportDir -Filter 'TEST-*.xml' |
        Where-Object { $_.LastWriteTime -ge $started.AddSeconds(-2) } |
        ForEach-Object {
            [xml]$xml = Get-Content $_.FullName -Raw
            foreach ($tc in $xml.SelectNodes('//testcase[failure or error]')) {
                $failed += "$($tc.classname)#$($tc.name)"
            }
        }
}

$msg = "mvn test failed (attempt $count of $MaxConsecutiveBlocks). Fix these before stopping:`n"
if ($failed.Count -gt 0) {
    $msg += ($failed | Sort-Object -Unique | ForEach-Object { "  - $_" }) -join "`n"
} else {
    # Compile errors or other build failures: no reports, show the tail of the log.
    $tail = ($output -split "`r?`n" | Where-Object { $_.Trim() } | Select-Object -Last 30) -join "`n"
    $msg += "No surefire failures found (build/compile error?). Last output:`n$tail"
}

[Console]::Error.WriteLine($msg)
exit 2
