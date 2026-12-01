// Spatial D-pad navigation for the 10-foot UI.
//
// - Focusable elements carry `data-focusable` (the `focusable` action sets it).
// - Arrows move to the nearest focusable element in that direction, measured on screen.
// - A `data-focus-group` remembers its last focused element: coming back into a row of
//   posters lands on the poster the user left, not the geometrically closest one.
// - A `data-focus-scope` (side panel, dialog) traps navigation while it is open; the latest
//   opened scope is the active one.
// - Scrolling: `data-scroll="x"` containers keep the focused element fully visible,
//   `data-scroll="y"` containers align the focused `data-scroll-anchor` (row, section) to the top
//   so nothing is cut in half.
// - Back goes through a stack of handlers (panel → page → menu → exit).
// - Pointer (LG Magic Remote, mouse): moving the cursor focuses the element under it; only rows
//   follow (the page does not jump under the cursor), the wheel scrolls the page or panel under
//   the cursor. Clicks are native.

import { isTextInput, keyOf, type Key } from '../platform/keys';

export type Direction = 'up' | 'down' | 'left' | 'right';

const FOCUSABLE = '[data-focusable]';
const SCOPE = '[data-focus-scope]';
/** Remembered element of a focus group. */
const lastInGroup = new WeakMap<Element, HTMLElement>();
const scopes: HTMLElement[] = [];

type BackHandler = () => boolean | void;
const backHandlers: BackHandler[] = [];
type KeyHandler = (key: Key, event: KeyboardEvent) => boolean | void;
const keyHandlers: KeyHandler[] = [];

function activeScope(): HTMLElement | null {
	return scopes.length ? scopes[scopes.length - 1] : null;
}

function isVisible(el: HTMLElement): boolean {
	if (el.offsetParent === null && getComputedStyle(el).position !== 'fixed') return false;
	const r = el.getBoundingClientRect();
	return r.width > 0 && r.height > 0;
}

/** Focusable elements of the active scope (or of the page outside every scope). */
export function candidates(root?: Element | null): HTMLElement[] {
	const scope = root ?? activeScope();
	const all = Array.from((scope ?? document).querySelectorAll<HTMLElement>(FOCUSABLE));
	return all.filter((el) => available(el, scope) && isVisible(el));
}

/** Enabled and belonging to `scope` (elements of a nested scope belong to that scope only). */
function available(el: HTMLElement, scope: Element | null): boolean {
	if (el.hasAttribute('disabled') || el.getAttribute('aria-disabled') === 'true') return false;
	const owner = el.parentElement?.closest(SCOPE) ?? null;
	return scope ? owner === scope : owner === null;
}

export function current(): HTMLElement | null {
	const el = document.activeElement;
	return el instanceof HTMLElement && el.matches(FOCUSABLE) && el.isConnected ? el : null;
}

/**
 * Focus marker for styling: `data-focused` on the element, `data-focus-inside` on its groups and
 * scopes. CSS uses these instead of `:focus`, which Chromium drops while the window has no system
 * focus (system overlays like the webOS keyboard, the simulator in the background).
 */
let marked: HTMLElement | null = null;
function mark(el: HTMLElement | null) {
	if (marked === el) return;
	if (marked) {
		delete marked.dataset.focused;
		for (const box of ancestors(marked)) delete box.dataset.focusInside;
	}
	marked = el;
	if (el) {
		el.dataset.focused = '';
		for (const box of ancestors(el)) box.dataset.focusInside = '';
	}
}
function ancestors(el: HTMLElement): HTMLElement[] {
	const out: HTMLElement[] = [];
	for (let box = el.parentElement?.closest<HTMLElement>('[data-focus-group],[data-focus-scope]'); box; box = box.parentElement?.closest<HTMLElement>('[data-focus-group],[data-focus-scope]')) {
		out.push(box);
	}
	return out;
}

/** Takes the focus away (e.g. the menu collapses while the next page loads). */
export function clearFocus() {
	current()?.blur();
	mark(null);
}

/**
 * Focuses `el`, remembers it in its groups and scrolls it into view: `all` for keys, `x` for the
 * pointer (a row follows the cursor, the page stays where the wheel left it).
 */
export function focus(el: HTMLElement, scroll: 'all' | 'x' = 'all') {
	el.focus({ preventScroll: true });
	mark(el);
	for (let group = el.closest('[data-focus-group]'); group; group = group.parentElement?.closest('[data-focus-group]') ?? null) {
		lastInGroup.set(group, el);
	}
	reveal(el, scroll);
}

/** Focuses the first element marked `data-autofocus`, else the first focusable one. */
export function focusFirst(root?: Element | null): boolean {
	const list = candidates(root);
	// the screen's content first, the side menu only when there is nothing else
	const content = list.filter((el) => !el.closest('[data-menu]'));
	const target = content.find((el) => el.hasAttribute('data-autofocus')) ?? content[0] ?? list[0];
	if (!target) return false;
	focus(target);
	return true;
}

