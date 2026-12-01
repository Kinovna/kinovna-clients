import { app } from '#lib/app.svelte.ts';
import { loadChildren, type Summary } from '#lib/items.svelte.ts';
import { pickSeason, unwrap } from '@kinovna/core';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params }) => {
	const client = app.session.client;
	const path = { params: { path: { id: params.id } } };
	const [item, actions] = await Promise.all([
		unwrap(client.GET('/api/v1/items/{id}', path)),
		// plugin actions are optional: an unavailable extension must not break the page; the TV
		// offers only actions without input
		unwrap(client.GET('/api/v1/items/{id}/actions', path))
			.then((all) => all.filter((a) => !a.input_schema))
			.catch(() => [])
	]);
	let seasons: Summary[] = [];
	let season: Summary | null = null;
	let episodes: Summary[] = [];
	if (item.kind === 'series') {
		seasons = await loadChildren(item.id);
		season = pickSeason(seasons);
		if (season) episodes = await loadChildren(season.id);
	} else if (item.kind === 'season') {
		episodes = await loadChildren(item.id);
	}
	return { item, actions, seasons, season, episodes };
};
