import AVKit
import KinovnaKit
import SwiftUI

/// Full-screen player: video, subtitles, controls (touch on iPhone and iPad, remote
/// on Apple TV), audio, subtitle and version selection, next episode.
struct PlayerView: View {
    @Environment(Session.self) private var session
    @Environment(\.dismiss) private var dismiss
    let request: PlaybackRequest
    @State private var model: PlayerModel?

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let model {
                PlayerScreen(model: model, close: { dismiss() })
            }
        }
        .persistentSystemOverlays(.hidden)
        #if os(iOS)
        .statusBarHidden()
        #endif
        .task {
            guard model == nil else { return }
            // the user may have changed the subtitle appearance elsewhere in the meantime
            Task { _ = try? await session.loadSubtitleStyle() }
            let model = PlayerModel(session: session, request: request)
            self.model = model
            await model.start()
        }
        .onDisappear {
            let model = model
            Task { await model?.close() }
        }
    }
}

private struct PlayerScreen: View {
    @Environment(Session.self) private var session
    let model: PlayerModel
    let close: () -> Void

    var body: some View {
        ZStack {
            VideoSurface(model: model)
                .ignoresSafeArea()
            SubtitleOverlay(text: model.subtitleText ?? model.notice, style: session.subtitleStyle)
            if model.loading || model.buffering {
                ProgressView()
                    #if os(iOS)
                    .controlSize(.large)
                    #endif
                    .tint(.white)
            }
            if model.pinRequired {
                PlayerPin(model: model, close: close)
            } else if let reasons = model.unsupported {
                PlayerMessage(icon: "nosign", title: "This title cannot be played", lines: reasons, close: close)
            } else if let error = model.error {
                PlayerMessage(icon: "exclamationmark.triangle", title: "Playback failed", lines: [error], close: close)
            } else if model.ended {
                UpNext(model: model, close: close)
            } else {
                #if os(tvOS)
                RemoteControls(model: model, close: close)
                #else
                TouchControls(model: model, close: close)
                #endif
            }
        }
        .preferredColorScheme(.dark)
    }
}

// MARK: - Video

/// AVPlayerLayer layer; on iPhone and iPad also picture in picture, on Apple TV switching the display
/// to the video's frame rate and HDR.
private struct VideoSurface: UIViewRepresentable {
    let model: PlayerModel

    func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.backgroundColor = .black
        view.playerLayer.player = model.player
        view.playerLayer.videoGravity = .resizeAspect
        #if os(iOS)
        if AVPictureInPictureController.isPictureInPictureSupported() {
            let pip = AVPictureInPictureController(playerLayer: view.playerLayer)
            pip?.canStartPictureInPictureAutomaticallyFromInline = true
            PictureInPicture.shared.controller = pip
        }
        #else
        model.onReady = { [weak view] asset in view?.matchDisplay(to: asset) }
        #endif
        return view
    }

    func updateUIView(_ view: PlayerLayerView, context: Context) {}

    static func dismantleUIView(_ view: PlayerLayerView, coordinator: ()) {
        #if os(tvOS)
        view.window?.avDisplayManager.preferredDisplayCriteria = nil
        #else
        PictureInPicture.shared.controller = nil
        #endif
    }
}

final class PlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }

    #if os(tvOS)
    func matchDisplay(to asset: AVAsset) {
        #if targetEnvironment(simulator)
        return  // the simulator does not switch display modes
        #endif
        guard let manager = window?.avDisplayManager, manager.isDisplayCriteriaMatchingEnabled else { return }
        Task { manager.preferredDisplayCriteria = try? await asset.load(.preferredDisplayCriteria) }
    }
    #endif
}

#if os(iOS)
/// Picture in picture for the current player.
@MainActor
final class PictureInPicture {
    static let shared = PictureInPicture()
    var controller: AVPictureInPictureController?

    var isPossible: Bool { controller?.isPictureInPicturePossible == true }

