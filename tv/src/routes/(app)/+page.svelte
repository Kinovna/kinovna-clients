<script lang="ts">
	// Home: hero with the focused title on top, its backdrop behind, server blocks below.
	import Backdrop from '#lib/components/Backdrop.svelte';
	import Hero from '#lib/components/Hero.svelte';
	import HomeBlockView from '#lib/components/HomeBlockView.svelte';
	import Page from '#lib/components/Page.svelte';
	import { spotlight } from '#lib/items.svelte.ts';
	import { t } from '@kinovna/core';

	let { data } = $props();

	/** Before anything is focused: the first title of the first block. */
	let first = $derived.by(() => {
		for (const block of data.blocks) {
			const id = 'items' in block ? block.items[0]?.item_id : 'item_id' in block ? block.item_id : null;
			if (id && data.items[id]) return data.items[id];
		}
		return null;
	});
	let shown = $derived(spotlight.item && spotlight.item.id in data.items ? spotlight.item : first);
</script>

<Backdrop image={shown?.images.backdrop} blurred={shown?.locked} />
<Hero item={shown} />

<Page top={470}>
	{#each data.blocks as block (block.id)}
		<HomeBlockView {block} items={data.items} />
	{:else}
		<div class="empty">
			<h2>{t('home.emptyTitle')}</h2>
			<p>{t('home.emptyHint')}</p>
		</div>
	{/each}
</Page>

<style>
	.empty {
		margin-left: var(--content-x);
		color: var(--color-muted);
	}
	.empty h2 {
		color: var(--color-text);
		font-size: 40px;
		margin-bottom: 12px;
	}
</style>
