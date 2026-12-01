<script lang="ts">
	// Custom lists of a title: OK adds it to a list or removes it, a new list can be created
	// (with the title in it). Favorites and watchlist have their own buttons in the detail.
	import { app } from '../app.svelte';
	import { errorMessage, PERMISSIONS, t, unwrap, type Schemas } from '@kinovna/core';
	import { Plus } from '@lucide/svelte';
	import { SvelteSet } from 'svelte/reactivity';
	import Button from './Button.svelte';
	import ChoicePanel from './ChoicePanel.svelte';
	import TextField from './TextField.svelte';

	interface Props {
		itemId: string;
		/** Lists the title is in (`UserDataDto.lists`). */
		memberOf: string[];
		/** After a change (refresh the detail). */
		onchange: () => void;
		onclose: () => void;
	}

	let { itemId, memberOf, onchange, onclose }: Props = $props();

	let lists = $state.raw<Schemas['ListDto'][] | null>(null);
	let busy = $state<string | null>(null);
	let error = $state<string | null>(null);
	let name = $state('');
	// svelte-ignore state_referenced_locally
	const selected = new SvelteSet(memberOf);

	/** Own custom lists and the ones shared with the user for editing. */
	let editable = $derived((lists ?? []).filter((l) => l.can_edit && l.kind === 'custom'));
	let options = $derived(
		editable.map((l) => ({ value: l.id, label: l.name, hint: l.own ? null : t('lists.by', { owner: l.owner }) }))
	);

	// the panel opens once the lists are here, so the focus starts on the first one
	unwrap(app.session.client.GET('/api/v1/me/lists'))
		.then((all) => (lists = all))
		.catch((e) => {
			lists = [];
			error = errorMessage(e);
		});

	async function run(key: string, action: () => Promise<void>) {
		busy = key;
		error = null;
		try {
			await action();
			onchange();
		} catch (e) {
			error = errorMessage(e);
		} finally {
			busy = null;
		}
	}

	function toggle(listId: string) {
		const path = { params: { path: { id: listId, item_id: itemId } } };
		void run(listId, async () => {
			if (selected.has(listId)) {
				await unwrap(app.session.client.DELETE('/api/v1/lists/{id}/items/{item_id}', path));
				selected.delete(listId);
			} else {
				await unwrap(app.session.client.PUT('/api/v1/lists/{id}/items/{item_id}', path));
				selected.add(listId);
			}
		});
	}

	function create() {
		const trimmed = name.trim();
		if (!trimmed || busy) return;
		void run('new', async () => {
			const list = await unwrap(app.session.client.POST('/api/v1/me/lists', { body: { name: trimmed } }));
			await unwrap(app.session.client.PUT('/api/v1/lists/{id}/items/{item_id}', { params: { path: { id: list.id, item_id: itemId } } }));
			lists = [...(lists ?? []), { ...list, item_count: 1 }];
			selected.add(list.id);
			name = '';
		});
	}
</script>

{#snippet footer()}
	<div>
		{#if error}<p class="error">{error}</p>{:else if editable.length === 0}<p class="empty">{t('lists.noCustom')}</p>{/if}
		{#if app.session.can(PERMISSIONS.listsCreate)}
			<TextField label={t('lists.newList')} bind:value={name} onsubmit={create} />
			<div class="create">
				<Button onclick={create}><Plus />{t('lists.create')}</Button>
			</div>
		{/if}
	</div>
{/snippet}

{#if lists}
	<ChoicePanel title={t('lists.addTo')} {options} multiple={(id) => selected.has(id)} {busy} onselect={toggle} {footer} {onclose} />
{/if}

<style>
	.error,
	.empty {
		margin-bottom: 20px;
		font-size: 26px;
	}
	.error {
		color: var(--color-danger);
	}
	.empty {
		color: var(--color-muted);
	}
	.create {
		margin-top: 16px;
	}
</style>
