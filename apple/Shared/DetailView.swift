import KinovnaKit
import SwiftUI

/// Detail of a movie, series, season or episode.
struct DetailView: View {
    @Environment(Session.self) private var session
    let itemId: String

    var body: some View {
        Loader(key: itemId, load: { try await session.item(itemId) }) { item in
            DetailContent(item: item)
                .screenTitle(verbatim: item.title)
        }
        #if os(iOS)
        .navigationBarTitleDisplayMode(.inline)
        #endif
    }
}

private struct DetailContent: View {
    let item: ItemDetail

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Metrics.spacing * 1.5) {
                DetailHeader(item: item)
                DetailActions(item: item)
                    .padding(.horizontal, Metrics.padding)
                if let overview = item.overview, !overview.isEmpty {
                    Text(overview)
                        .font(.body)
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, Metrics.padding)
                        .frame(maxWidth: 900, alignment: .leading)
                        #if os(tvOS)
                        .focusable()
                        #endif
                }
                switch item.kind {
                case "series": SeasonsSection(seriesId: item.id)
                case "season": EpisodeList(seasonId: item.id)
                default: EmptyView()
                }
                PeopleRow(item: item)
                VersionsSection(versions: item.versions)
            }
            .padding(.bottom, Metrics.padding)
        }
        #if os(tvOS)
        .background {
            RemoteImage(path: item.images.backdrop, width: 1920)
                .overlay(.black.opacity(0.75))
                .ignoresSafeArea()
        }
        #endif
    }
}

/// Background, poster, title and details (year, duration, age, rating, genres, director).
private struct DetailHeader: View {
    let item: ItemDetail

    var body: some View {
        #if os(tvOS)
        HStack(alignment: .top, spacing: 48) {
            poster
            info
        }
        .padding(.horizontal, Metrics.padding)
        .padding(.top, 40)
        #else
        VStack(alignment: .leading, spacing: 16) {
            RemoteImage(path: item.images.backdrop ?? item.images.still, width: 1200)
                .frame(maxWidth: .infinity)
                .aspectRatio(16 / 9, contentMode: .fit)
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Color(.systemBackground)], startPoint: .center, endPoint: .bottom))
            HStack(alignment: .bottom, spacing: 16) {
                if item.kind != "episode" { poster }
                info
            }
            .padding(.horizontal, Metrics.padding)
            .padding(.top, -60)
        }
        #endif
    }

    private var poster: some View {
        RemoteImage(path: item.images.poster ?? item.images.still, width: 500)
            .frame(width: Metrics.posterWidth * 1.2, height: Metrics.posterWidth * 1.8)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .shadow(radius: 8)
    }

    private var info: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let seriesId = item.seriesId, item.kind == "episode" || item.kind == "season" {
                seriesLinks(seriesId)
            }
            if let label = item.episodeLabel {
                Text(label).font(.headline).foregroundStyle(.secondary)
            }
            Text(item.title)
                .font(.title.bold())
                .lineLimit(3)
            if let original = item.originalTitle, original != item.title {
                Text(original).font(.subheadline).foregroundStyle(.secondary)
            }
            Text(facts)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            if !item.genres.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(item.genres, id: \.self) { genre in
                            NavigationLink(value: Route.genre(genre)) {
                                Text(genre).font(.caption)
                            }
                            .secondaryButtonStyle()
                        }
                    }
                }
                .scrollClipDisabled()
            }
            if !item.directors.isEmpty {
                Group {
                    if item.kind == "series" {
                        Text("Created by \(item.directors.joined(separator: ", "))")
                    } else {
                        Text("Directed by \(item.directors.joined(separator: ", "))")
                    }
                }
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// Series (and for an episode the season) the title belongs to.
    private func seriesLinks(_ seriesId: String) -> some View {
        HStack(spacing: 8) {
            NavigationLink(value: Route.item(seriesId)) {
                Label(item.seriesTitle ?? String(localized: "Go to series"), systemImage: "tv")
                    .lineLimit(1)
            }
            if item.kind == "episode", let seasonId = item.parentId, let season = item.seasonNumber {
                Image(systemName: "chevron.right")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                NavigationLink(value: Route.item(seasonId)) {
                    Text("Season \(season)")
                        .foregroundStyle(.secondary)
                }
            }
        }
        .font(.subheadline.weight(.semibold))
        .linkButtonStyle()
    }

    private var facts: String {
        var parts: [String] = []
        if let year = item.year { parts.append(String(year)) }
        if let runtime = Format.runtime(minutes: item.runtimeMinutes) { parts.append(runtime) }
        if let age = item.ageRating { parts.append("\(age)+") }
        if let rating = Format.rating(item.rating) { parts.append("★ \(rating)") }
        return parts.joined(separator: "  ·  ")
    }
}

