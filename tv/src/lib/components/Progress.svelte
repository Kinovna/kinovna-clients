<script lang="ts">
	// Watch progress bar at the bottom of a card image (0–1).
	let { value }: { value: number } = $props();
</script>

<span class="track"><span class="bar" style:width="{Math.min(1, Math.max(0, value)) * 100}%"></span></span>

<style>
	.track {
		position: absolute;
		left: 0;
		right: 0;
		bottom: 0;
		height: 8px;
		background: rgba(7, 7, 11, 0.7);
	}
	.bar {
		display: block;
		height: 100%;
		background: var(--color-accent);
	}
</style>
