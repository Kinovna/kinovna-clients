import KinovnaKit
import SwiftUI

/// Home page: rows of blocks from the server (Continue, Next episode, Recently added…).
struct HomeView: View {
    @Environment(Session.self) private var session

    var body: some View {
        Loader(load: { () async throws -> Home in
            let home = try await session.home()
            #if os(tvOS)
            session.publishTopShelf(home)
            #endif
            return home
        }) { home in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: Metrics.spacing * 2) {
                    ForEach(home.blocks) { block in
                        if case let .row(_, title, entries, link) = block {
                            let items = entries.compactMap { entry in
                                home.items[entry.itemId].map { (item: $0, progress: entry.progress) }
                            }
                            if !items.isEmpty {
                                // episodes as wide cards with a scene photo
                                ItemRow(
                                    title: title,
                                    items: items,
                                    landscape: items.allSatisfy { $0.item.kind == "episode" },
                                    link: link.flatMap { Route(link: $0, title: title) }
                                )
                            }
                        }
                    }
                    if home.blocks.allSatisfy(\.isEmptyRow) {
                        ContentUnavailableView("Your library is empty", systemImage: "film.stack", description: Text("Add media on the server and it will show up here."))
                    }
                }
                .padding(.vertical, Metrics.spacing)
            }
        }
        .screenTitle("Home")
    }
}

private extension HomeBlock {
    /// A block without items (or an unknown type): nothing is shown on the home page.
    var isEmptyRow: Bool {
        guard case let .row(_, _, items, _) = self else { return true }
        return items.isEmpty
    }
}
