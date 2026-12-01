import KinovnaKit
import SwiftUI

/// Title card. An episode and a partly watched movie play right away, others open the detail.
/// Long press: detail, watched, favorite, watchlist. A title locked by the parental
/// lock is blurred with a lock (playing asks for the PIN).
struct ItemCard: View {
    @Environment(Session.self) private var session
    @Environment(PlayerLauncher.self) private var player
    let item: ItemSummary
    /// Progress from a home page block (otherwise from `user_data`).
    var progress: Double?
    /// Wide card (episode photo instead of a poster).
    var landscape = false
    /// Removal from a list (in the context menu), `nil` = not possible.
    var onRemove: (() -> Void)?

    private var shownProgress: Double? { progress ?? item.userData?.progress }
    private var playsDirectly: Bool {
        item.kind == "episode" || (item.kind == "movie" && (shownProgress ?? 0) > 0)
    }

    private var width: CGFloat { landscape ? Metrics.stillWidth : Metrics.posterWidth }
    private var height: CGFloat { landscape ? width * 9 / 16 : width * 1.5 }

    var body: some View {
        Group {
            if playsDirectly {
                Button { player.play(PlaybackRequest(item)) } label: { card }
            } else {
                NavigationLink(value: Route.item(item.id)) { card }
            }
        }
        .cardButtonStyle()
        .contextMenu {
            ItemActions(item: item)
            if let onRemove {
                Button(role: .destructive, action: onRemove) {
                    Label("Remove from list", systemImage: "minus.circle")
                }
            }
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 6) {
            RemoteImage(
                path: landscape ? (item.images.still ?? item.images.backdrop ?? item.images.poster) : (item.images.poster ?? item.images.still),
                width: Int(width * 2),
                placeholder: item.kind == "series" || item.kind == "episode" ? "tv" : "film"
            )
            .frame(width: width, height: height)
            .lockedOverlay(item.locked)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .overlay(alignment: .topTrailing) { WatchedMark(item: item).padding(6) }
            .overlay(alignment: .bottom) {
                if let shownProgress, shownProgress > 0 {
                    ProgressLine(value: shownProgress).padding(8)
                }
            }
            .opacity(item.available ? 1 : 0.5)
            VStack(alignment: .leading, spacing: 2) {
                Text(item.seriesTitle ?? item.title)
                    .font(.footnote.weight(.semibold))
                    .lineLimit(1)
                if let subtitle {
                    Text(subtitle)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
        }
        .frame(width: width, alignment: .leading)
    }

    private var subtitle: String? {
        if let label = item.episodeLabel { return label }
        if item.kind == "season" { return nil }
        return item.year.map(String.init)
    }
}

/// Checkmark for watched, count of unwatched episodes for a series.
private struct WatchedMark: View {
    let item: ItemSummary

    var body: some View {
        if item.userData?.watched == true {
            Image(systemName: "checkmark.circle.fill")
                .symbolRenderingMode(.palette)
                .foregroundStyle(.black, .yellow)
                .font(.title3)
        } else if let unwatched = item.userData?.unwatchedCount, unwatched > 0, item.kind == "series" || item.kind == "season" {
            Text("\(unwatched)")
                .font(.caption2.bold())
                .padding(.horizontal, 7)
                .padding(.vertical, 3)
                .background(.yellow, in: Capsule())
                .foregroundStyle(.black)
        }
    }
}

/// Watch progress (yellow line).
struct ProgressLine: View {
    let value: Double

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(.black.opacity(0.5))
                Capsule().fill(.yellow).frame(width: geo.size.width * min(max(value, 0), 1))
            }
        }
        .frame(height: 4)
    }
}

/// Title actions in the context menu (cards, episodes).
struct ItemActions: View {
    @Environment(Session.self) private var session
    @Environment(PlayerLauncher.self) private var player
    let item: ItemSummary

    var body: some View {
        if item.isPlayable {
            Button { player.play(PlaybackRequest(item)) } label: {
                Label("Play", systemImage: "play.fill")
            }
            if (item.userData?.positionMs ?? 0) > 0 {
                Button { player.play(PlaybackRequest(item, startMs: 0)) } label: {
                    Label("Play from beginning", systemImage: "arrow.counterclockwise")
                }
            }
        }
        NavigationLink(value: Route.item(item.id)) {
            Label("Details", systemImage: "info.circle")
        }
        if let seriesId = item.seriesId, item.kind != "series" {
            NavigationLink(value: Route.item(seriesId)) {
                Label("Go to series", systemImage: "tv")
            }
        }
        let watched = item.userData?.watched == true
        Button { perform { try await session.setWatched(item.id, !watched) } } label: {
            Label(watched ? "Mark as unwatched" : "Mark as watched", systemImage: watched ? "eye.slash" : "checkmark.circle")
        }
        if item.kind == "movie" || item.kind == "series" {
            let favorite = item.userData?.favorite == true
            Button { perform { try await session.setFavorite(item.id, !favorite) } } label: {
                Label(favorite ? "Remove from favorites" : "Add to favorites", systemImage: favorite ? "heart.slash" : "heart")
            }
            let watchlist = item.userData?.watchlist == true
            Button { perform { try await session.setWatchlist(item.id, !watchlist) } } label: {
                Label(watchlist ? "Remove from watchlist" : "Add to watchlist", systemImage: watchlist ? "bookmark.slash" : "bookmark")
            }
        }
    }

