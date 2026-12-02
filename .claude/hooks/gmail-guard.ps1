# PreToolUse (mcp__gmail__.*): drafts and reads only. Never send.
$ErrorActionPreference = 'Stop'

try {
    $payload = [Console]::In.ReadToEnd() | ConvertFrom-Json
} catch {
    [Console]::Error.WriteLine("gmail-guard hook: could not parse hook input: $_")
    exit 2   # fail closed: if we can't tell what the tool is, don't let it run
}

$tool = [string]$payload.tool_name
$name = $tool -replace '^mcp__gmail__', ''

# Checked first, so e.g. "send_draft" is blocked even though it contains "draft".
if ($name -match '(?i)send') {
    [Console]::Error.WriteLine("Blocked $tool - Gmail send tools are forbidden in this project. Create a draft instead.")
    exit 2
}

# Allow-list: draft tools and read-only tools.
if ($name -match '(?i)draft|read|get|list|search|fetch') {
    exit 0
}

[Console]::Error.WriteLine("Blocked $tool - only Gmail draft/read tools are allowed in this project.")
exit 2
