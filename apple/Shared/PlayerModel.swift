import AVFoundation
import KinovnaKit
import os
#if os(iOS)
import MediaPlayer
#endif
import SwiftUI

/// Playback of one title according to the plan from the server (the client chooses nothing itself):
/// - `direct`: the file directly, resuming by seeking in the file,
/// - `remux` / `audio_transcode`: HLS session; the playlist starts at `stream_offset_ms`, a seek outside
///   the generated range restarts generation on the server (`/hls/{id}/seek`), an audio or
///   version change requests a new plan from the current position,
/// - `unsupported`: reasons only, nothing is played.
/// Subtitles (WebVTT) are rendered by the client itself, so they switch without a new plan.
/// All positions are real positions in the media (including `stream_offset_ms`).
/// Player log (Console.app / `log stream --predicate 'subsystem == "cz.kinovna"'`).
private let playbackLog = Logger(subsystem: "cz.kinovna", category: "playback")

@MainActor
@Observable
final class PlayerModel {
    let session: Session
    private(set) var request: PlaybackRequest
    @ObservationIgnored let player = AVPlayer()

    private(set) var plan: Plan?
    private(set) var loading = true
    private(set) var error: String?
    /// The server will not play the title on this device (reasons from the plan).
    private(set) var unsupported: [String]?
    private(set) var positionMs: Int64 = 0
    private(set) var durationMs: Int64 = 0
    private(set) var playing = false
    private(set) var buffering = false
    private(set) var ended = false
    /// `track_ref` of the displayed subtitles, `nil` = off.
    private(set) var subtitleId: String?
    /// Index of the audio track (`stream`).
    private(set) var audioStream: Int?
    /// Current subtitle text.
    private(set) var subtitleText: String?
    /// Short message instead of subtitles (e.g. subtitles failed to load), disappears after a while.
    private(set) var notice: String?
    /// Seek target that has not been performed yet (preview while scrubbing).
    private(set) var scrubTarget: Int64?
    /// Versions of the title (for selection in the player).
    private(set) var versions: [Version] = []
    /// Next episode (from the plan) and its name.
    private(set) var next: PlaybackRequest?
    /// The title is locked by the profile's parental lock: waiting for the PIN, after unlocking `unlocked()`
    /// repeats the plan.
    private(set) var pinRequired = false

    @ObservationIgnored private var offsetMs: Int64 = 0
    @ObservationIgnored private var started = false
    @ObservationIgnored private var closed = false
    @ObservationIgnored private var lastReport = Date.distantPast
    @ObservationIgnored private var pausedAt: Date?
    /// Seek after the item loads (direct: position in the file, HLS: 0).
    @ObservationIgnored private var initialSeekMs: Int64?
    @ObservationIgnored private var vtt: [String: WebVTT] = [:]
    /// Plan that the server rejected because of the parental lock (repeated after unlocking).
    @ObservationIgnored private var lockedPlan: PlanRequest?
    @ObservationIgnored private var scrubTask: Task<Void, Never>?
    @ObservationIgnored private var timeObserver: Any?
    @ObservationIgnored private var playerObservation: NSKeyValueObservation?
    @ObservationIgnored private var itemObservation: NSKeyValueObservation?
    @ObservationIgnored private var endObserver: NSObjectProtocol?
    /// On Apple TV: switching the display to the video's frame rate and dynamic range.
    @ObservationIgnored var onReady: ((AVAsset) -> Void)?

    /// The server ends an idle HLS session after 120 s; after a longer pause a new plan is requested.
    private static let hlsResumeAfter: TimeInterval = 90
    static let seekStepMs: Int64 = 10_000

    init(session: Session, request: PlaybackRequest) {
        self.session = session
        self.request = request
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        // the server chooses the tracks (plan), not AVPlayer by the system language and accessibility
        player.appliesMediaSelectionCriteriaAutomatically = false
        observePlayer()
        #if os(iOS)
        setupRemoteCommands()
        #endif
    }

