// Packages the built app (`build/`) for the TVs:
//   node scripts/package.mjs webos   → dist/cz.kinovna.tv_<version>_all.ipk   (ares-package)
//   node scripts/package.mjs tizen   → dist/Kinovna.wgt                       (tizen package)
//
// The version comes from package.json. Icons are rendered from the Kinovna logo.
// Tizen signs with the security profile from TIZEN_PROFILE (default "kinovna-samsung"), created in
// Tizen Certificate Manager (a Samsung certificate is needed for real TVs).

import { Resvg } from '@resvg/resvg-js';
import { execFileSync } from 'node:child_process';
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const build = join(root, 'build');
const dist = join(root, 'dist');
const { version } = JSON.parse(readFileSync(join(root, 'package.json'), 'utf8'));
const isWindows = process.platform === 'win32';

const LOGO = (size, background) => `<svg xmlns="http://www.w3.org/2000/svg" width="${size[0]}" height="${size[1]}" viewBox="0 0 ${size[0]} ${size[1]}">
<rect width="100%" height="100%" fill="${background}"/>
<g transform="translate(${size[0] / 2 - Math.min(...size) * 0.3} ${size[1] / 2 - Math.min(...size) * 0.3}) scale(${(Math.min(...size) * 0.6) / 32})">
<rect width="32" height="32" rx="8" fill="#181822"/>
<path d="M9 8v16M9 16l9-8M12.5 13.5 21 24" stroke="#f5b83d" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" fill="none"/>
</g></svg>`;

function png(file, width, height, background = '#07070b') {
	const image = new Resvg(LOGO([width, height], background)).render().asPng();
	writeFileSync(file, image);
}

/** Fresh copy of the build in dist/<platform>/app. */
function stage(platform) {
	if (!existsSync(join(build, 'index.html'))) throw new Error('build/ is missing, run `vite build` first');
	const app = join(dist, platform, 'app');
	rmSync(join(dist, platform), { recursive: true, force: true });
	mkdirSync(app, { recursive: true });
	cpSync(build, app, { recursive: true });
	// SvelteKit writes absolute `/_app/…` paths into the SPA page; the TV opens it from a local
	// file, where they would point to the file system root
	const index = join(app, 'index.html');
	writeFileSync(index, readFileSync(index, 'utf8').replace(/(["(])\/_app\//g, '$1./_app/'));
	return app;
}

/** Runs a CLI tool (`.cmd`/`.bat` wrappers on Windows need a shell). */
function run(command, args, cwd) {
	console.log(`> ${command} ${args.join(' ')}`);
	execFileSync(command, args, { cwd, stdio: 'inherit', shell: isWindows });
}

function webos() {
	const app = stage('webos');
	const info = JSON.parse(readFileSync(join(root, 'platforms/webos/appinfo.json'), 'utf8'));
	info.version = version;
	writeFileSync(join(app, 'appinfo.json'), JSON.stringify(info, null, '\t'));
	png(join(app, 'icon.png'), 80, 80);
	png(join(app, 'largeIcon.png'), 130, 130);
	png(join(app, 'splash.png'), 1920, 1080);
	run('ares-package', [app, '-o', dist, '--no-minify'], root);
	console.log(`webOS: ${join(dist, `${info.id}_${version}_all.ipk`)}`);
}

/** Tizen CLI: on PATH, or the default Tizen Studio location. */
function tizenCli() {
	const candidates = [
		process.env.TIZEN_STUDIO && join(process.env.TIZEN_STUDIO, 'tools/ide/bin', isWindows ? 'tizen.bat' : 'tizen'),
		join(homedir(), 'tizen-studio/tools/ide/bin', isWindows ? 'tizen.bat' : 'tizen'),
		isWindows ? 'C:\\tizen-studio\\tools\\ide\\bin\\tizen.bat' : null
	].filter(Boolean);
	return candidates.find((c) => existsSync(c)) ?? 'tizen';
}

function tizen() {
	const app = stage('tizen');
	const config = readFileSync(join(root, 'platforms/tizen/config.xml'), 'utf8').replace(/(<widget[^>]*\sversion=")[^"]*"/, `$1${version}"`);
	writeFileSync(join(app, 'config.xml'), config);
	// Samsung web APIs (productinfo, avplay) are loaded from the TV firmware
	const index = join(app, 'index.html');
	writeFileSync(index, readFileSync(index, 'utf8').replace('<head>', '<head>\n\t\t<script src="$WEBAPIS/webapis/webapis.js"></script>'));
	png(join(app, 'icon.png'), 512, 423);
	const profile = process.env.TIZEN_PROFILE ?? 'kinovna-samsung';
	run(tizenCli(), ['package', '-t', 'wgt', '-s', profile, '--', app], root);
	const wgt = readdirSync(app).find((f) => f.endsWith('.wgt'));
	if (!wgt) throw new Error('tizen package produced no .wgt');
	cpSync(join(app, wgt), join(dist, 'Kinovna.wgt'));
	rmSync(join(app, wgt));
	console.log(`Tizen: ${join(dist, 'Kinovna.wgt')}`);
}

const targets = { webos, tizen };
const requested = process.argv.slice(2);
if (requested.length === 0 || requested.some((t) => !targets[t])) {
	console.error('usage: node scripts/package.mjs <webos|tizen>...');
	process.exit(1);
}
for (const target of requested) targets[target]();
