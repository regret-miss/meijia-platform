<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow, onUnload } from '@dcloudio/uni-app'
import LumiTabbar from '@/components/LumiTabbar.vue'
import {
  createAiJob,
  decomposeAiLayers,
  enhanceAiPrompt,
  getAiJob,
  getAiQuota,
  listAiArtworks,
  listDesignSessions,
  uploadAiReference,
  type AiArtwork,
  type AiJobView,
  type AiQuota,
  type DecomposedLayerItem,
  type DesignSessionListItem,
  type ModelTier,
  type RefScene
} from '@/api/design'
import { getProfileExt } from '@/api/profile'
import { formatTime, statusTagClass, statusText } from '@/utils/format'
import { resolveMediaUrl, showError } from '@/utils/request'

const SCENE_TABS: ReadonlyArray<{ key: RefScene; label: string; tip: string; placeholder: string }> = [
  {
    key: 'STYLE_REMIX',
    label: '灵感 / 来图改款',
    tip: '打 2 个词（如“显白秋冬”）或传小红书美甲图，AI 自动润色并先出设计板再实拍上手',
    placeholder: '不会写也没关系，直接打“显白秋冬 / 过年红 / 温柔通勤”或点右侧「AI 帮写」'
  },
  {
    key: 'OOTD_MATCH',
    label: '穿搭万物配色',
    tip: '上传你的裙子、汉服、婚纱、包包或鲜花照片，AI 提取色盘与纹理定制配套穿戴甲',
    placeholder: '可补充说明（如：配这条浅蓝汉服，清透显白不要太浮夸），不填也可直接生成'
  },
  {
    key: 'TRY_ON_HAND',
    label: '拍真手 AI 试戴',
    tip: '上传一张自然光下的自己手背/手指照片，AI 直接把定制穿戴甲戴在你自己手上！',
    placeholder: '描述想要的款式（如：清透青提猫眼 / 湘绣缠枝莲），或点右侧「AI 帮写」'
  }
]

const PIPELINE_TIERS = [
  { key: 'STUDIO_2STAGE', label: '高定先板后手（推荐）', desc: '第 12s 先看 10 指设计板，随后无缝融合 3:4 实拍上手' },
  { key: 'FAST', label: '极速单图直出', desc: '单步 3:4 小红书自然光实拍（~10s）' },
  { key: 'BEST_OF_N', label: '双图抽卡优选', desc: '并发 2 版不同构图供切换挑选' }
] as const

const MODEL_TIERS: ReadonlyArray<{ key: ModelTier; label: string; desc: string }> = [
  { key: 'SEEDREAM_5_5', label: 'Seedream 5.5 旗舰（推荐）', desc: '极速 10-15s · 精准编辑 / 多图融合 / 原生透明底 / 拆 10 片单甲 / 中文海报' },
  { key: 'SEEDREAM_5_0_PRO', label: '5.0 Pro 艺术高定', desc: '厚重艺术质感与强创意发散（~30s）' },
  { key: 'HYBRID_PRO_55', label: '5.0 Pro + 5.5 联手', desc: '5.0 Pro 绘十指创意板 + 5.5 精准实拍上手' }
]

const OUTPUT_MODES = [
  { key: 'ON_HAND', label: '3:4 小红书实拍上手' },
  { key: 'TRANSPARENT_BOARD', label: '5.5 原生透明底 10 指 PNG' }
] as const

const SHAPES = [
  { key: 'SHORT_SQUOVAL', label: '短方圆 · 13mm' },
  { key: 'SHORT_ALMOND', label: '短杏仁 · 14mm' },
  { key: 'ALMOND', label: '杏仁甲 · 16mm' },
  { key: 'ROUND', label: '短圆甲 · 13mm' },
  { key: 'SQUARE', label: '现代方甲 · 15mm' },
  { key: 'COFFIN', label: '芭蕾甲 · 18mm' }
] as const

const FINISHES = [
  { key: '', label: 'AI 智能搭配' },
  { key: 'VELVET_CAT_EYE', label: '丝绒猫眼' },
  { key: 'JELLY', label: '果冻冰透' },
  { key: 'AURA', label: '腮红光晕' },
  { key: 'SCULPTED_GEL', label: '立体雕花' },
  { key: 'MICRO_FRENCH', label: '微法式' },
  { key: 'CHROME', label: '镜面金属' },
  { key: 'PEARL', label: '珍珠贝壳' }
] as const

const STYLES = [
  { key: 'QUIET_LUXURY', label: '燕麦暖阳静奢' },
  { key: 'KOREAN_CLEAR', label: '韩系白纱清透' },
  { key: 'SWEET_COOL', label: '深灰甜酷辣妹' },
  { key: 'ROMANTIC', label: '纯欲温柔浪漫' },
  { key: 'MINIMALIST', label: '极简日常通勤' },
  { key: 'Y2K', label: '千禧星轨 Y2K' }
] as const

const SKIN_TONES = ['黄一白', '冷白皮', '黄二白', '自然小麦'] as const

const REF_STRATEGIES = [
  { key: 'KEEP_PALETTE', label: '保留配色工艺' },
  { key: 'KEEP_LAYOUT', label: '保留构图甲型' },
  { key: 'KEEP_TEXTURE', label: '保留材质光感' },
  { key: 'REINTERPRET', label: '参考氛围改款' }
] as const