    private func perform(_ action: @escaping () async throws -> Void) {
        Task { try? await action() }
    }
}

/// Heading and a horizontal row of cards; with `link` the heading is "Show all".
struct ItemRow: View {
    let title: String
    let items: [(item: ItemSummary, progress: Double?)]
    var landscape = false
    var link: Route?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            header
                .padding(.horizontal, Metrics.padding)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: Metrics.spacing) {
                    ForEach(items, id: \.item.id) { entry in
                        ItemCard(item: entry.item, progress: entry.progress, landscape: landscape)
                    }
                }
                .padding(.horizontal, Metrics.padding)
                .padding(.vertical, 8)
            }
            .scrollClipDisabled()
        }
    }

    @ViewBuilder
    private var header: some View {
        if let link {
            #if os(tvOS)
            // on TV a separate button that focus can move to from the cards
            HStack(spacing: 24) {
                Text(title).font(.title3.bold())
                NavigationLink(value: link) { showAll }
                    .linkButtonStyle()
            }
            #else
            NavigationLink(value: link) {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Text(title).font(.title3.bold())
                    showAll.foregroundStyle(.secondary)
                }
            }
            .linkButtonStyle()
            #endif
        } else {
            Text(title).font(.title3.bold())
        }
    }

    private var showAll: some View {
        HStack(spacing: 4) {
            Text("Show all")
            Image(systemName: "chevron.right")
        }
        .font(.subheadline)
    }
}

/// Grid of cards; `onReachEnd` loads the next page.
struct ItemGrid: View {
    let items: [ItemSummary]
    var onReachEnd: (() -> Void)?
    /// Removal from a list on every card, `nil` = not possible.
    var onRemove: ((ItemSummary) -> Void)?

    var body: some View {
        LazyVGrid(
            columns: [GridItem(.adaptive(minimum: Metrics.posterWidth, maximum: Metrics.posterWidth + 30), spacing: Metrics.spacing, alignment: .top)],
            alignment: .leading,
            spacing: Metrics.spacing * 1.5
        ) {
            ForEach(items) { item in
                ItemCard(item: item, onRemove: onRemove.map { remove in { remove(item) } })
                    .onAppear {
                        if item.id == items.last?.id { onReachEnd?() }
                    }
            }
        }
        .padding(.horizontal, Metrics.padding)
    }
}

/// Paged library listing (`GET /items`) in a grid.
struct PagedItems: View {
    @Environment(Session.self) private var session
    let query: ItemQuery
    var emptyText: LocalizedStringKey = "Nothing here yet."

    @State private var items: [ItemSummary] = []
    @State private var cursor: String?
    @State private var loading = false
    @State private var error: String?
    @State private var loaded = false

    var body: some View {
        ScrollView {
            if loaded, items.isEmpty {
                ContentUnavailableView(emptyText, systemImage: "film.stack")
                    .padding(.top, 60)
            } else {
                ItemGrid(items: items) { Task { await more() } }
                    .padding(.vertical, 16)
            }
            if loading { ProgressView().padding() }
            if let error {
                ErrorState(message: error) { Task { await more() } }
            }
        }
        .task(id: Key(query: query, revision: session.revision)) { await reload() }
        #if os(iOS)
        .refreshable { await reload() }
        #endif
    }

    private struct Key: Hashable {
        let query: ItemQuery
        let revision: Int
    }

    private func reload() async {
        cursor = nil
        await fetch(replace: true)
    }

    private func more() async {
        guard cursor != nil, !loading else { return }
        await fetch(replace: false)
    }

    private func fetch(replace: Bool) async {
        loading = true
        defer { loading = false }
        do {
            let page = try await session.items(query, cursor: replace ? nil : cursor)
            guard !Task.isCancelled else { return }
            items = replace ? page.items : items + page.items.filter { new in !items.contains { $0.id == new.id } }
            cursor = page.nextCursor
            error = nil
            loaded = true
        } catch is CancellationError {
        } catch let error as URLError where error.code == .cancelled {
        } catch {
            self.error = errorMessage(error)
        }
    }
}

/// Round photo of a person with a name and a role.
struct PersonBubble: View {
    let personId: String
    let name: String
    let role: String?
    let image: String?

    var body: some View {
        NavigationLink(value: Route.person(personId)) {
            VStack(spacing: 6) {
                RemoteImage(path: image, width: Int(Metrics.personSize * 2), placeholder: "person.fill")
                    .frame(width: Metrics.personSize, height: Metrics.personSize)
                    .clipShape(Circle())
                Text(name)
                    .font(.caption.weight(.semibold))
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
                if let role, !role.isEmpty {
                    Text(role)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .frame(width: Metrics.personSize + 20)
        }
        .cardButtonStyle()
    }
}

/// Quality badges (`4K`, `DV`, `Atmos`…).
struct BadgeList: View {
    let badges: [String]

    var body: some View {
        if !badges.isEmpty {
            HStack(spacing: 6) {
                ForEach(badges.prefix(6), id: \.self) { badge in
                    Text(badge)
                        .font(.caption2.weight(.bold))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .overlay(RoundedRectangle(cornerRadius: 4).stroke(.secondary, lineWidth: 1))
                        .foregroundStyle(.secondary)
                }
            }
        }
    }
}
