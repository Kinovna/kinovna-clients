import { app } from '#lib/app.svelte.ts';
import { unwrap } from '@kinovna/core';
import type { PageLoad } from './$types';

export const load: PageLoad = async ({ params }) => ({
	person: await unwrap(app.session.client.GET('/api/v1/people/{id}', { params: { path: { id: params.id } } }))
});
