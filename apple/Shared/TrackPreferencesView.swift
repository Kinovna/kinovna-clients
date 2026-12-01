import KinovnaKit
import SwiftUI

/// Default audio and subtitle languages and when to turn subtitles on (apply in all apps; tracks
/// in the playback plan are chosen by the server, a manual choice in the player for a title takes precedence) and subtitle appearance.
struct TrackPreferencesView: View {
    @Environment(Session.self) private var session
    /// Effective interface language (`me.language`), used when the list is empty.
    let uiLanguage: String

    var body: some View {
        Loader(load: { try await session.trackPreferences() }) { saved in
            TrackPreferencesForm(saved: saved, uiLanguage: Format.language(uiLanguage) ?? uiLanguage)
        }
        .navigationTitle("Audio and subtitles")
        // the user may have changed the subtitle appearance elsewhere in the meantime
        .task(id: session.revision) { _ = try? await session.loadSubtitleStyle() }
    }
}

private struct TrackPreferencesForm: View {
    @Environment(Session.self) private var session
    let saved: TrackPreferences
    let uiLanguage: String
    @State private var draft: TrackPreferences
    @State private var busy = false
    /// Last saved (server response): "saved" message until something changes.
    @State private var stored: TrackPreferences?
    @State private var error: String?

    init(saved: TrackPreferences, uiLanguage: String) {
        self.saved = saved
        self.uiLanguage = uiLanguage
        _draft = State(initialValue: saved)
    }

