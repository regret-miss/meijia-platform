<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { NailOrderAssignment } from '#/api/nail/assignment';

import { onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Form as AForm,
  FormItem as AFormItem,
  Input,
  message,
  Modal,
  Space,
  Table,
  Tag,
  Textarea,
  Tooltip,
} from 'ant-design-vue';

import { assignmentAdminApi } from '#/api/nail/assignment';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';
import NailPageHeader from '../components/page-header.vue';

const columns: TableColumnsType<NailOrderAssignment> = [
  { title: '派单 ID', dataIndex: 'id', width: 110 },
  { title: '订单 ID', dataIndex: 'orderId', width: 110 },
  { title: '美甲师 ID', dataIndex: 'artisanId', width: 110 },
  { title: '轮次', dataIndex: 'attempt', width: 70 },
  { title: '状态', key: 'status', width: 120 },
  { title: '响应截止', dataIndex: 'deadlineTime', width: 180 },
  { title: '响应时间', dataIndex: 'respondTime', width: 180 },
  { title: '原因', dataIndex: 'reason', width: 160 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 140 },
];

// ---------- pending list ----------
const rows = ref<NailOrderAssignment[]>([]);
const loading = ref(false);
const failed = ref(false);

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await assignmentAdminApi.pending();
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

// ---------- dispatch / redispatch ----------
// 订单 ID / 美甲师 ID 为 19 位雪花 ID，保持字符串传输避免 JS Number 精度丢失。
const dispatchOrderId = ref('');
const dispatchArtisanId = ref('');
const dispatching = ref(false);

async function dispatch() {
  const orderId = dispatchOrderId.value.trim();
  const artisanId = dispatchArtisanId.value.trim();
  if (!orderId) {
    message.warning('请输入订单 ID');
    return;
  }
  if (!artisanId) {
    message.warning('请输入美甲师 ID');
    return;
  }
  dispatching.value = true;
  try {
    await runIdempotent(
      `assignment-dispatch-${orderId}-${artisanId}`,
      (requestId) =>
        assignmentAdminApi.dispatch(
          {
            orderId,
            artisanId,
          },
          requestId,
        ),
    );
    message.success('派单已发起');
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    dispatching.value = false;
  }
}

// ---------- respond (artisan accept / reject) ----------
const respondingId = ref<number | string>();
const rejectOpen = ref(false);
const rejectReason = ref('');
const rejecting = ref(false);
let pendingReject: NailOrderAssignment | undefined;

async function accept(record: NailOrderAssignment) {
  respondingId.value = record.id;
  try {
    await runIdempotent(`assignment-accept-${record.id}`, (requestId) =>
      assignmentAdminApi.accept(record.id, requestId),
    );
    message.success('已接单');
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    respondingId.value = undefined;
  }
}

function openReject(record: NailOrderAssignment) {
  pendingReject = record;
  rejectReason.value = '';
  rejectOpen.value = true;
}

async function confirmReject() {
  if (!pendingReject) return;
  const reason = rejectReason.value.trim();
  if (!reason) {
    message.warning('请填写拒单原因');
    return;
  }
  rejecting.value = true;
  try {
    await runIdempotent(`assignment-reject-${pendingReject.id}`, (requestId) =>
      assignmentAdminApi.reject(pendingReject!.id, reason, requestId),
    );
    message.success('已拒单，派单将回到运营侧改派');
    rejectOpen.value = false;
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    rejecting.value = false;
  }
}

// ---------- order history ----------
const lookupOrderId = ref('');
const history = ref<NailOrderAssignment[]>([]);
const historyLoading = ref(false);
const historyFailed = ref(false);

