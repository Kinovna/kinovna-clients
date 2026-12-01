import KinovnaKit
import SwiftUI

/// Subtitles over the picture in the user's appearance (`/me/subtitle-style`): in the player and in the preview
/// in settings. Bottom center; height 100 = usual place, 50 = roughly the middle of the picture.
struct SubtitleOverlay: View {
    let text: String?
    let style: SubtitleStyle
    /// Font size at scale 1.
    var baseSize: CGFloat = Self.playerFontSize
    /// Distance from the bottom edge at the usual place.
    var bottomInset: CGFloat = Self.playerBottomInset
    var horizontalPadding: CGFloat = 40

    #if os(tvOS)
    static let playerFontSize: CGFloat = 44
    static let playerBottomInset: CGFloat = 80
    #else
    static let playerFontSize: CGFloat = 20
    static let playerBottomInset: CGFloat = 30
    #endif

    var body: some View {
        GeometryReader { geo in
            VStack {
                Spacer()
                if let text {
                    SubtitleLine(text: text, style: style, baseSize: baseSize)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.bottom, bottomInset + CGFloat(style.raise) * geo.size.height)
        }
        .padding(.horizontal, horizontalPadding)
        .allowsHitTesting(false)
    }
}

/// Subtitle text: size × scale, color, bold and edge (outline, shadow, background, none).
private struct SubtitleLine: View {
    let text: String
    let style: SubtitleStyle
    let baseSize: CGFloat

    private var size: CGFloat {
        (baseSize * CGFloat(style.scale)).rounded()
    }

    var body: some View {
        edge(
            Text(text)
                .font(.system(size: size, weight: style.bold ? .bold : .regular))
                .foregroundStyle(Color(subtitleHex: style.color))
                .multilineTextAlignment(.center)
        )
    }

    @ViewBuilder
    private func edge(_ text: some View) -> some View {
        switch style.edge {
        case .outline:
            // four sharp shadows to the sides = outline, plus a soft one for bright pictures
            let width = max(1, size / 30)
            text
                .shadow(color: .black, radius: 0, x: -width, y: -width)
                .shadow(color: .black, radius: 0, x: width, y: -width)
                .shadow(color: .black, radius: 0, x: -width, y: width)
                .shadow(color: .black, radius: 0, x: width, y: width)
                .shadow(color: .black, radius: width * 2)
        case .shadow:
            let offset = max(1, size / 14)
            text.shadow(color: .black.opacity(0.9), radius: offset * 2, x: offset, y: offset)
        case .box:
            text
                .padding(.horizontal, size * 0.45)
                .padding(.vertical, size * 0.1)
                .background(.black.opacity(0.65), in: RoundedRectangle(cornerRadius: 4))
        case .plain:
            text
        }
    }
}

/// Subtitle preview on a dark "picture" (appearance settings); rendered as in the player,
/// font scaled by the preview width.
struct SubtitlePreview: View {
    let style: SubtitleStyle

    var body: some View {
        GeometryReader { geo in
            SubtitleOverlay(
                text: String(localized: "This is how subtitles will look."),
                style: style,
                baseSize: max(14, min(40, geo.size.width * 0.026)),
                bottomInset: geo.size.height * 0.08,
                horizontalPadding: geo.size.width * 0.05
            )
        }
        .aspectRatio(16 / 9, contentMode: .fit)
        .background(
            LinearGradient(
                colors: [Color(red: 0.2, green: 0.25, blue: 0.33), Color(red: 0.12, green: 0.16, blue: 0.23), .black],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        )
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .accessibilityHidden(true)
    }
}

extension Color {
    /// Subtitle color `#rrggbb`; invalid = white.
    init(subtitleHex hex: String) {
        let rgb = SubtitleStyle.rgb(hex) ?? (red: 1.0, green: 1.0, blue: 1.0)
        self.init(red: rgb.red, green: rgb.green, blue: rgb.blue)
    }
}
