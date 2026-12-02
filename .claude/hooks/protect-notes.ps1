# PreToolUse (Edit|Write|MultiEdit): block any edit to files under notes/.
# notes/ holds sample meeting notes used as test input and must stay untouched.
$ErrorActionPreference = 'Stop'

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json
} catch {
    [Console]::Error.WriteLine("protect-notes hook: could not parse hook input: $_")
    exit 1
}

$filePath = $payload.tool_input.file_path
if (-not $filePath) { exit 0 }

$projectDir = $env:CLAUDE_PROJECT_DIR
if (-not $projectDir) { $projectDir = $payload.cwd }
if (-not $projectDir) { $projectDir = (Get-Location).Path }
$baseDir = $payload.cwd
if (-not $baseDir) { $baseDir = $projectDir }

# Resolve relative paths against the session cwd, then normalise.
if (-not [System.IO.Path]::IsPathRooted($filePath)) {
    $filePath = Join-Path $baseDir $filePath
}
$full  = [System.IO.Path]::GetFullPath($filePath).Replace('/', '\')
$notes = [System.IO.Path]::GetFullPath((Join-Path $projectDir 'notes')).Replace('/', '\').TrimEnd('\') + '\'

if ($full.StartsWith($notes, [System.StringComparison]::OrdinalIgnoreCase)) {
    [Console]::Error.WriteLine("notes/ is read-only test input (blocked edit to $full)")
    exit 2
}

exit 0
