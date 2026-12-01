<script lang="ts">
	// Logo of a title, or its name as a heading when there is no logo or it fails to load
	// (the server cannot always make a thumbnail of it).
	import { app } from '../app.svelte';

	interface Props {
		/** Image id of the logo (`images.logo`). */
		image: string | null | undefined;
		title: string;
		/** Detail header: a bit bigger than on the home screen. */
		large?: boolean;
	}

	let { image, title, large = false }: Props = $props();

	let src = $derived(image ? app.image(image, 800) : null);
	let broken = $state<string | null>(null);
</script>

{#if src && src !== broken}
	<img class={['logo', { large }]} {src} alt={title} onerror={() => (broken = src)} />
{:else}
	<h1 class={['clamp', { large }]} style:--lines={2}>{title}</h1>
{/if}

<style>
	.logo {
		display: block;
		max-width: 620px;
		max-height: 150px;
		margin-bottom: 20px;
		object-fit: contain;
		object-position: left bottom;
	}
	.logo.large {
		max-width: 640px;
		max-height: 180px;
		margin-bottom: 24px;
	}
	h1 {
		max-width: 1100px;
		font-size: 68px;
		font-weight: 800;
		letter-spacing: -0.02em;
		line-height: 1.1;
		margin-bottom: 16px;
	}
	h1.large {
		font-size: 72px;
	}
</style>
