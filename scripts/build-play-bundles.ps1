# Builds signed AABs for Google Play (phone and Android TV) locally – for the first manual upload
# in Play Console (the API cannot upload to an app before its first release). Later releases are done by the
# Clients workflow after a tag (scripts\release-clients.ps1).
#   scripts\build-play-bundles.ps1            → out\play\kinovna-{mobile,tv}-<version>.aab
param([string]$OutDir = '')

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$android = Join-Path $root 'android'
if (-not $OutDir) { $OutDir = Join-Path $root 'out\play' }
if (-not (Test-Path (Join-Path $android 'keystore.properties'))) {
    throw 'Missing clients\android\keystore.properties (without it the AAB would be signed with the debug key)'
}

Push-Location $android
try {
    & .\gradlew.bat --no-daemon :mobile:bundleRelease :tv:bundleRelease
    if ($LASTEXITCODE -ne 0) { throw 'build failed' }
} finally { Pop-Location }

$version = [regex]::Match((Get-Content (Join-Path $android 'mobile\build.gradle.kts') -Raw), 'versionName = "([^"]+)"').Groups[1].Value
New-Item -ItemType Directory -Force $OutDir | Out-Null
foreach ($module in 'mobile', 'tv') {
    Copy-Item (Join-Path $android "$module\build\outputs\bundle\release\$module-release.aab") (Join-Path $OutDir "kinovna-$module-$version.aab") -Force
    Copy-Item (Join-Path $android "$module\build\outputs\mapping\release\mapping.txt") (Join-Path $OutDir "kinovna-$module-$version-mapping.txt") -Force
}
Get-ChildItem $OutDir | Format-Table Name, Length
Write-Host "Done: upload the AABs in Play Console (Testing → Internal testing → Create release)." -ForegroundColor Green
