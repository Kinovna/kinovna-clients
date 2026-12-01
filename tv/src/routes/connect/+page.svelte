<script lang="ts">
	import { app, normalizeServer, route } from '#lib/app.svelte.ts';
	import AuthScreen from '#lib/components/AuthScreen.svelte';
	import Button from '#lib/components/Button.svelte';
	import TextField from '#lib/components/TextField.svelte';
	import { defaultServer, platform } from '#lib/platform/index.ts';
	import { t } from '@kinovna/core';
	import { goto } from '$app/navigation';

	// in a desktop browser the dev server proxies the API (no CORS), so its own origin is the server
	let address = $state(app.server ?? (defaultServer() || (platform === 'web' ? location.origin : '')));
	let error = $state<string | null>(app.session.needsSetup ? t('tv.connect.needsSetup', { server: app.server ?? '' }) : null);
	let busy = $state(false);

	async function submit() {
		const server = normalizeServer(address);
		if (!server) {
			error = t('tv.connect.invalid');
			return;
		}
		busy = true;
		error = null;
		try {
			await app.connect(server);
			await goto(route('/'), { replace: true, refreshAll: true });
		} catch {
			error = t('tv.connect.failed', { server });
		} finally {
			busy = false;
		}
	}
</script>

<AuthScreen title={t('tv.connect.title')}>
	<p class="hint">{t('tv.connect.hint')}</p>
	<div class="form">
		<div class="field">
			<TextField bind:value={address} label={t('tv.connect.address')} type="url" placeholder="192.168.1.10" {error} autofocus onsubmit={submit} />
		</div>
		<Button variant="primary" onclick={submit} disabled={busy}>{t('tv.connect.submit')}</Button>
	</div>
</AuthScreen>

<style>
	.hint {
		color: var(--color-muted);
		margin-bottom: 56px;
	}
	.form {
		display: flex;
		align-items: flex-start;
	}
	.field {
		flex: 1;
		margin-right: 32px;
	}
	.form > :global(button) {
		margin-top: 52px;
	}
</style>
