import { app } from '#lib/app.svelte.ts';
import { unwrap } from '@kinovna/core';
import type { PageLoad } from './$types';

/** The user's lists (own and shared) with their titles; empty lists are left out. */
export const load: PageLoad = async () => {
	const client = app.session.client;
	const lists = await unwrap(client.GET('/api/v1/me/lists'));
	const details = await Promise.all(
		lists
			.filter((l) => l.item_count > 0)
			.map((l) => unwrap(client.GET('/api/v1/lists/{id}', { params: { path: { id: l.id } } })))
	);
	return { lists: details.filter((d) => d.items.length > 0) };
};
