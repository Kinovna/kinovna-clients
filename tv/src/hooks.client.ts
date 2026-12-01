// Polyfills for the oldest TVs (Chromium 63/68). Syntax is lowered by the build target; these
// are runtime APIs used by Svelte, SvelteKit and the shared packages. Loaded before the first
// page renders. `globalThis` and `queueMicrotask` are shimmed even earlier in app.html.
import 'core-js/stable/array/at';
import 'core-js/stable/array/flat';
import 'core-js/stable/array/flat-map';
import 'core-js/stable/object/from-entries';
import 'core-js/stable/object/has-own';
import 'core-js/stable/promise/all-settled';
import 'core-js/stable/promise/any';
import 'core-js/stable/string/replace-all';
import 'core-js/stable/string/match-all';
import 'core-js/stable/structured-clone';
