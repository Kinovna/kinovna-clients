## Downloads
- **Android (phone, tablet):** `kinovna-android-*.apk`
- **Android TV / Google TV:** `kinovna-androidtv-*.apk` (e.g. via Downloader or `adb install`)
- **Windows:** `kinovna-desktop-*-windows-x64-setup.exe` (the installer is not code-signed yet: when Windows shows "Windows protected your PC", click **More info → Run anyway**; later versions then install from within the app)
- **Linux:** `.AppImage` or `.deb` (needs mpv from your distribution's packages; both update from within the app)
- **macOS:** `macos-arm64.dmg` for Apple Silicon, M1 and newer (the player is bundled, video plays right in the window; not notarized by Apple: after installing, run once in Terminal `xattr -dr com.apple.quarantine /Applications/Kinovna.app`)
- **LG webOS:** `kinovna-webos-*.ipk` (install on a TV in developer mode with `ares-install`)
- **Samsung Tizen:** `kinovna-tizen-*.wgt` (signed with a Samsung certificate: installs only on TVs listed in the certificate, via Tizen Studio / `tizen install`)
- **iPhone, iPad:** `kinovna-ios-*-unsigned.ipa` (unsigned: install with AltStore or Sideloadly using your Apple ID)
- **Apple TV:** `kinovna-tvos-*-unsigned.ipa` (unsigned, sideload with Sideloadly / Xcode)
