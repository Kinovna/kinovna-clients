<script lang="ts">
	// Full-screen background image behind the content, strongly darkened (overall, from the
	// left and from the bottom) so text over it stays readable.
	import { app } from '../app.svelte';
	import { BACKDROP_WIDTH } from '../items.svelte';

	/** `blurred`: a title locked by the parental lock. */
	let { image, blurred = false }: { image: string | null | undefined; blurred?: boolean } = $props();
	let src = $derived(app.image(image, BACKDROP_WIDTH));
</script>

<div class="backdrop" aria-hidden="true">
	{#key src}
		{#if src}<img {src} alt="" class={{ blurred }} />{/if}
	{/key}
	<div class="shade"></div>
</div>

<style>
	.backdrop {
		position: fixed;
		top: 0;
		left: 0;
		width: 1920px;
		height: 1080px;
		z-index: -1;
		overflow: hidden;
	}
	img {
		width: 100%;
		height: 100%;
		object-fit: cover;
		opacity: 0.55;
		animation: fade-in 400ms ease-out;
	}
	img.blurred {
		filter: blur(40px);
		transform: scale(1.1);
	}
	.shade {
		position: absolute;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		background:
			linear-gradient(90deg, rgba(7, 7, 11, 0.97) 0%, rgba(7, 7, 11, 0.85) 35%, rgba(7, 7, 11, 0.2) 75%),
			linear-gradient(0deg, rgba(7, 7, 11, 1) 0%, rgba(7, 7, 11, 0.6) 40%, rgba(7, 7, 11, 0) 70%);
	}
	@keyframes fade-in {
		from {
			opacity: 0;
		}
	}
</style>
