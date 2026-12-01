import KinovnaKit
import SwiftUI

extension MediaList {
    /// Display name (favorites and "watchlist" translated).
    var displayName: String {
        switch kind {
        case "favorites": String(localized: "Favorites")
        case "watchlist": String(localized: "Watchlist")
        default: name
        }
    }

    var icon: String {
        switch kind {
        case "favorites": "heart.fill"
        case "watchlist": "bookmark.fill"
        default: visibility == "private" ? "list.bullet" : "person.2.fill"
        }
    }
}

/// Lists: favorites, watchlist, custom and those shared by others.
struct ListsView: View {
    @Environment(Session.self) private var session
    @State private var creating = false

    var body: some View {
        Loader(load: { try await session.lists() }) { lists in
            List {
                section(lists.filter(\.own), title: "My lists")
                section(lists.filter { !$0.own }, title: "Shared with me")
            }
        }
        .navigationTitle("Lists")
        .toolbar {
            ToolbarItem {
                Button { creating = true } label: { Label("New list", systemImage: "plus") }
            }
        }
        .sheet(isPresented: $creating) { NewListView() }
    }

    @ViewBuilder
    private func section(_ lists: [MediaList], title: LocalizedStringKey) -> some View {
        if !lists.isEmpty {
            Section(title) {
                ForEach(lists) { list in
                    NavigationLink(value: Route.list(list.id)) {
                        HStack(spacing: 14) {
                            Image(systemName: list.icon)
                                .foregroundStyle(.yellow)
                                .frame(width: 28)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(list.displayName)
                                if !list.own {
                                    Text(list.owner).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                            Spacer()
                            Text("\(list.itemCount)").foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
    }
}

/// List items; a custom list can be renamed, shared and deleted.
struct ListDetailView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    let listId: String

    @State private var renaming = false
    @State private var newName = ""
    @State private var confirmDelete = false
    @State private var error: String?

    var body: some View {
        Loader(key: listId, load: { try await session.list(listId) }) { detail in
            ScrollView {
                if detail.items.isEmpty {
                    ContentUnavailableView("The list is empty", systemImage: detail.list.icon, description: Text("Add titles from their detail page."))
                        .padding(.top, 60)
                } else {
                    ItemGrid(items: detail.items, onRemove: detail.list.canEdit ? remove : nil)
                        .padding(.vertical, Metrics.spacing)
                }
                ErrorText(error: error)
            }
            .navigationTitle(detail.list.displayName)
            .toolbar { menu(detail.list) }
            .alert("Rename list", isPresented: $renaming) {
                TextField("Name", text: $newName)
                Button("Cancel", role: .cancel) {}
                Button("Save") { rename() }
            }
            .confirmationDialog("Delete the list \(detail.list.displayName)?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete", role: .destructive) { delete() }
            }
        }
    }

    @ToolbarContentBuilder
    private func menu(_ list: MediaList) -> some ToolbarContent {
            if list.own, list.kind == "custom" {
                ToolbarItem {
                    Menu {
                        Button { newName = list.name; renaming = true } label: {
                            Label("Rename", systemImage: "pencil")
                        }
                        Button { setVisibility(list.visibility == "private" ? "shared" : "private") } label: {
                            if list.visibility == "private" {
                                Label("Share with everyone", systemImage: "person.2")
                            } else {
                                Label("Make private", systemImage: "lock")
                            }
                        }
                        Button(role: .destructive) { confirmDelete = true } label: {
                            Label("Delete list", systemImage: "trash")
                        }
                    } label: {
                        Label("Edit", systemImage: "ellipsis.circle")
                    }
                }
            }
    }

    private func remove(_ item: ItemSummary) {
        run { try await session.setInList(listId, item: item.id, false) }
    }

    private func rename() {
        let name = newName.trimmingCharacters(in: .whitespaces)
        guard !name.isEmpty else { return }
        run { try await session.updateList(listId, name: name, visibility: nil) }
    }

    private func setVisibility(_ visibility: String) {
        run { try await session.updateList(listId, name: nil, visibility: visibility) }
    }

    private func delete() {
        run {
            try await session.deleteList(listId)
            dismiss()
        }
    }

    private func run(_ action: @escaping () async throws -> Void) {
        Task {
            do { try await action(); error = nil } catch { self.error = errorMessage(error) }
        }
    }
}

/// New custom list; with `itemId` the title is added to it right away.
struct NewListView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    var itemId: String?

    @State private var name = ""
    @State private var shared = false
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                TextField("Name", text: $name)
                Toggle("Visible to all users", isOn: $shared)
                ErrorText(error: error)
            }
            .navigationTitle("New list")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Create", action: create)
                        .disabled(busy || name.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
    }

    private func create() {
        busy = true
        Task {
            defer { busy = false }
            do {
                let list = try await session.createList(name: name.trimmingCharacters(in: .whitespaces), shared: shared)
                if let itemId { try await session.setInList(list.id, item: itemId, true) }
                dismiss()
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}

/// Adding a title to custom lists (checked = is in the list).
struct AddToListView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    let itemId: String
    @State var inLists: Set<String>
    @State private var creating = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Loader(load: { try await session.lists() }) { lists in
                List {
                    let editable = lists.filter { $0.kind == "custom" && $0.canEdit }
                    if editable.isEmpty {
                        Text("You have no lists yet.").foregroundStyle(.secondary)
                    }
                    ForEach(editable) { list in
                        Button { toggle(list) } label: {
                            HStack {
                                Image(systemName: list.icon).foregroundStyle(.yellow).frame(width: 28)
                                Text(list.displayName)
                                Spacer()
                                if inLists.contains(list.id) {
                                    Image(systemName: "checkmark").foregroundStyle(.yellow)
                                }
                            }
                        }
                    }
                    Button { creating = true } label: {
                        Label("New list", systemImage: "plus")
                    }
                    ErrorText(error: error)
                }
            }
            .navigationTitle("Add to list")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .sheet(isPresented: $creating) { NewListView(itemId: itemId) }
        }
    }

    private func toggle(_ list: MediaList) {
        let add = !inLists.contains(list.id)
        if add { inLists.insert(list.id) } else { inLists.remove(list.id) }
        Task {
            do {
                try await session.setInList(list.id, item: itemId, add)
            } catch {
                if add { inLists.remove(list.id) } else { inLists.insert(list.id) }
                self.error = errorMessage(error)
            }
        }
    }
}
