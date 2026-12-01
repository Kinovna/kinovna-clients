<script lang="ts">
	// Text field for the remote. While navigating, the focus is on a box showing the value:
	// webOS opens its keyboard for any focused <input> (even read-only), so the real input
	// exists only while typing. OK on the box starts typing, OK on the keyboard (Enter, Tizen Done) submits,
	// arrows up/down or Back leave the field.
	import { t } from '@kinovna/core';
	import { focusable } from '../focus/attach';
	import { focus } from '../focus/engine';

	interface Props {
		value: string;
		label: string;
		placeholder?: string;
		type?: 'text' | 'url' | 'password' | 'search';
		autofocus?: boolean;
		/** Toolbar size: smaller box, the label only for screen readers, no hint below. */
		compact?: boolean;
		error?: string | null;
		/** Enter on the keyboard ("Done"/"Go"). */
		onsubmit?: () => void;
	}

	let { value = $bindable(), label, placeholder, type = 'text', autofocus = false, compact = false, error = null, onsubmit }: Props = $props();

	let editing = $state(false);
	/** The box takes the focus back when typing ends with a keyboard key (Enter, Done, Cancel). */
	let returnFocus = false;
	let shown = $derived(type === 'password' ? '•'.repeat(value.length) : value);

	/** `keyboard`: ended by a keyboard key (the box takes the focus back), not by leaving the input. */
	function finish(submit: boolean, keyboard = submit) {
		returnFocus = keyboard;
		editing = false;
		if (submit) onsubmit?.();
	}

	/** Enter; Tizen's keyboard sends its own keys for Done (the search icon too) and Cancel. */
	const SUBMIT_KEYS = [13, 65376];
	const CANCEL_KEY = 65385;

	function onkeydown(event: KeyboardEvent) {
		if (SUBMIT_KEYS.includes(event.keyCode)) {
			event.preventDefault();
			finish(true);
		} else if (event.keyCode === CANCEL_KEY) {
			event.preventDefault();
			finish(false, true);
		}
	}

	/** Focuses the input as soon as it appears (opens the TV keyboard). */
	function startTyping(node: HTMLInputElement) {
		focus(node);
		try {
			node.setSelectionRange(value.length, value.length);
		} catch {
			// url/email inputs have no selection API
		}
	}

	/** After a keyboard key the box gets the focus back. */
	function box(node: HTMLElement) {
		if (returnFocus) {
			returnFocus = false;
			focus(node);
		}
	}
</script>

<div class={['field', { compact }]}>
	{#if !compact}<span class="label">{label}</span>{/if}
	{#if editing}
		<input
			bind:value
			{type}
			class={['control', 'editing', { invalid: !!error }]}
			autocomplete="off"
			autocapitalize="off"
			spellcheck="false"
			aria-label={label}
			{onkeydown}
			onblur={() => finish(false)}
			{@attach focusable()}
			{@attach startTyping}
		/>
	{:else}
		<button
			class={['control', { invalid: !!error, empty: !value }]}
			aria-label={label}
			onclick={() => (editing = true)}
			{@attach focusable({ autofocus })}
			{@attach box}
		>
			{shown || placeholder || ''}
		</button>
	{/if}
	{#if error}
		<span class="error">{error}</span>
	{:else if !compact}
		<span class="hint">{t('tv.keyboard.open')}</span>
	{/if}
</div>

<style>
	.field {
		display: block;
	}
	.label {
		display: block;
		margin-bottom: 12px;
		color: var(--color-muted);
		font-size: 26px;
	}
	.control {
		display: block;
		width: 100%;
		height: 84px;
		padding: 0 28px;
		border-radius: var(--radius);
		border: 3px solid var(--color-line);
		background: var(--color-surface-2);
		color: var(--color-text);
		font: inherit;
		font-size: 34px;
		line-height: 78px;
		text-align: left;
		white-space: nowrap;
		overflow: hidden;
		text-overflow: ellipsis;
		transition:
			border-color var(--speed),
			transform var(--speed);
	}
	.compact .control {
		height: 60px;
		padding: 0 24px;
		font-size: 26px;
		line-height: 54px;
	}
	.control.empty {
		color: var(--color-faint);
	}
	.control:global([data-focused]) {
		border-color: var(--color-accent);
		transform: scale(1.02);
	}
	.control.editing {
		background: var(--color-surface-3);
	}
	.control.invalid {
		border-color: var(--color-danger);
	}
	.hint,
	.error {
		display: block;
		margin-top: 10px;
		font-size: 22px;
		color: var(--color-faint);
	}
	.error {
		color: var(--color-danger);
	}
</style>
