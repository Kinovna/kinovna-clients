<script lang="ts">
	// Last tile of a shortened row: opens the whole collection (same size as a poster card, or
	// as a landscape card in a landscape row).
	import { ChevronRight } from '@lucide/svelte';
	import { focusable } from '../focus/attach';

	interface Props {
		label: string;
		focusKey: string;
		landscape?: boolean;
		onselect: () => void;
	}

	let { label, focusKey, landscape = false, onselect }: Props = $props();
</script>

<button class={['more', { landscape }]} data-focus-key={focusKey} onclick={onselect} {@attach focusable()}>
	<ChevronRight />
	<span>{label}</span>
</button>

<style>
	.more {
		display: flex;
		flex: none;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		width: 240px;
		height: 360px;
		border-radius: var(--radius);
		background: var(--color-surface-2);
		font-size: 26px;
		font-weight: 600;
		text-align: center;
		transition:
			transform var(--speed),
			background-color var(--speed);
	}
	.more.landscape {
		width: 400px;
		height: 225px;
	}
	.more :global(svg) {
		width: 64px;
		height: 64px;
		margin-bottom: 16px;
	}
	.more:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
		transform: scale(var(--focus-scale));
	}
</style>
