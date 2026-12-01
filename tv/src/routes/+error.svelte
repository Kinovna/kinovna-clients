<script lang="ts">
	// "Server is not reachable": retries every few seconds and when the network comes back.
	import { app, route } from '#lib/app.svelte.ts';
	import AuthScreen from '#lib/components/AuthScreen.svelte';
	import Button from '#lib/components/Button.svelte';
	import { t } from '@kinovna/core';
	import { goto, refreshAll } from '$app/navigation';
	import { page } from '$app/state';

	const RETRY_MS = 5000;
	let retrying = $state(false);

	async function retry() {
		if (retrying) return;
		retrying = true;
		try {
			await refreshAll();
		} finally {
			retrying = false;
		}
	}

	$effect(() => {
		const timer = setInterval(retry, RETRY_MS);
		return () => clearInterval(timer);
	});
</script>

<svelte:window ononline={retry} />

<AuthScreen title={page.error?.message === 'offline' ? t('tv.offline.title') : t('errors.unknown')}>
	<p class="hint">{t('tv.offline.hint', { server: app.server ?? '' })}</p>
	<div class="actions">
		<Button variant="primary" autofocus onclick={retry} disabled={retrying}>{t('tv.offline.retry')}</Button>
		<Button variant="ghost" onclick={() => goto(route('/connect'))}>{t('tv.offline.changeServer')}</Button>
	</div>
</AuthScreen>

<style>
	.hint {
		color: var(--color-muted);
		font-size: 34px;
	}
	.actions {
		display: flex;
		margin-top: 56px;
	}
	.actions > :global(* + *) {
		margin-left: 24px;
	}
</style>
