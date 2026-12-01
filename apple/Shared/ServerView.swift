import KinovnaKit
import SwiftUI

/// Kinovna server address (`192.168.1.10:8096`, `https://kinovna.example.com`).
struct ServerView: View {
    @Environment(Session.self) private var session
    @State private var address = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        VStack(spacing: 24) {
            Text("Kinovna")
                .font(.largeTitle.bold())
            Text("Enter the address of your Kinovna server.")
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            TextField("Server address", text: $address)
                .textContentType(.URL)
                .autocorrectionDisabled()
                #if os(iOS)
                .keyboardType(.URL)
                .textInputAutocapitalization(.never)
                .textFieldStyle(.roundedBorder)
                #endif
                .onSubmit(connect)
            Button(action: connect) {
                if busy { ProgressView() } else { Text("Connect") }
            }
            .primaryButtonStyle()
            .disabled(busy || address.trimmingCharacters(in: .whitespaces).isEmpty)
            ErrorText(error: error)
        }
        .padding(32)
        .frame(maxWidth: 560)
    }

    private func connect() {
        guard !busy else { return }
        busy = true
        error = nil
        Task {
            do {
                try await session.connect(to: address)
            } catch {
                self.error = errorMessage(error)
            }
            busy = false
        }
    }
}
