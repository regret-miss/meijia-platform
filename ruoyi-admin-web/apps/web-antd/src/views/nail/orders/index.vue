<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type {
  NailOrder,
  NailOrderItem,
  NailOrderMessage,
  NailOrderTransition,
  OrderView,
} from '#/api/nail/order';

import { computed, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Descriptions,
  Drawer,
  Empty,
  FormItem as AFormItem,
  Input,
  Select,
  Space,
  Spin,
  Table,
  Tabs,
  Tag,
  Textarea,
  Timeline,
  Tooltip,
  message,
} from 'ant-design-vue';

import { orderAdminApi } from '#/api/nail/order';

import { formatCent } from '../_shared/format';
import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

const ORDER_STATUS_OPTIONS = [
  { label: '待支付', value: 'PENDING_PAYMENT' },
  { label: '已确认', value: 'CONFIRMED' },
  { label: '已取消', value: 'CANCELLED' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已关闭', value: 'CLOSED' },
];

/** Select 只接受 string/number 值，这里用枚举再映射成后端需要的布尔。 */
type TimelinessFilter = 'ALL' | 'OVERDUE';

/** 逾期口径：已支付未发货且承诺发货日已过（与看板待办一致）。 */
const SHIPPING_TIMELINESS_OPTIONS: { label: string; value: TimelinessFilter }[] = [
  { label: '全部订单', value: 'ALL' },
  { label: '仅看逾期未发货', value: 'OVERDUE' },
];

const STATUS_LABELS: Record<string, string> = {
  ACCEPTED: '已接单',
  APPLIED: '售后申请中',
  ASSIGNED: '已派单',
  CANCELLED: '已取消',
  CLOSED: '已关闭',
  COMPLETED: '已完成',
  CONFIRMED: '已确认',
  NONE: '无',
  PAID: '已支付',
  PART_REFUNDED: '部分退款',
  PENDING_PAYMENT: '待支付',
  PROCESSING: '处理中',
  PRODUCING: '生产中',
  QUALITY_CHECK: '质检中',
  READY_TO_SHIP: '待发货',
  RECEIVED: '已收货',
  REFUNDED: '已退款',
  REFUNDING: '退款中',
  REJECTED: '已驳回',
  RESOLVED: '已办结',
  REWORK: '返工',
  SHIPPED: '已发货',
  UNASSIGNED: '未派单',
  UNPAID: '未支付',
  WAITING_CUSTOMER: '等待补证',
};

const STATUS_COLORS: Record<string, string> = {
  ACCEPTED: 'blue',
  APPLIED: 'gold',
  ASSIGNED: 'cyan',
  CANCELLED: 'default',
  CLOSED: 'default',
  COMPLETED: 'green',
  CONFIRMED: 'blue',
  NONE: 'default',
  PAID: 'green',
  PART_REFUNDED: 'orange',
  PENDING_PAYMENT: 'gold',
  PROCESSING: 'processing',
  PRODUCING: 'processing',
  QUALITY_CHECK: 'gold',
  READY_TO_SHIP: 'cyan',
  RECEIVED: 'green',
  REFUNDED: 'default',
  REFUNDING: 'processing',
  REJECTED: 'red',
  RESOLVED: 'green',
  REWORK: 'orange',
  SHIPPED: 'blue',
  UNASSIGNED: 'default',
  UNPAID: 'default',
  WAITING_CUSTOMER: 'orange',
};

function statusLabel(status?: null | string) {
  if (!status) return '-';
  return STATUS_LABELS[status] ?? status;
}

function statusColor(status?: null | string) {
  if (!status) return 'default';
  return STATUS_COLORS[status] ?? 'default';
}

const columns: TableColumnsType<NailOrder> = [
  { title: '订单号', dataIndex: 'orderNo', width: 200 },
  { title: '短号', dataIndex: 'shortNo', width: 120 },
  { title: '订单状态', key: 'orderStatus', width: 110 },
  { title: '支付状态', key: 'paymentStatus', width: 110 },
  { title: '履约状态', key: 'fulfillmentStatus', width: 110 },
  { title: '总额', key: 'totalAmount', width: 120 },
  { title: '下单时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

interface OrderListQuery {
  overdueUnshipped?: TimelinessFilter;
  status?: string;
}

const {
  changePage,
  error: listError,
  load,
  loading,
  pagination,
  query,
  reset,
  rows,
  search,
} = usePagedList<NailOrder, OrderListQuery>(
  (params) =>
    orderAdminApi.list({
      overdueUnshipped: params.overdueUnshipped === 'OVERDUE',
      pageNum: params.pageNum,
      pageSize: params.pageSize,
      status: params.status,
    }),
  { overdueUnshipped: 'ALL', status: undefined as string | undefined },
);

const failed = computed(() => Boolean(listError.value));

// ---------- detail drawer ----------
const detailsOpen = ref(false);
const detailLoading = ref(false);
const detailFailed = ref(false);
const selected = ref<OrderView>();
const activeTab = ref('info');
let detailGeneration = 0;

const timeline = ref<NailOrderTransition[]>([]);
const timelineLoading = ref(false);
const messages = ref<NailOrderMessage[]>([]);
const messagesLoading = ref(false);
const messageBody = ref('');
const closeReason = ref('');
const sending = ref(false);

const itemColumns: TableColumnsType<NailOrderItem> = [
  { title: '名称', dataIndex: 'name' },
  { title: '单价', key: 'unitAmount', width: 120 },
  { title: '数量', dataIndex: 'quantity', width: 90 },
  { title: '小计', key: 'amount', width: 120 },
];

async function inspect(order: NailOrder) {
  const generation = ++detailGeneration;
  selected.value = undefined;
  timeline.value = [];
  messages.value = [];
  messageBody.value = '';
  closeReason.value = '';
  detailsOpen.value = true;
  activeTab.value = 'info';
  detailLoading.value = true;
  detailFailed.value = false;
  try {
    const result = await orderAdminApi.detail(order.id);
    if (generation === detailGeneration) selected.value = result;
  } catch {
    if (generation === detailGeneration) detailFailed.value = true;
  } finally {
    if (generation === detailGeneration) detailLoading.value = false;
  }
}

let timelineGeneration = 0;
async function loadTimeline(orderId: number | string) {
  const generation = ++timelineGeneration;
  timelineLoading.value = true;
  try {
    const result = await orderAdminApi.timeline(orderId);
    if (generation === timelineGeneration) timeline.value = result;
  } finally {
    if (generation === timelineGeneration) timelineLoading.value = false;
  }
}

let messagesGeneration = 0;
async function loadMessages(orderId: number | string) {
  const generation = ++messagesGeneration;
  messagesLoading.value = true;
  try {
    const result = await orderAdminApi.messages(orderId);
    if (generation === messagesGeneration) messages.value = result;
  } finally {
    if (generation === messagesGeneration) messagesLoading.value = false;
  }
}

function tabChanged(key: number | string) {
  const orderId = selected.value?.order.id;
  if (!orderId) return;
  if (key === 'timeline' && timeline.value.length === 0) void loadTimeline(orderId);
  if (key === 'messages' && messages.value.length === 0) void loadMessages(orderId);
}

function newClientMessageId() {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `msg-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

async function sendMessage() {
  const orderId = selected.value?.order.id;
  const body = messageBody.value.trim();
  if (!orderId || !body) {
    message.warning('请输入消息内容');
    return;
  }
  sending.value = true;
  try {
    await orderAdminApi.sendMessage(orderId, {
      body,
      clientMessageId: newClientMessageId(),
    });
    messageBody.value = '';
    await loadMessages(orderId);
    message.success('消息已发送');
  } finally {
    sending.value = false;
  }
}

async function closeConversation() {
  const orderId = selected.value?.order.id;
  if (!orderId) return;
  sending.value = true;
  try {
    await orderAdminApi.closeConversation(orderId, {
      clientMessageId: newClientMessageId(),
      reason: closeReason.value.trim() || undefined,
    });
    closeReason.value = '';
    await loadMessages(orderId);
    message.success('会话已关闭');
  } finally {
    sending.value = false;
  }
}

function dimensionChange(label: string, from?: string, to?: string) {
  if (!to) return '';
  if (from && from !== to) return `${label}: ${statusLabel(from)} → ${statusLabel(to)}`;
  return `${label}: ${statusLabel(to)}`;
}

function transitionSummary(item: NailOrderTransition) {
  const parts = [
    dimensionChange('订单', item.orderFrom, item.orderTo),
    dimensionChange('支付', item.paymentFrom, item.paymentTo),
    dimensionChange('履约', item.fulfillmentFrom, item.fulfillmentTo),
    dimensionChange('售后', item.aftersaleFrom, item.aftersaleTo),
  ].filter(Boolean);
  return parts.join(' · ') || '状态未变化';
}

function operationColor(item: NailOrderTransition) {
  const op = item.operation ?? '';
  if (op.includes('CANCEL') || op.includes('REJECT')) return 'red';
  if (op.includes('REFUND')) return 'orange';
  if (op.includes('QC') || op.includes('SHIP') || op.includes('RECEIVE')) return 'blue';
  return 'green';
}

function prettyJson(value?: string) {
  if (!value) return '-';
  try {
    return JSON.stringify(JSON.parse(value), null, 2);
  } catch {
    return value;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="订单管理"
        description="按状态查询订单、查看订单快照、状态时间线与订单消息。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>
      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="订单状态">
          <Select
            v-model:value="query.status"
            :options="ORDER_STATUS_OPTIONS"
            allow-clear
            placeholder="全部状态"
            style="width: 176px"
            @change="search"
          />
        </AFormItem>
        <AFormItem>
          <template #label>
            发货时效
            <HelpHint
              text="按已支付未发货、且承诺发货日已过筛选；默认展示全部状态订单，也可结合左侧订单状态筛选特定状态下的逾期订单。"
            />
          </template>
          <Select
            v-model:value="query.overdueUnshipped"
            :options="SHIPPING_TIMELINESS_OPTIONS"
            style="width: 176px"
            @change="search"
          />
        </AFormItem>
      </NailFilterBar>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="订单列表读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        :scroll="{ x: 1040 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'orderStatus'">
            <Tag :color="statusColor(record.orderStatus)">
              {{ statusLabel(record.orderStatus) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'paymentStatus'">
            <Tag :color="statusColor(record.paymentStatus)">
              {{ statusLabel(record.paymentStatus) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'fulfillmentStatus'">
            <Tag :color="statusColor(record.fulfillmentStatus)">
              {{ statusLabel(record.fulfillmentStatus) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'totalAmount'">
            {{ formatCent(record.totalAmount) }}
          </template>
          <template v-else-if="column.key === 'action'">
            <Button type="link" size="small" @click="inspect(record as NailOrder)">
              详情
            </Button>
          </template>
        </template>
      </Table>
    </div>

    <Drawer v-model:open="detailsOpen" title="订单详情" :width="760">
      <Alert
        v-if="detailFailed"
        type="error"
        show-icon
        message="详情刷新失败，请关闭后重新打开重试。"
        class="mb-4"
      />
      <p v-if="detailLoading">正在读取最新状态…</p>
      <template v-if="selected && !detailLoading && !detailFailed">
        <Tabs v-model:active-key="activeTab" @change="tabChanged">
          <Tabs.TabPane key="info" tab="基本信息">
            <NailDetailSection title="订单概览">
              <Descriptions :column="2" bordered size="small">
                <Descriptions.Item label="订单号">{{ selected.order.orderNo }}</Descriptions.Item>
                <Descriptions.Item label="短号">{{ selected.order.shortNo }}</Descriptions.Item>
                <Descriptions.Item label="消费者 ID">{{ selected.order.consumerId }}</Descriptions.Item>
                <Descriptions.Item label="订单状态">
                  <Tag :color="statusColor(selected.order.orderStatus)">
                    {{ statusLabel(selected.order.orderStatus) }}
                  </Tag>
                </Descriptions.Item>
                <Descriptions.Item label="支付状态">{{ statusLabel(selected.order.paymentStatus) }}</Descriptions.Item>
                <Descriptions.Item label="履约状态">{{ statusLabel(selected.order.fulfillmentStatus) }}</Descriptions.Item>
                <Descriptions.Item label="售后状态">{{ statusLabel(selected.order.afterSaleStatus) }}</Descriptions.Item>
                <Descriptions.Item label="商品金额">{{ formatCent(selected.order.itemAmount) }}</Descriptions.Item>
                <Descriptions.Item label="费用">{{ formatCent(selected.order.feeAmount) }}</Descriptions.Item>
                <Descriptions.Item label="运费">{{ formatCent(selected.order.shippingAmount) }}</Descriptions.Item>
                <Descriptions.Item label="总额">{{ formatCent(selected.order.totalAmount) }}</Descriptions.Item>
                <Descriptions.Item label="币种">{{ selected.order.currency }}</Descriptions.Item>
                <Descriptions.Item label="取消原因">{{ selected.order.cancelReason || '-' }}</Descriptions.Item>
                <Descriptions.Item label="下单时间">{{ selected.order.createTime }}</Descriptions.Item>
                <Descriptions.Item label="完成时间">{{ selected.order.completeTime || '-' }}</Descriptions.Item>
              </Descriptions>
            </NailDetailSection>
            <NailDetailSection title="订单明细">
              <Table
                :columns="itemColumns"
                :data-source="selected.items"
                :pagination="false"
                row-key="id"
                size="small"
              >
                <template #bodyCell="{ column, record: item }">
                  <template v-if="column.key === 'unitAmount'">
                    {{ formatCent(item.unitAmount) }}
                  </template>
                  <template v-else-if="column.key === 'amount'">
                    {{ formatCent(item.amount) }}
                  </template>
                </template>
              </Table>
            </NailDetailSection>
            <NailDetailSection title="冻结快照">
              <Descriptions :column="1" bordered size="small">
                <Descriptions.Item label="设计快照">
                  <pre>{{ prettyJson(selected.order.designSnapshot) }}</pre>
                </Descriptions.Item>
                <Descriptions.Item label="尺寸快照">
                  <pre>{{ prettyJson(selected.order.sizeSnapshot) }}</pre>
                </Descriptions.Item>
                <Descriptions.Item label="价格快照">
                  <pre>{{ prettyJson(selected.order.priceSnapshot) }}</pre>
                </Descriptions.Item>
                <Descriptions.Item label="地址快照">
                  <pre>{{ prettyJson(selected.order.addressSnapshot) }}</pre>
                </Descriptions.Item>
              </Descriptions>
            </NailDetailSection>
          </Tabs.TabPane>
          <Tabs.TabPane key="timeline" tab="状态时间线">
            <Spin :spinning="timelineLoading">
              <Timeline v-if="timeline.length > 0">
                <Timeline.Item
                  v-for="item in timeline"
                  :key="String(item.id)"
                  :color="operationColor(item)"
                >
                  <div class="font-medium">{{ item.operation }}</div>
                  <div class="text-muted-foreground text-sm">{{ transitionSummary(item) }}</div>
                  <div class="text-muted-foreground text-sm">
                    {{ item.reason ? `原因：${item.reason}` : '' }} · {{ item.createTime }}
                  </div>
                </Timeline.Item>
              </Timeline>
              <Empty v-else-if="!timelineLoading" description="暂无状态变更记录" />
            </Spin>
          </Tabs.TabPane>
          <Tabs.TabPane key="messages" tab="订单消息">
            <NailDetailSection title="消息记录">
              <template #extra>
                <Button
                  size="small"
                  :loading="messagesLoading"
                  @click="loadMessages(String(selected.order.id))"
                >
                  刷新
                </Button>
              </template>
              <Empty
                v-if="!messagesLoading && messages.length === 0"
                description="暂无消息"
              />
              <div v-else class="message-list">
                <div
                  v-for="item in messages"
                  :key="String(item.id)"
                  class="message-item"
                >
                  <div class="message-item__meta">
                    {{ item.senderType }} · {{ item.createTime }}
                  </div>
                  <div class="message-item__body">
                    {{ item.body ?? item.payload ?? item.eventType ?? '' }}
                  </div>
                </div>
              </div>
            </NailDetailSection>
            <NailDetailSection title="发送与关闭">
              <Space class="w-full" direction="vertical">
                <Textarea
                  v-model:value="messageBody"
                  :rows="3"
                  :maxlength="2000"
                  placeholder="输入发送给消费者的消息"
                />
                <Space wrap>
                  <Button type="primary" :loading="sending" @click="sendMessage">发送消息</Button>
                  <Input
                    v-model:value="closeReason"
                    placeholder="关闭会话原因（可选）"
                    class="w-56"
                    :maxlength="200"
                  />
                  <Button :loading="sending" @click="closeConversation">关闭会话</Button>
                </Space>
              </Space>
            </NailDetailSection>
          </Tabs.TabPane>
        </Tabs>
      </template>
    </Drawer>
  </Page>
</template>

<style scoped>
.message-list {
  display: grid;
  max-height: 360px;
  gap: 8px;
  overflow: auto;
}

.message-item {
  padding: 8px 10px;
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-sm);
  background: var(--nail-surface);
}

.message-item__meta {
  color: var(--nail-text-muted);
  font-size: 12px;
}

.message-item__body {
  margin-top: 2px;
  font-size: 13px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>