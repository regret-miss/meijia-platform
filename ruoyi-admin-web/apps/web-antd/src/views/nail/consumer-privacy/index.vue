<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  PrivacyReviewDecision,
  PrivacyReviewReason,
  ReviewDetail,
  ReviewItem,
} from '#/api/nail/consumer-privacy';

import { computed, onMounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Descriptions,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { consumerPrivacyApi } from '#/api/nail/consumer-privacy';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { useCursorList } from '../_shared/use-cursor-list';
import NailDetailSection from '../components/detail-section.vue';
import NailPageHeader from '../components/page-header.vue';

const TYPE_META: Record<string, { color: string; label: string }> = {
  DELETE: { label: '数据删除', color: 'red' },
  EXPORT: { label: '数据导出', color: 'blue' },
};

const DECISION_OPTIONS: { label: string; value: PrivacyReviewDecision }[] = [
  { label: '批准', value: 'APPROVE' },
  { label: '驳回', value: 'REJECT' },
];

const REASON_OPTIONS: { label: string; value: PrivacyReviewReason }[] = [
  { label: '已核验用户请求', value: 'VERIFIED_USER_REQUEST' },
  { label: '身份未核验', value: 'IDENTITY_UNVERIFIED' },
  { label: '法定留存', value: 'LEGAL_RETENTION' },
  { label: '用户撤回请求', value: 'USER_WITHDREW_REQUEST' },
];

function typeLabel(type?: null | string) {
  if (!type) return '-';
  return TYPE_META[type]?.label ?? type;
}

function typeColor(type?: null | string) {
  if (!type) return 'default';
  return TYPE_META[type]?.color ?? 'default';
}

function rowKey(record: ReviewItem) {
  return record.request.id;
}

const columns: TableColumnsType<ReviewItem> = [
  { title: '工单 ID', key: 'id', width: 200 },
  { title: '消费者 ID', dataIndex: 'consumerId', width: 200 },
  { title: '类型', key: 'type', width: 110 },
  { title: '状态', key: 'status', width: 110 },
  { title: '申请时间', key: 'requestedAt', width: 180 },
  { title: '完成时间', key: 'completedAt', width: 180 },
  { title: '到期时间', key: 'expiresAt', width: 180 },
  { title: '结论', key: 'outcome', width: 200 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

// ---------- queue ----------
const { rows, loading, failed, hasMore, reset, next } = useCursorList<
  ReviewItem,
  string
>(
  (afterId) => consumerPrivacyApi.list(afterId),
  '0',
  (row) => row.request.id,
  100,
);

onMounted(() => {
  void reset();
});

// ---------- detail ----------
const selectedId = ref<string>();
const selected = ref<ReviewDetail>();
const detailLoading = ref(false);
const detailFailed = ref(false);
let detailGeneration = 0;

const detailRequest = computed(() => selected.value?.request);

async function loadDetail(id: string) {
  const generation = ++detailGeneration;
  detailLoading.value = true;
  detailFailed.value = false;
  try {
    const result = await runIdempotent(
      `consumer-privacy-detail:${id}`,
      (requestId) => consumerPrivacyApi.detail(id, requestId),
    );
    if (generation === detailGeneration) selected.value = result;
  } catch {
    if (generation === detailGeneration) detailFailed.value = true;
  } finally {
    if (generation === detailGeneration) detailLoading.value = false;
  }
}

function refreshDetail() {
  if (selectedId.value) void loadDetail(selectedId.value);
}

// ---------- review ----------
const reviewOpen = ref(false);
const decision = ref<PrivacyReviewDecision | undefined>();
const reason = ref<PrivacyReviewReason | undefined>();
const submitting = ref(false);

const reasonOptions = computed(() =>
  decision.value === 'APPROVE'
    ? REASON_OPTIONS.filter((item) => item.value === 'VERIFIED_USER_REQUEST')
    : REASON_OPTIONS.filter((item) => item.value !== 'VERIFIED_USER_REQUEST'),
);

watch(decision, (value) => {
  if (value === 'APPROVE') {
    reason.value = 'VERIFIED_USER_REQUEST';
  } else if (reason.value === 'VERIFIED_USER_REQUEST') {
    reason.value = undefined;
  }
});

function openReviewModal() {
  decision.value = undefined;
  reason.value = undefined;
  reviewOpen.value = true;
}

function openReview(record: ReviewItem) {
  selectedId.value = record.request.id;
  selected.value = undefined;
  openReviewModal();
  void loadDetail(record.request.id);
}

async function submitReview() {
  const id = selectedId.value;
  const decisionValue = decision.value;
  const reasonValue = reason.value;
  if (!id) return;
  if (!decisionValue) {
    message.warning('请选择审核结论');
    return;
  }
  if (!reasonValue) {
    message.warning('请选择审核原因');
    return;
  }
  submitting.value = true;
  try {
    await runIdempotent(
      `consumer-privacy-review:${id}:${decisionValue}:${reasonValue}`,
      (requestId) =>
        consumerPrivacyApi.review(
          id,
          { decision: decisionValue, reason: reasonValue },
          requestId,
        ),
    );
    message.success('审核已提交');
    reviewOpen.value = false;
    await Promise.all([reset(), loadDetail(id)]);
  } catch {
    // 请求拦截器已提示错误
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="隐私工单"
        description="处理消费者数据导出与删除申请，核对申请原因后给出批准或驳回结论。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="reset">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>
      <p class="text-muted-foreground text-sm">
        批准后工单进入 QUEUED
        由后台执行，驳回会立即置为 REJECTED。批准前必须核验用户请求。
      </p>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="隐私工单读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :row-key="rowKey"
        :pagination="false"
        :scroll="{ x: 1450 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'id'">
            {{ (record as ReviewItem).request.id }}
          </template>
          <template v-else-if="column.key === 'type'">
            <Tag :color="typeColor((record as ReviewItem).request.type)">
              {{ typeLabel((record as ReviewItem).request.type) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="statusColor((record as ReviewItem).request.status)">
              {{ statusLabel((record as ReviewItem).request.status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'requestedAt'">
            {{ (record as ReviewItem).request.requestedAt || '-' }}
          </template>
          <template v-else-if="column.key === 'completedAt'">
            {{ (record as ReviewItem).request.completedAt || '-' }}
          </template>
          <template v-else-if="column.key === 'expiresAt'">
            {{ (record as ReviewItem).request.expiresAt || '-' }}
          </template>
          <template v-else-if="column.key === 'outcome'">
            {{ (record as ReviewItem).request.outcome || '-' }}
          </template>
          <template v-else-if="column.key === 'action'">
            <Button
              v-access:code="['nail:consumer-privacy:review']"
              type="link"
              size="small"
              @click="openReview(record as ReviewItem)"
            >
              审核
            </Button>
          </template>
        </template>
      </Table>
      <Button v-if="hasMore" class="mt-4" :loading="loading" @click="next">
        {{ failed ? '重试加载' : '加载更多工单' }}
      </Button>
      <NailDetailSection v-if="selectedId" title="工单详情">
        <template #extra>
          <Button
            size="small"
            :loading="detailLoading"
            @click="refreshDetail"
          >
            刷新详情
          </Button>
        </template>
        <Alert
          v-if="detailFailed"
          type="error"
          show-icon
          message="详情读取失败，请重试。"
          class="mb-4"
        />
        <p v-if="detailLoading" class="text-muted-foreground text-sm">
          正在读取最新状态…
        </p>
        <template v-if="detailRequest && !detailLoading">
        <Descriptions :column="2" bordered size="small">
          <Descriptions.Item label="工单 ID">
            {{ detailRequest?.id }}
          </Descriptions.Item>
          <Descriptions.Item label="消费者 ID">
            {{ selected?.consumerId }}
          </Descriptions.Item>
          <Descriptions.Item label="类型">
            <Tag :color="typeColor(detailRequest?.type)">
              {{ typeLabel(detailRequest?.type) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag :color="statusColor(detailRequest?.status)">
              {{ statusLabel(detailRequest?.status) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="申请原因">
            {{ selected?.reason || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="结论">
            {{ detailRequest?.outcome || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="申请时间">
            {{ detailRequest?.requestedAt || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="完成时间">
            {{ detailRequest?.completedAt || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="到期时间">
            {{ detailRequest?.expiresAt || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="结果文件">
            <Tag :color="detailRequest?.downloadReady ? 'green' : 'default'">
              {{ detailRequest?.downloadReady ? '可下载' : '未就绪' }}
            </Tag>
          </Descriptions.Item>
        </Descriptions>
        <p class="text-muted-foreground mt-4 text-sm">
          {{
            detailRequest?.downloadReady
              ? '导出文件已生成，可下载并交付用户。'
              : '导出文件尚未生成；未完成工单到期后将失效，需提醒用户重新申请。'
          }}
        </p>
        <p
          v-if="detailRequest?.expiresAt"
          class="text-muted-foreground mt-1 text-sm"
        >
          有效期至 {{ detailRequest?.expiresAt }}。
        </p>
        </template>
      </NailDetailSection>
      <NailDetailSection
        v-if="detailRequest && !detailLoading"
        title="审核操作"
      >
        <Button
          v-access:code="['nail:consumer-privacy:review']"
          type="primary"
          @click="openReviewModal"
        >
          审核该工单
        </Button>
      </NailDetailSection>
    </div>

    <Modal v-model:open="reviewOpen" title="隐私工单审核" :footer="null">
      <p class="text-muted-foreground mb-4 text-sm">
        批准后工单进入 QUEUED 由后台执行，驳回会立即置为 REJECTED。
      </p>
      <Space class="w-full" direction="vertical" size="middle">
        <div>
          <label class="mb-1 block text-sm" for="privacy-decision">
            审核结论
          </label>
          <Select
            id="privacy-decision"
            v-model:value="decision"
            :options="DECISION_OPTIONS"
            class="w-full"
            placeholder="请选择审核结论"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="privacy-reason">
            审核原因
          </label>
          <Select
            id="privacy-reason"
            v-model:value="reason"
            :disabled="decision === 'APPROVE'"
            :options="reasonOptions"
            class="w-full"
            placeholder="请选择审核原因"
          />
          <p
            v-if="decision === 'APPROVE'"
            class="text-muted-foreground mt-1 text-sm"
          >
            批准前必须核验用户请求，原因固定为「已核验用户请求」。
          </p>
        </div>
      </Space>
      <Space class="mt-6">
        <Button @click="reviewOpen = false">取消</Button>
        <Button
          v-access:code="['nail:consumer-privacy:review']"
          type="primary"
          :loading="submitting"
          @click="submitReview"
        >
          提交审核
        </Button>
      </Space>
    </Modal>
  </Page>
</template>