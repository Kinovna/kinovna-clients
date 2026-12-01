<script lang="ts">
	// Landscape card (continue watching, next episode, episodes of a season): still or
	// backdrop, progress, title and episode code.
	import { app } from '../app.svelte';
	import { focusable } from '../focus/attach';
	import { LANDSCAPE_WIDTH, spotlight, type Summary } from '../items.svelte';
	import { cardText, t } from '@kinovna/core';
	import { Check } from '@lucide/svelte';
	import LockOverlay from './LockOverlay.svelte';
	import Progress from './Progress.svelte';

	interface Props {
		item: Summary;
		focusKey: string;
		progress?: number | null;
		badge?: string | null;
		/** Episode list: show the overview under the title. */
		showOverview?: boolean;
		autofocus?: boolean;
		onselect: () => void;
	}

	let { item, focusKey, progress, badge, showOverview = false, autofocus = false, onselect }: Props = $props();

	let text = $derived(cardText(item));
	let src = $derived(app.image(item.images.still ?? item.images.backdrop ?? item.images.poster, LANDSCAPE_WIDTH));
	let value = $derived(progress ?? item.user_data?.progress ?? null);
</script>

<button
	class={['card', { missing: !item.available }]}
	data-focus-key={focusKey}
	onclick={onselect}
	onfocus={() => (spotlight.item = item)}
	{@attach focusable({ autofocus })}
>
	<span class="image">
		{#if src}<img {src} alt="" loading="lazy" class={{ locked: item.locked }} />{/if}
		{#if item.user_data?.watched}<span class="watched"><Check /></span>{/if}
		{#if !item.available}<span class="badge">{t('item.missing')}</span>{:else if badge}<span class="badge">{badge}</span>{/if}
		{#if value}<Progress {value} />{/if}
		{#if item.locked}<LockOverlay />{/if}
	</span>
	<span class="title">{text.title}</span>
	<span class="subtitle">{text.subtitle}</span>
	{#if showOverview && item.overview}<span class="overview clamp" style:--lines={3}>{item.overview}</span>{/if}
</button>

<style>
	.card {
		display: block;
		width: 400px;
		flex: none;
		text-align: left;
	}
	.image {
		position: relative;
		display: block;
		width: 400px;
		height: 225px;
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
	.missing img {
		opacity: 0.35;
	}
	/* parental lock: blurred image (scaled up so the blur does not fade the edges) */
	img.locked {
		filter: blur(18px);
		transform: scale(1.15);
	}
	.card:global([data-focused]) .image {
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
	.card:global([data-focused]) .title {
		color: var(--color-accent);
	}
	.subtitle {
		font-size: 22px;
		color: var(--color-muted);
	}
	.overview {
		margin-top: 8px;
		font-size: 21px;
		line-height: 1.4;
		color: var(--color-faint);
	}
	.watched {
		position: absolute;
		top: 12px;
		right: 12px;
		width: 40px;
		height: 40px;
		border-radius: 20px;
		display: flex;
		align-items: center;
		justify-content: center;
		background: var(--color-success);
		color: #04140c;
	}
	.watched :global(svg) {
		width: 26px;
		height: 26px;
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
