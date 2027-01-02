import { routeQuery } from '#lib/app.svelte.ts';
import { LIBRARY_SORTS, loadItems, savedSort } from '#lib/items.svelte.ts';
import { defaultDescending } from '@kinovna/core';
import type { PageLoad } from './$types';

const KINDS = ['movie', 'series'] as const;

/** `?kind=movie|series` and `?sort=title|year|added|rating` (e.g. the home "Show all" links). */
export const load: PageLoad = async ({ url }) => {
	const q = routeQuery(url);
	const kind = KINDS.find((k) => k === q.get('kind'));
	// a sort in the URL (home "Show all") in its default direction, otherwise the remembered one
	const linked = LIBRARY_SORTS.find((s) => s === q.get('sort'));
	const section = q.get('section') ?? undefined;
	const { sort, descending } = linked ? { sort: linked, descending: defaultDescending(linked) } : savedSort();
	return { kind, section, sort, descending, first: await loadItems({ kind, section, sort, descending }) };
};
