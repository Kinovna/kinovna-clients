<script lang="ts">
	import type { Snippet } from 'svelte';
	import type { HTMLButtonAttributes } from 'svelte/elements';
	import { focusable } from '../focus/attach';

	interface Props extends HTMLButtonAttributes {
		variant?: 'primary' | 'secondary' | 'ghost';
		autofocus?: boolean;
		children: Snippet;
	}

	let { variant = 'secondary', autofocus = false, children, class: className, ...rest }: Props = $props();
</script>

<button {...rest} class={['button', variant, className]} {@attach focusable({ autofocus })}>
	{@render children()}
</button>

<style>
	.button {
		display: inline-flex;
		align-items: center;
		justify-content: center;
		min-height: 72px;
		padding: 0 40px;
		border-radius: 999px;
		font-size: 30px;
		font-weight: 600;
		white-space: nowrap;
		border: 3px solid transparent;
		transition:
			transform var(--speed),
			background-color var(--speed),
			color var(--speed);
	}
	.button :global(svg) {
		width: 34px;
		height: 34px;
		margin-right: 14px;
	}
	.primary {
		background: var(--color-surface-3);
		color: var(--color-text);
	}
	.secondary {
		background: var(--color-surface-2);
		color: var(--color-text);
	}
	.ghost {
		color: var(--color-muted);
	}
	/* focus: gold fill + slight zoom, the same on every focusable */
	.button:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
		transform: scale(var(--focus-scale));
	}
	/* toggles (watched, favourite…): on = gold text until focused */
	.button[aria-pressed='true'] {
		color: var(--color-accent);
	}
	.button[aria-pressed='true']:global([data-focused]) {
		color: var(--color-accent-ink);
	}
	.button:disabled {
		opacity: 0.4;
	}
</style>
