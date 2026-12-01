<script lang="ts">
	// Progress bar of the player. Focusable: left/right seek by 10 s (repeated keys add up), a
	// pointer click jumps to that point.
	import { focusable } from '../focus/attach';
	import { formatClock, t } from '@kinovna/core';

	interface Props {
		position: number;
		duration: number;
		/** Pending seek target (keys still being pressed). */
		target: number | null;
		autofocus?: boolean;
		onseek: (deltaMs: number) => void;
	}

	let { position, duration, target, autofocus = false, onseek }: Props = $props();

	let shown = $derived(target ?? position);
	let ratio = $derived(duration > 0 ? Math.min(1, shown / duration) : 0);

	function onclick(event: MouseEvent) {
		// OK on the remote clicks too (`detail` 0, no position): only real pointer clicks seek
		if (duration <= 0 || event.detail === 0) return;
		const r = (event.currentTarget as HTMLElement).querySelector('.track')!.getBoundingClientRect();
		const at = Math.max(0, Math.min(1, (event.clientX - r.left) / r.width));
		onseek(at * duration - shown);
	}

	function onkeydown(event: KeyboardEvent) {
		if (event.keyCode !== 37 && event.keyCode !== 39) return;
		event.preventDefault();
		onseek(event.keyCode === 39 ? 10_000 : -10_000);
	}
</script>

<div class="seek" role="slider" tabindex="-1" aria-label={t('player.seek')} aria-valuenow={Math.round(shown / 1000)} {onkeydown} {onclick} {@attach focusable({ autofocus })}>
	<div class="track">
		<div class="fill" style:width="{ratio * 100}%"></div>
		<div class="knob" style:left="{ratio * 100}%"></div>
	</div>
	<div class="times">
		<span class={{ pending: target !== null }}>{formatClock(shown)}</span>
		<span>{formatClock(duration)}</span>
	</div>
</div>

<style>
	.seek {
		padding: 16px 0;
		border-radius: var(--radius);
	}
	.track {
		position: relative;
		height: 8px;
		border-radius: 4px;
		background: rgba(255, 255, 255, 0.25);
		transition: height var(--speed);
	}
	.fill {
		height: 100%;
		border-radius: 4px;
		background: var(--color-accent);
	}
	.knob {
		position: absolute;
		top: 50%;
		width: 0;
		height: 0;
		margin: -14px 0 0 -14px;
		border-radius: 50%;
		background: var(--color-accent);
		transition:
			width var(--speed),
			height var(--speed);
	}
	.seek:global([data-focused]) .track {
		height: 12px;
	}
	.seek:global([data-focused]) .knob {
		width: 28px;
		height: 28px;
	}
	.times {
		display: flex;
		justify-content: space-between;
		margin-top: 14px;
		font-size: 26px;
		color: var(--color-muted);
	}
	.pending {
		color: var(--color-accent);
		font-weight: 700;
	}
</style>
