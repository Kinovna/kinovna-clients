<script lang="ts">
	import '../app.css';
	import ConfirmDialog from '#lib/components/ConfirmDialog.svelte';
	import PinDialog from '#lib/components/PinDialog.svelte';
	import { routePath } from '#lib/app.svelte.ts';
	import { current, focusFirst, installFocusEngine, onBack, rememberFocus, restoreFocus } from '#lib/focus/engine.ts';
	import { exitApp } from '#lib/platform/index.ts';
	import { registerKeys } from '#lib/platform/keys.ts';
	import { t } from '@kinovna/core';
	import { afterNavigate, beforeNavigate } from '$app/navigation';
	import { page } from '$app/state';

	let { children } = $props();

	/** Screens where Back leaves the app instead of going back. */
	const ROOTS = ['/', '/pair', '/connect'];
	let confirmExit = $state(false);

	// once for the app lifetime: keys from the remote, D-pad navigation, the last Back handler
	registerKeys();
	installFocusEngine();
	onBack(() => {
		if (ROOTS.includes(routePath(page.url))) confirmExit = true;
		else history.back();
		return true;
	});

	/** The layout is designed for 1920×1080; other viewports (simulator, TVs with another web
	 * resolution) get the whole screen scaled. Fixed elements stay inside the scaled body. */
	function fit() {
		// The on-screen keyboard (Tizen) makes the window shorter: while typing into a field the
		// scale stays, otherwise the whole screen, the field too, would shrink to unreadable.
		const active = document.activeElement;
		if (active instanceof HTMLInputElement || active instanceof HTMLTextAreaElement) return;
		const scale = Math.min(innerWidth / 1920, innerHeight / 1080);
		document.body.style.transform = Math.abs(scale - 1) < 0.01 ? '' : `scale(${scale})`;
	}
	fit();

	// the boot spinner from app.html (the web hides it with `:has()`, too new for old TVs)
	document.querySelector('.boot')?.remove();

	// coming back restores the focused card, otherwise every screen starts on its first content
	beforeNavigate(({ from }) => {
		if (from) rememberFocus(from.url.href);
	});
	afterNavigate(({ to }) => {
		requestAnimationFrame(() => {
			if (to && restoreFocus(to.url.href)) return;
			if (!current()) focusFirst();
		});
	});
</script>

<svelte:window onresize={fit} />

{@render children()}

<!-- PIN of the parental lock (asked over any screen, also while the player is loading) -->
<PinDialog />

{#if confirmExit}
	<ConfirmDialog
		title={t('tv.exit.title')}
		confirmLabel={t('tv.exit.confirm')}
		cancelLabel={t('tv.exit.cancel')}
		onconfirm={exitApp}
		onclose={() => (confirmExit = false)}
	/>
{/if}
