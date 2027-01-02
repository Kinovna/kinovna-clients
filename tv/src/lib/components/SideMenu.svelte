<script lang="ts" module>
	export interface MenuEntry {
		path: string;
		label: string;
		icon: import('svelte').Component<{ size?: number }>;
		/** Shown instead of the icon (the profile entry: the current profile's avatar). */
		avatar?: { id: string; name: string; avatar_color?: string | null; avatar_url?: string | null } | null;
	}
</script>

<script lang="ts">
	// Side menu: icons only, expands with labels while it has the focus. The section the user
	// came from stays highlighted (also on a detail page).
	import { focusable } from '../focus/attach';
	import ProfileAvatar from './ProfileAvatar.svelte';

	interface Props {
		entries: MenuEntry[];
		/** Path of the highlighted section. */
		active: string;
		onselect: (entry: MenuEntry) => void;
	}

	let { entries, active, onselect }: Props = $props();
</script>

<nav class="menu" data-menu data-focus-group>
	{#each entries as entry (entry.path)}
		<button
			class={['entry', { active: entry.path === active }]}
			data-focus-key="menu:{entry.path}"
			onclick={() => onselect(entry)}
			{@attach focusable()}
		>
			{#if entry.avatar}<ProfileAvatar profile={entry.avatar} size={40} />{:else}<entry.icon />{/if}
			<span class="label">{entry.label}</span>
		</button>
	{/each}
</nav>

<style>
	.menu {
		position: fixed;
		top: 0;
		left: 0;
		bottom: 0;
		z-index: 50;
		width: var(--menu-width);
		padding: 200px 20px 0;
		background: linear-gradient(90deg, rgba(7, 7, 11, 0.95), rgba(7, 7, 11, 0.6));
		transition:
			width var(--speed),
			background-color var(--speed);
		overflow: hidden;
	}
	.menu:global([data-focus-inside]) {
		width: 400px;
		background: rgba(16, 16, 23, 0.98);
		box-shadow: 40px 0 120px rgba(0, 0, 0, 0.7);
	}
	.entry {
		display: flex;
		align-items: center;
		width: 100%;
		height: 76px;
		margin-bottom: 12px;
		padding: 0 22px;
		border-radius: var(--radius);
		color: var(--color-muted);
		white-space: nowrap;
		transition:
			background-color var(--speed),
			color var(--speed);
	}
	.entry :global(svg) {
		flex: none;
		width: 36px;
		height: 36px;
	}
	.label {
		margin-left: 28px;
		font-size: 30px;
		font-weight: 600;
		opacity: 0;
		transition: opacity var(--speed);
	}
	.menu:global([data-focus-inside]) .label {
		opacity: 1;
	}
	.entry.active {
		color: var(--color-accent);
	}
	.entry:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
	}
</style>
