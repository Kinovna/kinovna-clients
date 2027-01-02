// Kinovna API models (per openapi/openapi.json), only what the client uses. Optional fields
// are decoded leniently (`decodeIfPresent`) so that new server versions do not break the client.

import Foundation

/// Device platform (`Platform` in the API): the server picks the player profile from it.
public enum DevicePlatform: String, Codable, Sendable {
    case ios
    case tvos
}

public struct DeviceInfo: Encodable, Sendable {
    public let name: String
    public let platform: DevicePlatform
    public let appVersion: String?

    enum CodingKeys: String, CodingKey {
        case name, platform
        case appVersion = "app_version"
    }
}

struct LoginRequest: Encodable {
    let username: String
    let password: String
    let device: DeviceInfo
}

struct RefreshRequest: Encodable {
    let refreshToken: String
    /// Current app version; the server stores it with the device (changes after an update).
    var appVersion: String? = nil
    enum CodingKeys: String, CodingKey {
        case refreshToken = "refresh_token"
        case appVersion = "app_version"
    }
}

/// Latest release of the client apps (`GET /clients/latest`).
public struct ClientRelease: Decodable, Sendable, Equatable {
    public let version: String
    public let pageUrl: String
    public let assets: [ClientAsset]

    enum CodingKeys: String, CodingKey {
        case version, assets
        case pageUrl = "page_url"
    }
}

public struct ClientAsset: Decodable, Sendable, Equatable {
    public let platform: String
    public let name: String
    public let url: String
}

/// Is `latest` a newer version than `current`? Compares the numeric parts (`0.1.16-beta` → 0, 1, 16).
public func isNewerVersion(_ latest: String, than current: String) -> Bool {
    func parts(_ version: String) -> [Int] {
        let core = version.drop(while: { $0 == "v" }).split(whereSeparator: { $0 == "-" || $0 == "+" }).first ?? ""
        return core.split(separator: ".").map { Int($0) ?? 0 }
    }
    let a = parts(latest), b = parts(current)
    for i in 0..<max(a.count, b.count) {
        let diff = (i < a.count ? a[i] : 0) - (i < b.count ? b[i] : 0)
        if diff != 0 { return diff > 0 }
    }
    return false
}

public struct User: Decodable, Sendable, Equatable {
    public let id: String
    public let username: String
}

public struct TokenResponse: Decodable, Sendable {
    public let accessToken: String
    public let refreshToken: String
    public let expiresIn: Int
    public let deviceId: String
    public let user: User

    enum CodingKeys: String, CodingKey {
        case user
        case accessToken = "access_token"
        case refreshToken = "refresh_token"
        case expiresIn = "expires_in"
        case deviceId = "device_id"
    }
}

struct PairStartRequest: Encodable {
    let deviceName: String
    let platform: DevicePlatform
    enum CodingKeys: String, CodingKey {
        case platform
        case deviceName = "device_name"
    }
}

public struct PairStart: Decodable, Sendable {
    public let code: String
    /// Code validity and polling interval in seconds.
    public let expiresIn: Int
    public let interval: Int
    enum CodingKeys: String, CodingKey {
        case code, interval
        case expiresIn = "expires_in"
    }
}

struct PairCodeRequest: Encodable {
    let code: String
}

/// Result of a pairing poll by `status`.
public enum PairPoll: Decodable, Sendable {
    case pending
    case approved(TokenResponse)

    enum CodingKeys: String, CodingKey { case status }

    public init(from decoder: Decoder) throws {
        let status = try decoder.container(keyedBy: CodingKeys.self).decode(String.self, forKey: .status)
        self = status == "approved" ? .approved(try TokenResponse(from: decoder)) : .pending
    }
}

public struct Health: Decodable, Sendable {
    public let status: String
    public let version: String
}

/// Public server information (`GET /api/v1/setup`).
struct ServerInfo: Decodable {
    /// Thumbnail widths accepted by `GET /images/{id}?w=` (ascending).
    let imageWidths: [Int]?
    enum CodingKeys: String, CodingKey { case imageWidths = "image_widths" }
}

/// The server only accepts thumbnail widths from the `images.widths` setting (otherwise 422): the smallest
/// allowed one that covers the requested width, or the largest.
func snapImageWidth(_ requested: Int, to allowed: [Int]) -> Int {
    allowed.sorted().first { $0 >= requested } ?? allowed.max() ?? requested
}

