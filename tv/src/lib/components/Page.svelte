<script lang="ts">
	// Vertically scrolling screen next to the side menu. Sections (`data-scroll-anchor`) align
	// to the top when they get the focus; the space at the bottom lets the last one align too.
	import type { Snippet } from 'svelte';

	let { children, top = 0 }: { children: Snippet; top?: number } = $props();
</script>

<main class="page" data-scroll="y" style:top="{top}px">
	{@render children()}
	<div class="tail"></div>
</main>

<style>
	.page {
		position: fixed;
		left: 0;
		right: 0;
		bottom: 0;
		overflow: hidden;
		padding-top: var(--safe-y);
	}
	.tail {
		height: 600px;
	}
</style>
