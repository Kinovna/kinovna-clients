// Session with one Kinovna server: server address, sign-in with a password (iPhone/iPad) or
// a pairing code (Apple TV), access token refresh and API calls.

import Foundation
import Observation

@MainActor
@Observable
public final class Session {
    public enum State: Equatable {
        /// No server chosen yet.
        case noServer
        case signedOut
        case signedIn(User)
    }

    public private(set) var state: State = .noServer
    public private(set) var serverURL: URL?
    public let platform: DevicePlatform
    /// Image thumbnail widths accepted by the server (loaded from `/api/v1/setup`).
    @ObservationIgnored private var imageWidths = [200, 400, 800, 1280, 1920]

    @ObservationIgnored private var accessToken: String?
    /// Refresh token (stored in the Keychain via `storeRefresh`).
    @ObservationIgnored private var refreshToken: String?
    @ObservationIgnored private var refreshTask: Task<Void, Error>?
    @ObservationIgnored private let http: URLSession
    @ObservationIgnored private let decoder = JSONDecoder()
    @ObservationIgnored private let encoder = JSONEncoder()

    private static let serverKey = "kinovna.server"

    public init(platform: DevicePlatform) {
        self.platform = platform
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        http = URLSession(configuration: config)
        if let saved = UserDefaults.standard.string(forKey: Self.serverKey), let url = URL(string: saved) {
            serverURL = url
            refreshToken = Keychain.get("refresh_token")
            state = .signedOut
        }
    }

    /// Restores the sign-in from the stored refresh token (on app launch).
    public func restore() async {
        guard serverURL != nil else { return }
        Task { await loadServerInfo() }
        guard refreshToken != nil else { return }
        do {
            try await refresh()
            let me: MeResponse = try await call("GET", "/api/v1/me")
            // every launch asks "Who's watching?" (decided before content shows so it does not flash)
            await askForProfile()
            state = .signedIn(me.user)
            loadUserSettings()
        } catch {
            // server unreachable or session expired: sign in again
            state = .signedOut
        }
    }

    // MARK: - Server

    /// Verifies the server address (`/health`) and stores it. Without a scheme `http://` is tried.
    public func connect(to address: String) async throws {
        var text = address.trimmingCharacters(in: .whitespacesAndNewlines)
        if !text.contains("://") { text = "http://" + text }
        while text.hasSuffix("/") { text.removeLast() }
        guard let url = URL(string: text) else { throw ClientError.invalidAddress }
        var request = URLRequest(url: url.appending(path: "health"))
        request.timeoutInterval = 10
        let (data, response) = try await http.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200,
              (try? decoder.decode(Health.self, from: data)) != nil
        else { throw ClientError.notKinovna }
        serverURL = url
        UserDefaults.standard.set(url.absoluteString, forKey: Self.serverKey)
        state = .signedOut
        Task { await loadServerInfo() }
    }

    /// Allowed thumbnail widths; on error the defaults remain.
    private func loadServerInfo() async {
        let info: ServerInfo? = try? await call(
            "GET", "/api/v1/setup", body: Optional<RefreshRequest>.none, authorized: false
        )
        if let widths = info?.imageWidths, !widths.isEmpty { imageWidths = widths }
    }

    /// Back to server selection (signs out).
    public func changeServer() {
        clearTokens()
        serverURL = nil
        UserDefaults.standard.removeObject(forKey: Self.serverKey)
        state = .noServer
    }

    // MARK: - Sign-in

    public func login(username: String, password: String) async throws {
        let tokens: TokenResponse = try await call(
            "POST", "/api/v1/auth/login",
            body: LoginRequest(username: username, password: password, device: device),
            authorized: false
        )
        await signIn(tokens)
    }

    /// Pairing for TV: a code the user approves on another device.
    public func startPairing() async throws -> PairStart {
        try await call(
            "POST", "/api/v1/auth/pair/start",
            body: PairStartRequest(deviceName: device.name, platform: platform),
            authorized: false
        )
    }