/// Play / continue, favorite, watchlist, watched, lists and versions.
private struct DetailActions: View {
    @Environment(Session.self) private var session
    @Environment(PlayerLauncher.self) private var player
    let item: ItemDetail

    @State private var addToList = false
    @State private var confirmClear = false
    @State private var busy = false
    @State private var error: String?

    private var data: UserData? { item.userData }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) { buttons }
                VStack(alignment: .leading, spacing: 12) { buttons }
            }
            if let progress = data?.progress, progress > 0, item.isPlayable {
                ProgressLine(value: progress).frame(maxWidth: 300)
            }
            ErrorText(error: error)
        }
        .sheet(isPresented: $addToList) {
            AddToListView(itemId: item.id, inLists: Set(data?.lists ?? []))
        }
        .confirmationDialog("Clear progress", isPresented: $confirmClear, titleVisibility: .visible) {
            Button("Clear progress", role: .destructive, action: clearProgress)
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Positions and watched marks are removed (for a series or season, of all episodes). The title leaves Continue watching.")
        }
    }

    @ViewBuilder
    private var buttons: some View {
        if item.isPlayable {
            let position = data?.positionMs ?? 0
            Button {
                player.play(request(startMs: nil))
            } label: {
                // locked title: the player asks for the PIN first
                if position > 0, data?.watched != true {
                    Label("Resume \(Format.clock(position))", systemImage: item.locked ? "lock.fill" : "play.fill")
                } else {
                    Label("Play", systemImage: item.locked ? "lock.fill" : "play.fill")
                }
            }
            .primaryButtonStyle()
            .disabled(item.versions.isEmpty)
            if position > 0 {
                Button { player.play(request(startMs: 0)) } label: {
                    Label("From beginning", systemImage: "arrow.counterclockwise")
                }
                .secondaryButtonStyle()
            }
        } else if item.kind == "series" || item.kind == "season" {
            Button(action: playNextEpisode) {
                Label("Play", systemImage: "play.fill")
            }
            .primaryButtonStyle()
            .disabled(busy)
        }
        HStack(spacing: 12) {
            if item.kind == "movie" || item.kind == "series" {
                toggle(data?.favorite == true, on: "heart.fill", off: "heart", label: "Favorite") {
                    try await session.setFavorite(item.id, $0)
                }
                toggle(data?.watchlist == true, on: "bookmark.fill", off: "bookmark", label: "Watchlist") {
                    try await session.setWatchlist(item.id, $0)
                }
            }
            toggle(data?.watched == true, on: "checkmark.circle.fill", off: "checkmark.circle", label: "Watched") {
                try await session.setWatched(item.id, $0)
            }
            if data?.started == true, data?.watched != true {
                Button { confirmClear = true } label: {
                    Label("Clear progress", systemImage: "eraser")
                }
                .labelStyle(.iconOnly)
                .secondaryButtonStyle()
                .disabled(busy)
            }
            if item.kind == "movie" || item.kind == "series" {
                Button { addToList = true } label: {
                    Label("Add to list", systemImage: "text.badge.plus")
                }
                .labelStyle(.iconOnly)
                .secondaryButtonStyle()
            }
            if item.isPlayable, item.versions.count > 1 {
                VersionMenu(item: item)
            }
        }
    }

    private func request(startMs: Int64?) -> PlaybackRequest {
        PlaybackRequest(itemId: item.id, title: item.title, subtitle: item.episodeLabel, startMs: startMs)
    }

    private func toggle(
        _ isOn: Bool, on: String, off: String, label: LocalizedStringKey,
        action: @escaping (Bool) async throws -> Void
    ) -> some View {
        Button {
            Task {
                do { try await action(!isOn) } catch { self.error = errorMessage(error) }
            }
        } label: {
            Label(label, systemImage: isOn ? on : off)
        }
        .labelStyle(.iconOnly)
        .secondaryButtonStyle(highlighted: isOn)
        .accessibilityValue(isOn ? Text("On") : Text("Off"))
    }

    /// Deletes positions and watched marks; `mutate` calls `invalidate()`, so both the
    /// detail and Continue watching refresh.
    private func clearProgress() {
        busy = true
        Task {
            defer { busy = false }
            do { try await session.clearProgress(item.id) } catch { self.error = errorMessage(error) }
        }
    }

    /// First unwatched episode of a series (or season).
    private func playNextEpisode() {
        busy = true
        Task {
            defer { busy = false }
            do {
                var seasons: [ItemSummary]
                if item.kind == "season" {
                    seasons = []
                } else {
                    seasons = try await session.children(of: item.id)
                    // specials (season 0) last
                    seasons.sort { ($0.seasonNumber == 0 ? Int.max : $0.seasonNumber ?? 0) < ($1.seasonNumber == 0 ? Int.max : $1.seasonNumber ?? 0) }
                }
                let seasonIds = item.kind == "season" ? [item.id] : seasons.map(\.id)
                var first: ItemSummary?
                for id in seasonIds {
                    let episodes = try await session.children(of: id).filter(\.available)
                    if first == nil { first = episodes.first }
                    if let next = episodes.first(where: { $0.userData?.watched != true }) {
                        player.play(PlaybackRequest(next))
                        return
                    }
                }
                if let first { player.play(PlaybackRequest(first, startMs: 0)) }
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}

/// Selection of the version that "Play" should use (for an episode it applies to the whole series).
private struct VersionMenu: View {
    @Environment(Session.self) private var session
    let item: ItemDetail

    var body: some View {
        Menu {
            Picker("Version", selection: Binding(
                get: { item.preferredVersionId },
                set: { id in Task { try? await session.setPreferredVersion(item.id, mediaFileId: id) } }
            )) {
                Text("Automatic").tag(String?.none)
                ForEach(item.versions) { version in
                    Text(version.displayName).tag(String?.some(version.id))
                }
            }
        } label: {
            Label("Version", systemImage: "square.stack.3d.up")
        }
        .labelStyle(.iconOnly)
        .secondaryButtonStyle()
    }
}

/// Seasons of a series and episodes of the selected season.
private struct SeasonsSection: View {
    @Environment(Session.self) private var session
    let seriesId: String
    @State private var selected: String?

    var body: some View {
        Loader(key: seriesId, load: { try await session.children(of: seriesId) }) { seasons in
            VStack(alignment: .leading, spacing: 12) {
                if seasons.count > 1 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(seasons) { season in
                                let isSelected = (selected ?? defaultSeason(seasons)) == season.id
                                Button { selected = season.id } label: {
                                    Text(season.title)
                                }
                                .secondaryButtonStyle(highlighted: isSelected)
                            }
                        }
                        .padding(.horizontal, Metrics.padding)
                    }
                    .scrollClipDisabled()
                }
                if let season = selected ?? defaultSeason(seasons) {
                    EpisodeList(seasonId: season)
                }
            }
        }
    }

    /// First season with unwatched episodes, otherwise the first.
    private func defaultSeason(_ seasons: [ItemSummary]) -> String? {
        let regular = seasons.filter { $0.seasonNumber != 0 }
        return (regular.first { ($0.userData?.unwatchedCount ?? 0) > 0 } ?? regular.first ?? seasons.first)?.id
    }
}

