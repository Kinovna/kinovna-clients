import KinovnaKit
import SwiftUI

/// Library: movies, series or a section, sorting (including direction), genre and technical filters
/// (resolution, HDR, audio and subtitle language) in a single Filters menu.
struct LibraryView: View {
    @Environment(Session.self) private var session
    @AppStorage("library.kind") private var kind = "movie"
    @AppStorage("library.sort") private var sort = "added"
    /// `asc`, `desc`, empty = the server's default sort direction.
    @AppStorage("library.order") private var order = ""
    @State private var genre: String?
    @State private var genres: [Genre] = []
    @State private var sections: [LibrarySection] = []
    @State private var resolution: String?
    @State private var hdr: String?
    @State private var audioLang: String?
    @State private var subtitleLang: String?

    var body: some View {
        VStack(spacing: 0) {
            Picker("Type", selection: $kind) {
                Text("Movies").tag("movie")
                Text("Series").tag("series")
                ForEach(sections) { section in
                    Text(verbatim: section.name).tag(Self.sectionPrefix + section.id)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, Metrics.padding)
            .padding(.vertical, 8)
            #if os(tvOS)
            filters
            #endif
            PagedItems(query: query, emptyText: "No titles match the filter.")
        }
        .screenTitle("Library")
        #if os(iOS)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) { genreMenu }
            ToolbarItem(placement: .topBarTrailing) { filterMenu }
            ToolbarItem(placement: .topBarTrailing) { sortMenu }
            ToolbarItem(placement: .topBarTrailing) { orderButton }
        }
        #endif
        .onChange(of: sort) { order = "" }
        .task(id: session.revision) {
            // a server without sections keeps the list empty; a removed section falls back to movies
            guard let loaded = try? await session.sections() else { return }
            sections = loaded
            if let sectionId, !loaded.contains(where: { $0.id == sectionId }) { kind = "movie" }
        }
        .task(id: kind) {
            genres = (try? await session.genres(kind: typeKind, section: sectionId)) ?? []
            if let genre, !genres.contains(where: { $0.name == genre }) { self.genre = nil }
        }
    }

    private static let sectionPrefix = "section:"

    /// The picker holds either a title type or a section.
    private var sectionId: String? {
        kind.hasPrefix(Self.sectionPrefix) ? String(kind.dropFirst(Self.sectionPrefix.count)) : nil
    }

    private var typeKind: String? { sectionId == nil ? kind : nil }

    private var query: ItemQuery {
        ItemQuery(
            kind: typeKind, genre: genre, sort: sort, order: order.isEmpty ? nil : order,
            resolution: resolution, hdr: hdr, audioLang: audioLang, subtitleLang: subtitleLang,
            section: sectionId
        )
    }

    #if os(tvOS)
    private var filters: some View {
        HStack(spacing: 24) {
            sortMenu
            orderButton
            genreMenu
            filterMenu
            Spacer()
        }
        .padding(.horizontal, Metrics.padding)
    }
    #endif

    private var sortMenu: some View {
        Menu {
            Picker("Sort by", selection: $sort) {
                Label("Recently added", systemImage: "clock").tag("added")
                Label("Title", systemImage: "textformat").tag("title")
                Label("Year", systemImage: "calendar").tag("year")
                Label("Rating", systemImage: "star").tag("rating")
            }
        } label: {
            Label("Sort by", systemImage: "arrow.up.arrow.down")
        }
    }

    /// Without a chosen direction the server default applies: name ascending, others descending.
    private var ascending: Bool {
        order.isEmpty ? sort == "title" : order == "asc"
    }

    private var orderButton: some View {
        Button {
            order = ascending ? "desc" : "asc"
        } label: {
            if ascending {
                Label("Ascending", systemImage: "arrow.up")
            } else {
                Label("Descending", systemImage: "arrow.down")
            }
        }
    }

    private var genreMenu: some View {
        Menu {
            Picker("Genre", selection: $genre) {
                Text("All genres").tag(String?.none)
                ForEach(genres) { genre in
                    Text("\(genre.name) (\(genre.count))").tag(String?.some(genre.name))
                }
            }
        } label: {
            Label(genre ?? String(localized: "Genre"), systemImage: genre == nil ? "line.3.horizontal.decrease.circle" : "line.3.horizontal.decrease.circle.fill")
        }
    }