    /// One poll of the pairing status; `true` = approved and signed in.
    public func pollPairing(code: String) async throws -> Bool {
        let result: PairPoll = try await call(
            "POST", "/api/v1/auth/pair/poll", body: PairCodeRequest(code: code), authorized: false
        )
        if case let .approved(tokens) = result {
            await signIn(tokens)
            return true
        }
        return false
    }

    public func logout() async {
        _ = try? await send("POST", "/api/v1/auth/logout", body: Optional<RefreshRequest>.none)
        clearTokens()
        state = .signedOut
    }

    // MARK: - Profiles and parental lock

    /// Show the "Who's watching?" profile picker instead of content: on launch and after signing in to an account with several profiles
    /// and from Profile (Switch profile). Choosing a profile turns it off again.
    public var choosingProfile = false

    /// Profiles of the signed-in user's account.
    public func profiles() async throws -> AccountProfiles {
        try await call("GET", "/api/v1/profiles")
    }

    /// Switches the device to another account profile: the server issues new tokens (the old ones stop working),
    /// they are stored as after sign-in and all data is reloaded.
    public func switchProfile(_ id: String) async throws {
        let tokens: TokenResponse = try await call(
            "POST", "/api/v1/profiles/\(id)/switch", body: Optional<RefreshRequest>.none
        )
        // Top Shelf showed the previous profile's in-progress items
        TopShelfStore.clear()
        apply(tokens)
        invalidate()
    }

    /// Unlocks a locked title (whole movie or series) with the account PIN for several hours.
    /// PIN errors are returned as a result, others (network, server) are thrown.
    public func unlock(itemId: String, pin: String) async throws -> UnlockResult {
        do {
            try await send("POST", "/api/v1/profiles/unlock", body: UnlockRequest(itemId: itemId, pin: pin))
        } catch let problem as Problem {
            guard let result = UnlockResult.from(status: problem.status) else { throw problem }
            return result
        } catch ClientError.http(let status) {
            guard let result = UnlockResult.from(status: status) else { throw ClientError.http(status) }
            return result
        }
        // locks on cards and in the detail are refreshed
        invalidate()
        return .unlocked
    }

    // MARK: - Content

    /// Incremented after every data change (watched, favorites, lists, end of playback, language):
    /// screens reload based on it (`.task(id: session.revision)`).
    public private(set) var revision = 0

    /// Data on the server changed: screens refresh.
    public func invalidate() {
        revision += 1
    }

    public func home() async throws -> Home {
        try await call("GET", "/api/v1/home")
    }

    /// Seasons of a series or episodes of a season.
    public func children(of id: String) async throws -> [ItemSummary] {
        try await call("GET", "/api/v1/items/\(id)/children")
    }

    /// Library listing and search by pages.
    public func items(_ query: ItemQuery, limit: Int = 60, cursor: String? = nil) async throws -> ItemPage {
        try await call("GET", path("/api/v1/items", query.queryItems(limit: limit, cursor: cursor)))
    }

    public func item(_ id: String) async throws -> ItemDetail {
        try await call("GET", "/api/v1/items/\(id)")
    }

    public func genres(kind: String? = nil, section: String? = nil) async throws -> [Genre] {
        let items = [("kind", kind), ("section", section)].compactMap { name, value in value.map { URLQueryItem(name: name, value: $0) } }
        return try await call("GET", path("/api/v1/genres", items))
    }

    /// Library sections the user can see.
    public func sections() async throws -> [LibrarySection] {
        try await call("GET", "/api/v1/sections")
    }

    public func person(_ id: String) async throws -> Person {
        try await call("GET", "/api/v1/people/\(id)")
    }

    // MARK: - Watch state

    public func setFavorite(_ id: String, _ on: Bool) async throws {
        try await mutate(on ? "PUT" : "DELETE", "/api/v1/items/\(id)/favorite")
    }

    public func setWatchlist(_ id: String, _ on: Bool) async throws {
        try await mutate(on ? "PUT" : "DELETE", "/api/v1/items/\(id)/watchlist")
    }

