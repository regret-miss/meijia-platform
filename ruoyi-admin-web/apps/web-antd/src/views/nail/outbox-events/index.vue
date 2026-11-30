<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { NailOutboxEvent } from '#/api/nail/outbox';
import type {
  NailNotification,
  NailNotificationDelivery,
} from '#/api/nail/notification';

import { computed, onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  FormItem as AFormItem,
  Input,
  InputNumber,
  message,
  Select,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { notificationAdminApi } from '#/api/nail/notification';
import { outboxAdminApi } from '#/api/nail/outbox';

import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';

const STATUS_OPTIONS = [
  { label: '待处理', value: 'PENDING' },
  { label: '已派发', value: 'DISPATCHED' },
  { label: '失败', value: 'FAILED' },
  { label: '死信', value: 'DEAD' },
];

const SUMMARY_META: Record<string, { color: string; label: string }> = {
  DEAD: { label: '死信', color: 'red' },
  DISPATCHED: { label: '已派发', color: 'green' },
  FAILED: { label: '失败', color: 'orange' },
  PENDING: { label: '待处理', color: 'gold' },
};

function summaryLabel(status: string) {
  return SUMMARY_META[status]?.label ?? status;
}

function summaryColor(status: string) {
  return SUMMARY_META[status]?.color ?? 'default';
}

const columns: TableColumnsType<NailOutboxEvent> = [
  // 事件 ID 是 18 位雪花号，列宽不足会被折成两行，读起来像两个数字；与同页其他 ID 列同宽。
  { title: '事件 ID', dataIndex: 'id', width: 200 },
  { title: '事件类型', dataIndex: 'eventType', width: 220 },
  { title: '业务键', dataIndex: 'bizKey', width: 180 },
  { title: '状态', key: 'status', width: 110 },
  { title: '已尝试/上限', key: 'attempts', width: 110 },
  { title: '下次尝试', dataIndex: 'nextAttemptTime', width: 180 },
  { title: '派发时间', dataIndex: 'dispatchedTime', width: 180 },
  { title: '最近错误', key: 'lastError', width: 240 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

// ---------- summary ----------
const summary = ref<{ eventCount: number; status: string }[]>([]);
const summaryLoading = ref(false);

async function loadSummary() {
  summaryLoading.value = true;
  try {
    summary.value = await outboxAdminApi.summary();
  } catch {
    summary.value = [];
  } finally {
    summaryLoading.value = false;
  }
}

// ---------- events ----------
/**
 * "条数上限"是页面既有的用户输入（改造前默认 100、后端夹取上限 500）。分页化后它映射为
 * pageSize：默认沿用 100、上限沿用 500，改动它等价于换每页条数并回到第 1 页。
 */
const EVENTS_PAGE_SIZE_DEFAULT = 100;
const EVENTS_PAGE_SIZE_MAX = 500;

interface OutboxEventQuery {
  status?: string;
}

const {
  changePage: changeEventsPage,
  error: eventsError,
  load: loadEvents,
  loading: eventsLoading,
  pagination: eventsPagination,
  query: eventsQuery,
  reset: resetEvents,
  rows: events,
  search: searchEvents,
} = usePagedList<NailOutboxEvent, OutboxEventQuery>(
  (params) =>
    outboxAdminApi.list({
      pageNum: params.pageNum,
      pageSize: params.pageSize,
      status: params.status,
    }),
  { status: 'DEAD' },
);

// 沿用改造前的默认条数：首屏下发 100 而不是 hook 的 20。
eventsPagination.pageSize = EVENTS_PAGE_SIZE_DEFAULT;

const eventsFailed = computed(() => Boolean(eventsError.value));

/** "条数上限"变化：夹到 1..500 后换 pageSize 并回到第 1 页。 */
function applyEventsPageSize(size: null | number | string) {
  const numeric = typeof size === 'number' ? size : Number(size);
  const next =
    numeric && numeric > 0
      ? Math.min(numeric, EVENTS_PAGE_SIZE_MAX)
      : EVENTS_PAGE_SIZE_DEFAULT;
  void changeEventsPage({ current: 1, pageSize: next });
}

function refreshAll() {
  void loadSummary();
  void loadEvents();
}

// ---------- retry ----------
const retrying = ref<number | string>('');

async function retry(record: NailOutboxEvent) {
  retrying.value = record.id;
  try {
    await outboxAdminApi.retry(record.id);
    message.success(`事件 ${record.id} 已重新入队`);
    refreshAll();
  } catch {
    // 请求拦截器已统一提示错误，这里只负责复位按钮状态
  } finally {
    retrying.value = '';
  }
}

// ---------- 通知与投递记录 ----------
const DELIVERY_STATUS_META: Record<string, { color: string; label: string }> = {
  PENDING: { color: 'gold', label: '待发送' },
  SENT: { color: 'green', label: '已发送' },
  FAILED: { color: 'orange', label: '发送失败' },
  SKIPPED: { color: 'default', label: '已跳过' },
};

const CHANNEL_LABELS: Record<string, string> = {
  INAPP: '站内信',
  SMS: '短信',
  WECHAT_SUBSCRIBE: '微信订阅',
};

const DELIVERY_STATUS_OPTIONS = Object.entries(DELIVERY_STATUS_META).map(
  ([value, meta]) => ({ label: meta.label, value }),
);
const CHANNEL_OPTIONS = Object.entries(CHANNEL_LABELS).map(([value, label]) => ({
  label,
  value,
}));

const notificationColumns: TableColumnsType<NailNotification> = [
  { title: '通知 ID', dataIndex: 'id', width: 200 },
  { title: '消费者 ID', dataIndex: 'consumerId', width: 200 },
  { title: '模板', dataIndex: 'templateCode', width: 180 },
  { title: '标题', dataIndex: 'title', width: 200 },
  { title: '业务类型', dataIndex: 'bizType', width: 100 },
  { title: '业务 ID', dataIndex: 'bizId', width: 200 },
  { title: '已读', key: 'readFlag', width: 90 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
];

const deliveryColumns: TableColumnsType<NailNotificationDelivery> = [
  { title: '投递 ID', dataIndex: 'id', width: 200 },
  { title: '通知 ID', dataIndex: 'notificationId', width: 200 },
  { title: '渠道', key: 'channel', width: 110 },
  { title: '状态', key: 'status', width: 110 },
  { title: '尝试次数', dataIndex: 'attemptCount', width: 100 },
  { title: '失败原因', key: 'lastError', width: 240 },
  { title: '发送时间', dataIndex: 'sentTime', width: 180 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
];

interface NotificationQuery {
  bizType?: string;
  consumerId?: string;
}

interface DeliveryQuery {
  channel?: string;
  notificationId?: string;
  status?: string;
}

const {
  changePage: changeNotificationPage,
  error: notificationsError,
  loading: notificationsLoading,
  pagination: notificationsPagination,
  query: notificationsQuery,
  reset: resetNotifications,
  rows: notifications,
  search: searchNotifications,
} = usePagedList<NailNotification, NotificationQuery>(
  (params) =>
    notificationAdminApi.listNotifications({
      bizType: params.bizType?.trim() || undefined,
      consumerId: params.consumerId?.trim() || undefined,
      pageNum: params.pageNum,
      pageSize: params.pageSize,
    }),
  { bizType: undefined, consumerId: undefined },
);

const notificationsFailed = computed(() => Boolean(notificationsError.value));

const {
  changePage: changeDeliveryPage,
  error: deliveriesError,
  loading: deliveriesLoading,
  pagination: deliveriesPagination,
  query: deliveriesQuery,
  reset: resetDeliveries,
  rows: deliveries,
  search: searchDeliveries,
} = usePagedList<NailNotificationDelivery, DeliveryQuery>(
  (params) =>
    notificationAdminApi.listDeliveries({
      channel: params.channel,
      notificationId: params.notificationId?.trim() || undefined,
      pageNum: params.pageNum,
      pageSize: params.pageSize,
      status: params.status,
    }),
  { channel: undefined, notificationId: undefined, status: undefined },
);

const deliveriesFailed = computed(() => Boolean(deliveriesError.value));

/** 从通知行直接跳查该通知的投递记录，缩短"用户没收到"的排查路径。 */
function inspectDeliveries(record: NailNotification) {
  deliveriesQuery.notificationId = String(record.id);
  void searchDeliveries();
}

// 监控页打开就该看到数据：全部手动刷新会让人误以为"没有异常"。
// 事件、通知与投递三张表均由 usePagedList 在 mounted 时自动拉取，这里只补 outbox 状态汇总。
onMounted(() => {
  void loadSummary();
});
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="事件队列"
        description="Outbox 事件状态汇总与异常事件排查，支持死信事件重试。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="summaryLoading || eventsLoading" @click="refreshAll">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>

      <NailDetailSection title="状态汇总">
        <template #extra>
          <Button size="small" :loading="summaryLoading" @click="loadSummary">
            刷新汇总
          </Button>
        </template>
        <div class="flex flex-wrap gap-3">
          <div
            v-for="item in summary"
            :key="item.status"
            class="min-w-36 flex-1 rounded-lg border p-4"
          >
            <Tag :color="summaryColor(item.status)">
              {{ summaryLabel(item.status) }}
            </Tag>
            <div class="mt-2 text-2xl font-semibold">{{ item.eventCount }}</div>
          </div>
          <div
            v-if="!summaryLoading && summary.length === 0"
            class="text-muted-foreground text-sm"
          >
            暂无汇总数据
          </div>
        </div>
      </NailDetailSection>

      <NailFilterBar
        :model="eventsQuery"
        @search="searchEvents"
        @reset="resetEvents"
      >
        <AFormItem label="事件状态">
          <Select
            id="outbox-status"
            v-model:value="eventsQuery.status"
            :options="STATUS_OPTIONS"
            allow-clear
            class="w-36"
            placeholder="全部状态"
            @change="searchEvents"
          />
        </AFormItem>
        <AFormItem label="每页条数">
          <InputNumber
            id="outbox-limit"
            v-model:value="eventsPagination.pageSize"
            :min="1"
            :max="EVENTS_PAGE_SIZE_MAX"
            :precision="0"
            class="w-28"
            @change="applyEventsPageSize"
          />
        </AFormItem>
      </NailFilterBar>
      <Alert
        v-if="eventsFailed"
        type="error"
        show-icon
        message="事件列表读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="events"
        :loading="eventsLoading"
        row-key="id"
        :pagination="eventsPagination"
        :scroll="{ x: 1620 }"
        @change="changeEventsPage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="summaryColor((record as NailOutboxEvent).status)">
              {{ summaryLabel((record as NailOutboxEvent).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'attempts'">
            {{ (record as NailOutboxEvent).attemptCount ?? 0 }} /
            {{ (record as NailOutboxEvent).maxAttempts ?? '-' }}
          </template>
          <template v-else-if="column.key === 'lastError'">
            <Tooltip
              v-if="(record as NailOutboxEvent).lastError"
              :title="(record as NailOutboxEvent).lastError"
            >
              <span class="block truncate">
                {{ (record as NailOutboxEvent).lastError }}
              </span>
            </Tooltip>
            <span v-else>-</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <Button
              v-if="(record as NailOutboxEvent).status === 'DEAD'"
              type="link"
              size="small"
              :loading="retrying === (record as NailOutboxEvent).id"
              @click="retry(record as NailOutboxEvent)"
            >
              重试
            </Button>
            <span v-else>-</span>
          </template>
        </template>
      </Table>

      <NailDetailSection title="站内通知记录">
        <NailFilterBar
          :model="notificationsQuery"
          @search="searchNotifications"
          @reset="resetNotifications"
        >
          <AFormItem label="消费者 ID">
            <Input
              id="notif-consumer"
              v-model:value="notificationsQuery.consumerId"
              class="w-56"
              placeholder="留空查最近通知"
              @press-enter="searchNotifications"
            />
          </AFormItem>
          <AFormItem label="业务类型">
            <Input
              id="notif-biz"
              v-model:value="notificationsQuery.bizType"
              class="w-36"
              placeholder="如 ORDER"
              @press-enter="searchNotifications"
            />
          </AFormItem>
        </NailFilterBar>
        <Alert
          v-if="notificationsFailed"
          type="error"
          show-icon
          message="通知记录读取失败，请重试。"
          class="mb-4"
        />
        <Table
          class="mt-4"
          :columns="notificationColumns"
          :data-source="notifications"
          :loading="notificationsLoading"
          row-key="id"
          :pagination="notificationsPagination"
          :scroll="{ x: 1400 }"
          @change="changeNotificationPage"
        >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'readFlag'">
            <Tag :color="(record as NailNotification).readFlag === 1 ? 'default' : 'blue'">
              {{ (record as NailNotification).readFlag === 1 ? '已读' : '未读' }}
            </Tag>
          </template>
          <template v-else-if="column.dataIndex === 'id'">
            <Button
              type="link"
              size="small"
              @click="inspectDeliveries(record as NailNotification)"
            >
              {{ (record as NailNotification).id }}
            </Button>
          </template>
        </template>
      </Table>
      </NailDetailSection>

      <NailDetailSection title="投递记录">
        <NailFilterBar
          :model="deliveriesQuery"
          @search="searchDeliveries"
          @reset="resetDeliveries"
        >
          <AFormItem label="渠道">
            <Select
              id="delivery-channel"
              v-model:value="deliveriesQuery.channel"
              :options="CHANNEL_OPTIONS"
              allow-clear
              class="w-40"
              placeholder="全部渠道"
              @change="searchDeliveries"
            />
          </AFormItem>
          <AFormItem label="状态">
            <Select
              id="delivery-status"
              v-model:value="deliveriesQuery.status"
              :options="DELIVERY_STATUS_OPTIONS"
              allow-clear
              class="w-36"
              placeholder="全部状态"
              @change="searchDeliveries"
            />
          </AFormItem>
          <AFormItem label="通知 ID">
            <Input
              id="delivery-notification"
              v-model:value="deliveriesQuery.notificationId"
              class="w-56"
              placeholder="留空查最近投递"
              @press-enter="searchDeliveries"
            />
          </AFormItem>
        </NailFilterBar>
        <Alert
          v-if="deliveriesFailed"
          type="error"
          show-icon
          message="投递记录读取失败，请重试。"
          class="mb-4"
        />
        <Table
          class="mt-4"
          :columns="deliveryColumns"
          :data-source="deliveries"
          :loading="deliveriesLoading"
          row-key="id"
          :pagination="deliveriesPagination"
          :scroll="{ x: 1400 }"
          @change="changeDeliveryPage"
        >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'channel'">
            {{
              CHANNEL_LABELS[(record as NailNotificationDelivery).channel] ??
              (record as NailNotificationDelivery).channel
            }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag
              :color="
                DELIVERY_STATUS_META[(record as NailNotificationDelivery).status]
                  ?.color ?? 'default'
              "
            >
              {{
                DELIVERY_STATUS_META[(record as NailNotificationDelivery).status]
                  ?.label ?? (record as NailNotificationDelivery).status
              }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'lastError'">
            <Tooltip
              v-if="(record as NailNotificationDelivery).lastError"
              :title="(record as NailNotificationDelivery).lastError"
            >
              <span class="block max-w-56 truncate">
                {{ (record as NailNotificationDelivery).lastError }}
              </span>
            </Tooltip>
            <span v-else>-</span>
          </template>
        </template>
      </Table>
      </NailDetailSection>
    </div>
  </Page>
</template>
