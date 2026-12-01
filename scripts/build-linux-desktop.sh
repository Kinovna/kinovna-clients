#!/usr/bin/env bash
# Linux desktop (AppImage, deb) for local releases without GitHub Actions (release-clients.ps1
# -Local): runs in WSL (Ubuntu 24.04), builds the given commit from the repository on Windows in its own
# copy (~/kinovna-build/clients, a build on /mnt/d would be slow) and copies the packages to the output
# folder. Desktop needs the Server repo (web UI and packages) alongside: ~/kinovna-build/server.
# Once beforehand: sudo apt-get install -y libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev patchelf
#   scripts/build-linux-desktop.sh <clients repo> <commit> <output folder> <version> <Server repo> [server ref]
set -euo pipefail
repo="$1"
commit="$2"
out="$3"
version="$4"
server_repo="${5:?missing path to the Server repo (Kinovna/kinovna)}"
server_ref="${6:-HEAD}"
export PATH="$HOME/.local/node/bin:$HOME/.cargo/bin:$PATH"

for package in libwebkit2gtk-4.1-dev librsvg2-dev patchelf; do
  dpkg -s "$package" >/dev/null 2>&1 || {
    echo "Missing $package: sudo apt-get install -y libwebkit2gtk-4.1-dev libayatana-appindicator3-dev librsvg2-dev patchelf" >&2
    exit 1
  }
done

work="$HOME/kinovna-build"
# the repository on Windows belongs to another user, git would otherwise refuse it ("dubious ownership")
git_() { git -c safe.directory='*' "$@"; }
# --update-shallow: the source may be a shallow checkout from Actions (otherwise "shallow roots are not allowed")
checkout() {
  local source="$1" ref="$2" dir="$3"
  [ -d "$dir/.git" ] || git_ clone -q "$source" "$dir"
  git_ -C "$dir" fetch -q --update-shallow "$source" "$ref"
  git_ -C "$dir" checkout -q --force FETCH_HEAD
}
# before the repo split there was a monorepo clone here: move it aside and take the desktop build from it
# (target is gigabytes, without it the first build takes long)
if [ -d "$work/.git" ]; then
  rm -rf "$work-monorepo"
  mv "$work" "$work-monorepo"
fi
checkout "$repo" "$commit" "$work/clients"
checkout "$server_repo" "$server_ref" "$work/server"
old_target="$work-monorepo/clients/desktop/src-tauri/target"
if [ -d "$old_target" ] && [ ! -d "$work/clients/desktop/src-tauri/target" ]; then
  mv "$old_target" "$work/clients/desktop/src-tauri/target"
fi

cd "$work/clients"
pnpm install --frozen-lockfile
pnpm --filter desktop fetch-mpv
bundle=desktop/src-tauri/target/release/bundle
# the build persists between runs, old packages do not (otherwise *.deb would also match a previous version)
rm -rf "$bundle"
pnpm --filter desktop tauri build --bundles appimage,deb

mkdir -p "$out"
cp "$bundle"/appimage/*.AppImage "$out/kinovna-desktop-$version-linux-x86_64.AppImage"
cp "$bundle"/deb/*.deb "$out/kinovna-desktop-$version-linux-amd64.deb"
# signatures for in-app updates: key from CI (TAURI_SIGNING_PRIVATE_KEY via WSLENV); a local
# release is signed only on Windows (release-clients.ps1), without a key it is just skipped here
node desktop/scripts/updater-manifest.mjs "$out" "$version" --sign-only
echo "✓ Linux $version → $out"
