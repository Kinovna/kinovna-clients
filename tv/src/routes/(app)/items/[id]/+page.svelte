<script lang="ts">
	// Title detail: header (logo/title, facts, genres, overview, actions), seasons and episodes,
	// cast and crew. Each part is a section that aligns to the top when focused.
	import { app, route } from '#lib/app.svelte.ts';
	import Backdrop from '#lib/components/Backdrop.svelte';
	import Button from '#lib/components/Button.svelte';
	import ConfirmDialog from '#lib/components/ConfirmDialog.svelte';
	import ItemMeta from '#lib/components/ItemMeta.svelte';
	import TitleLogo from '#lib/components/TitleLogo.svelte';
	import ListsPanel from '#lib/components/ListsPanel.svelte';
	import VersionCard from '#lib/components/VersionCard.svelte';
	import VersionPanel from '#lib/components/VersionPanel.svelte';
	import LandscapeCard from '#lib/components/LandscapeCard.svelte';
	import Page from '#lib/components/Page.svelte';
	import PersonCard from '#lib/components/PersonCard.svelte';
	import Row from '#lib/components/Row.svelte';
	import { focusable } from '#lib/focus/attach.ts';
	import { clearProgress, loadChildren, setFlag, watchRoute, type Summary, type WatchOptions } from '#lib/items.svelte.ts';
	import { unlockWithPin } from '#lib/parental.ts';
	import { episodeCode, errorMessage, formatClock, jobLabel, t, unwrap, versionName } from '@kinovna/core';
	import { Bookmark, Check, ChevronRight, Eraser, Heart, Layers, ListPlus, Lock, Play, RotateCcw, Tv } from '@lucide/svelte';
	import { actionIcon } from '@kinovna/ui/icons';
	import { goto, refreshAll } from '$app/navigation';

	let { data } = $props();

	let item = $derived(data.item);
	let user = $derived(item.user_data);
	let error = $state<string | null>(null);
	/** Result of a plugin action. */
	let notice = $state<string | null>(null);
	let busy = $state(false);
	let panel = $state<'version' | 'lists' | 'reset' | null>(null);
	/** Versions to choose from (a movie or an episode with more files). */
	let versions = $derived(item.versions.filter((v) => v.status === 'ok'));
	let preferred = $derived(item.versions.find((v) => v.id === item.preferred_version_id));
	let inLists = $derived(user?.lists ?? []);

	/** Season picked by the user; `null` = the one the loader chose. */
	let picked = $state<{ season: Summary; episodes: Summary[] } | null>(null);
	let season = $derived(picked?.season.id && data.seasons.some((s) => s.id === picked?.season.id) ? picked.season : data.season);
	let episodes = $derived(picked && picked.season.id === season?.id ? picked.episodes : data.episodes);

	function seasonName(s: Summary): string {
		return s.season_number ? t('tv.item.season', { number: s.season_number }) : t('tv.item.specials');
	}

	async function pickSeason(s: Summary) {
		if (s.id === season?.id) return;
		try {
			picked = { season: s, episodes: await loadChildren(s.id) };
		} catch (e) {
			error = errorMessage(e);
		}
	}

	/** Runs a state change of the title; failures show under the buttons. */
	async function mutate(change: () => Promise<void>) {
		// not `disabled`: a disabled button would lose the focus
		if (busy) return;
		busy = true;
		error = null;
		try {
			await change();
		} catch (e) {
			error = errorMessage(e);
		} finally {
			busy = false;
		}
	}

	const toggle = (flag: 'watched' | 'favorite' | 'watchlist', on: boolean) => mutate(() => setFlag(item.id, flag, on));

	function resetProgress() {
		panel = null;
		void mutate(() => clearProgress(item.id));
	}

	const runAction = (action: (typeof data.actions)[number]) =>
		mutate(async () => {
			notice = null;
			const result = await unwrap(
				app.session.client.POST('/api/v1/items/{id}/actions/{action_id}', {
					params: { path: { id: item.id, action_id: action.id } },
					body: {}
				})
			);
			notice = result.message ?? t('item.actionDone');
			if (result.refresh) await refreshAll();
		});

	const open = (id: string) => goto(route(`/items/${id}`));

	/** What Play starts: the title itself, or for a series/season the episode to continue with. */
	let playTarget = $derived.by((): Summary | typeof item | null => {
		if (item.kind === 'movie' || item.kind === 'episode') return item.versions.length ? item : null;
		const playable = episodes.filter((e) => e.available);
		return playable.find((e) => (e.user_data?.progress ?? 0) > 0) ?? playable.find((e) => !e.user_data?.watched) ?? playable[0] ?? null;
	});
	let resumeMs = $derived(playTarget?.user_data && 'position_ms' in playTarget.user_data ? playTarget.user_data.position_ms : 0);
	let playLabel = $derived.by(() => {
		if (!playTarget) return '';
		const code = playTarget.id !== item.id ? `${episodeCode(playTarget as Summary)} · ` : '';
		return code + (resumeMs > 0 ? t('player.resumeFrom', { time: formatClock(resumeMs) }) : t('player.play'));
	});
	const person = (id: string) => goto(route(`/people/${id}`));

	/** Starts the player; a title locked by the parental lock asks for the account PIN first. */
	async function play(id: string, options?: WatchOptions) {
		if (item.locked && !(await unlockWithPin(id))) return;
		await goto(watchRoute(id, options));
	}
