<script setup lang="ts">
import type {
  AdoptCreationResultInput,
  CreationResult,
  CreationTask,
  NailId,
} from '#/api/nail';

import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';

import {
  ArrowLeftOutlined,
  CheckOutlined,
  RedoOutlined,
  StopOutlined,
  WarningOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Checkbox as ACheckbox,
  Descriptions as ADescriptions,
  DescriptionsItem as ADescriptionsItem,
  Empty as AEmpty,
  Image as AImage,
  ImagePreviewGroup as AImagePreviewGroup,
  Input as AInput,
  Modal as AModal,
  Select as ASelect,
  Skeleton as ASkeleton,
  Space as ASpace,
  Textarea as ATextarea,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import {
  assetCategoryOptions,
  assetTagOptions,
  colorFamilyOptions,
  copyrightStatusOptions,
  designStyleOptions,
  finishOptions,
  nailOptionLabel,
  nailShapeOptions,
} from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { useLatestRequest } from '../_shared/use-latest-request';
import { creationReviewLabel, experienceDesignId } from './presentation';

const props = defineProps<{ taskId: NailId | undefined }>();

const emit = defineEmits<{
  back: [];
  changed: [];
  createdIteration: [task: CreationTask];
}>();

const task = ref<CreationTask>();
const loading = ref(false);
const iterationPrompt = ref('');
const replaying = ref(false);
const iterating = ref(false);

const reviewOpen = ref(false);
const reviewMode = ref<'adopt' | 'reject'>('adopt');
const reviewSaving = ref(false);
const currentResult = ref<CreationResult>();
const rejectReason = ref('');
const adoptForm = reactive<AdoptCreationResultInput>({
  aiUsable: true,
  category: '',
  colorFamily: '',
  copyrightStatus: 'ORIGINAL',
  craft: '',
  name: '',
  nailShape: '',
  reviewNote: '',
  status: 'ACTIVE',
  style: '',
  tags: [],
});

const isPending = (status: string) => ['PENDING', 'RUNNING'].includes(status);

const sortedResults = computed(() =>
  [...(task.value?.results ?? [])].sort(
    (a, b) => (b.score ?? 0) - (a.score ?? 0) || a.sort - b.sort,
  ),
);

const reviewTitle = computed(() =>
  reviewMode.value === 'adopt' ? '采纳为正式款式' : '拒绝创作结果',
);

const specTags = computed(() => {
  const item = task.value;
  if (!item) return [];
  return [
    nailOptionLabel(item.nailShape),
    nailOptionLabel(item.finish),
    nailOptionLabel(item.designStyle),
    nailOptionLabel(item.layoutStyle),
    item.trendPreset === 'CUSTOM'
      ? undefined
      : nailOptionLabel(item.trendPreset),
    item.colorPalette || undefined,
    item.taskType === 'IMAGE_TO_IMAGE'
      ? `参考图 · ${nailOptionLabel(item.referenceStrategy)}`
      : undefined,
  ].filter(Boolean);
});

const beginDetailRequest = useLatestRequest();

async function loadDetail(silent = false) {
  if (!props.taskId) {
    task.value = undefined;
    return;
  }
  const isCurrent = beginDetailRequest();
  if (!silent) {
    loading.value = true;
    task.value = undefined;
  }
  try {
    const result = await nailApi.creationGet(props.taskId);
    if (!isCurrent()) return;
    task.value = result;
    if (!iterationPrompt.value) iterationPrompt.value = result.prompt;
    schedulePoll();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    if (!silent && isCurrent()) loading.value = false;
  }
}

let pollTimer: number | undefined;
function schedulePoll() {
  if (pollTimer) {
    window.clearInterval(pollTimer);
    pollTimer = undefined;
  }
  if (task.value && isPending(task.value.status)) {
    pollTimer = window.setInterval(async () => {
      if (document.visibilityState !== 'visible') return;
      await loadDetail(true);
      if (task.value && !isPending(task.value.status)) {
        if (pollTimer) {
          window.clearInterval(pollTimer);
          pollTimer = undefined;
        }
        emit('changed');
      }
    }, 2500);
  }
}

watch(
  () => props.taskId,
  () => {
    iterationPrompt.value = '';
    loadDetail();
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  if (pollTimer) window.clearInterval(pollTimer);
});

function openReview(result: CreationResult, mode: 'adopt' | 'reject') {
  currentResult.value = result;
  reviewMode.value = mode;
  rejectReason.value = '';
  Object.assign(adoptForm, {
    aiUsable: true,
    category: '',
    colorFamily: '',
    copyrightStatus: 'ORIGINAL',
    craft: task.value?.finish ?? '',
    name: task.value?.title ?? '',
    reviewNote: '',
    status: 'ACTIVE',
    style: task.value?.designStyle ?? '',
    tags: [],
  });
  reviewOpen.value = true;
}

async function saveReview() {
  if (!currentResult.value) return;
  if (reviewMode.value === 'reject' && !rejectReason.value.trim()) {
    message.warning('请填写拒绝原因');
    return;
  }
  const name = adoptForm.name.trim();
  if (reviewMode.value === 'adopt' && !name) {
    message.warning('请填写正式资产名称');
    return;
  }
  reviewSaving.value = true;
  try {
    const id = currentResult.value.id;
    const key = `creation:review:${reviewMode.value}:${id}`;
    if (reviewMode.value === 'adopt') {
      await runIdempotent(key, (rid) =>
        nailApi.creationAdopt(id, { ...adoptForm, name }, rid),
      );
      message.success('已采纳为正式款式资产');
    } else {
      await runIdempotent(key, (rid) =>
        nailApi.creationReject(id, rejectReason.value.trim(), rid),
      );
      message.success('结果已拒绝');
    }
    reviewOpen.value = false;
    await loadDetail(true);
    emit('changed');
  } finally {
    reviewSaving.value = false;
  }
}

/** 基于当前任务参数发起一次新创作；参考图未随 VO 返回，图生图任务回退为文字创作。 */
async function iterate() {
  const item = task.value;
  if (!item || iterationPrompt.value.trim().length < 2) return;
  iterating.value = true;
  try {
    const prompt = iterationPrompt.value.trim();
    const created = await runIdempotent(
      `creation:iterate:${item.id}:${Date.now()}`,
      (rid) =>
        nailApi.creationCreate(
          {
            aspectRatio: item.aspectRatio,
            colorPalette: item.colorPalette,
            creativeMode: item.creativeMode,
            designStyle: item.designStyle,
            finish: item.finish,
            layoutStyle: item.layoutStyle,
            nailShape: item.nailShape,
            outputCount: item.outputCount,
            prompt,
            referenceStrategy: item.referenceStrategy,
            resolution: item.resolution,
            taskType: 'TEXT_TO_IMAGE',
            title: `${item.title} · 迭代`.slice(0, 160),
            trendPreset: item.trendPreset,
          },
          rid,
        ),
    );
    iterationPrompt.value = '';
    message.success('迭代任务已创建');
    emit('createdIteration', created);
  } finally {
    iterating.value = false;
  }
}

/** 固定随机种子同参数重生成，用于复现同一构图。 */
async function replayWithSameSeed() {
  const item = task.value;
  if (!item?.seed) return;
  replaying.value = true;
  try {
    const created = await runIdempotent(
      `creation:replay:${item.id}:${Date.now()}`,
      (rid) =>
        nailApi.creationCreate(
          {
            aspectRatio: item.aspectRatio,
            colorPalette: item.colorPalette,
            creativeMode: item.creativeMode,
            designStyle: item.designStyle,
            finish: item.finish,
            layoutStyle: item.layoutStyle,
            nailShape: item.nailShape,
            outputCount: item.outputCount,
            prompt: item.prompt,
            referenceStrategy: item.referenceStrategy,
            resolution: item.resolution,
            seed: item.seed,
            taskType: 'TEXT_TO_IMAGE',
            title: `${item.title} · 复现`.slice(0, 160),
            trendPreset: item.trendPreset,
          },
          rid,
        ),
    );
    message.success('复现任务已创建');
    emit('createdIteration', created);
  } finally {
    replaying.value = false;
  }
}
</script>

<template>
  <main class="detail-stage">
    <ASkeleton v-if="loading" class="detail-skeleton" active />
    <template v-else-if="task">
      <header class="detail-header">
        <div class="header-copy">
          <AButton
            class="back-button"
            size="small"
            type="text"
            @click="emit('back')"
          >
            <template #icon><ArrowLeftOutlined /></template>
            返回创作台
          </AButton>
          <div class="title-line">
            <div class="title-copy">
              <span>DESIGN ARCHIVE · {{ task.id }}</span>
              <h1>{{ task.title }}</h1>
            </div>
            <AButton
              v-if="task.seed"
              :loading="replaying"
              size="small"
              title="同参数再生成（固定随机种子）"
              v-access:code="['nail:creation:create']"
              @click="replayWithSameSeed"
            >
              <template #icon><RedoOutlined /></template>
              复现
            </AButton>
          </div>
          <div class="meta-row">
            <span>{{ nailOptionLabel(task.creativeMode) }}</span>
            <i></i>
            <span>{{ task.aspectRatio }}</span>
            <i></i>
            <span>{{ task.resolution }}</span>
            <i></i>
            <span>{{ task.createTime }}</span>
          </div>
        </div>
      </header>

      <section class="prompt-panel">
        <div class="panel-heading">
          <span>CREATIVE BRIEF</span>
          <small>{{ nailOptionLabel(task.taskType) }}</small>
        </div>
        <p>{{ task.prompt }}</p>
        <div class="spec-tags">
          <span v-for="tag in specTags" :key="tag">{{ tag }}</span>
        </div>
      </section>

      <section class="result-area">
        <div v-if="isPending(task.status)" class="generating-state">
          <div class="loading-nails">
            <i v-for="item in 5" :key="item"></i>
          </div>
          <div class="generating-copy">
            <b>正在研色与模拟材质</b>
            <p>生成通常需要几十秒，离开页面不会中断任务。</p>
          </div>
        </div>

        <AImagePreviewGroup v-else-if="sortedResults.length > 0">
          <div
            class="result-grid"
            :class="[{ single: sortedResults.length === 1 }]"
          >
            <article
              v-for="(result, index) in sortedResults"
              :key="result.id"
              class="result-card"
            >
              <AImage :alt="`方案 ${index + 1}`" :src="result.previewUrl" />
              <footer>
                <div class="result-copy">
                  <span>方案 {{ index + 1 }}</span>
                  <small>
                    {{ result.width }} × {{ result.height }} ·
                    {{ creationReviewLabel(result.reviewStatus) }}
                    <template v-if="result.score">
                      · 美学 {{ result.score }}
                    </template>
                  </small>
                </div>
                <ASpace
                  v-if="result.reviewStatus === 'PENDING'"
                  class="result-actions"
                  :size="6"
                >
                  <AButton
                    size="small"
                    type="primary"
                    v-access:code="['nail:creation:adopt']"
                    @click="openReview(result, 'adopt')"
                  >
                    <template #icon><CheckOutlined /></template>
                    采纳
                  </AButton>
                  <AButton
                    danger
                    size="small"
                    v-access:code="['nail:creation:review']"
                    @click="openReview(result, 'reject')"
                  >
                    <template #icon><StopOutlined /></template>
                    拒绝
                  </AButton>
                </ASpace>
                <ASpace v-else-if="result.adoptedStyleAssetId">
                  <span class="adopted-note">
                    已形成资产 #{{ result.adoptedStyleAssetId }}
                  </span>
                  <RouterLink
                    v-if="
                      result.reviewStatus === 'ADOPTED' &&
                      experienceDesignId(result.id)
                    "
                    v-access:code="['nail:experience:list']"
                    :to="{
                      path: '/nail/experience-3d',
                      query: { designId: experienceDesignId(result.id) },
                    }"
                  >
                    制作 3D 预览
                  </RouterLink>
                  <span v-else-if="result.reviewStatus === 'ADOPTED'">
                    设计编号格式异常，暂无法进入 3D 预览
                  </span>
                </ASpace>
              </footer>
              <p v-if="result.reviewNote" class="review-note">
                审阅：{{ result.reviewNote }}
              </p>
            </article>
          </div>
        </AImagePreviewGroup>

        <div v-else class="failed-state">
          <WarningOutlined class="failed-icon" />
          <b>本次生成没有得到可用结果</b>
          <p>{{ task.errorMessage || '请调整设计意图后重新生成。' }}</p>
          <AButton
            v-access:code="['nail:creation:create']"
            size="small"
            @click="emit('back')"
          >
            返回创作台调整
          </AButton>
        </div>
      </section>

      <section class="iteration-composer">
        <ATextarea
          v-model:value="iterationPrompt"
          :auto-size="{ minRows: 1, maxRows: 3 }"
          :bordered="false"
          :maxlength="1000"
          placeholder="继续修改，例如：保留配色，把重点甲改为极细法式边，减少金属元素。"
        />
        <AButton
          :disabled="iterationPrompt.trim().length < 2"
          :loading="iterating"
          class="iterate-button"
          v-access:code="['nail:creation:create']"
          @click="iterate"
        >
          再次生成
        </AButton>
      </section>
    </template>

    <AEmpty
      v-else
      class="missing-state"
      description="该设计档案不存在或已被清理"
    >
      <AButton type="primary" @click="emit('back')">返回创作台</AButton>
    </AEmpty>
  </main>

  <AModal
    v-model:open="reviewOpen"
    :confirm-loading="reviewSaving"
    :title="reviewTitle"
    width="min(700px, 94vw)"
    @ok="saveReview"
  >
    <div v-if="reviewMode === 'adopt' && currentResult" class="adopt-body">
      <AImage
        :alt="`结果 ${currentResult.id}`"
        :height="88"
        :src="currentResult.previewUrl"
        :width="88"
        class="adopt-preview"
      />
      <ADescriptions :column="1" size="small">
        <ADescriptionsItem label="尺寸">
          {{ currentResult.width }} × {{ currentResult.height }}
        </ADescriptionsItem>
        <ADescriptionsItem v-if="currentResult.score" label="美学评分">
          {{ currentResult.score }}
        </ADescriptionsItem>
      </ADescriptions>
    </div>
    <div class="adopt-form">
      <div v-if="reviewMode === 'adopt'" class="form-grid three">
        <label class="field">
          <span>资产名称</span>
          <AInput v-model:value="adoptForm.name" :maxlength="160" />
        </label>
        <label class="field">
          <span>版权状态</span>
          <ASelect
            v-model:value="adoptForm.copyrightStatus"
            :options="copyrightStatusOptions"
          />
        </label>
        <label class="field">
          <span>资产状态</span>
          <ASelect
            v-model:value="adoptForm.status"
            :options="[
              { label: '启用', value: 'ACTIVE' },
              { label: '停用', value: 'INACTIVE' },
            ]"
          />
        </label>
      </div>
      <div v-if="reviewMode === 'adopt'" class="form-grid three">
        <label class="field">
          <span>分类</span>
          <ASelect
            v-model:value="adoptForm.category"
            allow-clear
            placeholder="款式分类"
            :options="assetCategoryOptions"
          />
        </label>
        <label class="field">
          <span>风格</span>
          <ASelect
            v-model:value="adoptForm.style"
            allow-clear
            placeholder="设计风格"
            :options="designStyleOptions"
          />
        </label>
        <label class="field">
          <span>色系</span>
          <ASelect
            v-model:value="adoptForm.colorFamily"
            allow-clear
            placeholder="主色系"
            :options="colorFamilyOptions"
          />
        </label>
        <label class="field">
          <span>推荐甲型</span>
          <ASelect
            v-model:value="adoptForm.nailShape"
            allow-clear
            placeholder="甲型"
            :options="nailShapeOptions"
          />
        </label>
        <label class="field">
          <span>主要工艺</span>
          <ASelect
            v-model:value="adoptForm.craft"
            allow-clear
            placeholder="工艺"
            :options="finishOptions"
          />
        </label>
        <label class="field">
          <span>标签</span>
          <ASelect
            v-model:value="adoptForm.tags"
            mode="tags"
            placeholder="场景标签，可输入自定义"
            :options="assetTagOptions"
          />
        </label>
      </div>
      <label v-if="reviewMode === 'reject'" class="field">
        <span>拒绝原因</span>
        <ATextarea v-model:value="rejectReason" :maxlength="500" :rows="4" />
      </label>
      <label v-else class="field">
        <span>审阅备注</span>
        <ATextarea
          v-model:value="adoptForm.reviewNote"
          :maxlength="500"
          :rows="3"
        />
      </label>
      <ACheckbox
        v-if="reviewMode === 'adopt'"
        v-model:checked="adoptForm.aiUsable"
      >
        允许用于后续 AI 创作参考
      </ACheckbox>
    </div>
  </AModal>
