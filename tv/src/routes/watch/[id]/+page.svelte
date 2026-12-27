<script lang="ts">
	// Player: video over the whole screen, control panel (OSD) over it, side panels for audio and
	// subtitles (with the subtitle look, adjusted over the playing video), "continue?" before the
	// start and the next episode at the end.
	//
	// Remote: OK shows the panel (pauses/plays when it is hidden), left/right seek by 10 s,
	// media keys work everywhere, Back hides the panel and then leaves the player.
	import { app } from '#lib/app.svelte.ts';
	import Button from '#lib/components/Button.svelte';
	import ChoicePanel from '#lib/components/ChoicePanel.svelte';
	import Dialog from '#lib/components/Dialog.svelte';
	import PauseIcon from '#lib/components/PauseIcon.svelte';
	import SeekBar from '#lib/components/SeekBar.svelte';
	import SidePanel from '#lib/components/SidePanel.svelte';
	import SubtitleLook from '#lib/components/SubtitleLook.svelte';
	import VersionPanel from '#lib/components/VersionPanel.svelte';
	import { focusable } from '#lib/focus/attach.ts';
	import { focusFirst, onBack, onKey } from '#lib/focus/engine.ts';
	import { BACKDROP_WIDTH, watchRoute, type WatchOptions } from '#lib/items.svelte.ts';
	import { Playback } from '#lib/player/playback.svelte.ts';
	import { episodeCode, formatClock, i18n, t, trackName, versionName } from '@kinovna/core';
	import type { AudioOption, SubtitleTrack } from '@kinovna/player';
	import { AudioLines, Captions, CircleAlert, Layers, Palette, Play, Rewind, FastForward, SkipForward, ArrowLeft } from '@lucide/svelte';
	import { goto } from '$app/navigation';
	import { untrack } from 'svelte';

	let { data } = $props();

	const OSD_HIDE_MS = 5000;
	const NEXT_COUNTDOWN_S = 10;

	let item = $derived(data.item);
	let plan = $derived(data.plan);
	let heading = $derived(item.kind === 'episode' ? `${episodeCode(item)} · ${item.title}` : item.title);
	let poster = $derived(app.image(item.images.backdrop, BACKDROP_WIDTH) ?? undefined);

	let playback = $state.raw<Playback | null>(null);
	let osd = $state(true);
	let panel = $state<'audio' | 'subtitles' | 'look' | 'version' | null>(null);
	/** Subtitle look: the controls step aside so the subtitles show where they will be. */
	let looking = $derived(panel === 'look');
	/** Ask "continue from…?" before starting (resume point exists, no explicit start). */
	let asking = $state(false);
	/** Seconds until the next episode starts, `null` = no countdown. */
	let nextIn = $state<number | null>(null);

	let audioOptions = $derived(plan.audio_options.filter((o) => o.playable !== 'no'));
	let subtitleOptions = $derived(plan.subtitles.filter((s) => s.available));
	/** Picture subtitles (Blu-ray) the TV cannot draw: listed with the reason instead of missing without a word. */
	let pictureSubtitles = $derived(plan.subtitles.filter((s) => !s.available && s.reason?.startsWith('image_subtitle')));
	/** More files of the title: the version can be changed (also when this one cannot play). */
	let versions = $derived(item.versions.filter((v) => v.status === 'ok'));
	let currentVersion = $derived(item.versions.find((v) => v.id === plan.media_file_id));
	/** Message after a failed version change. */
	let versionError = $state<string | null>(null);

	// ---- lifecycle ----

	/**
	 * Mounts the playback for the current plan. Depends on the plan and the title only (a new plan
	 * = new playback); everything else runs untracked, otherwise answering "continue?" would
	 * restart it.
	 */
	function mount(container: HTMLElement) {
		const current = { item, plan, explicitStart: data.explicitStart, poster };
		return untrack(() => play(container, current));
	}

	function play(container: HTMLElement, { item, plan, explicitStart, poster }: { item: typeof data.item; plan: typeof data.plan; explicitStart: boolean; poster: string | undefined }) {
		const p = new Playback(item.id, plan, ended);
		playback = p;
		const ask = !explicitStart && plan.resume_ms > 0 && !plan.resume_source;
		asking = ask;
		if (!ask) p.start(container, plan.resume_ms, poster);
		const timer = setInterval(tickNext, 1000);
		const onHidden = () => document.visibilityState === 'hidden' && p.pause();
		document.addEventListener('visibilitychange', onHidden);
		const offKey = onKey(key);
		const offBack = onBack(back);
		return () => {
			clearInterval(timer);
			document.removeEventListener('visibilitychange', onHidden);
			offKey();
			offBack();
			p.destroy();
			playback = null;
		};
	}

	function begin(fromStart: boolean) {
		asking = false;
		const p = playback;
		const container = document.querySelector<HTMLElement>('.video');
		if (!p || !container) return;
		// HLS starts at the resume point on the server; from the start needs a plan from 0
		if (fromStart && p.isHls) {
			replan({ t: 0 });
			return;
		}
		p.start(container, fromStart ? 0 : plan.resume_ms, poster);
		showOsd();
	}

	/**
	 * Plays the same title again with other options (track change, retry, after a long pause).
	 * The playing audio stays; subtitles go along only when picked by hand, otherwise the server
	 * chooses them again from the settings (another audio language can turn them on or off).
	 */
	function replan(options: WatchOptions) {
		const p = playback;
		const planned = plan.subtitles.find((s) => s.selected)?.id ?? null;
		const shown = p?.subtitle?.id ?? null;
		void goto(
			watchRoute(item.id, {
				file: plan.media_file_id,
				audio: plan.audio?.source_stream,
				sub: shown === planned ? null : (shown ?? 'off'),
				t: p?.position ?? plan.resume_ms,
				...options
			}),
			{ replace: true }
		);
	}

	// ---- control panel ----

	let hideTimer: ReturnType<typeof setTimeout> | undefined;

	function showOsd() {
		const wasHidden = !osd;
		osd = true;
		clearTimeout(hideTimer);
		hideTimer = setTimeout(hideOsd, OSD_HIDE_MS);
		if (wasHidden) requestAnimationFrame(() => focusFirst(document.querySelector('.osd')));
	}

	function hideOsd() {
		const p = playback;
		// stays while paused or a panel is open; still loading: try again later
		if (p?.playing && !panel) osd = false;
		else if (p && !p.failure && (p.state === 'loading' || p.state === 'buffering')) hideTimer = setTimeout(hideOsd, OSD_HIDE_MS);
	}

	function toggle() {
		const p = playback;
		if (!p) return;
		if (!p.playing && p.stale) replan({});
		else p.toggle();
		showOsd();
	}

	/** Keys before the focus engine: media keys always, the rest while the panel is hidden. */
	function key(name: string): boolean {
		// Back goes through the Back handlers (panel → hide the controls → leave)
		if (name === 'back' || asking || panel || nextIn !== null || !playback) return false;
		const p = playback;
		switch (name) {
			case 'playPause':
				toggle();
				return true;
			case 'play':
				if (!p.playing) toggle();
				return true;
			case 'pause':
				p.pause();
				showOsd();
				return true;
			case 'stop':
				history.back();
				return true;
			case 'fastForward':
			case 'rewind':
				p.seekBy(name === 'fastForward' ? 30_000 : -30_000);
				showOsd();
				return true;
		}
		if (!osd) {
			if (name === 'enter' && segment) skipSegment();
			else if (name === 'enter') toggle();
			else if (name === 'left' || name === 'right') {
				p.seekBy(name === 'right' ? 10_000 : -10_000);
				showOsd();
			} else showOsd();
			return true;
		}
		// panel visible: navigation as usual, every key keeps it shown
		showOsd();
		return false;
	}

	function back(): boolean {
		if (osd && playback?.playing && !panel) {
			osd = false;
			return true;
		}
		return false; // leave the player (root layout: history back)
	}

	// ---- tracks ----

	function audioLabel(o: AudioOption): string {
		const channels = o.channels ? t(`tv.player.channels.${o.channels}`) : null;
		return [
			trackName(o),
			o.codec.toUpperCase(),
			channels && !channels.startsWith('tv.') ? channels : o.channels ? `${o.channels} ch` : null,
			o.is_commentary ? t('tv.player.commentary') : null
		]
			.filter(Boolean)
			.join(' · ');
	}

	function subtitleLabel(s: SubtitleTrack): string {
		return [trackName(s), s.is_forced ? t('player.forced') : null, s.is_sdh ? 'SDH' : null].filter(Boolean).join(' · ');
	}

	/** External subtitles (a file next to the video or downloaded) are told apart from embedded ones. */
	const isExternal = (s: SubtitleTrack) => s.id.startsWith('ext_');

	function chooseAudio(stream: number) {
		if (stream === plan.audio?.source_stream) return;
		replan({ audio: stream });
	}

	function chooseSubtitle(id: string | null) {
		const track = subtitleOptions.find((s) => s.id === id) ?? null;
		// a WebVTT file plays locally; other subtitles need a plan that delivers them
		if (!track || track.url) playback?.setSubtitle(track);
		else replan({ sub: track.id });
	}

	// ---- segments (skip intro, credits) ----

	/** Segment from the plugin that playback is currently in (but not its last second). */
	let segment = $derived.by(() => {
		const at = playback?.position ?? 0;
		return plan.segments.find((s) => at >= s.start_ms && at < s.end_ms - 1000) ?? null;
	});
	/** At the end credits with a next episode, go straight to the next episode. */
	let segmentNext = $derived(segment?.kind === 'credits' && Boolean(plan.next_item_id));
	let segmentLabel = $derived(
		!segment
			? ''
			: segmentNext
				? t('player.segment.next')
				: i18n.has(`player.segment.${segment.kind}`)
					? t(`player.segment.${segment.kind}`)
					: t('player.segment.other')
	);

	function skipSegment() {
		if (!segment) return;
		if (segmentNext) playNext();
		else playback?.seekTo(segment.end_ms);
	}

	// ---- end ----

	function ended() {
		if (plan.next_item_id) nextIn = NEXT_COUNTDOWN_S;
		else history.back();
	}

	function tickNext() {
		if (nextIn === null) return;
		if (nextIn <= 1) playNext();
		else nextIn -= 1;
	}

	function playNext() {
		nextIn = null;
		if (plan.next_item_id) void goto(watchRoute(plan.next_item_id, { t: 0 }), { replace: true });
	}

	/** `video_codec:vc1` → translated sentence when known, otherwise the raw code. */
	function reasonText(reason: string): string {
		const [code, value = ''] = reason.split(/:(.*)/s);
		const key = `player.reason.${code}`;
		return i18n.has(key) ? t(key, { value: value.toUpperCase() }) : reason;
	}
