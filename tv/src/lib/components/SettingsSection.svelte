<script lang="ts">
	// Section of a settings screen (profile): heading, description, its settings. The whole
	// section aligns to the top when it gets the focus.
	import type { Snippet } from 'svelte';

	let { title, description, children }: { title: string; description?: string | null; children: Snippet } = $props();
</script>

<section class="section" data-scroll-anchor>
	<h2>{title}</h2>
	{#if description}<p class="description">{description}</p>{/if}
	{@render children()}
</section>

<style>
	.section {
		padding: 80px var(--content-x) 0;
	}
	h2 {
		font-size: 48px;
		font-weight: 800;
	}
	.description {
		color: var(--color-muted);
		margin: 12px 0 40px;
	}
</style>
