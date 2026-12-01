// The user's look of text subtitles (`/me/subtitle-style`, the same in every app). The player's
// subtitle renderer uses it at once, the server gets it shortly after the last change. A new
// session (another server) gets its own store.

import { app } from './app.svelte';
import { DEFAULT_SUBTITLE_LOOK, SubtitleStyleStore, type Session } from '@kinovna/core';
import { setSubtitleAppearance } from '@kinovna/player';

function create(session: Session): SubtitleStyleStore {
	setSubtitleAppearance(DEFAULT_SUBTITLE_LOOK);
	return new SubtitleStyleStore(session, { apply: setSubtitleAppearance });
}

let session = app.session;
let store = $state.raw(create(session));
/** User whose look was loaded (`session` + user id). */
let loaded: string | null = null;

/** The store of the current session. */
export function subtitleStyle(): SubtitleStyleStore {
	return store;
}

/** Loads the look once per signed-in user (call after sign-in, e.g. from the root loader). */
export function ensureSubtitleStyle() {
	if (session !== app.session) {
		session = app.session;
		store = create(session);
		loaded = null;
	}
	const user = session.user?.id ?? null;
	if (!user || loaded === user) return;
	loaded = user;
	void store.load();
}
