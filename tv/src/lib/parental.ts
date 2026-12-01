// Parental lock on the TV: unlocking a locked title with the account PIN (the dialog is
// <PinDialog> in the root layout).

import { unlockWithPin as unlock } from '@kinovna/ui/pin';
import { app } from './app.svelte';

/** Asks for the account PIN and unlocks the title. Resolves to `false` when cancelled. */
export function unlockWithPin(itemId: string): Promise<boolean> {
	return unlock(app.session.client, itemId);
}
