import KinovnaKit
import SwiftUI

/// "Who's watching?": account profile picker after sign-in (account with several profiles) or from Profile
/// (Switch profile). Choosing the current profile just returns to the content, another profile switches
/// the device (new tokens, everything reloads). Managing profiles and the PIN is on the web.
struct ProfilePickerView: View {
    @Environment(Session.self) private var session
    @State private var data: AccountProfiles?
    @State private var error: String?
    @State private var switching: String?

    var body: some View {
        VStack(spacing: Metrics.spacing * 1.5) {
            Text("Who's watching?")
                .font(.largeTitle.bold())
                .multilineTextAlignment(.center)
            if let data {
                // fixed number of columns: a few profiles stay centered
                LazyVGrid(
                    columns: Array(
                        repeating: GridItem(.fixed(ProfileTile.width), spacing: Metrics.spacing, alignment: .top),
                        count: max(1, min(data.profiles.count, Metrics.profilesPerRow))
                    ),
                    spacing: Metrics.spacing
                ) {
                    ForEach(data.profiles) { profile in
                        ProfileTile(
                            profile: profile,
                            current: profile.id == data.currentId,
                            switching: switching == profile.id
                        ) { choose(profile, currentId: data.currentId) }
                        .disabled(switching != nil)
                    }
                }
                ErrorText(error: error)
                if data.canManage {
                    Text("Profiles and the PIN are managed in Kinovna on the web.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            } else if let error {
                ErrorText(error: error)
                HStack(spacing: 16) {
                    Button("Try again") { Task { await load() } }
                        .primaryButtonStyle()
                    Button("Continue", action: done)
                        .secondaryButtonStyle()
                }
            } else {
                ProgressView()
            }
        }
        .padding(Metrics.padding)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .task { await load() }
        #if os(tvOS)
        // Menu: stay with the current profile
        .onExitCommand(perform: done)
        #endif
    }

    private func load() async {
        error = nil
        do {
            data = try await session.profiles()
        } catch is CancellationError {
        } catch {
            self.error = errorMessage(error)
        }
    }

    private func choose(_ profile: AccountProfile, currentId: String) {
        guard switching == nil else { return }
        switching = profile.id
        error = nil
        Task {
            defer { switching = nil }
            do {
                if profile.id != currentId { try await session.switchProfile(profile.id) }
                done()
            } catch {
                self.error = errorMessage(error)
            }
        }
    }

    private func done() {
        session.choosingProfile = false
    }
}

/// Profile in the picker: avatar with a name; the current one has a yellow ring, on TV it grows when focused.
private struct ProfileTile: View {
    let profile: AccountProfile
    let current: Bool
    let switching: Bool
    let action: () -> Void
    @FocusState private var focused: Bool

    static let width = Metrics.avatarSize + 24

    var body: some View {
        Button(action: action) {
            VStack(spacing: 14) {
                ProfileAvatar(profile: profile, size: Metrics.avatarSize)
                    .padding(6)
                    .overlay {
                        Circle().strokeBorder(
                            focused ? Color.yellow : Color.yellow.opacity(current ? 0.6 : 0),
                            lineWidth: focused ? 5 : 3
                        )
                    }
                    .overlay {
                        if switching { ProgressView().tint(.white) }
                    }
                Text(profile.name)
                    .font(.headline)
                    .lineLimit(1)
                    .foregroundStyle(focused || current ? Color.primary : Color.secondary)
            }
            .frame(width: Self.width)
            .contentShape(Rectangle())
        }
        .buttonStyle(ProfileButtonStyle())
        .focused($focused)
        .scaleEffect(focused ? 1.1 : 1)
        .animation(.easeOut(duration: 0.15), value: focused)
    }
}

/// Profile button without a frame (focus shows the ring and enlargement), shrinks when pressed.
private struct ProfileButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
    }
}

/// Round profile avatar: the profile picture (#63), otherwise profile color and the initial letter of the name.
struct ProfileAvatar: View {
    let profile: AccountProfile
    var size: CGFloat = 36

    var body: some View {
        let rgb = profile.rgb
        Circle()
            .fill(Color(red: rgb.red, green: rgb.green, blue: rgb.blue))
            .frame(width: size, height: size)
            .overlay {
                if let avatarUrl = profile.avatarUrl {
                    RemoteImage(path: avatarUrl, width: Int(size * 3), placeholder: "person.fill")
                        .clipShape(Circle())
                } else {
                    Text(verbatim: profile.initial)
                        .font(.system(size: size * 0.45, weight: .semibold))
                        .foregroundStyle(.white)
                }
            }
            .accessibilityHidden(true)
    }
}
