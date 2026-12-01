import KinovnaKit
import SwiftUI

/// Profile: account profile (switching), account, language, audio and subtitles, TV pairing, password, devices,
/// server, sign-out.
struct ProfileView: View {
    @Environment(Session.self) private var session
    /// Account profiles; switching is possible when there are several.
    @State private var profiles: AccountProfiles?
    @State private var confirmSignOut = false
    @State private var pairing = false
    @State private var changingPassword = false
    @State private var update: ClientRelease?

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "–"
    }

    var body: some View {
        Loader(load: { try await session.me() }) { me in
            Form {
                if let profiles, profiles.profiles.count > 1 {
                    Section {
                        if let current = profiles.current {
                            LabeledContent("Current profile") {
                                HStack(spacing: 10) {
                                    ProfileAvatar(profile: current, size: 28)
                                    Text(current.name)
                                }
                            }
                        }
                        Button { session.choosingProfile = true } label: {
                            Label("Switch profile", systemImage: "person.2")
                        }
                    }
                }
                Section {
                    LabeledContent("Signed in as", value: me.user.username)
                    LabeledContent("Role", value: me.roleName)
                }
                Section {
                    LanguagePicker(selected: me.user.language)
                } footer: {
                    Text("Language of titles, descriptions and server messages.")
                }
                Section {
                    NavigationLink {
                        TrackPreferencesView(uiLanguage: me.language)
                    } label: {
                        Label("Audio and subtitles", systemImage: "captions.bubble")
                    }
                } footer: {
                    Text("Default audio and subtitle language in all apps. What you pick in the player for a particular movie or series wins.")
                }
                Section {
                    #if os(iOS)
                    Button { pairing = true } label: {
                        Label("Pair TV", systemImage: "tv")
                    }
                    Button { changingPassword = true } label: {
                        Label("Change password", systemImage: "key")
                    }
                    #endif
                    NavigationLink {
                        DevicesView()
                    } label: {
                        Label("Devices", systemImage: "laptopcomputer.and.iphone")
                    }
                }
                Section {
                    LabeledContent("Server", value: session.serverURL?.absoluteString ?? "–")
                    LabeledContent("App version", value: appVersion)
                    if let update {
                        #if os(iOS)
                        if let url = URL(string: update.pageUrl) {
                            Link(destination: url) {
                                Label("New version \(update.version) is available", systemImage: "arrow.down.circle")
                            }
                        }
                        #else
                        Label("New version \(update.version) is available", systemImage: "arrow.down.circle")
                        #endif
                    }
                    Button("Change server") { session.changeServer() }
                    Button("Sign out", role: .destructive) { confirmSignOut = true }
                }
            }
        }
        .screenTitle("Profile")
        .task { update = await session.availableUpdate() }
        .task(id: session.revision) { profiles = try? await session.profiles() }
        .confirmationDialog("Sign out of Kinovna on this device?", isPresented: $confirmSignOut, titleVisibility: .visible) {
            Button("Sign out", role: .destructive) { Task { await session.logout() } }
        }
        #if os(iOS)
        .sheet(isPresented: $pairing) { PairTVView() }
        .sheet(isPresented: $changingPassword) { ChangePasswordView() }
        #endif
    }
}

/// Language of metadata and server messages (`nil` = server default language).
private struct LanguagePicker: View {
    @Environment(Session.self) private var session
    let selected: String?
    @State private var error: String?

    var body: some View {
        Picker("Language", selection: Binding(
            get: { selected },
            set: { language in
                Task {
                    do { try await session.setLanguage(language) } catch { self.error = errorMessage(error) }
                }
            }
        )) {
            Text("Server default").tag(String?.none)
            Text(verbatim: "English").tag(String?.some("en"))
            Text(verbatim: "Čeština").tag(String?.some("cs"))
            Text(verbatim: "Slovenčina").tag(String?.some("sk"))
        }
        ErrorText(error: error)
    }
}

/// Signed-in devices; another one can be signed out.
struct DevicesView: View {
    @Environment(Session.self) private var session
    @State private var reload = 0
    @State private var error: String?

