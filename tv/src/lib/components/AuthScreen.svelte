<script lang="ts">
	// Full-screen layout of the screens before sign-in (server choice, pairing, offline).
	import type { Snippet } from 'svelte';
	import Logo from './Logo.svelte';

	let { title, children }: { title: string; children: Snippet } = $props();
</script>

<main class="screen">
	<header><Logo /></header>
	<section>
		<h1>{title}</h1>
		{@render children()}
	</section>
</main>

<style>
	.screen {
		position: relative;
		width: 1920px;
		height: 1080px;
		padding: var(--safe-y) var(--safe-x);
	}
	section {
		width: 1300px;
		margin: 120px auto 0;
	}
	h1 {
		font-size: 64px;
		font-weight: 800;
		letter-spacing: -0.02em;
		margin-bottom: 32px;
	}
</style>
