import { createHash } from 'node:crypto';
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join, relative } from 'node:path';
import { defineConfig, type Plugin } from 'vite';

/**
 * Writes dist/sw.js after the build: it precaches every built file, so the app opens offline once installed.
 * The cache name is a hash of the files: a new build replaces the old cache.
 */
function serviceWorker(): Plugin {
  let outDir = 'dist';
  return {
    name: 'malmostosa-sw',
    apply: 'build',
    configResolved(c) { outDir = c.build.outDir; },
    closeBundle() {
      const files: string[] = [];
      const walk = (dir: string) => {
        for (const f of readdirSync(dir)) {
          const p = join(dir, f);
          if (statSync(p).isDirectory()) walk(p);
          else if (f !== 'sw.js') files.push(relative(outDir, p).split('\\').join('/'));
        }
      };
      walk(outDir);
      files.sort();
      const hash = createHash('sha256');
      for (const f of files) hash.update(f).update(readFileSync(join(outDir, f)));
      const version = hash.digest('hex').slice(0, 12);
      const template = readFileSync('src/sw.js', 'utf-8');
      writeFileSync(join(outDir, 'sw.js'), template.replace('__VERSION__', version).replace('__FILES__', JSON.stringify(['./', ...files.map((f) => './' + f)])));
    },
  };
}

/** The built app talks to nobody: only its own files may load (added at build: the dev server injects styles). */
const CSP = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; font-src 'self'; " +
  "connect-src 'self'; worker-src 'self'; manifest-src 'self'; object-src 'none'; base-uri 'self'; form-action 'none'";

function csp(): Plugin {
  return {
    name: 'malmostosa-csp',
    apply: 'build',
    transformIndexHtml: () => [{ tag: 'meta', attrs: { 'http-equiv': 'Content-Security-Policy', content: CSP }, injectTo: 'head-prepend' }],
  };
}

export default defineConfig({
  // relative paths: the build works under any subpath (it ships under /Malmostosa/app/)
  base: './',
  build: { target: ['safari16.4', 'es2022'], assetsInlineLimit: 0 },
  server: { fs: { allow: ['..'] } },
  plugins: [csp(), serviceWorker()],
});
