<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AfterSaleDecision,
  AfterSaleDetail,
  NailAfterSale,
  ResponsibilityType,
} from '#/api/nail/aftersale';

import { computed, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Form as AForm,
  FormItem as AFormItem,
  Alert,
  Button,
  Descriptions,
  Drawer,
  InputNumber,
  message,
  Select,
  Space,
  Table,
  Tag,
  Textarea,
  Tooltip,
} from 'ant-design-vue';

import { aftersaleAdminApi } from '#/api/nail/aftersale';

import { formatCent, statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

const TYPE_LABELS: Record<string, string> = {
  FULL_REFUND: '全额退款',
  PART_REFUND: '部分退款',
  REDO: '重做',
};

const STATUS_OPTIONS = [
  { label: '售后申请中', value: 'APPLIED' },
  { label: '处理中', value: 'PROCESSING' },
  { label: '等待补证', value: 'WAITING_CUSTOMER' },
  { label: '已办结', value: 'RESOLVED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已关闭', value: 'CLOSED' },
];

const RESPONSIBILITY_OPTIONS: { label: string; value: ResponsibilityType }[] = [
  { label: '平台', value: 'PLATFORM' },
  { label: '设计审核', value: 'DESIGN_REVIEW' },
  { label: '美甲师', value: 'ARTISAN' },
  { label: '物流', value: 'LOGISTICS' },
  { label: '客户测量', value: 'CUSTOMER_MEASURE' },
  { label: '不可抗力', value: 'FORCE_MAJEURE' },
];

function typeLabel(type?: null | string) {
  if (!type) return '-';
  return TYPE_LABELS[type] ?? type;
}

const columns: TableColumnsType<NailAfterSale> = [
  { title: '售后单号', dataIndex: 'id', width: 110 },
  { title: '订单 ID', dataIndex: 'orderId', width: 110 },
  { title: '类型', key: 'type', width: 110 },
  { title: '状态', dataIndex: 'status', width: 120 },
  { title: '申请金额', key: 'expectedAmount', width: 120 },
  { title: '原因', dataIndex: 'reason', width: 200 },
  { title: '申请时间', dataIndex: 'createTime', width: 180 },
  { title: '办结时间', dataIndex: 'resolvedTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

// ---------- list ----------
const {
  changePage,
  error: listError,
  load,
  loading,
  pagination,
  query,
  rows,
  search,
} = usePagedList(aftersaleAdminApi.list, {
  status: undefined as string | undefined,
});

const failed = computed(() => Boolean(listError.value));

// ---------- stale queue ----------
const staleColumns: TableColumnsType<NailAfterSale> = [
  { title: '售后单号', dataIndex: 'id', width: 110 },
  { title: '订单 ID', dataIndex: 'orderId', width: 110 },
  { title: '类型', key: 'type', width: 110 },
  { title: '状态', key: 'status', width: 120 },
  { title: '原因', dataIndex: 'reason', width: 200 },
  { title: '申请金额', key: 'expectedAmount', width: 120 },
  { title: '申请时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

const {
  changePage: changeStalePage,
  error: staleError,
  loading: staleLoading,
  pagination: stalePagination,
  query: staleQuery,
  rows: staleRows,
  search: searchStale,
} = usePagedList(aftersaleAdminApi.stale, { hours: 48 });

const staleFailed = computed(() => Boolean(staleError.value));

// ---------- detail drawer ----------
const detailsOpen = ref(false);
const detailLoading = ref(false);
const detailFailed = ref(false);
const selected = ref<AfterSaleDetail>();
let detailGeneration = 0;

const actionable = computed(() => {
  const current = selected.value?.afterSale.status;
  return !!current && !['CLOSED', 'REJECTED', 'RESOLVED'].includes(current);
});

const itemColumns: TableColumnsType<{ id: number | string }> = [
  { title: '明细 ID', dataIndex: 'id', width: 110 },
  { title: '订单项 ID', dataIndex: 'orderItemId', width: 120 },
  { title: '数量', dataIndex: 'quantity', width: 80 },
  { title: '金额', key: 'amount', width: 120 },
];

const evidenceColumns: TableColumnsType<{ id: number | string }> = [
  { title: '凭证 ID', dataIndex: 'id', width: 110 },
  { title: '文件 Key', dataIndex: 'fileKey' },
  { title: '类型', dataIndex: 'mediaType', width: 100 },
  { title: '上传方', dataIndex: 'uploadedByType', width: 100 },
  { title: '上传时间', dataIndex: 'createTime', width: 180 },
];

async function inspect(record: NailAfterSale) {
  const generation = ++detailGeneration;
  selected.value = undefined;
  decision.value = undefined;
  decisionNote.value = '';
  evidenceNote.value = '';
  responsibility.value = undefined;
  resolveNote.value = '';
  resolveAmount.value = undefined;
  detailsOpen.value = true;
  detailLoading.value = true;
  detailFailed.value = false;
  try {
    const result = await aftersaleAdminApi.detail(record.id);
    if (generation === detailGeneration) selected.value = result;
  } catch {
    if (generation === detailGeneration) detailFailed.value = true;
  } finally {
    if (generation === detailGeneration) detailLoading.value = false;
  }
}

async function refreshDetail(afterSaleId: number | string) {
  const result = await aftersaleAdminApi.detail(afterSaleId);
  selected.value = result;
}

// ---------- decide ----------
const decision = ref<AfterSaleDecision | undefined>();
const decisionNote = ref('');
const deciding = ref(false);

async function submitDecision() {
  const afterSaleId = selected.value?.afterSale.id;
  if (!afterSaleId || !decision.value) {
    message.warning('请选择审核结论');
    return;
  }
  deciding.value = true;
  const decisionValue = decision.value;
  const note = decisionNote.value.trim();
  try {
    await runIdempotent(
      `aftersale-decide-${afterSaleId}-${decisionValue}-${note}`,
      (requestId) =>
        aftersaleAdminApi.decide(
          afterSaleId,
          { decision: decisionValue, note: note || undefined },
          requestId,
        ),
    );
    message.success('审核已提交');
    await refreshDetail(afterSaleId);
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    deciding.value = false;
  }
}

// ---------- request evidence ----------
const evidenceNote = ref('');
const requestingEvidence = ref(false);

async function submitEvidenceRequest() {
  const afterSaleId = selected.value?.afterSale.id;
  if (!afterSaleId) return;
  requestingEvidence.value = true;
  const note = evidenceNote.value.trim();
  try {
    await runIdempotent(
      `aftersale-evidence-${afterSaleId}-${note}`,
      (requestId) =>
        aftersaleAdminApi.requestEvidence(
          afterSaleId,
          { note: note || undefined },
          requestId,
        ),
    );
    message.success('已发起补证请求');
    await refreshDetail(afterSaleId);
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    requestingEvidence.value = false;
  }
}

// ---------- resolve ----------
const responsibility = ref<ResponsibilityType | undefined>();
const resolveNote = ref('');
const resolveAmount = ref<number>();
const resolving = ref<'' | 'redo' | 'refund'>('');

async function resolve(kind: 'redo' | 'refund') {
  const afterSaleId = selected.value?.afterSale.id;
  if (!afterSaleId) return;
  if (!responsibility.value) {
    message.warning('请选择责任方');
    return;
  }
  if (
    kind === 'refund' &&
    (resolveAmount.value === undefined || resolveAmount.value === null)
  ) {
    message.warning('请输入退款金额');
    return;
  }
  resolving.value = kind;
  const responsibilityValue = responsibility.value;
  const note = resolveNote.value.trim();
  const amountCents = Math.round((resolveAmount.value ?? 0) * 100);
  try {
    await (kind === 'refund'
      ? runIdempotent(
          `aftersale-resolve-refund-${afterSaleId}-${responsibilityValue}-${amountCents}-${note}`,
          (requestId) =>
            aftersaleAdminApi.resolveRefund(
              afterSaleId,
              {
                amountCents,
                responsibilityType: responsibilityValue,
                note: note || undefined,
              },
              requestId,
            ),
        )
      : runIdempotent(
          `aftersale-resolve-redo-${afterSaleId}-${responsibilityValue}-${note}`,
          (requestId) =>
            aftersaleAdminApi.resolveRedo(
              afterSaleId,
              {
                responsibilityType: responsibilityValue,
                note: note || undefined,
              },
              requestId,
            ),
        ));
    message.success('售后已办结');
    await refreshDetail(afterSaleId);
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    resolving.value = '';
  }
}

// ---------- close ----------
const closing = ref(false);

async function closeAfterSale() {
  const afterSaleId = selected.value?.afterSale.id;
  if (!afterSaleId) return;
  closing.value = true;
  try {
    await runIdempotent(`aftersale-close-${afterSaleId}`, (requestId) =>
      aftersaleAdminApi.close(afterSaleId, requestId),
    );
    message.success('售后单已关闭');
    await refreshDetail(afterSaleId);
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    closing.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="售后管理"
        description="按状态查询售后单，查看明细与凭证，执行审核、补证、办结与关闭。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>

      <AForm class="nail-filter-bar" layout="inline" :model="query">
        <AFormItem label="售后状态">
          <Select
            id="aftersale-status"
            v-model:value="query.status"
            :options="STATUS_OPTIONS"
            allow-clear
            class="w-44"
            placeholder="全部状态"
            @change="search"
          />
        </AFormItem>
      </AForm>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="售后列表读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        :scroll="{ x: 1200 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            {{ typeLabel((record as NailAfterSale).type) }}
          </template>
          <template v-else-if="column.key === 'expectedAmount'">
            {{ formatCent((record as NailAfterSale).expectedAmount) }}
          </template>
          <template v-else-if="column.key === 'action'">
            <Button
              type="link"
              size="small"
              @click="inspect(record as NailAfterSale)"
            >
              详情
            </Button>
          </template>
        </template>
      </Table>

      <NailDetailSection title="滞留售后（需转人工）">
        <AForm class="nail-filter-bar" layout="inline" :model="staleQuery">
          <AFormItem>
            <template #label>
              超时阈值（小时）
              <HelpHint
                text="列出超过阈值仍处于申请中、处理中或等待补证的售后单，供运营升级处理。"
              />
            </template>
            <InputNumber
              id="stale-hours"
              v-model:value="staleQuery.hours"
              :min="1"
              :max="720"
              :precision="0"
              class="w-32"
            />
          </AFormItem>
          <AFormItem>
            <Button :loading="staleLoading" @click="searchStale">查询</Button>
          </AFormItem>
        </AForm>
        <Alert
          v-if="staleFailed"
          type="error"
          show-icon
          message="滞留售后读取失败，请重试。"
        />
        <Table
          :columns="staleColumns"
          :data-source="staleRows"
          :loading="staleLoading"
          row-key="id"
          :pagination="stalePagination"
          :scroll="{ x: 1200 }"
          @change="changeStalePage"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'type'">
              {{ typeLabel((record as NailAfterSale).type) }}
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="statusColor((record as NailAfterSale).status)">
                {{ statusLabel((record as NailAfterSale).status) }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'expectedAmount'">
              {{ formatCent((record as NailAfterSale).expectedAmount) }}
            </template>
            <template v-else-if="column.key === 'action'">
              <Button
                type="link"
                size="small"
                @click="inspect(record as NailAfterSale)"
              >
                查看
              </Button>
            </template>
          </template>
        </Table>
      </NailDetailSection>
    </div>

    <Drawer v-model:open="detailsOpen" title="售后详情" :width="760">
      <Alert
        v-if="detailFailed"
        type="error"
        show-icon
        message="详情刷新失败，请关闭后重新打开重试。"
        class="mb-4"
      />
      <p v-if="detailLoading">正在读取最新状态…</p>
      <template v-if="selected && !detailLoading && !detailFailed">
        <NailDetailSection title="售后概览">
          <Descriptions :column="2" bordered size="small">
            <Descriptions.Item label="售后单号">
              {{ selected.afterSale.id }}
            </Descriptions.Item>
            <Descriptions.Item label="订单 ID">
              {{ selected.afterSale.orderId }}
            </Descriptions.Item>
            <Descriptions.Item label="消费者 ID">
              {{ selected.afterSale.consumerId }}
            </Descriptions.Item>
            <Descriptions.Item label="类型">
              <Tag color="blue">{{ typeLabel(selected.afterSale.type) }}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="状态">
              <Tag>{{ selected.afterSale.status }}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="原因">
              {{ selected.afterSale.reason || '-' }}
            </Descriptions.Item>
            <Descriptions.Item label="申请金额">
              {{ formatCent(selected.afterSale.expectedAmount) }}
            </Descriptions.Item>
            <Descriptions.Item label="规则版本">
              {{ selected.afterSale.rulesVersion }}
            </Descriptions.Item>
            <Descriptions.Item label="申请时间">
              {{ selected.afterSale.createTime }}
            </Descriptions.Item>
            <Descriptions.Item label="办结时间">
              {{ selected.afterSale.resolvedTime || '-' }}
            </Descriptions.Item>
          </Descriptions>
        </NailDetailSection>

        <NailDetailSection title="售后明细">
          <Table
            :columns="itemColumns"
            :data-source="selected.items"
            :pagination="false"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record: item }">
              <template v-if="column.key === 'amount'">
                {{ formatCent(item.amount) }}
              </template>
            </template>
          </Table>
        </NailDetailSection>

        <NailDetailSection title="凭证材料">
          <Table
            v-if="selected.evidence.length > 0"
            :columns="evidenceColumns"
            :data-source="selected.evidence"
            :pagination="false"
            row-key="id"
            size="small"
          />
          <p v-else class="text-muted-foreground text-sm">暂无凭证</p>
        </NailDetailSection>

        <template v-if="actionable">
          <NailDetailSection title="审核">
            <Space class="mb-4" wrap>
              <Select
                v-model:value="decision"
                class="w-36"
                placeholder="审核结论"
                :options="[
                  { label: '通过', value: 'APPROVE' },
                  { label: '驳回', value: 'REJECT' },
                ]"
              />
              <Textarea
                v-model:value="decisionNote"
                :rows="2"
                :maxlength="500"
                class="w-full"
                placeholder="审核意见（可选）"
              />
              <Button
                type="primary"
                :loading="deciding"
                @click="submitDecision"
              >
                提交审核
              </Button>
            </Space>
          </NailDetailSection>

          <NailDetailSection title="请求补证">
            <Space class="mb-4 w-full" direction="vertical">
              <Textarea
                v-model:value="evidenceNote"
                :rows="2"
                :maxlength="500"
                placeholder="补证说明（可选）"
              />
              <Button
                :loading="requestingEvidence"
                @click="submitEvidenceRequest"
              >
                发起补证请求
              </Button>
            </Space>
          </NailDetailSection>

          <NailDetailSection title="办结">
            <Space class="mb-4" wrap>
              <Select
                v-model:value="responsibility"
                class="w-44"
                placeholder="责任方"
                :options="RESPONSIBILITY_OPTIONS"
              />
              <InputNumber
                v-model:value="resolveAmount"
                :min="0"
                :precision="2"
                class="w-40"
                placeholder="退款金额（元）"
              />
              <Button
                type="primary"
                :loading="resolving === 'refund'"
                @click="resolve('refund')"
              >
                办结-退款
              </Button>
              <Button :loading="resolving === 'redo'" @click="resolve('redo')">
                办结-重做
              </Button>
            </Space>
            <Textarea
              v-model:value="resolveNote"
              :rows="2"
              :maxlength="500"
              class="mb-4"
              placeholder="办结说明（可选）"
            />
            <Button danger :loading="closing" @click="closeAfterSale">
              关闭售后单
            </Button>
          </NailDetailSection>
        </template>
      </template>
    </Drawer>
  </Page>
</template>
