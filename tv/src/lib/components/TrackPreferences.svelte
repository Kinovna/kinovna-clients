<script lang="ts">
	// Profile section "Audio and subtitles": the user's default audio and subtitle languages and
	// when subtitles turn on. Stored on the server, which applies them in every app's playback plan.
	import { app } from '../app.svelte';
	import { errorMessage, t, unwrap, type Schemas } from '@kinovna/core';
	import { Captions, Check, Save } from '@lucide/svelte';
	import Button from './Button.svelte';
	import ChoicePanel from './ChoicePanel.svelte';
	import Field from './Field.svelte';
	import LanguageList from './LanguageList.svelte';
	import SettingsSection from './SettingsSection.svelte';

	type Prefs = Schemas['TrackPreferences'];
	type Mode = Schemas['SubtitleMode'];

	const MODES: Mode[] = ['off', 'forced', 'foreign', 'always'];

	let session = $derived(app.session);
	let prefs = $state<Prefs | null>(null);
	/** What the server has (to tell unsaved changes). */
	let stored = $state('');
	let saving = $state(false);
	let saved = $state(false);
	let error = $state<string | null>(null);
	let choosingMode = $state(false);

	let mode = $derived<Mode>(prefs?.subtitle_mode ?? 'forced');
	let dirty = $derived(prefs !== null && JSON.stringify(prefs) !== stored);
	let uiLanguage = $derived(t(`languages.${session.user?.language ?? session.defaultLanguage}`));
	let modeOptions = $derived(MODES.map((value) => ({ value, label: t(`tracks.mode.${value}`), hint: t(`tracks.modeHint.${value}`) })));

	function apply(next: Prefs) {
		prefs = { audio_languages: next.audio_languages ?? [], subtitle_mode: next.subtitle_mode ?? 'forced', subtitle_languages: next.subtitle_languages ?? [] };
		stored = JSON.stringify(prefs);
	}

	async function load() {
		try {
			apply(await unwrap(session.client.GET('/api/v1/me/track-preferences')));
		} catch (e) {
			error = errorMessage(e);
		}
	}

	async function save() {
		if (!prefs || saving) return;
		saving = true;
		error = null;
		try {
			apply(await unwrap(session.client.PUT('/api/v1/me/track-preferences', { body: prefs })));
			saved = true;
		} catch (e) {
			error = errorMessage(e);
		} finally {
			saving = false;
		}
	}

	/** Any change hides the "saved" confirmation. */
	function change(next: Partial<Prefs>) {
		if (!prefs) return;
		prefs = { ...prefs, ...next };
		saved = false;
	}

	void load();
</script>

<SettingsSection title={t('tracks.title')} description={t('tracks.description')}>

	{#if prefs}
		<LanguageList
			label={t('tracks.audio')}
			hint={t('tracks.audioHint')}
			emptyLabel={t('tracks.uiLanguage', { language: uiLanguage })}
			bind:value={() => prefs?.audio_languages ?? [], (audio_languages) => change({ audio_languages })}
		/>

		<Field label={t('tracks.modeLabel')} hint={t(`tracks.modeHint.${mode}`)}>
			<Button onclick={() => (choosingMode = true)}><Captions />{t(`tracks.mode.${mode}`)}</Button>
		</Field>

		{#if mode !== 'off'}
			<LanguageList
				label={t('tracks.subtitles')}
				emptyLabel={t('tracks.uiLanguage', { language: uiLanguage })}
				bind:value={() => prefs?.subtitle_languages ?? [], (subtitle_languages) => change({ subtitle_languages })}
			/>
		{/if}

		<p class="note">{t('tracks.override')}</p>
		<div class="actions">
			<Button variant="primary" onclick={save}><Save />{t('common.save')}</Button>
			{#if saved && !dirty}
				<p class="saved" role="status"><Check />{t('tracks.saved')}</p>
			{/if}
		</div>
	{/if}
	{#if error}<p class="error" role="alert">{error}</p>{/if}
</SettingsSection>

{#if choosingMode}
	<ChoicePanel
		title={t('tracks.modeLabel')}
		options={modeOptions}
		selected={mode}
		onselect={(subtitle_mode) => change({ subtitle_mode })}
		onclose={() => (choosingMode = false)}
	/>
{/if}

<style>
	.note {
		color: var(--color-faint);
		font-size: 24px;
	}
	.actions {
		display: flex;
		align-items: center;
		margin-top: 24px;
	}
	.saved {
		display: flex;
		align-items: center;
		margin-left: 32px;
		color: var(--color-accent);
	}
	.saved :global(svg) {
		width: 32px;
		height: 32px;
		margin-right: 12px;
	}
	.error {
		margin-top: 16px;
		color: var(--color-danger);
	}
</style>
