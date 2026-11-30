import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';
import { createServer } from 'vite';
import vue from '@vitejs/plugin-vue';

const root = fileURLToPath(new URL('.', import.meta.url));
const server = await createServer({
  configFile: false,
  root,
  plugins: [vue()],
  resolve: { alias: [
    { find: '#/api/request', replacement: resolve(root, 'request-fixture.ts') },
    { find: '@vben/common-ui', replacement: resolve(root, 'page.ts') },
    { find: '#', replacement: resolve(root, '../../src') },
  ] },
  css: { postcss: {} },
  server: { host: '127.0.0.1', port: 5666, strictPort: true, fs: { allow: [resolve(root, '../../../../..')] } },
});
await server.listen();
server.printUrls();