const QUICK_TAGS = [
  { label: '✨ 显白秋冬', text: '显白秋冬' },
  { label: '🏮 过年车厘子红', text: '过年显白车厘子红猫眼' },
  { label: '🪷 非遗湘绣缠枝', text: '湖湘非遗湘绣缠枝莲纹样，乳白玉釉底色配细金丝线描，温润清透显白' },
  { label: '🍇 青提玻璃珠猫眼', text: '清透青提冰萃绿渐变，高密瓷白玻璃珠猫眼追光，镜面封层显手白' },
  { label: '🌙 苗银甜酷星轨', text: '冰透月光底色叠加手工苗银立体浮雕星轨纹样，极细液态银边勾勒，甜酷高定' },
  { label: '🍑 通勤蜜桃腮红', text: '低饱和蜜桃裸粉果冻腮红晕染，微法式月光细闪边，温柔显白日常通勤' }
] as const

const activeScene = ref<RefScene>('STYLE_REMIX')
const prompt = ref('')
const enhancing = ref(false)
const selectedModelTier = ref<ModelTier>('SEEDREAM_5_5')
const selectedOutputMode = ref<'ON_HAND' | 'TRANSPARENT_BOARD'>('ON_HAND')
const selectedTier = ref<'STUDIO_2STAGE' | 'FAST' | 'BEST_OF_N'>('STUDIO_2STAGE')
const selectedShape = ref<string>('ALMOND')
const selectedFinish = ref<string>('')
const selectedStyle = ref<string>('QUIET_LUXURY')
const skinTone = ref<string>('黄一白')
const useSkinTone = ref(true)

const refImageUrl = ref('')
const refPreviewUrl = computed(() => resolveMediaUrl(refImageUrl.value))
const refStrategy = ref<'KEEP_PALETTE' | 'KEEP_LAYOUT' | 'KEEP_TEXTURE' | 'REINTERPRET'>('KEEP_PALETTE')
const uploadingRef = ref(false)

const handImageUrl = ref('')
const handPreviewUrl = computed(() => resolveMediaUrl(handImageUrl.value))
const uploadingHand = ref(false)

const quota = ref<AiQuota>({ dailyLimit: 10, usedToday: 0, remaining: 10, cooldownSeconds: 15 })
const recentWorks = ref<AiArtwork[]>([])
const sessions = ref<DesignSessionListItem[]>([])

const activeJob = ref<AiJobView | null>(null)
const generating = ref(false)
const resultArtwork = ref<AiArtwork | null>(null)
const activeResultUrl = ref('')
const liveBoardUrl = ref('')
const refineNote = ref('')
const decomposing = ref(false)
const decomposedLayers = ref<DecomposedLayerItem[]>([])
let pollTimer: ReturnType<typeof setTimeout> | undefined

const activeSceneMeta = computed(
  () => SCENE_TABS.find((s) => s.key === activeScene.value) || SCENE_TABS[0]
)

const activeShapeLabel = computed(
  () => SHAPES.find((s) => s.key === selectedShape.value)?.label || '杏仁甲 · 16mm'
)

const resultImageUrl = computed(
  () => activeResultUrl.value || resolveMediaUrl(resultArtwork.value?.resultImageUrl || activeJob.value?.resultImageUrl)
)

const resultBoardUrl = computed(
  () => liveBoardUrl.value || resolveMediaUrl(resultArtwork.value?.boardImageUrl || activeJob.value?.boardImageUrl)
)

const rawBoardRelativeUrl = computed(
  () => resultArtwork.value?.boardImageUrl || activeJob.value?.boardImageUrl || ''
)

const resultCandidates = computed(() =>
  (resultArtwork.value?.candidateImageUrls || activeJob.value?.candidateImageUrls || [])
    .map((u) => resolveMediaUrl(u))
    .filter(Boolean)
)

onShow(() => {
  refreshData()
})

onUnload(() => {
  stopPolling()
})

async function refreshData() {
  const [q, works, list, profile] = await Promise.all([
    getAiQuota().catch(() => null),
    listAiArtworks().catch(() => []),
    listDesignSessions(5).catch(() => []),
    getProfileExt().catch(() => null)
  ])
  if (q) quota.value = q
  recentWorks.value = (works || []).filter((w) => w.status === 'DONE' && !!w.resultImageUrl).slice(0, 6)
  sessions.value = list || []
  if (profile && profile.skinTone) {
    skinTone.value = profile.skinTone
  }
}

async function onEnhancePrompt() {
  if (enhancing.value) return
  enhancing.value = true
  try {
    const res = await enhanceAiPrompt({
      prompt: prompt.value.trim(),
      shape: activeShapeLabel.value,
      finish: selectedFinish.value || undefined,
      designStyle: selectedStyle.value || undefined,
      refScene: activeScene.value,
      skinTone: useSkinTone.value ? skinTone.value : undefined
    })
    if (res && res.enhancedPrompt) {
      prompt.value = res.enhancedPrompt
      uni.showToast({ title: res.llmEnhanced ? 'AI 设计师已为您润色' : '已按高定配方扩写', icon: 'none' })
    }
  } catch (e) {
    showError(e instanceof Error ? e.message : '润色失败，请稍后重试')
  } finally {
    enhancing.value = false
  }
}