    /// Watched (for a series and season all episodes).
    public func setWatched(_ id: String, _ on: Bool) async throws {
        try await mutate(on ? "POST" : "DELETE", "/api/v1/items/\(id)/watched")
    }

    /// Clear progress: deletes positions and watched marks (for a series and season for all episodes),
    /// the title disappears from Continue watching.
    public func clearProgress(_ id: String) async throws {
        try await setWatched(id, false)
    }

    /// Version that "Play" should use; `nil` = automatic.
    public func setPreferredVersion(_ id: String, mediaFileId: String?) async throws {
        try await mutate("PUT", "/api/v1/items/\(id)/preferred-version", body: PreferredVersionRequest(mediaFileId: mediaFileId))
    }

    // MARK: - Lists

    public func lists() async throws -> [MediaList] {
        try await call("GET", "/api/v1/me/lists")
    }

    public func list(_ id: String) async throws -> ListDetail {
        try await call("GET", "/api/v1/lists/\(id)")
    }

    @discardableResult
    public func createList(name: String, shared: Bool) async throws -> MediaList {
        let list: MediaList = try await call(
            "POST", "/api/v1/me/lists", body: CreateListRequest(name: name, visibility: shared ? "shared" : "private")
        )
        invalidate()
        return list
    }

    public func updateList(_ id: String, name: String?, visibility: String?) async throws {
        let _: MediaList = try await call(
            "PATCH", "/api/v1/lists/\(id)", body: UpdateListRequest(name: name, visibility: visibility)
        )
        invalidate()
    }

    public func deleteList(_ id: String) async throws {
        try await mutate("DELETE", "/api/v1/lists/\(id)")
    }

    public func setInList(_ listId: String, item: String, _ on: Bool) async throws {
        try await mutate(on ? "PUT" : "DELETE", "/api/v1/lists/\(listId)/items/\(item)")
    }

    // MARK: - Profile

    public func me() async throws -> Me {
        try await call("GET", "/api/v1/me")
    }

    /// Interface and metadata language (`en`, `cs`, `sk`), `nil` = server default. Content reloads.
    public func setLanguage(_ language: String?) async throws {
        let _: Me = try await call("PUT", "/api/v1/me/language", body: SetLanguageRequest(language: language))
        invalidate()
    }

    /// Default audio and subtitle languages (apply on all devices).
    public func trackPreferences() async throws -> TrackPreferences {
        try await call("GET", "/api/v1/me/track-preferences")
    }

    /// Saves the default audio and subtitle languages; returns them normalized by the server. Content reloads.
    @discardableResult
    public func setTrackPreferences(_ preferences: TrackPreferences) async throws -> TrackPreferences {
        let saved: TrackPreferences = try await call("PUT", "/api/v1/me/track-preferences", body: preferences)
        invalidate()
        return saved
    }

    /// The user's subtitle appearance (applies in all apps); the player uses it immediately.
    /// Loaded after sign-in, after sign-out the defaults apply.
    public private(set) var subtitleStyle = SubtitleStyle()

    /// Loads the subtitle appearance from the server (after sign-in, when opening the player and settings).
    @discardableResult
    public func loadSubtitleStyle() async throws -> SubtitleStyle {
        let style: SubtitleStyle = try await call("GET", "/api/v1/me/subtitle-style")
        subtitleStyle = style
        return style
    }

    /// Saves the subtitle appearance; returns it as stored by the server and applies it immediately.
    @discardableResult
    public func setSubtitleStyle(_ style: SubtitleStyle) async throws -> SubtitleStyle {
        let saved: SubtitleStyle = try await call("PUT", "/api/v1/me/subtitle-style", body: style)
        subtitleStyle = saved
        return saved
    }

    /// User settings the app keeps in the session (subtitle appearance); error = defaults.
    private func loadUserSettings() {
        Task { _ = try? await loadSubtitleStyle() }
    }

    /// Password change; other devices are signed out.
    public func changePassword(current: String, new: String) async throws {
        try await send("PUT", "/api/v1/me/password", body: ChangePasswordRequest(currentPassword: current, newPassword: new))
    }

