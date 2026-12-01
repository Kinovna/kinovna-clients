import KinovnaKit
import SwiftUI

/// Navigation destinations in all tabs.
enum Route: Hashable {
    case item(String)
    case person(String)
    /// List by id.
    case list(String)
    case genre(String)
    /// Library listing (e.g. "Show all" for Recently added) with a title.
    case library(ItemQuery, title: String)
}

extension Route {
    /// Destination of the "Show all" link from a home page row (web path):
    /// `/library?kind=movie&sort=added` or `/lists/{id}`; unknown shape = `nil`.
    init?(link: String, title: String) {
        guard let components = URLComponents(string: link) else { return nil }
        let parts = components.path.split(separator: "/").map(String.init)
        func value(_ name: String) -> String? {
            components.queryItems?.first { $0.name == name }?.value
        }
        switch (parts.first ?? "", parts.count) {
        case ("library", 1):
            self = .library(
                ItemQuery(
                    kind: value("kind"), genre: value("genre"), sort: value("sort") ?? "added", order: value("order"),
                    year: value("year").flatMap { Int($0) }, resolution: value("resolution"), hdr: value("hdr"),
                    audioLang: value("audio_lang"), subtitleLang: value("subtitle_lang")
                ),
                title: title
            )
        case ("lists", 2):
            self = .list(parts[1])
        default:
            return nil
        }
    }
}

/// What to play (opens the full-screen player).
struct PlaybackRequest: Identifiable, Hashable {
    let itemId: String
    var title: String
    var subtitle: String?
    /// `nil` = continue from the saved position.
    var startMs: Int64?
    /// A specific version, `nil` = the server chooses.
    var mediaFileId: String?

    var id: String { itemId }

    init(itemId: String, title: String, subtitle: String? = nil, startMs: Int64? = nil, mediaFileId: String? = nil) {
        self.itemId = itemId
        self.title = title
        self.subtitle = subtitle
        self.startMs = startMs
        self.mediaFileId = mediaFileId
    }

    init(_ item: ItemSummary, startMs: Int64? = nil) {
        self.init(itemId: item.id, title: item.seriesTitle ?? item.title, subtitle: item.episodeLabel, startMs: startMs)
    }
}

/// Launching the player from anywhere (card, detail, episode).
@MainActor
@Observable
final class PlayerLauncher {
    var request: PlaybackRequest?

    func play(_ request: PlaybackRequest) {
        self.request = request
    }
}

extension ItemSummary {
    /// "S1E2 · Name" for an episode, otherwise the year.
    var episodeLabel: String? {
        if kind == "episode", let s = seasonNumber, let e = episodeNumber {
            return "S\(s)E\(e) · \(title)"
        }
        return nil
    }
}

extension ItemDetail {
    var episodeLabel: String? {
        if kind == "episode", let s = seasonNumber, let e = episodeNumber {
            return "S\(s)E\(e) · \(title)"
        }
        return nil
    }
}

/// Error text for the user (in the app language).
func errorMessage(_ error: Error) -> String {
    switch error {
    case let error as ClientError:
        switch error {
        case .invalidAddress: return String(localized: "Invalid server address.")
        case .notKinovna: return String(localized: "No Kinovna server at this address.")
        case .noServer: return String(localized: "No server selected.")
        case .signedOut: return String(localized: "Please sign in again.")
        case let .http(status): return String(localized: "Server error (\(status)).")
        }
    case let problem as Problem:
        switch problem.code {
        case "invalid_credentials": return String(localized: "Wrong username or password.")
        case "account_disabled": return String(localized: "This account is disabled.")
        case "forbidden": return String(localized: "You don't have permission to do this.")
        case "not_found": return String(localized: "Not found.")
        case "code_expired", "pair_code_expired": return String(localized: "The code has expired.")
        default: return problem.errorDescription ?? String(localized: "Something went wrong.")
        }
    case let error as URLError where [.notConnectedToInternet, .cannotConnectToHost, .timedOut, .cannotFindHost, .networkConnectionLost].contains(error.code):
        return String(localized: "The server is not reachable.")
    default:
        return error.localizedDescription
    }
}

/// Loads data, shows progress and an error with a retry option. Reloads when `key` changes
/// and after every data change (`session.revision`); old data stays visible until new data arrives.
struct Loader<Value, Content: View>: View {
    @Environment(Session.self) private var session
    let key: AnyHashable
    let load: () async throws -> Value
    @ViewBuilder let content: (Value) -> Content

    @State private var value: Value?
    @State private var error: String?
    @State private var loadedKey: AnyHashable?

    init(key: AnyHashable = AnyHashable(0), load: @escaping () async throws -> Value, @ViewBuilder content: @escaping (Value) -> Content) {
        self.key = key
        self.load = load
        self.content = content
    }

