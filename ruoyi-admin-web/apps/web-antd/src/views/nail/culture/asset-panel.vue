<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type {
  CultureAsset,
  CultureAssetKind,
  CultureIp,
  CultureRevisionDecision,
} from '#/api/nail/culture';
import { computed, ref, watch } from 'vue';
import {
  Alert,
  Button,
  Empty,
  Form,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Textarea,
  Tooltip,
  Upload,
  message,
} from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { downloadByData } from '#/utils/file/download';
import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { useCursorList } from '../_shared/use-cursor-list';

const MAX_BYTES = 10 * 1024 * 1024;

const props = defineProps<{ ip?: CultureIp }>();
const ipId = computed(() => props.ip?.id);

const kindLabels: Record<CultureAssetKind, string> = {
  IMAGE: '图片',
  LICENSE_FILE: '授权文件',
};
const kindOptions: { label: string; value: CultureAssetKind }[] = [
  { label: '图片（PNG / JPEG）', value: 'IMAGE' },
  { label: '授权文件（PDF）', value: 'LICENSE_FILE' },
];
const decisionOptions: { label: string; value: CultureRevisionDecision }[] = [
  { label: '通过', value: 'APPROVE' },
  { label: '驳回', value: 'REJECT' },
];

const columns: TableColumnsType<CultureAsset> = [
  { title: '素材 ID', dataIndex: 'id', width: 210 },
  { title: '类型', key: 'kind', width: 110 },
  { title: 'MIME 类型', dataIndex: 'mimeType', width: 150 },
  { title: '大小', key: 'bytes', width: 100 },
  { title: '状态', key: 'status', width: 100 },
  { title: 'SHA-256', key: 'sha256', width: 180 },
  { title: '审核意见', key: 'reviewReason', ellipsis: true },
  { title: '操作', key: 'actions', width: 190, fixed: 'right' },
];

const { rows, loading, failed, hasMore, reset, next } = useCursorList<CultureAsset, string>(
  (cursor) => (ipId.value ? cultureApi.assets(ipId.value, cursor) : Promise.resolve([])),
  '0',
  (row) => row.id,
);

const kind = ref<CultureAssetKind>('IMAGE');
const uploading = ref(false);
const uploadFailed = ref(false);
const downloadingId = ref<string>();
const downloadFailed = ref(false);
const accept = computed(() => (kind.value === 'IMAGE' ? '.png,.jpg,.jpeg' : '.pdf'));

const reviewOpen = ref(false);
const reviewFailed = ref(false);
const reviewTarget = ref<CultureAsset>();
const reviewDecision = ref<CultureRevisionDecision>('APPROVE');
const reviewReason = ref('');
const reviewing = ref(false);

function refresh() {
  if (ipId.value) void reset();
}

function formatBytes(bytes: number) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
}

function beforeUpload(file: File) {
  const current = ipId.value;
  if (!current) return false;
  if (file.size > MAX_BYTES) {
    message.warning('单个文件不能超过 10 MiB');
    return false;
  }
  void upload(file, current);
  return false;
}

async function upload(file: File, current: string) {
  if (uploading.value) return;
  const currentKind = kind.value;
  uploading.value = true;
  uploadFailed.value = false;
  try {
    const asset = await runIdempotent(
      `culture:asset-upload:${current}:${currentKind}:${file.name}:${file.size}:${file.lastModified}`,
      (requestId) =>
        cultureApi.uploadAsset({ file, ipId: current, kind: currentKind }, requestId),
    );
    message.success(`素材已上传（${statusLabel(asset.status)}），请等待审核`);
    await reset();
  } catch {
    uploadFailed.value = true;
  } finally {
    uploading.value = false;
  }
}

async function downloadOriginal(asset: CultureAsset) {
  if (downloadingId.value) return;
  downloadingId.value = asset.id;
  downloadFailed.value = false;
  try {
    const blob = await runIdempotent(`culture:asset-original:${asset.id}`, (requestId) =>
      cultureApi.downloadOriginal(asset.id, requestId),
    );
    downloadByData(blob, `culture-original-${asset.id}.bin`);
  } catch {
    downloadFailed.value = true;
  } finally {
    downloadingId.value = undefined;
  }
}

function startReview(asset: CultureAsset) {
  reviewTarget.value = asset;
  reviewDecision.value = 'APPROVE';
  reviewReason.value = '';
  reviewFailed.value = false;
  reviewOpen.value = true;
}

