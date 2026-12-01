<script lang="ts">
	// PIN dialog of `askPin` (@kinovna/ui/pin), e.g. unlocking a title locked by the parental
	// lock. Rendered once by the root layout; shown while a request is pending.
	import { errorMessage, t } from '@kinovna/core';
	import { pinState } from '@kinovna/ui/pin';
	import { Lock } from '@lucide/svelte';
	import Button from './Button.svelte';
	import Dialog from './Dialog.svelte';
	import PinPad from './PinPad.svelte';

	let pending = $derived(pinState.current);
	let pin = $state('');
	let error = $state<string | null>(null);
	let busy = $state(false);

	async function submit() {
		// not `disabled`: the focused button would lose the focus
		if (!pending || busy || pin.length < 4) return;
		busy = true;
		try {
			error = await pending.submit(pin);
			if (error === null) finish(true);
			else pin = '';
		} catch (e) {
			error = errorMessage(e);
			pin = '';
		} finally {
			busy = false;
		}
	}

	function finish(value: boolean) {
		pin = '';
		error = null;
		pinState.finish(value);
	}

	/** The error stays until a new PIN is being typed. */
	let shownError = $derived(pin.length === 0 ? error : null);
</script>

{#if pending}
	<Dialog title={pending.title} width={1180} onclose={() => finish(false)}>
		<div class="content">
			<div class="info">
				<span class="icon"><Lock /></span>
				<p>{pending.message}</p>
			</div>
			<PinPad bind:value={pin} error={shownError} {busy} />
		</div>
		{#snippet actions()}
			<Button onclick={() => finish(false)}>{t('common.cancel')}</Button>
			<Button variant="primary" class={{ 'pin-waiting': pin.length < 4 || busy }} onclick={submit}>
				{pending.confirmLabel ?? t('parental.unlock')}
			</Button>
		{/snippet}
	</Dialog>
{/if}

<style>
	.content {
		display: flex;
		align-items: center;
	}
	.info {
		flex: 1;
		margin-right: 56px;
	}
	.icon {
		display: flex;
		align-items: center;
		justify-content: center;
		width: 96px;
		height: 96px;
		margin-bottom: 28px;
		border-radius: 50%;
		background: rgba(245, 184, 61, 0.15);
		color: var(--color-accent);
	}
	.icon :global(svg) {
		width: 48px;
		height: 48px;
	}
	p {
		font-size: 30px;
		line-height: 1.45;
	}
	/* Unlock before four digits: dimmed, but focusable */
	:global(.pin-waiting:not([data-focused])) {
		opacity: 0.5;
	}
</style>
