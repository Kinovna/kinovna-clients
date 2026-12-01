import KinovnaKit
import SwiftUI

/// By session state: server choice → sign-in (password / TV pairing) → "Who's watching?"
/// (account with several profiles, or Switch profile in Profile) → home page.
struct RootView: View {
    @Environment(Session.self) private var session
    @State private var restoring = true

    var body: some View {
        Group {
            if restoring {
                ProgressView()
            } else {
                switch session.state {
                case .noServer: ServerView()
                case .signedOut: SignInView()
                case .signedIn:
                    // after choosing a profile the content is recreated (tabs from the start, data of the new profile)
                    if session.choosingProfile { ProfilePickerView() } else { MainView() }
                }
            }
        }
        .task {
            await session.restore()
            await Automation.signIn(session)
            restoring = false
        }
    }
}
