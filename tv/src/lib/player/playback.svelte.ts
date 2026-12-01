// One playback on the TV: picks the adapter for the plan (direct <video> or HLS), reports the
// progress to the server and exposes the state the player UI shows.

import { app } from '../app.svelte';
import { t } from '@kinovna/core';
import {
	HlsAdapter,
	TV_BUFFER,
	VideoAdapter,
	WatchReporter,
	type PlaybackPlan,
	type PlayerAdapter,
	type PlayerState,
	type SubtitleTrack
} from '@kinovna/player';

/** Repeated seek keys add up; the jump happens once they stop for this long. */
const SEEK_SETTLE_MS = 700;
/**
 * The server ends an idle HLS session after `hls.session_idle_timeout_seconds` (120 s by default);
 * after a longer pause playback continues from a new plan instead of buffering forever.
 */
export const HLS_IDLE_MS = 100_000;
/**
 * `ended` this far before the end of the title is a broken stream (e.g. an HLS playlist that
 * stopped growing), not the end: the player offers to continue instead of leaving.
 */
const EARLY_END_MS = 60_000;

export class Playback {
	state = $state<PlayerState>('loading');
	/** Absolute media position in ms. */
	position = $state(0);
	duration = $state(0);
	failure = $state<string | null>(null);
	/** Where pending seek keys lead (shown on the bar until the jump happens). */
	seekTarget = $state<number | null>(null);
	subtitle = $state.raw<SubtitleTrack | null>(null);
	readonly itemId: string;
	readonly plan: PlaybackPlan;
	#adapter: PlayerAdapter | null = null;
	#reporter: WatchReporter | null = null;
	#off: (() => void)[] = [];
	#seekTimer: ReturnType<typeof setTimeout> | undefined;
	#pausedAt = 0;
	#onEnded: () => void;

	constructor(itemId: string, plan: PlaybackPlan, onEnded: () => void) {
		this.itemId = itemId;
		this.plan = plan;
		this.#onEnded = onEnded;
		this.position = plan.resume_ms;
		this.duration = plan.duration_ms ?? 0;
	}

	get isHls(): boolean {
		return this.plan.method !== 'direct';
	}

	get playing(): boolean {
		return this.state === 'playing';
	}

	/** Paused HLS long enough that the server session is gone. */
	get stale(): boolean {
		return this.isHls && this.#pausedAt > 0 && Date.now() - this.#pausedAt > HLS_IDLE_MS;
	}

	/** Creates the adapter in `container` and starts at `startMs`. */
	start(container: HTMLElement, startMs: number, poster?: string) {
		const adapter = this.isHls ? new HlsAdapter(container, { poster, buffer: TV_BUFFER }) : new VideoAdapter(container, { poster });
		const reporter = new WatchReporter(app.session, this.itemId, this.plan, adapter);
		this.#adapter = adapter;
		this.#reporter = reporter;
		this.#off = [
			adapter.on('state', (state) => {
				this.state = state;
				this.#pausedAt = state === 'paused' ? Date.now() : 0;
				reporter.state(state);
			}),
			adapter.on('time', (e) => {
				this.position = e.positionMs;
				if (e.durationMs > 0) this.duration = e.durationMs;
				reporter.time(e.positionMs, e.durationMs);
			}),
			adapter.on('ended', () => {
				if (this.duration > 0 && this.position < this.duration - EARLY_END_MS) {
					this.failure = t('tv.player.endedEarly');
					return;
				}
				reporter.stop(true);
				this.#onEnded();
			}),
			adapter.on('error', (e) => (this.failure = e.message)),
			adapter.on('tracks', () => (this.subtitle = adapter.subtitle()))
		];
		adapter.load(this.plan, startMs).catch((e) => {
			this.failure = e instanceof Error ? e.message : String(e);
		});
	}

	play() {
		this.#adapter?.play();
	}

	pause() {
		this.#adapter?.pause();
	}

	toggle() {
		if (this.playing) this.pause();
		else this.play();
	}

	/** Adds `deltaMs` to the pending seek; the jump happens when the keys settle. */
	seekBy(deltaMs: number) {
		const from = this.seekTarget ?? this.position;
		const end = this.duration > 0 ? this.duration - 1000 : Infinity;
		this.seekTarget = Math.max(0, Math.min(end, from + deltaMs));
		clearTimeout(this.#seekTimer);
		this.#seekTimer = setTimeout(() => {
			const target = this.seekTarget;
			this.seekTarget = null;
			if (target !== null) void this.#adapter?.seek(target).catch((e) => (this.failure = String(e)));
		}, SEEK_SETTLE_MS);
	}

	/** Jump to a position in media time right away (skipping the intro, credits). */
	seekTo(ms: number) {
		clearTimeout(this.#seekTimer);
		this.seekTarget = null;
		const end = this.duration > 0 ? this.duration - 1000 : Infinity;
		void this.#adapter?.seek(Math.max(0, Math.min(end, ms))).catch((e) => (this.failure = String(e)));
	}

	setSubtitle(track: SubtitleTrack | null) {
		this.#adapter?.setSubtitle(track);
	}

	/** Ends playback: reports the stop, removes the video, ends the HLS session. */
	destroy() {
		clearTimeout(this.#seekTimer);
		this.#reporter?.stop();
		for (const off of this.#off) off();
		void this.#adapter?.destroy();
		this.#adapter = null;
	}
}
