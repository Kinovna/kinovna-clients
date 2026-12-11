import { systemLanguage } from '#lib/i18n.ts';
import { app, route, routePath } from '#lib/app.svelte.ts';
import { ensureSubtitleStyle } from '#lib/subtitle-style.svelte.ts';
import { loadProfiles, setLocale } from '@kinovna/core';
import { error, redirect } from '@sveltejs/kit';
import type { LayoutLoad } from './$types';

// Packaged SPA with hash routing: everything renders on the TV (SSR is off by the router
// type), the server only provides the API.

/** "Who's watching?" is asked once per app launch. */
let profileAsked = false;

/** Guards every navigation: server chosen → server reachable → signed in. */
export const load: LayoutLoad = async ({ url }) => {
	const path = routePath(url);
	if (!app.server) {
		if (path !== '/connect') redirect(307, route('/connect'));
		return {};
	}
	if (path === '/connect') return {};
	try {
		await app.session.init();
		if (app.imageWidths.length === 0) await app.connect(app.server);
	} catch {
		// the error page is the "server is not reachable" screen with automatic reconnect
		error(503, 'offline');
	}
	const session = app.session;
	if (session.needsSetup) redirect(307, route('/connect'));
	if (!session.user) {
		// before sign-in: the TV language, else the server default
		setLocale(systemLanguage() ?? session.defaultLanguage);
		if (path !== '/pair') redirect(307, route('/pair'));
	} else {
		// the user's subtitle look for the player (once per user)
		ensureSubtitleStyle();
		if (path === '/pair') redirect(307, route('/'));
		// app launch of an account with more profiles: first "Who's watching?" (as after pairing)
		if (!profileAsked) {
			profileAsked = true;
			const profiles = path === '/profiles' ? null : await loadProfiles(session.client).catch(() => null);
			if (profiles && profiles.profiles.length > 1) redirect(307, route('/profiles?start'));
		}
	}
	return {};
};
