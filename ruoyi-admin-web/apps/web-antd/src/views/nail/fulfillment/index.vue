<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  InspectionItem,
  InspectionResult,
  NailLogisticsEvent,
  NailProductionProgress,
  NailProductionTask,
  NailQualityInspection,
  NailQualityItem,
  TaskView,
} from '#/api/nail/fulfillment';

import { computed, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Form as AForm,
  FormItem as AFormItem,
  Alert,
  Button,
  Descriptions,
  Input,
  message,
  Select,
  Space,
  Table,
  Tag,
  Timeline,
  Tooltip,
} from 'ant-design-vue';

import { fulfillmentAdminApi } from '#/api/nail/fulfillment';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

// ---------- start production ----------
// 派单/订单/运单 ID 为 19 位雪花 ID，保持字符串传输避免 JS Number 精度丢失。
const startAssignmentId = ref('');
const starting = ref(false);

async function startTask() {
  const assignmentId = startAssignmentId.value.trim();
  if (!assignmentId) {
    message.warning('请输入派单 ID');
    return;
  }
  starting.value = true;
  try {
    await runIdempotent(`fulfillment-start-${assignmentId}`, (requestId) =>
      fulfillmentAdminApi.start(assignmentId, requestId),
    );
    message.success('生产任务已开始');
    await loadQueue();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    starting.value = false;
  }
}

// ---------- task view ----------
// 任务 ID 为雪花 ID，后端以字符串返回，这里保持字符串避免精度丢失。
const taskId = ref<string>();
const taskLoading = ref(false);
const taskFailed = ref(false);
const taskView = ref<TaskView>();

async function loadTask() {
  if (!taskId.value) {
    message.warning('请输入任务 ID');
    return;
  }
  taskLoading.value = true;
  taskFailed.value = false;
  try {
    taskView.value = await fulfillmentAdminApi.task(taskId.value);
  } catch {
    taskFailed.value = true;
  } finally {
    taskLoading.value = false;
  }
}

async function refreshTask() {
  await loadTask();
}

// ---------- task queue ----------
const TASK_STATUS_OPTIONS = [
  { label: '生产中 PRODUCING', value: 'PRODUCING' },
  { label: '质检中 QUALITY_CHECK', value: 'QUALITY_CHECK' },
  { label: '待发货 READY_TO_SHIP', value: 'READY_TO_SHIP' },
  { label: '待返工 REWORK', value: 'REWORK' },
];