/// Error from the API (RFC 9457).
public struct Problem: Decodable, Error, Sendable, LocalizedError {
    public let title: String
    public let status: Int
    public let code: String
    public let detail: String?

    public var errorDescription: String? { detail ?? title }
}

// MARK: - Items

public struct Images: Decodable, Sendable, Hashable {
    /// Signed relative URL (`?w=` for a thumbnail).
    public let poster: String?
    public let backdrop: String?
    public let still: String?
    public let logo: String?

    public static let none = Images(poster: nil, backdrop: nil, still: nil, logo: nil)
}

/// Watch state of the signed-in user.
public struct UserData: Decodable, Sendable, Hashable {
    public let positionMs: Int64
    public let durationMs: Int64?
    public let watched: Bool
    public let watchCount: Int
    public let favorite: Bool
    public let watchlist: Bool
    /// Custom lists the item is in.
    public let lists: [String]
    /// Progress 0–1, `nil` = not started.
    public let progress: Double?
    /// Series and season: unwatched episodes.
    public let unwatchedCount: Int?
    /// There is something to clear (position or watched; for a series and season based on episodes).
    /// An older server does not send the field → `false`.
    public let started: Bool

    enum CodingKeys: String, CodingKey {
        case watched, favorite, watchlist, lists, progress, started
        case positionMs = "position_ms"
        case durationMs = "duration_ms"
        case watchCount = "watch_count"
        case unwatchedCount = "unwatched_count"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        positionMs = try c.decodeIfPresent(Int64.self, forKey: .positionMs) ?? 0
        durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
        watched = try c.decodeIfPresent(Bool.self, forKey: .watched) ?? false
        watchCount = try c.decodeIfPresent(Int.self, forKey: .watchCount) ?? 0
        favorite = try c.decodeIfPresent(Bool.self, forKey: .favorite) ?? false
        watchlist = try c.decodeIfPresent(Bool.self, forKey: .watchlist) ?? false
        lists = try c.decodeIfPresent([String].self, forKey: .lists) ?? []
        progress = try c.decodeIfPresent(Double.self, forKey: .progress)
        unwatchedCount = try c.decodeIfPresent(Int.self, forKey: .unwatchedCount)
        started = try c.decodeIfPresent(Bool.self, forKey: .started) ?? false
    }
}

public struct ItemSummary: Decodable, Sendable, Hashable, Identifiable {
    public let id: String
    /// `movie`, `series`, `season`, `episode`
    public let kind: String
    public let title: String
    public let originalTitle: String?
    public let year: Int?
    public let overview: String?
    public let images: Images
    public let seasonNumber: Int?
    public let episodeNumber: Int?
    public let seriesId: String?
    public let seriesTitle: String?
    public let available: Bool
    public let badges: [String]
    /// Rating 0–10.
    public let rating: Double?
    public let userData: UserData?
    /// Locked by the current profile's parental lock (playing requires the account PIN).
    /// An older server does not send the field → `false`.
    public let locked: Bool

    enum CodingKeys: String, CodingKey {
        case id, kind, title, year, overview, images, available, badges, rating, locked
        case originalTitle = "original_title"
        case seasonNumber = "season_number"
        case episodeNumber = "episode_number"
        case seriesId = "series_id"
        case seriesTitle = "series_title"
        case userData = "user_data"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        kind = try c.decode(String.self, forKey: .kind)
        title = try c.decode(String.self, forKey: .title)
        originalTitle = try c.decodeIfPresent(String.self, forKey: .originalTitle)
        year = try c.decodeIfPresent(Int.self, forKey: .year)
        overview = try c.decodeIfPresent(String.self, forKey: .overview)
        images = try c.decodeIfPresent(Images.self, forKey: .images) ?? .none
        seasonNumber = try c.decodeIfPresent(Int.self, forKey: .seasonNumber)
        episodeNumber = try c.decodeIfPresent(Int.self, forKey: .episodeNumber)
        seriesId = try c.decodeIfPresent(String.self, forKey: .seriesId)
        seriesTitle = try c.decodeIfPresent(String.self, forKey: .seriesTitle)
        available = try c.decodeIfPresent(Bool.self, forKey: .available) ?? true
        badges = try c.decodeIfPresent([String].self, forKey: .badges) ?? []
        rating = try c.decodeIfPresent(Double.self, forKey: .rating)
        userData = try c.decodeIfPresent(UserData.self, forKey: .userData)
        locked = try c.decodeIfPresent(Bool.self, forKey: .locked) ?? false
    }

