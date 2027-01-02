import { app } from './app.svelte';
import { unwrap, type Schemas } from '@kinovna/core';

/** Library sections of the signed-in user (side menu and section screens). */
class Sections {
	list = $state.raw<Schemas['SectionDto'][]>([]);

	/** Reloads; a server without sections (older version) keeps the list empty. */
	async refresh(): Promise<void> {
		try {
			this.list = await unwrap(app.session.client.GET('/api/v1/sections'));
		} catch {
			this.list = [];
		}
	}
}

export const sections = new Sections();
