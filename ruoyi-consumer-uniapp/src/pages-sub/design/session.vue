<script setup lang="ts">
import { computed, ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import {
  confirmDesignVersion,
  createDesignSession,
  getDesignSession,
  requestDesignRevision
} from '@/api/design'
import { cultureCatalog } from '@/api/culture'
import { currentProfile } from '@/api/hand'
import type { PublicCard } from '@/types/culture'
import type { Candidate, DesignCreate, SessionView } from '@/types/design'
import { statusTagClass, statusText } from '@/utils/format'
import { saveDesignVersionId } from '@/utils/orderDraft'
import { showError } from '@/utils/request'

const CREATIVE_MODES = [
  { key: 'ON_HAND', label: '上手实拍' },
  { key: 'DESIGN_BOARD', label: '设计板' },
  { key: 'SINGLE_NAIL', label: '单甲特写' }
]
const NAIL_SHAPES = ['SHORT_ALMOND', 'SHORT_SQUOVAL', 'ALMOND', 'SQUARE', 'COFFIN', 'ROUND', 'STILETTO', 'LIPSTICK']
const ASPECT_RATIOS = ['3:4', '1:1', '9:16']
const RESOLUTIONS = ['1.5K', '2K', '4K']
const FINISHES = ['GLOSSY_GEL', 'VELVET_CAT_EYE', 'JELLY', 'CHROME', 'MICRO_FRENCH', 'AURA', 'SCULPTED_GEL', 'FRENCH_TIP', 'MILK_BATH', 'OMBRE', 'GLITTER', 'PEARL']
const STYLES = ['QUIET_LUXURY', 'KOREAN_CLEAR', 'RUNWAY', 'FUTURISTIC', 'ROMANTIC', 'SWEET_COOL', 'MINIMALIST', 'Y2K', 'COQUETTE', 'OLD_MONEY', 'DOPAMINE', 'MORANDI']
const PALETTES = [
  { key: 'NEUTRAL', label: '裸色、奶白' },
  { key: 'JADE', label: '玉绿、米白' },
  { key: 'INDIGO', label: '靛蓝、银白' },
  { key: 'VERMILION', label: '朱红、金色' }
]
const RUNNING_SET = ['PENDING', 'QUEUED', 'SUBMITTED', 'RUNNING', 'PROCESSING', 'GENERATING', 'BUILDING']

const sessionId = ref('')
const session = ref<SessionView | null>(null)
const prompt = ref('')
const modeIndex = ref(0)
const shapeIndex = ref(0)
const ratioIndex = ref(0)
const resIndex = ref(0)
const finishIndex = ref(-1)
const styleIndex = ref(-1)
const paletteIndex = ref(-1)
const handProfileVersionId = ref('')
const reason = ref('')
const creating = ref(false)
const revising = ref(false)
const confirmingId = ref('')
const polling = ref(false)
let pollTimer: ReturnType<typeof setTimeout> | undefined

// ---------- 非遗元素选择（公开目录只返回已发布且当前可售的元素版本） ----------
const cultureElements = ref<PublicCard[]>([])
const cultureLoaded = ref(false)
/** 选中索引 -1 表示不使用非遗元素 */
const cultureIndex = ref(-1)
const selectedCulture = computed<PublicCard | undefined>(() =>
  cultureIndex.value >= 0 ? cultureElements.value[cultureIndex.value] : undefined
)

async function loadCultureElements() {
  try {
    const page = await cultureCatalog()
    cultureElements.value = page.items
  } catch {
    // 目录加载失败不阻断设计流程：用户仍可不带元素提交
    cultureElements.value = []
  } finally {
    cultureLoaded.value = true
  }
}

function onCulturePick(e: { detail: { value: number | string } }) {
  cultureIndex.value = Number(e.detail.value) - 1
}

const hasSession = computed(() => !!session.value)
const confirmedCandidate = computed(() => (session.value ? session.value.candidates.find((c) => c.confirmed) : undefined))

onLoad(async (query) => {
  // 先取目录，已有会话回填元素选择时才找得到对应版本
  await loadCultureElements()
  if (query && query.id) {
    sessionId.value = query.id
    await refreshSession()
  } else {
    await prepareHandProfile()
  }
})

onUnload(() => {
  stopPolling()
})

async function prepareHandProfile() {
  try {
    const profile = await currentProfile()
    // 雪花 ID 以字符串透传，Number() 会丢精度导致后端查不到版本
    handProfileVersionId.value = profile.confirmedVersionId || profile.candidateVersionId || ''
  } catch {
    handProfileVersionId.value = ''
  }
}

function buildInput(): DesignCreate | null {
  if (prompt.value.trim().length < 2) {
    uni.showToast({ title: '请填写设计需求（至少 2 字）', icon: 'none' })
    return null
  }
  if (!handProfileVersionId.value) {
    uni.showToast({ title: '请先完成手部建档', icon: 'none' })
    return null
  }
  const input: DesignCreate = {
    handProfileVersionId: handProfileVersionId.value,
    prompt: prompt.value.trim(),
    creativeMode: CREATIVE_MODES[modeIndex.value].key as DesignCreate['creativeMode'],
    nailShape: NAIL_SHAPES[shapeIndex.value],
    aspectRatio: ASPECT_RATIOS[ratioIndex.value],
    resolution: RESOLUTIONS[resIndex.value]
  }
  if (selectedCulture.value) input.cultureElementVersionId = selectedCulture.value.id
  if (finishIndex.value >= 0) input.finish = FINISHES[finishIndex.value]
  if (styleIndex.value >= 0) input.designStyle = STYLES[styleIndex.value]
  if (paletteIndex.value >= 0) input.palette = PALETTES[paletteIndex.value].key
  return input
}

function applySession(view: SessionView) {
  session.value = view
  sessionId.value = view.id
  if (!prompt.value && view.prompt) prompt.value = view.prompt
  if (view.handProfileVersionId) handProfileVersionId.value = String(view.handProfileVersionId)
  if (view.cultureElementVersionId) restoreCultureSelection(String(view.cultureElementVersionId))
}

/** 已有会话回填元素选择：目录未加载到该版本时保持未选，不猜测 */
function restoreCultureSelection(versionId: string) {
  const index = cultureElements.value.findIndex((item) => item.id === versionId)
  if (index >= 0) cultureIndex.value = index
}

async function onCreate() {
  if (creating.value) return
  const input = buildInput()
  if (!input) return
  creating.value = true
  try {
    const view = await createDesignSession(input)
    applySession(view)
    uni.showToast({ title: '任务已提交，生成中', icon: 'none' })
    startPolling()
  } catch (e) {
    showError(e instanceof Error ? e.message : '创建失败')
  } finally {
    creating.value = false
  }
}

async function onRevise() {
  if (revising.value || !session.value) return
  const input = buildInput()
  if (!input) return
  if (!reason.value.trim()) {
    uni.showToast({ title: '请填写修改原因', icon: 'none' })
    return
  }
  revising.value = true
  try {
    const view = await requestDesignRevision(session.value.id, input, reason.value.trim(), session.value.version)
    applySession(view)
    reason.value = ''
    uni.showToast({ title: '修改任务已提交', icon: 'none' })
    startPolling()
  } catch (e) {
    showError(e instanceof Error ? e.message : '提交修改失败')
  } finally {
    revising.value = false
  }
}

async function onConfirm(candidate: Candidate) {
  if (confirmingId.value || !candidate.confirmable || candidate.confirmed) return
  confirmingId.value = candidate.id
  try {
    await confirmDesignVersion(candidate.id, candidate.version)
    uni.showToast({ title: '已确认设计版本', icon: 'success' })
    await refreshSession()
  } catch (e) {
    showError(e instanceof Error ? e.message : '确认失败')
  } finally {
    confirmingId.value = ''
  }
}

function goCreateOrder() {
  if (!confirmedCandidate.value) {
    uni.showToast({ title: '请先确认一个设计版本', icon: 'none' })
    return
  }
  // 同时写入本地草稿：从商品页直接下单时拿不到这里的 query 参数
  saveDesignVersionId(String(confirmedCandidate.value.id))
  uni.navigateTo({ url: `/pages-sub/order/create?designVersionId=${confirmedCandidate.value.id}` })
}

async function refreshSession() {
  if (!sessionId.value) return
  try {
    applySession(await getDesignSession(sessionId.value))
  } catch (e) {
    showError(e instanceof Error ? e.message : '会话加载失败')
    stopPolling()
  }
}

function startPolling() {
  stopPolling()
  polling.value = true
  let elapsed = 0
  const tick = async () => {
    if (!polling.value) return
    elapsed += 3
    await refreshSession()
    if (!polling.value) return
    const s = session.value
    const stillRunning = !!s && (!s.taskStatus || RUNNING_SET.indexOf(s.taskStatus) >= 0)
    if (stillRunning && elapsed < 120) {
      pollTimer = setTimeout(tick, 3000)
    } else {
      polling.value = false
      if (s && s.failureHint) showError(s.failureHint)
    }
  }
  tick()
}

function stopPolling() {
  polling.value = false
  if (pollTimer) {
    clearTimeout(pollTimer)
    pollTimer = undefined
  }
}
</script>

<template>
  <view class="page">
    <!-- 会话状态 -->
    <view v-if="hasSession && session" class="card">
      <view class="row">
        <view class="list-title" style="margin-bottom: 0;">会话 #{{ session.id }}</view>
        <view :class="statusTagClass(session.taskStatus || session.status)">
          {{ statusText(session.taskStatus || session.status) }}
        </view>
      </view>
      <view class="muted" style="margin-top: 12rpx;">
        剩余尝试次数：{{ session.attemptsRemaining }}
        <template v-if="polling"> · 生成中，自动刷新...</template>
      </view>
      <view v-if="session.failureHint" class="muted" style="color: #d64545; margin-top: 8rpx;">{{ session.failureHint }}</view>
    </view>

    <!-- 候选结果 -->
    <view v-if="hasSession && session && session.candidates.length > 0" class="card">
      <view class="list-title">设计候选</view>
      <view v-for="candidate in session.candidates" :key="candidate.id" class="candidate">
        <image v-if="candidate.previewUrl" :src="candidate.previewUrl" mode="aspectFit" class="preview-img" />
        <view v-else class="preview-img placeholder">预览占位</view>
        <view class="muted">候选 #{{ candidate.id }} · v{{ candidate.version }}</view>
        <view v-if="candidate.cultureReview" class="muted">文化审核：{{ candidate.cultureReview }}</view>
        <view v-if="candidate.craftReview" class="muted">工艺审核：{{ candidate.craftReview }}</view>
        <view class="row" style="margin-top: 12rpx;">
          <view :class="candidate.confirmed ? 'tag tag-success' : candidate.confirmable ? 'tag tag-info' : 'tag'">
            {{ candidate.confirmed ? '已确认' : candidate.confirmable ? '可确认' : '不可确认' }}
          </view>
          <view
            v-if="candidate.confirmable && !candidate.confirmed"
            class="tag tag-info"
            @tap="onConfirm(candidate)"
          >
            {{ confirmingId === candidate.id ? '确认中...' : '确认此稿' }}
          </view>
        </view>
      </view>
      <button class="btn btn-primary" @tap="goCreateOrder">使用已确认设计去下单</button>
    </view>

    <!-- 创建 / 修改表单 -->
    <view class="card">
      <view class="list-title">{{ hasSession ? '发起修改（新版本）' : '描述你的设计需求' }}</view>
      <view class="form-item">
        <text class="label">设计需求（2-1000 字）</text>
        <textarea v-model="prompt" class="textarea" maxlength="1000" placeholder="例如：以湘绣凤凰为元素，靛蓝底色配银线，短杏仁形" />
      </view>
      <view class="form-item">
        <text class="label">出图模式</text>
        <picker mode="selector" :range="CREATIVE_MODES.map((m) => m.label)" :value="modeIndex" @change="(e: any) => (modeIndex = Number(e.detail.value))">
          <view class="input">{{ CREATIVE_MODES[modeIndex].label }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">甲形</text>
        <picker mode="selector" :range="NAIL_SHAPES" :value="shapeIndex" @change="(e: any) => (shapeIndex = Number(e.detail.value))">
          <view class="input">{{ NAIL_SHAPES[shapeIndex] }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">画面比例</text>
        <picker mode="selector" :range="ASPECT_RATIOS" :value="ratioIndex" @change="(e: any) => (ratioIndex = Number(e.detail.value))">
          <view class="input">{{ ASPECT_RATIOS[ratioIndex] }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">分辨率</text>
        <picker mode="selector" :range="RESOLUTIONS" :value="resIndex" @change="(e: any) => (resIndex = Number(e.detail.value))">
          <view class="input">{{ RESOLUTIONS[resIndex] }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">工艺（可选）</text>
        <picker mode="selector" :range="['不指定', ...FINISHES]" :value="finishIndex + 1" @change="(e: any) => (finishIndex = Number(e.detail.value) - 1)">
          <view class="input">{{ finishIndex >= 0 ? FINISHES[finishIndex] : '不指定' }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">风格（可选）</text>
        <picker mode="selector" :range="['不指定', ...STYLES]" :value="styleIndex + 1" @change="(e: any) => (styleIndex = Number(e.detail.value) - 1)">
          <view class="input">{{ styleIndex >= 0 ? STYLES[styleIndex] : '不指定' }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">色系（可选）</text>
        <picker mode="selector" :range="['不指定', ...PALETTES.map((p) => p.label)]" :value="paletteIndex + 1" @change="(e: any) => (paletteIndex = Number(e.detail.value) - 1)">
          <view class="input">{{ paletteIndex >= 0 ? PALETTES[paletteIndex].label : '不指定' }}</view>
        </picker>
      </view>
      <view class="form-item">
        <text class="label">非遗元素（可选）</text>
        <picker
          mode="selector"
          :range="['不使用非遗元素', ...cultureElements.map((e) => e.name)]"
          :value="cultureIndex + 1"
          @change="onCulturePick"
        >
          <view class="input">{{ selectedCulture ? selectedCulture.name : '不使用非遗元素' }}</view>
        </picker>
        <view v-if="cultureLoaded && cultureElements.length === 0" class="muted" style="margin-top: 8rpx;">
          当前站点暂无可售的非遗元素，可不选直接提交。
        </view>
        <view v-if="selectedCulture" class="muted" style="margin-top: 8rpx;">
          {{ selectedCulture.description }}
        </view>
        <view v-if="selectedCulture && selectedCulture.story" class="muted" style="margin-top: 8rpx;">
          故事：{{ selectedCulture.story.title }} · 来源 {{ selectedCulture.story.sourceReference }}
        </view>
      </view>
      <view v-if="handProfileVersionId" class="muted" style="margin-bottom: 16rpx;">
        使用手部档案版本：{{ handProfileVersionId }}
      </view>
      <view v-else class="muted" style="color: #d97a1a; margin-bottom: 16rpx;">
        尚未获取到手部档案版本，请先完成手部建档
      </view>

      <view v-if="!hasSession">
        <button class="btn btn-primary" :class="{ 'btn-disabled': creating }" @tap="onCreate">
          {{ creating ? '提交中...' : '提交设计任务' }}
        </button>
      </view>
      <view v-else>
        <view class="form-item">
          <text class="label">修改原因（必填，500 字内）</text>
          <textarea v-model="reason" class="textarea" maxlength="500" placeholder="例如：凤凰图案再抽象一些" />
        </view>
        <button class="btn btn-primary" :class="{ 'btn-disabled': revising }" @tap="onRevise">
          {{ revising ? '提交中...' : '提交修改任务' }}
        </button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.candidate {
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f0f0f0;
}
.candidate:last-child {
  border-bottom: none;
}
.preview-img {
  width: 100%;
  height: 400rpx;
  border-radius: 12rpx;
  background: #f2f3f5;
  margin-bottom: 12rpx;
}
.placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #bbbbbb;
}
</style>
