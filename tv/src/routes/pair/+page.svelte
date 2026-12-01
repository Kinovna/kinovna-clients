<script lang="ts">
	import { app, route } from '#lib/app.svelte.ts';
	import AuthScreen from '#lib/components/AuthScreen.svelte';
	import Button from '#lib/components/Button.svelte';
	import QrCode from '#lib/components/QrCode.svelte';
	import { Pairing } from '#lib/pairing.svelte.ts';
	import { loadProfiles, t } from '@kinovna/core';
	import { goto } from '$app/navigation';

	/** Paired: "Who's watching?" when the account has more profiles, else Home. */
	async function paired() {
		const data = await loadProfiles(app.session.client).catch(() => null);
		const next = data && data.profiles.length > 1 ? '/profiles?start' : '/';
		await goto(route(next), { replace: true, refreshAll: true });
	}

	const pairing = new Pairing(() => void paired());

	let server = $derived(app.server ?? '');
	let link = $derived(pairing.code ? `${server}/pair?code=${pairing.code}` : '');

	/** Pairs while the screen is shown. */
	function run() {
		pairing.start();
		return () => pairing.stop();
	}
</script>

<AuthScreen title={t('tv.pair.title', { server: app.session.serverName })}>
	<div class="pair" {@attach run}>
		<div class="steps">
			{#if pairing.expired || pairing.error}
				<p class="message">{pairing.error ?? t('tv.pair.expired')}</p>
			{:else}
				<p class="step">{t('tv.pair.step1')}</p>
				<p class="link">{server}/pair</p>
				<p class="step">{t('tv.pair.step2')}</p>
				<p class="code" aria-live="polite">{pairing.code ?? '······'}</p>
				{#if pairing.code}<p class="expires">{t('tv.pair.expires', { minutes: pairing.minutes })}</p>{/if}
			{/if}
			<div class="actions">
				<Button variant="primary" autofocus onclick={() => pairing.start()}>{t('tv.pair.newCode')}</Button>
				<Button variant="ghost" onclick={() => goto(route('/connect'))}>{t('tv.pair.changeServer')}</Button>
			</div>
		</div>
		{#if link && !pairing.expired}
			<figure class="qr">
				<QrCode text={link} />
				<figcaption>{t('tv.pair.scan')}</figcaption>
			</figure>
		{/if}
	</div>
</AuthScreen>

<style>
	.pair {
		display: flex;
		align-items: flex-start;
		justify-content: space-between;
	}
	.step {
		color: var(--color-muted);
		font-size: 32px;
	}
	.link {
		font-size: 40px;
		font-weight: 700;
		margin: 8px 0 32px;
	}
	.code {
		font-size: 128px;
		font-weight: 800;
		letter-spacing: 0.18em;
		color: var(--color-accent);
		font-family: 'Roboto Mono', Consolas, monospace;
		margin: 8px 0;
	}
	.expires,
	.message {
		color: var(--color-faint);
	}
	.message {
		font-size: 36px;
		color: var(--color-muted);
	}
	.actions {
		margin-top: 56px;
		display: flex;
	}
	.actions > :global(* + *) {
		margin-left: 24px;
	}
	.qr {
		margin: 0;
		width: 420px;
		text-align: center;
	}
	figcaption {
		margin-top: 20px;
		font-size: 24px;
		color: var(--color-muted);
	}
</style>
