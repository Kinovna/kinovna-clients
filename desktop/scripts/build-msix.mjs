// MSIX package for the Microsoft Store from the release build of the app:
//   pnpm --filter desktop package:msix          (tauri build --no-bundle + this script)
//   node scripts/build-msix.mjs [--out <dir>] [--test-sign]
// Takes kinovna-desktop.exe, mpv\ and mpv-config\ from <CARGO_TARGET_DIR or src-tauri/target>\release
// (same input as build-installer.mjs), adds msix/AppxManifest.xml and msix/Assets and writes
// kinovna-desktop-<version>-windows-x64.msix to --out (default src-tauri/target/release/msix).
//
// The package is unsigned: Partner Center signs it during certification. --test-sign signs it with
// a self-signed certificate (created in .cache, subject = publisher from msix/store.json) so it can
// be installed locally after trusting that certificate (see docs in kinovna-internal).
// Identity values come from msix/store.json, or the env vars MSSTORE_IDENTITY_NAME,
// MSSTORE_PUBLISHER and MSSTORE_PUBLISHER_NAME.

import { execFileSync } from 'node:child_process';
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { APP_FILES, arg, cache, checkReleaseBuild, root, source, version } from './release-build.mjs';

const out = resolve(arg('--out') ?? join(source, 'msix'));
const testSign = process.argv.includes('--test-sign');
checkReleaseBuild('the MSIX package');

if (!/^\d+\.\d+\.\d+$/.test(version)) throw new Error(`version ${version} is not x.y.z`);
const store = JSON.parse(readFileSync(join(root, 'msix', 'store.json'), 'utf8'));
const values = {
	identityName: process.env.MSSTORE_IDENTITY_NAME || store.identityName,
	publisher: process.env.MSSTORE_PUBLISHER || store.publisher,
	publisherDisplayName: process.env.MSSTORE_PUBLISHER_NAME || store.publisherDisplayName,
	displayName: store.displayName,
	// the Store requires the fourth part to be 0
	version: `${version}.0`
};
const missing = Object.entries(values).filter(([, v]) => !v).map(([k]) => k);
if (missing.length) {
	throw new Error(`msix/store.json: fill in ${missing.join(', ')} from Partner Center (Product identity)`);
}

/** Newest Windows SDK tool (makeappx, signtool), or PATH. */
function sdkTool(name) {
	const kits = join(process.env['ProgramFiles(x86)'] ?? 'C:\\Program Files (x86)', 'Windows Kits', '10', 'bin');
	const versions = existsSync(kits) ? readdirSync(kits).filter((v) => /^10\./.test(v)).sort().reverse() : [];
	for (const v of versions) {
		const path = join(kits, v, 'x64', `${name}.exe`);
		if (existsSync(path)) return path;
	}
	return name;
}

const escapeXml = (text) => text.replace(/[<>&"']/g, (c) => `&#${c.charCodeAt(0)};`);
const layout = join(cache, 'msix-layout');
rmSync(layout, { recursive: true, force: true });
mkdirSync(layout, { recursive: true });
for (const path of APP_FILES) cpSync(join(source, path), join(layout, path), { recursive: true });
cpSync(join(root, 'msix', 'Assets'), join(layout, 'Assets'), { recursive: true });
const manifest = readFileSync(join(root, 'msix', 'AppxManifest.xml'), 'utf8').replace(/\{\{(\w+)\}\}/g, (match, key) => {
	if (!(key in values)) throw new Error(`AppxManifest.xml: unknown placeholder ${match}`);
	return escapeXml(values[key]);
});
writeFileSync(join(layout, 'AppxManifest.xml'), manifest);

mkdirSync(out, { recursive: true });
const msix = join(out, `kinovna-desktop-${version}-windows-x64.msix`);
execFileSync(sdkTool('makeappx'), ['pack', '/d', layout, '/p', msix, '/o', '/h', 'SHA256'], { stdio: 'inherit' });

if (testSign) {
	// self-signed certificate with the publisher as subject (the package will not install otherwise)
	const pfx = join(cache, 'msix-test.pfx');
	if (!existsSync(pfx)) {
		const script = [
			`$c = New-SelfSignedCertificate -Type Custom -Subject '${values.publisher.replaceAll("'", "''")}'`,
			`-KeyUsage DigitalSignature -FriendlyName 'Kinovna MSIX test' -CertStoreLocation Cert:\\CurrentUser\\My`,
			`-TextExtension @('2.5.29.37={text}1.3.6.1.5.5.7.3.3', '2.5.29.19={text}');`,
			`Export-PfxCertificate -Cert $c -FilePath '${pfx}' -Password (ConvertTo-SecureString -String kinovna -Force -AsPlainText) | Out-Null;`,
			`Export-Certificate -Cert $c -FilePath '${join(cache, 'msix-test.cer')}' | Out-Null`
		].join(' ');
		execFileSync('powershell', ['-NoProfile', '-Command', script], { stdio: 'inherit' });
	}
	execFileSync(sdkTool('signtool'), ['sign', '/fd', 'SHA256', '/f', pfx, '/p', 'kinovna', msix], { stdio: 'inherit' });
	console.log(`  test certificate: ${join(cache, 'msix-test.cer')} (import into "Trusted People" to install)`);
}
console.log(`✓ ${msix}`);