    /// Movies and episodes are played, series and seasons are opened.
    public var isPlayable: Bool { kind == "movie" || kind == "episode" }
}

/// A page of the library listing (`GET /items`).
public struct ItemPage: Decodable, Sendable {
    public let items: [ItemSummary]
    public let nextCursor: String?
    enum CodingKeys: String, CodingKey {
        case items
        case nextCursor = "next_cursor"
    }
}

/// Library query: kind, search, genre, person, sorting and technical filters.
public struct ItemQuery: Sendable, Hashable {
    public var kind: String?
    public var text: String?
    public var genre: String?
    public var person: String?
    /// `title`, `year`, `added`, `rating`
    public var sort: String?
    /// `asc`, `desc`, `nil` = default sort direction
    public var order: String?
    public var year: Int?
    /// `sd`, `720p`, `1080p`, `1440p`, `2160p`, `4320p`
    public var resolution: String?
    /// `hdr10`, `hdr10plus`, `hlg`, `dv`
    public var hdr: String?
    /// ISO 639-2/B (`cze`) or 639-1 (`cs`)
    public var audioLang: String?
    /// ISO 639-2/B (`cze`) or 639-1 (`cs`)
    public var subtitleLang: String?
    /// Library section (its folders only); `nil` = the main library
    public var section: String?

    public init(
        kind: String? = nil, text: String? = nil, genre: String? = nil, person: String? = nil,
        sort: String? = nil, order: String? = nil, year: Int? = nil, resolution: String? = nil,
        hdr: String? = nil, audioLang: String? = nil, subtitleLang: String? = nil,
        section: String? = nil
    ) {
        self.kind = kind
        self.text = text
        self.genre = genre
        self.person = person
        self.sort = sort
        self.order = order
        self.year = year
        self.resolution = resolution
        self.hdr = hdr
        self.audioLang = audioLang
        self.subtitleLang = subtitleLang
        self.section = section
    }

    func queryItems(limit: Int, cursor: String?) -> [URLQueryItem] {
        var items = [URLQueryItem(name: "limit", value: String(limit))]
        let pairs: [(String, String?)] = [
            ("kind", kind), ("q", text), ("genre", genre), ("person", person),
            ("year", year.map { String($0) }), ("resolution", resolution), ("hdr", hdr),
            ("audio_lang", audioLang), ("subtitle_lang", subtitleLang),
            ("sort", sort), ("order", order), ("section", section), ("cursor", cursor),
        ]
        for (name, value) in pairs {
            if let value, !value.isEmpty { items.append(URLQueryItem(name: name, value: value)) }
        }
        return items
    }
}

public struct Genre: Decodable, Sendable, Hashable, Identifiable {
    public let name: String
    public let count: Int
    public var id: String { name }
}

/// Named set of folders with its own entry in the library (`GET /sections`).
public struct LibrarySection: Decodable, Sendable, Hashable, Identifiable {
    public let id: String
    public let name: String
}

public struct CastMember: Decodable, Sendable, Hashable {
    public let personId: String
    public let name: String
    public let character: String?
    public let image: String?
    enum CodingKeys: String, CodingKey {
        case name, character, image
        case personId = "person_id"
    }
}

public struct CrewMember: Decodable, Sendable, Hashable {
    public let personId: String
    public let name: String
    public let job: String
    public let image: String?
    enum CodingKeys: String, CodingKey {
        case name, job, image
        case personId = "person_id"
    }
}

/// Version (file) of a title.
public struct Version: Decodable, Sendable, Hashable, Identifiable {
    public let id: String
    public let label: String?
    /// `ok`, `missing`, `unreachable`
    public let status: String
    public let resolutionClass: String?
    public let badges: [String]
    public let durationMs: Int64?
    public let size: Int64?
    public let audioLanguages: [String]
    public let subtitleLanguages: [String]