</template>

<style scoped>
.detail-stage {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
  align-content: start;
}

.detail-skeleton {
  padding: 26px;
}

.detail-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 26px;
  border-bottom: 1px solid hsl(var(--border));
  background: hsl(var(--muted) / 45%);
}

.back-button {
  margin-left: -8px;
  color: hsl(var(--muted-foreground));
}

.title-line {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 8px;
}

.title-copy {
  min-width: 0;
}

.title-copy span {
  color: var(--studio-rose);
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 9.5px;
  letter-spacing: 0.16em;
}

.title-copy h1 {
  margin: 4px 0 0;
  overflow: hidden;
  font-size: 20px;
  font-weight: 640;
  letter-spacing: -0.03em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meta-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 9px;
  color: hsl(var(--muted-foreground));
  font-size: 11px;
}

.meta-row i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: hsl(var(--muted-foreground) / 50%);
}

.prompt-panel {
  padding: 20px 26px;
  border-bottom: 1px solid hsl(var(--border));
}

.panel-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.panel-heading span {
  color: var(--studio-rose);
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 9.5px;
  letter-spacing: 0.15em;
}

.panel-heading small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.prompt-panel p {
  max-width: 80ch;
  margin: 10px 0 12px;
  color: hsl(var(--foreground) / 88%);
  font-size: 13.5px;
  line-height: 1.8;
}