    var title: String { request.title }
    var subtitle: String? { request.subtitle }
    var remainingMs: Int64 { max(0, durationMs - positionMs) }
    var audioOptions: [AudioOption] { plan?.audioOptions ?? [] }
    var subtitleOptions: [SubtitleOption] { plan?.subtitles ?? [] }

    // MARK: - Loading

    func start() async {
        await load(PlanRequest(mediaItemId: request.itemId, mediaFileId: request.mediaFileId, startMs: request.startMs))
        await loadInfo()
    }

    /// Name (for a link from Top Shelf), versions and next episode from the item detail.
    private func loadInfo() async {
        guard let item = try? await session.item(request.itemId) else { return }
        if request.title.isEmpty {
            request.title = item.title
            request.subtitle = item.episodeLabel
        }
        versions = item.versions.filter { $0.status == "ok" }
        if let nextId = plan?.nextItemId ?? item.nextItemId, let nextItem = try? await session.item(nextId) {
            next = PlaybackRequest(itemId: nextId, title: request.title, subtitle: nextItem.episodeLabel ?? nextItem.title, startMs: 0)
        }
        updateNowPlaying()
    }

    private func load(_ planRequest: PlanRequest) async {
        if let old = plan?.sessionId { await session.hlsEnd(session: old) }
        loading = true
        error = nil
        unsupported = nil
        pinRequired = false
        ended = false
        do {
            let plan = try await session.plan(planRequest)
            guard !closed else { return }
            prepare(plan, requestedStart: planRequest.startMs)
        } catch let problem as Problem where problem.isPinRequired {
            loading = false
            lockedPlan = planRequest
            pinRequired = true
        } catch {
            loading = false
            self.error = errorMessage(error)
        }
    }

    private func prepare(_ plan: Plan, requestedStart: Int64?) {
        self.plan = plan
        guard plan.method != "unsupported", let url = session.absolute(plan.url) else {
            player.replaceCurrentItem(with: nil)
            loading = false
            unsupported = plan.reasons.isEmpty ? [String(localized: "This title cannot be played on this device.")] : plan.reasons
            return
        }
        offsetMs = plan.streamOffsetMs
        durationMs = plan.durationMs ?? 0
        audioStream = plan.audio?.sourceStream ?? plan.audioOptions.first?.stream
        let selected = plan.subtitles.first { $0.selected && $0.available }
        subtitleId = selected?.id
        subtitleText = nil
        if let selected { Task { await loadSubtitle(selected) } }
        initialSeekMs = plan.isDirect ? max(0, requestedStart ?? plan.resumeMs) : 0
        positionMs = plan.isDirect ? initialSeekMs ?? 0 : offsetMs
        replaceItem(url)
    }