    var body: some View {
        Group {
            if let value {
                content(value)
            } else if let error {
                ErrorState(message: error) { Task { await run() } }
            } else {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task(id: LoadKey(key: key, revision: session.revision)) { await run() }
        #if os(iOS)
        .refreshable { await run() }
        #endif
    }

    private func run() async {
        // different content (e.g. a different filter): hide the old immediately
        if loadedKey != key { value = nil }
        do {
            let loaded = try await load()
            guard !Task.isCancelled else { return }
            value = loaded
            loadedKey = key
            error = nil
        } catch is CancellationError {
        } catch let error as URLError where error.code == .cancelled {
        } catch {
            if value == nil { self.error = errorMessage(error) }
        }
    }
}

private struct LoadKey: Hashable {
    let key: AnyHashable
    let revision: Int
}

/// Full-area error with a Retry button.
struct ErrorState: View {
    let message: String
    var retry: (() -> Void)?

    var body: some View {
        ContentUnavailableView {
            Label("Something went wrong", systemImage: "exclamationmark.triangle")
        } description: {
            Text(message)
        } actions: {
            if let retry {
                Button("Try again", action: retry)
            }
        }
    }
}

/// Error message below a form.
struct ErrorText: View {
    let error: String?

    var body: some View {
        if let error {
            Text(error)
                .font(.footnote)
                .foregroundStyle(.red)
                .multilineTextAlignment(.center)
        }
    }
}

/// Image from the server (signed relative URL) with a placeholder.
struct RemoteImage: View {
    @Environment(Session.self) private var session
    let path: String?
    /// Thumbnail width in pixels.
    var width: Int = 400
    var placeholder: String = "film"
    var contentMode: ContentMode = .fill

    var body: some View {
        AsyncImage(url: session.absolute(path, width: width), transaction: Transaction(animation: .easeIn(duration: 0.2))) { phase in
            switch phase {
            case let .success(image):
                image.resizable().aspectRatio(contentMode: contentMode)
            default:
                Rectangle()
                    .fill(.quaternary)
                    .overlay(Image(systemName: placeholder).font(.title2).foregroundStyle(.secondary))
            }
        }
    }
}

/// Platform-dependent sizes (TV is read from a distance).
enum Metrics {
    #if os(tvOS)
    static let posterWidth: CGFloat = 220
    static let stillWidth: CGFloat = 380
    static let padding: CGFloat = 80
    static let spacing: CGFloat = 40
    static let personSize: CGFloat = 150
    static let avatarSize: CGFloat = 180
    static let profilesPerRow = 5
    #else
    static let posterWidth: CGFloat = 120
    static let stillWidth: CGFloat = 240
    static let padding: CGFloat = 20
    static let spacing: CGFloat = 14
    static let personSize: CGFloat = 80
    static let avatarSize: CGFloat = 76
    static let profilesPerRow = 3
    #endif
}

extension View {
    /// All navigation destinations (detail, person, list, genre).
    func routeDestinations() -> some View {
        navigationDestination(for: Route.self) { route in
            switch route {
            case let .item(id): DetailView(itemId: id)
            case let .person(id): PersonView(personId: id)
            case let .list(id): ListDetailView(listId: id)
            case let .genre(name): GenreView(genre: name)
            case let .library(query, title): PagedItems(query: query).navigationTitle(title)
            }
        }
    }

    /// Title of a main screen (tabs, title detail): on iPhone in the navigation bar. On Apple TV
    /// it would show as a large heading below the tab bar and only repeat the tab or the screen
    /// heading, so the navigation bar is hidden there (back still via the Menu button).
    @ViewBuilder
    func screenTitle(_ title: LocalizedStringKey) -> some View {
        #if os(tvOS)
        toolbar(.hidden, for: .navigationBar)
        #else
        navigationTitle(title)
        #endif
    }

    /// `screenTitle` with text from data (title name).
    @ViewBuilder
    func screenTitle(verbatim title: String) -> some View {
        #if os(tvOS)
        toolbar(.hidden, for: .navigationBar)
        #else
        navigationTitle(title)
        #endif
    }

    /// Card button style: on TV enlarges on focus, otherwise no highlight.
    @ViewBuilder
    func cardButtonStyle() -> some View {
        #if os(tvOS)
        buttonStyle(.borderless)
        #else
        buttonStyle(.plain)
        #endif
    }

    /// Text link (series in the detail, "Show all"): on TV a bordered button for focus,
    /// otherwise just text.
    @ViewBuilder
    func linkButtonStyle() -> some View {
        #if os(tvOS)
        secondaryButtonStyle()
        #else
        buttonStyle(.plain)
        #endif
    }

    /// Primary button: yellow with a dark label (white on yellow is hard to read).
    func primaryButtonStyle() -> some View {
        buttonStyle(.borderedProminent).foregroundStyle(.black)
    }

    /// Secondary button (.bordered), highlighted in yellow. Without its own tint it would take the app's
    /// yellow and on Apple TV would then have a yellow background and label; highlighted there therefore with a dark label.
    @ViewBuilder
    func secondaryButtonStyle(highlighted: Bool = false) -> some View {
        #if os(tvOS)
        if highlighted {
            buttonStyle(.bordered).tint(.yellow).foregroundStyle(.black)
        } else {
            buttonStyle(.bordered).tint(nil)
        }
        #else
        buttonStyle(.bordered).tint(highlighted ? .yellow : nil)
        #endif
    }
}

/// Settings shared by both apps (image cache).
enum AppSetup {
    static func configure() {
        URLCache.shared = URLCache(memoryCapacity: 64 << 20, diskCapacity: 512 << 20)
    }
}
