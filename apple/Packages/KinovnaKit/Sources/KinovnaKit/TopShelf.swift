// Top Shelf on Apple TV: when the home page loads, the app stores the "Continue" and "Next episode"
// rows in shared storage (App Group); the Top Shelf extension displays them from there
// (no sign-in needed, images are signed URLs).

import Foundation

public struct TopShelfEntry: Codable, Sendable, Equatable {
    public let id: String
    public let title: String
    public let subtitle: String?
    /// Absolute (signed) image URL.
    public let image: URL?
    public let progress: Double?

    public init(id: String, title: String, subtitle: String?, image: URL?, progress: Double?) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.image = image
        self.progress = progress
    }

    /// Link for the app: play or open the detail.
    public var playURL: URL { URL(string: "kinovna://play/\(id)")! }
    public var detailURL: URL { URL(string: "kinovna://item/\(id)")! }
}

public struct TopShelfSection: Codable, Sendable, Equatable {
    public let title: String
    public let entries: [TopShelfEntry]

    public init(title: String, entries: [TopShelfEntry]) {
        self.title = title
        self.entries = entries
    }
}

public enum TopShelfStore {
    public static let appGroup = "group.cz.kinovna"
    private static let key = "topshelf.sections"

    private static var defaults: UserDefaults? { UserDefaults(suiteName: appGroup) }

    public static func save(_ sections: [TopShelfSection]) {
        guard let defaults, let data = try? JSONEncoder().encode(sections) else { return }
        if defaults.data(forKey: key) != data { defaults.set(data, forKey: key) }
    }

    public static func load() -> [TopShelfSection] {
        guard let data = defaults?.data(forKey: key) else { return [] }
        return (try? JSONDecoder().decode([TopShelfSection].self, from: data)) ?? []
    }

    /// Show nothing after sign-out.
    public static func clear() {
        defaults?.removeObject(forKey: key)
    }
}

extension Session {
    /// Home page rows with in-progress and next episodes (at most 2 rows of 10 items each).
    public func publishTopShelf(_ home: Home) {
        var sections: [TopShelfSection] = []
        for block in home.blocks {
            guard case let .row(id, title, items, _) = block, id.contains("continue") || id.contains("next") else { continue }
            let entries = items.prefix(10).compactMap { entry -> TopShelfEntry? in
                guard let item = home.items[entry.itemId] else { return nil }
                let episode = item.kind == "episode"
                let subtitle = episode ? item.seasonNumber.flatMap { s in item.episodeNumber.map { "S\(s)E\($0) · \(item.title)" } } : item.year.map(String.init)
                return TopShelfEntry(
                    id: item.id,
                    title: item.seriesTitle ?? item.title,
                    subtitle: subtitle,
                    image: absolute(item.images.still ?? item.images.backdrop ?? item.images.poster, width: 800),
                    progress: entry.progress ?? item.userData?.progress
                )
            }
            if !entries.isEmpty { sections.append(TopShelfSection(title: title, entries: entries)) }
            if sections.count == 2 { break }
        }
        TopShelfStore.save(sections)
    }
}