</script>

{#snippet versionButton(autofocus = false)}
	{#if versions.length > 1}
		<Button variant={autofocus ? 'primary' : 'secondary'} {autofocus} onclick={() => (panel = 'version')}><Layers />{t('tv.player.otherVersion')}</Button>
	{/if}
{/snippet}

<!-- pointer (Magic Remote): moving the cursor shows the controls -->
<main class="player" onmousemove={() => playback && !asking && showOsd()}>
	{#if plan.url}
		<!-- the attachment re-runs for a new plan (track change, next episode): new playback -->
		<div class={['video', { raised: osd && !asking && !looking }]} {@attach mount}></div>

		{#if playback && (playback.state === 'loading' || playback.state === 'buffering') && !asking && !playback.failure}
			<div class="spinner" aria-hidden="true"></div>
		{/if}

		{#if playback && osd && !looking && !asking && !playback.failure && nextIn === null}
			<div class="osd" data-focus-group>
				<header class="top">
					<h1>{item.kind === 'episode' ? (item.original_title ?? item.title) : item.title}</h1>
					{#if item.kind === 'episode'}<p>{heading}</p>{/if}
				</header>
				<div class="bottom">
					<SeekBar
						position={playback.position}
						duration={playback.duration}
						target={playback.seekTarget}
						autofocus
						onseek={(delta) => {
							playback?.seekBy(delta);
							showOsd();
						}}
					/>
					<div class="buttons">
						<button class="control" aria-label={playback.playing ? t('player.pause') : t('player.play')} onclick={toggle} {@attach focusable()}>
							{#if playback.playing}<PauseIcon />{:else}<Play />{/if}
						</button>
						<button class="control" aria-label={t('player.back10')} onclick={() => playback?.seekBy(-10_000)} {@attach focusable()}><Rewind /></button>
						<button class="control" aria-label={t('player.forward10')} onclick={() => playback?.seekBy(10_000)} {@attach focusable()}><FastForward /></button>
						<span class="spacer"></span>
						{#if audioOptions.length > 1}
							<Button onclick={() => (panel = 'audio')}><AudioLines />{t('tv.player.audio')}</Button>
						{/if}
						{#if versions.length > 1}
							<Button onclick={() => (panel = 'version')}><Layers />{currentVersion ? versionName(currentVersion) : t('player.version')}</Button>
						{/if}
						{#if subtitleOptions.length + pictureSubtitles.length > 0}
							<Button onclick={() => (panel = 'subtitles')}><Captions />{playback.subtitle ? subtitleLabel(playback.subtitle) : t('player.subtitles')}</Button>
						{/if}
						{#if segment}
							<Button variant="primary" onclick={skipSegment}><SkipForward />{segmentLabel}</Button>
						{/if}
						{#if plan.next_item_id && !segmentNext}
							<Button onclick={playNext}><SkipForward />{t('player.nextEpisode')}</Button>
						{/if}
					</div>
				</div>
			</div>
		{/if}

		{#if playback && segment && !osd && !asking && !playback.failure && nextIn === null}
			<!-- OK skips (the panel is hidden, arrows still seek) -->
			<div class="skip" aria-live="polite"><SkipForward />{segmentLabel}<span class="skip-key">OK</span></div>
		{/if}

		{#if playback?.failure}
			<div class="message">
				<CircleAlert />
				<h2>{t('player.failed')}</h2>
				<p>{playback.failure}</p>
				<div class="actions">
					<Button variant="primary" autofocus onclick={() => replan({})}>
						{playback.position > 5000 ? t('player.continueFrom', { time: formatClock(playback.position) }) : t('player.tryAgain')}
					</Button>
					{@render versionButton()}
					<Button onclick={() => history.back()}><ArrowLeft />{t('common.back')}</Button>
				</div>
			</div>
		{/if}

		{#if nextIn !== null}
			<div class="next">
				<p class="next-label">{t('player.nextIn', { seconds: nextIn })}</p>
				<div class="actions">
					<Button variant="primary" autofocus onclick={playNext}><SkipForward />{t('tv.player.playNext')}</Button>
					<Button
						onclick={() => {
							nextIn = null;
							history.back();
						}}>{t('player.cancel')}</Button
					>
				</div>
			</div>
		{/if}
	{:else}
		<div class="message">
			<CircleAlert />
			<h2>{plan.method === 'unsupported' ? t('player.unsupported') : t('player.needsConversion')}</h2>
			<p>{plan.method === 'unsupported' ? t('player.unsupportedHint') : t('player.needsConversionHint')}</p>
			{#if plan.reasons.length}
				<ul>
					{#each plan.reasons as reason (reason)}<li>{reasonText(reason)}</li>{/each}
				</ul>
			{/if}
			<div class="actions">
				{@render versionButton(true)}
				<Button variant="primary" autofocus={versions.length <= 1} onclick={() => history.back()}><ArrowLeft />{t('common.back')}</Button>
			</div>
			{#if versionError}<p class="error">{versionError}</p>{/if}
		</div>
	{/if}
</main>

{#if asking}
	<Dialog title={heading} onclose={() => history.back()}>
		{#snippet actions()}
			<Button variant="primary" autofocus onclick={() => begin(false)}>{t('player.resumeFrom', { time: formatClock(plan.resume_ms) })}</Button>
			<Button onclick={() => begin(true)}>{t('player.fromStart')}</Button>
		{/snippet}
	</Dialog>
{/if}

{#if panel === 'audio'}
	<ChoicePanel
		title={t('tv.player.audio')}
		options={audioOptions.map((o) => ({ value: o.stream, label: audioLabel(o) }))}
		selected={plan.audio?.source_stream ?? -1}
		onselect={chooseAudio}
		onclose={() => {
			panel = null;
			showOsd();
		}}
	/>
{:else if panel === 'subtitles'}
	<ChoicePanel
		title={t('player.subtitles')}
		options={[
			{ value: null as string | null, label: t('player.subtitlesOff') },
			...subtitleOptions.map((s) => ({ value: s.id as string | null, label: subtitleLabel(s), hint: isExternal(s) ? t('tv.player.externalSubtitles') : null })),
			...pictureSubtitles.map((s) => ({ value: s.id as string | null, label: subtitleLabel(s), hint: t('tv.player.imageSubtitles'), disabled: true }))
		]}
		selected={playback?.subtitle?.id ?? null}
		onselect={chooseSubtitle}
		onclose={() => {
			panel = null;
			showOsd();
		}}
	>
		{#snippet footer()}
			<Button onclick={() => (panel = 'look')}><Palette />{t('tracks.lookTitle')}</Button>
		{/snippet}
	</ChoicePanel>
{:else if panel === 'look'}
	<SidePanel
		title={t('tracks.lookTitle')}
		clear
		onclose={() => {
			panel = null;
			showOsd();
		}}
	>
		<SubtitleLook compact />
	</SidePanel>
{:else if panel === 'version'}
	<VersionPanel
		itemId={item.id}
		versions={item.versions}
		selected={item.preferred_version_id ?? null}
		onchosen={(file) => replan({ file, audio: null, sub: null })}
		onerror={(message) => (versionError = message)}
		onclose={() => {
			panel = null;
			if (plan.url && !playback?.failure) showOsd();
		}}
	/>
{/if}

<style>
	.player {
		position: fixed;
		top: 0;
		left: 0;
		width: 1920px;
		height: 1080px;
		background: #000;
		overflow: hidden;
	}
	.video {
		position: absolute;
		top: 0;
		left: 0;
		width: 100%;
		height: 100%;
	}
	/* subtitles (SubtitleRenderer box) above the control panel while it is shown */
	.video.raised > :global(div[aria-live]) {
		bottom: 30% !important;
	}
	.spinner {
		position: absolute;
		top: 50%;
		left: 50%;
		width: 88px;
		height: 88px;
		margin: -44px 0 0 -44px;
		border-radius: 50%;
		border: 8px solid rgba(255, 255, 255, 0.2);
		border-top-color: var(--color-accent);
		animation: spin 0.8s linear infinite;
	}
	@keyframes spin {
		to {
			transform: rotate(360deg);
		}
	}
	.osd {
		position: absolute;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		z-index: 10;
		display: flex;
		flex-direction: column;
		justify-content: space-between;
		background:
			linear-gradient(180deg, rgba(0, 0, 0, 0.75) 0%, rgba(0, 0, 0, 0) 25%),
			linear-gradient(0deg, rgba(0, 0, 0, 0.85) 0%, rgba(0, 0, 0, 0) 40%);
		animation: fade 200ms ease-out;
	}
	@keyframes fade {
		from {
			opacity: 0;
		}
	}
	.top {
		padding: var(--safe-y) var(--safe-x) 0;
	}
	.top h1 {
		font-size: 48px;
		font-weight: 800;
	}
	.top p {
		color: var(--color-muted);
		margin-top: 4px;
	}
	.bottom {
		padding: 0 var(--safe-x) var(--safe-y);
	}
	.buttons {
		display: flex;
		align-items: center;
		margin-top: 16px;
	}
	.buttons > :global(*) {
		margin-right: 20px;
	}
	.spacer {
		flex: 1;
	}
	.control {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 84px;
		height: 84px;
		border-radius: 50%;
		background: rgba(255, 255, 255, 0.12);
		transition:
			transform var(--speed),
			background-color var(--speed);
	}
	.control :global(svg) {
		width: 40px;
		height: 40px;
	}
	.control:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
		transform: scale(1.1);
	}
	.message,
	.next {
		position: absolute;
		z-index: 20;
	}
	.message {
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		padding: 0 300px;
		text-align: center;
		background: rgba(7, 7, 11, 0.9);
	}
	.message > :global(svg) {
		width: 80px;
		height: 80px;
		color: var(--color-danger);
		margin-bottom: 24px;
	}
	.message h2 {
		font-size: 48px;
		font-weight: 800;
		margin-bottom: 16px;
	}
	.message p {
		color: var(--color-muted);
	}
	.message ul {
		margin: 24px 0 0;
		padding: 24px 40px;
		border-radius: var(--radius);
		background: var(--color-surface-2);
		text-align: left;
		color: var(--color-muted);
	}
	.actions {
		display: flex;
		margin-top: 40px;
	}
	.message .error {
		margin-top: 24px;
		color: var(--color-danger);
	}
	.actions > :global(*) {
		margin: 0 12px;
	}
	.skip {
		position: absolute;
		z-index: 20;
		right: var(--safe-x);
		bottom: var(--safe-y);
		display: flex;
		align-items: center;
		padding: 20px 32px;
		border-radius: 16px;
		background: rgba(16, 16, 23, 0.9);
		border: 2px solid var(--color-accent);
		font-size: 30px;
		font-weight: 700;
	}
	.skip :global(svg) {
		width: 32px;
		height: 32px;
		margin-right: 16px;
	}
	.skip-key {
		margin-left: 20px;
		padding: 4px 12px;
		border-radius: 8px;
		background: var(--color-accent);
		color: var(--color-accent-ink);
		font-size: 22px;
	}
	.next {
		right: var(--safe-x);
		bottom: var(--safe-y);
		padding: 40px 48px;
		border-radius: 24px;
		background: rgba(16, 16, 23, 0.95);
		border: 2px solid var(--color-line);
	}
	.next-label {
		font-size: 36px;
		font-weight: 700;
	}
	.next .actions {
		margin-top: 24px;
	}
	.next .actions > :global(*) {
		margin: 0 24px 0 0;
	}
</style>
