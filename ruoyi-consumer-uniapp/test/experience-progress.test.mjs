import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import ts from 'typescript'
import { computed, ref, watch } from 'vue'

// 执行页面自身的逻辑，替换网络、生命周期与时钟，检查真实的异步竞争。
function compile(text) {
  const file = ts.createSourceFile('page.ts', text, ts.ScriptTarget.Latest, true)
  const printer = ts.createPrinter()
  const body = file.statements.filter(s => !ts.isImportDeclaration(s)).map(s => printer.printNode(ts.EmitHint.Unspecified, s, file)).join('\n')
  return ts.transpileModule(body, { compilerOptions: { target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS } }).outputText
}
const source = readFileSync(new URL('../src/pages-sub/experience/index.vue', import.meta.url), 'utf8').split('<script setup lang="ts">')[1].split('</script>')[0]
const flush = () => new Promise(resolve => setImmediate(resolve))
const task = (status, asset = null) => ({ taskId: 'task-1', designId: '2108415671409885185', status, quickAssetId: asset, enhancedAssetId: null, canRetry: false })
function harness() {
  const hooks = {}, timers = new Map(), calls = [], state = { tasks: [task('QUICK_BUILDING')], designs: [{ designId: '2061000000000001401', title: '测试设计' }] }
  let timerId = 0, requestId = 0
  const context = {
    Error,
    ref, computed, watch, onShow: fn => { hooks.show = fn }, onHide: fn => { hooks.hide = fn }, onUnload: fn => { hooks.unload = fn },
    setTimeout: fn => { timers.set(++timerId, fn); return timerId }, clearTimeout: id => timers.delete(id),
    listExperienceDesigns: async () => state.designs,
    listExperienceTasks: async () => state.tasks,
    createExperienceTask: async (input, key) => { calls.push({ input, key }); if (state.failCreate) throw new Error('network'); return task('QUICK_BUILDING') },
    retryExperienceTask: async () => task('ENHANCEMENT_QUEUED', 'quick'),
    experienceViewerUrl: id => id ? `viewer/${id}` : '', genRequestId: () => `key-${++requestId}`,
    showError: () => {}, statusTagClass: () => '', uni: { showToast() {}, showModal() {}, navigateTo() {} }
  }
  const page = vm.runInNewContext(compile(source) + '\n;({tasks, designs, designIndex, modelIndex, materialIndex, policyIndex, sourceMode, sourceRegion, sourceReady, MODELS, MATERIALS, loadError, loading, onCreate, onView3d, load, viewerLink})', context)
  return { page, hooks, timers, state, calls, context }
}

test('快速版就绪自动显示入口，待审核继续刷新，发布后停止', async () => {
  const h = harness(); h.hooks.show(); await flush()
  assert.equal(h.timers.size, 1)
  h.state.tasks = [task('REVIEW_PENDING', 'quick')]
  await [...h.timers.values()][0](); await flush()
  assert.equal(h.page.viewerLink(h.page.tasks.value[0]), 'viewer/quick')
  assert.equal(h.timers.size, 1)
  h.state.tasks = [{ ...task('PUBLISHED', 'quick'), enhancedAssetId: 'enhanced' }]
  await [...h.timers.values()][0](); await flush()
  assert.equal(h.page.viewerLink(h.page.tasks.value[0]), 'viewer/enhanced')
  assert.equal(h.timers.size, 0)
})

test('隐藏清除轮询且丢弃旧响应，返回重新加载；断网保留已有入口', async () => {
  const h = harness(); h.hooks.show(); await flush()
  let resolveOld
  h.context.listExperienceTasks = () => new Promise(resolve => { resolveOld = resolve })
  const pending = h.page.load(false)
  h.hooks.hide(); assert.equal(h.timers.size, 0)
  h.context.listExperienceTasks = async () => [task('PUBLISHED', 'new')]
  h.hooks.show(); await flush()
  resolveOld([task('QUICK_BUILDING')]); await pending
  assert.equal(h.page.tasks.value[0].quickAssetId, 'new')
  h.context.listExperienceTasks = async () => { throw new Error('offline') }
  await h.page.load(false)
  assert.equal(h.page.tasks.value[0].quickAssetId, 'new')
  assert.equal(h.page.loadError.value, 'offline')
  assert.equal(h.timers.size, 0)
})

