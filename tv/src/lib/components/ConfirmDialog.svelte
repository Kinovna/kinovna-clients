<script lang="ts">
	// Yes/no question in the app dialog: Cancel is focused first (a stray OK must not confirm
	// anything), Back and Cancel close it, the confirm button runs `onconfirm`.
	import { t } from '@kinovna/core';
	import Button from './Button.svelte';
	import Dialog from './Dialog.svelte';

	interface Props {
		title: string;
		/** Explanation under the title. */
		message?: string;
		confirmLabel: string;
		/** Defaults to the common Cancel. */
		cancelLabel?: string;
		onconfirm: () => void;
		onclose: () => void;
	}

	let { title, message, confirmLabel, cancelLabel, onconfirm, onclose }: Props = $props();
</script>

{#snippet body()}<p>{message}</p>{/snippet}

<Dialog {title} {onclose} children={message ? body : undefined}>
	{#snippet actions()}
		<Button onclick={onclose} autofocus>{cancelLabel ?? t('common.cancel')}</Button>
		<Button variant="primary" onclick={onconfirm}>{confirmLabel}</Button>
	{/snippet}
</Dialog>
