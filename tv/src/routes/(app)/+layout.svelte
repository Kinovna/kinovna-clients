<script lang="ts">
	// Signed-in part: side menu + content. Back in a section's content opens the menu, Back in
	// the menu goes Home (and on Home leaves the app); right from the menu returns to the content
	// where the user was. Server events refresh the screens (bursts merged into one refresh).
	import { app, route, routePath, routeQuery } from '#lib/app.svelte.ts';
	import SideMenu, { type MenuEntry } from '#lib/components/SideMenu.svelte';
	import { sections } from '#lib/sections.svelte.ts';
	import { candidates, clearFocus, current, focus, focusFirst, focusIn, onBack, onKey } from '#lib/focus/engine.ts';
	import { t } from '@kinovna/core';
	import { sectionIcon } from '@kinovna/ui/icons';
	import { Film, House, LibraryBig, ListVideo, Tv, UserRound } from '@lucide/svelte';
	import { goto, refreshAll } from '$app/navigation';
	import { page } from '$app/state';

	let { children } = $props();

	const MENU = '[data-menu]';
	let user = $derived(app.session.user);
	let entries = $derived<MenuEntry[]>([
		{ path: '/', label: t('nav.home'), icon: House },
		{ path: '/movies', label: t('nav.movies'), icon: Film },
		{ path: '/series', label: t('nav.series'), icon: Tv },
		...sections.list.map((s) => ({ path: `/library?section=${s.id}`, label: s.name, icon: sectionIcon(s.icon) })),
		{ path: '/library', label: t('nav.library'), icon: LibraryBig },
		{ path: '/lists', label: t('nav.lists'), icon: ListVideo },
		{ path: '/profile', label: user?.display_name ?? t('nav.profile'), icon: UserRound, avatar: user && { id: user.id, name: user.display_name, avatar_color: user.avatar_color, avatar_url: user.avatar_url } }
	]);
	const SECTIONS = ['/', '/movies', '/series', '/library', '/lists', '/profile'];

	let path = $derived(routePath(page.url));
	/** Menu path of the current screen: a section differs from the library only by its query. */
	let here = $derived.by(() => {
		const id = path === '/library' ? routeQuery(page.url).get('section') : null;
		return id ? `/library?section=${id}` : path;
	});
	/** Highlighted section: the current one, or the one a detail page was opened from. */
	let lastSection = '/';
	let section = $derived.by(() => {
		if (SECTIONS.includes(path)) lastSection = here;
		return lastSection;
	});

	/** Last focused content element, to return to from the menu. */
	let lastContent: HTMLElement | null = null;

	function focusMenu() {
		const entry = candidates().find((el) => el.dataset.focusKey === `menu:${section}`);
		if (entry) focus(entry);
	}

	function focusContent() {
		if (lastContent?.isConnected) focus(lastContent);
		else focusFirst(document.querySelector('main'));
	}

	function select(entry: MenuEntry) {
		if (entry.path === here) {
			focusContent();
			return;
		}
		// collapse the menu right away, the page may still be loading; once it is shown the root
		// layout focuses its first content (focusFirst prefers content over the menu)
		clearFocus();
		lastContent = null;
		void goto(route(entry.path));
	}

	function onfocusin(event: FocusEvent) {
		const target = event.target;
		if (target instanceof HTMLElement && !target.closest(MENU) && target.closest('main')) lastContent = target;
	}

	/** Back and right arrow handling of the menu (registered for the lifetime of this layout). */
	function wireMenu() {
		const offBack = onBack(() => {
			if (!focusIn(MENU)) {
				if (!SECTIONS.includes(path)) return false; // detail: history back (root layout)
				focusMenu();
				return true;
			}
			if (path === '/') return false; // Home: leave the app (root layout)
			void select(entries[0]);
			return true;
		});
		const offKey = onKey((key) => {
			if (key === 'right' && focusIn(MENU)) {
				focusContent();
				return true;
			}
			if (key === 'left' && !focusIn(MENU) && current() && !hasLeftNeighbour(current()!)) {
				focusMenu();
				return true;
			}
		});
		return () => {
			offBack();
			offKey();
		};
	}

	/** Is there content to the left of `el` (else Left goes to the menu)? */
	function hasLeftNeighbour(el: HTMLElement): boolean {
		const r = el.getBoundingClientRect();
		return candidates().some((c) => {
			if (c === el || c.closest(MENU)) return false;
			const o = c.getBoundingClientRect();
			return o.right <= r.left + 4 && o.bottom > r.top && o.top < r.bottom;
		});
	}

	/** Live refresh from server events while signed in. */
	function wireEvents() {
		void sections.refresh();
		let timer: ReturnType<typeof setTimeout> | undefined;
		const off = app.session.events.on(null, () => {
			clearTimeout(timer);
			timer = setTimeout(() => {
				if (document.visibilityState !== 'visible') return;
				void sections.refresh();
				void refreshAll();
			}, 1000);
		});
		return () => {
			clearTimeout(timer);
			off();
		};
	}
</script>

<svelte:document {onfocusin} />

<div class="app" {@attach wireMenu} {@attach wireEvents}>
	<SideMenu {entries} active={section} onselect={select} />
	{@render children()}
</div>
