<script lang="ts">
	// Cast or crew member: round photo (or initials), name and role.
	import { app } from '../app.svelte';
	import { focusable } from '../focus/attach';
	import { initials } from '@kinovna/core';

	interface Props {
		name: string;
		role?: string | null;
		image?: string | null;
		focusKey: string;
		onselect: () => void;
	}

	let { name, role, image, focusKey, onselect }: Props = $props();
	let src = $derived(app.image(image, 200));
</script>

<button class="person" data-focus-key={focusKey} onclick={onselect} {@attach focusable()}>
	<span class="photo">
		{#if src}<img {src} alt="" loading="lazy" />{:else}{initials(name)}{/if}
	</span>
	<span class="name">{name}</span>
	{#if role}<span class="role">{role}</span>{/if}
</button>

<style>
	.person {
		display: block;
		width: 180px;
		flex: none;
		text-align: center;
	}
	.photo {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 160px;
		height: 160px;
		margin: 0 auto;
		border-radius: 50%;
		overflow: hidden;
		background: var(--color-surface-3);
		color: var(--color-muted);
		font-size: 48px;
		font-weight: 700;
		transition:
			transform var(--speed),
			box-shadow var(--speed);
	}
	img {
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
	.person:global([data-focused]) .photo {
		transform: scale(var(--focus-scale));
		box-shadow: 0 0 0 5px var(--color-accent);
	}
	.name,
	.role {
		display: block;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
	}
	.name {
		margin-top: 16px;
		font-size: 24px;
		font-weight: 600;
	}
	.person:global([data-focused]) .name {
		color: var(--color-accent);
	}
	.role {
		font-size: 21px;
		color: var(--color-muted);
	}
</style>
