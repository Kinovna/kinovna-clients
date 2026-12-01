import KinovnaKit
import SwiftUI

/// Signed-in user: tabs Home, Library, Search, Lists, Profile and a full-screen
/// player. Links `kinovna://item/{id}`, `kinovna://play/{id}` (Top Shelf on Apple TV)
/// and `kinovna://tab/{home|library|search|lists|profile}` (previews in the simulator).
struct MainView: View {
    @State private var launcher = PlayerLauncher()
    @State private var tab: Tab = .home
    @State private var homePath = NavigationPath()

    enum Tab: String, Hashable {
        case home, library, search, lists, profile
    }

    var body: some View {
        TabView(selection: $tab) {
            NavigationStack(path: $homePath) { HomeView().routeDestinations() }
                .tabItem { Label("Home", systemImage: "house") }
                .tag(Tab.home)
            NavigationStack { LibraryView().routeDestinations() }
                .tabItem { Label("Library", systemImage: "rectangle.stack") }
                .tag(Tab.library)
            NavigationStack { SearchView().routeDestinations() }
                .tabItem { Label("Search", systemImage: "magnifyingglass") }
                .tag(Tab.search)
            NavigationStack { ListsView().routeDestinations() }
                .tabItem { Label("Lists", systemImage: "bookmark") }
                .tag(Tab.lists)
            NavigationStack { ProfileView() }
                .tabItem { Label("Profile", systemImage: "person.crop.circle") }
                .tag(Tab.profile)
        }
        .environment(launcher)
        .fullScreenCover(item: $launcher.request) { request in
            PlayerView(request: request)
        }
        .onOpenURL(perform: open)
        .task {
            // only after the launch animation (a full-screen player right after start does not show on TV)
            guard let url = Automation.startURL else { return }
            try? await Task.sleep(for: .seconds(2))
            open(url)
        }
    }

    private func open(_ url: URL) {
        guard url.scheme == "kinovna", let id = url.pathComponents.dropFirst().first else { return }
        switch url.host() {
        case "play":
            launcher.play(PlaybackRequest(itemId: id, title: ""))
        case "item":
            tab = .home
            homePath = NavigationPath([Route.item(id)])
        case "tab":
            if let target = Tab(rawValue: id) { tab = target }
        default:
            break
        }
    }
}
