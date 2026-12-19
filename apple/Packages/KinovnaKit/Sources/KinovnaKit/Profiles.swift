// Account profiles (`/profiles`) and parental lock: the "Who's watching?" profile picker and unlocking
// a locked title with the account PIN. Profile management and PIN setup stay on the web.

import Foundation

/// Profiles of the signed-in user's account (`GET /profiles`).
public struct AccountProfiles: Decodable, Sendable, Equatable {
    public let accountId: String
    /// Current profile of the device.
    public let currentId: String
    /// The signed-in user is the account owner and may manage profiles (on the web).
    public let canManage: Bool
    /// The account has a PIN set (locked titles cannot be unlocked without it).
    public let hasPin: Bool
    /// Owner first, then profiles by creation order.
    public let profiles: [AccountProfile]

    enum CodingKeys: String, CodingKey {
        case profiles
        case accountId = "account_id"
        case currentId = "current_id"
        case canManage = "can_manage"
        case hasPin = "has_pin"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        accountId = try c.decodeIfPresent(String.self, forKey: .accountId) ?? ""
        currentId = try c.decode(String.self, forKey: .currentId)
        canManage = try c.decodeIfPresent(Bool.self, forKey: .canManage) ?? false
        hasPin = try c.decodeIfPresent(Bool.self, forKey: .hasPin) ?? false
        profiles = try c.decodeIfPresent([AccountProfile].self, forKey: .profiles) ?? []
    }

    /// Current profile.
    public var current: AccountProfile? {
        profiles.first { $0.id == currentId }
    }
}

/// Account profile.
public struct AccountProfile: Decodable, Sendable, Hashable, Identifiable {
    /// Avatar colors to choose from when a profile has none of its own (same as the web).
    public static let colors = ["#e8a33d", "#e5484d", "#30a46c", "#0090ff", "#8e4ec6", "#d6409f", "#12a594", "#6e6e7a"]

    public let id: String
    public let name: String
    /// Avatar color `#rrggbb`, `nil` = derived from the id.
    public let avatarColor: String?
    /// Profile picture (relative server path), `nil` = the color circle with the initial.
    public let avatarUrl: String?
    /// Account owner.
    public let owner: Bool
    /// The profile has content restrictions (parental lock).
    public let restricted: Bool
    public let restriction: ProfileRestriction

    enum CodingKeys: String, CodingKey {
        case id, name, owner, restricted, restriction
        case avatarColor = "avatar_color"
        case avatarUrl = "avatar_url"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        avatarColor = try c.decodeIfPresent(String.self, forKey: .avatarColor)
        avatarUrl = try c.decodeIfPresent(String.self, forKey: .avatarUrl)
        owner = try c.decodeIfPresent(Bool.self, forKey: .owner) ?? false
        restricted = try c.decodeIfPresent(Bool.self, forKey: .restricted) ?? false
        restriction = try c.decodeIfPresent(ProfileRestriction.self, forKey: .restriction) ?? ProfileRestriction()
    }

    /// Avatar color `#rrggbb`: custom, otherwise derived from the id (same hash as the web,
    /// `hash = (hash * 31 + UTF-16 code unit) mod 2^32`).
    public var color: String {
        if let avatarColor, SubtitleStyle.rgb(avatarColor.lowercased()) != nil { return avatarColor.lowercased() }
        var hash: UInt32 = 0
        for unit in id.utf16 {
            hash = hash &* 31 &+ UInt32(unit)
        }
        return Self.colors[Int(hash % UInt32(Self.colors.count))]
    }

    /// Avatar color components (0–1).
    public var rgb: (red: Double, green: Double, blue: Double) {
        SubtitleStyle.rgb(color) ?? (red: 0.43, green: 0.43, blue: 0.48)
    }

    /// Initial letter of the name for the avatar.
    public var initial: String {
        name.trimmingCharacters(in: .whitespaces).first.map { String($0).uppercased() } ?? "?"
    }
}

/// Profile content restrictions: titles above the limit are shown with a lock and play after entering the PIN.
public struct ProfileRestriction: Decodable, Sendable, Hashable {
    /// Highest age without a lock, `nil` = no age restriction.
    public let maxAge: Int?
    public let allowUnrated: Bool
    public let blockAdult: Bool
    public let blockedGenres: [String]

    public init(maxAge: Int? = nil, allowUnrated: Bool = false, blockAdult: Bool = false, blockedGenres: [String] = []) {
        self.maxAge = maxAge
        self.allowUnrated = allowUnrated
        self.blockAdult = blockAdult
        self.blockedGenres = blockedGenres
    }

    enum CodingKeys: String, CodingKey {
        case maxAge = "max_age"
        case allowUnrated = "allow_unrated"
        case blockAdult = "block_adult"
        case blockedGenres = "blocked_genres"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        maxAge = try c.decodeIfPresent(Int.self, forKey: .maxAge)
        allowUnrated = try c.decodeIfPresent(Bool.self, forKey: .allowUnrated) ?? false
        blockAdult = try c.decodeIfPresent(Bool.self, forKey: .blockAdult) ?? false
        blockedGenres = try c.decodeIfPresent([String].self, forKey: .blockedGenres) ?? []
    }
}

struct UnlockRequest: Encodable {
    let itemId: String
    let pin: String
    enum CodingKeys: String, CodingKey {
        case pin
        case itemId = "item_id"
    }
}

/// Result of unlocking a title with the account PIN.
public enum UnlockResult: Sendable, Equatable {
    case unlocked
    /// Incorrect PIN (422).
    case wrongPin
    /// The account has no PIN set (409).
    case noPin
    /// Too many failed attempts (503).
    case tooManyAttempts

    /// Result by response status code; any other code = `nil` (generic error).
    static func from(status: Int) -> UnlockResult? {
        switch status {
        case 422: return UnlockResult.wrongPin
        case 409: return UnlockResult.noPin
        case 503: return UnlockResult.tooManyAttempts
        default: return nil
        }
    }
}

/// Account PIN: 4–8 digits.
public enum ParentalPin {
    public static let minLength = 4
    public static let maxLength = 8

    public static func isValid(_ pin: String) -> Bool {
        (minLength...maxLength).contains(pin.count) && pin.allSatisfy { $0.isASCII && $0.isNumber }
    }
}

extension Problem {
    /// The title is locked by the parental lock in the current profile (playing requires the PIN).
    public var isPinRequired: Bool { code == "pin_required" }
}

/// The error is "title locked by the parental lock" (403 `pin_required`).
public func isPinRequired(_ error: Error) -> Bool {
    (error as? Problem)?.isPinRequired == true
}
