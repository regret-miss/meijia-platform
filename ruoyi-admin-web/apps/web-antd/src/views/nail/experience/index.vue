<script setup lang="ts">
import type { ViewerManifest } from '@nail/experience-viewer';

import type {
  ExperienceAsset,
  ExperienceDesign,
  ExperienceInput,
  ExperienceTask,
} from '#/api/nail/experience';

import {
  computed,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  watch,
} from 'vue';
import { useRoute } from 'vue-router';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import { MODEL_LABELS, MODELS } from '@nail/experience-viewer';
import {
  Form as AForm,
  FormItem as AFormItem,
  Alert,
  Button,
  Drawer,
  Image,
  Input,
  message,
  Radio,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { experienceApi } from '#/api/nail/experience';

import { useLatestRequest } from '../_shared/use-latest-request';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';
import SourceRegionEditor from './source-region-editor.vue';
import Viewer from './viewer.vue';

const beginPreview = useLatestRequest();
const route = useRoute();
const designs = ref<ExperienceDesign[]>([]);
const designsLoading = ref(false);
const designError = ref('');
const tasks = ref<ExperienceTask[]>([]);
const loading = ref(false);
const creating = ref(false);
const error = ref('');
const status = ref('');
const form = reactive<ExperienceInput>({
  designId: String(route.query.designId || ''),
  baseModel: 'ALMOND_MEDIUM',
  material: 'GLOSS',
  enhancementPolicy: 'AUTO',
});
const selected = ref<ExperienceTask>();
const assets = ref<ExperienceAsset[]>([]);
const manifest = ref<ViewerManifest>();
const inspectionAsset = ref<ExperienceAsset>();
const reviewing = ref(false);
const note = ref('');
const drawer = ref(false);
const audit = ref<Record<string, unknown>[]>([]);
const stats = ref<Record<string, unknown>[]>([]);
const days = ref(7);
const consumerId = ref('');
let timer: ReturnType<typeof setTimeout> | undefined;
let stopped = false;
let requestKey = '';
let requestPayload = '';
let detailRevision = 0;
let designRevision = 0;
const selectedDesign = computed(() =>
  designs.value.find((d) => d.designId === form.designId),
);
const sourceMode = ref<'region' | 'whole'>('whole');
const sourceReady = computed(
  () =>
    sourceMode.value === 'whole' ||
    (!!form.sourceRegion && form.enhancementPolicy !== 'HERO'),
);
watch(
  () => form.designId,
  () => {
    sourceMode.value = 'whole';
    delete form.sourceRegion;
  },
  { flush: 'sync' },
);
watch(
  sourceMode,
  () => {
    delete form.sourceRegion;
  },
  { flush: 'sync' },
);

// 页签复用时仍接收新设计；只选择，不在进入页面时创建任务。
watch(
  () => route.query.designId,
  async (id) => {
    if (route.path !== '/nail/experience-3d') return;
    form.designId = typeof id === 'string' && /^\d+$/.test(id) ? id : '';
    await loadDesigns();
  },
  { immediate: true },
);

async function loadDesigns() {
  const revision = ++designRevision;
  designsLoading.value = true;
  designError.value = '';
  try {
    const result = await experienceApi.designs();
    if (revision === designRevision) designs.value = result;
  } catch {
    if (revision === designRevision) {
      designs.value = [];
      designError.value = '已采纳设计读取失败，请重试';
    }
  } finally {
    if (revision === designRevision) designsLoading.value = false;
  }
}
const rows = computed(() =>
  tasks.value.filter((t) => !status.value || t.status === status.value),
);
const columns = [
  { title: '设计', dataIndex: 'designId', key: 'design' },
  { title: '体验状态', dataIndex: 'status', key: 'status' },
  { title: '进度', dataIndex: 'progress', width: 80 },
  { title: '说明', dataIndex: 'message' },
  { title: '创建时间', dataIndex: 'createdAt', width: 170 },
  { title: '操作', key: 'actions', width: 180 },
];
const statuses: Record<string, string> = {
  QUICK_BUILDING: '快速制作中',
  QUICK_READY: '快速版就绪',
  ENHANCEMENT_QUEUED: '等待增强',
  ENHANCEMENT_SUBMITTING: '提交高级任务',
  ENHANCEMENT_RUNNING: '高级生成中',
  DOWNLOADING: '资产转存中',
  REVIEW_PENDING: '等待审核',
  PUBLISHED: '已发布',
  FALLBACK_READY: '快速版可用',
  FAILED_FINAL: '生成失败',
};
const types: Record<string, string> = {
  QUICK_TEXTURED: '快速纹理版',
  RELIEF_ENHANCED: '材质增强版',
  TRIPO_HERO: '高级立体版',
};
async function load() {
  if (loading.value) return;
  loading.value = true;
  error.value = '';
  try {
    tasks.value = await experienceApi.list();
  } catch {
    error.value = '体验任务读取失败，请检查功能配置后重试';
  } finally {
    loading.value = false;
  }
}
async function poll() {
  if (stopped) return;
  if (!document.hidden) await load();
  if (!stopped) timer = setTimeout(poll, 5000);
}
async function create() {
  if (creating.value || designsLoading.value) return;
  if (!selectedDesign.value) {
    message.warning('请选择当前可用的已采纳设计');
    return;
  }
  if (!sourceReady.value) {
    message.warning(
      form.enhancementPolicy === 'HERO'
        ? '圈选甲片请使用快速或自动模式'
        : '请先圈选单枚甲片并确认选区',
    );
    return;
  }
  const payload = JSON.stringify(form);
  if (payload !== requestPayload) {
    requestKey = crypto.randomUUID();
    requestPayload = payload;
  }
  creating.value = true;
  try {
    await experienceApi.create({ ...form }, requestKey);
    await load();
    message.success('体验任务已创建，快速版本将优先生成');
  } finally {
    creating.value = false;
  }
}
async function inspect(task: ExperienceTask) {
  const revision = ++detailRevision;
  beginPreview();
  assets.value = [];
  audit.value = [];
  selected.value = task;
  drawer.value = true;
  manifest.value = undefined;
  inspectionAsset.value = undefined;
  note.value = '';
  try {
    const result = await experienceApi.assets(task.taskId);
    if (revision !== detailRevision) return;
    assets.value = result;
    const records = await experienceApi.audit(task.taskId);
    if (revision === detailRevision) audit.value = records;
  } catch {
    // 请求拦截器已提示错误
  }
}
async function preview(asset: ExperienceAsset) {
  const isCurrent = beginPreview();
  manifest.value = undefined;
  inspectionAsset.value = undefined;
  note.value = '';
  try {
    const result = await experienceApi.manifest(
      asset.assetId,
      asset.reviewStatus === 'PENDING',
    );
    if (!isCurrent()) return;
    manifest.value = result;
    inspectionAsset.value = asset;
  } catch {
    // 请求拦截器已提示错误
  }
}
async function review(approved: boolean) {
  if (!inspectionAsset.value || !note.value.trim()) {
    message.warning('请查看预览并填写审核说明');
    return;
  }
  reviewing.value = true;
  try {
    await experienceApi.review(
      inspectionAsset.value.assetId,
      approved,
      note.value.trim(),
    );
    if (selected.value) await inspect(selected.value);
    await load();
    message.success(
      approved ? '审核通过，顾客端可加载高级效果' : '已拒绝，保留快速版本',
    );
  } finally {
    reviewing.value = false;
  }
}
async function grant() {
  if (!form.designId || !/^\d+$/.test(consumerId.value)) {
    message.warning('请选择设计并填写顾客 ID');
    return;
  }
  try {
    await experienceApi.grant(form.designId, consumerId.value);
    message.success('该顾客登录后可查看此设计');
  } catch {
    // 请求拦截器已提示错误
  }
}
async function statistics() {
  try {
    stats.value = await experienceApi.stats(days.value);
  } catch {
    // 请求拦截器已提示错误
  }
}
/** 筛选条重置：清空任务状态并重读任务。 */
function resetStatus() {
  status.value = '';
  void load();
}
/** 筛选条重置：回到默认统计周期并重读统计。 */
function resetStats() {
  days.value = 7;
  void statistics();
}
async function retry(task: ExperienceTask) {
  try {
    await experienceApi.retry(task.taskId, '运营主动重试高级生成');
    await load();
  } catch {
    // 请求拦截器已提示错误
  }
}
onMounted(async () => {
  await poll();
});
onBeforeUnmount(() => {
  stopped = true;
  clearTimeout(timer);
  detailRevision++;
  designRevision++;
});
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="立体体验"
        description="确认设计后优先生成快速 3D；材质与高级模型独立审核，生成失败时保留可用预览。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button
            v-access:code="['nail:experience:create']"
            type="primary"
            :loading="creating"
            :disabled="designsLoading || !selectedDesign || !sourceReady"
            @click="create"
          >
            生成 3D 体验
          </Button>
        </template>
      </NailPageHeader>

      <NailDetailSection title="制作设计预览">
        <Alert
          v-if="designError"
          type="error"
          :message="designError"
          class="mb-3"
        >
          <template #action>
            <Button size="small" @click="loadDesigns">重试</Button>
          </template>
        </Alert>
        <Alert
          v-else-if="!designsLoading && form.designId && !selectedDesign"
          type="warning"
          message="该设计不在当前可用的已采纳设计列表中，请重新选择；不会自动替换为其他设计。"
          class="mb-3"
        />
        <Space v-if="selectedDesign" class="mb-3">
          <Image
            v-if="selectedDesign.posterUrl"
            :src="selectedDesign.posterUrl"
            :width="80"
            :alt="selectedDesign.title"
          />
          <div>
            <div>{{ selectedDesign.title }}</div>
            <div>单甲图可直接生成；套图或上手图请先圈选一枚甲片。</div>
          </div>
        </Space>
        <AForm layout="inline" :model="form">
          <AFormItem label="设计">
            <Select
              v-model:value="form.designId"
              :disabled="creating"
              :loading="designsLoading"
              show-search
              option-filter-prop="label"
              placeholder="选择已确认设计"
              :options="
                designs.map((d) => ({ value: d.designId, label: d.title }))
              "
            />
          </AFormItem>
          <AFormItem label="甲型">
            <Select
              v-model:value="form.baseModel"
              :disabled="creating"
              :options="
                MODELS.map((m) => ({ value: m, label: MODEL_LABELS[m] }))
              "
            />
          </AFormItem>
          <AFormItem label="表面材质">
            <Select
              v-model:value="form.material"
              :disabled="creating"
              :options="[
                { value: 'GLOSS', label: '亮面' },
                { value: 'MATTE', label: '磨砂' },
                { value: 'GOLD', label: '金箔' },
                { value: 'GLITTER', label: '闪粉' },
                { value: 'RELIEF', label: '轻浮雕' },
              ]"
            />
          </AFormItem>
          <AFormItem label="增强策略">
            <Select
              v-model:value="form.enhancementPolicy"
              :disabled="creating"
              :options="[
                { value: 'AUTO', label: '自动材质增强' },
                { value: 'QUICK', label: '仅快速纹理' },
                {
                  value: 'HERO',
                  label: '高级立体展示',
                  disabled: sourceMode === 'region',
                },
              ]"
            />
          </AFormItem>
        </AForm>
        <div v-if="selectedDesign" class="mt-4">
          <Radio.Group
            v-model:value="sourceMode"
            :disabled="creating"
            aria-label="设计图使用方式"
          >
            <Radio value="whole">原图只有一枚甲片</Radio>
            <Radio value="region">从套图或上手图中圈选</Radio>
          </Radio.Group>
          <p v-if="sourceMode === 'whole'" class="mt-2">
            请使用正面、纯背景的单甲图。整张套图或手部照片需要先圈选。
          </p>
          <template v-else>
            <Alert
              v-if="form.enhancementPolicy === 'HERO'"
              class="mt-3"
              type="warning"
              message="圈选甲片支持快速或自动模式，请调整增强策略后生成。"
            />
            <SourceRegionEditor
              :key="selectedDesign.designId"
              v-model="form.sourceRegion"
              :src="selectedDesign.posterUrl"
              :disabled="creating"
              @refresh="loadDesigns"
            />
          </template>
        </div>
        <Space wrap class="mt-3">
          <Input
            v-model:value="consumerId"
            aria-label="顾客 ID"
            placeholder="顾客 ID"
            style="width: 170px"
          />
          <Button v-access:code="['nail:experience:create']" @click="grant">
            分配给顾客
          </Button>
        </Space>
      </NailDetailSection>

      <Tabs @change="(key) => key === 'statistics' && statistics()">
        <Tabs.TabPane key="tasks" tab="体验任务">
          <div class="nail-panel-stack">
            <NailFilterBar
              :model="{ status }"
              @search="load"
              @reset="resetStatus"
            >
              <AFormItem>
                <template #label>
                  任务状态
                  <HelpHint text="显示最近 100 条任务。" />
                </template>
                <Select
                  v-model:value="status"
                  aria-label="任务状态筛选"
                  style="width: 180px"
                  :options="[
                    { value: '', label: '全部状态' },
                    ...Object.entries(statuses).map(([value, label]) => ({
                      value,
                      label,
                    })),
                  ]"
                />
              </AFormItem>
            </NailFilterBar>
            <Alert v-if="error" type="error" show-icon :message="error" />
            <Table
              :columns="columns"
              :data-source="rows"
              :loading="loading"
              row-key="taskId"
              :scroll="{ x: 900 }"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'design'">
                  {{
                    designs.find((d) => d.designId === record.designId)
                      ?.title || record.designId
                  }}
                </template>
                <template v-else-if="column.key === 'status'">
                  <Tag
                    :color="
                      record.status === 'REVIEW_PENDING'
                        ? 'orange'
                        : record.status === 'PUBLISHED'
                          ? 'green'
                          : 'default'
                    "
                  >
                    {{ statuses[record.status] || record.status }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'actions'">
                  <Space>
                    <Button
                      v-access:code="['nail:experience:review']"
                      type="link"
                      @click="inspect(record as ExperienceTask)"
                    >
                      查看与审核
                    </Button>
                    <Button
                      v-if="record.canRetry"
                      v-access:code="['nail:experience:create']"
                      type="link"
                      @click="retry(record as ExperienceTask)"
                    >
                      重试
                    </Button>
                  </Space>
                </template>
              </template>
            </Table>
          </div>
        </Tabs.TabPane>
        <Tabs.TabPane key="statistics" tab="成本与错误">
          <div class="nail-panel-stack">
            <NailFilterBar
              :model="{ days }"
              @search="statistics"
              @reset="resetStats"
            >
              <AFormItem>
                <template #label>
                  统计周期
                  <HelpHint
                    text="供应商未返回 credits 的任务显示为空，不估算为免费。"
                  />
                </template>
                <Select
                  v-model:value="days"
                  aria-label="统计周期"
                  :options="[
                    { value: 1, label: '近一天' },
                    { value: 7, label: '近一周' },
                    { value: 31, label: '近一月' },
                  ]"
                  @change="statistics"
                />
              </AFormItem>
            </NailFilterBar>
            <Table
              :data-source="stats"
              :columns="[
                { title: '日期', dataIndex: 'day' },
                { title: '事件', dataIndex: 'action' },
                { title: '次数', dataIndex: 'count' },
                { title: 'credits', dataIndex: 'credits' },
              ]"
              :pagination="false"
            />
          </div>
        </Tabs.TabPane>
      </Tabs>
    </div>

    <Drawer
      v-model:open="drawer"
      title="资产预览与审核"
      width="min(720px, 100vw)"
    >
      <NailDetailSection title="资产预览">
        <template #extra>
          <Button v-if="selected" @click="inspect(selected)">刷新资产</Button>
        </template>
        <Space wrap class="mb-4">
          <Button
            v-for="asset in assets"
            :key="asset.assetId"
            :disabled="asset.reviewStatus === 'REJECTED'"
            @click="preview(asset)"
          >
            {{ types[asset.assetType] || asset.assetType }} ·
            {{
              asset.reviewStatus === 'APPROVED'
                ? '已通过'
                : asset.reviewStatus === 'REJECTED'
                  ? '已拒绝'
                  : '待审核'
            }}
          </Button>
        </Space>
        <Viewer v-if="manifest" :manifest="manifest" />
        <Alert
          v-else
          type="info"
          message="选择一个资产加载预览；待审核资产仅对审核人员可见。"
        />
      </NailDetailSection>
      <NailDetailSection
        v-if="inspectionAsset?.reviewStatus === 'PENDING'"
        title="高级效果审核"
      >
        <Input.TextArea
          v-model:value="note"
          :maxlength="500"
          :rows="3"
          placeholder="请检查纹样、破面、粘连与材质，并填写审核说明"
          aria-label="审核说明"
        />
        <Space class="mt-3">
          <Button type="primary" :loading="reviewing" @click="review(true)">
            通过并发布
          </Button>
          <Button danger :loading="reviewing" @click="review(false)">
            拒绝高级效果
          </Button>
        </Space>
      </NailDetailSection>
      <NailDetailSection title="处理记录">
        <Table
          :data-source="audit"
          :columns="[
            { title: '动作', dataIndex: 'action' },
            { title: '说明', dataIndex: 'detail' },
            { title: '时间', dataIndex: 'created_at' },
          ]"
          size="small"
          :pagination="false"
        />
      </NailDetailSection>
    </Drawer>
  </Page>
</template>
