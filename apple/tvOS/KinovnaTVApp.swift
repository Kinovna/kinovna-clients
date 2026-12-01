import KinovnaKit
import SwiftUI

@main
struct KinovnaTVApp: App {
    @State private var session = Session(platform: .tvos)

    init() {
        AppSetup.configure()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(session)
                .tint(.yellow)
        }
    }
}
