<script lang="ts">
	// Top of the home screen: the focused title with its logo (or name), facts and overview.
	import type { Item, Summary } from '../items.svelte';
	import ItemMeta from './ItemMeta.svelte';
	import TitleLogo from './TitleLogo.svelte';

	let { item }: { item: Summary | Item | null } = $props();

	let title = $derived(item ? (item.kind === 'episode' && 'series_title' in item ? (item.series_title ?? item.title) : item.title) : '');
</script>

<header class="hero">
	{#if item}
		{#key item.id}
			<div class="content">
				<TitleLogo image={item.images.logo} {title} />
				<ItemMeta {item} genres />
				{#if item.overview}<p class="overview clamp" style:--lines={3}>{item.overview}</p>{/if}
			</div>
		{/key}
	{/if}
</header>

<style>
	.hero {
		position: fixed;
		top: 0;
		left: var(--content-x);
		width: 1100px;
		height: 470px;
		padding-top: 72px;
	}
	.content {
		animation: hero-in 250ms ease-out;
	}
	.overview {
		margin-top: 16px;
		color: var(--color-text);
		opacity: 0.85;
	}
	@keyframes hero-in {
		from {
			opacity: 0;
			transform: translateY(8px);
		}
	}
</style>
