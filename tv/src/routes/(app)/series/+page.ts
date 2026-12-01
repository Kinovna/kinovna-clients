import { loadItems, savedSort } from '#lib/items.svelte.ts';
import type { PageLoad } from './$types';

export const load: PageLoad = async () => {
	const sort = savedSort();
	return { sort, first: await loadItems({ kind: 'series', ...sort }) };
};
