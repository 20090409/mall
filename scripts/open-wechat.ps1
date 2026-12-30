param([switch]$SkipBuild, [string]$CliPath = '')
$ErrorActionPreference = 'Stop'
$MallRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not $SkipBuild) { & (Join-Path $PSScriptRoot 'build-weixin.ps1') }
$WeixinOutput = Join-Path $MallRoot 'customer\dist\build\mp-weixin'
if (-not (Test-Path -LiteralPath (Join-Path $WeixinOutput 'project.config.json'))) { throw 'Build the mini-program first with scripts\build-weixin.ps1.' }
if (-not $CliPath) {
    $WeixinLink = Join-Path $env:APPDATA 'Microsoft\Windows\Start Menu\Programs\微信开发者工具\微信开发者工具.lnk'
    if (Test-Path -LiteralPath $WeixinLink) {
        $LinkReader = New-Object -ComObject WScript.Shell
        $LinkTarget = $LinkReader.CreateShortcut($WeixinLink).TargetPath
        $CliPath = Join-Path (Split-Path -Parent $LinkTarget) 'cli.bat'
    }
}
if (-not $CliPath -or -not (Test-Path -LiteralPath $CliPath)) { throw 'WeChat DevTools CLI not found. Pass -CliPath or manually import customer\dist\build\mp-weixin.' }
$PreviousErrorAction = $ErrorActionPreference
try {
    $ErrorActionPreference = 'Continue'
    $CliOutput = @(& $CliPath open --project $WeixinOutput 2>&1)
    $CliResult = $LASTEXITCODE
} finally { $ErrorActionPreference = $PreviousErrorAction }
$CliOutput | ForEach-Object { Write-Host $_ }
if ($CliResult -ne 0 -or ($CliOutput -join "`n") -match 'service port disabled|服务端口已关闭|\[error\]') { throw 'Open WeChat DevTools Settings > Security Settings > Service Port, then retry; or import the output folder manually.' }
