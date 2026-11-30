<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type { TableColumnsType } from 'ant-design-vue';

import type { TouchTask } from '#/api/nail';

import { ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  CloseCircleOutlined,
  RedoOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  InputNumber as AInputNumber,
  Modal as AModal,
  Select as ASelect,
  Space as ASpace,
  Table as ATable,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import { statusLabel } from '../_shared/format';
import { nailOptionLabel, touchTaskTypeOptions } from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const columns: TableColumnsType<TouchTask> = [
  { title: '任务 ID', dataIndex: 'id', width: 120 },
  { title: '客户 ID', dataIndex: 'customerId', width: 120 },
  { title: '渠道', dataIndex: 'channelCode', width: 110 },
  { title: '触达类型', dataIndex: 'taskType', width: 160 },
  { title: '计划时间', dataIndex: 'scheduledTime', width: 180 },
  { title: '状态', dataIndex: 'status', width: 110 },
  { title: '尝试次数', key: 'attempts', width: 110 },
  { title: '失败原因', dataIndex: 'failureReason' },
  { title: '操作', key: 'action', fixed: 'right', width: 150 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.touchList, {
    customerId: undefined as number | string | undefined,
    scheduledFrom: undefined as string | undefined,
    scheduledTo: undefined as string | undefined,
    status: undefined as string | undefined,
    taskType: undefined as string | undefined,
  });

const cancelOpen = ref(false);
const cancelReason = ref('');
const current = ref<TouchTask>();
const acting = ref(false);
const touchStatusOptions = [
  'PENDING',
  'PROCESSING',
  'RETRY_WAIT',
  'DELIVERED',
  'FAILED',
  'CANCELLED',
].map((value) => ({ label: statusLabel(value), value }));

async function retry(record: TouchTask) {
  acting.value = true;
  try {
    await runIdempotent(`touch:retry:${record.id}`, (requestId) =>
      nailApi.touchRetry(record.id, requestId),
    );
    await load();
  } finally {
    acting.value = false;
  }
}

function openCancel(record: TouchTask) {
  current.value = record;
  cancelReason.value = '';
  cancelOpen.value = true;
}

async function cancel() {
  if (!current.value) return;
  if (!cancelReason.value.trim()) {
    message.warning('请填写取消原因');
    return;
  }
  acting.value = true;
  try {
    await runIdempotent(`touch:cancel:${current.value.id}`, (requestId) =>
      nailApi.touchCancel(
        current.value!.id,
        cancelReason.value.trim(),
        requestId,
      ),
    );
    cancelOpen.value = false;
    await load();
  } finally {
    acting.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="客户触达"
        description="跟踪预约提醒和补甲召回，集中处理发送失败。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
        </template>
      </NailPageHeader>
      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="客户 ID">
          <AInputNumber v-model:value="query.customerId" string-mode :min="1" />
        </AFormItem>
        <AFormItem label="类型">
          <ASelect
            v-model:value="query.taskType"
            allow-clear
            placeholder="全部"
            style="width: 170px"
            :options="touchTaskTypeOptions"
          />
        </AFormItem>
        <AFormItem label="状态">
          <ASelect
            v-model:value="query.status"
            allow-clear
            placeholder="全部"
            style="width: 130px"
            :options="touchStatusOptions"
          />
        </AFormItem>
      </NailFilterBar>
      <ATable
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="pagination"
        row-key="id"
        :scroll="{ x: 1180 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template
            v-if="
              column.dataIndex === 'taskType' ||
              column.dataIndex === 'channelCode'
            "
          >
            {{ nailOptionLabel(record[column.dataIndex]) }}
          </template>
          <template v-else-if="column.dataIndex === 'status'">
            <StatusTag :status="record.status" />
          </template>
          <template v-else-if="column.key === 'attempts'">
            {{ record.attemptCount }} / {{ record.maxAttempts }}
          </template>
          <template v-else-if="column.key === 'action'">
            <ASpace :size="4">
              <AButton
                v-if="record.status === 'FAILED'"
                size="small"
                type="link"
                :loading="acting"
                v-access:code="['nail:touch-task:retry']"
                @click="retry(record as TouchTask)"
              >
                <template #icon><RedoOutlined /></template>重试
              </AButton>
              <AButton
                v-if="['PENDING', 'RETRY_WAIT'].includes(record.status)"
                danger
                size="small"
                type="link"
                v-access:code="['nail:touch-task:cancel']"
                @click="openCancel(record as TouchTask)"
              >
                <template #icon><CloseCircleOutlined /></template>取消
              </AButton>
            </ASpace>
          </template>
        </template>
      </ATable>
    </div>
    <AModal
      v-model:open="cancelOpen"
      :confirm-loading="acting"
      title="取消触达任务"
      @ok="cancel"
    >
      <AForm layout="vertical">
        <AFormItem label="取消原因" required>
          <ATextarea v-model:value="cancelReason" :maxlength="500" :rows="4" />
        </AFormItem>
      </AForm>
    </AModal>
  </Page>
</template>