    enum CodingKeys: String, CodingKey {
        case id, label, status, badges, size
        case resolutionClass = "resolution_class"
        case durationMs = "duration_ms"
        case audioLanguages = "audio_languages"
        case subtitleLanguages = "subtitle_languages"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        label = try c.decodeIfPresent(String.self, forKey: .label)
        status = try c.decodeIfPresent(String.self, forKey: .status) ?? "ok"
        resolutionClass = try c.decodeIfPresent(String.self, forKey: .resolutionClass)
        badges = try c.decodeIfPresent([String].self, forKey: .badges) ?? []
        durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
        size = try c.decodeIfPresent(Int64.self, forKey: .size)
        audioLanguages = try c.decodeIfPresent([String].self, forKey: .audioLanguages) ?? []
        subtitleLanguages = try c.decodeIfPresent([String].self, forKey: .subtitleLanguages) ?? []
    }

    /// Version name for selection (label from the server, otherwise badges or resolution).
    public var displayName: String {
        if let label, !label.isEmpty { return label }
        if !badges.isEmpty { return badges.prefix(3).joined(separator: " · ") }
        return resolutionClass ?? String(id.prefix(8))
    }
}

/// Title detail (`GET /items/{id}`).
public struct ItemDetail: Decodable, Sendable, Identifiable {
    public let id: String
    public let kind: String
    public let title: String
    public let originalTitle: String?
    public let year: Int?
    public let overview: String?
    public let genres: [String]
    public let images: Images
    public let rating: Double?
    public let runtimeMinutes: Int?
    public let ageRating: Int?
    public let seasonNumber: Int?
    public let episodeNumber: Int?
    public let parentId: String?
    /// Series that a season or episode belongs to.
    public let seriesId: String?
    public let seriesTitle: String?
    public let nextItemId: String?
    public let preferredVersionId: String?
    public let versions: [Version]
    public let cast: [CastMember]
    public let crew: [CrewMember]
    public let userData: UserData?
    /// Locked by the current profile's parental lock (playing requires the account PIN).
    public let locked: Bool
    /// Adult content.
    public let adult: Bool

    enum CodingKeys: String, CodingKey {
        case id, kind, title, year, overview, genres, images, rating, versions, cast, crew, locked, adult
        case originalTitle = "original_title"
        case runtimeMinutes = "runtime_minutes"
        case ageRating = "age_rating"
        case seasonNumber = "season_number"
        case episodeNumber = "episode_number"
        case parentId = "parent_id"
        case seriesId = "series_id"
        case seriesTitle = "series_title"
        case nextItemId = "next_item_id"
        case preferredVersionId = "preferred_version_id"
        case userData = "user_data"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        kind = try c.decode(String.self, forKey: .kind)
        title = try c.decode(String.self, forKey: .title)
        originalTitle = try c.decodeIfPresent(String.self, forKey: .originalTitle)
        year = try c.decodeIfPresent(Int.self, forKey: .year)
        overview = try c.decodeIfPresent(String.self, forKey: .overview)
        genres = try c.decodeIfPresent([String].self, forKey: .genres) ?? []
        images = try c.decodeIfPresent(Images.self, forKey: .images) ?? .none
        rating = try c.decodeIfPresent(Double.self, forKey: .rating)
        runtimeMinutes = try c.decodeIfPresent(Int.self, forKey: .runtimeMinutes)
        ageRating = try c.decodeIfPresent(Int.self, forKey: .ageRating)
        seasonNumber = try c.decodeIfPresent(Int.self, forKey: .seasonNumber)
        episodeNumber = try c.decodeIfPresent(Int.self, forKey: .episodeNumber)
        parentId = try c.decodeIfPresent(String.self, forKey: .parentId)
        seriesId = try c.decodeIfPresent(String.self, forKey: .seriesId)
        seriesTitle = try c.decodeIfPresent(String.self, forKey: .seriesTitle)
        nextItemId = try c.decodeIfPresent(String.self, forKey: .nextItemId)
        preferredVersionId = try c.decodeIfPresent(String.self, forKey: .preferredVersionId)
        versions = try c.decodeIfPresent([Version].self, forKey: .versions) ?? []
        cast = try c.decodeIfPresent([CastMember].self, forKey: .cast) ?? []
        crew = try c.decodeIfPresent([CrewMember].self, forKey: .crew) ?? []
        userData = try c.decodeIfPresent(UserData.self, forKey: .userData)
        locked = try c.decodeIfPresent(Bool.self, forKey: .locked) ?? false
        adult = try c.decodeIfPresent(Bool.self, forKey: .adult) ?? false
    }

