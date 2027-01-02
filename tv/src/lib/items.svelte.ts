// Library content on the TV: the focused title (hero and background), state changes of a
// title and the page loaders shared by the screens.

import { unwrap, type Schemas } from '@kinovna/core';
import { refreshAll } from '$app/navigation';
import { app, route } from './app.svelte';

export type Summary = Schemas['ItemSummaryDto'];
export type Item = Schemas['ItemDto'];

/** Title the user is looking at (focused card): drives the hero and the background. */
class Spotlight {
	item = $state.raw<Summary | Item | null>(null);
}
export const spotlight = new Spotlight();

/** Card width → thumbnail width actually requested (posters and backdrops). */
export const POSTER_WIDTH = 400;
export const LANDSCAPE_WIDTH = 800;
export const BACKDROP_WIDTH = 1920;

type Flag = 'watched' | 'favorite' | 'watchlist';

/** Marks or unmarks a title (watched, favourites, watchlist) and refreshes every screen. */
export async function setFlag(id: string, flag: Flag, on: boolean): Promise<void> {
	const client = app.session.client;
	const params = { params: { path: { id } } };
	if (flag === 'watched') {
		await unwrap(on ? client.POST('/api/v1/items/{id}/watched', params) : client.DELETE('/api/v1/items/{id}/watched', params));
	} else if (flag === 'favorite') {
		await unwrap(on ? client.PUT('/api/v1/items/{id}/favorite', params) : client.DELETE('/api/v1/items/{id}/favorite', params));
	} else {
		await unwrap(on ? client.PUT('/api/v1/items/{id}/watchlist', params) : client.DELETE('/api/v1/items/{id}/watchlist', params));
	}
	await refreshAll();
}

/**
 * Clears the progress of a started title: positions and watched marks go (for a series or
 * season, of all its episodes) and it leaves Continue watching. Same call as unmarking watched.
 */
export function clearProgress(id: string): Promise<void> {
	return setFlag(id, 'watched', false);
}

/** Sort orders of the library. */
export const LIBRARY_SORTS = ['title', 'year', 'added', 'rating'] as const;

export interface LibraryQuery {
	kind?: 'movie' | 'series';
	q?: string;
	sort: string;
	descending: boolean;
	genre?: string;
	person?: string;
	/** `2160p`, `1080p`, `720p`, `sd`. */
	resolution?: string;
	/** `dv`, `hdr10plus`, `hdr10`, `hlg`. */
	hdr?: string;
	/** ISO 639-2/B language codes. */
	audio_lang?: string;
	subtitle_lang?: string;
	year?: number;
	/** Library section. */
	section?: string;
}

/** Sort chosen last on Movies, Series or Library (kept after the app is closed). */
const SORT_KEY = 'kinovna.tv.library.sort';

export interface LibrarySort {
	sort: string;
	descending: boolean;
}

/** The remembered sort, otherwise by title A–Z. */
export function savedSort(): LibrarySort {
	try {
		const saved = JSON.parse(globalThis.localStorage?.getItem(SORT_KEY) ?? 'null');
		if (saved && LIBRARY_SORTS.some((s) => s === saved.sort) && typeof saved.descending === 'boolean') return saved;
	} catch {
		// broken value: the default
	}
	return { sort: 'title', descending: false };
}

export function saveSort(sort: LibrarySort) {
	globalThis.localStorage?.setItem(SORT_KEY, JSON.stringify({ sort: sort.sort, descending: sort.descending }));
}

const PAGE = 60;

/** One page of `GET /items`. */
export async function loadItems(query: LibraryQuery, cursor?: string | null): Promise<Schemas['ItemPage']> {
	return unwrap(
		app.session.client.GET('/api/v1/items', {
			params: {
				query: {
					section: query.section,
					kind: query.kind,
					q: query.q || undefined,
					sort: query.sort,
					order: query.descending ? 'desc' : 'asc',
					genre: query.genre,
					person: query.person,
					resolution: query.resolution,
					hdr: query.hdr,
					audio_lang: query.audio_lang,
					subtitle_lang: query.subtitle_lang,
					year: query.year,
					limit: PAGE,
					cursor: cursor ?? undefined
				}
			}
		})
	);
}

/** Seasons of a series or episodes of a season. */
export async function loadChildren(id: string): Promise<Summary[]> {
	return unwrap(app.session.client.GET('/api/v1/items/{id}/children', { params: { path: { id } } }));
}

export interface WatchOptions {
	/** Version (media file). */
	file?: string | null;
	/** Audio stream index in the file. */
	audio?: number | null;
	/** Subtitle track ref or `off`. */
	sub?: string | null;
	/** Start position in ms (skips the "continue?" question). */
	t?: number | null;
}

/** Route of the player for an item, e.g. `#/watch/{id}?t=0`. */
export function watchRoute(id: string, options: WatchOptions = {}): string {
	const query = new URLSearchParams();
	for (const [key, value] of Object.entries(options)) {
		if (value !== null && value !== undefined) query.set(key, String(key === 't' ? Math.round(Number(value)) : value));
	}
	const qs = query.toString();
	return route(`/watch/${id}${qs ? `?${qs}` : ''}`);
}
