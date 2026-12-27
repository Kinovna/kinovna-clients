<script lang="ts" generics="T">
	// Side panel (SidePanel) with a list of choices (sort, genre, language…). Focus stays
	// inside, the selected option gets the focus first, Back closes it. With `multiple` the
	// options are toggles (lists of a title): OK switches one and the panel stays open. With
	// `menu` the options are actions (rows of the library filters): OK runs one, nothing is
	// marked and the panel stays open (a choice panel opened over it returns the focus there).
	import type { Snippet } from 'svelte';
	import { focusable } from '../focus/attach';
	import { Check } from '@lucide/svelte';
	import SidePanel from './SidePanel.svelte';

	interface Option {
		value: T;
		label: string;
		hint?: string | null;
		/** Listed only to explain why it cannot be chosen (OK on it is ignored). */
		disabled?: boolean;
	}

	interface Props {
		title: string;
		options: Option[];
		/** Single choice: the selected value. */
		selected?: T;
		/** Toggles: which options are on (the panel stays open after OK). */
		multiple?: (value: T) => boolean;
		/** Options are actions: no check mark, the panel stays open after OK. */
		menu?: boolean;
		/** Option being saved (shows it dimmed, OK on it is ignored). */
		busy?: T | null;
		/** Below the options (e.g. a field for a new list). */
		footer?: Snippet;
		onselect: (value: T) => void;
		onclose: () => void;
	}

	let { title, options, selected, multiple, menu = false, busy = null, footer, onselect, onclose }: Props = $props();
</script>

<SidePanel {title} {onclose}>
	<div class="options" data-scroll="y">
		{#each options as option, i (i)}
			{@const active = menu ? false : multiple ? multiple(option.value) : option.value === selected}
			<button
				class={['option', { active, busy: option.disabled || (busy !== null && option.value === busy) }]}
				data-scroll-anchor
				onclick={() => {
					if (busy !== null || option.disabled) return;
					onselect(option.value);
					if (!multiple && !menu) onclose();
				}}
				{@attach focusable({ autofocus: multiple || menu ? i === 0 : active })}
			>
				<span class="text">
					<span class="label">{option.label}</span>
					{#if option.hint}<span class="hint">{option.hint}</span>{/if}
				</span>
				{#if active}<Check />{/if}
			</button>
		{/each}
	</div>
	{#if footer}<div class="footer">{@render footer()}</div>{/if}
</SidePanel>

<style>
	.options {
		flex: 1;
		overflow: hidden;
		margin: 0 -16px;
		padding: 0 16px;
	}
	.option {
		display: flex;
		align-items: center;
		justify-content: space-between;
		width: 100%;
		min-height: 80px;
		margin-bottom: 8px;
		padding: 12px 28px;
		border-radius: var(--radius);
		text-align: left;
		transition: background-color var(--speed);
	}
	.option.active {
		color: var(--color-accent);
	}
	.option.busy {
		opacity: 0.5;
	}
	.option:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
	}
	.option :global(svg) {
		width: 36px;
		height: 36px;
		flex: none;
		margin-left: 16px;
	}
	.footer {
		padding-top: 24px;
		border-top: 2px solid var(--color-line);
	}
	.label,
	.hint {
		display: block;
	}
	.label {
		font-size: 30px;
		font-weight: 600;
	}
	.hint {
		font-size: 22px;
		opacity: 0.7;
	}
</style>