    public var isPlayable: Bool { kind == "movie" || kind == "episode" }

    /// Director, for a series the creators.
    public var directors: [String] {
        crew.filter { ["Director", "Creator"].contains($0.job) }.map(\.name)
    }
}

// MARK: - People

/// Person (`GET /people/{id}`).
public struct Person: Decodable, Sendable, Identifiable {
    public let id: String
    public let name: String
    public let biography: String?
    public let birthday: String?
    public let deathday: String?
    public let placeOfBirth: String?
    public let knownFor: String?
    public let image: String?
    public let credits: [PersonCredit]

    enum CodingKeys: String, CodingKey {
        case id, name, biography, birthday, deathday, image, credits
        case placeOfBirth = "place_of_birth"
        case knownFor = "known_for"
    }
}

public struct PersonCredit: Decodable, Sendable, Hashable {
    public let item: ItemSummary
    public let roles: [PersonRole]
}

public struct PersonRole: Decodable, Sendable, Hashable {
    /// `cast` or `crew`
    public let kind: String
    public let character: String?
    public let job: String?
}

// MARK: - Lists

/// A list (favorites, watchlist, custom, shared).
public struct MediaList: Decodable, Sendable, Hashable, Identifiable {
    public let id: String
    /// `favorites`, `watchlist`, `custom`
    public let kind: String
    /// Empty for favorites and "watchlist" (the client shows the translated name).
    public let name: String
    public let description: String
    /// `private`, `shared`, `shared_edit`
    public let visibility: String
    public let own: Bool
    public let canEdit: Bool
    public let owner: String
    public let itemCount: Int

    enum CodingKeys: String, CodingKey {
        case id, kind, name, description, visibility, own, owner
        case canEdit = "can_edit"
        case itemCount = "item_count"
    }
}

public struct ListDetail: Decodable, Sendable {
    public let list: MediaList
    public let items: [ItemSummary]
}

struct CreateListRequest: Encodable {
    let name: String
    let visibility: String?
}

struct UpdateListRequest: Encodable {
    let name: String?
    let visibility: String?
}

// MARK: - Profile

/// Signed-in user (`GET /me`).
public struct Me: Decodable, Sendable {
    public let user: UserInfo
    public let deviceId: String
    /// Effective language (chosen one or the server default).
    public let language: String
    public let roleName: String
    public let permissions: [String]

    enum CodingKeys: String, CodingKey {
        case user, language, permissions
        case deviceId = "device_id"
        case roleName = "role_name"
    }
}

public struct UserInfo: Decodable, Sendable {
    public let id: String
    public let username: String
    public let role: String
    /// Chosen language, `nil` = server default.
    public let language: String?
}

/// `{"language": null}` = server default language (null must be sent).
struct SetLanguageRequest: Encodable {
    let language: String?
    enum CodingKeys: String, CodingKey { case language }
    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(language, forKey: .language)
    }
}

struct ChangePasswordRequest: Encodable {
    let currentPassword: String
    let newPassword: String
    enum CodingKeys: String, CodingKey {
        case currentPassword = "current_password"
        case newPassword = "new_password"
    }
}

public struct Device: Decodable, Sendable, Identifiable, Hashable {
    public let id: String
    public let name: String
    public let platform: String
    public let appVersion: String?
    public let lastSeenAt: String?
    public let current: Bool

    enum CodingKeys: String, CodingKey {
        case id, name, platform, current
        case appVersion = "app_version"
        case lastSeenAt = "last_seen_at"
    }
}

/// When the server turns subtitles on by itself.
public enum SubtitleMode: String, Codable, Sendable, CaseIterable, Identifiable {
    /// Never, not even forced.
    case off
    /// Only forced subtitles in the audio language (translation of foreign-language passages).
    case forced
    /// Full subtitles when the audio is not in any of the user's audio languages.
    case foreign
    /// Always full subtitles in the subtitle language.
    case always

    public var id: String { rawValue }
}

