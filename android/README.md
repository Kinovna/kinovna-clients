# Kinovna for Android and Android TV

Native Kinovna clients: **phone/tablet** (`cz.kinovna.mobile`) and **Google TV / Android TV**
(`cz.kinovna.tv`).

## Modules

| Module | Contents |
|---|---|
| `:core` | API client generated from `openapi/openapi.json`, session and tokens, ViewModels, cs/sk/en texts. Library without UI. |
| `:player` | Media3 ExoPlayer + FFmpeg, playback plan (phase 3). Library without app UI. |
| `:mobile` | Phone and tablet: Jetpack Compose + Material 3. |
| `:tv` | Android TV / Google TV: Compose for TV, D-pad, sign-in by code. |

`:core` and `:player` do not depend on `:mobile` or `:tv`, so they can be used as libraries.

### Public API of `:core`

- `SessionRepository`: `state: StateFlow<SessionState>` (`NoServer`, `SignedOut`, `Unreachable`,
  `SignedIn(me)`), `probe(address)`, `selectServer`, `login`, `startPairing` / `pollPairing`,
  `approvePairing`, `setLanguage`, `logout`, `changeServer`.
- `KinovnaApi`: generated Retrofit services (`auth`, `me`, `library`, `watch`, `lists`, `playback`…).
  The main instance adds the Bearer token and refreshes the access token by itself.
- `ClientInfo`: client identity (platform, version), provided by the app through Hilt.
- `Permissions`, `ErrorTexts` / `UiText` (error messages by `Problem.code`).

## Build

Requirements: JDK 17+ (`JAVA_HOME` pointing to JDK 21 is fine), Android SDK 36
(`local.properties`: `sdk.dir=…`).

```sh
./gradlew :mobile:assembleDebug        # phone → mobile/build/outputs/apk/debug
./gradlew :tv:assembleDebug            # TV → tv/build/outputs/apk/debug
./gradlew :core:testDebugUnitTest      # core unit tests
```

The API client is generated automatically before the build (`:core:generateKinovnaApi`, output
`core/build/generated/openapi`). After changing `openapi/openapi.json` just build again.

### Release APK (signed)

1. Create a key once (keep it safe, updates cannot be released without it):

   ```sh
   keytool -genkeypair -v -keystore kinovna-release.jks -alias kinovna -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Create `keystore.properties` next to `settings.gradle.kts` (it is in `.gitignore`):

   ```properties
   storeFile=kinovna-release.jks
   storePassword=…
   keyAlias=kinovna
   keyPassword=…
   ```

3. `./gradlew :mobile:assembleRelease :tv:assembleRelease` → `*/build/outputs/apk/release/*-release.apk`
   (R8 shrinking and obfuscation enabled). Without `keystore.properties` the release is signed
   with the debug key – for local testing only, not for distribution.

Releases from GitHub Actions: `scripts\release-clients.ps1` (the signing key is uploaded to
GitHub Secrets by `scripts\set-android-secrets.ps1`).

Google Play (AAB for phone and TV) is uploaded by the same workflow.

### Tests

```sh
./gradlew :core:testDebugUnitTest :player:testDebugUnitTest          # JVM unit tests
ANDROID_SERIAL=emulator-5554 ./gradlew :mobile:connectedDebugAndroidTest  # phone UI tests
ANDROID_SERIAL=emulator-5556 ./gradlew :tv:connectedDebugAndroidTest      # TV UI tests (D-pad)
```

## Status

- **Phase 1 (skeleton)**: choosing and verifying the server, password sign-in (phone), pairing by
  code with QR (TV), approving a TV from the phone, token refresh, `GET /me`, app language,
  offline screen, sign-out, server change.
- **Phase 2 (browsing)**: phone done – Home (all block types), Library with filters, Detail
  (movie, series, episode), Lists including sharing; tablet with a navigation rail. TV: side menu
  (D-pad), Home with the hero backdrop of the focused title, Library, Detail with seasons, Lists
  (browsing only).
- **Phase 3 (playback)**: capability profile, plan, ExoPlayer direct + HLS (seek, offset),
  FFmpeg (DTS, TrueHD), subtitles and audio tracks, version selection, progress reporting, next
  episode, controls on phone and TV.
- **Phase 4 (TV)**: Watch Next (Continue watching on Google TV), display mode switching by fps,
  passthrough in the profile, voice search, playback settings, deep links at runtime.
- **Phase 5 (polish)**: live events (SSE) refresh screens, background playback with MediaSession
  (notification, Bluetooth, Assistant), picture-in-picture on the phone, pause when leaving the
  app on TV, UI tests (components, D-pad), signed release.
- **Offline downloads (phone)**: Download button in movie/episode detail (with the
  `playback.download` permission), original via `download_url` in the background (WorkManager,
  notification, resume via `Range`), a downloaded title plays from the file even without the
  server, Downloads screen in the profile and on the "Server unavailable" screen, the position
  from offline playback is sent later.
- **People (TMDB)**: crew and cast in title detail, person page (photo, details, biography, titles
  in the library) on phone and TV.
- **Chromecast (phone)**: Cast button in the player; plan for the Chromecast profile
  (`capabilities` in the plan), direct or HLS, subtitles as WebVTT, the same controls as on the
  phone, after disconnecting the phone continues from the Chromecast position.