function chooseImageFor(target: 'ref' | 'hand') {
  if ((target === 'ref' && uploadingRef.value) || (target === 'hand' && uploadingHand.value)) return
  uni.chooseImage({
    count: 1,
    sizeType: ['original', 'compressed'],
    success: async (res) => {
      const filePath = Array.isArray(res.tempFilePaths) ? res.tempFilePaths[0] : ''
      if (!filePath) return
      if (target === 'ref') uploadingRef.value = true
      else uploadingHand.value = true
      uni.showLoading({ title: target === 'hand' ? '上传真手照...' : '上传参考图...' })
      try {
        const uploaded = await uploadAiReference(filePath)
        if (target === 'ref') refImageUrl.value = uploaded.url
        else handImageUrl.value = uploaded.url
        uni.showToast({ title: target === 'hand' ? '真手照已载入' : '参考图已载入', icon: 'success' })
      } catch (e) {
        showError(e instanceof Error ? e.message : '图片上传失败')
      } finally {
        uni.hideLoading()
        if (target === 'ref') uploadingRef.value = false
        else uploadingHand.value = false
      }
    }
  })
}

function stopPolling() {
  if (pollTimer) {
    clearTimeout(pollTimer)
    pollTimer = undefined
  }
}

async function submitJob(customRefineNote?: string) {
  if (generating.value) return
  const text = prompt.value.trim()
  const isRefine = !!customRefineNote && !!rawBoardRelativeUrl.value
  if (!isRefine && !text && !refImageUrl.value) {
    uni.showToast({ title: '请先输入灵感词或上传参考图', icon: 'none' })
    return
  }
  if (activeScene.value === 'TRY_ON_HAND' && !handImageUrl.value) {
    uni.showToast({ title: '请先上传一张自然光下的自己手部照片', icon: 'none' })
    return
  }
  if (quota.value.remaining <= 0) {
    uni.showToast({ title: '今日免费生成次数已用完，明日自动重置', icon: 'none' })
    return
  }

  generating.value = true
  activeResultUrl.value = ''
  decomposedLayers.value = []
  if (!isRefine) {
    liveBoardUrl.value = ''
    resultArtwork.value = null
  }
  const outputMode = isRefine ? 'ON_HAND' : selectedOutputMode.value
  try {
    const job = await createAiJob({
      prompt: text || undefined,
      refImageUrl: isRefine ? undefined : (refImageUrl.value || undefined),
      shape: activeShapeLabel.value,
      creativeMode: outputMode,
      aspectRatio: outputMode === 'TRANSPARENT_BOARD' ? '1:1' : '3:4',
      finish: selectedFinish.value || undefined,
      designStyle: selectedStyle.value || undefined,
      skinTone: useSkinTone.value ? skinTone.value : undefined,
      refStrategy: refImageUrl.value ? refStrategy.value : undefined,
      pipelineMode:
        outputMode === 'TRANSPARENT_BOARD'
          ? 'FAST'
          : isRefine || handImageUrl.value || activeScene.value === 'OOTD_MATCH'
            ? 'STUDIO_2STAGE'
            : selectedTier.value,
      candidateCount: selectedTier.value === 'BEST_OF_N' ? 2 : undefined,
      refScene: activeScene.value,
      handImageUrl: outputMode === 'TRANSPARENT_BOARD' ? undefined : (handImageUrl.value || undefined),
      baseBoardImageUrl: isRefine ? rawBoardRelativeUrl.value : undefined,
      refineNote: isRefine ? customRefineNote : undefined,
      modelTier: selectedModelTier.value,
      transparentBackground: outputMode === 'TRANSPARENT_BOARD'
    })
    activeJob.value = job
    if (isRefine) refineNote.value = ''
    startPolling(job.jobId)
  } catch (e) {
    generating.value = false
    showError(e instanceof Error ? e.message : '任务提交失败')
  }
}

async function onDecomposeBoard(mode: 'NAIL_SPLIT' | 'POSTER_LAYERS' = 'NAIL_SPLIT') {
  if (decomposing.value) return
  const targetUrl = mode === 'POSTER_LAYERS'
    ? (resultArtwork.value?.resultImageUrl || activeJob.value?.resultImageUrl || '')
    : (rawBoardRelativeUrl.value || resultArtwork.value?.resultImageUrl || '')
  if (!targetUrl) {
    uni.showToast({ title: '暂无可拆层的图片', icon: 'none' })
    return
  }
  decomposing.value = true
  uni.showLoading({ title: mode === 'POSTER_LAYERS' ? '5.5 拆层识字中...' : '5.5 智能拆 10 片单甲...' })
  try {
    const res = await decomposeAiLayers({
      imageUrl: targetUrl,
      mode,
      maxImages: mode === 'POSTER_LAYERS' ? 20 : 12,
      textRecognition: mode === 'POSTER_LAYERS'
    })
    decomposedLayers.value = (res.layers || []).filter((l) => l.zIndex > 0)
    uni.showToast({ title: `已拆出 ${decomposedLayers.value.length} 个独立透明图层`, icon: 'success' })
  } catch (e) {
    showError(e instanceof Error ? e.message : '图层拆分失败')
  } finally {
    uni.hideLoading()
    decomposing.value = false
  }
}

