// Downloads the player into src-tauri/mpv/ so that it is bundled with the app, and the uosc OSD:
// - Windows: mpv.exe (build by shinchiro), video inside the window via `--wid`;
// - macOS: libmpv with its libraries from IINA (universal, macOS 11+), loaded into the app,
//   video inside the window; thinned to the target architecture (`--arch arm64|x64`, default
//   the machine's), with `@loader_path` added and signed ad hoc like the app;
// - Linux: the system mpv.
// Run once before `pnpm dev` / `pnpm build`.
//
// Usage: node scripts/fetch-mpv.mjs [--force] [--arch arm64|x64]

import { execFileSync } from 'node:child_process';
import { chmodSync, cpSync, existsSync, mkdirSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import sevenBin from '7zip-bin';

/** Pinned versions (bump deliberately, test playback afterwards). */
const MPV_RELEASE = '20261103';
const UOSC_VERSION = '5.13.0';
const IINA_VERSION = '1.5.1';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const tauri = join(root, 'src-tauri');
const cache = join(root, '.cache');
const mpvDir = join(tauri, 'mpv');
const configDir = join(tauri, 'mpv-config');
const force = process.argv.includes('--force');
const archArg = process.argv[process.argv.indexOf('--arch') + 1];
const arch = process.argv.includes('--arch') ? archArg : process.arch;

async function download(url, file) {
	if (existsSync(file) && !force) return file;
	console.log(`↓ ${url}`);
	const res = await fetch(url, { headers: { 'user-agent': 'kinovna-desktop-build' } });
	if (!res.ok) throw new Error(`${url}: HTTP ${res.status}`);
	writeFileSync(file, Buffer.from(await res.arrayBuffer()));
	return file;
}

function extract(archive, target) {
	// pnpm may not preserve the execute permission (macOS, Linux)
	if (process.platform !== 'win32') chmodSync(sevenBin.path7za, 0o755);
	rmSync(target, { recursive: true, force: true });
	mkdirSync(target, { recursive: true });
	execFileSync(sevenBin.path7za, ['x', '-y', `-o${target}`, archive], { stdio: 'ignore' });
}

/** Archive of the pinned mpv build downloaded earlier (no GitHub API call needed). */
function cachedMpvArchive() {
	if (!existsSync(cache) || force) return null;
	const name = readdirSync(cache).find((n) => n.startsWith(`mpv-x86_64-${MPV_RELEASE}-git-`) && n.endsWith('.7z'));
	return name ? join(cache, name) : null;
}

async function mpvAsset() {
	const headers = { 'user-agent': 'kinovna-desktop-build', accept: 'application/vnd.github+json' };
	// without a token GitHub allows only 60 API requests an hour per IP (a shared runner hits that)
	const token = process.env.GITHUB_TOKEN || process.env.GH_TOKEN;
	if (token) headers.authorization = `Bearer ${token}`;
	const res = await fetch(`https://api.github.com/repos/shinchiro/mpv-winbuild-cmake/releases/tags/${MPV_RELEASE}`, { headers });
	if (!res.ok) throw new Error(`mpv release ${MPV_RELEASE}: HTTP ${res.status}`);
	const release = await res.json();
	// baseline x86-64 build (the -v3 builds need AVX2)
	const asset = release.assets.find((a) => /^mpv-x86_64-\d{8}-git-[0-9a-f]+\.7z$/.test(a.name));
	if (!asset) throw new Error(`mpv release ${MPV_RELEASE}: no x86_64 build`);
	return asset;
}

async function fetchMpv() {
	if (existsSync(join(mpvDir, 'mpv.exe')) && !force) {
		console.log('✓ mpv already present');
		return;
	}
	let archive = cachedMpvArchive();
	if (!archive) {
		const asset = await mpvAsset();
		archive = await download(asset.browser_download_url, join(cache, asset.name));
	}
	extract(archive, mpvDir);
	// only the player itself is needed
	for (const name of readdirSync(mpvDir)) {
		if (['installer', 'doc', 'updater.bat', 'mpv.com', 'mpv-register.bat', 'mpv-unregister.bat'].includes(name)) rmSync(join(mpvDir, name), { recursive: true, force: true });
	}
	console.log(`✓ mpv ${MPV_RELEASE} → ${mpvDir}`);
}

/** libmpv and the libraries it needs (IINA's Frameworks without Sparkle and Swift back-deploy). */
async function fetchLibmpv() {
	if (existsSync(join(mpvDir, 'libmpv.2.dylib')) && !force) {
		console.log('✓ libmpv already present');
		return;
	}
	const lipoArch = { arm64: 'arm64', x64: 'x86_64' }[arch];
	if (!lipoArch) throw new Error(`unsupported --arch ${arch}`);
	const dmg = await download(`https://github.com/iina/iina/releases/download/v${IINA_VERSION}/IINA.v${IINA_VERSION}.dmg`, join(cache, `IINA-${IINA_VERSION}.dmg`));
	const mount = join(cache, 'iina-mount');
	mkdirSync(mount, { recursive: true });
	execFileSync('hdiutil', ['attach', '-nobrowse', '-readonly', '-mountpoint', mount, dmg], { stdio: 'ignore' });
	try {
		const frameworks = join(mount, 'IINA.app', 'Contents', 'Frameworks');
		rmSync(mpvDir, { recursive: true, force: true });
		mkdirSync(mpvDir, { recursive: true });
		for (const name of readdirSync(frameworks)) {
			if (!name.endsWith('.dylib') || name.startsWith('libswift_')) continue;
			const file = join(mpvDir, name);
			execFileSync('lipo', [join(frameworks, name), '-thin', lipoArch, '-output', file]);
			// dependencies are `@rpath/…`, libmpv has no path of its own: look next to it
			try {
				execFileSync('install_name_tool', ['-add_rpath', '@loader_path', file], { stdio: 'ignore' });
			} catch {
				// the library already has the @loader_path path
			}
			execFileSync('codesign', ['--force', '--sign', '-', file], { stdio: 'ignore' });
		}
	} finally {
		execFileSync('hdiutil', ['detach', mount], { stdio: 'ignore' });
	}
	console.log(`✓ libmpv (IINA ${IINA_VERSION}, ${arch}) → ${mpvDir}`);
}

async function fetchUosc() {
	const scripts = join(configDir, 'scripts', 'uosc');
	if (existsSync(scripts) && !force) {
		console.log('✓ uosc already present');
		return;
	}
	const url = `https://github.com/tomasklaen/uosc/releases/download/${UOSC_VERSION}/uosc.zip`;
	const archive = await download(url, join(cache, `uosc-${UOSC_VERSION}.zip`));
	const tmp = join(cache, 'uosc');
	extract(archive, tmp);
	rmSync(scripts, { recursive: true, force: true });
	cpSync(join(tmp, 'scripts', 'uosc'), scripts, { recursive: true });
	cpSync(join(tmp, 'fonts'), join(configDir, 'fonts'), { recursive: true });
	rmSync(tmp, { recursive: true, force: true });
	console.log(`✓ uosc ${UOSC_VERSION} → ${scripts}`);
}

mkdirSync(cache, { recursive: true });
if (process.platform === 'win32') {
	await fetchMpv();
} else if (process.platform === 'darwin') {
	await fetchLibmpv();
} else {
	// bundle resource must exist; the app falls back to mpv from PATH when it is empty
	mkdirSync(mpvDir, { recursive: true });
	console.log('• not Windows: the system mpv is used (install it with your package manager)');
}
await fetchUosc();