    /// Newer release of the app for this platform (`nil` = current, or it could not be determined).
    public func availableUpdate() async -> ClientRelease? {
        guard let current = device.appVersion else { return nil }
        let response: ClientRelease?
        do {
            response = try await call("GET", "/api/v1/clients/latest")
        } catch {
            return nil
        }
        guard let release = response,
              isNewerVersion(release.version, than: current),
              release.assets.contains(where: { $0.platform == platform.rawValue })
        else { return nil }
        return release
    }

    public func devices() async throws -> [Device] {
        try await call("GET", "/api/v1/devices")
    }

    public func removeDevice(_ id: String) async throws {
        try await send("DELETE", "/api/v1/devices/\(id)", body: Optional<RefreshRequest>.none)
    }

    /// Approval of a code from the TV (Profile → Pair TV).
    public func approvePairing(code: String) async throws {
        let normalized = code.uppercased().filter { !$0.isWhitespace && $0 != "-" }
        try await send("POST", "/api/v1/auth/pair/approve", body: PairCodeRequest(code: normalized))
    }

    // MARK: - Playback

    public func plan(_ request: PlanRequest) async throws -> Plan {
        try await call("POST", "/api/v1/playback/plan", body: request)
    }

    /// Seek in HLS beyond the generated range: returns the new start of the stream.
    public func hlsSeek(session: String, positionMs: Int64) async throws -> Int64 {
        let response: SeekResponse = try await call(
            "POST", "/api/v1/hls/\(session)/seek", body: SeekRequest(positionMs: positionMs)
        )
        return response.streamOffsetMs
    }

    /// Ends the HLS session (frees ffmpeg on the server); errors are ignored.
    public func hlsEnd(session: String) async {
        _ = try? await send("DELETE", "/api/v1/hls/\(session)", body: Optional<RefreshRequest>.none)
    }

    /// Progress report; after `stop` screens refresh (position, watched).
    public func report(_ report: ProgressReport) async {
        _ = try? await send("PUT", "/api/v1/playback/progress", body: report)
        if report.event == .stop { invalidate() }
    }

