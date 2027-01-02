<script lang="ts">
	// Library grid with search, sort + direction and filters (Movies, Series and Library share it).
	// The filters live in one panel (genre, resolution, HDR, audio, subtitles, year): each row shows
	// its value and opens its choice list over the panel. Changing a filter reloads from the first
	// page and scrolls back to the top; the next page loads when the focus reaches the last rows.
	import { app } from '../app.svelte';
	import { LIBRARY_SORTS, loadItems, saveSort, type LibraryQuery, type Summary } from '../items.svelte';
	import { defaultDescending, errorMessage, LANGUAGE_CODES, languageName, t, unwrap, type Schemas } from '@kinovna/core';
	import { untrack } from 'svelte';
	import { ArrowDownUp, ListFilter, Search } from '@lucide/svelte';
	import Button from './Button.svelte';
	import ChoicePanel from './ChoicePanel.svelte';
	import Page from './Page.svelte';
	import PosterGrid from './PosterGrid.svelte';
	import TextField from './TextField.svelte';

	interface Props {
		kind?: 'movie' | 'series';
		/** Library section. */
		section?: string;
		/** Initial sort. */
		sort?: string;
		/** Initial direction (default: the sort's default). */
		descending?: boolean;
		title: string;
		first: Schemas['ItemPage'];
	}

	let { kind, section, sort = 'title', descending, title, first }: Props = $props();

	type FilterKey = 'genre' | 'resolution' | 'hdr' | 'audio_lang' | 'subtitle_lang' | 'year';
	interface Choice {
		value: string | null;
		label: string;
		hint?: string;
	}

	const FILTER_KEYS: FilterKey[] = ['genre', 'resolution', 'hdr', 'audio_lang', 'subtitle_lang', 'year'];
	const RESOLUTIONS = ['2160p', '1080p', '720p', 'sd'];
	const HDR: Choice[] = [
		{ value: 'dv', label: 'Dolby Vision' },
		{ value: 'hdr10plus', label: 'HDR10+' },
		{ value: 'hdr10', label: 'HDR10' },
		{ value: 'hlg', label: 'HLG' }
	];
	/** Years offered by the year filter: next year down to 1920. */
	const LAST_YEAR = new Date().getFullYear() + 1;
	const YEARS = Array.from({ length: LAST_YEAR - 1920 + 1 }, (_, i) => String(LAST_YEAR - i));
	/** Typing in the search loads the results once it pauses for this long (as in the other apps, #77). */
	const SEARCH_DELAY_MS = 500;
	/** Row "clear filters" of the filters panel. */
	const CLEAR = 'clear';

	// the route mounts its own instance: the loader's first page is taken once, later refreshes
	// (server events) must not reset the user's filters
	let query = $state<LibraryQuery>(untrack(() => ({ kind, section, sort, descending: descending ?? defaultDescending(sort) })));
	let items = $state.raw<Summary[]>(untrack(() => first.items));
	let cursor = $state<string | null>(untrack(() => first.next_cursor ?? null));
	let loading = $state(false);
	let error = $state<string | null>(null);
	let search = $state('');
	let panel = $state<'sort' | 'filters' | null>(null);
	/** Choice list of one filter, opened over the filters panel. */
	let editing = $state<FilterKey | null>(null);
	let genres = $state.raw<Schemas['GenreDto'][]>([]);

	let orderLabel = $derived(t(`tv.library.order.${query.sort}.${query.descending ? 'desc' : 'asc'}`));
	let activeFilters = $derived(FILTER_KEYS.filter((key) => current(key) !== null).length);

	/** Title and choices of a filter; the first choice (`null`) means no filter. */
	function filter(key: FilterKey): { title: string; options: Choice[] } {
		const any: Choice = { value: null, label: t('library.any') };
		switch (key) {
			case 'genre':
				return {
					title: t('library.genre'),
					options: [{ value: null, label: t('tv.library.allGenres') }, ...genres.map((g) => ({ value: g.name, label: g.name, hint: String(g.count) }))]
				};
			case 'resolution':
				return { title: t('library.resolution'), options: [any, ...RESOLUTIONS.map((r) => ({ value: r, label: r === '2160p' ? '4K' : r.toUpperCase() }))] };
			case 'hdr':
				return { title: t('library.hdr'), options: [any, ...HDR] };
			case 'audio_lang':
				return { title: t('library.audioLang'), options: [any, ...languages()] };
			case 'subtitle_lang':
				return { title: t('library.subtitleLang'), options: [any, ...languages()] };
			case 'year':
				return { title: t('library.sort.year'), options: [any, ...YEARS.map((y) => ({ value: y, label: y }))] };
		}
	}

	function languages(): Choice[] {
		return LANGUAGE_CODES.map((code) => ({ value: code, label: languageName(code) }));
	}

	function current(key: FilterKey): string | null {
		return key === 'year' ? (query.year?.toString() ?? null) : (query[key] ?? null);
	}

	/** Label of the filter's value (a genre is its own label, the genres load with the panel). */
	function currentLabel(key: FilterKey): string {
		const value = current(key);
		const { options } = filter(key);
		return options.find((o) => o.value === value)?.label ?? value ?? options[0].label;
	}

	/** Only the last request counts: an answer to a shorter text may come after the one to a longer text. */
	let request = 0;

	async function reload() {
		const mine = ++request;
		loading = true;
		error = null;
		try {
			const page = await loadItems(query);
			if (mine !== request) return;
			items = page.items;
			cursor = page.next_cursor ?? null;
			document.querySelector('main')?.scrollTo({ top: 0 });
		} catch (e) {
			if (mine === request) error = errorMessage(e);
		} finally {
			if (mine === request) loading = false;
		}
	}

	async function more() {
		if (loading || !cursor) return;
		const mine = request;
		loading = true;
		try {
			const page = await loadItems(query, cursor);
			// meanwhile another search or filter: these titles do not belong to it
			if (mine !== request) return;
			items = [...items, ...page.items];
			cursor = page.next_cursor ?? null;
		} catch (e) {
			if (mine === request) error = errorMessage(e);
		} finally {
			if (mine === request) loading = false;
		}
	}

	function setSort(sort: string) {
		if (sort === query.sort) return;
		// a new sort starts in its default direction
		query = { ...query, sort, descending: defaultDescending(sort) };
		saveSort(query);
		void reload();
	}

	function toggleOrder() {
		query = { ...query, descending: !query.descending };
		saveSort(query);
		void reload();
	}

	function setFilter(key: FilterKey, value: string | null) {
		if (value === current(key)) return;
		query = key === 'year' ? { ...query, year: value ? Number(value) : undefined } : { ...query, [key]: value ?? undefined };
		void reload();
	}

	function clearFilters() {
		panel = null;
		query = { ...query, genre: undefined, resolution: undefined, hdr: undefined, audio_lang: undefined, subtitle_lang: undefined, year: undefined };
		void reload();
	}

	/** Loads the results of the typed text (nothing when they are already shown). */
	function submitSearch() {
		const q = search.trim() || undefined;
		if (q === query.q) return;
		query = { ...query, q };
		void reload();
	}

	/** Search while typing; Done on the keyboard searches right away. */
	$effect(() => {
		void search;
		const timer = setTimeout(submitSearch, SEARCH_DELAY_MS);
		return () => clearTimeout(timer);
	});

	async function openFilters() {
		panel = 'filters';
		try {
			genres = await unwrap(app.session.client.GET('/api/v1/genres', { params: { query: { kind, section: query.section } } }));
		} catch (e) {
			error = errorMessage(e);
		}
	}
