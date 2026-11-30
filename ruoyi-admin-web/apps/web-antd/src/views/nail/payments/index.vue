<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  NailReconciliationRecord,
  ProviderQueryView,
  RefundView,
  TransactionView,
} from '#/api/nail/payment';

import { ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Form as AForm,
  FormItem as AFormItem,
  Alert,
  Button,
  Descriptions,
  Input,
  InputNumber,
  message,
  Space,
  Table,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { paymentAdminApi } from '#/api/nail/payment';

import { formatCent, statusColor, statusLabel } from '../_shared/format';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';

const LOCAL_LABELS: Record<string, string> = {
  DIFF: '存在差异',
  MATCHED: '已对平',
  MISMATCH: '存在差异',
};

function label(status?: null | string) {
  if (!status) return '-';
  return LOCAL_LABELS[status] ?? statusLabel(status);
}

function today() {
  const now = new Date();
  const month = `${now.getMonth() + 1}`.padStart(2, '0');
  const day = `${now.getDate()}`.padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}

function newRequestId() {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `req-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

const columns: TableColumnsType<NailReconciliationRecord> = [
  { title: '业务日期', dataIndex: 'bizDate', width: 120 },
  { title: '渠道', dataIndex: 'provider', width: 110 },
  { title: '应收金额', key: 'expectedAmount', width: 120 },
  { title: '实收金额', key: 'actualAmount', width: 120 },
  { title: '差异', key: 'diffAmount', width: 120 },
  { title: '状态', key: 'status', width: 110 },
  { title: '说明', dataIndex: 'detail', width: 180 },
  { title: '处理时间', dataIndex: 'resolvedTime', width: 180 },
  { title: '生成时间', dataIndex: 'createTime', width: 180 },
];

// ---------- reconciliation ----------
const bizDate = ref(today());
const rows = ref<NailReconciliationRecord[]>([]);
const loading = ref(false);
const failed = ref(false);
const actualYuan = ref<number>();
const reconciling = ref(false);

async function load() {
  if (!bizDate.value.trim()) {
    message.warning('请输入业务日期（YYYY-MM-DD）');
    return;
  }
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await paymentAdminApi.reconciliations(bizDate.value.trim());
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

function resetReconcile() {
  bizDate.value = today();
  actualYuan.value = undefined;
  return load();
}

async function reconcile() {
  if (actualYuan.value === undefined || actualYuan.value === null) {
    message.warning('请输入实际金额');
    return;
  }
  reconciling.value = true;
  try {
    await paymentAdminApi.reconcile(bizDate.value.trim(), {
      actualCents: Math.round(actualYuan.value * 100),
    });
    message.success('对账记录已登记');
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    reconciling.value = false;
  }
}

// ---------- query provider ----------
// 雪花 ID 超出 JS 安全整数，必须用 string-mode 输入并以字符串提交，否则末位会被截断。
const queryOrderId = ref<string>();
const querying = ref(false);
const providerView = ref<ProviderQueryView>();

async function queryProvider() {
  if (!queryOrderId.value) {
    message.warning('请输入支付单 ID');
    return;
  }
  querying.value = true;
  providerView.value = undefined;
  try {
    providerView.value = await paymentAdminApi.queryProvider(
      queryOrderId.value,
    );
  } catch {
    // 请求拦截器已提示错误
  } finally {
    querying.value = false;
  }
}

// ---------- refund ----------
const refundOrderId = ref<string>();
const refundYuan = ref<number>();
const refundReason = ref('');
const refunding = ref(false);
const refundRecords = ref<RefundView[]>([]);
const refundRecordsLoading = ref(false);

const refundStatusText: Record<string, string> = {
  APPLYING: '受理中（等待渠道结果）',
  SUCCESS: '已退款',
  FAILED: '渠道拒绝',
};

async function loadRefundRecords() {
  // 订单 ID 是查询的必要条件：直接 return 会让按钮看起来"没反应"，所以显式提示。
  if (!refundOrderId.value) {
    message.warning('请先输入订单 ID 再刷新退款记录');
    return;
  }
  refundRecordsLoading.value = true;
  try {
    refundRecords.value = await paymentAdminApi.listRefunds(
      refundOrderId.value,
      20,
    );
  } catch {
    refundRecords.value = [];
  } finally {
    refundRecordsLoading.value = false;
  }
}

async function refund() {
  if (!refundOrderId.value) {
    message.warning('请输入订单 ID');
    return;
  }
  if (refundYuan.value === undefined || refundYuan.value === null) {
    message.warning('请输入退款金额');
    return;
  }
  refunding.value = true;
  try {
    const view = await paymentAdminApi.refund(
      refundOrderId.value,
      {
        amountCents: Math.round(refundYuan.value * 100),
        reason: refundReason.value.trim() || undefined,
      },
      newRequestId(),
    );
    // Saga 语义分型：受理 ≠ 结算；传输异常保持受理中由恢复调度器收敛。
    switch (view.status) {
      case 'APPLYING': {
        message.info('退款已受理，等待渠道结果（查单恢复中会自动收敛）');

        break;
      }
      case 'FAILED': {
        message.error('退款失败：渠道拒绝，请核实后用新的请求重试');

        break;
      }
      case 'SUCCESS': {
        message.success(
          view.replayed ? '重复请求，返回已有退款单（已退款）' : '退款成功',
        );

        break;
      }
      default: {
        message.info(`退款状态：${view.status}`);
      }
    }
    refundReason.value = '';
    await loadRefundRecords();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    refunding.value = false;
  }
}

// ---------- transaction audit feed ----------
const TX_STATUS: Record<string, { color: string; text: string }> = {
  SUCCESS: { color: 'green', text: '已到账' },
  CLOSED: { color: 'default', text: '已关闭' },
  FAILED: { color: 'red', text: '失败' },
};

const txnColumns: TableColumnsType<TransactionView> = [
  { title: '到账时间', dataIndex: 'paidTime', width: 180 },
  { title: '订单 ID', dataIndex: 'orderId', width: 200 },
  { title: '支付单 ID', dataIndex: 'paymentOrderId', width: 200 },
  { title: '渠道', dataIndex: 'provider', width: 90 },
  { title: '渠道流水号', dataIndex: 'providerTxnId', width: 200 },
  { title: '到账金额', key: 'amount', width: 120 },
  { title: '已退金额', key: 'refundedAmount', width: 120 },
  { title: '状态', key: 'status', width: 100 },
];

const txnOrderId = ref<string>();
const transactions = ref<TransactionView[]>([]);
const txnLoading = ref(false);
const txnFailed = ref(false);

async function loadTransactions() {
  txnLoading.value = true;
  txnFailed.value = false;
  try {
    // 订单 ID 留空即查询租户级最近流水。
    transactions.value = await paymentAdminApi.listTransactions(
      txnOrderId.value?.trim() || undefined,
      20,
    );
  } catch {
    transactions.value = [];
    txnFailed.value = true;
  } finally {
    txnLoading.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="支付与对账"
        description="按业务日期查询对账记录、人工登记实际金额，并支持支付单主动查单与退款。"
      />

      <NailFilterBar
        :model="{ actualYuan, bizDate }"
        @search="load"
        @reset="resetReconcile"
      >
        <AFormItem label="业务日期">
          <Input
            id="biz-date"
            v-model:value="bizDate"
            placeholder="YYYY-MM-DD"
            class="w-44"
            @press-enter="load"
          />
        </AFormItem>
        <AFormItem label="实际金额（元）">
          <InputNumber
            id="actual-amount"
            v-model:value="actualYuan"
            :min="0"
            :precision="2"
            class="w-36"
            placeholder="如 199.00"
          />
        </AFormItem>
        <AFormItem>
          <Button type="primary" :loading="reconciling" @click="reconcile">
            登记实际金额
          </Button>
        </AFormItem>
      </NailFilterBar>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="对账记录读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="false"
        :scroll="{ x: 1360 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'expectedAmount'">
            {{
              formatCent((record as NailReconciliationRecord).expectedAmount)
            }}
          </template>
          <template v-else-if="column.key === 'actualAmount'">
            {{ formatCent((record as NailReconciliationRecord).actualAmount) }}
          </template>
          <template v-else-if="column.key === 'diffAmount'">
            {{ formatCent((record as NailReconciliationRecord).diffAmount) }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag
              :color="statusColor((record as NailReconciliationRecord).status)"
            >
              {{ label((record as NailReconciliationRecord).status) }}
            </Tag>
          </template>
        </template>
      </Table>

      <NailDetailSection title="收款流水">
        <AForm layout="inline" :model="{ txnOrderId }">
          <AFormItem label="订单 ID（留空查最近流水）">
            <InputNumber
              id="txn-order-id"
              v-model:value="txnOrderId"
              string-mode
              class="w-64"
              placeholder="订单 ID"
              @press-enter="loadTransactions"
            />
          </AFormItem>
          <AFormItem>
            <Button
              type="primary"
              :loading="txnLoading"
              @click="loadTransactions"
            >
              查询流水
            </Button>
          </AFormItem>
        </AForm>
        <Alert
          v-if="txnFailed"
          type="error"
          show-icon
          message="收款流水读取失败，请重试。"
        />
        <Table
          :columns="txnColumns"
          :data-source="transactions"
          :loading="txnLoading"
          row-key="transactionId"
          :pagination="false"
          :scroll="{ x: 1200 }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'amount'">
              {{ formatCent((record as TransactionView).amount) }}
            </template>
            <template v-else-if="column.key === 'refundedAmount'">
              {{ formatCent((record as TransactionView).refundedAmount) }}
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag
                :color="
                  TX_STATUS[(record as TransactionView).status]?.color ??
                  statusColor((record as TransactionView).status)
                "
              >
                {{
                  TX_STATUS[(record as TransactionView).status]?.text ??
                  statusLabel((record as TransactionView).status)
                }}
              </Tag>
            </template>
          </template>
        </Table>
      </NailDetailSection>

      <NailDetailSection title="支付单主动查单">
        <AForm layout="inline" :model="{ queryOrderId }">
          <AFormItem label="支付单 ID">
            <InputNumber
              id="query-order-id"
              v-model:value="queryOrderId"
              string-mode
              class="w-48"
              placeholder="支付单 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button type="primary" :loading="querying" @click="queryProvider">
              向渠道查单
            </Button>
          </AFormItem>
        </AForm>
        <Descriptions v-if="providerView" :column="2" bordered size="small">
          <Descriptions.Item label="支付单 ID">
            {{ providerView.paymentOrderId }}
          </Descriptions.Item>
          <Descriptions.Item label="订单 ID">
            {{ providerView.orderId }}
          </Descriptions.Item>
          <Descriptions.Item label="渠道状态">
            {{ providerView.providerState }}
          </Descriptions.Item>
          <Descriptions.Item label="本地支付状态">
            {{ statusLabel(providerView.localStatus) }}
          </Descriptions.Item>
          <Descriptions.Item label="订单状态">
            {{ statusLabel(providerView.orderStatus) }}
          </Descriptions.Item>
          <Descriptions.Item label="支付状态">
            {{ statusLabel(providerView.paymentStatus) }}
          </Descriptions.Item>
          <Descriptions.Item label="是否已结算">
            {{ providerView.settled ? '是' : '否' }}
          </Descriptions.Item>
          <Descriptions.Item label="渠道流水号">
            {{ providerView.providerTxnId || '-' }}
          </Descriptions.Item>
        </Descriptions>
      </NailDetailSection>

      <NailDetailSection title="订单退款">
        <AForm layout="inline" :model="{ refundOrderId, refundYuan }">
          <AFormItem label="订单 ID">
            <InputNumber
              id="refund-order-id"
              v-model:value="refundOrderId"
              string-mode
              class="w-48"
              placeholder="订单 ID"
            />
          </AFormItem>
          <AFormItem label="退款金额（元）">
            <InputNumber
              id="refund-amount"
              v-model:value="refundYuan"
              :min="0"
              :precision="2"
              class="w-36"
              placeholder="如 50.00"
            />
          </AFormItem>
          <AFormItem label="退款原因">
            <Textarea
              v-model:value="refundReason"
              :rows="2"
              :maxlength="500"
              class="w-72"
              placeholder="退款原因（可选）"
            />
          </AFormItem>
          <AFormItem>
            <Space>
              <Button
                danger
                type="primary"
                :loading="refunding"
                @click="refund"
              >
                提交退款
              </Button>
              <Button
                :loading="refundRecordsLoading"
                @click="loadRefundRecords"
              >
                刷新退款记录
              </Button>
            </Space>
          </AFormItem>
        </AForm>
        <div v-if="refundRecords.length > 0" class="mt-4">
          <div class="mb-2 text-sm font-medium">退款记录（ Saga 审计）</div>
          <ul class="space-y-1 text-sm">
            <li v-for="record in refundRecords" :key="record.refundId">
              {{ record.refundNo }} · {{ formatCent(record.amount) }} ·
              <span
                :class="
                  record.status === 'SUCCESS'
                    ? 'text-green-600'
                    : record.status === 'FAILED'
                      ? 'text-red-600'
                      : 'text-orange-500'
                "
              >
                {{ refundStatusText[record.status] ?? record.status }}
              </span>
              <span v-if="record.settledTime"> · {{ record.settledTime }}</span>
            </li>
          </ul>
        </div>
      </NailDetailSection>
    </div>
  </Page>
</template>
