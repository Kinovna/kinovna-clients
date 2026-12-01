<script lang="ts">
	// Titled horizontal row of cards. The focused row aligns to the top of the page, the row
	// scrolls sideways and remembers its last focused card.
	import type { Snippet } from 'svelte';

	let { title, children }: { title?: string | null; children: Snippet } = $props();
</script>

<section class="row" data-scroll-anchor>
	{#if title}<h2>{title}</h2>{/if}
	<div class="scroller" data-scroll="x" data-focus-group>
		<div class="track">{@render children()}</div>
	</div>
</section>

<style>
	.row {
		margin-bottom: 24px;
	}
	h2 {
		font-size: 34px;
		font-weight: 700;
		margin: 0 0 4px var(--content-x);
	}
	.scroller {
		overflow: hidden;
	}
	/* room for the focus zoom and shadow, which overflow would cut */
	.track {
		display: flex;
		padding: 28px var(--content-x) 24px;
	}
	.track > :global(*) {
		margin-right: 36px;
	}
	/* the last card can scroll to the left edge too */
	.track::after {
		content: '';
		flex: none;
		width: 1px;
	}
</style>
