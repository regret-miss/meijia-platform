<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { onHide, onShow, onUnload } from '@dcloudio/uni-app'
import {
  createExperienceTask,
  experienceViewerUrl,
  listExperienceDesigns,
  listExperienceTasks,
  retryExperienceTask,
  type ExperienceCreate,
  type ExperienceDesign,
  type ExperienceTaskView,
  type SourceRegion
} from '@/api/experience'
import SourceRegionEditor from './source-region-editor.vue'
import { statusTagClass } from '@/utils/format'
import { genRequestId, showError } from '@/utils/request'

// §2.7：两款细长甲仅属于 Viewer 预览目录，不能提交为生成甲型。
const MODELS = [
  { key: 'SQUARE_SHORT', label: '短方圆' },
  { key: 'OVAL_MEDIUM', label: '中椭圆' },
  { key: 'SQUARE_LONG', label: '长方圆' },
  { key: 'OVAL_LONG', label: '长椭圆' }
]
const MATERIALS = [
  { key: 'GLOSS', label: '亮面' },
  { key: 'MATTE', label: '磨砂' },
  { key: 'GOLD', label: '金属' },
  { key: 'GLITTER', label: '闪粉' },
  { key: 'RELIEF', label: '浮雕' }
]
const POLICIES = [
  { key: 'QUICK', label: '快速（QUICK）' },
  { key: 'AUTO', label: '自动（AUTO）' },
  { key: 'HERO', label: '精品（HERO）' }
]

const designs = ref<ExperienceDesign[]>([])
const tasks = ref<ExperienceTaskView[]>([])
const loading = ref(false)
const designIndex = ref(0)
const modelIndex = ref(1)
const materialIndex = ref(0)
const policyIndex = ref(0)
const creating = ref(false)
const loadError = ref('')
const retrying = ref('')
const sourceMode = ref<'whole' | 'region'>('whole')
const sourceRegion = ref<SourceRegion>()
const selectedDesign = computed(() => designs.value[designIndex.value])
const sourceReady = computed(() => sourceMode.value === 'whole' || (!!sourceRegion.value && POLICIES[policyIndex.value].key !== 'HERO'))
watch(() => selectedDesign.value?.designId, () => {
  sourceMode.value = 'whole'
  sourceRegion.value = undefined
}, { flush: 'sync' })
watch(sourceMode, () => { sourceRegion.value = undefined }, { flush: 'sync' })
const STATUS_TEXT: Record<string, string> = {
  QUICK_BUILDING: '正在生成', QUICK_READY: '快速版可查看', ENHANCEMENT_QUEUED: '等待增强',
  ENHANCEMENT_SUBMITTING: '提交增强任务', ENHANCEMENT_RUNNING: '效果增强中',
  DOWNLOADING: '正在保存', VALIDATING: '正在检查', REVIEW_PENDING: '增强版待审核',
  PUBLISHED: '已就绪', FALLBACK_READY: '快速版可查看', FAILED_FINAL: '生成失败'
}
const WATCHED_STATUSES = new Set(['QUICK_BUILDING', 'QUICK_READY', 'ENHANCEMENT_QUEUED',
  'ENHANCEMENT_SUBMITTING', 'ENHANCEMENT_RUNNING', 'DOWNLOADING', 'VALIDATING', 'REVIEW_PENDING'])
let visible = false
let revision = 0
let timer: ReturnType<typeof setTimeout> | undefined
let requestKey = ''
let requestPayload = ''

function stopRefresh() {
  clearTimeout(timer)
  revision++
  loading.value = false
}

function scheduleRefresh() {
  clearTimeout(timer)
  if (visible && !loadError.value && tasks.value.some(task => WATCHED_STATUSES.has(task.status))) {
    timer = setTimeout(() => { void load(false) }, 5000)
  }
}

async function load(includeDesigns = true) {
  if (!visible || loading.value) return
  clearTimeout(timer)
  const current = ++revision
  loading.value = true
  loadError.value = ''
  try {
    // 轮询只刷新任务；设计列表变更时按 ID 保留选择，不能按下标悄悄换款。
    const results = await Promise.allSettled([
      includeDesigns ? listExperienceDesigns() : Promise.resolve(null), listExperienceTasks()
    ])
    if (!visible || current !== revision) return
    const [designResult, taskResult] = results
    if (designResult.status === 'fulfilled' && designResult.value) {
      const selectedId = designs.value[designIndex.value]?.designId
      designs.value = designResult.value
      designIndex.value = selectedId ? designs.value.findIndex(d => d.designId === selectedId) : 0
    }
    if (taskResult.status === 'fulfilled') tasks.value = taskResult.value || []
    const failure = results.find(result => result.status === 'rejected')
    if (failure?.status === 'rejected') throw failure.reason
  } catch (e) {
    if (visible && current === revision) loadError.value = e instanceof Error ? e.message : '数据更新失败，请重试'
  } finally {
    if (current === revision) {
      loading.value = false
      scheduleRefresh()
    }
  }
}

