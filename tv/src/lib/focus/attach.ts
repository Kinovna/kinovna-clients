// Svelte attachments that wire elements into the focus engine:
//   <button {@attach focusable({ autofocus: true })}>
//   <aside {@attach focusScope(close)}>

import type { Attachment } from 'svelte/attachments';
import { current, focus, onBack, pushScope } from './engine';

export interface FocusableOptions {
	/** Takes the focus when it appears and nothing else is focused (initial focus of a screen). */
	autofocus?: boolean;
}

export function focusable(options: FocusableOptions = {}): Attachment<HTMLElement> {
	return (node) => {
		node.dataset.focusable = '';
		if (!(node instanceof HTMLButtonElement || node instanceof HTMLInputElement || node instanceof HTMLAnchorElement)) {
			node.tabIndex = -1;
		}
		if (options.autofocus) {
			node.dataset.autofocus = '';
			// content that appears later (loaded after the page): two frames, so the page's own
			// initial focus (restored after Back, see +layout.svelte) goes first
			requestAnimationFrame(() =>
				requestAnimationFrame(() => {
					if (node.isConnected && !current()) focus(node);
				})
			);
		}
		return () => {
			delete node.dataset.focusable;
		};
	};
}

/**
 * Side panel or dialog: traps navigation inside, focuses its first element, Back calls
 * `close`. Removing the element returns the focus where it was.
 */
export function focusScope(close: () => void): Attachment<HTMLElement> {
	return (node) => {
		node.dataset.focusScope = '';
		const pop = pushScope(node);
		const offBack = onBack(() => {
			close();
			return true;
		});
		return () => {
			offBack();
			pop();
		};
	};
}
