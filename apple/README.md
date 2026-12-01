# Kinovna for iPhone, iPad and Apple TV

SwiftUI Kinovna clients: **iPhone/iPad** (`cz.kinovna.mobile`) and **Apple TV** (`cz.kinovna.tv`).

## Layout

| Folder | Contents |
|---|---|
| `Packages/KinovnaKit` | Swift Package without UI: API models (per `openapi/openapi.json`), session, sign-in, token refresh, Keychain, WebVTT parser, formatting, Top Shelf data. Tests: `swift test`. |
| `Shared` | SwiftUI screens for both apps (home, library, search, detail, person, lists, profile, player) and `Localizable.xcstrings` (English, Czech, Slovak). |
| `iOS`, `tvOS` | app entry points and asset catalogs (icons, Top Shelf images). |
| `TopShelf` | Apple TV Top Shelf extension (Continue watching, Next episode). |
| `scripts` | `build-ipa.sh` (unsigned IPAs), `make-icons.py` (icons from the logo), `make-strings.py` (translations → string catalog). |
| `project.yml` | Xcode project definition for [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`Kinovna.xcodeproj` is generated, not committed). |

## Features

- Server selection (`/health`), password sign-in (iPhone/iPad), pairing by code (Apple TV)
- Access token refresh (one refresh at a time, so parallel requests never reuse a refresh token),
  refresh token in the Keychain, session restore on launch
- Tabs: **Home** (block rows from the server), **Library** (movies / series, sort, genre, paging),
  **Search**, **Lists**, **Profile**
- Title detail: backdrop, facts, genres, play / resume / from beginning, favorite, watchlist,
  watched, add to list, preferred version, seasons and episodes, cast & crew, technical details
- Person page with biography and their titles in the library
- Lists: favorites, watchlist, own and shared lists; create, rename, share, delete, remove titles
- Profile: language of metadata, pair a TV by code, change password, devices, server, sign out
- Account profiles: “Who's watching?” after sign-in when the account has more profiles and from
  Profile → Switch profile (the device gets the profile's tokens, everything reloads); parental
  lock: locked titles are blurred with a lock, playback asks for the account PIN (numeric keypad)
  and retries after unlocking. Managing profiles and the PIN stays on the web.
- Player with custom controls (touch on iPhone/iPad, Siri Remote on Apple TV):
  plan from the server (direct play, HLS remux / audio transcode), resume, seeking beyond the
  generated part of HLS (`/hls/{id}/seek`), new plan after a long pause, audio, subtitle (WebVTT
  rendered by the app) and version selection, next episode with countdown, progress reporting
  (start, every 10 s, pause, seek, stop), AirPlay, Picture in Picture and lock screen controls
  (iPhone/iPad), frame rate and dynamic range matching (Apple TV)
- Apple TV Top Shelf: Continue watching and Next episode (needs the App Group `group.cz.kinovna`,
  i.e. a signed build; sideloaded apps show the static Top Shelf image)
- App icons, English, Czech and Slovak texts
- After every change (watched, favorite, lists, end of playback, language) all screens reload

Not included: MPVKit (formats AVPlayer cannot play are remuxed or transcoded by the server; titles
the server cannot convert show the reasons), offline downloads.

## Build

macOS with Xcode 16+ only:

```sh
cd clients/apple
brew install xcodegen
xcodegen generate && open Kinovna.xcodeproj        # development in Xcode
scripts/build-ipa.sh 0.1.0                          # unsigned IPAs into build/out
```

On Windows the apps are built by GitHub Actions: the **Apple** workflow
(`.github/workflows/apple.yml`) runs the tests and builds the IPAs after every change in
`clients/apple` (artifact of the run); the **Clients** workflow attaches them to the release
(`scripts\release-clients.ps1`).

## Preview without a Mac

`scripts\apple-preview.ps1` runs the **Apple - preview** workflow
(`.github/workflows/apple-preview.yml`) against the public server address (or, with `-Tunnel`,
through a temporary Cloudflare tunnel to a local server) and downloads the result into
`clients\apple\build\preview`: screenshots, a video and the app log from the iPhone and Apple TV
simulators (home, library, movie, series, search, lists, profile, player). The app signs in
the test user from the `KINOVNA_PREVIEW_USER` / `KINOVNA_PREVIEW_PASSWORD` secrets (the script
asks for them on the first run); the automatic sign-in exists only in Debug simulator builds.
`kinovna://tab/{home|library|search|lists|profile}` switches tabs.

## Installation (without an Apple Developer account)

The IPA is unsigned. **AltStore** or **Sideloadly** installs it on the iPhone and signs it with
your Apple ID. With a free Apple ID the signature lasts 7 days, then AltStore renews it (or the
app is installed again). Apple TV: Sideloadly or Xcode with the Apple TV connected.

A paid Apple Developer account enables a signed build and TestFlight.
