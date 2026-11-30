<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type {
  CalibrationResult,
  HandPhoto,
  HandProfileQueueItem,
  HandProfileView,
  HandSide,
  HandSize,
  MeasurementSource,
} from '#/api/nail/hand-profile';

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined, RightOutlined } from '@ant-design/icons-vue';
import {
  Form as AForm,
  FormItem as AFormItem,
  Image as AImage,
  Alert,
  Skeleton as ASkeleton,
  Button,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Tag,
  Textarea,
  Tooltip,
} from 'ant-design-vue';

import { handProfileAdminApi } from '#/api/nail/hand-profile';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

const FINGERS: { label: string; short: string; value: string }[] = [
  { label: '左手拇指 LEFT_THUMB', short: '左手拇指', value: 'LEFT_THUMB' },
  { label: '左手食指 LEFT_INDEX', short: '左手食指', value: 'LEFT_INDEX' },
  { label: '左手中指 LEFT_MIDDLE', short: '左手中指', value: 'LEFT_MIDDLE' },
  { label: '左手无名指 LEFT_RING', short: '左手无名指', value: 'LEFT_RING' },
  { label: '左手小指 LEFT_LITTLE', short: '左手小指', value: 'LEFT_LITTLE' },
  { label: '右手拇指 RIGHT_THUMB', short: '右手拇指', value: 'RIGHT_THUMB' },
  { label: '右手食指 RIGHT_INDEX', short: '右手食指', value: 'RIGHT_INDEX' },
  { label: '右手中指 RIGHT_MIDDLE', short: '右手中指', value: 'RIGHT_MIDDLE' },
  { label: '右手无名指 RIGHT_RING', short: '右手无名指', value: 'RIGHT_RING' },
  { label: '右手小指 RIGHT_LITTLE', short: '右手小指', value: 'RIGHT_LITTLE' },
];

/** 表格与磁贴空间有限，省略掉后面的枚举名；枚举名保留在 title 里供核对接口字段。 */
function fingerLabel(finger: string) {
  return FINGERS.find((item) => item.value === finger)?.label ?? finger;
}

function shortFinger(finger: string) {
  return FINGERS.find((item) => item.value === finger)?.short ?? finger;
}

function sideLabel(side: HandSide) {
  return side === 'LEFT' ? '左手' : '右手';
}

// ---------- queue ----------
const rows = ref<HandProfileQueueItem[]>([]);
const loading = ref(false);
const failed = ref(false);
const afterId = ref('0');
const hasMore = ref(false);

const consumerCount = computed(
  () => new Set(rows.value.map((item) => String(item.consumerId))).size,
);

/** 分区标题右侧的口径说明：拼成整串交给模板，避免模板里长表达式被折行。 */
const queueNote = computed(
  () => `已加载 ${rows.value.length} 个档案 · ${consumerCount.value} 位消费者`,
);
const photoNote = computed(
  () => `共 ${selected.value?.photos.length ?? 0} 张 · 点击可放大查看`,
);

