<script lang="ts">
	// Card of one version (file) in the title detail: name, tags, audio and subtitle languages
	// (external subtitles included), size. OK plays this version.
	import { focusable } from '../focus/attach';
	import { formatBytes, languageName, t, versionName, type Schemas } from '@kinovna/core';
	import { Check, Play } from '@lucide/svelte';

	interface Props {
		version: Schemas['VersionDto'];
		/** The version „Play“ uses (remembered choice). */
		preferred: boolean;
		focusKey: string;
		onselect: () => void;
	}

	let { version, preferred, focusKey, onselect }: Props = $props();

	const names = (codes: string[]) => [...new Set(codes)].map(languageName).join(', ');

	let audio = $derived(names(version.audio_languages));
	let subtitles = $derived(
		names([
			...version.subtitle_languages,
			...version.external_tracks.filter((e) => e.kind === 'subtitle' && e.language).map((e) => e.language as string)
		])
	);
	let externalCount = $derived(version.external_tracks.filter((e) => e.kind === 'subtitle').length);
</script>

<button class="version" data-focus-key={focusKey} onclick={onselect} {@attach focusable()}>
	<span class="head">
		<span class="name">{versionName(version)}</span>
		{#if preferred}<Check />{/if}
		<span class="play"><Play /></span>
	</span>
	{#if version.badges.length}
		<span class="badges">
			{#each version.badges as badge (badge)}<span class="badge">{badge}</span>{/each}
		</span>
	{/if}
	<span class="line"><b>{t('item.audio')}</b> {audio || '–'}</span>
	<span class="line">
		<b>{t('item.subtitles')}</b>
		{subtitles || '–'}{#if externalCount}<span class="muted"> · {t('item.external')}: {externalCount}</span>{/if}
	</span>
	{#if version.size}<span class="line muted">{formatBytes(version.size)}{version.remote ? ` · ${t('item.remote')}` : ''}</span>{/if}
</button>

<style>
	.version {
		display: block;
		flex: none;
		width: 560px;
		padding: 24px 28px;
		border-radius: var(--radius);
		background: var(--color-surface-2);
		text-align: left;
		transition:
			transform var(--speed),
			background-color var(--speed);
	}
	.version:global([data-focused]) {
		background: var(--color-surface-3);
		box-shadow: inset 0 0 0 3px var(--color-accent);
		transform: scale(var(--focus-scale));
	}
	.head {
		display: flex;
		align-items: center;
		margin-bottom: 12px;
	}
	.name {
		font-size: 32px;
		font-weight: 700;
	}
	.head :global(svg) {
		width: 32px;
		height: 32px;
		margin-left: 12px;
		color: var(--color-accent);
	}
	.play {
		margin-left: auto;
		opacity: 0;
		transition: opacity var(--speed);
	}
	.version:global([data-focused]) .play {
		opacity: 1;
	}
	.badges {
		display: flex;
		flex-wrap: wrap;
		margin-bottom: 8px;
	}
	.badge {
		margin: 0 8px 8px 0;
		padding: 4px 12px;
		border-radius: 8px;
		border: 2px solid var(--color-line);
		font-size: 20px;
		font-weight: 600;
		color: var(--color-muted);
	}
	.line {
		display: block;
		font-size: 24px;
		line-height: 1.5;
		white-space: nowrap;
		overflow: hidden;
		text-overflow: ellipsis;
	}
	.line b {
		font-weight: 600;
		color: var(--color-muted);
		margin-right: 6px;
	}
	.muted {
		color: var(--color-muted);
	}
</style>