/// Episodes of a season (including missing ones, shown grayed out).
struct EpisodeList: View {
    @Environment(Session.self) private var session
    let seasonId: String

    var body: some View {
        Loader(key: seasonId, load: { try await session.children(of: seasonId) }) { episodes in
            LazyVStack(alignment: .leading, spacing: Metrics.spacing) {
                ForEach(episodes) { episode in
                    EpisodeRow(episode: episode)
                }
            }
            .padding(.horizontal, Metrics.padding)
        }
    }
}

private struct EpisodeRow: View {
    @Environment(PlayerLauncher.self) private var player
    let episode: ItemSummary

    var body: some View {
        Button { player.play(PlaybackRequest(episode)) } label: {
            HStack(alignment: .top, spacing: Metrics.spacing) {
                RemoteImage(path: episode.images.still ?? episode.images.backdrop, width: Int(Metrics.stillWidth * 2), placeholder: "tv")
                    .frame(width: Metrics.stillWidth * 0.8, height: Metrics.stillWidth * 0.45)
                    .lockedOverlay(episode.locked)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(alignment: .bottom) {
                        if let progress = episode.userData?.progress, progress > 0 {
                            ProgressLine(value: progress).padding(6)
                        }
                    }
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(episode.episodeNumber.map { "\($0). \(episode.title)" } ?? episode.title)
                            .font(.headline)
                            .lineLimit(2)
                        if episode.userData?.watched == true {
                            Image(systemName: "checkmark.circle.fill").foregroundStyle(.yellow)
                        }
                    }
                    if let overview = episode.overview {
                        Text(overview)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(3)
                    }
                    if !episode.available {
                        Label("Missing", systemImage: "exclamationmark.circle")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
            .opacity(episode.available ? 1 : 0.5)
        }
        .cardButtonStyle()
        .disabled(!episode.available)
        .contextMenu { ItemActions(item: episode) }
    }
}

/// Cast and creators.
private struct PeopleRow: View {
    let item: ItemDetail

