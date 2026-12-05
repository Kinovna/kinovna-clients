// Shared input of the Windows packaging scripts (build-installer.mjs, build-msix.mjs): the release
// build from `tauri build --no-bundle` plus mpv from fetch-mpv.

import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = join(dirname(fileURLToPath(import.meta.url)), '..');
export const cache = join(root, '.cache');
const target = process.env.CARGO_TARGET_DIR ? resolve(process.env.CARGO_TARGET_DIR) : join(root, 'src-tauri', 'target');
/** <CARGO_TARGET_DIR or src-tauri/target>\release */
export const source = join(target, 'release');
/** What the app needs at runtime, relative to `source`. */
export const APP_FILES = ['kinovna-desktop.exe', 'mpv', 'mpv-config'];
export const version = JSON.parse(readFileSync(join(root, 'src-tauri', 'tauri.conf.json'), 'utf8')).version;

/** Value of `--name <value>` on the command line. */
export function arg(name) {
	const i = process.argv.indexOf(name);
	return i > 0 ? process.argv[i + 1] : undefined;
}

/** Windows only, and the release build with mpv must exist. */
export function checkReleaseBuild(what) {
	if (process.platform !== 'win32') throw new Error(`${what} is built on Windows only`);
	for (const path of APP_FILES) {
		if (!existsSync(join(source, path))) {
			throw new Error(`${join(source, path)} is missing: run "tauri build --no-bundle" (and fetch-mpv) first`);
		}
	}
}
