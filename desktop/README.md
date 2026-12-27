# Kinovna – desktop (Tauri v2 + mpv)

Desktop client: the shared web UI (`web/` in the server repository) with playback through mpv.

- After start you enter the server address, the window then loads the UI served by the server.
- Windows: video plays inside the app window (mpv `--wid`), the controls are the app UI.
- macOS: video plays inside the app window too: libmpv runs in the app and draws with OpenGL
  below the transparent page (`src/libmpv.rs`). libmpv comes from `KINOVNA_LIBMPV`, the bundled
  `mpv/libmpv.2.dylib`, Homebrew or MacPorts; when none loads, the player shows the error
  (it never opens a separate mpv window).
- Linux: mpv in a separate full-screen window (uosc + `kinovna.lua`).

## Debugging

F12 or Ctrl+Shift+I (⌘⌥I on macOS) opens the developer tools of the window, also in released
builds: the Network tab shows every request to the server with its status, timing and response,
the Console shows page errors.

## Development

```sh
cd clients
pnpm install
pnpm --filter desktop fetch-mpv   # once: downloads mpv and uosc into src-tauri/
pnpm --filter desktop dev         # web Vite dev server + the app
```

The server must serve an up-to-date web build (`pnpm -s build` in the server repository); the desktop app
loads the UI from it after connecting. mpv can be overridden with the `KINOVNA_MPV` variable.

## Installer (Windows)

```sh
pnpm --filter desktop package:windows   # src-tauri/target/release/installer/*-setup.exe
```

The Windows installer is Inno Setup (`installer/kinovna.iss`, English, Czech, Slovak; installs
per user into `%LOCALAPPDATA%\Kinovna`, removes an older NSIS install, installs WebView2 when
missing). `scripts/build-installer.mjs` installs Inno Setup into `.cache/` when it is not found.

Installers for Windows, Linux (AppImage, deb) and macOS (dmg) are built by GitHub Actions on
release (`scripts\release-clients.ps1`). Windows bundles mpv.exe, macOS bundles libmpv (from IINA,
universal build for macOS 11+, thinned to the target architecture by `fetch-mpv --arch`); Linux
uses mpv installed in the system.

The macOS app is only ad-hoc signed (no Apple notarization), so macOS reports a downloaded copy as
"damaged". After copying it to Applications run
`xattr -dr com.apple.quarantine /Applications/Kinovna.app` once.

The hardened runtime stays off (`hardenedRuntime` in `tauri.conf.json`): with it, macOS only loads
libraries with the same Team ID, and an ad-hoc signature has none, so the bundled libmpv would be
rejected. CI verifies the signed app with `Kinovna --check-libmpv`.
