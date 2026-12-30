param([string]$AppId = '', [string]$ApiBaseUrl = '', [switch]$Release)
$ErrorActionPreference = 'Stop'
$MallRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$LocalPath = Join-Path $MallRoot 'config\weixin.local.json'
$LocalConfig = if (Test-Path -LiteralPath $LocalPath) { Get-Content -LiteralPath $LocalPath -Raw -Encoding UTF8 | ConvertFrom-Json } else { $null }
if (-not $AppId -and $LocalConfig) { $AppId = $LocalConfig.appId }
if (-not $ApiBaseUrl -and $LocalConfig) { $ApiBaseUrl = $LocalConfig.apiBaseUrl }
if (-not $AppId) { $AppId = 'touristappid' }
if (-not $ApiBaseUrl) { $ApiBaseUrl = 'http://127.0.0.1:8088' }
if ($AppId -ne 'touristappid' -and $AppId -notmatch '^wx[a-zA-Z0-9]{16}$') { throw 'AppID must be wx followed by 16 characters, or touristappid for local development.' }
$ApiUri = $null
if (-not [Uri]::TryCreate($ApiBaseUrl, [UriKind]::Absolute, [ref]$ApiUri) -or $ApiUri.Scheme -notin @('http','https')) { throw 'API address must be an absolute http/https URL.' }
if ($Release -and ($AppId -eq 'touristappid' -or $ApiUri.Scheme -ne 'https')) { throw 'Release build requires your own AppID and HTTPS API domain.' }
$PreviousApi = $env:VITE_API_BASE_URL
Push-Location -LiteralPath (Join-Path $MallRoot 'customer')
try {
    $env:VITE_API_BASE_URL = $ApiBaseUrl.TrimEnd('/')
    & npm.cmd run build:mp-weixin
    if ($LASTEXITCODE -ne 0) { throw 'WeChat mini-program build failed.' }
} finally {
    if ($null -eq $PreviousApi) { Remove-Item Env:VITE_API_BASE_URL -ErrorAction SilentlyContinue } else { $env:VITE_API_BASE_URL = $PreviousApi }
    Pop-Location
}
$OutputPath = Join-Path $MallRoot 'customer\dist\build\mp-weixin'
$ProjectPath = Join-Path $OutputPath 'project.config.json'
$WeixinProject = Get-Content -LiteralPath $ProjectPath -Raw -Encoding UTF8 | ConvertFrom-Json
$WeixinProject.appid = $AppId
$WeixinProject.projectname = 'xiaofu-mall'
[IO.File]::WriteAllText($ProjectPath, ($WeixinProject | ConvertTo-Json -Depth 30), [Text.UTF8Encoding]::new($false))
$PrivateProject = @{description='Local development settings; not an uploaded merchant configuration'; projectname='xiaofu-mall'; setting=@{urlCheck=[bool]$Release}}
[IO.File]::WriteAllText((Join-Path $OutputPath 'project.private.config.json'), ($PrivateProject | ConvertTo-Json -Depth 10), [Text.UTF8Encoding]::new($false))
Write-Host "Import this folder into WeChat DevTools: $OutputPath"
Write-Host "API: $ApiBaseUrl"
if (-not $Release) { Write-Host 'Local development only: domain verification disabled in the private project settings.' }
