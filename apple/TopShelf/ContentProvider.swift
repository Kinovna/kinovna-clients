import KinovnaKit
import TVServices

/// Top Shelf on Apple TV: the "Continue" and "Next episode" rows the app saved on its
/// last home page load. Selecting plays the title, long press opens the detail.
final class ContentProvider: TVTopShelfContentProvider {
    override func loadTopShelfContent() async -> (any TVTopShelfContent)? {
        let sections = TopShelfStore.load().map { section -> TVTopShelfItemCollection<TVTopShelfSectionedItem> in
            let items = section.entries.map { entry -> TVTopShelfSectionedItem in
                let item = TVTopShelfSectionedItem(identifier: entry.id)
                item.title = [entry.title, entry.subtitle].compactMap { $0 }.joined(separator: " · ")
                item.imageShape = .hdtv
                if let image = entry.image {
                    item.setImageURL(image, for: .screenScale1x)
                    item.setImageURL(image, for: .screenScale2x)
                }
                if let progress = entry.progress { item.playbackProgress = progress }
                item.playAction = TVTopShelfAction(url: entry.playURL)
                item.displayAction = TVTopShelfAction(url: entry.detailURL)
                return item
            }
            let collection = TVTopShelfItemCollection(items: items)
            collection.title = section.title
            return collection
        }
        return sections.isEmpty ? nil : TVTopShelfSectionedContent(sections: sections)
    }
}
