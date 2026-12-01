<script lang="ts">
	// Ordered list of languages (ISO 639-2), the first one wins. Each language is a button: OK
	// opens a dialog to move it up or remove it; "Add language" opens a side panel with the rest.
	import { LANGUAGE_CODES, languageName, t } from '@kinovna/core';
	import { ArrowUp, Plus, Trash2 } from '@lucide/svelte';
	import { focus } from '../focus/engine';
	import Button from './Button.svelte';
	import ChoicePanel from './ChoicePanel.svelte';
	import Dialog from './Dialog.svelte';
	import Field from './Field.svelte';

	interface Props {
		label: string;
		hint?: string;
		/** Shown instead of the list when it is empty. */
		emptyLabel: string;
		value?: string[];
	}

	let { label, hint, emptyLabel, value = $bindable([]) }: Props = $props();

	/** The server keeps up to 8 languages per list. */
	const MAX = 8;

	/** Row of the language buttons (focus target after a removal). */
	let row: HTMLElement | null = null;
	let adding = $state(false);
	/** Index of the language whose dialog is open. */
	let editing = $state<number | null>(null);
	let available = $derived(LANGUAGE_CODES.filter((code) => !value.includes(code)));
	let editedName = $derived(editing === null ? '' : languageName(value[editing]));

	function add(code: string) {
		if (!value.includes(code)) value = [...value, code];
	}

	/** Moves the language one place up (higher priority); its button keeps the focus. */
	function promote(index: number) {
		editing = null;
		if (index === 0) return;
		const next = [...value];
		[next[index - 1], next[index]] = [next[index], next[index - 1]];
		value = next;
	}

	/** Removes the language; the focus goes to its neighbour (the dialog would put it at the top). */
	function remove(index: number) {
		editing = null;
		value = value.filter((_, i) => i !== index);
		requestAnimationFrame(() => {
			const buttons = row?.querySelectorAll<HTMLElement>('[data-focusable]');
			const target = buttons?.[Math.min(index, buttons.length - 1)];
			if (target) focus(target);
		});
	}
</script>

<Field {label} {hint}>
	<div
		class="row"
		data-focus-group
		{@attach (node) => {
			row = node;
			return () => (row = null);
		}}
	>
		{#each value as code, index (code)}
			<Button onclick={() => (editing = index)}><span class="order">{index + 1}.</span>{languageName(code)}</Button>
		{:else}
			<span class="empty">{emptyLabel}</span>
		{/each}
		{#if available.length > 0 && value.length < MAX}
			<Button variant="ghost" onclick={() => (adding = true)}><Plus />{t('tracks.add')}</Button>
		{/if}
	</div>
</Field>

{#if adding}
	<ChoicePanel
		title={label}
		options={available.map((code) => ({ value: code, label: languageName(code) }))}
		onselect={add}
		onclose={() => (adding = false)}
	/>
{/if}

{#if editing !== null}
	{@const index = editing}
	<Dialog title={editedName} onclose={() => (editing = null)}>
		{#snippet actions()}
			<Button onclick={() => (editing = null)}>{t('common.cancel')}</Button>
			{#if index > 0}
				<Button autofocus onclick={() => promote(index)}><ArrowUp />{t('tracks.promote', { language: editedName })}</Button>
			{/if}
			<Button variant="primary" autofocus={index === 0} onclick={() => remove(index)}><Trash2 />{t('tracks.remove', { language: editedName })}</Button>
		{/snippet}
	</Dialog>
{/if}

<style>
	.row {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		margin-bottom: -16px;
	}
	.row > :global(*) {
		margin: 0 20px 16px 0;
	}
	.order {
		margin-right: 12px;
		opacity: 0.6;
	}
	.empty {
		color: var(--color-muted);
	}
</style>