interface Rect {
	left: number;
	right: number;
	top: number;
	bottom: number;
}

/** Distance score of `to` from `from` in `dir`, `null` when it is not in that direction. */
function score(from: Rect, to: Rect, dir: Direction): number | null {
	const TOLERANCE = 4;
	let main: number;
	let crossFrom: [number, number];
	let crossTo: [number, number];
	switch (dir) {
		case 'right':
			if (to.left < from.right - TOLERANCE) return null;
			main = to.left - from.right;
			crossFrom = [from.top, from.bottom];
			crossTo = [to.top, to.bottom];
			break;
		case 'left':
			if (to.right > from.left + TOLERANCE) return null;
			main = from.left - to.right;
			crossFrom = [from.top, from.bottom];
			crossTo = [to.top, to.bottom];
			break;
		case 'down':
			if (to.top < from.bottom - TOLERANCE) return null;
			main = to.top - from.bottom;
			crossFrom = [from.left, from.right];
			crossTo = [to.left, to.right];
			break;
		case 'up':
			if (to.bottom > from.top + TOLERANCE) return null;
			main = from.top - to.bottom;
			crossFrom = [from.left, from.right];
			crossTo = [to.left, to.right];
			break;
	}
	// gap between the ranges on the other axis (0 when they overlap)
	const cross = Math.max(0, crossTo[0] - crossFrom[1], crossFrom[0] - crossTo[1]);
	// overlapping elements win; then stay in line rather than jump diagonally
	return Math.max(0, main) + cross * 3 + (cross > 0 ? 10_000 : 0);
}

/** Moves focus in `dir`. Returns false when there is nothing there. */
export function move(dir: Direction): boolean {
	const from = current();
	const list = candidates();
	if (!from || !list.includes(from)) return focusFirst();
	const fromRect = from.getBoundingClientRect();
	let best: HTMLElement | null = null;
	let bestScore = Infinity;
	for (const el of list) {
		if (el === from) continue;
		const s = score(fromRect, el.getBoundingClientRect(), dir);
		if (s !== null && s < bestScore) {
			best = el;
			bestScore = s;
		}
	}
	if (!best) return false;
	focus(enterGroup(from, best));
	return true;
}

/** Entering another group restores the element that was focused there last. */
function enterGroup(from: HTMLElement, to: HTMLElement): HTMLElement {
	let target = to;
	for (let group = to.closest('[data-focus-group]'); group; group = group.parentElement?.closest('[data-focus-group]') ?? null) {
		if (group.contains(from)) break;
		const last = lastInGroup.get(group);
		if (last && last.isConnected && candidates().includes(last)) target = last;
	}
	return target;
}

const SCROLL_PADDING = 48;
/** Page scroll per wheel notch (about a row of posters). */
const WHEEL_STEP = 360;
/** Pointer: a card near the edge of a row brings the next one well into view (to point at it). */
const POINTER_PADDING = 420;

/** Scrolls the containers of `el` so it is fully visible. */
export function reveal(el: HTMLElement, scroll: 'all' | 'x' = 'all') {
	for (let box = el.parentElement?.closest<HTMLElement>('[data-scroll]'); box; box = box.parentElement?.closest<HTMLElement>('[data-scroll]')) {
		const boxRect = box.getBoundingClientRect();
		if (box.dataset.scroll !== 'x' && scroll === 'x') continue;
		if (box.dataset.scroll === 'x') {
			const r = el.getBoundingClientRect();
			// rects are on screen (scaled body), the padding is in page pixels
			const ratio = box.offsetWidth > 0 ? boxRect.width / box.offsetWidth : 1;
			const pad = (scroll === 'x' ? POINTER_PADDING : SCROLL_PADDING) * ratio;
			let left = box.scrollLeft;
			if (r.left < boxRect.left + pad) left += (r.left - boxRect.left - pad) / ratio;
			else if (r.right > boxRect.right - pad) left += (r.right - boxRect.right + pad) / ratio;
			if (left !== box.scrollLeft) box.scrollTo({ left: Math.max(0, left), behavior: 'smooth' });
		} else {
			// align the whole row or section, the first one keeps the page at the top
			const anchor = el.closest<HTMLElement>('[data-scroll-anchor]');
			const target = anchor && box.contains(anchor) ? anchor : el;
			// nothing focusable above: back to the very top (shows headers without focusables)
			const first = !Array.from(box.querySelectorAll(FOCUSABLE)).some(
				(f) => !target.contains(f) && !!(f.compareDocumentPosition(target) & Node.DOCUMENT_POSITION_FOLLOWING)
			);
			const r = target.getBoundingClientRect();
			const ratio = box.offsetHeight > 0 ? boxRect.height / box.offsetHeight : 1;
			const top = first ? 0 : box.scrollTop + (r.top - boxRect.top) / ratio - SCROLL_PADDING;
			if (Math.abs(top - box.scrollTop) > 1) box.scrollTo({ top: Math.max(0, top), behavior: 'smooth' });
		}
	}
}

