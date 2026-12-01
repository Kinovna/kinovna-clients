// Update manifest for the desktop app (tauri-plugin-updater): signs the release files (.sig next to
// each, tauri signer) and writes latest.json. Attached to every release in Kinovna/kinovna-releases;
// the app downloads it from releases/latest/download/latest.json.
//   node scripts/updater-manifest.mjs <dir> <version> [--repo Kinovna/kinovna-releases] [--notes file]
//   node scripts/updater-manifest.mjs <dir> <version> --sign-only    (build jobs: only the .sig files)
// Signing key: TAURI_SIGNING_PRIVATE_KEY (key text, CI secret), or the file
// %USERPROFILE%/.kinovna/desktop-updater/kinovna-updater.key (local releases). Without a key, or
// for platforms without a package, the platform is left out (it keeps the download link).

import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');

const [dir, version] = process.argv.slice(2);
if (!dir || !version) throw new Error('usage: updater-manifest.mjs <dir> <version> [--repo owner/name] [--notes file]');
const option = (name) => {
	const i = process.argv.indexOf(name);
	return i > 0 ? process.argv[i + 1] : undefined;
};
const repo = option('--repo') ?? 'Kinovna/kinovna-releases';
const notesFile = option('--notes');

/** Updater targets (`{os}-{arch}[-{installer}]`) served by each release file. */
const PLATFORMS = [
	{ suffix: '-windows-x64-setup.exe', targets: ['windows-x86_64'] },
	{ suffix: '-linux-x86_64.AppImage', targets: ['linux-x86_64-appimage', 'linux-x86_64'] },
	{ suffix: '-linux-amd64.deb', targets: ['linux-x86_64-deb'] },
	{ suffix: '-macos-arm64.app.tar.gz', targets: ['darwin-aarch64-app', 'darwin-aarch64'] },
	{ suffix: '-macos-x64.app.tar.gz', targets: ['darwin-x86_64-app', 'darwin-x86_64'] }
];

const keyFile = join(homedir(), '.kinovna', 'desktop-updater', 'kinovna-updater.key');
const key = process.env.TAURI_SIGNING_PRIVATE_KEY || (existsSync(keyFile) ? readFileSync(keyFile, 'utf8').trim() : '');

/** Signs a release file with the tauri CLI (writes `<file>.sig`). */
function sign(file) {
	const cli = join(root, 'node_modules', '@tauri-apps', 'cli', 'tauri.js');
	execFileSync(process.execPath, [cli, 'signer', 'sign', file], {
		stdio: ['ignore', 'ignore', 'inherit'],
		env: {
			...process.env,
			TAURI_SIGNING_PRIVATE_KEY: key,
			TAURI_SIGNING_PRIVATE_KEY_PASSWORD: process.env.TAURI_SIGNING_PRIVATE_KEY_PASSWORD ?? ''
		}
	});
}

let files = readdirSync(dir);
const unsigned = PLATFORMS.map(({ suffix }) => `kinovna-desktop-${version}${suffix}`).filter(
	(name) => files.includes(name) && !files.includes(`${name}.sig`)
);
if (unsigned.length > 0 && !key) {
	console.warn(`! no updater signing key (TAURI_SIGNING_PRIVATE_KEY): ${unsigned.join(', ')} stay unsigned`);
} else {
	for (const name of unsigned) sign(join(dir, name));
}
if (process.argv.includes('--sign-only')) process.exit(0);
files = readdirSync(dir);
const platforms = {};
for (const { suffix, targets } of PLATFORMS) {
	const name = `kinovna-desktop-${version}${suffix}`;
	if (!files.includes(name) || !files.includes(`${name}.sig`)) continue;
	const entry = {
		signature: readFileSync(join(dir, `${name}.sig`), 'utf8').trim(),
		url: `https://github.com/${repo}/releases/download/v${version}/${name}`
	};
	for (const target of targets) platforms[target] = entry;
}
if (Object.keys(platforms).length === 0) {
	console.warn(`! no signed desktop packages in ${dir}: latest.json not written`);
	process.exit(0);
}

const manifest = {
	version,
	notes: notesFile && existsSync(notesFile) ? readFileSync(notesFile, 'utf8') : `Kinovna ${version}`,
	pub_date: new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
	platforms
};
writeFileSync(join(dir, 'latest.json'), `${JSON.stringify(manifest, null, '\t')}\n`);
console.log(`✓ latest.json: ${Object.keys(platforms).join(', ')}`);
