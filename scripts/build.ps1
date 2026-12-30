param([switch]$SkipInstall, [switch]$SkipMiniProgram)
$ErrorActionPreference = 'Stop'
$ProjectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

function Invoke-Checked([string]$Directory, [string]$Command, [string[]]$Arguments) {
    Push-Location -LiteralPath $Directory
    try {
        & $Command @Arguments
        if ($LASTEXITCODE -ne 0) { throw "$Command failed in $Directory (exit $LASTEXITCODE)" }
    } finally { Pop-Location }
}

foreach ($Client in @('admin', 'customer')) {
    $ClientPath = Join-Path $ProjectRoot $Client
    if (-not $SkipInstall) {
        $InstallArgs = if (Test-Path -LiteralPath (Join-Path $ClientPath 'package-lock.json')) { @('ci', '--no-audit', '--no-fund') } else { @('install', '--no-audit', '--no-fund') }
        Invoke-Checked $ClientPath 'npm.cmd' $InstallArgs
    }
    Invoke-Checked $ClientPath 'npm.cmd' @('run', 'build')
}
if (-not $SkipMiniProgram) { & (Join-Path $PSScriptRoot 'build-weixin.ps1') }

$StaticRoot = Join-Path $ProjectRoot 'backend\xiaofu-server\src\main\resources\static'
$AdminDist = Join-Path $ProjectRoot 'admin\dist'
$ShopDist = Join-Path $ProjectRoot 'customer\dist\build\h5'
foreach ($Entry in @(@{Name='admin'; Source=$AdminDist}, @{Name='shop'; Source=$ShopDist})) {
    if (-not (Test-Path -LiteralPath (Join-Path $Entry.Source 'index.html'))) { throw "Build output missing: $($Entry.Source)" }
    $Destination = Join-Path $StaticRoot $Entry.Name
    New-Item -ItemType Directory -Path $Destination -Force | Out-Null
    # Remove only generated assets of this project; never delete a computed directory tree.
    $ResolvedStatic = [IO.Path]::GetFullPath($StaticRoot) + [IO.Path]::DirectorySeparatorChar
    $ResolvedDestination = [IO.Path]::GetFullPath($Destination)
    if (-not $ResolvedDestination.StartsWith($ResolvedStatic, [StringComparison]::OrdinalIgnoreCase)) { throw 'Unsafe generated asset path' }
    Get-ChildItem -LiteralPath $Destination -File -Recurse | Remove-Item -Force
    Copy-Item -Path (Join-Path $Entry.Source '*') -Destination $Destination -Recurse -Force
}
Invoke-Checked (Join-Path $ProjectRoot 'backend') 'mvn.cmd' @('-B', 'package')
Write-Host 'Built backend JAR, admin, H5, and requested mini-program output.'