    private var activeFilters: Int {
        [resolution, hdr, audioLang, subtitleLang].filter { $0 != nil }.count
    }

    private var filterMenu: some View {
        Menu {
            Picker("Resolution", selection: $resolution) {
                Text("Any resolution").tag(String?.none)
                ForEach(LibraryFilterOption.resolutions) { option in
                    Text(verbatim: option.label).tag(String?.some(option.value))
                }
            }
            .pickerStyle(.menu)
            Picker("HDR", selection: $hdr) {
                Text("Any HDR").tag(String?.none)
                ForEach(LibraryFilterOption.hdr) { option in
                    Text(verbatim: option.label).tag(String?.some(option.value))
                }
            }
            .pickerStyle(.menu)
            languagePicker("Audio language", selection: $audioLang)
            languagePicker("Subtitles", selection: $subtitleLang)
            if activeFilters > 0 {
                Button(role: .destructive) {
                    resolution = nil
                    hdr = nil
                    audioLang = nil
                    subtitleLang = nil
                } label: {
                    Label("Clear filters", systemImage: "xmark.circle")
                }
            }
        } label: {
            filterLabel
        }
    }

    @ViewBuilder
    private var filterLabel: some View {
        if activeFilters == 0 {
            Label("Filters", systemImage: "slider.horizontal.3")
        } else {
            Label("Filters (\(activeFilters))", systemImage: "slider.horizontal.3")
        }
    }

    private func languagePicker(_ title: LocalizedStringKey, selection: Binding<String?>) -> some View {
        Picker(title, selection: selection) {
            Text("Any language").tag(String?.none)
            ForEach(LibraryFilterOption.languages, id: \.self) { code in
                Text(Format.language(code) ?? code.uppercased()).tag(String?.some(code))
            }
        }
        .pickerStyle(.menu)
    }
}

/// Values of the library technical filters (same as on Android, `LibraryFilter`).
private struct LibraryFilterOption: Identifiable {
    let value: String
    let label: String
    var id: String { value }

    static let resolutions = [
        LibraryFilterOption(value: "2160p", label: "4K"),
        LibraryFilterOption(value: "1080p", label: "1080p"),
        LibraryFilterOption(value: "720p", label: "720p"),
        LibraryFilterOption(value: "sd", label: "SD"),
    ]

    static let hdr = [
        LibraryFilterOption(value: "dv", label: "Dolby Vision"),
        LibraryFilterOption(value: "hdr10plus", label: "HDR10+"),
        LibraryFilterOption(value: "hdr10", label: "HDR10"),
        LibraryFilterOption(value: "hlg", label: "HLG"),
    ]

    /// ISO 639-2/B codes of audio and subtitle languages.
    static let languages = ["cze", "slo", "eng", "ger", "fre", "spa", "ita", "pol", "hun", "rus", "ukr", "jpn", "kor", "chi"]
}

/// Titles of one genre (from the detail).
struct GenreView: View {
    let genre: String

    var body: some View {
        PagedItems(query: ItemQuery(genre: genre, sort: "rating"))
            .navigationTitle(genre)
    }
}

/// Search in movies and series (with a short delay while typing).
struct SearchView: View {
    @State private var text = ""
    @State private var query = ""

    var body: some View {
        Group {
            if query.isEmpty {
                ContentUnavailableView("Search the library", systemImage: "magnifyingglass", description: Text("Find movies and series by title."))
            } else {
                PagedItems(query: ItemQuery(text: query), emptyText: "No results.")
            }
        }
        .navigationTitle("Search")
        .searchable(text: $text, prompt: Text("Movies and series"))
        .task(id: text) {
            let trimmed = text.trimmingCharacters(in: .whitespaces)
            if !trimmed.isEmpty { try? await Task.sleep(for: .milliseconds(350)) }
            if !Task.isCancelled { query = trimmed }
        }
    }
}