const queueColumns: TableColumnsType<NailProductionTask> = [
  { title: '任务 ID', dataIndex: 'id', width: 110 },
  { title: '订单 ID', dataIndex: 'orderId', width: 110 },
  { title: '派单 ID', dataIndex: 'assignmentId', width: 110 },
  { title: '美甲师 ID', dataIndex: 'artisanId', width: 110 },
  { title: '轮次', dataIndex: 'round', width: 80 },
  { title: '状态', key: 'status', width: 110 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

const {
  changePage: changeQueuePage,
  error: queueError,
  load: loadQueue,
  loading: queueLoading,
  pagination: queuePagination,
  query: queueQuery,
  reset: resetQueue,
  rows: queueRows,
  search: searchQueue,
} = usePagedList(fulfillmentAdminApi.taskList, {
  status: undefined as string | undefined,
});

const queueFailed = computed(() => Boolean(queueError.value));

async function viewFromQueue(record: NailProductionTask) {
  taskId.value = String(record.id);
  await loadTask();
}

function progressTitle(item: NailProductionProgress) {
  return `${item.node} · ${item.createTime}`;
}

function progressDesc(item: NailProductionProgress) {
  const parts = [item.note, `操作人：${item.operatorId}`].filter(Boolean);
  return parts.join(' · ');
}

const inspectionColumns: TableColumnsType<NailQualityItem> = [
  { title: '检查项', dataIndex: 'itemCode', width: 180 },
  { title: '结果', key: 'result', width: 100 },
  { title: '备注', dataIndex: 'note' },
];

function latestInspection() {
  const list = taskView.value?.inspections ?? [];
  return list.length > 0 ? list[list.length - 1] : undefined;
}

// ---------- submit inspection ----------
const submittingInspection = ref(false);

async function submitInspection() {
  if (!taskView.value) return;
  submittingInspection.value = true;
  const target = taskView.value.task.id;
  try {
    await runIdempotent(
      `fulfillment-submit-inspection-${target}`,
      (requestId) => fulfillmentAdminApi.submitInspection(target, requestId),
    );
    message.success('质检已提请');
    await refreshTask();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    submittingInspection.value = false;
  }
}

// ---------- inspection items ----------
const items = ref<InspectionItem[]>([]);
const inspecting = ref(false);

function addRow() {
  items.value.push({ itemCode: '', result: 'PASS', note: undefined });
}

function removeRow(index: number) {
  items.value.splice(index, 1);
}

function prefillFromLatest() {
  const latest = latestInspection();
  if (!latest) {
    message.warning('暂无历史质检项可填充');
    return;
  }
  items.value = latest.items.map((item) => ({
    itemCode: item.itemCode,
    result: 'PASS' as InspectionResult,
    note: undefined,
  }));
}

async function submitInspectionItems() {
  if (!taskView.value) return;
  const valid = items.value.filter((item) => item.itemCode.trim());
  if (valid.length === 0) {
    message.warning('请至少填写一项判定');
    return;
  }
  inspecting.value = true;
  const target = taskView.value.task.id;
  const payload: InspectionItem[] = valid.map((item) => ({
    itemCode: item.itemCode.trim(),
    result: item.result,
    note: item.note?.trim() || undefined,
  }));
  try {
    await runIdempotent(
      `fulfillment-inspect-${target}-${payload
        .map((item) => `${item.itemCode}:${item.result}:${item.note ?? ''}`)
        .join('|')}`,
      (requestId) => fulfillmentAdminApi.inspect(target, payload, requestId),
    );
    message.success('质检判定已提交');
    items.value = [];
    await refreshTask();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    inspecting.value = false;
  }
}

// ---------- ship ----------
const shipOrderId = ref('');
const carrierCode = ref('');
const trackingNo = ref('');
const shipping = ref(false);
const lastShipmentId = ref('');

async function shipOrder() {
  const orderId = shipOrderId.value.trim();
  if (!orderId) {
    message.warning('请输入订单 ID');
    return;
  }
  if (!carrierCode.value.trim()) {
    message.warning('请输入承运商编码');
    return;
  }
  if (!trackingNo.value.trim()) {
    message.warning('请输入运单号');
    return;
  }
  shipping.value = true;
  const carrier = carrierCode.value.trim();
  const tracking = trackingNo.value.trim();
  try {
    const shipment = await runIdempotent(
      `fulfillment-ship-${orderId}-${carrier}-${tracking}`,
      (requestId) =>
        fulfillmentAdminApi.ship(
          orderId,
          { carrierCode: carrier, trackingNo: tracking },
          requestId,
        ),
    );
    message.success('发货登记完成');
    trackingNo.value = '';
    // 记录运单，便于直接查看物流轨迹时间线。
    lastShipmentId.value = String(shipment.id);
    await loadShipmentEvents();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    shipping.value = false;
  }
}

// ---------- logistics timeline ----------
const timelineShipmentId = ref('');
const shipmentEvents = ref<NailLogisticsEvent[]>([]);
const eventsLoading = ref(false);

async function loadShipmentEvents() {
  const target = timelineShipmentId.value.trim() || lastShipmentId.value.trim();
  if (!target) {
    message.warning('请输入运单 ID');
    return;
  }
  eventsLoading.value = true;
  try {
    shipmentEvents.value = await fulfillmentAdminApi.shipmentEvents(target);
  } catch {
    shipmentEvents.value = [];
  } finally {
    eventsLoading.value = false;
  }
}

// ---------- confirm receive ----------
const confirmOrderId = ref('');
const confirming = ref(false);

async function confirmReceive() {
  const orderId = confirmOrderId.value.trim();
  if (!orderId) {
    message.warning('请输入订单 ID');
    return;
  }
  confirming.value = true;
  try {
    await runIdempotent(`fulfillment-confirm-receive-${orderId}`, (requestId) =>
      fulfillmentAdminApi.confirmReceive(orderId, requestId),
    );
    message.success('已确认收货');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    confirming.value = false;
  }
}

function failReasonsText(inspection: NailQualityInspection) {
  if (!inspection.failReasons) return '-';
  try {
    const parsed = JSON.parse(inspection.failReasons);
    return Array.isArray(parsed) ? parsed.join('；') : String(parsed);
  } catch {
    return inspection.failReasons;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="履约管理"
        description="生产任务进度查询、质检逐项判定、发货登记与确认收货。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="queueLoading" @click="loadQueue">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>

      <NailFilterBar
        :model="queueQuery"
        @search="searchQueue"
        @reset="resetQueue"
      >
        <AFormItem>
          <template #label>
            任务状态
            <HelpHint
              text="按状态筛选生产任务，点击“查看”载入下方任务详情。REWORK（待返工）任务需美甲师重新执行“开始制作”，才会生成下一轮生产任务。"
            />
          </template>
          <Select
            id="queue-status"
            v-model:value="queueQuery.status"
            :options="TASK_STATUS_OPTIONS"
            allow-clear
            class="w-52"
            placeholder="全部状态"
            @change="searchQueue"
          />
        </AFormItem>
      </NailFilterBar>
      <Alert
        v-if="queueFailed"
        type="error"
        show-icon
        message="生产任务队列读取失败，请重试。"
      />
      <Table
        :columns="queueColumns"
        :data-source="queueRows"
        :loading="queueLoading"
        row-key="id"
        :pagination="queuePagination"
        :scroll="{ x: 900 }"
        @change="changeQueuePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as NailProductionTask).status)">
              {{ statusLabel((record as NailProductionTask).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Button
              type="link"
              size="small"
              @click="viewFromQueue(record as NailProductionTask)"
            >
              查看
            </Button>
          </template>
        </template>
      </Table>

      <NailDetailSection title="任务操作">
        <AForm layout="inline">
          <AFormItem label="派单 ID">
            <Input
              id="start-assignment"
              v-model:value="startAssignmentId"
              allow-clear
              class="w-52"
              placeholder="派单 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button type="primary" :loading="starting" @click="startTask">
              开工
            </Button>
          </AFormItem>
          <AFormItem label="任务 ID">
            <Input
              id="task-id"
              v-model:value="taskId"
              class="w-56"
              placeholder="任务 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button :loading="taskLoading" @click="loadTask">查询任务</Button>
          </AFormItem>
        </AForm>
        <Alert
          v-if="taskFailed"
          type="error"
          show-icon
          message="任务详情读取失败，请重试。"
        />
      </NailDetailSection>

      <template v-if="taskView">
        <NailDetailSection title="任务详情">
          <template #extra>
            <Button size="small" :loading="taskLoading" @click="refreshTask">
              刷新
            </Button>
          </template>
          <Descriptions :column="2" bordered size="small">
            <Descriptions.Item label="任务 ID">
              {{ taskView.task.id }}
            </Descriptions.Item>
            <Descriptions.Item label="订单 ID">
              {{ taskView.task.orderId }}
            </Descriptions.Item>
            <Descriptions.Item label="派单 ID">
              {{ taskView.task.assignmentId }}
            </Descriptions.Item>
            <Descriptions.Item label="美甲师 ID">
              {{ taskView.task.artisanId }}
            </Descriptions.Item>
            <Descriptions.Item label="轮次">
              {{ taskView.task.round }}
            </Descriptions.Item>
            <Descriptions.Item label="状态">
              <Tag :color="statusColor(taskView.task.status)">
                {{ statusLabel(taskView.task.status) }}
              </Tag>
            </Descriptions.Item>
            <Descriptions.Item label="开工时间">
              {{ taskView.task.startedTime || '-' }}
            </Descriptions.Item>
            <Descriptions.Item label="就绪时间">
              {{ taskView.task.readyTime || '-' }}
            </Descriptions.Item>
          </Descriptions>
        </NailDetailSection>

        <NailDetailSection title="质检提请">
          <Button
            type="primary"
            :loading="submittingInspection"
            @click="submitInspection"
          >
            提请质检
          </Button>
        </NailDetailSection>

        <NailDetailSection title="生产进度">
          <Timeline v-if="taskView.progress.length > 0">
            <Timeline.Item
              v-for="item in taskView.progress"
              :key="String(item.id)"
            >
              <div class="font-medium">{{ progressTitle(item) }}</div>
              <div class="text-muted-foreground text-sm">
                {{ progressDesc(item) }}
              </div>
            </Timeline.Item>
          </Timeline>
          <p v-else class="text-muted-foreground text-sm">暂无进度记录</p>
        </NailDetailSection>

        <NailDetailSection title="质检记录">
          <template v-if="taskView.inspections.length > 0">
            <div
              v-for="inspection in taskView.inspections"
              :key="String(inspection.inspection.id)"
              class="mb-4 rounded border p-3"
            >
              <Space class="mb-2" wrap>
                <Tag>第 {{ inspection.inspection.round }} 轮</Tag>
                <Tag :color="statusColor(inspection.inspection.result)">
                  {{ statusLabel(inspection.inspection.result) }}
                </Tag>
                <span class="text-muted-foreground text-xs">
                  模板 {{ inspection.inspection.templateVersion }} ·
                  {{ inspection.inspection.createTime }}
                </span>
              </Space>
              <p v-if="inspection.inspection.failReasons" class="mb-2 text-sm">
                不合格原因：{{ failReasonsText(inspection.inspection) }}
              </p>
              <Table
                :columns="inspectionColumns"
                :data-source="inspection.items"
                :pagination="false"
                row-key="id"
                size="small"
              >
                <template #bodyCell="{ column, record }">
                  <template v-if="column.key === 'result'">
                    <Tag
                      :color="statusColor((record as NailQualityItem).result)"
                    >
                      {{ (record as NailQualityItem).result }}
                    </Tag>
                  </template>
                </template>
              </Table>
            </div>
          </template>
          <p v-else class="text-muted-foreground text-sm">暂无质检记录</p>
        </NailDetailSection>

        <NailDetailSection title="质检判定">
          <Space class="mb-4" wrap>
            <Button size="small" @click="addRow">添加判定项</Button>
            <Button size="small" @click="prefillFromLatest">
              按最近质检项填充
            </Button>
          </Space>
          <div
            v-for="(row, index) in items"
            :key="index"
            class="mb-2 flex flex-wrap items-center gap-2"
          >
            <Input
              v-model:value="row.itemCode"
              class="w-48"
              placeholder="检查项编码"
            />
            <Select
              v-model:value="row.result"
              class="w-32"
              :options="[
                { label: '通过 PASS', value: 'PASS' },
                { label: '不合格 FAIL', value: 'FAIL' },
                { label: '不适用 NA', value: 'NA' },
              ]"
            />
            <Input
              v-model:value="row.note"
              class="w-56"
              placeholder="备注（可选）"
            />
            <Button danger size="small" @click="removeRow(index)">删除</Button>
          </div>
          <Button
            type="primary"
            class="mt-2"
            :loading="inspecting"
            @click="submitInspectionItems"
          >
            提交质检判定
          </Button>
        </NailDetailSection>
      </template>

      <NailDetailSection title="发货登记">
        <AForm layout="inline">
          <AFormItem label="订单 ID">
            <Input
              id="ship-order"
              v-model:value="shipOrderId"
              allow-clear
              class="w-52"
              placeholder="订单 ID"
            />
          </AFormItem>
          <AFormItem label="承运商编码">
            <Input
              id="carrier"
              v-model:value="carrierCode"
              class="w-40"
              placeholder="如 SF"
            />
          </AFormItem>
          <AFormItem label="运单号">
            <Input
              id="tracking-no"
              v-model:value="trackingNo"
              class="w-56"
              placeholder="运单号"
            />
          </AFormItem>
          <AFormItem>
            <Button type="primary" :loading="shipping" @click="shipOrder">
              登记发货
            </Button>
          </AFormItem>
        </AForm>
      </NailDetailSection>

      <NailDetailSection title="确认收货">
        <AForm layout="inline">
          <AFormItem label="订单 ID">
            <Input
              id="confirm-order"
              v-model:value="confirmOrderId"
              allow-clear
              class="w-52"
              placeholder="订单 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button :loading="confirming" @click="confirmReceive">
              确认收货
            </Button>
          </AFormItem>
        </AForm>
      </NailDetailSection>

      <NailDetailSection title="物流轨迹">
        <AForm layout="inline">
          <AFormItem label="运单 ID">
            <Input
              id="timeline-shipment"
              v-model:value="timelineShipmentId"
              allow-clear
              class="w-52"
              placeholder="发货登记返回的运单 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button :loading="eventsLoading" @click="loadShipmentEvents">
              查询轨迹
            </Button>
          </AFormItem>
        </AForm>
        <ul v-if="shipmentEvents.length > 0" class="mt-4 space-y-1 text-sm">
          <li v-for="event in shipmentEvents" :key="event.id">
            {{ event.eventTime }} ·
            <span class="font-medium">{{ event.status }}</span>
            <span v-if="event.description"> · {{ event.description }}</span>
          </li>
        </ul>
        <div v-else-if="!eventsLoading" class="mt-4 text-sm text-gray-400">
          暂无轨迹事件（发货后由物流回调写入）
        </div>
      </NailDetailSection>
    </div>
  </Page>
</template>