test('长设计 ID 原样传递，失败重试复用幂等键，选择消失不替换为另一款', async () => {
  const h = harness(); h.hooks.show(); await flush()
  h.state.failCreate = true
  await h.page.onCreate(); await h.page.onCreate()
  assert.equal(h.calls.length, 2)
  assert.equal(h.calls[0].input.designId, '2061000000000001401')
  assert.equal(h.calls[0].key, h.calls[1].key)
  h.state.designs = [{ designId: '2061000000000001402', title: '另一款' }]
  await h.page.load()
  assert.equal(h.page.designIndex.value, -1)
  await h.page.onCreate(); assert.equal(h.calls.length, 2)
})

test('API 使用显式幂等头且不转换设计 ID', async () => {
  const api = readFileSync(new URL('../src/api/experience.ts', import.meta.url), 'utf8').replaceAll('import.meta.env', 'env')
  const exports = {}, calls = []
  vm.runInNewContext(compile(api), { exports, env: {}, request: (...args) => { calls.push(args); return Promise.resolve({}) } })
  const input = { designId: '2061000000000001401', baseModel: 'SQUARE_SHORT', material: 'GLOSS', enhancementPolicy: 'QUICK' }
  await exports.createExperienceTask(input, 'same-request')
  assert.equal(calls[0][2].designId, input.designId)
  assert.equal(calls[0][3].header['X-Request-Id'], 'same-request')
})

test('提交中重复点击不重复请求，离开后返回结果不重新启动轮询', async () => {
  const h = harness(); h.hooks.show(); await flush()
  let complete, count = 0
  h.context.createExperienceTask = () => { count++; return new Promise(resolve => { complete = resolve }) }
  const pending = h.page.onCreate()
  await h.page.onCreate()
  assert.equal(count, 1)
  h.hooks.unload()
  complete(task('QUICK_BUILDING'))
  await pending
  assert.equal(h.timers.size, 0)
})

test('生成菜单仅开放四款支持甲型，中文标签提交原枚举，默认仍为中椭圆', async () => {
  const h = harness(); h.hooks.show(); await flush()
  const expected = [
    ['SQUARE_SHORT', '短方圆'], ['OVAL_MEDIUM', '中椭圆'],
    ['SQUARE_LONG', '长方圆'], ['OVAL_LONG', '长椭圆']
  ]
  assert.deepEqual(Array.from(h.page.MODELS, m => [m.key, m.label]), expected)
  await h.page.onCreate()
  assert.equal(h.calls[0].input.baseModel, 'OVAL_MEDIUM')
  for (let i = 0; i < expected.length; i++) {
    h.page.modelIndex.value = i
    await h.page.onCreate()
    assert.equal(h.calls.at(-1).input.baseModel, expected[i][0])
  }
  const materials = [['GLOSS', '亮面'], ['MATTE', '磨砂'], ['GOLD', '金属'], ['GLITTER', '闪粉'], ['RELIEF', '浮雕']]
  assert.deepEqual(Array.from(h.page.MATERIALS, m => [m.key, m.label]), materials)
  for (let i = 0; i < materials.length; i++) {
    h.page.materialIndex.value = i
    await h.page.onCreate()
    assert.equal(h.calls.at(-1).input.material, materials[i][0])
  }
})

function viewerApi(viewer = 'https://viewer.example/3d') {
  const api = readFileSync(new URL('../src/api/experience.ts', import.meta.url), 'utf8').replaceAll('import.meta.env', 'env')
  const exports = {}
  vm.runInNewContext(compile(api), {
    exports, env: { VITE_VIEWER_URL: viewer },
    apiBaseUrl: () => 'https://api.example', getSiteKey: () => 'wechat-mini', getToken: () => 'test+/=&token'
  })
  return exports.experienceViewerUrl
}