/** Focused element per page (`data-focus-key`), restored when the user comes back. */
const remembered = new Map<string, string>();

/** Remembers the focused element of the page being left. */
export function rememberFocus(page: string) {
	const key = current()?.dataset.focusKey;
	if (key) remembered.set(page, key);
}

/** Focuses the element remembered for `page`; false when there is none (or it is gone). */
export function restoreFocus(page: string): boolean {
	const key = remembered.get(page);
	if (!key) return false;
	const el = candidates().find((c) => c.dataset.focusKey === key);
	if (!el) return false;
	focus(el);
	return true;
}

/** Is `el` inside the element matching `selector`? (e.g. the side menu) */
export function focusIn(selector: string): boolean {
	return !!current()?.closest(selector);
}

/** Opens a scope (side panel, dialog): navigation stays inside until it is closed. */
export function pushScope(el: HTMLElement): () => void {
	const previous = current();
	scopes.push(el);
	queueMicrotask(() => focusFirst(el));
	return () => {
		const i = scopes.indexOf(el);
		if (i >= 0) scopes.splice(i, 1);
		if (previous?.isConnected) focus(previous);
		else focusFirst();
	};
}

/** Registers a Back handler; the latest one runs first. Return `true` when handled. */
export function onBack(handler: BackHandler): () => void {
	backHandlers.push(handler);
	return () => {
		const i = backHandlers.lastIndexOf(handler);
		if (i >= 0) backHandlers.splice(i, 1);
	};
}

/** Registers a handler for other keys (media, colour); the latest one runs first. */
export function onKey(handler: KeyHandler): () => void {
	keyHandlers.push(handler);
	return () => {
		const i = keyHandlers.lastIndexOf(handler);
		if (i >= 0) keyHandlers.splice(i, 1);
	};
}

function back(): boolean {
	for (let i = backHandlers.length - 1; i >= 0; i--) {
		if (backHandlers[i]() === true) return true;
	}
	return false;
}

/** Text fields: left/right move the caret until it reaches the edge. */
function caretKeepsKey(target: EventTarget | null, key: Key): boolean {
	if (!isTextInput(target) || target.readOnly) return false;
	const atStart = target.selectionStart === 0 && target.selectionEnd === 0;
	const atEnd = target.selectionStart === target.value.length;
	return (key === 'left' && !atStart) || (key === 'right' && !atEnd);
}

/** Global key handler; installed once by the root layout. Returns the uninstaller. */
export function installFocusEngine(): () => void {
	const onKeyDown = (event: KeyboardEvent) => {
		if (event.defaultPrevented) return;
		const key = keyOf(event);
		if (!key) return;
		for (let i = keyHandlers.length - 1; i >= 0; i--) {
			if (keyHandlers[i](key, event) === true) {
				event.preventDefault();
				return;
			}
		}
		switch (key) {
			case 'up':
			case 'down':
			case 'left':
			case 'right':
				if (caretKeepsKey(event.target, key)) return;
				event.preventDefault();
				move(key);
				return;
			case 'enter': {
				const el = current();
				if (!el) {
					event.preventDefault();
					focusFirst();
				} else if (!isTextInput(el)) {
					// OK clicks every focusable itself (also buttons): native activation needs a
					// keypress, which not every TV runtime sends; preventDefault avoids a double click
					event.preventDefault();
					el.click();
				}
				return;
			}
			case 'back':
				event.preventDefault();
				back();
				return;
		}
	};
	// focus moved by the browser (click, an input focusing itself): keep the marker in sync
	const onFocusIn = (event: FocusEvent) => {
		const target = event.target;
		if (target instanceof HTMLElement && target.matches(FOCUSABLE)) mark(target);
	};
	// pointer: only a real move focuses (content scrolling under a still cursor does not)
	const onMouseMove = (event: MouseEvent) => {
		const target = event.target instanceof Element ? event.target.closest<HTMLElement>(FOCUSABLE) : null;
		if (!target || target === current() || isTextInput(current())) return;
		if (available(target, activeScope())) focus(target, 'x');
	};
	const onWheel = (event: WheelEvent) => {
		const box = event.target instanceof Element ? event.target.closest<HTMLElement>('[data-scroll="y"]') : null;
		if (!box || !event.deltaY) return;
		event.preventDefault();
		box.scrollBy({ top: Math.sign(event.deltaY) * WHEEL_STEP, behavior: 'smooth' });
	};
	// nothing focused (page changed, element removed): the next key focuses the page again
	window.addEventListener('keydown', onKeyDown);
	document.addEventListener('focusin', onFocusIn);
	document.addEventListener('mousemove', onMouseMove);
	document.addEventListener('wheel', onWheel, { passive: false });
	return () => {
		window.removeEventListener('keydown', onKeyDown);
		document.removeEventListener('focusin', onFocusIn);
		document.removeEventListener('mousemove', onMouseMove);
		document.removeEventListener('wheel', onWheel);
	};
}
