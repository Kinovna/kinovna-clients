<script lang="ts">
	// Sample subtitle on a 16:9 "picture" in the given look (the same CSS as the player's
	// subtitle renderer, sized from the frame width like there).
	import { t, type SubtitleStyleSetting } from '@kinovna/core';
	import { subtitleBottom, subtitleLineCss } from '@kinovna/player';

	let { style, width = 720 }: { style: SubtitleStyleSetting; width?: number } = $props();

	let base = $derived(Math.round(Math.max(16, Math.min(40, width * 0.026))));
</script>

<!-- aspect-ratio is too new for old TVs: the height follows the width -->
<div class="frame" style:width="{width}px" style:height="{Math.round((width * 9) / 16)}px" aria-hidden="true">
	<div class="lines" style:bottom="{subtitleBottom(style)}%">
		<span style={subtitleLineCss(style, base)}>{t('tracks.lookSample')}</span>
	</div>
</div>

<style>
	.frame {
		position: relative;
		overflow: hidden;
		border-radius: var(--radius);
		border: 2px solid var(--color-line);
		background: linear-gradient(135deg, #3a4150 0%, #1e2330 50%, #0b0d14 100%);
	}
	.lines {
		position: absolute;
		left: 0;
		right: 0;
		display: flex;
		flex-direction: column;
		align-items: center;
		padding: 0 5%;
		text-align: center;
	}
</style>
