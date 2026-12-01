import { app } from '#lib/app.svelte.ts';
import { unwrap } from '@kinovna/core';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params }) => ({
	detail: await unwrap(app.session.client.GET('/api/v1/lists/{id}', { params: { path: { id: params.id } } }))
});
