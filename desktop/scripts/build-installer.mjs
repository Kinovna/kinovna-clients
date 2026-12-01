// Windows installer (Inno Setup) from the release build of the app:
//   pnpm --filter desktop package:windows        (tauri build --no-bundle + this script)
//   node scripts/build-installer.mjs [--out <dir>]
// Takes kinovna-desktop.exe, mpv\ and mpv-config\ from <CARGO_TARGET_DIR or src-tauri/target>\release
// and writes kinovna-desktop-<version>-windows-x64-setup.exe to --out (default
// src-tauri/target/release/installer). Inno Setup 6/7 is looked up in the usual places (or ISCC);
// when missing the pinned version is installed (portable) into .cache/inno-setup-<version>.

import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const cache = join(root, '.cache');
const target = process.env.CARGO_TARGET_DIR ? resolve(process.env.CARGO_TARGET_DIR) : join(root, 'src-tauri', 'target');
const source = join(target, 'release');
const outArg = process.argv.indexOf('--out');
const out = outArg > 0 ? resolve(process.argv[outArg + 1]) : join(source, 'installer');
const version = JSON.parse(readFileSync(join(root, 'src-tauri', 'tauri.conf.json'), 'utf8')).version;

if (process.platform !== 'win32') throw new Error('the Windows installer is built on Windows only');
for (const path of ['kinovna-desktop.exe', 'mpv', 'mpv-config']) {
	if (!existsSync(join(source, path))) {
		throw new Error(`${join(source, path)} is missing: run "tauri build --no-bundle" (and fetch-mpv) first`);
	}
}

/** Pinned Inno Setup for machines without it (bump deliberately). */
const INNO_VERSION = '7.1.1';
const local = join(cache, `inno-setup-${INNO_VERSION}`);

function findIscc() {
	const candidates = [
		process.env.ISCC,
		join(local, 'ISCC.exe'),
		...['7', '6'].flatMap((major) => [
			join(process.env.ProgramFiles ?? '', `Inno Setup ${major}`, 'ISCC.exe'),
			join(process.env['ProgramFiles(x86)'] ?? '', `Inno Setup ${major}`, 'ISCC.exe'),
			join(process.env.LOCALAPPDATA ?? '', 'Programs', `Inno Setup ${major}`, 'ISCC.exe')
		])
	];
	return candidates.find((p) => p && existsSync(p));
}

async function installInno() {
	mkdirSync(cache, { recursive: true });
	const setup = join(cache, `innosetup-${INNO_VERSION}-x64.exe`);
	const tag = `is-${INNO_VERSION.replaceAll('.', '_')}`;
	const url = `https://github.com/jrsoftware/issrc/releases/download/${tag}/innosetup-${INNO_VERSION}-x64.exe`;
	console.log(`↓ ${url}`);
	const res = await fetch(url, { headers: { 'user-agent': 'kinovna-desktop-build' } });
	if (!res.ok) throw new Error(`Inno Setup download: HTTP ${res.status}`);
	writeFileSync(setup, Buffer.from(await res.arrayBuffer()));
	execFileSync(setup, ['/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/CURRENTUSER', '/PORTABLE=1', `/DIR=${local}`], {
		stdio: 'inherit'
	});
}

let iscc = findIscc();
if (!iscc) {
	await installInno();
	iscc = findIscc();
	if (!iscc) throw new Error('Inno Setup was not installed (ISCC.exe not found)');
}

mkdirSync(out, { recursive: true });
execFileSync(
	iscc,
	['/Q', `/DAppVersion=${version}`, `/DSourceDir=${source}`, `/DOutputDir=${out}`, join(root, 'installer', 'kinovna.iss')],
	{ stdio: 'inherit' }
);
console.log(`✓ ${join(out, `kinovna-desktop-${version}-windows-x64-setup.exe`)}`);
