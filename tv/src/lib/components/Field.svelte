<script lang="ts">
	// One setting on a settings screen: heading, the controls, a note under them.
	import type { Snippet } from 'svelte';

	let { label, hint, children }: { label: string; hint?: string | null; children: Snippet } = $props();
</script>

<div class="field">
	<h3>{label}</h3>
	{@render children()}
	{#if hint}<p class="hint">{hint}</p>{/if}
</div>

<style>
	.field {
		margin-bottom: 40px;
	}
	h3 {
		font-size: 30px;
		font-weight: 700;
		margin-bottom: 16px;
	}
	.hint {
		margin-top: 16px;
		color: var(--color-faint);
		font-size: 24px;
	}
</style>