function webviewHarness(experienceViewerUrl, platform) {
  let onLoad, redirected
  let script = readFileSync(new URL('../src/pages-sub/experience/webview.vue', import.meta.url), 'utf8').split('<script setup lang="ts">')[1].split('</script>')[0]
  if (platform === 'MP-WEIXIN') script = script.replace(/\/\/ #ifdef H5[\s\S]*?\/\/ #endif/g, '')
  const page = vm.runInNewContext(compile(script) + '\n;({url, error})', {
    ref: value => ({ value }), onLoad: fn => { onLoad = fn }, experienceViewerUrl,
    window: { location: { replace: url => { redirected = url } } }
  })
  return { page, load: query => onLoad(query), redirected: () => redirected }
}

test('任务 → 壳页 → Viewer 保留任务的真实长编号和会话，兼容已有查询参数', () => {
  for (const platform of ['H5', 'MP-WEIXIN']) {
    const h = harness(), api = viewerApi('https://viewer.example/3d?theme=light')
    h.context.experienceViewerUrl = api
    let route
    h.context.uni.navigateTo = ({ url }) => { route = url }
    // 当前选中的设计与历史任务不同，必须传任务的设计编号。
    h.page.designs.value = [{ designId: '2108415671409885186' }]
    const published = { ...task('PUBLISHED', 'quick'), enhancedAssetId: 'enhanced' }
    h.page.onView3d(published)
    const shell = webviewHarness(api, platform)
    shell.load(Object.fromEntries(new URL(route, 'https://consumer.example').searchParams))
    assert.equal(shell.page.error.value, '')
    const url = new URL(shell.page.url.value)
    assert.equal(url.searchParams.get('designId'), '2108415671409885185')
    assert.equal(url.searchParams.get('assetId'), 'enhanced')
    assert.equal(url.searchParams.get('token'), 'test+/=&token')
    assert.equal(url.searchParams.get('siteKey'), 'wechat-mini')
    assert.equal(url.searchParams.get('theme'), 'light')
    assert.equal(url.searchParams.get('manifest'), 'https://api.example/open/nail/experience-3d-assets/enhanced/viewer-manifest')
    assert.equal(h.page.viewerLink(published), url.href)
    assert.equal(shell.redirected(), platform === 'H5' ? shell.page.url.value : undefined)
  }
})

test('旧的仅资产链接仍可打开，异常或已丢精度的设计编号不能继续跳转', () => {
  const api = viewerApi()
  const old = webviewHarness(api, 'H5')
  old.load({ assetId: 'old-asset' })
  assert.equal(old.page.error.value, '')
  assert.equal(new URL(old.redirected()).searchParams.has('designId'), false)
  for (const designId of ['', 'abc', '0', '-1', '1.2', '1e18', Number('2108415671409885185')]) {
    assert.equal(api('asset', designId), '')
    const shell = webviewHarness(api, 'H5')
    shell.load({ assetId: 'asset', designId })
    assert.match(shell.page.error.value, /设计编号格式异常/)
    assert.equal(shell.redirected(), undefined)
    const h = harness()
    let navigated = false, error = ''
    h.context.uni.navigateTo = () => { navigated = true }
    h.context.showError = message => { error = message }
    h.page.onView3d({ ...task('PUBLISHED', 'asset'), designId })
    assert.equal(navigated, false)
    assert.match(error, /设计编号格式异常/)
  }
  const unavailable = webviewHarness(viewerApi(''), 'H5')
  unavailable.load({ assetId: 'asset', designId: '2108415671409885185' })
  assert.match(unavailable.page.error.value, /暂未开放/)
  assert.equal(unavailable.redirected(), undefined)
})

test('圈选必须确认，HERO 拦截；失败重试复用幂等键，调整选区换键', async () => {
  const h = harness(); h.hooks.show(); await flush()
  h.page.sourceMode.value = 'region'
  await h.page.onCreate()
  assert.equal(h.calls.length, 0)
  h.page.sourceRegion.value = { confirmed: true, points: [[0.1, 0.1], [0.8, 0.1], [0.5, 0.9]] }
  h.page.policyIndex.value = 2
  await h.page.onCreate()
  assert.equal(h.calls.length, 0)
  h.page.policyIndex.value = 0
  h.state.failCreate = true
  await h.page.onCreate(); await h.page.onCreate()
  assert.equal(h.calls.length, 2)
  assert.equal(h.calls[0].key, h.calls[1].key)
  assert.equal(h.calls[0].input.sourceRegion.confirmed, true)
  assert.equal(h.calls[0].input.designId, '2061000000000001401')
  h.page.sourceRegion.value.points[0][0] = 0.2
  assert.equal(h.calls[0].input.sourceRegion.points[0][0], 0.1)
  await h.page.onCreate()
  assert.notEqual(h.calls[1].key, h.calls[2].key)
})

test('换设计或切回整图清除选区；省略选区保持旧请求内容', async () => {
  const h = harness(); h.hooks.show(); await flush()
  h.page.sourceMode.value = 'region'
  h.page.sourceRegion.value = { confirmed: true, points: [[0.1, 0.1], [0.8, 0.1], [0.5, 0.9]] }
  h.page.sourceMode.value = 'whole'
  assert.equal(h.page.sourceRegion.value, undefined)
  await h.page.onCreate()
  assert.equal(Object.hasOwn(h.calls[0].input, 'sourceRegion'), false)
  h.page.sourceMode.value = 'region'
  h.page.sourceRegion.value = { confirmed: true, points: [[0.1, 0.1], [0.8, 0.1], [0.5, 0.9]] }
  h.state.designs = [{ designId: '2061000000000001402', title: '另一款' }]
  await h.page.load()
  assert.equal(h.page.sourceMode.value, 'whole')
  assert.equal(h.page.sourceRegion.value, undefined)
})