async function onGeneratePoster() {
  if (generating.value) return
  const baseImg = resultArtwork.value?.resultImageUrl || activeJob.value?.resultImageUrl || ''
  if (!baseImg) {
    uni.showToast({ title: '请先生成一张实拍上手图', icon: 'none' })
    return
  }
  generating.value = true
  decomposedLayers.value = []
  try {
    const cleanTitle = (prompt.value.trim() || resultArtwork.value?.prompt || '高定手工穿戴甲').slice(0, 12)
    const job = await createAiJob({
      prompt: prompt.value.trim() || resultArtwork.value?.prompt || '高定穿戴甲',
      refImageUrl: baseImg,
      shape: activeShapeLabel.value,
      creativeMode: 'XHS_POSTER',
      aspectRatio: '3:4',
      designStyle: selectedStyle.value || undefined,
      modelTier: 'SEEDREAM_5_5',
      posterTitle: cleanTitle,
      posterSubtitle: 'LUMI ATELIER · 显白自然光实拍定制'
    })
    activeJob.value = job
    startPolling(job.jobId)
  } catch (e) {
    generating.value = false
    showError(e instanceof Error ? e.message : '海报任务提交失败')
  }
}

function startPolling(jobId: string) {
  stopPolling()
  let ticks = 0
  const poll = async () => {
    ticks += 1
    try {
      const view = await getAiJob(jobId)
      activeJob.value = view
      if (view.boardImageUrl) {
        liveBoardUrl.value = resolveMediaUrl(view.boardImageUrl)
      }
      if (view.status === 'DONE') {
        generating.value = false
        stopPolling()
        if (view.artwork) {
          resultArtwork.value = view.artwork
          activeResultUrl.value = resolveMediaUrl(view.artwork.resultImageUrl)
        } else if (view.resultImageUrl) {
          activeResultUrl.value = resolveMediaUrl(view.resultImageUrl)
        }
        uni.showToast({ title: '2K 实拍方案已生成', icon: 'success' })
        await refreshData()
        return
      }
      if (view.status === 'FAILED') {
        generating.value = false
        stopPolling()
        showError(view.errorMsg || 'AI 生图失败，请稍后重试')
        return
      }
      if (ticks < 90) {
        pollTimer = setTimeout(poll, 2000)
      } else {
        generating.value = false
        showError('生成耗时较长，请稍后在「我的 AI 画廊」查看')
      }
    } catch (e) {
      if (ticks < 90) {
        pollTimer = setTimeout(poll, 2500)
      } else {
        generating.value = false
        showError(e instanceof Error ? e.message : '进度查询异常')
      }
    }
  }
  pollTimer = setTimeout(poll, 2000)
}

function onRefineSubmit() {
  const note = refineNote.value.trim()
  if (note.length < 2) {
    uni.showToast({ title: '请输入想微调的细节（如：花画小一点、换短方圆）', icon: 'none' })
    return
  }
  submitJob(note)
}

function previewImage(url: string) {
  if (!url) return
  uni.previewImage({ current: url, urls: [url] })
}

function saveResultToAlbum() {
  const url = resultImageUrl.value
  if (!url) return
  uni.showLoading({ title: '保存原图中...' })
  uni.downloadFile({
    url,
    success: (res) => {
      uni.hideLoading()
      if (res.statusCode === 200 && res.tempFilePath) {
        uni.saveImageToPhotosAlbum({
          filePath: res.tempFilePath,
          success: () => uni.showToast({ title: '已保存到相册', icon: 'success' }),
          fail: () => previewImage(url)
        })
      } else {
        previewImage(url)
      }
    },
    fail: () => {
      uni.hideLoading()
      previewImage(url)
    }
  })
}

function shareResultToForum() {
  if (!resultArtwork.value) return
  const title = encodeURIComponent(`AI 灵感设计 · ${(resultArtwork.value.prompt || '穿戴甲').slice(0, 16)}`)
  const content = encodeURIComponent(
    `刚在 LUMI AI 灵感工坊生成的专属穿戴甲方案（${resultArtwork.value.shape}）：${resultArtwork.value.prompt}`
  )
  uni.navigateTo({ url: `/pages-sub/forum/publish?title=${title}&content=${content}` })
}

function goAiWorks() {
  uni.navigateTo({ url: '/pages-sub/ai-works/index' })
}

function createComplianceSession() {
  uni.navigateTo({ url: '/pages-sub/design/session' })
}

function openSession(item: DesignSessionListItem) {
  uni.navigateTo({ url: `/pages-sub/design/session?id=${item.id}` })
}

function goHandProfile() {
  uni.navigateTo({ url: '/pages/hand-profile/index' })
}
</script>

