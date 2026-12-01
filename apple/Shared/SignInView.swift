import KinovnaKit
import SwiftUI

/// Sign-in: on iPhone and iPad with a password, on Apple TV with a pairing code (approved on another
/// device, e.g. on the web in Profile → Pair TV).
struct SignInView: View {
    @Environment(Session.self) private var session

    var body: some View {
        VStack(spacing: 24) {
            #if os(tvOS)
            PairingView()
            #else
            PasswordView()
            #endif
            Button("Change server") { session.changeServer() }
                .buttonStyle(.borderless)
        }
        .padding(32)
        .frame(maxWidth: 640)
    }
}

private struct PasswordView: View {
    @Environment(Session.self) private var session
    @State private var username = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        VStack(spacing: 16) {
            Text("Sign in").font(.largeTitle.bold())
            TextField("Username", text: $username)
                .textContentType(.username)
                .autocorrectionDisabled()
                #if os(iOS)
                .textInputAutocapitalization(.never)
                .textFieldStyle(.roundedBorder)
                #endif
            SecureField("Password", text: $password)
                .textContentType(.password)
                #if os(iOS)
                .textFieldStyle(.roundedBorder)
                #endif
                .onSubmit(signIn)
            Button(action: signIn) {
                if busy { ProgressView() } else { Text("Sign in") }
            }
            .primaryButtonStyle()
            .disabled(busy || username.isEmpty || password.isEmpty)
            ErrorText(error: error)
        }
    }

    private func signIn() {
        guard !busy else { return }
        busy = true
        error = nil
        Task {
            do {
                try await session.login(username: username, password: password)
            } catch {
                self.error = errorMessage(error)
            }
            busy = false
        }
    }
}

private struct PairingView: View {
    @Environment(Session.self) private var session
    @State private var code: String?
    @State private var error: String?

    var body: some View {
        VStack(spacing: 20) {
            Text("Sign in").font(.largeTitle.bold())
            Text("Approve this code in Kinovna on your phone or computer (Profile → Pair TV).")
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            if let code {
                Text(code)
                    .font(.system(size: 72, weight: .bold, design: .monospaced))
                    .kerning(8)
            } else {
                ProgressView()
            }
            ErrorText(error: error)
        }
        .task { await pair() }
    }

    /// New code and approval polling. Validity is decided by the server: 404/410 = the code expired or
    /// vanished → new code. A network outage does not discard the code (the user may be copying it right now), polling
    /// continues until the server responds again.
    private func pair() async {
        while !Task.isCancelled {
            let start: PairStart
            do {
                start = try await session.startPairing()
            } catch is CancellationError {
                return
            } catch {
                self.error = errorMessage(error)
                code = nil
                try? await Task.sleep(for: .seconds(5))
                continue
            }
            code = start.code
            error = nil
            polling: while !Task.isCancelled {
                do {
                    try await Task.sleep(for: .seconds(max(2, start.interval)))
                } catch {
                    return
                }
                do {
                    if try await session.pollPairing(code: start.code) { return }
                    error = nil
                } catch let problem as Problem where problem.status == 404 || problem.status == 410 {
                    break polling
                } catch ClientError.http(let status) where status == 404 || status == 410 {
                    break polling
                } catch is CancellationError {
                    return
                } catch {
                    self.error = errorMessage(error)
                }
            }
        }
    }
}
