<script lang="ts">
	// Choice of the version „Play“ uses, remembered for the user (for a series all episodes).
	// Used in the title detail and in the player.
	import { app } from '../app.svelte';
	import { choosePreferredVersion, errorMessage, t, versionOptions, type Schemas } from '@kinovna/core';
	import ChoicePanel from './ChoicePanel.svelte';

	interface Props {
		itemId: string;
		versions: Schemas['VersionDto'][];
		/** Remembered version (`ItemDto.preferred_version_id`), `null` = automatic. */
		selected: string | null;
		/** After the choice was saved (reload the detail, restart playback…). */
		onchosen: (fileId: string | null) => void;
		onerror: (message: string) => void;
		onclose: () => void;
	}

	let { itemId, versions, selected, onchosen, onerror, onclose }: Props = $props();

	async function choose(fileId: string | null) {
		if (fileId === selected) return;
		try {
			await choosePreferredVersion(app.session.client, itemId, fileId);
			onchosen(fileId);
		} catch (e) {
			onerror(errorMessage(e));
		}
	}
</script>

<ChoicePanel title={t('player.version')} options={versionOptions(versions)} {selected} onselect={choose} {onclose} />
