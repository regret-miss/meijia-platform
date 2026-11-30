import { readdir, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';

// A successful bundler exit alone does not guarantee browser-compatible output.
const directory = new URL('../dist/js/', import.meta.url);
for (const file of await readdir(directory)) {
  if (!file.endsWith('.js')) continue;
  const content = await readFile(new URL(file, directory), 'utf8');
  if (
    /createJiti|node_modules\/\.pnpm\/jiti|__vite-browser-external/.test(
      content,
    )
  ) {
    throw new Error(
      `Node-only dependency in browser output: ${fileURLToPath(new URL(file, directory))}`,
    );
  }
}
console.log('Browser build check passed: no Node-only stubs.');
