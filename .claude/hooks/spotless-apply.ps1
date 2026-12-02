# PostToolUse (Edit|Write): run `mvn -q spotless:apply` after a .java file changes.
$ErrorActionPreference = 'Stop'

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json
} catch {
    exit 0
}

$filePath = [string]$payload.tool_input.file_path
if ($filePath -notmatch '(?i)\.java$') { exit 0 }

$projectDir = $env:CLAUDE_PROJECT_DIR
if (-not $projectDir) { $projectDir = $payload.cwd }

# Nothing to format with until the Maven project exists.
if (-not (Test-Path (Join-Path $projectDir 'pom.xml'))) { exit 0 }

Push-Location $projectDir
try {
    # PS 5.1 wraps native stderr lines as errors; don't let that abort the script.
    $ErrorActionPreference = 'Continue'
    $output = & mvn -q spotless:apply 2>&1 | Out-String
    $code = $LASTEXITCODE
} finally {
    Pop-Location
}

if ($code -ne 0) {
    # Non-blocking: the edit already happened; surface the problem.
    [Console]::Error.WriteLine("mvn spotless:apply failed (exit $code):`n$output")
    exit 1
}
exit 0