.spec-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.spec-tags span {
  padding: 4px 8px;
  border: 1px solid hsl(var(--border));
  border-radius: 5px;
  background: hsl(var(--muted) / 40%);
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.result-area {
  padding: 22px 26px 24px;
}

.generating-state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 30px;
  min-height: 300px;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--muted) / 30%);
}

.loading-nails {
  display: flex;
  align-items: flex-end;
  gap: 5px;
  height: 56px;
}

.loading-nails i {
  width: 14px;
  height: 40px;
  border: 1px solid var(--studio-rose-border);
  border-radius: 8px 8px 5px 5px;
  background: var(--studio-rose-soft);
  animation: craft 1.25s ease-in-out infinite alternate;
}

.loading-nails i:nth-child(2),
.loading-nails i:nth-child(4) {
  height: 50px;
  animation-delay: 0.15s;
}

.loading-nails i:nth-child(3) {
  height: 55px;
  animation-delay: 0.3s;
}

@keyframes craft {
  to {
    background: var(--studio-rose-fill);
    transform: translateY(-5px);
  }
}

.generating-copy b {
  font-size: 14px;
  font-weight: 620;
}

.generating-copy p {
  margin: 6px 0 0;
  color: hsl(var(--muted-foreground));
  font-size: 11.5px;
}

