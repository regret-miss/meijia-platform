import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'
import { createRequire } from 'node:module'

// 从消费者 Vue 的实际安装目录解析，避免命中上层工作区的其他 Vue 版本。
const consumerRequire = createRequire(import.meta.url)
const vueRequire = createRequire(consumerRequire.resolve('vue/package.json'))

export default defineConfig({
  plugins: [uni()],
  resolve: {
    alias: { '@vue/shared': vueRequire.resolve('@vue/shared/dist/shared.esm-bundler.js') }
  }
})