onShow(() => {
  visible = true
  void load()
})
onHide(() => { visible = false; stopRefresh() })
onUnload(() => { visible = false; stopRefresh() })

async function onCreate() {
  if (creating.value || loading.value || loadError.value) return
  const design = designs.value[designIndex.value]
  if (!design) {
    uni.showToast({ title: '暂无可用的 3D 设计', icon: 'none' })
    return
  }
  if (typeof design.designId !== 'string' || !/^[1-9]\d*$/.test(design.designId)) {
    showError('设计编号格式异常，请刷新后重试')
    return
  }
  if (!sourceReady.value) {
    showError(POLICIES[policyIndex.value].key === 'HERO' ? '圈选甲片请使用快速或自动模式' : '请先圈选单枚甲片并确认选区')
    return
  }
  const input: ExperienceCreate = {
    designId: design.designId,
    baseModel: MODELS[modelIndex.value].key,
    material: MATERIALS[materialIndex.value].key,
    enhancementPolicy: POLICIES[policyIndex.value].key
  }
  // 整图路径不发送空选区，保留已有请求与幂等内容。
  if (sourceMode.value === 'region' && sourceRegion.value) input.sourceRegion = {
    confirmed: true, points: sourceRegion.value.points.map(([x, y]) => [x, y])
  }
  const payload = JSON.stringify(input)
  // 网络结果不确定时沿用同一个请求键，防止重新点击生成重复任务。
  if (requestPayload !== payload) { requestPayload = payload; requestKey = genRequestId() }
  creating.value = true
  stopRefresh()
  try {
    const task = await createExperienceTask(input, requestKey)
    tasks.value = [task, ...tasks.value.filter(item => item.taskId !== task.taskId)]
    uni.showToast({ title: '任务已创建', icon: 'success' })
    await load(false)
  } catch (e) {
    showError(e instanceof Error ? e.message : '任务创建失败')
  } finally {
    creating.value = false
    scheduleRefresh()
  }
}

function onRetry(task: ExperienceTaskView) {
  if (!task.canRetry || retrying.value) return
  retrying.value = task.taskId
  uni.showModal({
    title: '重试任务',
    editable: true,
    placeholderText: '请填写重试原因',
    success: async (res) => {
      if (!res.confirm) { retrying.value = ''; return }
      stopRefresh()
      try {
        const updated = await retryExperienceTask(task.taskId, res.content || '用户请求重试')
        tasks.value = tasks.value.map(item => item.taskId === updated.taskId ? updated : item)
        await load(false)
      } catch (e) {
        showError(e instanceof Error ? e.message : '重试失败')
      } finally {
        retrying.value = ''
        scheduleRefresh()
      }
    },
    fail: () => { retrying.value = ''; showError('暂时无法重试，请稍后再试') }
  })
}

function viewerLink(task: ExperienceTaskView): string {
  const assetId = task.enhancedAssetId || task.quickAssetId
  return assetId ? experienceViewerUrl(assetId, task.designId) : ''
}

/** 方案 §11.7 C2：查看 3D 改为跳壳页，由 web-view 承载 viewer 站。 */
function onView3d(task: ExperienceTaskView) {
  const assetId = task.enhancedAssetId || task.quickAssetId
  if (!assetId) {
    uni.showToast({ title: '该任务还没有可用资产', icon: 'none' })
    return
  }
  if (typeof task.designId !== 'string' || !/^[1-9]\d*$/.test(task.designId)) {
    showError('设计编号格式异常，请刷新后重试')
    return
  }
  if (!experienceViewerUrl(assetId, task.designId)) {
    uni.showToast({ title: '立体预览暂未开放，请稍后再试', icon: 'none' })
    return
  }
  uni.navigateTo({
    url: `/pages-sub/experience/webview?assetId=${encodeURIComponent(assetId)}&designId=${encodeURIComponent(task.designId)}`
  })
}
</script>