.result-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.result-grid.single {
  grid-template-columns: minmax(0, 420px);
}

.result-card {
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--muted) / 30%);
}

.result-card :deep(.ant-image) {
  display: block;
  width: 100%;
  aspect-ratio: 1;
  background: hsl(var(--muted));
}

.result-card :deep(img) {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.result-card footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px 10px;
  padding: 10px 12px;
}

.result-copy {
  display: grid;
  min-width: 0;
  gap: 2px;
}

.result-copy span {
  font-size: 12.5px;
  font-weight: 620;
}

.result-copy small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.result-actions {
  justify-content: flex-end;
}

.adopted-note {
  color: #4c9c72;
  font-size: 11px;
}

.review-note {
  margin: 0;
  padding: 0 12px 10px;
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.failed-state {
  display: grid;
  min-height: 280px;
  place-items: center;
  place-content: center;
  gap: 8px;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--muted) / 30%);
  text-align: center;
}

.failed-icon {
  color: #c95d63;
  font-size: 26px;
}

.failed-state b {
  color: hsl(var(--foreground));
  font-size: 14px;
}

.failed-state p {
  max-width: 52ch;
  margin: 0;
  color: hsl(var(--muted-foreground));
  font-size: 11.5px;
}

.iteration-composer {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: end;
  gap: 10px;
  margin: 0 26px 22px;
  padding: 10px;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--muted) / 40%);
}