/// The user's default audio and subtitle languages (`/me/track-preferences`), applied on all
/// devices; the server uses them in the playback plan. Empty list = interface language.
public struct TrackPreferences: Codable, Sendable, Equatable {
    /// Languages that can be chosen (ISO 639-2, as returned by the server).
    public static let languages = [
        "cze", "slo", "eng", "ger", "fre", "spa", "ita", "pol", "hun", "rus", "ukr", "jpn", "kor", "chi",
    ]
    /// Maximum number of languages in one list.
    public static let maxLanguages = 8

    /// Audio languages in order (the first takes precedence).
    public var audioLanguages: [String]
    /// Subtitle languages in order.
    public var subtitleLanguages: [String]
    public var subtitleMode: SubtitleMode

    public init(audioLanguages: [String] = [], subtitleLanguages: [String] = [], subtitleMode: SubtitleMode = .forced) {
        self.audioLanguages = audioLanguages
        self.subtitleLanguages = subtitleLanguages
        self.subtitleMode = subtitleMode
    }

    enum CodingKeys: String, CodingKey {
        case audioLanguages = "audio_languages"
        case subtitleLanguages = "subtitle_languages"
        case subtitleMode = "subtitle_mode"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        audioLanguages = try c.decodeIfPresent([String].self, forKey: .audioLanguages) ?? []
        subtitleLanguages = try c.decodeIfPresent([String].self, forKey: .subtitleLanguages) ?? []
        // unknown mode (newer server) = server default
        subtitleMode = try c.decodeIfPresent(String.self, forKey: .subtitleMode).flatMap(SubtitleMode.init(rawValue:)) ?? .forced
    }
}

/// Subtitle font edge.
public enum SubtitleEdge: String, Codable, Sendable, CaseIterable, Identifiable {
    /// Black outline around the letters.
    case outline
    /// Drop shadow.
    case shadow
    /// Semi-transparent black background.
    case box
    /// No effect (`none`; different name to avoid confusion with `Optional.none`).
    case plain = "none"

    public var id: String { rawValue }
}

/// Appearance of the user's text subtitles (`/me/subtitle-style`), applied in all apps.
/// Missing or invalid field = default value.
public struct SubtitleStyle: Codable, Sendable, Equatable {
    /// Sizes that can be chosen (multiple of the default size).
    public static let sizes: [Double] = [0.75, 1, 1.3, 1.6, 2, 2.5]
    /// Colors that can be chosen (same as on the web).
    public static let colors = ["#ffffff", "#fff27a", "#f5b83d", "#7ee2ff", "#9dff8a", "#ff9de2"]
    /// Height step (shift up / down).
    public static let positionStep = 5
    /// Ranges accepted by the server.
    public static let scaleRange = 0.5...3.0
    public static let positionRange = 50...100

    /// Multiple of the default font size (1 = default).
    public var scale: Double
    /// Font color `#rrggbb`.
    public var color: String
    public var edge: SubtitleEdge
    /// Height: 100 = usual place at the bottom, 50 = roughly the middle of the picture.
    public var position: Int
    public var bold: Bool

    public init(scale: Double = 1, color: String = "#ffffff", edge: SubtitleEdge = .outline, position: Int = 100, bold: Bool = false) {
        self.scale = scale
        self.color = color
        self.edge = edge
        self.position = position
        self.bold = bold
    }

    enum CodingKeys: String, CodingKey {
        case scale, color, edge, position, bold
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let defaults = SubtitleStyle()
        let scale = try c.decodeIfPresent(Double.self, forKey: .scale) ?? defaults.scale
        self.scale = min(max(scale, Self.scaleRange.lowerBound), Self.scaleRange.upperBound)
        let color = try c.decodeIfPresent(String.self, forKey: .color)?.lowercased()
        self.color = color.flatMap { Self.rgb($0) != nil ? $0 : nil } ?? defaults.color
        // unknown edge (newer server) = default
        edge = try c.decodeIfPresent(String.self, forKey: .edge).flatMap(SubtitleEdge.init(rawValue:)) ?? defaults.edge
        let position = try c.decodeIfPresent(Int.self, forKey: .position) ?? defaults.position
        self.position = min(max(position, Self.positionRange.lowerBound), Self.positionRange.upperBound)
        bold = try c.decodeIfPresent(Bool.self, forKey: .bold) ?? defaults.bold
    }