<template>
  <view class="page">
    <view class="card">
      <view class="list-title">3D 体验</view>
      <view class="muted">3D 模型仅用于视觉体验，不代表实物尺寸或生产结构</view>
    </view>

    <view class="card">
      <view class="list-title">创建 3D 任务</view>
      <view v-if="loadError" class="empty">
        <view>{{ loadError }}</view>
        <button class="btn" :disabled="loading" @tap="load()">重新加载</button>
      </view>
      <view v-if="loading && designs.length === 0" class="empty">正在读取设计...</view>
      <view v-else-if="designs.length === 0 && !loadError" class="empty">暂无已采纳并分配给你的设计</view>
      <template v-if="designs.length > 0">
        <view class="form-item">
          <text class="label">选择设计</text>
          <picker mode="selector" :range="designs.map((d) => d.title)" :value="designIndex" @change="(e: any) => (designIndex = Number(e.detail.value))">
            <view class="input">{{ designs[designIndex] ? designs[designIndex].title : '请选择' }}</view>
          </picker>
        </view>
        <view class="form-item">
          <text class="label">设计图类型</text>
          <radio-group class="source-options" @change="(e: any) => (sourceMode = e.detail.value)">
            <label><radio value="whole" :checked="sourceMode === 'whole'" :disabled="creating" />单枚甲片图</label>
            <label><radio value="region" :checked="sourceMode === 'region'" :disabled="creating" />从套图 / 上手图中圈选</label>
          </radio-group>
          <view v-if="sourceMode === 'whole'" class="muted">使用正面、纯背景的单甲图；套图或手部照片请切换圈选。</view>
        </view>
        <view v-if="sourceMode === 'region'">
          <view v-if="POLICIES[policyIndex].key === 'HERO'" class="muted">圈选甲片支持快速或自动模式，请调整增强策略。</view>
          <SourceRegionEditor v-if="selectedDesign" :key="selectedDesign.designId" v-model="sourceRegion" :src="selectedDesign.posterUrl || ''" :disabled="creating || loading" @refresh="load()" />
        </view>
        <view class="form-item">
          <text class="label">基础甲型</text>
          <picker mode="selector" :range="MODELS.map((m) => m.label)" :value="modelIndex" @change="(e: any) => (modelIndex = Number(e.detail.value))">
            <view class="input">{{ MODELS[modelIndex].label }}</view>
          </picker>
        </view>
        <view class="form-item">
          <text class="label">材质</text>
          <picker mode="selector" :range="MATERIALS.map((m) => m.label)" :value="materialIndex" @change="(e: any) => (materialIndex = Number(e.detail.value))">
            <view class="input">{{ MATERIALS[materialIndex].label }}</view>
          </picker>
        </view>
        <view class="form-item">
          <text class="label">增强策略</text>
          <picker mode="selector" :range="POLICIES.map((p) => p.label)" :value="policyIndex" @change="(e: any) => (policyIndex = Number(e.detail.value))">
            <view class="input">{{ POLICIES[policyIndex].label }}</view>
          </picker>
        </view>
        <button class="btn btn-primary" :disabled="creating || loading || !!loadError || !designs[designIndex] || !sourceReady" @tap="onCreate">
          {{ creating ? '创建中...' : '创建任务' }}
        </button>
      </template>
    </view>

    <view class="card">
      <view class="list-title">任务列表</view>
      <button class="btn" :disabled="loading || creating || !!retrying" @tap="load()">{{ loading ? '正在更新...' : '刷新进度' }}</button>
      <view v-if="loading && tasks.length === 0" class="empty">加载中...</view>
      <view v-else-if="tasks.length === 0" class="empty">暂无 3D 任务</view>
      <view v-for="task in tasks" :key="task.taskId" class="task-item">
        <view class="row" style="margin-bottom: 8rpx;">
          <view style="font-weight: 600;">任务 {{ task.taskId.slice(0, 12) }}…</view>
          <view :class="statusTagClass(task.status)">{{ STATUS_TEXT[task.status] || '状态更新中' }}</view>
        </view>
        <view class="muted">进度 {{ task.progress }}%</view>
        <view v-if="task.message" class="muted">{{ task.message }}</view>

        <view class="preview-box">
          <image v-if="task.fallbackPosterUrl" :src="task.fallbackPosterUrl" mode="aspectFit" class="poster" />
          <view v-else class="poster placeholder">3D 预览占位</view>
        </view>
        <button v-if="viewerLink(task)" class="btn btn-primary" @tap="onView3d(task)">查看 3D</button>
        <view v-else-if="task.enhancedAssetId || task.quickAssetId" class="muted">立体预览暂未开放，请稍后再试</view>
        <view v-else-if="task.status === 'FAILED_FINAL'" class="muted">暂未生成可用模型，可继续查看上方设计原图</view>
        <view v-else class="muted">模型生成后，这里会显示查看入口</view>

        <view class="row" style="margin-top: 12rpx;" v-if="task.canRetry">
          <button class="btn" :disabled="!!retrying || creating" @tap="onRetry(task)">{{ retrying === task.taskId ? '重试中...' : '重试增强效果' }}</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.source-options { display: flex; flex-direction: column; gap: 16rpx; margin: 16rpx 0; }
.source-options label { display: flex; align-items: center; font-size: 26rpx; color: #514a40; }
.task-item {
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f0f0f0;
}
.task-item:last-child {
  border-bottom: none;
}
.preview-box {
  margin: 12rpx 0;
}
.poster {
  width: 100%;
  height: 320rpx;
  border-radius: 12rpx;
  background: #f2f3f5;
}
.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #bbbbbb;
}
</style>
