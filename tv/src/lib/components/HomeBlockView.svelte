<script lang="ts">
	// One server-driven home block (row, grid, banner, feature, countdown, notice).
	import { app, route } from '../app.svelte';
	import { focusable } from '../focus/attach';
	import { BACKDROP_WIDTH, spotlight, type Summary } from '../items.svelte';
	import { t, type HomeBlock } from '@kinovna/core';
	import { goto } from '$app/navigation';
	import Countdown from './Countdown.svelte';
	import LandscapeCard from './LandscapeCard.svelte';
	import MoreCard from './MoreCard.svelte';
	import PosterCard from './PosterCard.svelte';
	import PosterGrid from './PosterGrid.svelte';
	import Row from './Row.svelte';

	let { block, items }: { block: HomeBlock; items: Record<string, Summary> } = $props();

	const open = (id: string) => goto(route(`/items/${id}`));

	/** Block items that exist in the dictionary (the server may drop some). */
	function present(list: { item_id: string; progress?: number; badge?: string }[]) {
		return list.flatMap((entry) => (items[entry.item_id] ? [{ ...entry, item: items[entry.item_id] }] : []));
	}
</script>

{#if block.type === 'row'}
	<Row title={block.title}>
		{#each present(block.items) as entry (entry.item_id)}
			{#if block.style === 'landscape'}
				<LandscapeCard
					item={entry.item}
					focusKey="{block.id}:{entry.item_id}"
					progress={entry.progress}
					badge={entry.badge}
					onselect={() => open(entry.item_id)}
				/>
			{:else}
				<PosterCard
					item={entry.item}
					focusKey="{block.id}:{entry.item_id}"
					progress={entry.progress}
					badge={entry.badge}
					onselect={() => open(entry.item_id)}
				/>
			{/if}
		{/each}
		{#if block.link}
			{@const link = block.link}
			<!-- "Show all": the whole collection (library from the newest, a list) -->
			<MoreCard label={t('common.showAll')} focusKey="{block.id}:more" landscape={block.style === 'landscape'} onselect={() => goto(route(link))} />
		{/if}
	</Row>
{:else if block.type === 'grid'}
	<section data-scroll-anchor><h2 class="title">{block.title}</h2></section>
	<PosterGrid items={present(block.items).map((e) => e.item)} keyPrefix={block.id} />
{:else if block.type === 'banner' || block.type === 'feature'}
	{@const item = items[block.item_id]}
	{#if item}
		<section class="banner-row" data-scroll-anchor>
			<button
				class="banner"
				data-focus-key="{block.id}:{item.id}"
				onclick={() => open(item.id)}
				onfocus={() => (spotlight.item = item)}
				{@attach focusable()}
			>
				{#if item.images.backdrop}<img src={app.image(item.images.backdrop, BACKDROP_WIDTH)} alt="" />{/if}
				<span class="banner-text">
					<span class="banner-title">{block.title ?? item.title}</span>
					{#if block.text}<span class="banner-body">{block.text}</span>{/if}
					{#if block.type === 'feature' && block.tags?.length}
						<span class="tags">{#each block.tags as tag (tag)}<span class="tag">{tag}</span>{/each}</span>
					{/if}
				</span>
			</button>
		</section>
	{/if}
{:else if block.type === 'countdown'}
	<section class="banner-row" data-scroll-anchor>
		<Countdown {block} item={block.item_id ? items[block.item_id] : undefined} onselect={open} />
	</section>
{:else if block.type === 'notice'}
	<section class="notice">
		{#if block.title}<h2>{block.title}</h2>{/if}
		<p>{block.text}</p>
	</section>
{/if}

<style>
	.title {
		font-size: 34px;
		font-weight: 700;
		margin: 0 0 0 var(--content-x);
	}
	.banner-row {
		padding: 28px var(--content-x) 36px;
	}
	.banner {
		position: relative;
		display: block;
		width: 1600px;
		height: 340px;
		border-radius: 24px;
		overflow: hidden;
		background: var(--color-surface-2);
		text-align: left;
		transition:
			transform var(--speed),
			box-shadow var(--speed);
	}
	.banner:global([data-focused]) {
		transform: scale(1.02);
		box-shadow: 0 0 0 5px var(--color-accent);
	}
	.banner img {
		position: absolute;
		top: 0;
		left: 0;
		width: 100%;
		height: 100%;
		object-fit: cover;
		opacity: 0.5;
	}
	.banner-text {
		position: absolute;
		left: 56px;
		bottom: 48px;
		width: 900px;
	}
	.banner-title,
	.banner-body {
		display: block;
	}
	.banner-title {
		font-size: 52px;
		font-weight: 800;
	}
	.banner-body {
		margin-top: 12px;
		color: var(--color-muted);
	}
	.tags {
		display: flex;
		margin-top: 16px;
	}
	.tag {
		margin-right: 12px;
		padding: 4px 16px;
		border-radius: 999px;
		background: rgba(245, 184, 61, 0.2);
		color: var(--color-accent);
		font-size: 22px;
	}
	.notice {
		margin: 0 var(--content-x) 36px;
		padding: 28px 36px;
		border-radius: var(--radius);
		background: var(--color-surface-2);
		border-left: 6px solid var(--color-accent);
	}
	.notice h2 {
		font-size: 30px;
		margin-bottom: 8px;
	}
	.notice p {
		color: var(--color-muted);
	}
</style>
