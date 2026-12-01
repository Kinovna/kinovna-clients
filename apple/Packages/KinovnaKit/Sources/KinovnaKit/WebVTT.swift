// WebVTT subtitles from the server (`GET /subtitles/{ref}.vtt`): the client renders them itself over the video,
// so they work the same for direct play and HLS and switch without a new plan.

import Foundation

public struct SubtitleCue: Sendable, Equatable {
    public let startMs: Int64
    public let endMs: Int64
    public let text: String
}

public struct WebVTT: Sendable {
    /// Sorted by start time.
    public let cues: [SubtitleCue]

    public init(_ text: String) {
        var cues: [SubtitleCue] = []
        let normalized = text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        for block in normalized.components(separatedBy: "\n\n") {
            let lines = block.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
            guard let timing = lines.firstIndex(where: { $0.contains("-->") }) else { continue }
            let parts = lines[timing].components(separatedBy: "-->")
            guard parts.count == 2,
                  let start = Self.time(parts[0]),
                  let end = Self.time(parts[1].split(separator: " ", omittingEmptySubsequences: true).first.map(String.init) ?? "")
            else { continue }
            let body = lines[(timing + 1)...]
                .map(Self.stripTags)
                .joined(separator: "\n")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if !body.isEmpty { cues.append(SubtitleCue(startMs: start, endMs: end, text: body)) }
        }
        self.cues = cues.sorted { $0.startMs < $1.startMs }
    }

    /// Subtitle text at a given time (several simultaneous cues stacked), `nil` = nothing.
    public func text(at ms: Int64) -> String? {
        // binary search for the last cue that started no later than `ms`
        var low = 0, high = cues.count
        while low < high {
            let mid = (low + high) / 2
            if cues[mid].startMs <= ms { low = mid + 1 } else { high = mid }
        }
        var lines: [String] = []
        var i = low - 1
        // cues may overlap: walk back through a few previous ones
        while i >= 0, low - i <= 8 {
            let cue = cues[i]
            if cue.endMs > ms { lines.insert(cue.text, at: 0) }
            i -= 1
        }
        return lines.isEmpty ? nil : lines.joined(separator: "\n")
    }

    /// `01:02:03.456`, `02:03.456` or with a comma (SRT) → ms.
    static func time(_ raw: String) -> Int64? {
        let text = raw.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: ",", with: ".")
        let parts = text.split(separator: ":")
        guard (2...3).contains(parts.count) else { return nil }
        let secParts = parts.last!.split(separator: ".")
        guard let seconds = Int64(secParts[0]) else { return nil }
        var millis: Int64 = 0
        if secParts.count > 1 {
            let frac = String(secParts[1].prefix(3)).padding(toLength: 3, withPad: "0", startingAt: 0)
            millis = Int64(frac) ?? 0
        }
        let numbers = parts.dropLast().compactMap { Int64($0) }
        guard numbers.count == parts.count - 1 else { return nil }
        let minutes = numbers.last ?? 0
        let hours = numbers.count == 2 ? numbers[0] : 0
        return ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis
    }

    /// Strips tags (`<i>`, `<c.yellow>`, `<00:01.000>`) and decodes entities.
    static func stripTags(_ line: String) -> String {
        var out = ""
        var inTag = false
        for ch in line {
            if ch == "<" { inTag = true; continue }
            if ch == ">" { inTag = false; continue }
            if !inTag { out.append(ch) }
        }
        return out
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&lrm;", with: "")
            .replacingOccurrences(of: "&rlm;", with: "")
    }
}