    func toggle() {
        guard let controller else { return }
        if controller.isPictureInPictureActive {
            controller.stopPictureInPicture()
        } else {
            controller.startPictureInPicture()
        }
    }
}

/// AirPlay button.
private struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.tintColor = .white
        view.prioritizesVideoDevices = true
        return view
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}
#endif

/// Message instead of video (cannot be played, error).
private struct PlayerMessage: View {
    let icon: String
    let title: LocalizedStringKey
    let lines: [String]
    let close: () -> Void

    var body: some View {
        VStack(spacing: 20) {
            Image(systemName: icon).font(.system(size: 48)).foregroundStyle(.yellow)
            Text(title).font(.title2.bold())
            ForEach(lines, id: \.self) { line in
                Text(line).foregroundStyle(.secondary).multilineTextAlignment(.center)
            }
            Button("Close", action: close)
                .primaryButtonStyle()
        }
        .padding(40)
        .frame(maxWidth: 700)
        .background(.black.opacity(0.7), in: RoundedRectangle(cornerRadius: 20))
    }
}

/// Locked title: account PIN, after unlocking the plan is repeated; cancelling closes the player (back
/// to the detail or card). On iPhone in landscape the keyboard does not fit, so it can be scrolled.
private struct PlayerPin: View {
    let model: PlayerModel
    let close: () -> Void

