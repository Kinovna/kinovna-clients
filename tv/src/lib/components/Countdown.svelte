<script lang="ts">
	// Countdown block: days/hours/minutes/seconds to `at`, then the ended text.
	import { app } from '../app.svelte';
	import { focusable } from '../focus/attach';
	import { BACKDROP_WIDTH, spotlight, type Summary } from '../items.svelte';
	import { t, type HomeBlock } from '@kinovna/core';

	interface Props {
		block: Extract<HomeBlock, { type: 'countdown' }>;
		item?: Summary;
		onselect: (id: string) => void;
	}

	let { block, item, onselect }: Props = $props();

	let now = $state(Date.now());
	let left = $derived(Math.max(0, new Date(block.at).getTime() - now));
	let parts = $derived([
		{ value: Math.floor(left / 86_400_000), unit: t('home.countdown.days') },
		{ value: Math.floor(left / 3_600_000) % 24, unit: t('home.countdown.hours') },
		{ value: Math.floor(left / 60_000) % 60, unit: t('home.countdown.minutes') },
		{ value: Math.floor(left / 1000) % 60, unit: t('home.countdown.seconds') }
	]);
	let image = $derived(block.image_url ?? item?.images.backdrop ?? null);

	/** Ticks every second while shown. */
	function tick() {
		const timer = setInterval(() => (now = Date.now()), 1000);
		return () => clearInterval(timer);
	}
</script>

<button
	class="countdown"
	data-focus-key="{block.id}:countdown"
	onclick={() => item && onselect(item.id)}
	onfocus={() => item && (spotlight.item = item)}
	{@attach focusable()}
	{@attach tick}
>
	{#if image}<img src={app.image(image, BACKDROP_WIDTH)} alt="" />{/if}
	<span class="text">
		<span class="title">{block.title}</span>
		{#if left > 0}
			<span class="parts">
				{#each parts as part (part.unit)}
					<span class="part"><span class="value">{part.value}</span><span class="unit">{part.unit}</span></span>
				{/each}
			</span>
			{#if block.text}<span class="body">{block.text}</span>{/if}
		{:else}
			<span class="body">{block.ended_text ?? block.text ?? ''}</span>
		{/if}
	</span>
</button>

<style>
	.countdown {
		position: relative;
		display: block;
		width: 1600px;
		height: 340px;
		border-radius: 24px;
		overflow: hidden;
		background: var(--color-surface-2);
		text-align: left;
		transition:
			transform var(--speed),
			box-shadow var(--speed);
	}
	.countdown:global([data-focused]) {
		transform: scale(1.02);
		box-shadow: 0 0 0 5px var(--color-accent);
	}
	img {
		position: absolute;
		top: 0;
		left: 0;
		width: 100%;
		height: 100%;
		object-fit: cover;
		opacity: 0.4;
	}
	.text {
		position: absolute;
		left: 56px;
		bottom: 44px;
	}
	.title,
	.body {
		display: block;
	}
	.title {
		font-size: 44px;
		font-weight: 800;
	}
	.parts {
		display: flex;
		margin: 12px 0;
	}
	.part {
		margin-right: 32px;
	}
	.value {
		font-size: 72px;
		font-weight: 800;
		color: var(--color-accent);
	}
	.unit {
		margin-left: 8px;
		color: var(--color-muted);
	}
	.body {
		color: var(--color-muted);
	}
</style>