    var body: some View {
        Loader(key: reload, load: { try await session.devices() }) { devices in
            List {
                ForEach(devices) { device in
                    HStack(spacing: 14) {
                        Image(systemName: icon(device.platform))
                            .frame(width: 28)
                            .foregroundStyle(.yellow)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(device.name)
                            Text(details(device)).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if device.current {
                            Text("This device").font(.caption).foregroundStyle(.secondary)
                        } else {
                            #if os(tvOS)
                            Button("Remove", role: .destructive) { remove(device) }
                            #endif
                        }
                    }
                    #if os(iOS)
                    .swipeActions {
                        if !device.current {
                            Button("Remove", role: .destructive) { remove(device) }
                        }
                    }
                    #endif
                }
                ErrorText(error: error)
            }
        }
        .navigationTitle("Devices")
    }

    private func remove(_ device: Device) {
        Task {
            do {
                try await session.removeDevice(device.id)
                reload += 1
            } catch {
                self.error = errorMessage(error)
            }
        }
    }

    private func details(_ device: Device) -> String {
        var parts = [device.platform]
        if let version = device.appVersion { parts.append(version) }
        if let seen = device.lastSeenAt.flatMap({ try? Date($0, strategy: .iso8601) }) {
            parts.append(seen.formatted(.relative(presentation: .named)))
        }
        return parts.joined(separator: " · ")
    }

    private func icon(_ platform: String) -> String {
        switch platform {
        case "ios", "android": "iphone"
        case "tvos", "androidtv", "webos", "tizen": "tv"
        case "web": "globe"
        default: "desktopcomputer"
        }
    }
}

#if os(iOS)
/// Approval of a code shown by a TV (Apple TV, Android TV, webOS…).
private struct PairTVView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    @State private var code = ""
    @State private var busy = false
    @State private var done = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Code from the TV", text: $code)
                        .font(.title2.monospaced())
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .onSubmit(approve)
                } footer: {
                    Text("Enter the code you see on the TV.")
                }
                if done {
                    Label("The TV is paired and will sign in shortly.", systemImage: "checkmark.circle.fill")
                        .foregroundStyle(.green)
                }
                ErrorText(error: error)
            }
            .navigationTitle("Pair TV")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(done ? "Done" : "Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Pair", action: approve).disabled(busy || code.count < 4 || done)
                }
            }
        }
    }

    private func approve() {
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                try await session.approvePairing(code: code)
                done = true
            } catch let problem as Problem where problem.status == 404 || problem.status == 410 {
                error = String(localized: "The code is invalid or has expired.")
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}

/// Password change (other devices are signed out).
private struct ChangePasswordView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    @State private var current = ""
    @State private var new = ""
    @State private var repeated = ""
    @State private var busy = false
    @State private var error: String?

    private var valid: Bool { !current.isEmpty && new.count >= 8 && new == repeated }

    var body: some View {
        NavigationStack {
            Form {
                SecureField("Current password", text: $current)
                    .textContentType(.password)
                Section {
                    SecureField("New password", text: $new)
                        .textContentType(.newPassword)
                    SecureField("Repeat new password", text: $repeated)
                        .textContentType(.newPassword)
                } footer: {
                    if !repeated.isEmpty, new != repeated {
                        Text("The passwords do not match.").foregroundStyle(.red)
                    } else {
                        Text("At least 8 characters. Other devices will be signed out.")
                    }
                }
                ErrorText(error: error)
            }
            .navigationTitle("Change password")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save", action: save).disabled(busy || !valid)
                }
            }
        }
    }

    private func save() {
        busy = true
        Task {
            defer { busy = false }
            do {
                try await session.changePassword(current: current, new: new)
                dismiss()
            } catch let problem as Problem where problem.status == 422 {
                // the new password was already validated by the form: only a wrong current one remains
                error = String(localized: "The current password is wrong.")
            } catch {
                self.error = errorMessage(error)
            }
        }
    }
}
#endif