    var body: some View {
        let pin = PinUnlockView(
            itemId: model.request.itemId,
            onUnlocked: { Task { await model.unlocked() } },
            onCancel: close
        )
        #if os(iOS)
        GeometryReader { geo in
            ScrollView {
                pin
                    .padding()
                    .frame(maxWidth: .infinity, minHeight: geo.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
        #else
        pin
        #endif
    }
}

/// After an episode ends: countdown and playing the next one; without a next episode the player closes.
private struct UpNext: View {
    let model: PlayerModel
    let close: () -> Void
    @State private var remaining = 10

    var body: some View {
        Group {
            if let next = model.next {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Up next").font(.headline).foregroundStyle(.secondary)
                    Text(next.subtitle ?? next.title).font(.title2.bold())
                    Text("Starts in \(remaining) s").foregroundStyle(.secondary)
                    HStack(spacing: 16) {
                        Button { Task { await model.playNext() } } label: {
                            Label("Play now", systemImage: "play.fill")
                        }
                        .primaryButtonStyle()
                        Button("Close", action: close)
                            .secondaryButtonStyle()
                    }
                }
                .padding(32)
                .background(.black.opacity(0.75), in: RoundedRectangle(cornerRadius: 20))
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .padding(48)
                .task {
                    while remaining > 0 {
                        try? await Task.sleep(for: .seconds(1))
                        if Task.isCancelled { return }
                        remaining -= 1
                    }
                    await model.playNext()
                }
            } else {
                Color.clear.task {
                    try? await Task.sleep(for: .seconds(1))
                    close()
                }
            }
        }
    }
}

// MARK: - Track and version menus

/// Audio and subtitles.
private struct TracksMenu: View {
    let model: PlayerModel

    var body: some View {
        Menu {
            if !model.audioOptions.isEmpty {
                Picker("Audio", selection: Binding(get: { model.audioStream }, set: { if let s = $0 { model.selectAudio(s) } })) {
                    ForEach(model.audioOptions) { option in
                        Text(Format.audio(option, commentary: String(localized: "Commentary")))
                            .tag(Int?.some(option.stream))
                    }
                }
                .pickerStyle(.inline)
            }
            Picker("Subtitles", selection: Binding(get: { model.subtitleId }, set: { model.selectSubtitle($0) })) {
                Text("Off").tag(String?.none)
                ForEach(model.subtitleOptions.filter(\.available)) { option in
                    Text(Format.subtitle(option, forced: String(localized: "Forced"), sdh: String(localized: "SDH")))
                        .tag(String?.some(option.id))
                }
            }
            .pickerStyle(.inline)
        } label: {
            Label("Audio and subtitles", systemImage: "captions.bubble")
        }
    }
}

/// Versions (file), only when there is more than one.
private struct VersionsMenu: View {
    let model: PlayerModel

    var body: some View {
        if model.versions.count > 1 {
            Menu {
                Picker("Version", selection: Binding(get: { model.plan?.mediaFileId }, set: { if let id = $0 { model.selectVersion(id) } })) {
                    ForEach(model.versions) { version in
                        Text(version.displayName).tag(String?.some(version.id))
                    }
                }
                .pickerStyle(.inline)
            } label: {
                Label("Version", systemImage: "square.stack.3d.up")
            }
        }
    }
}

/// Time, slider and remaining time.
private struct TimeLabels: View {
    let model: PlayerModel

    var body: some View {
        let position = model.scrubTarget ?? model.positionMs
        HStack {
            Text(Format.clock(position))
            Spacer()
            Text("-" + Format.clock(max(0, model.durationMs - position)))
        }
        .font(.caption.monospacedDigit())
        .foregroundStyle(.white.opacity(0.85))
    }
}

#if os(iOS)
// MARK: - Touch controls

private struct TouchControls: View {
    let model: PlayerModel
    let close: () -> Void
    @State private var visible = true
    @State private var hideTask: Task<Void, Never>?

    var body: some View {
        ZStack {
            Color.black.opacity(visible ? 0.4 : 0.001)
                .ignoresSafeArea()
                .onTapGesture { visible ? hide() : show() }
            if visible {
                VStack {
                    top
                    Spacer()
                    center
                    Spacer()
                    bottom
                }
                .padding()
                .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.2), value: visible)
        .onAppear(perform: show)
        .onChange(of: model.playing) { show() }
    }

    private var top: some View {
        HStack(spacing: 16) {
            Button(action: close) {
                Image(systemName: "xmark").font(.title2.weight(.semibold))
            }
            VStack(alignment: .leading) {
                Text(model.title).font(.headline).lineLimit(1)
                if let subtitle = model.subtitle {
                    Text(subtitle).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer()
            AirPlayButton().frame(width: 36, height: 36)
            if AVPictureInPictureController.isPictureInPictureSupported() {
                Button { PictureInPicture.shared.toggle() } label: {
                    Image(systemName: "pip.enter").font(.title3)
                }
            }
        }
        .foregroundStyle(.white)
    }

    private var center: some View {
        HStack(spacing: 56) {
            Button { interact { model.scrub(by: -PlayerModel.seekStepMs) } } label: {
                Image(systemName: "gobackward.10").font(.system(size: 34))
            }
            Button { interact { model.togglePlay() } } label: {
                Image(systemName: model.playing ? "pause.fill" : "play.fill").font(.system(size: 52))
            }
            Button { interact { model.scrub(by: PlayerModel.seekStepMs) } } label: {
                Image(systemName: "goforward.10").font(.system(size: 34))
            }
        }
        .foregroundStyle(.white)
        .opacity(model.loading ? 0 : 1)
    }

    private var bottom: some View {
        VStack(spacing: 6) {
            Slider(
                value: Binding(
                    get: { Double(model.scrubTarget ?? model.positionMs) },
                    set: { model.scrub(to: Int64($0)) }
                ),
                in: 0...Double(max(model.durationMs, 1)),
                onEditingChanged: { editing in
                    if editing { hideTask?.cancel() } else { model.commitScrub(); show() }
                }
            )
            .tint(.yellow)
            TimeLabels(model: model)
            HStack(spacing: 24) {
                Spacer()
                VersionsMenu(model: model)
                TracksMenu(model: model)
                if model.next != nil {
                    Button { Task { await model.playNext() } } label: {
                        Label("Next episode", systemImage: "forward.end.fill")
                    }
                }
            }
            .labelStyle(.iconOnly)
            .font(.title3)
            .foregroundStyle(.white)
        }
    }

    private func interact(_ action: () -> Void) {
        action()
        show()
    }

    /// Shows the controls; while playing they hide after 4 s.
    private func show() {
        visible = true
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled, model.playing { visible = false }
        }
    }

    private func hide() {
        hideTask?.cancel()
        visible = false
    }
}
#endif

#if os(tvOS)
// MARK: - Remote controls (Apple TV)

/// Hidden controls: left/right seeks 10 s, select or Play/Pause pauses, Menu closes.
/// Shown: slider (left/right seeks), buttons for tracks, versions and next episode.
private struct RemoteControls: View {
    let model: PlayerModel
    let close: () -> Void
    @State private var visible = true
    @State private var hideTask: Task<Void, Never>?
    @FocusState private var focus: Field?

    enum Field: Hashable {
        case surface, bar
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            // captures the remote when the controls are hidden
            Button { model.togglePlay(); show() } label: { Color.clear }
                .buttonStyle(InvisibleButtonStyle())
                .focused($focus, equals: .surface)
                .onMoveCommand(perform: move)
                .disabled(visible)
            if visible {
                VStack(alignment: .leading, spacing: 24) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(model.title).font(.title2.bold())
                        if let subtitle = model.subtitle {
                            Text(subtitle).font(.headline).foregroundStyle(.secondary)
                        }
                    }
                    Button { model.togglePlay(); show() } label: {
                        ScrubBar(model: model, focused: focus == .bar)
                    }
                    .buttonStyle(InvisibleButtonStyle())
                    .focused($focus, equals: .bar)
                    .onMoveCommand(perform: move)
                    HStack(spacing: 30) {
                        Button { model.togglePlay(); show() } label: {
                            Image(systemName: model.playing ? "pause.fill" : "play.fill")
                        }
                        TracksMenu(model: model)
                        VersionsMenu(model: model)
                        if model.next != nil {
                            Button { Task { await model.playNext() } } label: {
                                Label("Next episode", systemImage: "forward.end.fill")
                            }
                        }
                    }
                    .labelStyle(.iconOnly)
                }
                .padding(.horizontal, 80)
                .padding(.vertical, 60)
                .background(LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom))
                .transition(.opacity)
            }
        }
        .ignoresSafeArea()
        .animation(.easeInOut(duration: 0.25), value: visible)
        .onPlayPauseCommand { model.togglePlay(); show() }
        .onExitCommand {
            if visible { hide() } else { close() }
        }
        .onAppear(perform: show)
        .onChange(of: model.playing) { if !model.playing { show() } }
        .onChange(of: focus) { if visible { show() } }
    }

    private func move(_ direction: MoveCommandDirection) {
        switch direction {
        case .left: model.scrub(by: -PlayerModel.seekStepMs)
        case .right: model.scrub(by: PlayerModel.seekStepMs)
        default:
            if !visible { show() }
            return
        }
        show()
    }

    private func show() {
        if !visible {
            visible = true
            focus = .bar
        }
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(for: .seconds(5))
            if !Task.isCancelled, model.playing { hide() }
        }
    }

    private func hide() {
        hideTask?.cancel()
        visible = false
        focus = .surface
    }
}

/// Progress slider; highlighted when focused.
private struct ScrubBar: View {
    let model: PlayerModel
    let focused: Bool

    var body: some View {
        VStack(spacing: 10) {
            GeometryReader { geo in
                let duration = Double(max(model.durationMs, 1))
                let position = Double(model.scrubTarget ?? model.positionMs)
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.3))
                    Capsule().fill(.yellow).frame(width: geo.size.width * min(1, position / duration))
                }
            }
            .frame(height: focused ? 12 : 6)
            TimeLabels(model: model)
        }
        .animation(.easeInOut(duration: 0.15), value: focused)
    }
}

/// Button without its own appearance (focus shows the content).
private struct InvisibleButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
    }
}
#endif
