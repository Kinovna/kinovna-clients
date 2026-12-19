<script lang="ts">
	// Round avatar of a profile: its picture (#63), otherwise the initial on the profile colour; a lock
	// for a profile with the parental lock.
	import { profileColor } from '@kinovna/core';
	import { Lock } from '@lucide/svelte';
	import { app } from '../app.svelte';

	interface Props {
		profile: { id: string; name: string; avatar_color?: string | null; avatar_url?: string | null; restricted?: boolean };
		/** Diameter in pixels. */
		size?: number;
	}

	let { profile, size = 200 }: Props = $props();
	let src = $derived(app.image(profile.avatar_url, size));
</script>

<span class="avatar" style:width="{size}px" style:height="{size}px" style:font-size="{size * 0.45}px" style:background-color={profileColor(profile)}>
	{#if src}
		<img {src} alt="" class="picture" />
	{:else}
		{profile.name.slice(0, 1)}
	{/if}
	{#if profile.restricted}
		<span class="lock" style:width="{size * 0.3}px" style:height="{size * 0.3}px"><Lock /></span>
	{/if}
</span>

<style>
	.avatar {
		position: relative;
		display: flex;
		flex: none;
		align-items: center;
		justify-content: center;
		border-radius: 50%;
		color: #fff;
		font-weight: 800;
		line-height: 1;
		text-transform: uppercase;
		box-shadow: inset 0 -8px 24px rgba(0, 0, 0, 0.25);
	}
	.picture {
		width: 100%;
		height: 100%;
		border-radius: 50%;
		object-fit: cover;
	}
	.lock {
		position: absolute;
		right: -4%;
		bottom: -4%;
		display: flex;
		align-items: center;
		justify-content: center;
		border-radius: 50%;
		border: 4px solid var(--color-bg);
		background: var(--color-surface);
		color: var(--color-accent);
	}
	.lock :global(svg) {
		width: 55%;
		height: 55%;
	}
</style>
