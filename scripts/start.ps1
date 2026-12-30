param([switch]$Build, [switch]$SkipInit)
$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$RuntimeRoot = Join-Path $ProjectRoot '.runtime'
New-Item -ItemType Directory -Path $RuntimeRoot -Force | Out-Null
if (-not $SkipInit) {
    & python -X utf8 (Join-Path $PSScriptRoot 'init_local.py')
    if ($LASTEXITCODE -ne 0) { throw 'Local initialization failed' }
}
if ($Build) { & (Join-Path $PSScriptRoot 'build.ps1') }
$Jars = @(Get-ChildItem -LiteralPath (Join-Path $ProjectRoot 'backend\xiaofu-server\target') -Filter 'xiaofu-server-*.jar' -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -notlike '*-sources.jar' -and $_.Name -notlike '*-tests.jar' })
if ($Jars.Count -ne 1) { throw 'Build the project first: powershell -File scripts\build.ps1' }
$Connection = Get-NetTCPConnection -LocalPort 8088 -State Listen -ErrorAction SilentlyContinue
if ($Connection) {
    try { $Health = Invoke-RestMethod 'http://127.0.0.1:8088/api/health' -TimeoutSec 3 } catch { throw 'Port 8088 is already occupied by another process' }
    if ($Health.data.app -eq 'xiaofu-mall') { Write-Host 'School uniform mall is already running at http://127.0.0.1:8088'; exit 0 }
    throw 'Port 8088 is occupied; no existing process has been stopped'
}
$ConfigPath = (Join-Path $ProjectRoot 'config\local.properties').Replace('\', '/')
$JavaArguments = @('-Dfile.encoding=UTF-8', '-Duser.timezone=Asia/Shanghai', '-jar', ('"' + $Jars[0].FullName + '"'), ('--spring.config.additional-location=file:' + $ConfigPath))
$Process = Start-Process -FilePath 'java.exe' -ArgumentList $JavaArguments -WorkingDirectory $ProjectRoot -WindowStyle Hidden -RedirectStandardOutput (Join-Path $RuntimeRoot 'server.out.log') -RedirectStandardError (Join-Path $RuntimeRoot 'server.err.log') -PassThru
@{pid=$Process.Id; startedAt=(Get-Date).ToString('o'); jar=$Jars[0].FullName} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $RuntimeRoot 'server.json') -Encoding UTF8
for ($Attempt=0; $Attempt -lt 60; $Attempt++) {
    Start-Sleep -Milliseconds 750
    if ($Process.HasExited) { throw 'Server exited. See .runtime\server.out.log and server.err.log' }
    try {
        $Health = Invoke-RestMethod 'http://127.0.0.1:8088/api/health' -TimeoutSec 2
        if ($Health.data.app -eq 'xiaofu-mall') {
            Write-Host 'Admin: http://127.0.0.1:8088/admin/'
            Write-Host 'Shop:  http://127.0.0.1:8088/shop/'
            Write-Host 'Payment: local MOCK mode. No real charge.'
            exit 0
        }
    } catch { }
}
throw 'Startup timed out. Check .runtime server logs.'