    /// Color components `#rrggbb` (0–1), `nil` = invalid color.
    public static func rgb(_ hex: String) -> (red: Double, green: Double, blue: Double)? {
        guard hex.count == 7, hex.hasPrefix("#"), hex.dropFirst().allSatisfy(\.isHexDigit), let value = UInt32(hex.dropFirst(), radix: 16) else { return nil }
        return (Double(value >> 16 & 0xff) / 255, Double(value >> 8 & 0xff) / 255, Double(value & 0xff) / 255)
    }

    /// Shift above the usual place as a fraction of the picture height (as on the web: 100 → 0, 50 → 0.42).
    public var raise: Double {
        Double(100 - position) * 0.0084
    }
}

/// `{"media_file_id": null}` = back to automatic version selection.
struct PreferredVersionRequest: Encodable {
    let mediaFileId: String?
    enum CodingKeys: String, CodingKey { case mediaFileId = "media_file_id" }
    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(mediaFileId, forKey: .mediaFileId)
    }
}

// MARK: - Home page

public struct BlockItem: Decodable, Sendable, Hashable {
    public let itemId: String
    /// Progress 0–1 (in progress).
    public let progress: Double?
    enum CodingKeys: String, CodingKey {
        case progress
        case itemId = "item_id"
    }
}

/// Home screen block; an unknown type is skipped. `link` on a row = "Show all"
/// (web path, e.g. `/library?kind=movie&sort=added` or `/lists/{id}`).
public enum HomeBlock: Decodable, Sendable, Identifiable {
    case row(id: String, title: String, items: [BlockItem], link: String?)
    case other(id: String)

    enum CodingKeys: String, CodingKey { case id, type, title, items, link }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let id = try c.decode(String.self, forKey: .id)
        switch try c.decode(String.self, forKey: .type) {
        case "row", "grid":
            self = .row(
                id: id,
                title: try c.decodeIfPresent(String.self, forKey: .title) ?? "",
                items: try c.decodeIfPresent([BlockItem].self, forKey: .items) ?? [],
                link: try c.decodeIfPresent(String.self, forKey: .link)
            )
        default:
            self = .other(id: id)
        }
    }

    public var id: String {
        switch self {
        case let .row(id, _, _, _), let .other(id): id
        }
    }
}

public struct Home: Decodable, Sendable {
    public let blocks: [HomeBlock]
    public let items: [String: ItemSummary]
}

// MARK: - Playback

/// Playback plan request; `nil` = the server picks.
public struct PlanRequest: Encodable, Sendable {
    public var mediaItemId: String
    public var mediaFileId: String?
    public var audioStream: Int?
    /// `off`, `emb_{file}_{index}`, `ext_{id}`
    public var subtitle: String?
    /// `nil` = the server returns the resume position.
    public var startMs: Int64?

    public init(
        mediaItemId: String, mediaFileId: String? = nil, audioStream: Int? = nil,
        subtitle: String? = nil, startMs: Int64? = nil
    ) {
        self.mediaItemId = mediaItemId
        self.mediaFileId = mediaFileId
        self.audioStream = audioStream
        self.subtitle = subtitle
        self.startMs = startMs
    }

    enum CodingKeys: String, CodingKey {
        case subtitle
        case mediaItemId = "media_item_id"
        case mediaFileId = "media_file_id"
        case audioStream = "audio_stream"
        case startMs = "start_ms"
    }
}

/// Selectable audio track.
public struct AudioOption: Decodable, Sendable, Hashable, Identifiable {
    public let stream: Int
    public let codec: String
    public let channels: Int?
    public let language: String?
    public let title: String?
    public let isCommentary: Bool
    /// `direct`, `generated`, `transcode`, `no`
    public let playable: String

    public var id: Int { stream }

    enum CodingKeys: String, CodingKey {
        case stream, codec, channels, language, title, playable
        case isCommentary = "is_commentary"
    }
}

/// Subtitles in the plan.
public struct SubtitleOption: Decodable, Sendable, Hashable, Identifiable {
    /// `track_ref` (`emb_{file}_{index}` or `ext_{id}`)
    public let id: String
    public let language: String?
    public let title: String?
    public let codec: String
    /// Format for the client (`webvtt`, `ass`, …).
    public let format: String
    /// `embedded` or `external`
    public let delivery: String
    public let isForced: Bool
    public let isSdh: Bool
    public let available: Bool
    public let selected: Bool
    /// Signed URL of the subtitle file (`delivery = external`).
    public let url: String?

