$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$RecordPath = Join-Path $ProjectRoot '.runtime\server.json'
if (-not (Test-Path -LiteralPath $RecordPath)) { Write-Host 'No local server PID record.'; exit 0 }
$Record = Get-Content -LiteralPath $RecordPath -Raw | ConvertFrom-Json
$ServerProcess = Get-CimInstance Win32_Process -Filter "ProcessId=$($Record.pid)"
if ($ServerProcess) {
    if ($ServerProcess.Name -notmatch '^java(w)?\.exe$' -or $ServerProcess.CommandLine -notmatch [Regex]::Escape($Record.jar) -or $Record.jar -notlike "$ProjectRoot\backend\xiaofu-server\target\*") { throw 'PID ownership verification failed. No process stopped.' }
    Stop-Process -Id $Record.pid
    Write-Host 'Stopped this project server.'
}
Remove-Item -LiteralPath $RecordPath -Force

