import { app } from '#lib/app.svelte.ts';
import { knownBlocks, unwrap } from '@kinovna/core';
import type { PageLoad } from './$types';

export const load: PageLoad = async () => {
	const home = await unwrap(app.session.client.GET('/api/v1/home'));
	return { blocks: knownBlocks(home.blocks), items: home.items };
};
