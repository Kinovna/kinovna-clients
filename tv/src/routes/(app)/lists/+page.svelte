<script lang="ts">
	// Lists of the user (favorites, watchlist, custom and shared ones), one row each; a long
	// list ends with a tile that opens it whole.
	import { route } from '#lib/app.svelte.ts';
	import MoreCard from '#lib/components/MoreCard.svelte';
	import Page from '#lib/components/Page.svelte';
	import PosterCard from '#lib/components/PosterCard.svelte';
	import Row from '#lib/components/Row.svelte';
	import { listName, t } from '@kinovna/core';
	import { goto } from '$app/navigation';

	let { data } = $props();

	const ROW_LIMIT = 20;

	function title(list: (typeof data.lists)[number]['list']): string {
		return list.own ? listName(list) : `${listName(list)} · ${t('lists.by', { owner: list.owner })}`;
	}
</script>

<Page>
	<h1>{t('nav.lists')}</h1>
	{#each data.lists as { list, items } (list.id)}
		<Row title={title(list)}>
			{#each items.slice(0, ROW_LIMIT) as item (item.id)}
				<PosterCard {item} focusKey="list:{list.id}:{item.id}" onselect={() => goto(route(`/items/${item.id}`))} />
			{/each}
			{#if items.length > ROW_LIMIT}
				<MoreCard
					label={t('lists.count', { count: items.length })}
					focusKey="list:{list.id}:more"
					onselect={() => goto(route(`/lists/${list.id}`))}
				/>
			{/if}
		</Row>
	{:else}
		<section class="empty" data-scroll-anchor>
			<h2>{t('lists.empty')}</h2>
			<p>{t('lists.emptyHint')}</p>
		</section>
	{/each}
</Page>

<style>
	h1 {
		margin: 24px var(--content-x) 16px;
		font-size: 56px;
		font-weight: 800;
	}
	.empty {
		padding: 40px var(--content-x);
	}
	.empty h2 {
		font-size: 40px;
		font-weight: 700;
		margin-bottom: 12px;
	}
	.empty p {
		color: var(--color-muted);
	}
</style>