async function load(reset = true) {
  if (reset) afterId.value = '0';
  loading.value = true;
  failed.value = false;
  try {
    const result = await handProfileAdminApi.queue(afterId.value);
    if (reset) {
      rows.value = result;
      // 校准完成后档案会离开待校准队列，此时右栏再留着它就是过期数据。
      if (activeId.value && !result.some((item) => sameId(item.id))) {
        clearSelection();
      }
    } else {
      const seen = new Set(rows.value.map((item) => item.id));
      rows.value = [
        ...rows.value,
        ...result.filter((item) => !seen.has(item.id)),
      ];
    }
    hasMore.value = result.length > 0;
    const last = result[result.length - 1];
    if (last) afterId.value = String(last.id);
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

async function loadMore() {
  await load(false);
}

// 进入页面即拉取队列：此前只有点「刷新」才会请求，列表默认永远是空的。
onMounted(() => load());

// ---------- 右栏详情：不使用抽屉，选中即原地展开，便于左右对照 ----------
const detailLoading = ref(false);
const detailFailed = ref(false);
const activeId = ref('');
const selected = ref<HandProfileView>();
let detailGeneration = 0;

function sameId(id: number | string) {
  return String(id) === activeId.value;
}

/** 后端按手指枚举顺序返回左手 5 指、右手 5 指，正好按左右手各占一行。 */
const sizeTiles = computed(() =>
  FINGERS.flatMap((item) => {
    const size = selected.value?.sizes.find((row) => row.finger === item.value);
    return size ? [{ ...size, short: shortFinger(size.finger) }] : [];
  }),
);

const sizeGroups = computed(() => [
  { label: '左手', tiles: sizeTiles.value.slice(0, 5) },
  { label: '右手', tiles: sizeTiles.value.slice(5) },
]);

/** 状态与版本已在标题行出现，这里只补接口里其余可核对字段，避免同一信息占两块地方。 */
const overviewItems = computed(() => {
  const profile = selected.value;
  if (!profile) return [];
  return [
    { label: '测量记录 ID', value: profile.measurementId },
    { label: '候选版本', value: profile.candidateVersionId || '-' },
    { label: '确认版本', value: profile.confirmedVersionId || '-' },
    { label: '手型照片', value: `${profile.photos.length} 张` },
  ];
});

// ---------- 手型照片：鉴权读链路只接受 X-Request-Id，<img> 无法带该头，只能取 blob。 ----------
const photoUrls = ref<Record<string, string>>({});
const photoFailed = ref<Record<string, boolean>>({});
let photoGeneration = 0;

function releasePhotos() {
  Object.values(photoUrls.value).forEach((url) => URL.revokeObjectURL(url));
  photoUrls.value = {};
  photoFailed.value = {};
}

async function loadPhotos(photos: HandPhoto[]) {
  const generation = ++photoGeneration;
  releasePhotos();
  await Promise.all(
    photos.map(async (photo) => {
      const key = String(photo.id);
      try {
        const blob = await runIdempotent(
          `hand-profile-photo-${key}`,
          (requestId) => handProfileAdminApi.photo(key, requestId),
        );
        if (generation !== photoGeneration) return;
        photoUrls.value = {
          ...photoUrls.value,
          [key]: URL.createObjectURL(blob),
        };
      } catch {
        if (generation !== photoGeneration) return;
        photoFailed.value = { ...photoFailed.value, [key]: true };
      }
    }),
  );
}

function clearSelection() {
  detailGeneration += 1;
  activeId.value = '';
  selected.value = undefined;
  detailFailed.value = false;
  detailLoading.value = false;
  notes.value = '';
  calibrating.value = '';
  photoGeneration += 1;
  releasePhotos();
}

onBeforeUnmount(() => {
  photoGeneration += 1;
  releasePhotos();
});

// 切换选中时回收上一份照片 objectURL，避免多份大图常驻内存。
watch(activeId, () => releasePhotos());

async function inspect(record: HandProfileQueueItem) {
  const key = String(record.id);
  if (key === activeId.value) return;
  const generation = ++detailGeneration;
  activeId.value = key;
  selected.value = undefined;
  notes.value = '';
  calibrating.value = '';
  detailLoading.value = true;
  detailFailed.value = false;
  try {
    const result = await runIdempotent(`hand-profile-get-${key}`, (requestId) =>
      handProfileAdminApi.get(key, requestId),
    );
    if (generation === detailGeneration) selected.value = result;
    await loadPhotos(result.photos);
  } catch {
    if (generation === detailGeneration) detailFailed.value = true;
  } finally {
    if (generation === detailGeneration) detailLoading.value = false;
  }
}

// ---------- calibrate ----------
const notes = ref('');
const calibrating = ref<'' | CalibrationResult>('');

const CALIBRATE_OPTIONS: {
  label: string;
  type: 'default' | 'primary';
  value: CalibrationResult;
}[] = [
  { label: '通过 PASS', value: 'PASS', type: 'primary' },
  { label: '重拍照 RETAKE_PHOTO', value: 'RETAKE_PHOTO', type: 'default' },
  { label: '重测量 REMEASURE', value: 'REMEASURE', type: 'default' },
];

async function calibrate(result: CalibrationResult) {
  const profile = selected.value;
  if (!profile) return;
  if (!notes.value.trim()) {
    message.warning('请填写判定说明');
    return;
  }
  calibrating.value = result;
  const notesValue = notes.value.trim();
  try {
    await runIdempotent(
      `hand-profile-calibrate-${profile.id}-${result}-${notesValue}`,
      (requestId) =>
        handProfileAdminApi.calibrate(
          profile.id,
          {
            version: profile.version,
            measurementId: profile.measurementId,
            result,
            notes: notesValue,
          },
          requestId,
        ),
    );
    message.success('校准判定已提交');
    clearSelection();
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    calibrating.value = '';
  }
}

// ---------- measure (backfill) ----------
const measureProfileId = ref('');
const measureVersion = ref<number>(0);
const measureSource = ref<MeasurementSource>('STORE');
// 后台补录接口仅接受门店测量（STORE），套件自测来源由消费者端上报。
const MEASURE_SOURCE_OPTIONS: { label: string; value: MeasurementSource }[] = [
  { label: '门店技师测量 STORE', value: 'STORE' },
];

function emptySizes(): HandSize[] {
  return FINGERS.map((item) => ({
    finger: item.value,
    widthMm: '',
    lengthMm: '',
  }));
}

const measureSizes = ref<HandSize[]>(emptySizes());
const measureFailed = ref(false);
const measuring = ref(false);

const measureGroups = computed(() => [
  { label: '左手 5 指', sizes: measureSizes.value.slice(0, 5) },
  { label: '右手 5 指', sizes: measureSizes.value.slice(5) },
]);

function isValidMm(value: string, min: number, max: number) {
  const parsed = Number(value);
  return Number.isFinite(parsed) && parsed >= min && parsed <= max;
}

function fillFromSelected() {
  const profile = selected.value;
  if (!profile) {
    message.warning('请先在队列中打开一个档案');
    return;
  }
  measureProfileId.value = profile.id;
  measureVersion.value = profile.version;
  measureSizes.value = FINGERS.map((item) => {
    const existing = profile.sizes.find((size) => size.finger === item.value);
    return {
      finger: item.value,
      widthMm: existing?.widthMm ?? '',
      lengthMm: existing?.lengthMm ?? '',
    };
  });
}

async function submitMeasure() {
  const profileId = measureProfileId.value.trim();
  if (!profileId) {
    message.warning('请输入档案 ID');
    return;
  }
  const sizes = measureSizes.value.map((size) => ({
    finger: size.finger,
    widthMm: size.widthMm.trim(),
    lengthMm: size.lengthMm.trim(),
  }));
  if (
    sizes.some(
      (size) =>
        !isValidMm(size.widthMm, 1, 50) || !isValidMm(size.lengthMm, 1, 100),
    )
  ) {
    message.warning('请填写全部 10 根手指，宽度 1-50mm、长度 1-100mm');
    return;
  }
  const version = measureVersion.value ?? 0;
  const source = measureSource.value;
  measuring.value = true;
  measureFailed.value = false;
  try {
    await runIdempotent(
      `hand-profile-measure-${profileId}-${version}-${source}-${sizes
        .map((size) => `${size.finger}:${size.widthMm}x${size.lengthMm}`)
        .join(',')}`,
      (requestId) =>
        handProfileAdminApi.measure(
          profileId,
          { version, source, sizes },
          requestId,
        ),
    );
    message.success('测量补录已提交');
    measureSizes.value = emptySizes();
    clearSelection();
    await load();
  } catch {
    measureFailed.value = true;
  } finally {
    measuring.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="手部校准"
        description="查看手型校准队列，核对尺寸与照片并做出判定。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load()">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button v-if="hasMore" :loading="loading" @click="loadMore">
            加载更多
          </Button>
        </template>
      </NailPageHeader>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="校准队列读取失败，请重试。"
      />

      <div class="hand-calibration">
        <NailDetailSection title="待校准队列">
          <template #extra>
            <span class="queue-note">{{ queueNote }}</span>
          </template>
          <div v-if="rows.length > 0" class="hand-queue">
            <button
              v-for="record in rows"
              :key="record.id"
              type="button"
              class="hand-queue__card"
              :class="{ 'is-active': sameId(record.id) }"
              @click="inspect(record)"
            >
              <span class="hand-queue__main">
                <span class="hand-queue__title"
                  >消费者 {{ record.consumerId }}</span
                >
                <span class="hand-queue__sub mono">{{ record.id }}</span>
              </span>
              <span class="hand-queue__side">
                <Tag color="geekblue">第 {{ record.version }} 版</Tag>
                <RightOutlined class="hand-queue__arrow" />
              </span>
            </button>
          </div>
          <p v-else class="empty-note">当前没有待校准的手型档案。</p>
        </NailDetailSection>

        <NailDetailSection title="档案详情">
          <Alert
            v-if="detailFailed"
            type="error"
            show-icon
            message="档案读取失败，请重新选择后重试。"
            class="mb-4"
          />
          <ASkeleton v-if="detailLoading" active :paragraph="{ rows: 8 }" />

          <template v-else-if="selected">
            <div class="hand-detail__head">
              <span class="hand-detail__id mono">{{ selected.id }}</span>
              <Tag :color="statusColor(selected.status)">
                {{ statusLabel(selected.status) }}
              </Tag>
              <Tag color="geekblue">第 {{ selected.version }} 版</Tag>
            </div>

            <div class="hand-overview">
              <div
                v-for="item in overviewItems"
                :key="item.label"
                class="hand-overview__item"
              >
                <span class="hand-overview__label">{{ item.label }}</span>
                <span class="hand-overview__value mono">{{ item.value }}</span>
              </div>
            </div>

            <div class="hand-body">
              <div class="hand-cell">
                <div class="hand-cell__head">
                  <span class="hand-cell__title">手型照片</span>
                  <span class="queue-note">{{ photoNote }}</span>
                </div>
                <AImage.PreviewGroup v-if="selected.photos.length > 0">
                  <div class="hand-photo-grid">
                    <figure
                      v-for="photo in selected.photos"
                      :key="photo.id"
                      class="hand-photo"
                    >
                      <div class="hand-photo__frame">
                        <AImage
                          v-if="photoUrls[String(photo.id)]"
                          :src="photoUrls[String(photo.id)]"
                          :alt="`${sideLabel(photo.side)}手型照片`"
                          class="hand-photo__image"
                        />
                        <div
                          v-else-if="photoFailed[String(photo.id)]"
                          class="hand-photo__fallback is-failed"
                        >
                          照片不可用
                        </div>
                        <div v-else class="hand-photo__fallback">加载中…</div>
                        <Tag
                          class="hand-photo__badge"
                          :color="photo.side === 'LEFT' ? 'purple' : 'blue'"
                        >
                          {{ sideLabel(photo.side) }}
                        </Tag>
                      </div>
                      <figcaption class="hand-photo__meta">
                        <span>{{ photo.width }} × {{ photo.height }} px</span>
                        <span
                          >{{ ((photo.bytes ?? 0) / 1024).toFixed(0) }} KB</span
                        >
                      </figcaption>
                      <p v-if="photo.qualityHint" class="hand-photo__hint">
                        {{ photo.qualityHint }}
                      </p>
                      <p class="hand-photo__sha" :title="photo.sha256">
                        SHA-256 {{ photo.sha256.slice(0, 16) }}…
                      </p>
                    </figure>
                  </div>
                </AImage.PreviewGroup>
                <p v-else class="empty-note">
                  该档案尚未上传手型照片，可在消费者端或门店套件补拍后重新核对。
                </p>
              </div>

              <div class="hand-cell">
                <div class="hand-cell__head">
                  <span class="hand-cell__title">手型尺寸</span>
                  <span class="queue-note">宽 × 长 / mm</span>
                </div>
                <div
                  v-for="group in sizeGroups"
                  :key="group.label"
                  class="hand-size-group"
                >
                  <span class="hand-size-group__title">{{ group.label }}</span>
                  <div class="hand-size-list">
                    <div
                      v-for="size in group.tiles"
                      :key="size.finger"
                      class="hand-size-item"
                    >
                      <span class="hand-size-item__name">{{ size.short }}</span>
                      <span class="hand-size-item__value mono">
                        {{ size.widthMm }} × {{ size.lengthMm }}
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div class="hand-judge">
              <span class="hand-cell__title">校准判定</span>
              <Textarea
                v-model:value="notes"
                :rows="2"
                :maxlength="500"
                placeholder="例如：照片光线充足、手指完整入镜，10 指尺寸与门店复测一致"
              />
              <Space wrap>
                <Button
                  v-for="option in CALIBRATE_OPTIONS"
                  :key="option.value"
                  :type="option.type"
                  :loading="calibrating === option.value"
                  @click="calibrate(option.value)"
                >
                  {{ option.label }}
                </Button>
              </Space>
            </div>
          </template>

          <p v-else class="hand-detail__placeholder">
            从左侧队列选择一个档案，尺寸与照片会在这里原地展开核对。
          </p>
        </NailDetailSection>
      </div>

      <NailDetailSection title="补录测量">
        <template #extra>
          <Button @click="fillFromSelected">带入当前详情</Button>
        </template>
        <AForm layout="inline">
          <AFormItem label="档案 ID">
            <Input
              id="measure-profile"
              v-model:value="measureProfileId"
              class="w-64"
              placeholder="手型档案 ID"
            />
          </AFormItem>
          <AFormItem label="版本">
            <InputNumber
              id="measure-version"
              v-model:value="measureVersion"
              :min="0"
              :precision="0"
              class="w-28"
            />
          </AFormItem>
          <AFormItem>
            <template #label>
              测量来源
              <HelpHint
                text="为指定档案补录 10 根手指的宽度与长度，可在上方队列打开档案后点击“带入当前详情”自动填充。补录来源仅支持门店技师测量（STORE）。"
              />
            </template>
            <Select
              id="measure-source"
              v-model:value="measureSource"
              class="w-52"
              :options="MEASURE_SOURCE_OPTIONS"
            />
          </AFormItem>
        </AForm>
        <Alert
          v-if="measureFailed"
          type="error"
          show-icon
          message="测量补录失败，请重试。"
          class="mb-4"
        />
        <div class="measure-groups">
          <div
            v-for="group in measureGroups"
            :key="group.label"
            class="measure-group"
          >
            <span class="measure-group__title">{{ group.label }}</span>
            <div
              v-for="size in group.sizes"
              :key="size.finger"
              class="measure-row"
            >
              <span class="measure-finger" :title="fingerLabel(size.finger)">{{
                shortFinger(size.finger)
              }}</span>
              <Input v-model:value="size.widthMm" placeholder="宽度 mm" />
              <Input v-model:value="size.lengthMm" placeholder="长度 mm" />
            </div>
          </div>
        </div>
        <Button
          type="primary"
          class="mt-4"
          :loading="measuring"
          @click="submitMeasure"
        >
          提交补录测量
        </Button>
      </NailDetailSection>
    </div>
  </Page>
</template>

<style scoped>
.queue-note {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
  font-variant-numeric: tabular-nums;
}

.mono {
  font-family: ui-monospace, 'Cascadia Mono', 'Consolas', monospace;
  font-size: var(--nail-font-sm);
}

.empty-note {
  margin: 0;
  padding: var(--nail-space-6) 0;
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
}

/* ---------- 左队列 + 右详情：并排对照，避免抽屉遮挡与来回滚动 ---------- */
/* 两栏等高：队列短的时候由面板自己兜住留白，避免右侧长、左侧矮的错位感。 */
.hand-calibration {
  display: grid;
  grid-template-columns: minmax(0, 272px) minmax(0, 1fr);
  align-items: stretch;
  gap: var(--nail-page-gap);
}

.hand-queue {
  display: grid;
  gap: var(--nail-space-1);
}

/* 队列行做成 40px 级列表项而非卡片：控制台里选中靠底色与文字色，不靠色条。 */
.hand-queue__card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--nail-space-2);
  padding: var(--nail-space-2) var(--nail-space-3);
  border: 1px solid transparent;
  border-radius: var(--nail-radius-sm);
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition:
    background-color 140ms ease,
    border-color 140ms ease;
}

.hand-queue__card:hover {
  background: var(--nail-surface-sunken);
}

.hand-queue__card.is-active {
  border-color: var(--nail-accent-line);
  background: var(--nail-accent-soft);
}

.hand-queue__card.is-active .hand-queue__title {
  color: var(--nail-accent-strong);
}

.hand-queue__main {
  display: grid;
  min-width: 0;
  gap: 1px;
}

.hand-queue__title {
  overflow: hidden;
  color: var(--nail-text);
  font-size: var(--nail-font-base);
  font-weight: var(--nail-weight-strong);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hand-queue__sub {
  overflow: hidden;
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hand-queue__side {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: var(--nail-space-1);
}

.hand-queue__side :deep(.ant-tag) {
  margin: 0;
}

.hand-queue__arrow {
  color: var(--nail-text-disabled);
  font-size: 10px;
}

.hand-detail__placeholder {
  margin: 0;
  padding: 96px 0;
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
  text-align: center;
}

.hand-detail__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--nail-space-2);
  margin-bottom: var(--nail-space-3);
}

.hand-detail__id {
  color: var(--nail-text);
  font-size: var(--nail-font-md);
  font-weight: var(--nail-weight-strong);
}

/* 概览：一行四项，状态与版本留在标题行，此处只补可核对字段。 */
.hand-overview {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  padding-bottom: var(--nail-space-3);
  border-bottom: 1px solid var(--nail-split);
}

.hand-overview__item {
  display: grid;
  min-width: 0;
  gap: var(--nail-space-1);
  padding: 0 var(--nail-space-4);
  border-left: 1px solid var(--nail-split);
}

.hand-overview__item:first-child {
  padding-left: 0;
  border-left: none;
}

.hand-overview__label {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
  font-weight: var(--nail-weight-medium);
}

.hand-overview__value {
  overflow: hidden;
  color: var(--nail-text);
  font-size: var(--nail-font-base);
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 照片与尺寸并排，把原先一长条的详情压进一屏。 */
.hand-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 248px);
  gap: var(--nail-space-6);
  margin-top: var(--nail-space-4);
}

.hand-cell {
  display: grid;
  min-width: 0;
  align-content: start;
  gap: var(--nail-space-2);
}

.hand-cell__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--nail-space-3);
}

