# Uploads the desktop update signing key (Tauri updater) to the GitHub Secrets of the
# Kinovna/kinovna-clients repository so that the "Clients" workflow signs the desktop packages and releases latest.json.
# The key lives outside the repository: %USERPROFILE%\.kinovna\desktop-updater (back it up – the public part
# is in tauri.conf.json and without the private one already installed apps will not accept further updates).
#   scripts\set-desktop-secrets.ps1
param([string]$Repo = 'Kinovna/kinovna-clients')

$ErrorActionPreference = 'Stop'
$key = Join-Path $env:USERPROFILE '.kinovna\desktop-updater\kinovna-updater.key'
if (-not (Test-Path $key)) { throw "Key not found: $key" }

# the repo belongs to the Kinovna organization, the maintainer account is used (the default gh account may be a different one)
$env:GH_TOKEN = (gh auth token -u michalss)
(Get-Content $key -Raw).Trim() | gh secret set TAURI_SIGNING_PRIVATE_KEY -R $Repo
gh secret list -R $Repo
Write-Host "`nDone: the Clients workflow will now sign desktop updates." -ForegroundColor Green
