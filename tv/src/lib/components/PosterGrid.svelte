<script lang="ts">
	// Grid of poster cards in explicit rows, so the focused row aligns to the top as a whole.
	// `onnearend` asks for the next page when the focus reaches the last rows.
	import { route } from '../app.svelte';
	import type { Summary } from '../items.svelte';
	import { goto } from '$app/navigation';
	import PosterCard from './PosterCard.svelte';

	interface Props {
		items: Summary[];
		/** Prefix of the focus keys (unique per page section). */
		keyPrefix: string;
		columns?: number;
		onnearend?: () => void;
	}

	let { items, keyPrefix, columns = 6, onnearend }: Props = $props();

	let rows = $derived.by(() => {
		const out: { key: string; items: Summary[] }[] = [];
		for (let i = 0; i < items.length; i += columns) out.push({ key: items[i].id, items: items.slice(i, i + columns) });
		return out;
	});
</script>

<div class="grid" data-focus-group>
	{#each rows as row, r (row.key)}
		<div class="grid-row" data-scroll-anchor>
			{#each row.items as item (item.id)}
				<PosterCard
					{item}
					focusKey="{keyPrefix}:{item.id}"
					onselect={() => goto(route(`/items/${item.id}`))}
					onfocus={() => {
						if (r >= rows.length - 2) onnearend?.();
					}}
				/>
			{/each}
		</div>
	{/each}
</div>

<style>
	.grid {
		padding: 0 var(--content-x);
	}
	.grid-row {
		display: flex;
		padding: 28px 0 8px;
	}
	.grid-row > :global(*) {
		margin-right: 40px;
	}
</style>