.hand-cell__title {
  color: var(--nail-text);
  font-size: var(--nail-font-md);
  font-weight: var(--nail-weight-strong);
}

/* ---------- 手型照片画廊 ---------- */
.hand-photo-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--nail-space-3);
}

.hand-photo {
  display: grid;
  align-content: start;
  gap: var(--nail-space-1);
  margin: 0;
}

/* 画幅封顶 320px：照片是核对用的证据，不该把判定动作挤出首屏。 */
.hand-photo__frame {
  position: relative;
  display: grid;
  max-height: 320px;
  aspect-ratio: 3 / 4;
  overflow: hidden;
  place-items: center;
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-sm);
  background: var(--nail-surface-sunken);
}

.hand-photo__frame:hover {
  border-color: var(--nail-accent-line);
}

.hand-photo__badge {
  position: absolute;
  top: var(--nail-space-2);
  left: var(--nail-space-2);
  margin: 0;
}

.hand-photo__image {
  display: block;
  width: 100%;
  height: 100%;
}

.hand-photo__image :deep(.ant-image-img) {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.hand-photo__fallback {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
}

.hand-photo__fallback.is-failed {
  color: var(--nail-danger);
}

.hand-photo__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--nail-space-3);
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
  font-variant-numeric: tabular-nums;
}

