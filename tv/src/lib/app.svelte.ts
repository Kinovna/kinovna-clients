// The chosen server and the session against it. The packaged app has no origin of its own,
// so every API call, image and stream goes to the absolute server address.

import { Session, localTokenStore, unwrap } from '@kinovna/core';
import { appVersion } from '#lib/platform/index.ts';

const SERVER_KEY = 'kinovna.server';
const DEFAULT_PORT = '8096';

/**
 * "192.168.1.10" → "http://192.168.1.10:8096". Without a scheme the address is HTTP and
 * without a port the Kinovna default port is used. Returns `null` for nonsense input.
 */
export function normalizeServer(input: string): string | null {
	let text = input.trim();
	if (!text) return null;
	if (!/^https?:\/\//i.test(text)) text = `http://${text}`;
	try {
		const url = new URL(text);
		if (!url.port && !/^https?:\/\/[^/]+:\d+/i.test(text) && url.protocol === 'http:') url.port = DEFAULT_PORT;
		return url.origin;
	} catch {
		return null;
	}
}

class TvApp {
	server = $state<string | null>(globalThis.localStorage?.getItem(SERVER_KEY) ?? null);
	session = $state.raw<Session>(new Session(this.server ?? '', localTokenStore, appVersion()));
	/** Allowed thumbnail widths of `GET /images/{id}?w=` (from `/setup`). */
	imageWidths = $state.raw<number[]>([]);

	/** Checks that `server` is a Kinovna server and switches to it (signs out of the old one). */
	async connect(server: string): Promise<void> {
		const probe = new Session(server, { get: () => null, set: () => {} });
		const status = await unwrap(probe.client.GET('/api/v1/setup'));
		if (server !== this.server) {
			this.session.events.stop();
			localTokenStore.set(null);
			localStorage.setItem(SERVER_KEY, server);
			this.server = server;
			this.session = new Session(server, localTokenStore, appVersion());
		}
		this.imageWidths = status.image_widths;
	}

	/** Absolute URL of a server path (`/api/v1/images/…` in DTOs). */
	url(path: string): string {
		return new URL(path, this.server ?? location.href).href;
	}

	/** Image URL with the smallest allowed width that is at least `width` pixels. */
	image(url: string | null | undefined, width: number): string | null {
		if (!url) return null;
		const widths = this.imageWidths;
		const w = widths.find((x) => x >= width) ?? widths[widths.length - 1];
		const abs = new URL(url, this.server ?? location.href);
		if (w) abs.searchParams.set('w', String(w));
		return abs.href;
	}
}

export const app = new TvApp();

/** App route for links, `goto` and `redirect`: the hash router needs `#/…`. */
export function route(path: string): string {
	return `#${path}`;
}

/** Query of a route under the hash router (`#/watch/{id}?t=…` → `t=…`). */
export function routeQuery(url: { hash: string; search: string }): URLSearchParams {
	const at = url.hash.indexOf('?');
	return new URLSearchParams(at >= 0 ? url.hash.slice(at + 1) : url.search);
}

/** Route path of a URL under the hash router (`…/index.html#/items/1?x` → `/items/1`). */
export function routePath(url: { hash: string }): string {
	return url.hash.replace(/^#/, '').replace(/[?#].*$/, '') || '/';
}
