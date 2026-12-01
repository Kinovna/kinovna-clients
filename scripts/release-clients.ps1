# Client release (Android, Android TV, desktop, LG webOS): sets the version in all clients and
# commits it. Then either:
#   - (default) creates the tag v<version> and pushes it: the build and GitHub Release are done by the
#     "Clients" workflow (.github/workflows/clients.yml), progress: gh run watch;
#   - -Local: without GitHub Actions (minutes used up): builds Android, Windows, LG webOS and Linux (WSL,
#     scripts/build-linux-desktop.sh) here and uploads them to the GitHub Release (private
#     and public repo). macOS and iOS/tvOS are not built locally, only from Actions.
#   scripts\release-clients.ps1 0.2.0
#   scripts\release-clients.ps1            # increments the last version number (0.1.0 → 0.1.1)
#   scripts\release-clients.ps1 -Local [-SkipLinux]
# If a local build fails, just run again with the same version after fixing it.
param(
    [string]$Version = '',
    [switch]$Local,
    [switch]$SkipLinux
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$repo = 'Kinovna/kinovna-clients'
$publicRepo = 'Kinovna/kinovna-releases'
$tvServer = $(if ($env:KINOVNA_TV_SERVER) { $env:KINOVNA_TV_SERVER } else { [Environment]::GetEnvironmentVariable('KINOVNA_TV_SERVER', 'User') })
function Fail($text) { Write-Host "`nERROR: $text" -ForegroundColor Red; exit 1 }
function Step($text) { Write-Host "`n==> $text" -ForegroundColor Yellow }
function Invoke-Native {
    # real splatting (@rest): an array directly after & would be passed to the script shim (pnpm.ps1) as a single
    # argument "install --frozen-lockfile"
    $rest = @($args | Select-Object -Skip 1)
    & $args[0] @rest
    if ($LASTEXITCODE -ne 0) { Fail "$($args -join ' ') exited with code $LASTEXITCODE" }
}

$tvPackage = Join-Path $root 'tv\package.json'
$current = (Get-Content $tvPackage -Raw | ConvertFrom-Json).version
if (-not $Version) {
    $parts = $current.Split('.')
    $parts[2] = [string]([int]$parts[2] + 1)
    $Version = $parts -join '.'
}
if ($Version -notmatch '^(\d+)\.(\d+)\.(\d+)$') { Fail "the version must be in the form 1.2.3 (got $Version)" }
# Android versionCode must grow: 1.2.3 → 10203
$code = [int]$Matches[1] * 10000 + [int]$Matches[2] * 100 + [int]$Matches[3]
$tag = "v$Version"
if (git -C $root tag --list $tag) { Fail "tag $tag already exists" }

function Replace($file, $pattern, $value) {
    $path = Join-Path $root $file
    $text = Get-Content $path -Raw
    $new = [regex]::Replace($text, $pattern, $value, 1)
    if ($new -eq $text -and $text -notmatch [regex]::Escape($Version)) { Fail "the version did not change in $file" }
    [IO.File]::WriteAllText($path, $new)
}

Write-Host "Verze $current → $Version (Android versionCode $code)" -ForegroundColor Yellow
foreach ($module in 'mobile', 'tv') {
    $gradle = "android\$module\build.gradle.kts"
    Replace $gradle 'versionCode = \d+' "versionCode = $code"
    Replace $gradle 'versionName = "[^"]*"' "versionName = `"$Version`""
}
Replace 'desktop\src-tauri\tauri.conf.json' '"version": "[^"]*"' "`"version`": `"$Version`""
Replace 'desktop\package.json' '"version": "[^"]*"' "`"version`": `"$Version`""
Replace 'tv\package.json' '"version": "[^"]*"' "`"version`": `"$Version`""

git -C $root add android/mobile/build.gradle.kts android/tv/build.gradle.kts `
    desktop/src-tauri/tauri.conf.json desktop/package.json tv/package.json
# re-run after a build failure: the version is already committed
git -C $root diff --cached --quiet
if ($LASTEXITCODE -ne 0) {
    git -C $root commit -q -m "Clients $Version"
    if ($LASTEXITCODE -ne 0) { Fail 'commit failed' }
}
git -C $root pull -q --rebase --autostash
git -C $root push -q

if (-not $Local) {
    git -C $root tag $tag
    git -C $root push -q origin $tag
    if ($LASTEXITCODE -ne 0) { Fail 'pushing the tag failed' }
    Write-Host "`nTag $tag pushed: the Clients workflow builds and releases the clients (about 20 minutes)." -ForegroundColor Green
    Write-Host "Progress: gh run watch -R $repo   Result: gh release view $tag -R $repo"
    exit 0
}

# --- local build (same file names as from the Clients workflow) ---
$commit = (git -C $root rev-parse HEAD).Trim()
$out = Join-Path $root "dist\clients\$tag"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $out | Out-Null
$clients = $root

Step 'Android (phone + TV)'
if (-not (Test-Path (Join-Path $clients 'android\keystore.properties'))) {
    Fail 'missing clients\android\keystore.properties (signing key: %USERPROFILE%\.kinovna\android-signing)'
}
Push-Location (Join-Path $clients 'android')
try { Invoke-Native .\gradlew.bat --no-daemon -q :mobile:assembleRelease :tv:assembleRelease } finally { Pop-Location }
Copy-Item (Join-Path $clients 'android\mobile\build\outputs\apk\release\*-release.apk') (Join-Path $out "kinovna-android-$Version.apk")
Copy-Item (Join-Path $clients 'android\tv\build\outputs\apk\release\*-release.apk') (Join-Path $out "kinovna-androidtv-$Version.apk")

Push-Location $clients
try {
    Step 'Dependencies of the web clients'
    Invoke-Native pnpm install --frozen-lockfile
    Step 'Windows desktop'
    Invoke-Native pnpm --filter desktop fetch-mpv
    # Inno Setup installer (desktop\installer\kinovna.iss), the file already has its final name
    Invoke-Native pnpm --filter desktop package:windows
    Copy-Item "desktop\src-tauri\target\release\installer\kinovna-desktop-$Version-windows-x64-setup.exe" $out
    Step 'LG webOS'
    $env:KINOVNA_TV_SERVER = $tvServer
    Invoke-Native pnpm --filter tv package:webos
    Copy-Item 'tv\dist\*.ipk' (Join-Path $out "kinovna-webos-$Version.ipk")
    # Samsung Tizen: signing with the Samsung certificate from Tizen Studio (profile TIZEN_PROFILE, default
    # kinovna-samsung) – not possible in Actions or without Tizen Studio, so only locally and only when it is available
    $tizenCli = @($env:TIZEN_STUDIO, "$HOME\tizen-studio", 'C:\tizen-studio') |
        Where-Object { $_ -and (Test-Path "$_\tools\ide\bin\tizen.bat") } | Select-Object -First 1
    if ($tizenCli) {
        Step 'Samsung Tizen'
        Invoke-Native pnpm --filter tv package:tizen
        Copy-Item 'tv\dist\Kinovna.wgt' (Join-Path $out "kinovna-tizen-$Version.wgt")
    } else {
        Write-Host 'Tizen skipped: Tizen Studio is missing (tizen CLI).' -ForegroundColor DarkYellow
    }
} finally { Pop-Location }

if (-not $SkipLinux) {
    Step 'Linux desktop (WSL)'
    function ConvertTo-WslPath([string]$path) {
        $full = [IO.Path]::GetFullPath($path)
        '/mnt/' + $full.Substring(0, 1).ToLower() + $full.Substring(2).Replace('\', '/')
    }
    Invoke-Native wsl.exe -d Ubuntu-24.04 -- bash -l (ConvertTo-WslPath "$root\scripts\build-linux-desktop.sh") `
        (ConvertTo-WslPath $root) $commit (ConvertTo-WslPath $out) $Version `
        (ConvertTo-WslPath (Join-Path (Split-Path -Parent $root) 'server'))
}

# signatures of the desktop packages and latest.json for in-app updates (key
# %USERPROFILE%\.kinovna\desktop-updater\kinovna-updater.key)
Step 'Desktop updates (signatures, latest.json)'
Invoke-Native node (Join-Path $root 'desktop\scripts\updater-manifest.mjs') $out $Version

# --- GitHub Release ---
Step "GitHub Release $tag"
$files = Get-ChildItem $out -File
# only the note lines for platforms that were built (locally macOS and iOS/tvOS are missing)
$notes = Join-Path $out 'notes.md'
$lines = Get-Content (Join-Path $root '.github\release-notes.md') | Where-Object {
    $line = $_
    if (-not $line.StartsWith('- ')) { return $true }
    $patterns = [regex]::Matches($line, '`([^`]+)`') | ForEach-Object { "*$($_.Groups[1].Value)*" }
    $patterns | Where-Object { $p = $_; $files | Where-Object { $_.Name -like $p } } | Select-Object -First 1
}
[IO.File]::WriteAllLines($notes, [string[]]$lines)
$assets = $files | Where-Object Name -ne 'notes.md' | ForEach-Object FullName
# the repo belongs to the maintainer account (the default gh account may be a different one)
$env:GH_TOKEN = (gh auth token -u michalss)
Invoke-Native gh release create $tag @assets -R $repo --target $commit --title "Kinovna $tag" --notes-file $notes
Invoke-Native gh release create $tag @assets -R $publicRepo --title "Kinovna $tag" --notes-file $notes
git -C $root fetch -q --tags
Write-Host "`nDone: $tag released locally ($($assets.Count) files)." -ForegroundColor Green
Write-Host "gh release view $tag -R $repo"
