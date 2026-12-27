<script lang="ts">
	// One line of facts about a title: episode code, year, runtime, rating, age, kind and (`genres`) genres.
	import type { Item, Summary } from '../items.svelte';
	import { episodeCode, formatRating, formatRuntime, t } from '@kinovna/core';
	import { Star } from '@lucide/svelte';

	let { item, genres = false }: { item: Summary | Item; genres?: boolean } = $props();

	let runtime = $derived('runtime_minutes' in item && item.runtime_minutes ? formatRuntime(item.runtime_minutes) : null);
	let age = $derived('age_rating' in item && item.age_rating != null ? t('item.ageBadge', { age: item.age_rating }) : null);
	let facts = $derived(
		[
			'series_title' in item && item.kind === 'episode' ? episodeCode(item) : null,
			item.year,
			runtime,
			item.kind === 'series' ? t('item.kind.series') : null
		].filter(Boolean)
	);
</script>

<p class="meta">
	{#each facts as fact, i (i)}<span class="fact">{fact}</span>{/each}
	{#if item.rating != null}<span class="fact rating"><Star />{formatRating(item.rating)}</span>{/if}
	{#if age}<span class="fact age">{age}</span>{/if}
	{#if genres && item.genres?.length}<span class="fact">{item.genres.slice(0, 3).join(' · ')}</span>{/if}
</p>

<style>
	.meta {
		display: flex;
		align-items: center;
		flex-wrap: wrap;
		color: var(--color-muted);
		font-size: 28px;
	}
	.fact {
		display: inline-flex;
		align-items: center;
		margin-right: 28px;
	}
	.rating {
		color: var(--color-accent);
		font-weight: 700;
	}
	.rating :global(svg) {
		width: 26px;
		height: 26px;
		margin-right: 8px;
		fill: currentColor;
	}
	.age {
		padding: 0 10px;
		border: 2px solid var(--color-faint);
		border-radius: 8px;
		font-size: 22px;
	}
</style>
