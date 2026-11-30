import vue from '@vitejs/plugin-vue';
import { defineConfig, loadEnv } from 'vite';

// 代理口径与 admin-web 保持一致：/api 前缀剥离后转发到后端。
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '');
  const upstreamHost = env.UPSTREAM_HOST || '127.0.0.1:6039';
  const upstreamUrl = /^https?:\/\//.test(upstreamHost)
    ? upstreamHost
    : `http://${upstreamHost}`;

  return {
    plugins: [vue()],
    build: { target: 'es2022' },
    // 本地源码包不预打包：@nail/experience-viewer 的入口就是 ../packages/nail-viewer/src/index.ts，
    // 预打包会把它缓存进 node_modules/.vite/deps，改了包里的导出后 dev server 仍用旧副本
    // （实测报 "does not provide an export named 'nailMesh'"，且加了新方法也看不到）。
    // 排除之后它按源码即时编译，改包即生效，不必再手删缓存。
    optimizeDeps: { exclude: ['@nail/experience-viewer'] },
    server: {
      host: true,
      port: 5677,
      // 刻意不下发 COOP/COEP：多线程 WASM 虽需要跨源隔离，但隔离态下 emscripten 的
      // pthread worker 去拉 glue .mjs 会被 ERR_BLOCKED_BY_RESPONSE 挡住（实测），
      // 端侧分割整条 WASM 路径挂掉；而 WebGPU 不需要隔离就快一个数量级。详见
      // src/tryon/segmenter.ts 顶部说明。
      // public/models 下的权重/模型由 scripts/copy-*.mjs 在 dev 启动前拷贝；
      // 若拷贝时 dev server 仍在运行，Windows 上会对同一文件加锁（EBUSY 直接崩进程）。
      // public/test 是本地验证样图/对拍页（gitignored），工具链同样会边跑边写，一并忽略。
      watch: { ignored: ['**/public/models/**', '**/public/test/**'] },
      proxy: {
        '/api': {
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/api/, ''),
          target: upstreamUrl,
        },
      },
    },
  };
});
