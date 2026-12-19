<script lang="ts">
	// Profile: signed-in user, server, interface language, change server, sign out; default audio
	// and subtitle languages and the look of subtitles below.
	import { app, route } from '#lib/app.svelte.ts';
	import Button from '#lib/components/Button.svelte';
	import ChoicePanel from '#lib/components/ChoicePanel.svelte';
	import Page from '#lib/components/Page.svelte';
	import ProfileAvatar from '#lib/components/ProfileAvatar.svelte';
	import SettingsSection from '#lib/components/SettingsSection.svelte';
	import SubtitleLook from '#lib/components/SubtitleLook.svelte';
	import TrackPreferences from '#lib/components/TrackPreferences.svelte';
	import { appVersion, devicePlatform } from '#lib/platform/index.ts';
	import { availableUpdate, errorMessage, LANGUAGES, latestClientRelease, loadProfiles, t, type ClientRelease } from '@kinovna/core';
	import { Languages, LogOut, Server, UsersRound } from '@lucide/svelte';
	import { goto } from '$app/navigation';

	let session = $derived(app.session);
	let choosing = $state(false);
	let error = $state<string | null>(null);
	/** Newer release of this app, if there is one. */
	let update = $state.raw<ClientRelease | null>(null);
	$effect(() => {
		latestClientRelease(session.client).then((r) => (update = availableUpdate(r, devicePlatform(), appVersion())));
	});
	/** Profiles of the account (Switch profile only when there are more). */
	let profiles = $derived(loadProfiles(session.client).catch(() => null));

	let language = $derived(session.user?.language ?? null);
	let options = $derived([
		{ value: null as string | null, label: t('profile.languageDefault', { language: t(`languages.${session.defaultLanguage}`) }) },
		...LANGUAGES.map((code) => ({ value: code as string | null, label: t(`languages.${code}`) }))
	]);

	async function setLanguage(value: string | null) {
		try {
			await session.setLanguage(value);
		} catch (e) {
			error = errorMessage(e);
		}
	}

	async function signOut() {
		await session.logout();
		await goto(route('/pair'), { replace: true, refreshAll: true });
	}
</script>

<Page>
	<section class="profile" data-scroll-anchor>
		<div class="who">
			{#if session.user}
				<ProfileAvatar profile={{ id: session.user.id, name: session.user.display_name, avatar_color: session.user.avatar_color, avatar_url: session.user.avatar_url }} size={120} />
			{/if}
			<h1>{session.user?.display_name}</h1>
		</div>
		<p class="role">{session.roleName}</p>

		<dl>
			<dt>{t('tv.profile.server')}</dt>
			<dd>{session.serverName} · {app.server}</dd>
			<dt>{t('profile.language')}</dt>
			<dd>{options.find((o) => o.value === language)?.label}</dd>
		</dl>

		<div class="actions">
			{#await profiles then data}
				{#if data && data.profiles.length > 1}<Button onclick={() => goto(route('/profiles'))}><UsersRound />{t('profiles.switch')}</Button>{/if}
			{/await}
			<Button autofocus onclick={() => (choosing = true)}><Languages />{t('profile.language')}</Button>
			<Button onclick={() => goto(route('/connect'))}><Server />{t('tv.profile.changeServer')}</Button>
			<Button onclick={signOut}><LogOut />{t('nav.signOut')}</Button>
		</div>
		{#if error}<p class="error">{error}</p>{/if}
	</section>
	<TrackPreferences />
	<SettingsSection title={t('tracks.lookTitle')} description={t('tracks.lookDescription')}>
		<SubtitleLook preview />
	</SettingsSection>
	<p class="version">{t('tv.profile.version', { version: appVersion() })}</p>
	{#if update}<p class="version update">{t('appUpdate.install', { version: update.version })}</p>{/if}
</Page>

{#if choosing}
	<ChoicePanel title={t('profile.language')} {options} selected={language} onselect={setLanguage} onclose={() => (choosing = false)} />
{/if}

<style>
	.profile {
		padding: 40px var(--content-x) 0;
	}
	.who {
		display: flex;
		align-items: center;
	}
	h1 {
		margin-left: 40px;
		font-size: 64px;
		font-weight: 800;
	}
	.role {
		color: var(--color-muted);
	}
	dl {
		display: grid;
		grid-template-columns: 260px auto;
		grid-row-gap: 16px;
		margin: 48px 0;
	}
	dt {
		color: var(--color-muted);
	}
	dd {
		margin: 0;
	}
	.actions {
		display: flex;
	}
	.actions > :global(*) {
		margin-right: 24px;
	}
	.error {
		margin-top: 16px;
		color: var(--color-danger);
	}
	.version {
		margin-top: 64px;
		padding: 0 var(--content-x);
		color: var(--color-faint);
		font-size: 22px;
	}
	.update {
		margin-top: 8px;
		color: var(--color-accent);
	}
</style>