</script>

<Backdrop image={item.images.backdrop ?? item.images.still} blurred={item.locked} />

<Page>
	<section class="header" data-scroll-anchor>
		<TitleLogo image={item.images.logo} title={item.title} large />
		{#if item.kind === 'episode' && item.original_title && item.original_title !== item.title}
			<p class="original">{item.original_title}</p>
		{/if}
		<ItemMeta {item} />
		{#if item.genres.length}<p class="genres">{item.genres.join(' · ')}</p>{/if}
		{#if item.overview}<p class="overview clamp" style:--lines={5}>{item.overview}</p>{/if}

		<div class="actions">
			{#if playTarget}
				<!-- a started title, as on the other clients: Continue (no question in the player) and From the start -->
				<Button variant="primary" autofocus onclick={() => playTarget && play(playTarget.id, resumeMs > 0 ? { t: resumeMs } : undefined)}>
					{#if item.locked}<Lock />{:else}<Play />{/if}{playLabel}
				</Button>
				{#if resumeMs > 0}
					<Button onclick={() => playTarget && play(playTarget.id, { t: 0 })}><RotateCcw />{t('player.fromStart')}</Button>
				{/if}
			{/if}
			<Button
				aria-pressed={user?.watched ?? false}
				autofocus={!playTarget}
				onclick={() => toggle('watched', !user?.watched)}
			>
				<Check />{user?.watched ? t('item.watched') : t('item.markWatched')}
			</Button>
			{#if user?.started && !user.watched}
				<Button onclick={() => (panel = 'reset')}><Eraser />{t('item.resetProgress')}</Button>
			{/if}
			<Button aria-pressed={user?.favorite ?? false} onclick={() => toggle('favorite', !user?.favorite)}>
				<Heart />{t('tv.item.favorite')}
			</Button>
			<Button aria-pressed={user?.watchlist ?? false} onclick={() => toggle('watchlist', !user?.watchlist)}>
				<Bookmark />{t('tv.item.watchlist')}
			</Button>
			<Button aria-pressed={inLists.length > 0} onclick={() => (panel = 'lists')}>
				<ListPlus />{inLists.length ? t('lists.inLists', { count: inLists.length }) : t('lists.addTo')}
			</Button>
			{#if versions.length > 1}
				<Button aria-pressed={!!preferred} onclick={() => (panel = 'version')}>
					<Layers />{preferred ? versionName(preferred) : t('player.version')}
				</Button>
			{/if}
			{#each data.actions as action (action.provider + action.id)}
				{@const Icon = actionIcon(action.icon)}
				<Button onclick={() => runAction(action)}><Icon />{action.label}</Button>
			{/each}
			<!-- the series (and for an episode its season) the title belongs to -->
			{#if item.series_id}
				{@const seriesId = item.series_id}
				<Button onclick={() => open(seriesId)}><Tv />{item.series_title}</Button>
			{/if}
			{#if item.kind === 'episode' && item.parent_id}
				{@const seasonId = item.parent_id}
				<Button onclick={() => open(seasonId)}><ChevronRight />{t('item.seasonLabel', { number: item.season_number ?? '?' })}</Button>
			{/if}
		</div>
		{#if error}<p class="error">{error}</p>{:else if notice}<p class="notice">{notice}</p>{/if}
	</section>

	{#if versions.length && (item.kind === 'movie' || item.kind === 'episode')}
		<Row title={t('item.versions')}>
			{#each versions as version (version.id)}
				<VersionCard
					{version}
					preferred={version.id === item.preferred_version_id}
					focusKey="version:{version.id}"
					onselect={() => play(item.id, { file: version.id })}
				/>
			{/each}
		</Row>
	{/if}

	{#if data.seasons.length > 1}
		<section class="seasons" data-scroll-anchor data-focus-group>
			<h2>{t('item.seasons')}</h2>
			<div class="chips">
				{#each data.seasons as s (s.id)}
					<button
						class={['chip', { active: s.id === season?.id }]}
						data-focus-key="season:{s.id}"
						onclick={() => pickSeason(s)}
						{@attach focusable()}
					>
						{seasonName(s)}
						{#if (s.user_data?.unwatched_count ?? 0) > 0}<span class="count">{s.user_data?.unwatched_count}</span>{/if}
					</button>
				{/each}
			</div>
		</section>
	{/if}

	{#if episodes.length}
		<Row title={season ? seasonName(season) : t('item.episodes')}>
			{#each episodes as episode (episode.id)}
				<LandscapeCard item={episode} focusKey="episode:{episode.id}" showOverview onselect={() => open(episode.id)} />
			{/each}
		</Row>
	{/if}

	{#if item.cast.length}
		<Row title={t('people.cast')}>
			{#each item.cast as member, i (member.person_id + i)}
				<PersonCard
					name={member.name}
					role={member.character}
					image={member.image}
					focusKey="cast:{member.person_id}:{i}"
					onselect={() => person(member.person_id)}
				/>
			{/each}
		</Row>
	{/if}

	{#if item.crew.length}
		<Row title={t('tv.item.crew')}>
			{#each item.crew as member, i (member.person_id + member.job + i)}
				<PersonCard
					name={member.name}
					role={jobLabel(member.job)}
					image={member.image}
					focusKey="crew:{member.person_id}:{i}"
					onselect={() => person(member.person_id)}
				/>
			{/each}
		</Row>
	{/if}
</Page>

{#if panel === 'version'}
	<VersionPanel
		itemId={item.id}
		versions={item.versions}
		selected={item.preferred_version_id ?? null}
		onchosen={() => void refreshAll()}
		onerror={(message) => (error = message)}
		onclose={() => (panel = null)}
	/>
{:else if panel === 'lists'}
	<ListsPanel itemId={item.id} memberOf={inLists} onchange={() => void refreshAll()} onclose={() => (panel = null)} />
{:else if panel === 'reset'}
	<ConfirmDialog
		title={t('item.resetProgress')}
		message={t('item.resetProgressConfirm')}
		confirmLabel={t('item.resetProgress')}
		onconfirm={resetProgress}
		onclose={() => (panel = null)}
	/>
{/if}

<style>
	.header {
		min-height: 700px;
		padding: 80px var(--content-x) 40px;
	}
	.original {
		color: var(--color-muted);
		margin-bottom: 8px;
	}
	.genres {
		max-width: 1100px;
		margin-top: 8px;
		color: var(--color-muted);
		font-size: 26px;
	}
	.overview {
		margin-top: 24px;
		max-width: 1100px;
	}
	/* long labels ("Continue from 1:48", version) wrap to a second row */
	.actions {
		display: flex;
		flex-wrap: wrap;
		margin-top: 40px;
	}
	.actions > :global(*) {
		margin: 0 24px 24px 0;
	}
	.error,
	.notice {
		margin-top: 16px;
	}
	.error {
		color: var(--color-danger);
	}
	.notice {
		color: var(--color-accent);
	}
	.seasons {
		padding: 16px var(--content-x) 0;
	}
	.seasons h2 {
		font-size: 34px;
		font-weight: 700;
		margin-bottom: 20px;
	}
	.chips {
		display: flex;
		flex-wrap: wrap;
	}
	.chip {
		display: inline-flex;
		align-items: center;
		height: 64px;
		margin: 0 16px 16px 0;
		padding: 0 28px;
		border-radius: 999px;
		background: var(--color-surface-2);
		font-size: 26px;
		font-weight: 600;
		transition:
			transform var(--speed),
			background-color var(--speed);
	}
	.chip.active {
		color: var(--color-accent);
		box-shadow: inset 0 0 0 3px var(--color-accent);
	}
	.chip:global([data-focused]) {
		background: var(--color-accent);
		color: var(--color-accent-ink);
		transform: scale(var(--focus-scale));
	}
	.count {
		margin-left: 12px;
		padding: 0 10px;
		border-radius: 999px;
		background: rgba(245, 184, 61, 0.2);
		font-size: 20px;
	}
</style>
