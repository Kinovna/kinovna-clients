// Pairing of the TV: shows a code, the user approves it on the web, desktop or phone, the TV
// polls until it gets its tokens.

import { ApiError, errorMessage, unwrap, type Schemas } from '@kinovna/core';
import { app } from './app.svelte';
import { deviceName, devicePlatform } from './platform/index';

const sleep = (ms: number, signal: AbortSignal) =>
	new Promise<void>((resolve) => {
		const timer = setTimeout(resolve, ms);
		signal.addEventListener('abort', () => clearTimeout(timer), { once: true });
	});

export class Pairing {
	code = $state<string | null>(null);
	/** Validity of the code in minutes (when it was issued). */
	minutes = $state(0);
	expired = $state(false);
	error = $state<string | null>(null);
	#abort: AbortController | null = null;
	#onApproved: () => void;

	constructor(onApproved: () => void) {
		this.#onApproved = onApproved;
	}

	/** Requests a new code (cancels the previous one) and polls until it is approved. */
	start() {
		this.stop();
		const abort = (this.#abort = new AbortController());
		this.code = null;
		this.expired = false;
		this.error = null;
		this.#run(abort.signal).catch((e) => {
			if (!abort.signal.aborted) this.error = errorMessage(e);
		});
	}

	stop() {
		this.#abort?.abort();
		this.#abort = null;
	}

	async #run(signal: AbortSignal) {
		const client = app.session.client;
		const start = await unwrap(
			client.POST('/api/v1/auth/pair/start', { body: { device_name: deviceName(), platform: devicePlatform() } })
		);
		if (signal.aborted) return;
		this.code = start.code;
		this.minutes = Math.max(1, Math.round(start.expires_in / 60));
		const interval = Math.max(2, start.interval) * 1000;
		while (!signal.aborted) {
			await sleep(interval, signal);
			if (signal.aborted) return;
			let result: Schemas['PairPollResponse'];
			try {
				result = await unwrap(client.POST('/api/v1/auth/pair/poll', { body: { code: start.code } }));
			} catch (e) {
				// the server decides: the code expired or ended (blocked user, removed device) →
				// a new one right away, the TV never sits on a dead code
				if (e instanceof ApiError && (e.status === 410 || e.status === 404)) {
					if (!signal.aborted) queueMicrotask(() => this.start());
					return;
				}
				// network hiccup: keep polling, the code is still valid on the server
				continue;
			}
			if (result.status === 'approved') {
				app.session.accept(result);
				this.#onApproved();
				return;
			}
		}
	}
}
