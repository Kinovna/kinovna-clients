# Uploads the Google Play service account key to GitHub Secrets (PLAY_SERVICE_ACCOUNT_JSON) so that the
# "Clients" workflow uploads the phone and TV AABs to Google Play after a v* tag. Optionally sets the track
# and release status (repository variables PLAY_TRACK, PLAY_RELEASE_STATUS).
#   scripts\set-play-secrets.ps1 C:\path\play-service-account.json
#   scripts\set-play-secrets.ps1 C:\path\play-service-account.json -Track internal -Status draft
param(
    [Parameter(Mandatory)][string]$JsonPath,
    [ValidateSet('internal', 'alpha', 'beta', 'production')][string]$Track = '',
    [ValidateSet('completed', 'draft', 'inProgress', 'halted')][string]$Status = '',
    [string]$Repo = 'Kinovna/kinovna-clients'
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path $JsonPath)) { throw "File $JsonPath does not exist" }
$json = Get-Content $JsonPath -Raw
$account = ($json | ConvertFrom-Json).client_email
if (-not $account) { throw 'This is not a service account key (client_email is missing)' }

$json | gh secret set PLAY_SERVICE_ACCOUNT_JSON -R $Repo
if ($Track) { gh variable set PLAY_TRACK -R $Repo -b $Track }
if ($Status) { gh variable set PLAY_RELEASE_STATUS -R $Repo -b $Status }
gh variable list -R $Repo
Write-Host "`nDone: service account $account. The next v* tag uploads the AAB to Google Play." -ForegroundColor Green