const historyColumns: TableColumnsType<NailOrderAssignment> = [
  { title: '派单 ID', dataIndex: 'id', width: 110 },
  { title: '美甲师 ID', dataIndex: 'artisanId', width: 110 },
  { title: '轮次', dataIndex: 'attempt', width: 70 },
  { title: '状态', key: 'status', width: 120 },
  { title: '响应时间', dataIndex: 'respondTime', width: 180 },
  { title: '原因', dataIndex: 'reason', width: 160 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

async function loadHistory() {
  const orderId = lookupOrderId.value.trim();
  if (!orderId) {
    message.warning('请输入订单 ID');
    return;
  }
  historyLoading.value = true;
  historyFailed.value = false;
  try {
    history.value = await assignmentAdminApi.byOrder(orderId);
  } catch {
    historyFailed.value = true;
  } finally {
    historyLoading.value = false;
  }
}

function fillDispatch(record: NailOrderAssignment) {
  dispatchOrderId.value = String(record.orderId);
  message.info('已填入订单 ID，请选择新的美甲师完成改派');
}

onMounted(() => {
  void load();
});
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="派单中心"
        description="查看待响应派单并接单/拒单，指派或改派美甲师，并查询订单的派单记录。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>

      <NailDetailSection title="指派 / 改派">
        <AForm layout="inline">
          <AFormItem label="订单 ID">
            <Input
              v-model:value="dispatchOrderId"
              allow-clear
              class="w-52"
              placeholder="输入订单 ID"
            />
          </AFormItem>
          <AFormItem label="美甲师 ID">
            <Input
              v-model:value="dispatchArtisanId"
              allow-clear
              class="w-52"
              placeholder="输入美甲师 ID"
            />
          </AFormItem>
          <AFormItem>
            <Button type="primary" :loading="dispatching" @click="dispatch">
              发起派单
            </Button>
          </AFormItem>
        </AForm>
      </NailDetailSection>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="待派单列表读取失败，请重试。"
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
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as NailOrderAssignment).status)">
              {{ statusLabel((record as NailOrderAssignment).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space v-if="(record as NailOrderAssignment).status === 'OFFERED'">
              <Button
                type="link"
                size="small"
                :loading="respondingId === (record as NailOrderAssignment).id"
                @click="accept(record as NailOrderAssignment)"
              >
                接单
              </Button>
              <Button
                type="link"
                size="small"
                danger
                :disabled="respondingId === (record as NailOrderAssignment).id"
                @click="openReject(record as NailOrderAssignment)"
              >
                拒单
              </Button>
            </Space>
          </template>
        </template>
      </Table>

      <NailDetailSection title="订单派单记录">
        <AForm class="mb-4" layout="inline">
          <AFormItem label="订单 ID">
            <Input
              v-model:value="lookupOrderId"
              allow-clear
              class="w-52"
              placeholder="输入订单 ID"
              @press-enter="loadHistory"
            />
          </AFormItem>
          <AFormItem>
            <Button :loading="historyLoading" @click="loadHistory">查询</Button>
          </AFormItem>
        </AForm>
        <Alert
          v-if="historyFailed"
          type="error"
          show-icon
          message="派单记录读取失败，请重试。"
        />
        <Table
          :columns="historyColumns"
          :data-source="history"
          :loading="historyLoading"
          row-key="id"
          :pagination="false"
          :scroll="{ x: 960 }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'status'">
              <Tag :color="statusColor((record as NailOrderAssignment).status)">
                {{ statusLabel((record as NailOrderAssignment).status) }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'action'">
              <Button
                type="link"
                size="small"
                @click="fillDispatch(record as NailOrderAssignment)"
              >
                改派
              </Button>
            </template>
          </template>
        </Table>
      </NailDetailSection>
    </div>

    <Modal
      v-model:open="rejectOpen"
      title="拒绝派单"
      ok-text="确认拒单"
      cancel-text="取消"
      :confirm-loading="rejecting"
      @ok="confirmReject"
    >
      <p class="mb-3 text-sm text-gray-500">
        拒单原因会写入派单事件留痕并展示给运营，请说明具体原因。
      </p>
      <Textarea
        v-model:value="rejectReason"
        :rows="3"
        :maxlength="200"
        show-count
        placeholder="例如：当前产能已满，无法在响应截止时间前完成"
      />
    </Modal>
  </Page>
</template>
