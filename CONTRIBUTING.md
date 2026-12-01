# Contributing to Kinovna clients

Thanks for your interest! Bug reports, ideas and pull requests are welcome.

## Before you start

- For anything bigger than a small fix, open an issue first so we can agree on the approach.
- The clients talk to the [Kinovna server](https://github.com/Kinovna/kinovna) only through its
  public API (`openapi/openapi.json` in the server repository). Clone the server next to this
  repository (`../server`) – the web-based clients share its packages.

## Layout

| Folder | Client |
|---|---|
| `android/` | Android phone/tablet and Android TV (Kotlin, Jetpack Compose) |
| `apple/` | iPhone, iPad and Apple TV (SwiftUI) |
| `desktop/` | Windows, Linux and macOS (Tauri + mpv) |
| `tv/` | LG webOS and Samsung Tizen (SvelteKit) |

Each folder has its own README with build instructions.

- User-facing texts are translated (English, Czech and Slovak) – add all three.
- Code, comments, docs and commit messages are in English.

## License

By contributing you agree that your contribution is licensed under the
[GNU AGPL-3.0](LICENSE), the license of this project.
