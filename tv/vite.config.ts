import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { readFileSync } from 'node:fs';
import { defineConfig, type Plugin } from 'vite';

const { version } = JSON.parse(readFileSync(new URL('./package.json', import.meta.url), 'utf8')) as { version: string };

// Kinovna server for `vite dev` in a desktop browser: the API has no CORS, so the dev server
// proxies it and the app connects to its own origin.
const server = process.env.KINOVNA_SERVER ?? 'http://127.0.0.1:8096';

// Oldest supported TVs: Samsung 2019 (Tizen 5, Chromium 63) and LG 2020 (webOS 5, Chromium 68).
const TARGET = ['chrome63'];

/**
 * `import.meta` is a syntax error before Chromium 64 and would break the whole bundle. With a
 * single bundle and no module preload it only feeds Vite's preload helper (`import.meta.url`)
 * and a feature check (`import.meta.resolve`), so the page URL and `undefined` are equivalent.
 */
function noImportMeta(): Plugin {
	return {
		name: 'kinovna-tv:no-import-meta',
		apply: 'build',
		applyToEnvironment: (environment) => environment.name === 'client',
		renderChunk(code) {
			if (!code.includes('import.meta')) return null;
			return code.replace(/import\.meta\.url/g, 'location.href').replace(/import\.meta\.resolve/g, 'undefined');
		},
		generateBundle(_, bundle) {
			for (const chunk of Object.values(bundle)) {
				if (chunk.type === 'chunk' && chunk.code.includes('import.meta')) {
					this.error(`${chunk.fileName}: unsupported import.meta left for old TVs`);
				}
			}
		}
	};
}

/**
 * Svelte scopes descendant selectors as `.a .b:where(.svelte-x)`. `:where()` exists only since
 * Chromium 88, older TVs drop the whole rule (e.g. card focus styles). Plain `.svelte-x` does
 * the same with a little more specificity. Fails the build if another too-new selector is left.
 */
function noWhereSelectors(): Plugin {
	const WHERE = /:where\((\.svelte-[a-z0-9]+)\)/g;
	const TOO_NEW = /:(where|is|has)\(/;
	return {
		name: 'kinovna-tv:no-where-selectors',
		apply: 'build',
		applyToEnvironment: (environment) => environment.name === 'client',
		generateBundle(_, bundle) {
			for (const file of Object.values(bundle)) {
				if (file.type !== 'asset' || !file.fileName.endsWith('.css')) continue;
				const css = String(file.source).replace(WHERE, '$1');
				const left = TOO_NEW.exec(css);
				if (left) this.error(`${file.fileName}: selector ${left[0]} is not supported by old TVs`);
				file.source = css;
			}
		}
	};
}

export default defineConfig({
	plugins: [
		sveltekit({
			compilerOptions: {
				runes: ({ filename }) => (filename.split(/[/\\]/).includes('node_modules') ? undefined : true)
			},
			// The app is packaged into .wgt/.ipk and opened from a local file: no web server, so
			// hash routing and relative asset paths (index.html is fixed up by scripts/package.mjs).
			adapter: adapter(),
			router: { type: 'hash' },
			paths: { relative: true },
			output: { bundleStrategy: 'single' }
		}),
		noImportMeta(),
		noWhereSelectors()
	],
	define: {
		__APP_VERSION__: JSON.stringify(version),
		// optional server address pre-filled on the connect screen (household builds, testing)
		__DEFAULT_SERVER__: JSON.stringify(process.env.KINOVNA_TV_SERVER ?? '')
	},
	build: {
		target: TARGET,
		cssTarget: TARGET,
		// TVs have slow storage and CPUs; one chunk loads faster than many small ones
		modulePreload: false
	},
	server: {
		proxy: {
			'/api': server,
			'/health': server,
			'/ready': server
		}
	}
});
