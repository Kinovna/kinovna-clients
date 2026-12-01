<script lang="ts">
	// Side panel from the right (lists of choices, settings over the player). Focus stays inside,
	// Back closes it. `clear` leaves the screen behind undimmed (e.g. to watch subtitles change).
	import type { Snippet } from 'svelte';
	import { focusScope } from '../focus/attach';

	interface Props {
		title: string;
		clear?: boolean;
		children: Snippet;
		onclose: () => void;
	}

	let { title, clear = false, children, onclose }: Props = $props();
</script>

<!-- pointer: a click outside the panel closes it (keys use Back) -->
<!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
<div class={['backdrop', { clear }]} onclick={(e) => e.target === e.currentTarget && onclose()}>
	<aside class="panel" aria-label={title} {@attach focusScope(onclose)}>
		<h2>{title}</h2>
		{@render children()}
	</aside>
</div>

<style>
	.backdrop {
		position: fixed;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		z-index: 90;
		background: rgba(7, 7, 11, 0.6);
	}
	.backdrop.clear {
		background: none;
	}
	.panel {
		position: absolute;
		top: 0;
		right: 0;
		bottom: 0;
		width: 680px;
		padding: var(--safe-y) 56px;
		background: var(--color-surface);
		border-left: 2px solid var(--color-line);
		box-shadow: -40px 0 120px rgba(0, 0, 0, 0.6);
		display: flex;
		flex-direction: column;
	}
	h2 {
		font-size: 40px;
		font-weight: 700;
		margin: 24px 0 32px;
	}
</style>
