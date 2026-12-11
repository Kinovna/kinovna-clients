<script lang="ts">
	// "Who's watching?": the profiles of the account as big avatars. Shown on app launch and after pairing when the
	// account has more profiles (`?start`) and from the Profile screen. Choosing one switches this
	// TV to the profile and opens Home; Back on launch or after pairing keeps the current profile.
	import { app, route, routeQuery } from '#lib/app.svelte.ts';
	import AuthScreen from '#lib/components/AuthScreen.svelte';
	import ProfileAvatar from '#lib/components/ProfileAvatar.svelte';
	import { focusable } from '#lib/focus/attach.ts';
	import { onBack } from '#lib/focus/engine.ts';
	import { errorMessage, loadProfiles, t, type Profile } from '@kinovna/core';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';

	const profiles = loadProfiles(app.session.client);
	let switching = $state<string | null>(null);
	let error = $state<string | null>(null);

	/** Opened on launch or right after pairing: there is no screen to go back to. */
	let start = $derived(routeQuery(page.url).has('start'));

	async function choose(profile: Profile, currentId: string) {
		if (switching) return;
		switching = profile.id;
		error = null;
		try {
			if (profile.id !== currentId) await app.session.switchProfile(profile.id);
			// every screen shows the data of the profile now
			await goto(route('/'), { replace: true, refreshAll: true });
		} catch (e) {
			error = errorMessage(e);
		} finally {
			switching = null;
		}
	}

	/** On launch or after pairing Back continues with the current profile (else history back, root layout). */
	function wireBack() {
		return onBack(() => {
			if (!start) return false;
			void goto(route('/'), { replace: true });
			return true;
		});
	}
</script>

<AuthScreen title={t('profiles.whoIsWatching')}>
	<div {@attach wireBack}>
		{#await profiles}
			<p class="hint">{t('common.loading')}</p>
		{:then data}
			<ul class="profiles" data-focus-group>
				{#each data.profiles as profile (profile.id)}
					<li>
						<button
							class={['profile', { current: profile.id === data.current_id, busy: switching === profile.id }]}
							data-focus-key="profile:{profile.id}"
							onclick={() => choose(profile, data.current_id)}
							{@attach focusable({ autofocus: profile.id === data.current_id })}
						>
							<span class="ring"><ProfileAvatar {profile} size={220} /></span>
							<span class="name">{profile.name}</span>
						</button>
					</li>
				{/each}
			</ul>
			{#if error}<p class="error">{error}</p>{/if}
		{:catch e}
			<p class="error">{errorMessage(e)}</p>
		{/await}
	</div>
</AuthScreen>

<style>
	.profiles {
		display: flex;
		flex-wrap: wrap;
		justify-content: center;
		margin: 80px -30px 0;
		padding: 0;
		list-style: none;
	}
	li {
		margin: 0 30px 48px;
	}
	.profile {
		display: flex;
		flex-direction: column;
		align-items: center;
		width: 260px;
	}
	.ring {
		display: block;
		padding: 8px;
		border-radius: 50%;
		border: 5px solid transparent;
		transition:
			transform var(--speed),
			border-color var(--speed);
	}
	.current .ring {
		border-color: var(--color-line);
	}
	.profile:global([data-focused]) .ring {
		border-color: var(--color-accent);
		transform: scale(var(--focus-scale));
	}
	.busy .ring {
		opacity: 0.6;
	}
	.name {
		max-width: 100%;
		margin-top: 24px;
		overflow: hidden;
		white-space: nowrap;
		text-overflow: ellipsis;
		font-size: 34px;
		font-weight: 600;
		color: var(--color-muted);
	}
	.current .name {
		color: var(--color-text);
	}
	.profile:global([data-focused]) .name {
		color: var(--color-accent);
	}
	.hint {
		color: var(--color-muted);
	}
	.error {
		margin-top: 24px;
		color: var(--color-danger);
		text-align: center;
	}
</style>