    private func replaceItem(_ url: URL) {
        let item = AVPlayerItem(url: url)
        itemObservation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            Task { @MainActor in self?.itemStatusChanged(item) }
        }
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.didEnd() }
        }
        player.replaceCurrentItem(with: item)
    }

    private func itemStatusChanged(_ item: AVPlayerItem) {
        guard item === player.currentItem else { return }
        switch item.status {
        case .readyToPlay:
            guard let target = initialSeekMs else { return }
            initialSeekMs = nil
            onReady?(item.asset)
            Task {
                await applyTracks(item)
                if target > 0 { await player.seek(to: Self.time(target), toleranceBefore: .zero, toleranceAfter: .zero) }
                loading = false
                player.play()
            }
        case .failed:
            loading = false
            error = item.error?.localizedDescription ?? String(localized: "Playback failed.")
            logFailure(item)
        default:
            break
        }
    }

    /// To the log: the error and requests AVPlayer could not handle (address, code). Without it iOS
    /// hides the address as <private> and the "unsupported URL" report does not reveal what failed.
    private func logFailure(_ item: AVPlayerItem) {
        let error = item.error as NSError?
        playbackLog.error(
            "playback failed: \(error?.domain ?? "-", privacy: .public) \(error?.code ?? 0) \(error?.localizedDescription ?? "-", privacy: .public); underlying: \(String(describing: error?.userInfo[NSUnderlyingErrorKey]), privacy: .public)"
        )
        for event in item.errorLog()?.events ?? [] {
            playbackLog.error(
                "request failed: \(event.uri ?? "-", privacy: .public) status \(event.errorStatusCode) \(event.errorDomain, privacy: .public) \(event.errorComment ?? "", privacy: .public)"
            )
        }
        for event in item.accessLog()?.events ?? [] {
            playbackLog.info("access: \(event.uri ?? "-", privacy: .public) server \(event.serverAddress ?? "-", privacy: .public)")
        }
    }

    private func observePlayer() {
        playerObservation = player.observe(\.timeControlStatus, options: [.new]) { [weak self] player, _ in
            Task { @MainActor in self?.statusChanged(player.timeControlStatus) }
        }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 4), queue: .main) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
    }

    private func statusChanged(_ status: AVPlayer.TimeControlStatus) {
        let wasPlaying = playing
        playing = status == .playing
        buffering = status == .waitingToPlayAtSpecifiedRate
        if playing, !wasPlaying {
            pausedAt = nil
            if !started {
                started = true
                report(.start)
            }
        } else if status == .paused, wasPlaying, !ended {
            pausedAt = .now
            report(.pause)
        }
        updateNowPlaying()
    }

    private func tick() {
        guard let item = player.currentItem, initialSeekMs == nil else { return }
        let seconds = player.currentTime().seconds
        if seconds.isFinite {
            positionMs = offsetMs + Int64(seconds * 1000)
        }
        if plan?.durationMs == nil, item.duration.seconds.isFinite {
            durationMs = offsetMs + Int64(item.duration.seconds * 1000)
        }
        subtitleText = subtitleId.flatMap { vtt[$0] }?.text(at: positionMs)
        if playing, Date.now.timeIntervalSince(lastReport) >= 10 {
            report(.progress)
        }
    }

    private func didEnd() {
        ended = true
        playing = false
        positionMs = max(positionMs, durationMs)
        report(.stop)
    }

    // MARK: - Controls

    func play() {
        // HLS after a long pause: the server ended the session meanwhile, new plan from the current position
        if let plan, !plan.isDirect, let pausedAt, Date.now.timeIntervalSince(pausedAt) > Self.hlsResumeAfter {
            self.pausedAt = nil
            reload()
            return
        }
        if ended { seek(to: 0) }
        player.play()
    }

    func pause() {
        player.pause()
    }

    func togglePlay() {
        playing ? pause() : play()
    }

    /// Seek by `delta` with a short delay (repeated presses add up).
    func scrub(by delta: Int64) {
        scrub(to: (scrubTarget ?? positionMs) + delta)
        commitScrub(after: .milliseconds(700))
    }

    /// Preview of the seek target (slider), performed only on `commitScrub`.
    func scrub(to target: Int64) {
        scrubTarget = clamp(target)
    }

    func commitScrub(after delay: Duration = .zero) {
        scrubTask?.cancel()
        scrubTask = Task {
            if delay > .zero { try? await Task.sleep(for: delay) }
            guard !Task.isCancelled, let target = scrubTarget else { return }
            scrubTarget = nil
            seek(to: target)
        }
    }

    /// Seek to a real position in the media. For HLS outside the generated range asks the server to restart.
    func seek(to ms: Int64) {
        guard let plan else { return }
        let target = clamp(ms)
        positionMs = target
        ended = false
        if plan.isDirect {
            Task {
                await player.seek(to: Self.time(target), toleranceBefore: Self.time(500), toleranceAfter: Self.time(500))
                report(.seek)
            }
            return
        }
        let relative = target - offsetMs
        if relative >= 0, relative <= generatedMs() {
            Task {
                await player.seek(to: Self.time(relative), toleranceBefore: .zero, toleranceAfter: .zero)
                report(.seek)
            }
            return
        }
        guard let sessionId = plan.sessionId, let url = session.absolute(plan.url) else { return }
        buffering = true
        Task {
            do {
                offsetMs = try await session.hlsSeek(session: sessionId, positionMs: target)
                initialSeekMs = 0
                replaceItem(url)
                report(.seek)
            } catch {
                self.error = errorMessage(error)
            }
        }
    }

    /// Subtitles: `nil` = off. External ones switch locally, others request a new plan.
    func selectSubtitle(_ id: String?) {
        guard let plan else { return }
        guard let id else {
            subtitleId = nil
            subtitleText = nil
            report(.progress)
            return
        }
        guard let option = plan.subtitles.first(where: { $0.id == id }) else { return }
        if option.delivery == "external", option.url != nil {
            subtitleId = id
            Task { await loadSubtitle(option) }
            report(.progress)
        } else {
            reload(subtitle: id)
        }
    }

    /// Audio track: new plan from the current position (the server converts the track if needed).
    func selectAudio(_ stream: Int) {
        guard stream != audioStream else { return }
        reload(audioStream: stream)
    }

    /// Another version (file): new plan from the current position.
    func selectVersion(_ mediaFileId: String) {
        guard mediaFileId != plan?.mediaFileId else { return }
        reload(mediaFileId: mediaFileId, keepFile: false)
    }

    /// Title unlocked with the PIN: request again the plan that the server rejected because of the lock.
    func unlocked() async {
        guard let planRequest = lockedPlan else { return }
        lockedPlan = nil
        await load(planRequest)
    }

    /// Next episode.
    func playNext() async {
        guard let next else { return }
        report(.stop)
        request = next
        self.next = nil
        versions = []
        started = false
        await load(PlanRequest(mediaItemId: next.itemId, startMs: 0))
        await loadInfo()
    }

    /// End: `stop` report, releasing the HLS session and the player.
    func close() async {
        guard !closed else { return }
        closed = true
        scrubTask?.cancel()
        player.pause()
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        playerObservation = nil
        itemObservation = nil
        if started, unsupported == nil, plan != nil {
            await session.report(snapshot(.stop))
        }
        if let id = plan?.sessionId { await session.hlsEnd(session: id) }
        player.replaceCurrentItem(with: nil)
        #if os(iOS)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        removeRemoteCommands()
        #endif
        session.invalidate()
    }

    // MARK: - Helpers

    private func reload(audioStream: Int? = nil, subtitle: String? = nil, mediaFileId: String? = nil, keepFile: Bool = true) {
        let request = PlanRequest(
            mediaItemId: self.request.itemId,
            mediaFileId: keepFile ? plan?.mediaFileId : mediaFileId,
            audioStream: audioStream ?? self.audioStream,
            subtitle: subtitle ?? subtitleId ?? "off",
            startMs: positionMs
        )
        Task { await load(request) }
    }

    /// Tracks by the plan, not by AVPlayer (the file's default track, system language, forced
    /// subtitles): the app draws subtitles itself, so subtitles in the file stay off; audio is the
    /// track from the plan. HLS contains only the chosen audio track, the file (direct) all of them.
    private func applyTracks(_ item: AVPlayerItem) async {
        let asset = item.asset
        if let legible = try? await asset.loadMediaSelectionGroup(for: .legible) {
            item.select(nil, in: legible)
        }
        guard let plan, plan.isDirect, plan.audioOptions.count > 1, let stream = audioStream,
              let ordinal = plan.audioOptions.map(\.stream).sorted().firstIndex(of: stream)
        else { return }
        if let audible = try? await asset.loadMediaSelectionGroup(for: .audible), !audible.options.isEmpty {
            // by language when only this track has it in the file; otherwise by track order in the file
            let language = Format.languageKey(plan.audioOptions.first { $0.stream == stream }?.language)
            let unique = language != nil && plan.audioOptions.filter { Format.languageKey($0.language) == language }.count == 1
            let byLanguage = audible.options.filter { language != nil && Self.languageKey($0) == language }
            let option = unique && byLanguage.count == 1
                ? byLanguage[0]
                : audible.options.count == plan.audioOptions.count ? audible.options[ordinal] : byLanguage.first
            if let option { item.select(option, in: audible) }
        } else {
            // audio tracks without a common group: only the chosen one enabled
            let tracks = item.tracks.filter { $0.assetTrack?.mediaType == .audio }
            guard tracks.count == plan.audioOptions.count else { return }
            for (index, track) in tracks.enumerated() {
                track.isEnabled = index == ordinal
            }
        }
    }

    /// Language of the track in the file as `Format.languageKey` (`cs` → `ces`).
    private static func languageKey(_ option: AVMediaSelectionOption) -> String? {
        guard let tag = option.extendedLanguageTag ?? option.locale?.identifier else { return nil }
        return Format.languageKey(Locale(identifier: tag).language.languageCode?.identifier)
    }

    private func loadSubtitle(_ option: SubtitleOption) async {
        guard vtt[option.id] == nil, let url = session.absolute(option.url) else { return }
        do {
            // embedded subtitles are extracted from the container by the server on first use, which can take a while
            let data = try await session.download(url, timeout: 120)
            vtt[option.id] = WebVTT(String(decoding: data, as: UTF8.self))
        } catch {
            // the video keeps playing, just without subtitles
            guard subtitleId == option.id else { return }
            subtitleId = nil
            subtitleText = nil
            show(String(localized: "Subtitles could not be loaded."))
        }
    }

    private func show(_ text: String) {
        notice = text
        Task {
            try? await Task.sleep(for: .seconds(5))
            if notice == text { notice = nil }
        }
    }

    /// End of the generated part of HLS (relative to the stream).
    private func generatedMs() -> Int64 {
        guard let range = player.currentItem?.seekableTimeRanges.last?.timeRangeValue else { return 0 }
        let end = range.end.seconds
        return end.isFinite ? Int64(end * 1000) : 0
    }

    private func clamp(_ ms: Int64) -> Int64 {
        let upper = durationMs > 0 ? max(0, durationMs - 1000) : Int64.max
        return min(max(0, ms), upper)
    }

    private static func time(_ ms: Int64) -> CMTime {
        CMTime(value: ms, timescale: 1000)
    }

    private func snapshot(_ event: ProgressEvent) -> ProgressReport {
        let audio = plan?.audioOptions.first { $0.stream == audioStream }
        return ProgressReport(
            mediaItemId: request.itemId,
            mediaFileId: plan?.mediaFileId,
            positionMs: positionMs,
            durationMs: durationMs > 0 ? durationMs : nil,
            event: event,
            sessionId: plan?.sessionId,
            audioLanguage: audio?.language ?? plan?.audio?.language,
            subtitleLanguage: plan?.subtitles.first { $0.id == subtitleId }?.language
        )
    }

    private func report(_ event: ProgressEvent) {
        guard plan != nil, unsupported == nil, !closed else { return }
        lastReport = .now
        let report = snapshot(event)
        Task { await session.report(report) }
    }

    // MARK: - Controls from the lock screen (iPhone, iPad)

    private func updateNowPlaying() {
        #if os(iOS)
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: request.subtitle ?? request.title,
            MPMediaItemPropertyPlaybackDuration: Double(durationMs) / 1000,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(positionMs) / 1000,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.video.rawValue,
        ]
        if request.subtitle != nil { info[MPMediaItemPropertyAlbumTitle] = request.title }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        #endif
    }

    #if os(iOS)
    private func setupRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.play() }
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.pause() }
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.togglePlay() }
            return .success
        }
        center.skipForwardCommand.preferredIntervals = [10]
        center.skipForwardCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.scrub(by: PlayerModel.seekStepMs) }
            return .success
        }
        center.skipBackwardCommand.preferredIntervals = [10]
        center.skipBackwardCommand.addTarget { [weak self] _ in
            MainActor.assumeIsolated { self?.scrub(by: -PlayerModel.seekStepMs) }
            return .success
        }
        center.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            MainActor.assumeIsolated { self?.seek(to: Int64(event.positionTime * 1000)) }
            return .success
        }
    }

    private func removeRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        for command in [center.playCommand, center.pauseCommand, center.togglePlayPauseCommand, center.skipForwardCommand, center.skipBackwardCommand, center.changePlaybackPositionCommand] {
            command.removeTarget(nil)
        }
    }
    #endif
}
