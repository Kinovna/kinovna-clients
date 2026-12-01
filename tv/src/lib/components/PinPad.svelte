<script lang="ts">
	// PIN entry for the remote: dots for the typed digits and a numeric keypad navigated with the
	// D-pad. The remote's number keys type directly, Back (Backspace) deletes the last digit and
	// only closes the dialog once the PIN is empty.
	import { t } from '@kinovna/core';
	import { Delete } from '@lucide/svelte';
	import { focusable } from '../focus/attach';
	import { keyOf } from '../platform/keys';

	interface Props {
		value?: string;
		/** Most digits. */
		length?: number;
		error?: string | null;
		/** Input is ignored (a check is running); the keys stay focusable. */
		busy?: boolean;
	}

	let { value = $bindable(''), length = 8, error = null, busy = false }: Props = $props();

	const KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9'];

	function press(digit: string) {
		if (!busy && value.length < length) value += digit;
	}

	function erase() {
		if (!busy) value = value.slice(0, -1);
	}

	/** Digit of a number key (top row of a keyboard, the remote, the numeric block). */
	function digitOf(event: KeyboardEvent): string | null {
		const code = event.keyCode;
		if (code >= 48 && code <= 57 && !event.shiftKey) return String(code - 48);
		if (code >= 96 && code <= 105) return String(code - 96);
		return null;
	}

	function keydown(event: KeyboardEvent) {
		const digit = digitOf(event);
		if (digit !== null) {
			event.preventDefault();
			press(digit);
		} else if (keyOf(event) === 'back' && value.length > 0) {
			// before the focus engine (capture phase): Back deletes instead of closing the dialog
			event.preventDefault();
			erase();
		}
	}

	/** Keys go to the pad while it is shown. */
	function listen() {
		window.addEventListener('keydown', keydown, true);
		return () => window.removeEventListener('keydown', keydown, true);
	}
</script>

<div class="pad" {@attach listen}>
	<div class="dots" aria-live="polite" aria-label={`${value.length}`}>
		{#each { length: Math.max(4, value.length) }, i (i)}
			<span class={['dot', { filled: i < value.length, error: !!error }]}></span>
		{/each}
	</div>
	<p class="error" role="alert">{error ?? ''}</p>
	<div class="keys">
		{#each KEYS as digit (digit)}
			<button type="button" class="key" onclick={() => press(digit)} {@attach focusable({ autofocus: digit === '1' })}>{digit}</button>
		{/each}
		<span></span>
		<button type="button" class="key" onclick={() => press('0')} {@attach focusable()}>0</button>
		<button type="button" class="key erase" aria-label={t('parental.deleteDigit')} onclick={erase} {@attach focusable()}><Delete /></button>
	</div>
</div>

<style>
	.pad {
		display: flex;
		flex-direction: column;
		align-items: center;
	}
	.dots {
		display: flex;
		align-items: center;
		height: 36px;
	}
	.dot {
		width: 28px;
		height: 28px;
		margin: 0 10px;
		border-radius: 50%;
		border: 3px solid var(--color-line);
		transition:
			background-color var(--speed),
			border-color var(--speed);
	}
	.dot.filled {
		border-color: var(--color-accent);
		background: var(--color-accent);
	}
	.dot.error {
		border-color: var(--color-danger);
	}
	.error {
		min-height: 38px;
		margin: 14px 0 10px;
		color: var(--color-danger);
		font-size: 26px;
		text-align: center;
	}
	.keys {
		display: grid;
		grid-template-columns: repeat(3, 132px);
		grid-auto-rows: 84px;
		grid-gap: 18px;
	}
	.key {
		display: flex;
		align-items: center;
		justify-content: center;
		border-radius: var(--radius);
		border: 3px solid var(--color-line);
		background: var(--color-surface-2);
		color: var(--color-text);
		font-size: 38px;
		font-weight: 700;
		transition:
			transform var(--speed),
			background-color var(--speed),
			color var(--speed);
	}
	.erase {
		border-color: transparent;
		background: none;
		color: var(--color-muted);
	}
	.erase :global(svg) {
		width: 40px;
		height: 40px;
	}
	.key:global([data-focused]) {
		border-color: var(--color-accent);
		background: var(--color-accent);
		color: var(--color-accent-ink);
		transform: scale(var(--focus-scale));
	}
</style>
