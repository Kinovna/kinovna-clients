<script lang="ts">
	// Poster card (movie, series, season): image, progress, watched mark, title below.
	import { app } from '../app.svelte';
	import { focusable } from '../focus/attach';
	import { POSTER_WIDTH, spotlight, type Summary } from '../items.svelte';
	import { cardText } from '@kinovna/core';
	import { Check } from '@lucide/svelte';
	import LockOverlay from './LockOverlay.svelte';
	import Progress from './Progress.svelte';

	interface Props {
		item: Summary;
		/** Stable key for restoring the focus after Back (unique on the page). */
		focusKey: string;
		/** Progress from a home block, else from the user data. */
		progress?: number | null;
		badge?: string | null;
		autofocus?: boolean;
		onselect: () => void;
		onfocus?: () => void;
	}

	let { item, focusKey, progress, badge, autofocus = false, onselect, onfocus }: Props = $props();

	let text = $derived(cardText(item));
	let src = $derived(app.image(item.images.poster, POSTER_WIDTH));
	let value = $derived(progress ?? item.user_data?.progress ?? null);
	let unwatched = $derived(item.user_data?.unwatched_count ?? 0);
</script>

<button
	class="card"
	data-focus-key={focusKey}
	onclick={onselect}
	onfocus={() => {
		spotlight.item = item;
		onfocus?.();
	}}
	{@attach focusable({ autofocus })}
>
	<span class="poster">
		{#if src}
			<img {src} alt="" loading="lazy" class={{ locked: item.locked }} />
		{:else}
			<span class="placeholder">{text.title}</span>
		{/if}
		{#if item.user_data?.watched}
			<span class="mark watched" aria-label="✓"><Check /></span>
		{:else if unwatched > 0}
			<span class="mark count">{unwatched}</span>
		{/if}
		{#if badge}<span class="badge">{badge}</span>{/if}
		{#if value}<Progress {value} />{/if}
		{#if item.locked}<LockOverlay />{/if}
	</span>
	<span class="title">{text.title}</span>
	<span class="subtitle">{text.subtitle}</span>
</button>

<style>
	.card {
		display: block;
		width: 240px;
		flex: none;
		text-align: left;
	}
	.poster {
		position: relative;
		display: block;
		width: 240px;
		height: 360px;
		border-radius: var(--radius);
		overflow: hidden;
		background: var(--color-surface-2);
		transition:
			transform var(--speed),
			box-shadow var(--speed);
	}
	img {
		display: block;
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
	.placeholder {
		display: flex;
		align-items: center;
		justify-content: center;
		height: 100%;
		padding: 20px;
		text-align: center;
		color: var(--color-muted);
		font-weight: 600;
	}
	/* parental lock: blurred image (scaled up so the blur does not fade the edges) */
	img.locked {
		filter: blur(18px);
		transform: scale(1.15);
	}
	.card:global([data-focused]) .poster {
		transform: scale(var(--focus-scale));
		box-shadow:
			0 0 0 5px var(--color-accent),
			0 20px 50px rgba(0, 0, 0, 0.6);
	}
	.title,
	.subtitle {
		display: block;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
	}
	.title {
		margin-top: 18px;
		font-size: 26px;
		font-weight: 600;
	}
	.subtitle {
		font-size: 22px;
		color: var(--color-muted);
	}
	.card:global([data-focused]) .title {
		color: var(--color-accent);
	}
	.mark {
		position: absolute;
		top: 12px;
		right: 12px;
		min-width: 40px;
		height: 40px;
		padding: 0 10px;
		border-radius: 20px;
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 22px;
		font-weight: 700;
	}
	.mark :global(svg) {
		width: 26px;
		height: 26px;
	}
	.watched {
		background: var(--color-success);
		color: #04140c;
		padding: 0;
	}
	.count {
		background: var(--color-accent);
		color: var(--color-accent-ink);
	}
	.badge {
		position: absolute;
		left: 12px;
		top: 12px;
		padding: 4px 12px;
		border-radius: 8px;
		background: rgba(7, 7, 11, 0.8);
		font-size: 20px;
		font-weight: 600;
	}
</style>
