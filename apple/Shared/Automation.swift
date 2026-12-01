import KinovnaKit
import SwiftUI

/// Automatic sign-in for previews in the simulator (Apple - preview workflow). The server address
/// and account arrive in the environment variables `KINOVNA_SERVER`, `KINOVNA_USER`, `KINOVNA_PASSWORD`
/// (`SIMCTL_CHILD_…` with `xcrun simctl launch`), the screen after launch in `KINOVNA_OPEN`
/// (a `kinovna://…` link, `simctl openurl` would ask "Open in Kinovna?").
/// Debug builds for the simulator only.
@MainActor
enum Automation {
    /// Link to open after launch.
    static var startURL: URL? {
        #if DEBUG && targetEnvironment(simulator)
        ProcessInfo.processInfo.environment["KINOVNA_OPEN"].flatMap(URL.init(string:))
        #else
        nil
        #endif
    }

    static func signIn(_ session: Session) async {
        #if DEBUG && targetEnvironment(simulator)
        let env = ProcessInfo.processInfo.environment
        guard let server = env["KINOVNA_SERVER"], let user = env["KINOVNA_USER"],
              let password = env["KINOVNA_PASSWORD"]
        else { return }
        if case .signedIn = session.state { return }
        do {
            try await session.connect(to: server)
            try await session.login(username: user, password: password)
            // previews go straight to the test account's profile, without "Who's watching?"
            session.choosingProfile = false
        } catch {
            print("Automation: \(error)")
        }
        #endif
    }
}