<template>
  <view class="page design-page">
    <!-- 顶栏：工坊简介与额度 -->
    <view class="card hero-card">
      <view class="row">
        <view>
          <view class="list-title" style="margin-bottom: 4rpx;">AI 美甲灵感工坊</view>
          <view class="muted">小红书自然光 3:4 实拍 · 写不好也能 AI 自动扩写</view>
        </view>
        <view class="quota-pill">今日余 {{ quota.remaining }}/{{ quota.dailyLimit }} 次</view>
      </view>
      <view class="row" style="margin-top: 16rpx; gap: 12rpx;">
        <button class="sub-action" @tap="goAiWorks">我的 AI 画廊</button>
        <button class="sub-action" @tap="createComplianceSession">手部高定会话</button>
        <button class="sub-action" @tap="goHandProfile">手部建档</button>
      </view>
    </view>

    <!-- 渐进式进度卡：Stage 1 完成后立刻先展示 10 指设计板！ -->
    <view v-if="generating && activeJob" class="card loading-card">
      <view class="loading-title">{{ activeJob.stageLabel }}</view>
      <view class="progress-track">
        <view class="progress-fill" :style="{ width: activeJob.progress + '%' }" />
      </view>
      <view v-if="liveBoardUrl" style="margin-top: 20rpx; text-align: left;">
        <view class="tag tag-success" style="margin-bottom: 10rpx;">Step 1 完成 · 10 指工坊设计板抢先看</view>
        <image
          :src="liveBoardUrl"
          mode="widthFix"
          class="result-img"
          @tap="previewImage(liveBoardUrl)"
        />
      </view>
    </view>

    <!-- 最终成图结果卡 + 一句话继续微调 -->
    <view v-if="!generating && (resultImageUrl || resultBoardUrl)" class="card result-card">
      <view class="row" style="margin-bottom: 14rpx;">
        <view class="list-title" style="margin-bottom: 0;">最新生成方案</view>
        <view class="tag tag-success">
          {{ resultArtwork?.qualityScore ? `质检 ${resultArtwork.qualityScore} 分` : '2K 实拍完成' }}
        </view>
      </view>
      <image
        v-if="resultImageUrl"
        :src="resultImageUrl"
        mode="widthFix"
        class="result-img"
        @tap="previewImage(resultImageUrl)"
      />
      <view v-if="resultCandidates.length > 1" class="row" style="margin-top: 14rpx; gap: 12rpx;">
        <view
          v-for="(cand, idx) in resultCandidates"
          :key="cand"
          class="chip"
          :class="{ active: resultImageUrl === cand }"
          @tap="activeResultUrl = cand"
        >
          方案 {{ idx + 1 }}
        </view>
      </view>
      <view v-if="resultBoardUrl" style="margin-top: 18rpx;">
        <view class="muted" style="margin-bottom: 8rpx; font-weight: 600; color: #333333;">
          同款工坊十指甲片设计板（可直接用于打样定制）
        </view>
        <image
          :src="resultBoardUrl"
          mode="widthFix"
          class="result-img"
          @tap="previewImage(resultBoardUrl)"
        />
      </view>

      <!-- 一句话继续微调 -->
      <view v-if="rawBoardRelativeUrl" class="refine-box">
        <view class="refine-title">满意 90%？Seedream 5.5 一句话精准微调</view>
        <view class="row" style="gap: 12rpx; margin-top: 10rpx;">
          <input
            v-model="refineNote"
            class="refine-input"
            maxlength="120"
            placeholder="例如：无名指花画小一点、换短方圆、底色再透一点"
          />
          <button class="refine-btn" @tap="onRefineSubmit">微调</button>
        </view>
      </view>

      <!-- Seedream 5.5 特色工作台：一键拆 10 片单甲 / 合成小红书晒单海报 -->
      <view class="row" style="margin-top: 14rpx; gap: 12rpx;">
        <button
          v-if="rawBoardRelativeUrl"
          class="mini-action feature55"
          :disabled="decomposing"
          @tap="onDecomposeBoard('NAIL_SPLIT')"
        >
          {{ decomposing ? '5.5 拆片中...' : '✂️ 5.5 拆 10 片单甲' }}
        </button>
        <button
          v-if="resultImageUrl && resultArtwork?.pipelineMode !== 'SEEDREAM_55_POSTER'"
          class="mini-action feature55"
          @tap="onGeneratePoster"
        >
          📰 5.5 合成晒单海报
        </button>
        <button
          v-if="resultArtwork?.pipelineMode === 'SEEDREAM_55_POSTER'"
          class="mini-action feature55"
          :disabled="decomposing"
          @tap="onDecomposeBoard('POSTER_LAYERS')"
        >
          {{ decomposing ? '拆层中...' : '🧩 5.5 海报拆层识字' }}
        </button>
      </view>

      <!-- Seedream 5.5 拆出的独立透明底图层列表 -->
      <view v-if="decomposedLayers.length > 0" class="layers-box">
        <view class="refine-title" style="margin-bottom: 12rpx;">
          Seedream 5.5 已拆出 {{ decomposedLayers.length }} 个独立透明底 PNG 图层（点击看高清原片）
        </view>
        <view class="layers-grid">
          <view
            v-for="layer in decomposedLayers"
            :key="layer.zIndex"
            class="layer-item"
            @tap="previewImage(resolveMediaUrl(layer.imageUrl))"
          >
            <view class="checker-bg">
              <image :src="resolveMediaUrl(layer.imageUrl)" mode="aspectFit" class="layer-img" />
            </view>
            <view class="layer-name">{{ layer.name }}</view>
            <view v-if="layer.recognizedText" class="layer-text">文字：{{ layer.recognizedText }}</view>
          </view>
        </view>
      </view>

      <view class="row" style="margin-top: 16rpx; gap: 12rpx;">
        <button class="mini-action" @tap="saveResultToAlbum">保存原图</button>
        <button class="mini-action" @tap="shareResultToForum">发美甲墙晒图</button>
        <button class="mini-action primary" @tap="createComplianceSession">去高定下单</button>
      </view>
    </view>

    <!-- 3 场景切换 + 创作表单 -->
    <view class="card">
      <view class="scene-tabs">
        <view
          v-for="tab in SCENE_TABS"
          :key="tab.key"
          class="scene-tab"
          :class="{ active: activeScene === tab.key }"
          @tap="activeScene = tab.key"
        >
          {{ tab.label }}
        </view>
      </view>
      <view class="scene-tip">{{ activeSceneMeta.tip }}</view>

      <!-- 提示词 + AI 帮写润色 -->
      <view class="row" style="margin-bottom: 10rpx;">
        <view class="section-label" style="margin: 0;">灵感描述</view>
        <view class="enhance-btn" @tap="onEnhancePrompt">
          {{ enhancing ? '润色中...' : '✨ AI 帮我写/润色' }}
        </view>
      </view>
      <textarea
        v-model="prompt"
        class="textarea"
        maxlength="600"
        :placeholder="activeSceneMeta.placeholder"
      />
      <view class="preset-row">
        <view
          v-for="tag in QUICK_TAGS"
          :key="tag.label"
          class="preset-chip"
          @tap="prompt = tag.text"
        >
          {{ tag.label }}
        </view>
      </view>

      <!-- 场景 1 & 2：参考图上传 -->
      <template v-if="activeScene !== 'TRY_ON_HAND'">
        <view class="section-label">
          {{ activeScene === 'OOTD_MATCH' ? '上传穿搭 / 礼服 / 汉服 / 鲜花照片' : '上传参考美甲图（可选，来图改款）' }}
        </view>
        <view v-if="refImageUrl" class="ref-box">
          <image :src="refPreviewUrl" mode="aspectFill" class="ref-thumb" @tap="previewImage(refPreviewUrl)" />
          <view style="flex: 1; margin-left: 16rpx;">
            <view style="font-weight: 600; font-size: 25rpx;">
              {{ activeScene === 'OOTD_MATCH' ? '已载入穿搭灵感图' : '已载入参考美甲图' }}
            </view>
            <view v-if="activeScene === 'STYLE_REMIX'" class="chip-grid" style="margin-top: 10rpx;">
              <view
                v-for="rs in REF_STRATEGIES"
                :key="rs.key"
                class="chip small"
                :class="{ active: refStrategy === rs.key }"
                @tap="refStrategy = rs.key"
              >
                {{ rs.label }}
              </view>
            </view>
            <view class="muted" style="color: #d64545; margin-top: 8rpx;" @tap="refImageUrl = ''">移除图片</view>
          </view>
        </view>
        <button v-else class="upload-btn" :disabled="uploadingRef" @tap="chooseImageFor('ref')">
          {{
            uploadingRef
              ? '上传中...'
              : activeScene === 'OOTD_MATCH'
                ? '+ 上传穿搭 / 汉服 / 鲜花图（提取配色生甲）'
                : '+ 从相册选小红书参考图（自动去水印改款）'
          }}
        </button>
      </template>

      <!-- 场景 3（或可选叠加）：拍自己真手照直接 AI 试戴 -->
      <view class="section-label">
        {{ activeScene === 'TRY_ON_HAND' ? '上传您的真手照片（必填，建议自然窗光拍摄）' : '试戴到我的真手上（可选）' }}
      </view>
      <view v-if="handImageUrl" class="ref-box">
        <image :src="handPreviewUrl" mode="aspectFill" class="ref-thumb" @tap="previewImage(handPreviewUrl)" />
        <view style="flex: 1; margin-left: 16rpx;">
          <view style="font-weight: 600; font-size: 25rpx;">已载入您的真手照</view>
          <view class="muted" style="margin-top: 6rpx;">AI 将自动把定制穿戴甲自然贴合到您的手上</view>
          <view class="muted" style="color: #d64545; margin-top: 8rpx;" @tap="handImageUrl = ''">移除真手照</view>
        </view>
      </view>
      <button v-else class="upload-btn hand-upload" :disabled="uploadingHand" @tap="chooseImageFor('hand')">
        {{ uploadingHand ? '上传真手照...' : '+ 拍摄 / 选择自己的真手照（AI 真实试戴）' }}
      </button>

      <!-- 甲型（后端按短甲 / 杏仁 / 芭蕾精准匹配同甲型纯裸母版） -->
      <view class="section-label">甲型尺寸（精准锁甲型）</view>
      <view class="chip-grid">
        <view
          v-for="s in SHAPES"
          :key="s.key"
          class="chip"
          :class="{ active: selectedShape === s.key }"
          @tap="selectedShape = s.key"
        >
          {{ s.label }}
        </view>
      </view>

      <!-- 拍摄氛围 / 风格 -->
      <view class="section-label">小红书拍摄氛围</view>
      <view class="chip-grid">
        <view
          v-for="st in STYLES"
          :key="st.key"
          class="chip"
          :class="{ active: selectedStyle === st.key }"
          @tap="selectedStyle = st.key"
        >
          {{ st.label }}
        </view>
      </view>

      <!-- 材质工艺 -->
      <view class="section-label">材质工艺</view>
      <view class="chip-grid">
        <view
          v-for="f in FINISHES"
          :key="f.key || 'auto'"
          class="chip"
          :class="{ active: selectedFinish === f.key }"
          @tap="selectedFinish = f.key"
        >
          {{ f.label }}
        </view>
      </view>

      <!-- 肤色显白适配 -->
      <view class="row section-label" style="margin-bottom: 12rpx;">
        <text>肤色显白适配</text>
        <text class="toggle-link" @tap="useSkinTone = !useSkinTone">
          {{ useSkinTone ? '已开启' : '已关闭' }}
        </text>
      </view>
      <view v-if="useSkinTone" class="chip-grid">
        <view
          v-for="tone in SKIN_TONES"
          :key="tone"
          class="chip"
          :class="{ active: skinTone === tone }"
          @tap="skinTone = tone"
        >
          {{ tone }}
        </view>
      </view>

      <!-- AI 模型引擎（Seedream 5.5 旗舰 / 5.0 Pro 艺术 / 联手模式） -->
      <view class="section-label">AI 模型引擎</view>
      <view class="chip-grid">
        <view
          v-for="m in MODEL_TIERS"
          :key="m.key"
          class="chip"
          :class="{ active: selectedModelTier === m.key }"
          @tap="selectedModelTier = m.key"
        >
          {{ m.label }}
        </view>
      </view>
      <view class="muted" style="margin-top: 8rpx;">
        {{ MODEL_TIERS.find((m) => m.key === selectedModelTier)?.desc }}
      </view>

      <!-- 出图形态：3:4 小红书实拍 / 5.5 原生透明底 10 指免抠 PNG -->
      <view class="section-label">出图形态</view>
      <view class="chip-grid">
        <view
          v-for="om in OUTPUT_MODES"
          :key="om.key"
          class="chip"
          :class="{ active: selectedOutputMode === om.key }"
          @tap="selectedOutputMode = om.key"
        >
          {{ om.label }}
        </view>
      </view>

      <!-- 画质管线 -->
      <view v-if="selectedOutputMode === 'ON_HAND' && !handImageUrl && activeScene === 'STYLE_REMIX'" style="margin-top: 8rpx;">
        <view class="section-label">生成管线</view>
        <view class="chip-grid">
          <view
            v-for="tier in PIPELINE_TIERS"
            :key="tier.key"
            class="chip"
            :class="{ active: selectedTier === tier.key }"
            @tap="selectedTier = tier.key"
          >
            {{ tier.label }}
          </view>
        </view>
        <view class="muted" style="margin-top: 8rpx;">
          {{ PIPELINE_TIERS.find((t) => t.key === selectedTier)?.desc }}
        </view>
      </view>

      <button
        class="btn btn-primary generate-btn"
        :class="{ 'btn-disabled': generating }"
        @tap="submitJob()"
      >
        {{
          generating
            ? 'AI 精绘渲染中...'
            : selectedOutputMode === 'TRANSPARENT_BOARD'
              ? 'Seedream 5.5 直出透明底 10 指 PNG'
              : handImageUrl
                ? '立即生成并试戴到我的手上'
                : '立即生成 2K 小红书实拍方案'
        }}
      </button>
    </view>

    <!-- 最近灵感作品 -->
    <view v-if="recentWorks.length > 0" class="card">
      <view class="row" style="margin-bottom: 16rpx;">
        <view class="list-title" style="margin-bottom: 0;">最近灵感作品</view>
        <view class="muted" @tap="goAiWorks">查看全部 ›</view>
      </view>
      <view class="works-grid">
        <view
          v-for="work in recentWorks"
          :key="work.id"
          class="work-item"
          @tap="previewImage(resolveMediaUrl(work.resultImageUrl))"
        >
          <image :src="resolveMediaUrl(work.resultImageUrl)" mode="aspectFill" class="work-img" />
          <view class="work-caption">{{ work.prompt || work.shape }}</view>
        </view>
      </view>
    </view>

    <!-- 高定设计会话 -->
    <view v-if="sessions.length > 0" class="card">
      <view class="row" style="margin-bottom: 12rpx;">
        <view class="list-title" style="margin-bottom: 0;">非遗高定设计会话</view>
        <view class="muted" @tap="createComplianceSession">+ 新建高定</view>
      </view>
      <view v-for="item in sessions" :key="item.id" class="cell" @tap="openSession(item)">
        <view style="flex: 1; margin-right: 16rpx;">
          <view style="font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">
            {{ item.prompt || '未命名高定设计' }}
          </view>
          <view class="muted">{{ formatTime(item.updateTime) }}</view>
        </view>
        <view :class="statusTagClass(item.taskStatus || item.status)">
          {{ statusText(item.taskStatus || item.status) }}
        </view>
      </view>
    </view>

    <LumiTabbar active="design" />
  </view>
