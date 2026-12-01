// The TV platform this build runs on: Samsung Tizen, LG webOS, or a desktop browser during
// development. Everything platform specific (keys, exit, device name) goes through here.

import type { Schemas } from '@kinovna/core';

/* Platform globals injected by the TV runtimes ($WEBAPIS/webapis.js on Tizen, webOSTV.js on LG). */
interface TizenKey {
	name: string;
	code: number;
}
declare global {
	// eslint-disable-next-line no-var
	var tizen:
		| {
				tvinputdevice: {
					getSupportedKeys(): TizenKey[];
					registerKey(name: string): void;
				};
				application: { getCurrentApplication(): { exit(): void; hide(): void } };
		  }
		| undefined;
	// eslint-disable-next-line no-var
	var webapis: { productinfo?: { getModel(): string; getRealModel?(): string } } | undefined;
	// eslint-disable-next-line no-var
	var webOS: { platformBack?(): void; deviceInfo?(cb: (info: { modelName?: string }) => void): void } | undefined;
	const __APP_VERSION__: string;
	const __DEFAULT_SERVER__: string;
}

export type TvPlatform = 'tizen' | 'webos' | 'web';

/** Detected once: the runtimes inject their globals before any page script runs. */
export const platform: TvPlatform = (() => {
	if (typeof globalThis.tizen !== 'undefined') return 'tizen';
	if (typeof globalThis.webOS !== 'undefined' || /Web0S|webOS/i.test(navigator.userAgent)) return 'webos';
	return 'web';
})();

/** Platform reported to the server; picks its default capability profile. */
export function devicePlatform(): Schemas['Platform'] {
	return platform;
}

/** Server address pre-filled on the connect screen (build option `KINOVNA_TV_SERVER`). */
export function defaultServer(): string {
	return __DEFAULT_SERVER__;
}

export function appVersion(): string {
	return __APP_VERSION__;
}

/** Name shown in the user's device list, e.g. "Samsung TV (QE55Q80B)". */
export function deviceName(): string {
	if (platform === 'tizen') {
		let model = '';
		try {
			model = globalThis.webapis?.productinfo?.getRealModel?.() ?? globalThis.webapis?.productinfo?.getModel() ?? '';
		} catch {
			// productinfo needs the webapis script; without it only the brand is known
		}
		return model ? `Samsung TV (${model})` : 'Samsung TV';
	}
	if (platform === 'webos') return 'LG TV';
	return 'TV (browser)';
}

/** Leaves the app (Back on the home screen). In a browser there is nothing to leave. */
export function exitApp() {
	if (platform === 'tizen') globalThis.tizen?.application.getCurrentApplication().exit();
	else if (platform === 'webos') {
		if (globalThis.webOS?.platformBack) globalThis.webOS.platformBack();
		else window.close();
	}
}
