<script lang="ts">
	// Lock over the image of a card whose title is locked by the profile's parental lock (the
	// image under it is blurred by the card).
	import { t } from '@kinovna/core';
	import { Lock } from '@lucide/svelte';
</script>

<span class="overlay">
	<span class="icon"><Lock /></span>
	<span class="label">{t('parental.locked')}</span>
</span>

<style>
	.overlay {
		position: absolute;
		top: 0;
		left: 0;
		right: 0;
		bottom: 0;
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		background: rgba(7, 7, 11, 0.55);
		color: var(--color-text);
	}
	.icon {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 76px;
		height: 76px;
		border-radius: 50%;
		border: 2px solid var(--color-line);
		background: rgba(16, 16, 23, 0.85);
		box-shadow: 0 10px 30px rgba(0, 0, 0, 0.5);
	}
	.icon :global(svg) {
		width: 36px;
		height: 36px;
	}
	.label {
		margin-top: 12px;
		font-size: 20px;
		font-weight: 700;
		letter-spacing: 0.06em;
		text-transform: uppercase;
	}
</style>
