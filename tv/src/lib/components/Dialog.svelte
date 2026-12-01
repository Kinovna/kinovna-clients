<script lang="ts">
	// Modal dialog in the app design: dimmed screen, centred card, focus trapped inside,
	// Back closes it.
	import type { Snippet } from 'svelte';
	import { focusScope } from '../focus/attach';

	interface Props {
		title: string;
		onclose: () => void;
		children?: Snippet;
		/** Buttons row. */
		actions: Snippet;
		/** Width of the card in pixels. */
		width?: number;
	}

	let { title, onclose, children, actions, width = 900 }: Props = $props();
</script>

<!-- pointer: a click outside the card closes it (keys use Back) -->
<!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
<div class="backdrop" onclick={(e) => e.target === e.currentTarget && onclose()}>
	<div class="dialog" style:width="{width}px" role="dialog" aria-modal="true" aria-label={title} {@attach focusScope(onclose)}>
		<h2>{title}</h2>
		{#if children}<div class="body">{@render children()}</div>{/if}
		<div class="actions">{@render actions()}</div>
	</div>
</div>

<style>
	.backdrop {
		position: fixed;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		z-index: 100;
		display: flex;
		align-items: center;
		justify-content: center;
		background: rgba(7, 7, 11, 0.82);
	}
	.dialog {
		padding: 56px 64px;
		border-radius: 28px;
		background: var(--color-surface);
		border: 2px solid var(--color-line);
		box-shadow: 0 40px 120px rgba(0, 0, 0, 0.6);
	}
	h2 {
		font-size: 44px;
		font-weight: 700;
	}
	.body {
		margin-top: 20px;
		color: var(--color-muted);
	}
	.actions {
		display: flex;
		justify-content: flex-end;
		margin-top: 48px;
	}
	.actions > :global(* + *) {
		margin-left: 24px;
	}
</style>
