<script lang="ts">
	// One list as a grid of posters.
	import Page from '#lib/components/Page.svelte';
	import PosterGrid from '#lib/components/PosterGrid.svelte';
	import { listName, t } from '@kinovna/core';

	let { data } = $props();

	let list = $derived(data.detail.list);
</script>

<Page>
	<header data-scroll-anchor>
		<h1>{listName(list)}</h1>
		<p>{[list.own ? null : t('lists.by', { owner: list.owner }), t('lists.count', { count: data.detail.items.length })].filter(Boolean).join(' · ')}</p>
	</header>
	<PosterGrid items={data.detail.items} keyPrefix="list" />
</Page>

<style>
	header {
		padding: 24px var(--content-x) 8px;
	}
	h1 {
		font-size: 56px;
		font-weight: 800;
	}
	p {
		color: var(--color-muted);
	}
</style>
