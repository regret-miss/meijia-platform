<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  DesignCandidate,
  DesignHandoffItem,
  DesignReviewQueueItem,
  ReviewDecision,
  ReviewKind,
} from '#/api/nail/design-review';

import { ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Image as AImage,
  Alert,
  Button,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { designReviewAdminApi } from '#/api/nail/design-review';

import { statusColor, statusLabel } from '../_shared/format';
import NailPageHeader from '../components/page-header.vue';

function newRequestId() {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `req-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

interface ReviewRow {
  sessionId: string;
  candidate: DesignCandidate;
}

function pendingKind(candidate: DesignCandidate): ReviewKind {
  return candidate.cultureReview ? 'CRAFT' : 'CULTURE';
}

const KIND_LABELS: Record<ReviewKind, string> = {
  CULTURE: '文化审核',
  CRAFT: '工艺审核',
};

// ---------- review queue ----------
const rows = ref<ReviewRow[]>([]);
const loading = ref(false);
const failed = ref(false);
const afterId = ref('0');
const hasMore = ref(false);

async function loadQueue(reset = true) {
  if (reset) afterId.value = '0';
  loading.value = true;
  failed.value = false;
  try {
    const result: DesignReviewQueueItem[] = await designReviewAdminApi.queue(
      afterId.value,
    );
    const incoming = result.flatMap((item) =>
      item.candidates.map((candidate) => ({
        sessionId: item.sessionId,
        candidate,
      })),
    );
    if (reset) {
      rows.value = incoming;
    } else {
      const seen = new Set(rows.value.map((row) => row.candidate.id));
      rows.value = [
        ...rows.value,
        ...incoming.filter((row) => !seen.has(row.candidate.id)),
      ];
    }
    hasMore.value = result.length > 0;
    const last = result[result.length - 1];
    if (last) afterId.value = last.sessionId;
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

async function loadMoreQueue() {
  await loadQueue(false);
}

const queueColumns: TableColumnsType<ReviewRow> = [
  { title: '会话 ID', dataIndex: 'sessionId', width: 200 },
  { title: '版本', key: 'version', width: 80 },
  { title: '预览图', key: 'preview', width: 110 },
  { title: '文化审核', key: 'culture', width: 110 },
  { title: '工艺审核', key: 'craft', width: 110 },
  { title: '可用性', key: 'availability', width: 110 },
  { title: '可确认', key: 'confirmable', width: 90 },
  { title: '已确认', key: 'confirmed', width: 90 },
  { title: '待审环节', key: 'kind', width: 110 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

// ---------- decision modal ----------
const decisionOpen = ref(false);
const decisionRow = ref<ReviewRow>();
const decision = ref<ReviewDecision | undefined>();
const reason = ref('');
const submitting = ref(false);

function openDecision(row: ReviewRow) {
  decisionRow.value = row;
  decision.value = undefined;
  reason.value = '';
  decisionOpen.value = true;
}

async function submitDecision() {
  const row = decisionRow.value;
  if (!row) return;
  if (!decision.value) {
    message.warning('请选择审核结论');
    return;
  }
  if (!reason.value.trim()) {
    message.warning('请填写审核意见');
    return;
  }
  submitting.value = true;
  try {
    const kind = pendingKind(row.candidate);
    const payload = {
      version: row.candidate.version,
      decision: decision.value,
      reason: reason.value.trim(),
    };
    await (kind === 'CULTURE'
      ? designReviewAdminApi.cultureReview(
          row.candidate.id,
          payload,
          newRequestId(),
        )
      : designReviewAdminApi.craftReview(
          row.candidate.id,
          payload,
          newRequestId(),
        ));
    message.success(`${KIND_LABELS[kind]}已提交`);
    decisionOpen.value = false;
    await loadQueue();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    submitting.value = false;
  }
}

// ---------- handoff queue ----------
const handoffs = ref<DesignHandoffItem[]>([]);
const handoffLoading = ref(false);
const handoffFailed = ref(false);
const handoffAfterId = ref('0');
const handoffHasMore = ref(false);

const handoffColumns: TableColumnsType<DesignHandoffItem> = [
  { title: '任务 ID', dataIndex: 'taskId', width: 200 },
  { title: '会话 ID', dataIndex: 'sessionId', width: 200 },
  { title: '状态', key: 'state', width: 120 },
  { title: '原因', dataIndex: 'reason', width: 200 },
  { title: '处理人', dataIndex: 'operatorId', width: 120 },
  { title: '版本', dataIndex: 'version', width: 80 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

async function loadHandoffs(reset = true) {
  if (reset) handoffAfterId.value = '0';
  handoffLoading.value = true;
  handoffFailed.value = false;
  try {
    const result = await designReviewAdminApi.handoffQueue(
      handoffAfterId.value,
    );
    if (reset) {
      handoffs.value = result;
    } else {
      const seen = new Set(handoffs.value.map((item) => item.taskId));
      handoffs.value = [
        ...handoffs.value,
        ...result.filter((item) => !seen.has(item.taskId)),
      ];
    }
    handoffHasMore.value = result.length > 0;
    const last = result[result.length - 1];
    if (last) handoffAfterId.value = last.taskId;
  } catch {
    handoffFailed.value = true;
  } finally {
    handoffLoading.value = false;
  }
}

async function loadMoreHandoffs() {
  await loadHandoffs(false);
}

const claiming = ref('');

async function claim(item: DesignHandoffItem) {
  claiming.value = item.taskId;
  try {
    await designReviewAdminApi.claim(item.taskId, item.version, newRequestId());
    message.success('已认领移交任务');
    await loadHandoffs();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    claiming.value = '';
  }
}

const activeTab = ref('queue');

function tabChanged(key: number | string) {
  if (key === 'handoff' && handoffs.value.length === 0) void loadHandoffs();
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="设计审核"
        description="设计版本的文化与工艺审核队列，以及人工移交任务的认领。"
      />
      <Tabs v-model:active-key="activeTab" @change="tabChanged">
        <Tabs.TabPane key="queue" tab="审核队列">
          <div class="nail-panel-stack">
            <Space wrap>
              <Button :loading="loading" @click="loadQueue()">刷新队列</Button>
              <Button v-if="hasMore" :loading="loading" @click="loadMoreQueue">
                加载更多
              </Button>
            </Space>
            <Alert
              v-if="failed"
              type="error"
              show-icon
              message="审核队列读取失败，请重试。"
            />
          <Table
            :columns="queueColumns"
            :data-source="rows"
            :loading="loading"
            row-key="candidate.id"
            :pagination="false"
            :scroll="{ x: 1240 }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'version'">
                v{{ (record as ReviewRow).candidate.version }}
              </template>
              <template v-else-if="column.key === 'preview'">
                <AImage
                  v-if="(record as ReviewRow).candidate.previewUrl"
                  :src="(record as ReviewRow).candidate.previewUrl"
                  :width="72"
                />
                <span v-else>-</span>
              </template>
              <template v-else-if="column.key === 'culture'">
                {{ (record as ReviewRow).candidate.cultureReview || '待审核' }}
              </template>
              <template v-else-if="column.key === 'craft'">
                {{ (record as ReviewRow).candidate.craftReview || '待审核' }}
              </template>
              <template v-else-if="column.key === 'availability'">
                {{ (record as ReviewRow).candidate.availability || '-' }}
              </template>
              <template v-else-if="column.key === 'confirmable'">
                <Tag
                  :color="
                    (record as ReviewRow).candidate.confirmable
                      ? 'green'
                      : 'default'
                  "
                >
                  {{
                    (record as ReviewRow).candidate.confirmable ? '是' : '否'
                  }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'confirmed'">
                <Tag
                  :color="
                    (record as ReviewRow).candidate.confirmed
                      ? 'green'
                      : 'default'
                  "
                >
                  {{ (record as ReviewRow).candidate.confirmed ? '是' : '否' }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'kind'">
                <Tag color="blue">
                  {{
                    KIND_LABELS[pendingKind((record as ReviewRow).candidate)]
                  }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  type="link"
                  size="small"
                  @click="openDecision(record as ReviewRow)"
                >
                  审核
                </Button>
              </template>
            </template>
          </Table>
          </div>
        </Tabs.TabPane>

        <Tabs.TabPane key="handoff" tab="人工移交">
          <div class="nail-panel-stack">
            <Space wrap>
              <Button :loading="handoffLoading" @click="loadHandoffs()">
                刷新移交列表
              </Button>
              <Button
                v-if="handoffHasMore"
                :loading="handoffLoading"
                @click="loadMoreHandoffs"
              >
                加载更多
              </Button>
            </Space>
            <Alert
              v-if="handoffFailed"
              type="error"
              show-icon
              message="移交列表读取失败，请重试。"
            />
            <Table
              :columns="handoffColumns"
              :data-source="handoffs"
              :loading="handoffLoading"
              row-key="taskId"
              :pagination="false"
              :scroll="{ x: 1080 }"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'state'">
                  <Tag
                    :color="statusColor((record as DesignHandoffItem).state)"
                  >
                    {{ statusLabel((record as DesignHandoffItem).state) }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'action'">
                  <Button
                    type="link"
                    size="small"
                    :loading="claiming === (record as DesignHandoffItem).taskId"
                    @click="claim(record as DesignHandoffItem)"
                  >
                    认领
                  </Button>
                </template>
              </template>
            </Table>
          </div>
        </Tabs.TabPane>
      </Tabs>
    </div>

    <Modal
      v-model:open="decisionOpen"
      :title="
        decisionRow
          ? `${KIND_LABELS[pendingKind(decisionRow.candidate)]} - ${decisionRow.candidate.id}`
          : '审核'
      "
      :confirm-loading="submitting"
      @ok="submitDecision"
    >
      <Space class="w-full" direction="vertical">
        <Select
          v-model:value="decision"
          class="w-full"
          placeholder="审核结论"
          :options="[
            { label: '通过 APPROVE', value: 'APPROVE' },
            { label: '驳回 REJECT', value: 'REJECT' },
          ]"
        />
        <Textarea
          v-model:value="reason"
          :rows="3"
          :maxlength="500"
          placeholder="审核意见（必填）"
        />
      </Space>
    </Modal>
  </Page>
</template>