.iteration-composer :deep(.ant-input) {
  color: hsl(var(--foreground));
  font-size: 12.5px;
  line-height: 1.6;
}

.iterate-button {
  background: hsl(var(--foreground));
  border-color: hsl(var(--foreground));
  color: hsl(var(--background));
}

.iterate-button:disabled {
  color: hsl(var(--background) / 60%);
  opacity: 0.5;
}

.missing-state {
  padding: 60px 0;
}

.adopt-body {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 14px;
}

.adopt-preview {
  border-radius: 6px;
  object-fit: cover;
  overflow: hidden;
}

.adopt-form {
  display: grid;
  gap: 12px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-grid.three {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.field {
  display: grid;
  gap: 6px;
}

.field > span {
  color: hsl(var(--foreground) / 80%);
  font-size: 11.5px;
  font-weight: 620;
}

@media (max-width: 760px) {
  .detail-header,
  .prompt-panel,
  .result-area {
    padding-right: 18px;
    padding-left: 18px;
  }

  .result-grid,
  .result-grid.single {
    grid-template-columns: 1fr;
  }

  .result-card footer {
    align-items: flex-start;
    flex-direction: column;
  }

  .iteration-composer {
    margin: 0 18px 18px;
    grid-template-columns: 1fr;
  }

  .form-grid,
  .form-grid.three {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .loading-nails i {
    animation: none;
  }
}
</style>
