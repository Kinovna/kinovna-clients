import { app, route, routeQuery } from '#lib/app.svelte.ts';
import { unlockWithPin } from '#lib/parental.ts';
import { ensureCapabilities } from '#lib/player/capabilities.ts';
import { isPinRequired, unwrap } from '@kinovna/core';
import { redirect } from '@sveltejs/kit';
import type { PageLoad } from './$types';

function int(value: string | null): number | null {
	const n = value === null ? NaN : Number(value);
	return Number.isInteger(n) ? n : null;
}

/** `?file=` version, `?audio=` stream index, `?sub=` track ref or `off`, `?t=` start in ms. */
export const load: PageLoad = async ({ params, url, parent }) => {
	await parent();
	await ensureCapabilities();
	const q = routeQuery(url);
	const client = app.session.client;
	const planFor = () =>
		unwrap(
			client.POST('/api/v1/playback/plan', {
				body: {
					media_item_id: params.id,
					media_file_id: q.get('file'),
					audio_stream: int(q.get('audio')),
					subtitle: q.get('sub'),
					start_ms: int(q.get('t'))
				}
			})
		);
	/** Playback plan; a title locked by the parental lock is unlocked with the PIN first. */
	async function playable() {
		try {
			return await planFor();
		} catch (e) {
			if (!isPinRequired(e)) throw e;
			// PIN cancelled: back to the title detail
			if (!(await unlockWithPin(params.id))) redirect(303, route(`/items/${params.id}`));
			return planFor();
		}
	}
	const [item, plan] = await Promise.all([unwrap(client.GET('/api/v1/items/{id}', { params: { path: { id: params.id } } })), playable()]);
	// the packaged app has no server origin: stream, HLS and subtitle URLs must be absolute
	const absolute = (url: string | null | undefined) => (url ? app.url(url) : url);
	const resolved = {
		...plan,
		url: absolute(plan.url),
		download_url: absolute(plan.download_url),
		subtitles: plan.subtitles.map((s) => ({ ...s, url: absolute(s.url) }))
	};
	// an explicit start (track change, retry, next episode) skips the "continue?" question
	return { item, plan: resolved, explicitStart: q.has('t') };
};