    /// Downloads a file (subtitles) with authentication.
    public func download(_ url: URL, timeout: TimeInterval = 20) async throws -> Data {
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        if let accessToken { request.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization") }
        let (data, response) = try await http.data(for: request)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else { throw ClientError.http(status) }
        return data
    }

    /// A change without a response; screens refresh afterwards.
    private func mutate(_ method: String, _ path: String) async throws {
        try await mutate(method, path, body: Optional<RefreshRequest>.none)
    }

    private func mutate<B: Encodable>(_ method: String, _ path: String, body: B?) async throws {
        try await send(method, path, body: body)
        invalidate()
    }

    /// Path with query parameters (correctly encoded).
    private func path(_ path: String, _ query: [URLQueryItem]) -> String {
        guard !query.isEmpty else { return path }
        var components = URLComponents()
        components.queryItems = query
        // the server would read `+` as a space
        let encoded = (components.percentEncodedQuery ?? "").replacingOccurrences(of: "+", with: "%2B")
        return path + "?" + encoded
    }

    /// Absolute URL for a relative address from the server (images, streams).
    public func absolute(_ path: String?, width: Int? = nil) -> URL? {
        guard let path, let base = serverURL else { return nil }
        if path.hasPrefix("http://") || path.hasPrefix("https://") { return URL(string: path) }
        var text = base.absoluteString + (path.hasPrefix("/") ? path : "/" + path)
        if let width {
            text += (text.contains("?") ? "&" : "?") + "w=\(snapImageWidth(width, to: imageWidths))"
        }
        return URL(string: text)
    }

    // MARK: - HTTP

    private var device: DeviceInfo {
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String
        return DeviceInfo(name: Self.deviceName(platform), platform: platform, appVersion: version)
    }

    private static func deviceName(_ platform: DevicePlatform) -> String {
        platform == .tvos ? "Apple TV" : "iPhone"
    }

    private func storeRefresh(_ token: String?) {
        refreshToken = token
        Keychain.set("refresh_token", token)
    }

    /// Sign-in with a password or pairing. An account with several profiles first shows "Who's watching?"
    /// (profiles are determined before switching to content so the content does not flash).
    private func signIn(_ tokens: TokenResponse) async {
        accessToken = tokens.accessToken
        storeRefresh(tokens.refreshToken)
        await askForProfile()
        apply(tokens)
    }

    /// Shows the profile picker when the account has more than one profile (on error: not).
    private func askForProfile() async {
        let profileCount = (try? await profiles())?.profiles.count ?? 0
        choosingProfile = profileCount > 1
    }

    /// Stores tokens and the signed-in user (sign-in, profile switch).
    private func apply(_ tokens: TokenResponse) {
        accessToken = tokens.accessToken
        storeRefresh(tokens.refreshToken)
        state = .signedIn(tokens.user)
        loadUserSettings()
    }

    private func clearTokens() {
        accessToken = nil
        storeRefresh(nil)
        choosingProfile = false
        subtitleStyle = SubtitleStyle()
        TopShelfStore.clear()
    }

    /// Access token refresh. Concurrent requests with 401 wait for one refresh: using
    /// the same refresh token twice would be treated by the server as theft and sign the device out.
    private func refresh() async throws {
        if let running = refreshTask { return try await running.value }
        guard let token = refreshToken else { throw ClientError.signedOut }
        let task = Task { @MainActor in
            let tokens: TokenResponse = try await self.call(
                "POST", "/api/v1/auth/refresh", body: RefreshRequest(refreshToken: token, appVersion: self.device.appVersion), authorized: false
            )
            self.accessToken = tokens.accessToken
            self.storeRefresh(tokens.refreshToken)
        }
        refreshTask = task
        defer { refreshTask = nil }
        try await task.value
    }

    private func call<T: Decodable>(_ method: String, _ path: String) async throws -> T {
        try await call(method, path, body: Optional<RefreshRequest>.none)
    }

    private func call<T: Decodable, B: Encodable>(
        _ method: String, _ path: String, body: B?, authorized: Bool = true
    ) async throws -> T {
        let data = try await send(method, path, body: body, authorized: authorized)
        return try decoder.decode(T.self, from: data)
    }

    /// Request; on 401 refreshes the access token once and retries.
    @discardableResult
    private func send<B: Encodable>(
        _ method: String, _ path: String, body: B?, authorized: Bool = true, retried: Bool = false
    ) async throws -> Data {
        guard let base = serverURL, let url = URL(string: base.absoluteString + path) else {
            throw ClientError.noServer
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        if let body {
            request.httpBody = try encoder.encode(body)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let usedToken = accessToken
        if authorized, let usedToken {
            request.setValue("Bearer \(usedToken)", forHTTPHeaderField: "Authorization")
        }
        let (data, response) = try await http.data(for: request)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        if status == 401, authorized, !retried, refreshToken != nil {
            do {
                // the token was refreshed by another request in the meantime: just retry
                if accessToken == usedToken { try await refresh() }
            } catch {
                clearTokens()
                state = .signedOut
                throw ClientError.signedOut
            }
            return try await send(method, path, body: body, authorized: authorized, retried: true)
        }
        guard (200..<300).contains(status) else {
            throw (try? decoder.decode(Problem.self, from: data)) ?? ClientError.http(status)
        }
        return data
    }
}

struct MeResponse: Decodable {
    let user: User
}

public enum ClientError: LocalizedError, Sendable {
    case invalidAddress
    case notKinovna
    case noServer
    case signedOut
    case http(Int)

    public var errorDescription: String? {
        switch self {
        case .invalidAddress: String(localized: "Invalid server address.")
        case .notKinovna: String(localized: "No Kinovna server at this address.")
        case .noServer: String(localized: "No server selected.")
        case .signedOut: String(localized: "Please sign in again.")
        case let .http(status): String(localized: "Server error (\(status)).")
        }
    }
}
