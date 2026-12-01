# Apple client preview without a Mac: runs the "Apple - preview" workflow (iPhone and Apple TV simulators
# in GitHub Actions) against the public server address, waits for it and downloads screenshots, video and log
# into clients\apple\build\preview.
#   .\scripts\apple-preview.ps1 [-Language cs|sk|en]
#   .\scripts\apple-preview.ps1 -Tunnel [-Server http://host:8096]   # server without a public address
# -Tunnel opens a temporary Cloudflare tunnel (trycloudflare.com) and closes it after the run.
# On first run it asks for the test user and stores it in GitHub secrets.
# The workflow is disabled for now (macOS minutes are billed 10x); to enable:
#   gh workflow enable apple-preview.yml -R Kinovna/kinovna-clients
param(
    [string]$Server = $(if ($env:KINOVNA_TV_SERVER) { $env:KINOVNA_TV_SERVER } else { [Environment]::GetEnvironmentVariable('KINOVNA_TV_SERVER', 'User') }),
    [switch]$Tunnel,
    [ValidateSet('cs', 'sk', 'en')][string]$Language = 'cs'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$workflow = 'apple-preview.yml'
if ($Tunnel -and -not $PSBoundParameters.ContainsKey('Server')) {
    $deploy = if ($env:KINOVNA_DEPLOY_SERVER) { $env:KINOVNA_DEPLOY_SERVER } else { [Environment]::GetEnvironmentVariable('KINOVNA_DEPLOY_SERVER', 'User') }
    $Server = "http://$(($deploy -split '@')[-1]):8096"
}

function Invoke-Native {
    $rest = @($args | Select-Object -Skip 1)
    & $args[0] @rest
    if ($LASTEXITCODE -ne 0) { throw "$($args[0]) exited with code $LASTEXITCODE" }
}

function Wait-Health([string]$url) {
    for ($i = 0; $i -lt 30; $i++) {
        try { Invoke-RestMethod "$url/health" -TimeoutSec 5 | Out-Null; return } catch { Start-Sleep 2 }
    }
    throw "Server not responding ($url/health)"
}

# --- test account in GitHub secrets ---
$secrets = (gh secret list --json name | ConvertFrom-Json).name
if ($secrets -notcontains 'KINOVNA_PREVIEW_USER') {
    $user = Read-Host 'Kinovna test user (e.g. preview)'
    Invoke-Native gh secret set KINOVNA_PREVIEW_USER --body $user
}
if ($secrets -notcontains 'KINOVNA_PREVIEW_PASSWORD') {
    $secure = Read-Host 'Test user password' -AsSecureString
    $plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
    $plain | gh secret set KINOVNA_PREVIEW_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'Storing the password in GitHub secrets failed' }
}

# --- tunnel (only with -Tunnel) ---
$process = $null
$url = $Server.TrimEnd('/')
if ($Tunnel) {
    if (-not (Get-Command cloudflared -ErrorAction SilentlyContinue)) {
        Write-Host 'Installing cloudflared…' -ForegroundColor Cyan
        Invoke-Native winget install --id Cloudflare.cloudflared -e --accept-source-agreements --accept-package-agreements
        $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
    }
    $log = Join-Path $env:TEMP 'kinovna-preview-tunnel.log'
    Remove-Item $log -ErrorAction SilentlyContinue
    $process = Start-Process cloudflared -ArgumentList 'tunnel', '--no-autoupdate', '--url', $Server `
        -RedirectStandardError $log -WindowStyle Hidden -PassThru
}
try {
    if ($Tunnel) {
        $url = $null
        for ($i = 0; $i -lt 60 -and -not $url; $i++) {
            Start-Sleep 1
            if ((Test-Path $log) -and (Get-Content $log -Raw) -match 'https://[a-z0-9-]+\.trycloudflare\.com') { $url = $Matches[0] }
        }
        if (-not $url) { throw "The tunnel did not open, see $log" }
        Write-Host "Tunnel: $url → $Server" -ForegroundColor Cyan
    }
    Wait-Health $url

    # --- workflow ---
    $runs = { gh run list --workflow $workflow --limit 10 --json databaseId,url | ConvertFrom-Json }
    $before = @((& $runs).databaseId)
    Invoke-Native gh workflow run $workflow -f "server=$url" -f "language=$Language"
    $run = $null
    for ($i = 0; $i -lt 30 -and -not $run; $i++) {
        Start-Sleep 2
        $run = & $runs | Where-Object { $before -notcontains $_.databaseId } | Select-Object -First 1
    }
    if (-not $run) { throw 'The started workflow was not found' }
    Write-Host "Run: $($run.url)" -ForegroundColor Cyan
    gh run watch $run.databaseId --interval 15
    $ok = (gh run view $run.databaseId --json conclusion | ConvertFrom-Json).conclusion -eq 'success'
}
finally {
    if ($process) {
        Stop-Process -Id $process.Id -ErrorAction SilentlyContinue
        Write-Host 'Tunnel closed.'
    }
}

# --- result ---
$out = Join-Path $root 'apple\build\preview'
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
gh run download $run.databaseId -n apple-preview -D $out
if ($LASTEXITCODE -eq 0) {
    Write-Host "Previews: $out" -ForegroundColor Green
    Invoke-Item $out
}
if (-not $ok) { Write-Host 'The workflow did not succeed, see the run log.' -ForegroundColor Red; exit 1 }
