import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import { createRequire } from 'node:module'
import ts from 'typescript'
import { computed, nextTick, reactive, ref, watch } from 'vue'

function compile(text) {
  const source = ts.createSourceFile('region.ts', text, ts.ScriptTarget.Latest, true)
  const printer = ts.createPrinter()
  const body = source.statements.filter(s => !ts.isImportDeclaration(s)).map(s => printer.printNode(ts.EmitHint.Unspecified, s, source)).join('\n')
  return ts.transpileModule(body, { compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS } }).outputText
}
const shared = {}
vm.runInNewContext(compile(readFileSync(new URL('../../packages/nail-source-region/src/index.ts', import.meta.url), 'utf8')), { exports: shared })
const flush = async () => { await nextTick(); await new Promise(resolve => setImmediate(resolve)) }

function editor(platform = 'H5', info = { width: 2048, height: 1024, path: 'image', orientation: 'up' }, browser = {}) {
  const props = reactive({ src: 'source-1', disabled: false }), emitted = [], draws = []
  let unload, pendingInfo
  const canvas = id => new Proxy({}, { get: (_, method) => (...args) => {
    draws.push({ id, method, args })
    if (method === 'draw') args[1]?.()
  } })
  const uni = {
    createCanvasContext: canvas,
    getImageInfo: ({ success, fail }) => { if (info) success(info); else pendingInfo = { success, fail } },
    createSelectorQuery: () => {
      const query = { in: () => query, select: () => query, boundingClientRect: cb => { cb({ width: 400 }); return query }, exec() {} }
      return query
    }
  }
  let script = readFileSync(new URL('../src/pages-sub/experience/source-region-editor.vue', import.meta.url), 'utf8').split('<script setup lang="ts">')[1].split('</script>')[0]
  if (platform !== 'MP-WEIXIN') script = script.replace(/\/\/ #ifdef MP-WEIXIN[\s\S]*?\/\/ #endif/g, '')
  const page = vm.runInNewContext(compile(script) + '\n;({points, dimensions, ready, loading, failure, confirmed, zoom, pan, tool, bounds, validation, begin, move, end, cancel, undo, clear, changeZoom, confirm, loadImage})', {
    ...shared, ref, computed, watch, nextTick,
    getCurrentInstance: () => ({ uid: 1, proxy: {} }),
    defineProps: () => props, defineEmits: () => (...args) => emitted.push(args),
    onBeforeUnmount: fn => { unload = fn }, uni, Error, ...browser
  })
  return { page, props, emitted, draws, uni, unload: () => unload(), pending: () => pendingInfo }
}
function tap(page, x, y) {
  page.begin({ touches: [{ x, y }] })
  page.end({ changedTouches: [{ x, y }] })
}
function triangle(page) { tap(page, 80, 150); tap(page, 320, 150); tap(page, 200, 260) }

test('共享校验：交叉/退化/重复/越界/点数限制，256px 下限按原图', () => {
  const square = [[0.1, 0.1], [0.9, 0.1], [0.9, 0.9], [0.1, 0.9]]
  assert.equal(shared.regionError(square, 1000, 1000), '')
  assert.equal(shared.regionError(square.toReversed(), 1000, 1000), '')
  assert.match(shared.regionError([[0.1, 0.1], [0.9, 0.9], [0.1, 0.9], [0.9, 0.1]], 1000, 1000), /交叉/)
  assert.match(shared.regionError([[0.1, 0.1], [0.5, 0.5], [0.9, 0.9]], 1000, 1000), /没有形成/)
  assert.match(shared.regionError([[0.1, 0.1], [0.1, 0.1], [0.9, 0.9]], 1000, 1000), /重合/)
  assert.match(shared.regionError([[NaN, 0.1], [0.9, 0.1], [0.9, 0.9]], 1000, 1000), /超出/)
  assert.match(shared.regionError(square.slice(0, 2), 1000, 1000), /至少/)
  assert.match(shared.regionError(Array(129).fill([0.1, 0.1]), 1000, 1000), /最多/)
  assert.match(shared.regionError(square, 300, 300), /至少 256/)
  assert.equal(shared.regionError(square, 320, 320), '')
})

test('画布留白不加点；预览先裁轮廓再绘原图，明确确认并拷贝归一化坐标', async () => {
  const h = editor(); await flush()
  assert.equal(h.page.ready.value, true)
  tap(h.page, 80, 20)
  assert.equal(h.page.points.value.length, 0)
  triangle(h.page)
  assert.equal(h.page.validation.value, '')
  assert.equal(h.emitted.at(-1)[1], undefined)
  h.page.confirm()
  const region = h.emitted.at(-1)[1]
  assert.equal(region.confirmed, true)
  assert.deepEqual(Array.from(region.points, p => Array.from(p)), [[0.2, 0.25], [0.8, 0.25], [0.5, 0.8]])
  const preview = h.draws.filter(d => d.id === 'region-preview-1')
  const clip = preview.findIndex(d => d.method === 'clip')
  assert.ok(clip >= 0)
  assert.equal(preview[clip + 1].method, 'drawImage')
  h.page.points.value[0][0] = 0.3
  assert.equal(region.points[0][0], 0.2)
})

test('拖点/撤销/清空取消确认；放大和平移保留源图坐标及确认', async () => {
  const h = editor(); await flush(); triangle(h.page); h.page.confirm()
  const before = JSON.stringify(h.page.points.value)
  h.page.changeZoom({ detail: { value: 2 } })
  h.page.tool.value = 'pan'
  h.page.begin({ touches: [{ x: 200, y: 200 }] })
  h.page.move({ touches: [{ x: 230, y: 210 }] })
  h.page.end({ changedTouches: [{ x: 230, y: 210 }] })
  assert.equal(JSON.stringify(h.page.points.value), before)
  assert.equal(h.page.confirmed.value, true)
  h.page.tool.value = 'outline'
  // 放大后的第一点：原图盒左=-170, top=0，点坐标[-10,100]。
  h.page.changeZoom({ detail: { value: 1 } })
  h.page.begin({ touches: [{ x: 80, y: 150 }] })
  h.page.move({ touches: [{ x: 90, y: 160 }] })
  h.page.end({ changedTouches: [{ x: 90, y: 160 }] })
  assert.equal(h.page.confirmed.value, false)
  assert.equal(h.emitted.at(-1)[1], undefined)
  assert.equal(h.page.points.value.length, 3)
  h.page.confirm(); h.page.undo()
  assert.equal(h.page.confirmed.value, false)
  h.page.clear()
  assert.equal(h.page.points.value.length, 0)
})

test('未形成有效选区、禁用状态、加载失败不得确认或加点', async () => {
  const h = editor(); await flush()
  h.page.confirm(); assert.equal(h.page.confirmed.value, false)
  h.props.disabled = true; triangle(h.page)
  assert.equal(h.page.points.value.length, 0)
  const failed = editor('H5', null)
  failed.pending().fail({ errMsg: 'network' }); await flush()
  assert.equal(failed.page.ready.value, false)
  assert.match(failed.page.failure.value, /加载失败/)
  failed.page.confirm(); assert.equal(failed.page.confirmed.value, false)
})

test('换图丢弃旧加载响应，清除点和确认；卸载后不更新画布', async () => {
  const h = editor('H5', null), first = h.pending()
  h.props.src = 'source-2'; await nextTick()
  const second = h.pending()
  first.success({ width: 999, height: 999, path: 'old' }); await flush()
  assert.equal(h.page.ready.value, false)
  second.success({ width: 2048, height: 1024, path: 'new' }); await flush()
  triangle(h.page); h.page.confirm()
  h.props.src = 'source-3'; await nextTick()
  assert.equal(h.page.points.value.length, 0)
  assert.equal(h.page.confirmed.value, false)
  const pending = h.pending(), count = h.draws.length
  h.unload(); pending.success({ width: 2048, height: 1024, path: 'late' }); await flush()
  assert.equal(h.draws.length, count)
})

test('小程序非正向 EXIF 在方向实测前提示，不提交可能错位的轮廓', async () => {
  const h = editor('MP-WEIXIN', { width: 1024, height: 2048, path: 'rotated', orientation: 'right' }); await flush()
  assert.equal(h.page.ready.value, false)
  assert.match(h.page.failure.value, /旋转或镜像/)
  h.page.confirm()
  assert.equal(h.page.confirmed.value, false)
})

test('H5 首次绘制等待布局完成，等待期间卸载不再画入失效画布', async () => {
  const frames = []
  const browser = { requestAnimationFrame: fn => frames.push(fn) }
  const h = editor('H5', undefined, browser); await flush()
  assert.equal(h.draws.length, 0)
  frames.shift()(); await flush()
  assert.equal(h.draws.length, 0)
  frames.shift()(); await flush()
  assert.ok(h.draws.some(d => d.method === 'drawImage'))
  h.props.src = 'source-2'; await flush()
  const count = h.draws.length
  h.unload()
  frames.shift()(); frames.shift()(); await flush()
  assert.equal(h.draws.length, count)
})

test('Vite 的共享运行时解析与消费者 Vue 版本一致', () => {
  const url = new URL('../vite.config.ts', import.meta.url)
  const exports = {}
  const script = readFileSync(url, 'utf8').replaceAll('import.meta.url', JSON.stringify(url.href))
  vm.runInNewContext(compile(script), { exports, createRequire, uni: () => ({}), defineConfig: value => value })
  const sharedPath = exports.default.resolve.alias['@vue/shared']
  const sharedRequire = createRequire(sharedPath)
  const localRequire = createRequire(url)
  assert.equal(sharedRequire('../package.json').version, localRequire('vue/package.json').version)
})