async function runReview() {
  if (reviewing.value) return;
  const target = reviewTarget.value;
  if (!target) return;
  const reason = reviewReason.value.trim();
  if (!reason) {
    message.warning('请填写审核意见');
    return;
  }
  const body = { decision: reviewDecision.value, reason };
  reviewing.value = true;
  reviewFailed.value = false;
  try {
    await runIdempotent(`culture:asset-review:${target.id}:${JSON.stringify(body)}`, (requestId) =>
      cultureApi.reviewAsset(target.id, body, requestId),
    );
    message.success('素材审核已完成');
    reviewOpen.value = false;
    await reset();
  } catch {
    reviewFailed.value = true;
  } finally {
    reviewing.value = false;
  }
}

watch(ipId, refresh, { immediate: true });
</script>

<template>
  <div v-if="!ip" class="py-6">
    <Empty description="请先在上方「IP 与授权台账」中选择一个 IP，再管理素材库。" />
  </div>
  <div v-else>
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <h3 class="font-semibold">{{ ip.name }} · 素材库</h3>
        <p class="text-muted-foreground">
          上传非遗图片与授权文件原件（单个不超过 10 MiB），审核通过后才能用于版本发布。
        </p>
      </div>
      <Space wrap>
        <Select
          v-model:value="kind"
          aria-label="上传类型"
          :options="kindOptions"
          :disabled="uploading"
          class="w-48"
        />
        <Upload
          :before-upload="beforeUpload"
          :show-upload-list="false"
          :disabled="uploading"
          :accept="accept"
        >
          <Button v-access:code="['nail:culture:asset-upload']" type="primary" :loading="uploading">
            上传素材
          </Button>
        </Upload>
        <Button :loading="loading" @click="reset">刷新</Button>
      </Space>
    </div>
    <Alert v-if="failed" class="mb-4" type="error" show-icon message="素材列表读取失败，请重试。" />
    <Alert v-if="uploadFailed" class="mb-4" type="error" show-icon message="素材上传失败，请重试。" />
    <Alert v-if="downloadFailed" class="mb-4" type="error" show-icon message="原件下载失败，请重试。" />
    <Table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="id"
      :pagination="false"
      :scroll="{ x: 1100 }"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'kind'">
          {{ kindLabels[(record as CultureAsset).kind] }}
        </template>
        <template v-else-if="column.key === 'bytes'">
          {{ formatBytes((record as CultureAsset).bytes) }}
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="statusColor((record as CultureAsset).status)">
            {{ statusLabel((record as CultureAsset).status) }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'sha256'">
          <Tooltip :title="(record as CultureAsset).sha256">
            <span class="font-mono">{{ (record as CultureAsset).sha256.slice(0, 12) }}…</span>
          </Tooltip>
        </template>
        <template v-else-if="column.key === 'reviewReason'">
          {{ (record as CultureAsset).reviewReason || '-' }}
        </template>
        <template v-else-if="column.key === 'actions'">
          <Space>
            <Button
              v-if="(record as CultureAsset).status === 'PENDING'"
              v-access:code="['nail:culture:asset-review']"
              type="link"
              size="small"
              @click="startReview(record as CultureAsset)"
            >
              审核
            </Button>
            <Button
              v-access:code="['nail:culture:original-read']"
              type="link"
              size="small"
              :loading="downloadingId === (record as CultureAsset).id"
              @click="downloadOriginal(record as CultureAsset)"
            >
              下载原件
            </Button>
          </Space>
        </template>
      </template>
    </Table>
    <Button v-if="hasMore" class="mt-4" :loading="loading" @click="next">
      {{ failed ? '重试加载' : '加载更多素材' }}
    </Button>
  </div>

  <Modal
    v-model:open="reviewOpen"
    :title="`审核素材 ${reviewTarget?.id ?? ''}`"
    :confirm-loading="reviewing"
    :mask-closable="false"
    :closable="!reviewing"
    :cancel-button-props="{ disabled: reviewing }"
    @ok="runReview"
  >
    <Alert
      class="my-4"
      type="warning"
      show-icon
      message="上传人不得审核自己上传的素材，系统会拒绝自审；审核意见会随素材长期保留。"
    />
    <Alert v-if="reviewFailed" class="mb-4" type="error" show-icon message="素材审核失败，请重试。" />
    <Form layout="vertical">
      <Form.Item label="审核结论">
        <Select
          v-model:value="reviewDecision"
          :options="decisionOptions"
          :disabled="reviewing"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="审核意见" required extra="最多 500 字。">
        <Textarea
          v-model:value="reviewReason"
          :maxlength="500"
          :rows="3"
          show-count
          :disabled="reviewing"
        />
      </Form.Item>
    </Form>
  </Modal>
</template>