    var body: some View {
        Form {
            LanguageListSection(
                title: "Audio language",
                footer: "In this order; when no track matches, the file's default track plays.",
                uiLanguage: uiLanguage,
                languages: $draft.audioLanguages
            )
            Section {
                Picker("Subtitles", selection: $draft.subtitleMode) {
                    ForEach(SubtitleMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
            } footer: {
                Text(draft.subtitleMode.hint)
            }
            if draft.subtitleMode != .off {
                LanguageListSection(title: "Subtitle language", uiLanguage: uiLanguage, languages: $draft.subtitleLanguages)
            }
            Section {
                Button("Save", action: save)
                    .disabled(busy || draft == saved)
                if draft == stored {
                    Label("Audio and subtitle settings saved", systemImage: "checkmark.circle.fill")
                        .foregroundStyle(.green)
                }
                ErrorText(error: error)
            } footer: {
                Text("A track picked manually in the player is remembered for that movie or series.")
            }
            SubtitleLookSections(saved: session.subtitleStyle)
        }
        // reloaded from the server (after saving or another change)
        .onChange(of: saved) { draft = saved }
    }

    private func save() {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                // the server normalizes the languages (codes, duplicates)
                let result = try await session.setTrackPreferences(draft)
                draft = result
                stored = result
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}

/// Ordered list of languages (ISO 639-2): the first takes precedence, empty = interface language.
/// A language can be moved up or removed (menu on the row), more can be added from the menu.
private struct LanguageListSection: View {
    let title: LocalizedStringKey
    var footer: LocalizedStringKey?
    let uiLanguage: String
    @Binding var languages: [String]

    private var available: [String] {
        TrackPreferences.languages.filter { !languages.contains($0) }
    }

    var body: some View {
        Section {
            if languages.isEmpty {
                Text("Interface language (\(uiLanguage))")
                    .foregroundStyle(.secondary)
            }
            ForEach(Array(languages.enumerated()), id: \.element) { index, code in
                Menu {
                    if index > 0 {
                        Button { promote(index) } label: {
                            Label("Move up", systemImage: "arrow.up")
                        }
                    }
                    Button(role: .destructive) { languages.removeAll { $0 == code } } label: {
                        Label("Remove", systemImage: "minus.circle")
                    }
                } label: {
                    HStack {
                        Text(verbatim: "\(index + 1).")
                            .monospacedDigit()
                            .foregroundStyle(.secondary)
                        Text(verbatim: name(code))
                        Spacer()
                    }
                    .contentShape(Rectangle())
                }
                .foregroundStyle(.primary)
            }
            if !available.isEmpty, languages.count < TrackPreferences.maxLanguages {
                Menu {
                    ForEach(available, id: \.self) { code in
                        Button(name(code)) { languages.append(code) }
                    }
                } label: {
                    Label("Add language…", systemImage: "plus")
                }
            }
        } header: {
            Text(title)
        } footer: {
            if let footer { Text(footer) }
        }
    }

    private func name(_ code: String) -> String {
        Format.language(code) ?? code
    }

    /// Moves the language one place forward (higher priority).
    private func promote(_ index: Int) {
        guard index > 0 else { return }
        languages.swapAt(index - 1, index)
    }
}

/// Subtitle appearance with a preview (as in the player): size, color, bold, edge and height.
/// Saved with the user and applies in all apps.
private struct SubtitleLookSections: View {
    @Environment(Session.self) private var session
    /// Appearance in the session (last loaded or saved).
    let saved: SubtitleStyle
    @State private var draft: SubtitleStyle
    @State private var busy = false
    /// Last saved (server response): "saved" message until something changes.
    @State private var stored: SubtitleStyle?
    @State private var error: String?

    init(saved: SubtitleStyle) {
        self.saved = saved
        _draft = State(initialValue: saved)
    }

    #if os(tvOS)
    private let swatchSize: CGFloat = 40
    #else
    private let swatchSize: CGFloat = 28
    #endif

    var body: some View {
        Group {
            Section {
                SubtitlePreview(style: draft)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            } header: {
                Text("Subtitle look")
            }
            Section {
                Picker("Size", selection: size) {
                    ForEach(SubtitleStyle.sizes, id: \.self) { size in
                        Text(verbatim: "\(Int((size * 100).rounded())) %").tag(size)
                    }
                }
                colors
                Toggle("Bold", isOn: $draft.bold)
                Picker("Style", selection: $draft.edge) {
                    ForEach(SubtitleEdge.allCases) { edge in
                        Text(edge.label).tag(edge)
                    }
                }
                position
            } footer: {
                Text("Applies in all apps, to text subtitles.")
            }
            Section {
                Button("Save", action: save)
                    .disabled(busy || draft == saved)
                if draft == stored {
                    Label("Subtitle look saved", systemImage: "checkmark.circle.fill")
                        .foregroundStyle(.green)
                }
                Button("Reset") { draft = SubtitleStyle() }
                    .disabled(draft == SubtitleStyle())
                ErrorText(error: error)
            }
        }
        // reloaded from the server (after saving or changing elsewhere)
        .onChange(of: saved) { draft = saved }
    }

    /// Closest offered size (the server may have another one too).
    private var size: Binding<Double> {
        Binding(
            get: { SubtitleStyle.sizes.min { abs($0 - draft.scale) < abs($1 - draft.scale) } ?? 1 },
            set: { draft.scale = $0 }
        )
    }

    private var colors: some View {
        HStack {
            Text("Colour")
            Spacer()
            HStack(spacing: 10) {
                ForEach(SubtitleStyle.colors, id: \.self) { color in
                    let selected = draft.color == color
                    Button { draft.color = color } label: {
                        Circle()
                            .fill(Color(subtitleHex: color))
                            .frame(width: swatchSize, height: swatchSize)
                            .overlay {
                                if selected {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: swatchSize * 0.5, weight: .bold))
                                        .foregroundStyle(.black)
                                }
                            }
                            .overlay(Circle().strokeBorder(.secondary, lineWidth: 1))
                    }
                    #if os(tvOS)
                    .secondaryButtonStyle(highlighted: selected)
                    #else
                    .buttonStyle(.borderless)
                    #endif
                    .accessibilityLabel(Text(verbatim: color))
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
    }

    /// Height: step 5, 100 = usual place at the bottom, 50 = roughly the middle.
    private var position: some View {
        HStack {
            Text("Height")
            Spacer()
            Text(verbatim: "\(100 - draft.position) %")
                .monospacedDigit()
                .foregroundStyle(.secondary)
            Button { move(by: SubtitleStyle.positionStep) } label: {
                Label("Lower", systemImage: "chevron.down")
            }
            .disabled(draft.position >= SubtitleStyle.positionRange.upperBound)
            Button { move(by: -SubtitleStyle.positionStep) } label: {
                Label("Higher", systemImage: "chevron.up")
            }
            .disabled(draft.position <= SubtitleStyle.positionRange.lowerBound)
        }
        .labelStyle(.iconOnly)
        .secondaryButtonStyle()
    }

    private func move(by step: Int) {
        let range = SubtitleStyle.positionRange
        draft.position = min(max(draft.position + step, range.lowerBound), range.upperBound)
    }

    private func save() {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                let result = try await session.setSubtitleStyle(draft)
                draft = result
                stored = result
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}

extension SubtitleEdge {
    var label: LocalizedStringKey {
        switch self {
        case .outline: "Outline"
        case .shadow: "Shadow"
        case .box: "Background"
        case .plain: "Plain"
        }
    }
}

extension SubtitleMode {
    var label: LocalizedStringKey {
        switch self {
        case .off: "Off"
        case .forced: "Forced only (foreign parts)"
        case .foreign: "When audio is not in my language"
        case .always: "Always"
        }
    }

    var hint: LocalizedStringKey {
        switch self {
        case .off: "Subtitles never turn on by themselves, not even forced ones."
        case .forced: "Only forced subtitles that translate foreign-language parts turn on."
        case .foreign: "When the audio is in none of your audio languages, subtitles in your subtitle language turn on."
        case .always: "Subtitles in your subtitle language always turn on when the file has them."
        }
    }
}
