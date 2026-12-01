// Remote control keys mapped to logical actions. Tizen delivers media and colour keys only
// after `tvinputdevice.registerKey`; their codes are read from the runtime, not hard-coded.

import { platform } from './index';

export type Key =
	| 'up'
	| 'down'
	| 'left'
	| 'right'
	| 'enter'
	| 'back'
	| 'playPause'
	| 'play'
	| 'pause'
	| 'stop'
	| 'fastForward'
	| 'rewind'
	| 'next'
	| 'previous'
	| 'red'
	| 'green'
	| 'yellow'
	| 'blue';

/** Codes shared by both TVs and browsers (webOS uses the standard ones, plus 461 for Back). */
const CODES: Record<number, Key> = {
	37: 'left',
	38: 'up',
	39: 'right',
	40: 'down',
	13: 'enter',
	461: 'back', // webOS
	10009: 'back', // Tizen
	27: 'back', // Escape in a browser
	415: 'play',
	19: 'pause',
	413: 'stop',
	417: 'fastForward',
	412: 'rewind',
	10252: 'playPause',
	403: 'red',
	404: 'green',
	405: 'yellow',
	406: 'blue',
	179: 'playPause' // MediaPlayPause in browsers
};

/** Tizen key names (`getSupportedKeys`) for the logical keys the app uses. */
const TIZEN_KEYS: Record<string, Key> = {
	MediaPlayPause: 'playPause',
	MediaPlay: 'play',
	MediaPause: 'pause',
	MediaStop: 'stop',
	MediaFastForward: 'fastForward',
	MediaRewind: 'rewind',
	MediaTrackNext: 'next',
	MediaTrackPrevious: 'previous',
	ColorF0Red: 'red',
	ColorF1Green: 'green',
	ColorF2Yellow: 'yellow',
	ColorF3Blue: 'blue'
};

let registered = false;

/** Asks the TV to deliver media and colour keys to the app (Tizen only). */
export function registerKeys() {
	if (registered || platform !== 'tizen' || !globalThis.tizen) return;
	registered = true;
	const input = globalThis.tizen.tvinputdevice;
	for (const key of input.getSupportedKeys()) {
		const action = TIZEN_KEYS[key.name];
		if (!action) continue;
		try {
			input.registerKey(key.name);
			CODES[key.code] = action;
		} catch (e) {
			console.warn('registerKey failed', key.name, e);
		}
	}
}

/** Logical key of a keyboard event, `null` for keys the app does not handle (letters…). */
export function keyOf(event: KeyboardEvent): Key | null {
	const key = CODES[event.keyCode];
	if (key) return key;
	// browsers during development: Backspace outside text fields acts as Back
	if (event.key === 'Backspace' && !isTextInput(event.target)) return 'back';
	return null;
}

export function isTextInput(target: EventTarget | null): target is HTMLInputElement | HTMLTextAreaElement {
	return (
		(target instanceof HTMLInputElement && !['button', 'checkbox', 'radio', 'range'].includes(target.type)) ||
		target instanceof HTMLTextAreaElement
	);
}
