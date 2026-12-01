# Uploads the Android signing key to the GitHub Secrets of the Kinovna/kinovna-clients repository so that the
# "Clients" workflow (.github/workflows/clients.yml) signs the APKs for phone and Android TV.
# The key lives outside the repository: %USERPROFILE%\.kinovna\android-signing (back it up, without it
# an app update with the same signature cannot be released).
#   scripts\set-android-secrets.ps1
param([string]$Repo = 'Kinovna/kinovna-clients')

$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:USERPROFILE '.kinovna\android-signing'
$jks = Join-Path $dir 'kinovna-release.jks'
$props = Join-Path $dir 'keystore.properties'
if (-not (Test-Path $jks) -or -not (Test-Path $props)) { throw "Key not found in $dir" }

$values = @{}
foreach ($line in Get-Content $props) {
    if ($line -match '^([^=]+)=(.*)$') { $values[$Matches[1]] = $Matches[2] }
}

[Convert]::ToBase64String([IO.File]::ReadAllBytes($jks)) | gh secret set ANDROID_KEYSTORE_BASE64 -R $Repo
$values['storePassword'] | gh secret set ANDROID_KEYSTORE_PASSWORD -R $Repo
$values['keyPassword'] | gh secret set ANDROID_KEY_PASSWORD -R $Repo
$values['keyAlias'] | gh secret set ANDROID_KEY_ALIAS -R $Repo
gh secret list -R $Repo
Write-Host "`nDone: the Clients workflow will now sign the APKs with your key." -ForegroundColor Green