</script>

<Page>
	<section class="toolbar" data-scroll-anchor>
		<h1>{title}</h1>
		<div class="controls">
			<div class="search">
				<TextField bind:value={search} label={t('tv.library.search')} type="search" placeholder={t('library.searchPlaceholder')} compact onsubmit={submitSearch} />
			</div>
			<Button onclick={() => (panel = 'sort')}><ArrowDownUp />{t(`library.sort.${query.sort}`)}</Button>
			<Button onclick={toggleOrder}>{orderLabel}</Button>
			<Button onclick={openFilters} aria-pressed={activeFilters > 0}>
				<ListFilter />{activeFilters > 0 ? `${t('library.filters')} · ${activeFilters}` : t('library.filters')}
			</Button>
		</div>
		{#if error}<p class="error">{error}</p>{/if}
	</section>

	{#if items.length > 0}
		<PosterGrid {items} keyPrefix="library" onnearend={more} />
	{:else if !loading}
		<p class="empty"><Search />{query.q || activeFilters > 0 ? t('library.noResults') : t('library.empty')}</p>
	{/if}
</Page>

{#if panel === 'sort'}
	<ChoicePanel
		title={t('library.sort.label')}
		options={LIBRARY_SORTS.map((sort) => ({ value: sort as string, label: t(`library.sort.${sort}`) }))}
		selected={query.sort}
		onselect={setSort}
		onclose={() => (panel = null)}
	/>
{:else if panel === 'filters'}
	<ChoicePanel
		title={t('library.filters')}
		menu
		options={[
			...FILTER_KEYS.map((key) => ({ value: key as string, label: filter(key).title, hint: currentLabel(key) })),
			...(activeFilters > 0 ? [{ value: CLEAR, label: t('tv.library.clearFilters') }] : [])
		]}
		onselect={(value) => (value === CLEAR ? clearFilters() : (editing = value as FilterKey))}
		onclose={() => (panel = null)}
	/>
	{#if editing}
		{@const key = editing}
		{@const choices = filter(key)}
		<ChoicePanel
			title={choices.title}
			options={choices.options}
			selected={current(key)}
			onselect={(value) => setFilter(key, value)}
			onclose={() => (editing = null)}
		/>
	{/if}
{/if}

<style>
	.toolbar {
		padding: 24px var(--content-x) 0;
	}
	h1 {
		font-size: 40px;
		font-weight: 800;
		margin-bottom: 16px;
	}
	.controls {
		display: flex;
		align-items: center;
	}
	.controls > :global(*) {
		flex: none;
		margin-right: 16px;
	}
	/* toolbar buttons as tall as the compact search field */
	.controls > :global(.button) {
		min-height: 60px;
		padding: 0 28px;
		font-size: 24px;
	}
	.controls > :global(.button svg) {
		width: 26px;
		height: 26px;
		margin-right: 10px;
	}
	.search {
		flex: 0 1 600px;
		min-width: 440px;
	}
	.error {
		color: var(--color-danger);
		margin-top: 16px;
	}
	.empty {
		display: flex;
		align-items: center;
		margin: 80px var(--content-x);
		color: var(--color-muted);
		font-size: 34px;
	}
	.empty :global(svg) {
		width: 48px;
		height: 48px;
		margin-right: 20px;
	}
</style>