    enum CodingKeys: String, CodingKey {
        case id, language, title, codec, format, delivery, available, selected, url
        case isForced = "is_forced"
        case isSdh = "is_sdh"
    }
}

public struct AudioOut: Decodable, Sendable {
    public let sourceStream: Int
    public let language: String?
    enum CodingKeys: String, CodingKey {
        case language
        case sourceStream = "source_stream"
    }
}

/// Playback plan from the server.
public struct Plan: Decodable, Sendable {
    /// `direct`, `remux`, `audio_transcode`, `unsupported`
    public let method: String
    /// Signed URL of the stream or HLS playlist (relative), `nil` = cannot be played.
    public let url: String?
    public let mediaFileId: String
    public let sessionId: String?
    /// Media time at the start of the stream (HLS starts at the resume position).
    public let streamOffsetMs: Int64
    public let resumeMs: Int64
    public let durationMs: Int64?
    public let reasons: [String]
    public let nextItemId: String?
    public let audio: AudioOut?
    public let audioOptions: [AudioOption]
    public let subtitles: [SubtitleOption]

    enum CodingKeys: String, CodingKey {
        case method, url, reasons, audio, subtitles
        case mediaFileId = "media_file_id"
        case sessionId = "session_id"
        case streamOffsetMs = "stream_offset_ms"
        case resumeMs = "resume_ms"
        case durationMs = "duration_ms"
        case nextItemId = "next_item_id"
        case audioOptions = "audio_options"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        method = try c.decode(String.self, forKey: .method)
        url = try c.decodeIfPresent(String.self, forKey: .url)
        mediaFileId = try c.decode(String.self, forKey: .mediaFileId)
        sessionId = try c.decodeIfPresent(String.self, forKey: .sessionId)
        streamOffsetMs = try c.decodeIfPresent(Int64.self, forKey: .streamOffsetMs) ?? 0
        resumeMs = try c.decodeIfPresent(Int64.self, forKey: .resumeMs) ?? 0
        durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs)
        reasons = try c.decodeIfPresent([String].self, forKey: .reasons) ?? []
        nextItemId = try c.decodeIfPresent(String.self, forKey: .nextItemId)
        audio = try c.decodeIfPresent(AudioOut.self, forKey: .audio)
        audioOptions = try c.decodeIfPresent([AudioOption].self, forKey: .audioOptions) ?? []
        subtitles = try c.decodeIfPresent([SubtitleOption].self, forKey: .subtitles) ?? []
    }

    /// Direct play (file served directly); otherwise an HLS session.
    public var isDirect: Bool { method == "direct" }
}

struct SeekRequest: Encodable {
    let positionMs: Int64
    enum CodingKeys: String, CodingKey { case positionMs = "position_ms" }
}

struct SeekResponse: Decodable {
    let streamOffsetMs: Int64
    enum CodingKeys: String, CodingKey { case streamOffsetMs = "stream_offset_ms" }
}

public enum ProgressEvent: String, Encodable, Sendable {
    case start, progress, pause, seek, stop
}

/// Playback progress report.
public struct ProgressReport: Encodable, Sendable {
    public let mediaItemId: String
    public let mediaFileId: String?
    public let positionMs: Int64
    public let durationMs: Int64?
    public let event: ProgressEvent
    public let sessionId: String?
    public let audioLanguage: String?
    public let subtitleLanguage: String?

    public init(
        mediaItemId: String, mediaFileId: String?, positionMs: Int64, durationMs: Int64?,
        event: ProgressEvent, sessionId: String?, audioLanguage: String?, subtitleLanguage: String?
    ) {
        self.mediaItemId = mediaItemId
        self.mediaFileId = mediaFileId
        self.positionMs = max(0, positionMs)
        self.durationMs = durationMs
        self.event = event
        self.sessionId = sessionId
        self.audioLanguage = audioLanguage
        self.subtitleLanguage = subtitleLanguage
    }

    enum CodingKeys: String, CodingKey {
        case event
        case mediaItemId = "media_item_id"
        case mediaFileId = "media_file_id"
        case positionMs = "position_ms"
        case durationMs = "duration_ms"
        case sessionId = "session_id"
        case audioLanguage = "audio_language"
        case subtitleLanguage = "subtitle_language"
    }
}