.hand-photo__hint {
  margin: 0;
  color: var(--nail-warn);
  font-size: var(--nail-font-micro);
  line-height: var(--nail-leading-base);
}

.hand-photo__sha {
  margin: 0;
  overflow: hidden;
  color: var(--nail-text-disabled);
  font-family: ui-monospace, 'Cascadia Mono', 'Consolas', monospace;
  font-size: var(--nail-font-micro);
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---------- 手型尺寸：两段紧凑列表，比磁贴更省竖向空间 ---------- */
.hand-size-group {
  display: grid;
  gap: 0;
}

.hand-size-group + .hand-size-group {
  margin-top: var(--nail-space-2);
}

.hand-size-group__title {
  padding-bottom: var(--nail-space-1);
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
  font-weight: var(--nail-weight-strong);
  letter-spacing: 0.02em;
}

.hand-size-item {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: var(--nail-space-2);
  padding: 3px 0;
  border-bottom: 1px solid var(--nail-split);
}

.hand-size-group:last-child .hand-size-item:last-child {
  border-bottom: none;
}

.hand-size-item__name {
  overflow: hidden;
  color: var(--nail-text-secondary);
  font-size: var(--nail-font-sm);
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 数字右对齐 + 等宽：10 行数值的左边缘不再参差。 */
.hand-size-item__value {
  color: var(--nail-text);
  font-size: var(--nail-font-sm);
  font-variant-numeric: tabular-nums;
  font-weight: var(--nail-weight-strong);
  text-align: right;
  white-space: nowrap;
}

/* ---------- 校准判定：标题 + 说明 + 动作收在一行 ---------- */
.hand-judge {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: var(--nail-space-4);
  margin-top: var(--nail-space-4);
  padding-top: var(--nail-space-4);
  border-top: 1px solid var(--nail-split);
}

/* ---------- 补录测量 ---------- */
/* 左侧对齐但限制单组宽度，补录是低频工具，不该占满整行。 */
.measure-groups {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 380px));
  justify-content: start;
  gap: var(--nail-space-6);
  margin-top: var(--nail-space-2);
}