</template>

<style scoped>
.design-page {
  padding-bottom: 140rpx;
}
.quota-pill {
  background: #edf6ee;
  color: #2f7d32;
  font-size: 22rpx;
  font-weight: 600;
  padding: 8rpx 18rpx;
  border-radius: 28rpx;
}
.sub-action {
  flex: 1;
  margin: 0;
  font-size: 23rpx;
  height: 60rpx;
  line-height: 60rpx;
  padding: 0 12rpx;
  border-radius: 30rpx;
  background: #f5f6f8;
  color: #333333;
}
.scene-tabs {
  display: flex;
  background: #f4f6f4;
  border-radius: 34rpx;
  padding: 6rpx;
  margin-bottom: 14rpx;
}
.scene-tab {
  flex: 1;
  text-align: center;
  font-size: 23rpx;
  color: #666666;
  padding: 12rpx 4rpx;
  border-radius: 28rpx;
}
.scene-tab.active {
  background: #ffffff;
  color: #2f7d32;
  font-weight: 600;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.06);
}
.scene-tip {
  font-size: 22rpx;
  color: #6b7b6d;
  background: #f6faf6;
  padding: 12rpx 16rpx;
  border-radius: 12rpx;
  margin-bottom: 18rpx;
}
.enhance-btn {
  font-size: 22rpx;
  font-weight: 600;
  color: #2f7d32;
  background: #e9f6ea;
  padding: 8rpx 18rpx;
  border-radius: 24rpx;
}
.loading-card {
  text-align: center;
  padding: 36rpx 24rpx;
  background: linear-gradient(135deg, #f8faf8 0%, #f1f6f1 100%);
}
.loading-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #2f7d32;
}
.progress-track {
  margin-top: 16rpx;
  height: 10rpx;
  background: #e2ece3;
  border-radius: 8rpx;
  overflow: hidden;
}
.progress-fill {
  height: 100%;
  background: #2f7d32;
  border-radius: 8rpx;
  transition: width 0.4s ease;
}
.result-img {
  width: 100%;
  border-radius: 16rpx;
  background: #f2f3f5;
  display: block;
}
.refine-box {
  margin-top: 18rpx;
  padding: 16rpx;
  background: #f8faf8;
  border-radius: 14rpx;
  border: 1rpx solid #e3efe4;
}
.refine-title {
  font-size: 23rpx;
  font-weight: 600;
  color: #2f5b32;
}
.refine-input {
  flex: 1;
  background: #ffffff;
  border: 1rpx solid #dce5dd;
  border-radius: 28rpx;
  padding: 10rpx 20rpx;
  font-size: 24rpx;
  height: 60rpx;
  box-sizing: border-box;
}
.refine-btn {
  margin: 0;
  height: 60rpx;
  line-height: 60rpx;
  padding: 0 26rpx;
  border-radius: 30rpx;
  background: #2f7d32;
  color: #ffffff;
  font-size: 24rpx;
}
.mini-action {
  flex: 1;
  margin: 0;
  font-size: 23rpx;
  height: 62rpx;
  line-height: 62rpx;
  padding: 0 10rpx;
  border-radius: 31rpx;
  background: #f2f4f2;
  color: #2f3b31;
}
.mini-action.primary {
  background: #2f7d32;
  color: #ffffff;
}
.mini-action.feature55 {
  background: #f0f4ff;
  color: #2f4eb8;
  border: 1rpx solid #d4dfff;
}
.layers-box {
  margin-top: 18rpx;
  padding: 16rpx;
  background: #f8faff;
  border-radius: 14rpx;
  border: 1rpx solid #dfe7ff;
}
.layers-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12rpx;
}
.layer-item {
  background: #ffffff;
  border-radius: 10rpx;
  overflow: hidden;
  border: 1rpx solid #eceef4;
}
.checker-bg {
  width: 100%;
  height: 170rpx;
  background-color: #f4f5f7;
  background-image: linear-gradient(45deg, #e5e7eb 25%, transparent 25%),
    linear-gradient(-45deg, #e5e7eb 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, #e5e7eb 75%),
    linear-gradient(-45deg, transparent 75%, #e5e7eb 75%);
  background-size: 20rpx 20rpx;
  background-position: 0 0, 0 10rpx, 10rpx -10rpx, -10rpx 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 8rpx;
  box-sizing: border-box;
}
.layer-img {
  width: 100%;
  height: 100%;
}
.layer-name {
  padding: 8rpx;
  font-size: 20rpx;
  color: #333333;
  line-height: 1.3;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.layer-text {
  padding: 0 8rpx 8rpx;
  font-size: 19rpx;
  color: #2f4eb8;
}
.preset-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 14rpx;
}
.preset-chip {
  font-size: 22rpx;
  color: #2f7d32;
  background: #eef7ef;
  padding: 8rpx 16rpx;
  border-radius: 24rpx;
}
.section-label {
  font-size: 25rpx;
  font-weight: 600;
  color: #444444;
  margin: 24rpx 0 12rpx;
}
.toggle-link {
  font-size: 23rpx;
  font-weight: 500;
  color: #2f7d32;
}
.chip-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
}
.chip {
  font-size: 23rpx;
  padding: 10rpx 20rpx;
  border-radius: 28rpx;
  background: #f5f6f7;
  color: #555555;
  border: 1rpx solid transparent;
}
.chip.small {
  font-size: 21rpx;
  padding: 6rpx 14rpx;
}
.chip.active {
  background: #edf6ee;
  color: #2f7d32;
  border-color: #2f7d32;
  font-weight: 600;
}
.ref-box {
  display: flex;
  align-items: flex-start;
  padding: 16rpx;
  background: #fafafa;
  border-radius: 14rpx;
  border: 1rpx solid #ececec;
}
.ref-thumb {
  width: 140rpx;
  height: 180rpx;
  border-radius: 10rpx;
  background: #eeeeee;
  flex-shrink: 0;
}
.upload-btn {
  width: 100%;
  margin: 0;
  font-size: 24rpx;
  height: 76rpx;
  line-height: 76rpx;
  border-radius: 14rpx;
  background: #f7f8fa;
  color: #444444;
  border: 1rpx dashed #cccccc;
}
.hand-upload {
  background: #f5fbf5;
  color: #2f7d32;
  border-color: #9ecfa1;
}
.generate-btn {
  margin-top: 28rpx;
  background: #2f7d32;
}
.works-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16rpx;
}
.work-item {
  border-radius: 12rpx;
  overflow: hidden;
  background: #f8f8f8;
}
.work-img {
  width: 100%;
  height: 360rpx;
  display: block;
  background: #efefef;
}
.work-caption {
  padding: 12rpx;
  font-size: 23rpx;
  color: #333333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
