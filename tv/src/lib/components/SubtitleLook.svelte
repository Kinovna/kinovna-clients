<script lang="ts">
	// Look of text subtitles (the user's setting, the same in every app): size, colour, style and
	// bold, height, reset. Every change applies at once and is saved shortly after. Used in the
	// profile (`preview`: a sample frame next to the controls) and in the player's side panel
	// (`compact`, the video behind is the preview).
	import { subtitleStyle } from '../subtitle-style.svelte';
	import { t, type SubtitleStyleSetting } from '@kinovna/core';
	import { ArrowDown, ArrowUp, Bold, Check, RotateCcw } from '@lucide/svelte';
	import { focusable } from '../focus/attach';
	import Button from './Button.svelte';
	import Field from './Field.svelte';
	import SubtitlePreview from './SubtitlePreview.svelte';

	let { compact = false, preview = false }: { compact?: boolean; preview?: boolean } = $props();

	const SIZES = [0.75, 1, 1.3, 1.6, 2, 2.5];
	const COLORS = ['#ffffff', '#fff27a', '#f5b83d', '#7ee2ff', '#9dff8a', '#ff9de2'];
	const EDGES: SubtitleStyleSetting['edge'][] = ['outline', 'shadow', 'box', 'none'];
	const POSITION_STEP = 5;

	let store = $derived(subtitleStyle());
	let style = $derived(store.style);

	function update(change: Partial<SubtitleStyleSetting>) {
		store.update(change);
	}
</script>

{#snippet reset()}
	<div class="row">
		<Button variant="ghost" onclick={() => store.reset()}><RotateCcw />{t('player.resetSubtitles')}</Button>
	</div>
	<p class="hint">{t('player.subtitleStyleHint')}</p>
{/snippet}

<div class={['look', { compact, preview }]}>
	<div class="controls">
		<Field label={t('player.subtitleSize')}>
			<div class="row">
				{#each SIZES as size (size)}
					<Button aria-pressed={Math.abs(style.scale - size) < 0.01} onclick={() => update({ scale: size })}>{Math.round(size * 100)} %</Button>
				{/each}
			</div>
		</Field>

		<Field label={t('player.subtitleColor')}>
			<div class="row">
				{#each COLORS as color (color)}
					<button
						class="swatch"
						style:background-color={color}
						aria-label={color}
						aria-pressed={style.color === color}
						onclick={() => update({ color })}
						{@attach focusable()}
					>
						{#if style.color === color}<Check />{/if}
					</button>
				{/each}
			</div>
		</Field>

		<Field label={t('player.subtitleEdge')}>
			<div class="row">
				{#each EDGES as edge (edge)}
					<Button aria-pressed={style.edge === edge} onclick={() => update({ edge })}>{t(`player.edge.${edge}`)}</Button>
				{/each}
				<Button aria-pressed={style.bold} onclick={() => update({ bold: !style.bold })}><Bold />{t('player.subtitleBold')}</Button>
			</div>
		</Field>

		<Field label={t('player.subtitlePosition')}>
			<div class="row">
				<Button onclick={() => update({ position: Math.min(100, style.position + POSITION_STEP) })}><ArrowDown />{t('player.lower')}</Button>
				<span class="value">{100 - style.position} %</span>
				<Button onclick={() => update({ position: Math.max(50, style.position - POSITION_STEP) })}><ArrowUp />{t('player.higher')}</Button>
			</div>
		</Field>

		{#if !preview}{@render reset()}{/if}
	</div>
	{#if preview}
		<div class="side">
			<SubtitlePreview {style} />
			{@render reset()}
		</div>
	{/if}
</div>

<style>
	.look.preview {
		display: flex;
		align-items: flex-start;
	}
	.controls {
		flex: 1;
		min-width: 0;
	}
	.side {
		flex: none;
		width: 720px;
		margin-left: 48px;
	}
	.side .row {
		margin-top: 32px;
	}
	/* Chromium 63: no flex gap, margins instead */
	.row {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		margin-bottom: -16px;
	}
	.row > :global(*) {
		margin: 0 16px 16px 0;
	}
	.row > :global(button:not(.swatch)) {
		padding: 0 28px;
	}
	.swatch {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 64px;
		height: 64px;
		border-radius: 50%;
		border: 4px solid rgba(255, 255, 255, 0.2);
		color: #000;
		transition: transform var(--speed);
	}
	.swatch[aria-pressed='true'] {
		border-color: var(--color-accent);
	}
	.swatch:global([data-focused]) {
		border-color: var(--color-text);
		transform: scale(1.18);
	}
	.swatch :global(svg) {
		width: 34px;
		height: 34px;
	}
	.value {
		min-width: 120px;
		text-align: center;
		font-size: 30px;
		font-weight: 600;
	}
	.hint {
		margin-top: 24px;
		color: var(--color-faint);
		font-size: 24px;
	}
	/* side panel over the player: smaller controls so everything fits without scrolling */
	.compact :global(.field) {
		margin-bottom: 28px;
	}
	.compact :global(h3) {
		font-size: 26px;
		margin-bottom: 12px;
	}
	.compact .row > :global(button:not(.swatch)) {
		min-height: 60px;
		padding: 0 22px;
		font-size: 26px;
	}
	.compact .row > :global(button svg) {
		width: 28px;
		height: 28px;
		margin-right: 10px;
	}
	.compact .swatch {
		width: 56px;
		height: 56px;
	}
	.compact .hint {
		margin-top: 16px;
		font-size: 22px;
	}
</style>