/* 外层分区已带描边，这里靠标题 + 分割线分组，不再嵌套第二层卡片。 */
.measure-group {
  display: grid;
  align-content: start;
  gap: 0;
}

.measure-group__title {
  padding-bottom: var(--nail-space-2);
  border-bottom: 1px solid var(--nail-border);
  color: var(--nail-text-secondary);
  font-size: var(--nail-font-micro);
  font-weight: var(--nail-weight-strong);
  letter-spacing: 0.02em;
}

.measure-row {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr) minmax(0, 1fr);
  align-items: center;
  gap: var(--nail-space-2);
  padding: var(--nail-space-1) 0;
  border-bottom: 1px solid var(--nail-split);
}

.measure-row:last-child {
  border-bottom: none;
}

.measure-finger {
  overflow: hidden;
  color: var(--nail-text-secondary);
  font-size: var(--nail-font-sm);
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 1280px) {
  .hand-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .hand-judge {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 1200px) {
  /* 单列时不再拉伸：等高只在并排时才有意义，否则队列下方会留一大片空白。 */
  .hand-calibration {
    grid-template-columns: minmax(0, 1fr);
    align-items: start;
  }
}

@media (max-width: 900px) {
  .measure-groups,
  .hand-overview {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .hand-overview__item {
    padding-left: 0;
    border-left: none;
  }
}
</style>
