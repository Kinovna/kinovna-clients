// UI texts derived from API data (track languages, track labels, durations), shared by both apps.

import Foundation

public enum Format {
    /// ISO 639-2/B codes that `Locale` does not know (it only knows 639-2/T).
    private static let bibliographic = [
        "cze": "ces", "slo": "slk", "ger": "deu", "fre": "fra", "chi": "zho", "dut": "nld",
        "gre": "ell", "per": "fas", "rum": "ron", "arm": "hye", "geo": "kat", "ice": "isl",
        "mac": "mkd", "may": "msa", "alb": "sqi", "baq": "eus", "bur": "mya", "tib": "bod", "wel": "cym",
    ]

    /// `cze` / `cs` → "Czech" (in the device language); unknown code in uppercase.
    public static func language(_ code: String?, locale: Locale = .current) -> String? {
        guard let code, !code.isEmpty, code != "und" else { return nil }
        let normalized = bibliographic[code.lowercased()] ?? code.lowercased()
        if let name = locale.localizedString(forLanguageCode: normalized), name.lowercased() != normalized {
            return name.prefix(1).uppercased() + name.dropFirst()
        }
        return code.uppercased()
    }

    /// Uniform language code for comparing tracks: `cze` / `ces` / `cs` → `ces` (ISO 639-2/T).
    public static func languageKey(_ code: String?) -> String? {
        guard let code, !code.isEmpty, code != "und" else { return nil }
        let normalized = bibliographic[code.lowercased()] ?? code.lowercased()
        return Locale.LanguageCode(normalized).identifier(.alpha3) ?? normalized
    }

    /// Channels: 2 → "2.0", 6 → "5.1", 8 → "7.1".
    public static func channels(_ count: Int?) -> String? {
        guard let count, count > 0 else { return nil }
        switch count {
        case 1: return "1.0"
        case 2: return "2.0"
        case 6: return "5.1"
        case 8: return "7.1"
        default: return "\(count)ch"
        }
    }

    /// Audio track: "Czech · EAC3 5.1 · commentary".
    public static func audio(_ option: AudioOption, commentary: String = "Commentary") -> String {
        var parts: [String] = []
        parts.append(option.title.flatMap { $0.isEmpty ? nil : $0 } ?? language(option.language) ?? "#\(option.stream)")
        parts.append([option.codec.uppercased(), channels(option.channels)].compactMap { $0 }.joined(separator: " "))
        if option.isCommentary { parts.append(commentary) }
        return parts.joined(separator: " · ")
    }

    /// Subtitles: "Czech · forced".
    public static func subtitle(_ option: SubtitleOption, forced: String = "Forced", sdh: String = "SDH") -> String {
        var parts: [String] = [language(option.language) ?? option.title ?? option.codec.uppercased()]
        if let title = option.title, !title.isEmpty, language(option.language) != nil, title != parts[0] {
            parts.append(title)
        }
        if option.isForced { parts.append(forced) }
        if option.isSdh { parts.append(sdh) }
        return parts.joined(separator: " · ")
    }

    /// Playback time: `1:02:03` or `2:03`.
    public static func clock(_ ms: Int64) -> String {
        let total = max(0, ms / 1000)
        let h = total / 3600, m = (total % 3600) / 60, s = total % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }

    /// Title duration: "2 h 15 min" or "45 min".
    public static func runtime(minutes: Int?) -> String? {
        guard let minutes, minutes > 0 else { return nil }
        let formatter = DateComponentsFormatter()
        formatter.allowedUnits = minutes >= 60 ? [.hour, .minute] : [.minute]
        formatter.unitsStyle = .abbreviated
        return formatter.string(from: TimeInterval(minutes * 60))
    }

    /// File size: "4.2 GB".
    public static func size(_ bytes: Int64?) -> String? {
        guard let bytes, bytes > 0 else { return nil }
        return ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }

    /// Rating 0–10 with one decimal place.
    public static func rating(_ value: Double?) -> String? {
        guard let value, value > 0 else { return nil }
        return value.formatted(.number.precision(.fractionLength(1)))
    }
}