    private struct Entry: Hashable {
        let id: String
        let name: String
        let role: String?
        let image: String?
    }

    private var people: [Entry] {
        var seen = Set<String>()
        let crew = item.crew.filter { ["Director", "Creator", "Screenplay", "Writer"].contains($0.job) }
        let all = item.cast.prefix(30).map { Entry(id: $0.personId, name: $0.name, role: $0.character, image: $0.image) }
            + crew.map { Entry(id: $0.personId, name: $0.name, role: jobName($0.job), image: $0.image) }
        return all.filter { seen.insert($0.id).inserted }
    }

    var body: some View {
        if !people.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                Text("Cast & crew")
                    .font(.title3.bold())
                    .padding(.horizontal, Metrics.padding)
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: Metrics.spacing) {
                        ForEach(people, id: \.id) { person in
                            PersonBubble(personId: person.id, name: person.name, role: person.role, image: person.image)
                        }
                    }
                    .padding(.horizontal, Metrics.padding)
                    .padding(.vertical, 8)
                }
                .scrollClipDisabled()
            }
        }
    }

    private func jobName(_ job: String) -> String {
        switch job {
        case "Director": String(localized: "Director")
        case "Creator": String(localized: "Creator")
        case "Screenplay", "Writer": String(localized: "Writer")
        default: job
        }
    }
}

/// Technical details of versions (quality, audio, subtitles, size).
private struct VersionsSection: View {
    let versions: [Version]

    var body: some View {
        if !versions.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                Text(versions.count > 1 ? LocalizedStringKey("Versions") : LocalizedStringKey("Technical details"))
                    .font(.title3.bold())
                ForEach(versions) { version in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(version.displayName).font(.headline)
                            if version.status != "ok" {
                                Label("Unavailable", systemImage: "exclamationmark.triangle")
                                    .font(.caption)
                                    .foregroundStyle(.orange)
                            }
                        }
                        BadgeList(badges: version.badges)
                        if !version.audioLanguages.isEmpty {
                            Text("Audio: \(languages(version.audioLanguages))")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                        if !version.subtitleLanguages.isEmpty {
                            Text("Subtitles: \(languages(version.subtitleLanguages))")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                        if let size = Format.size(version.size) {
                            Text(size).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    #if os(tvOS)
                    .focusable()
                    #endif
                }
            }
            .padding(.horizontal, Metrics.padding)
        }
    }

    private func languages(_ codes: [String]) -> String {
        var seen = Set<String>()
        return codes.compactMap { Format.language($0) }.filter { seen.insert($0).inserted }.joined(separator: ", ")
    }
}
