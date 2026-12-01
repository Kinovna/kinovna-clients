import KinovnaKit
import SwiftUI

@main
struct KinovnaApp: App {
    @State private var session = Session(platform: .ios)

    init() {
        AppSetup.configure()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(session)
                .tint(.yellow)
                .preferredColorScheme(.dark)
        }
    }
}
