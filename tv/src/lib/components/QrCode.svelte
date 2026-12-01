<script lang="ts">
	// QR code drawn as one SVG path from the module matrix (no HTML injection).
	import { encode } from 'uqr';

	let { text, size = 420 }: { text: string; size?: number } = $props();

	let qr = $derived(encode(text, { border: 2 }));
	let path = $derived.by(() => {
		let d = '';
		qr.data.forEach((row, y) =>
			row.forEach((dark, x) => {
				if (dark) d += `M${x} ${y}h1v1h-1z`;
			})
		);
		return d;
	});
</script>

<svg width={size} height={size} viewBox="0 0 {qr.size} {qr.size}" shape-rendering="crispEdges" role="img" aria-label={text}>
	<rect width={qr.size} height={qr.size} fill="#ffffff" />
	<path d={path} fill="#07070b" />
</svg>

<style>
	svg {
		display: block;
		border-radius: 24px;
	}
</style>
