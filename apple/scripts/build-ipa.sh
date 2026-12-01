#!/usr/bin/env bash
# Builds unsigned IPAs for iPhone/iPad and Apple TV (install via AltStore / Sideloadly,
# which sign the app with your Apple ID). Runs on macOS with Xcode (GitHub Actions).
#   clients/apple/scripts/build-ipa.sh [version] [output folder]
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION="${1:-0.1.0}"
OUT="$(mkdir -p "${2:-build/out}" && cd "${2:-build/out}" && pwd)"
# Android-like build number from the version: 1.2.3 → 10203
IFS=. read -r MAJOR MINOR PATCH <<< "$VERSION"
BUILD=$(( ${MAJOR:-0} * 10000 + ${MINOR:-0} * 100 + ${PATCH:-0} ))
[ "$BUILD" -gt 0 ] || BUILD=1

command -v xcodegen >/dev/null || brew install xcodegen
mkdir -p build/generated
xcodegen generate --quiet

build() {
  local scheme="$1" sdk="$2" platform="$3" name="$4"
  xcodebuild -project Kinovna.xcodeproj -scheme "$scheme" -configuration Release \
    -sdk "$sdk" -destination "generic/platform=$platform" -derivedDataPath build/dd \
    MARKETING_VERSION="$VERSION" CURRENT_PROJECT_VERSION="$BUILD" \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" \
    -quiet build
  local app
  app="$(find "build/dd/Build/Products/Release-$sdk" -maxdepth 1 -name '*.app' | head -1)"
  [ -n "$app" ] || { echo "no .app for $scheme"; exit 1; }
  rm -rf build/Payload && mkdir -p build/Payload
  cp -R "$app" build/Payload/
  (cd build && rm -f "$OUT/$name" && zip -qry "$OUT/$name" Payload)
  echo "$OUT/$name"
}

build KinovnaMobile iphoneos iOS "kinovna-ios-$VERSION-unsigned.ipa"
build KinovnaTV appletvos tvOS "kinovna-tvos-$VERSION-unsigned.ipa"
