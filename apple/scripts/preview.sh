#!/usr/bin/env bash
# Preview of the Apple clients in the iPhone and Apple TV simulators: builds Debug, signs in a test
# user, walks through the screens (home, library, movie, series, search, lists, profile, player)
# and saves screenshots, a video and the app log. Runs on macOS with Xcode (Apple - preview workflow).
#   KINOVNA_SERVER=https://… KINOVNA_USER=… KINOVNA_PASSWORD=… \
#     clients/apple/scripts/preview.sh [output folder] [cs|sk|en]
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="$(mkdir -p "${1:-build/preview}" && cd "${1:-build/preview}" && pwd)"
LANGUAGE="${2:-cs}"
: "${KINOVNA_SERVER:?}" "${KINOVNA_USER:?}" "${KINOVNA_PASSWORD:?}"
KINOVNA_SERVER="${KINOVNA_SERVER%/}"

# --- sample titles from the API (newest movie and series) ---
LOGIN="$(jq -n --arg u "$KINOVNA_USER" --arg p "$KINOVNA_PASSWORD" \
  '{username: $u, password: $p, device: {name: "GitHub Actions - preview", platform: "ios", app_version: null}}' |
  curl -fsS -X POST -H 'Content-Type: application/json' --data @- "$KINOVNA_SERVER/api/v1/auth/login")"
TOKEN="$(jq -r .access_token <<< "$LOGIN")"
api() { curl -fsS -H "Authorization: Bearer $TOKEN" "$KINOVNA_SERVER$1"; }
first() { api "/api/v1/items?kind=$1&sort=added&order=desc&limit=1" | jq -r '.items[0].id // empty'; }
MOVIE="$(first movie)"
SERIES="$(first series)"
# the script's session is signed out right away so devices do not pile up in the profile
curl -fsS -X POST -H "Authorization: Bearer $TOKEN" "$KINOVNA_SERVER/api/v1/auth/logout" >/dev/null || true
echo "movie: ${MOVIE:-–}, series: ${SERIES:-–}"

command -v xcodegen >/dev/null || brew install xcodegen
mkdir -p build/generated
xcodegen generate --quiet

# Newest simulator whose name matches the regex (the first regex that finds anything).
device() {
  local os="$1"; shift
  local list udid
  list="$(xcrun simctl list devices available -j)"
  for pattern in "$@"; do
    udid="$(jq -r --arg os "SimRuntime.$os-" --arg p "$pattern" '
      [.devices | to_entries | sort_by(.key | split("-") | map(tonumber? // 0)) | .[]
       | select(.key | contains($os)) | .value[] | select(.name | test($p))] | last | .udid // empty' <<< "$list")"
    [ -n "$udid" ] && { echo "$udid"; return; }
  done
  echo "Simulator $os not found" >&2
  return 1
}

capture() {
  local name="$1" scheme="$2" sdk="$3" bundle="$4" udid="$5"
  local dir="$OUT/$name"
  mkdir -p "$dir"
  echo "== $name ($(xcrun simctl list devices | grep "$udid" | sed 's/^ *//'))"

  xcodebuild -project Kinovna.xcodeproj -scheme "$scheme" -configuration Debug \
    -destination "id=$udid" -derivedDataPath build/dd \
    CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO -quiet build
  local app
  app="$(find "build/dd/Build/Products/Debug-$sdk" -maxdepth 1 -name 'Kinovna.app' | head -1)"

  xcrun simctl boot "$udid" 2>/dev/null || true
  xcrun simctl bootstatus "$udid" -b >/dev/null
  xcrun simctl ui "$udid" appearance dark 2>/dev/null || true
  [ "$sdk" = iphonesimulator ] && xcrun simctl status_bar "$udid" override --time 9:41 \
    --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4 || true
  xcrun simctl install "$udid" "$app"

  xcrun simctl spawn "$udid" log stream --level debug --style compact \
    --predicate 'process == "Kinovna"' > "$dir/app.log" 2>&1 &
  local log_pid=$!
  xcrun simctl io "$udid" recordVideo --codec=h264 --force "$dir/video.mp4" 2>/dev/null &
  local video_pid=$!
  sleep 2

  # Each screen = a fresh launch with a link in KINOVNA_OPEN (the sign-in stays stored).
  local n=0
  start() {
    # terminate and wait a moment: on Apple TV otherwise the new instance sometimes stays in the background
    xcrun simctl terminate "$udid" "$bundle" 2>/dev/null || true
    sleep 2
    SIMCTL_CHILD_KINOVNA_SERVER="$KINOVNA_SERVER" SIMCTL_CHILD_KINOVNA_USER="$KINOVNA_USER" \
      SIMCTL_CHILD_KINOVNA_PASSWORD="$KINOVNA_PASSWORD" SIMCTL_CHILD_KINOVNA_OPEN="${1:-}" \
      xcrun simctl launch "$udid" "$bundle" -AppleLanguages "($LANGUAGE)" >/dev/null
  }
  shot() { n=$((n + 1)); xcrun simctl io "$udid" screenshot "$dir/$(printf %02d "$n")-$1.png" >/dev/null; }
  go() { start "kinovna://$1"; sleep "${2:-8}"; }

  start; sleep 20          # first launch: sign-in (and system notifications go away)
  go tab/home; shot home
  go tab/library; shot library
  if [ -n "$MOVIE" ]; then go "item/$MOVIE"; shot movie; fi
  if [ -n "$SERIES" ]; then go "item/$SERIES"; shot series; fi
  go tab/search; shot search
  go tab/lists; shot lists
  go tab/profile; shot profile
  if [ -n "$MOVIE" ]; then
    go "play/$MOVIE" 20; shot player
    sleep 10; shot player
  fi

  kill -INT "$video_pid"; wait "$video_pid" || true
  kill "$log_pid" 2>/dev/null || true
  xcrun simctl terminate "$udid" "$bundle" 2>/dev/null || true
  xcrun simctl shutdown "$udid"
}

capture iphone KinovnaMobile iphonesimulator cz.kinovna.mobile \
  "$(device iOS '^iPhone [0-9]+ Pro$' '^iPhone')"
capture appletv KinovnaTV appletvsimulator cz.kinovna.tv \
  "$(device tvOS '^Apple TV 4K.*3rd' '^Apple TV 4K' '^Apple TV')"
ls -R "$OUT"
