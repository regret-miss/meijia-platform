<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { CustomerPreference, CustomerPreferenceInput } from '#/api/nail';

import { computed, reactive, ref, watch } from 'vue';

import { PlusOutlined, StopOutlined } from '@ant-design/icons-vue';
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  Input as AInput,
  Modal as AModal,
  Select as ASelect,
  Table as ATable,
  Tag as ATag,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { runIdempotent } from '../_shared/request-ids';
import { useLatestRequest } from '../_shared/use-latest-request';
import NailDetailSection from '../components/detail-section.vue';
import StatusTag from '../components/status-tag.vue';

const props = defineProps<{ customerId: number }>();

const preferenceKeyOptions = [
  { label: '风格偏好', value: 'STYLE_FAMILY' },
  { label: '色系偏好', value: 'COLOR_FAMILY' },
  { label: '甲型偏好', value: 'NAIL_SHAPE' },
  { label: '质感偏好', value: 'FINISH' },
  { label: '避免工艺', value: 'AVOID_CRAFT' },
  { label: '其他明确偏好', value: 'OTHER' },
];

const sourceTypeOptions = [
  { label: '客户明确表达', value: 'CUSTOMER_EXPLICIT' },
  { label: '店员人工录入', value: 'STAFF_ENTERED' },
];

const channelOptions = [
  { label: '企业微信', value: 'WECom' },
  { label: '微信', value: 'WECHAT' },
  { label: '电话', value: 'PHONE' },
  { label: '到店沟通', value: 'IN_STORE' },
  { label: '其他渠道', value: 'OTHER' },
];

const columns: TableColumnsType<CustomerPreference> = [
  { title: 'ID', dataIndex: 'id', width: 84 },
  { title: '偏好类型', dataIndex: 'preferenceKey', width: 136 },
  { title: '已确认内容', dataIndex: 'preferenceValue', width: 220 },
  { title: '来源凭据', key: 'source', width: 190 },
  { title: '状态', dataIndex: 'status', width: 92 },
  { title: '确认记录', key: 'confirmed', width: 164 },
  { title: '撤销记录', key: 'revoked', width: 210 },
  { title: '操作', key: 'action', fixed: 'right', width: 72 },
];

const rows = ref<CustomerPreference[]>([]);
const loading = ref(false);
const createOpen = ref(false);
const revokeOpen = ref(false);
const saving = ref(false);
const selected = ref<CustomerPreference>();
const createForm = reactive<CustomerPreferenceInput>({
  preferenceKey: 'STYLE_FAMILY',
  preferenceValue: '',
  sourceType: 'CUSTOMER_EXPLICIT',
  sourceChannel: undefined,
  sourceReference: '',
});
const revokeForm = reactive({ reason: '' });

const activeCount = computed(
  () => rows.value.filter((item) => item.status === 'CONFIRMED').length,
);

function formatTime(value?: string) {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '-';
}

function preferenceLabel(value: string) {
  return (
    preferenceKeyOptions.find((option) => option.value === value)?.label ??
    value
  );
}

function sourceLabel(value: string) {
  return (
    sourceTypeOptions.find((option) => option.value === value)?.label ?? value
  );
}

function channelLabel(value?: string) {
  if (!value) return '-';
  return (
    channelOptions.find((option) => option.value === value)?.label ?? value
  );
}

const beginRequest = useLatestRequest();
async function load() {
  const isCurrent = beginRequest();
  loading.value = true;
  rows.value = [];
  try {
    const result = await nailApi.customerPreferences(props.customerId);
    if (isCurrent()) rows.value = result;
  } catch {
    // The request interceptor reports the error.
  } finally {
    if (isCurrent()) loading.value = false;
  }
}

function openCreate() {
  Object.assign(createForm, {
    preferenceKey: 'STYLE_FAMILY',
    preferenceValue: '',
    sourceType: 'CUSTOMER_EXPLICIT',
    sourceChannel: undefined,
    sourceReference: '',
  });
  createOpen.value = true;
}

async function createPreference() {
  const data = {
    ...createForm,
    preferenceValue: createForm.preferenceValue.trim(),
    sourceReference: createForm.sourceReference?.trim() || undefined,
  };
  if (!data.preferenceValue) {
    message.warning('请填写客户已确认的偏好内容');
    return;
  }
  if (
    data.sourceType === 'CUSTOMER_EXPLICIT' &&
    (!data.sourceChannel || !data.sourceReference)
  ) {
    message.warning('客户明确表达的偏好必须填写来源渠道和来源凭据');
    return;
  }

  saving.value = true;
  try {
    await runIdempotent(
      [
        'customer-preference:create',
        props.customerId,
        data.preferenceKey,
        data.preferenceValue,
        data.sourceType,
        data.sourceChannel,
        data.sourceReference,
      ].join(':'),
      (requestId) =>
        nailApi.customerPreferenceCreate(props.customerId, data, requestId),
    );
    createOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

function openRevoke(record: CustomerPreference) {
  selected.value = record;
  revokeForm.reason = '';
  revokeOpen.value = true;
}

async function revokePreference() {
  const record = selected.value;
  const reason = revokeForm.reason.trim();
  if (!record || !reason) {
    message.warning('请填写撤销原因');
    return;
  }

  saving.value = true;
  try {
    await runIdempotent(
      `customer-preference:revoke:${props.customerId}:${record.id}:${reason}`,
      (requestId) =>
        nailApi.customerPreferenceRevoke(
          props.customerId,
          record.id,
          reason,
          requestId,
        ),
    );
    revokeOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

watch(
  () => props.customerId,
  () => {
    createOpen.value = false;
    revokeOpen.value = false;
    selected.value = undefined;
    void load();
  },
  { immediate: true },
);
</script>

<template>
  <NailDetailSection title="显式偏好">
    <template #extra>
      <span class="preference-count">
        已确认 {{ activeCount }} 条·历史 {{ rows.length }} 条
      </span>
      <AButton
        type="primary"
        v-access:code="['nail:customer:preference:manage']"
        @click="openCreate"
      >
        <template #icon><PlusOutlined /></template>
        登记偏好
      </AButton>
    </template>

    <ATable
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="false"
      row-key="id"
      size="small"
      :scroll="{ x: 1168 }"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.dataIndex === 'id'">
          <span class="record-id">{{ record.id }}</span>
        </template>
        <template v-else-if="column.dataIndex === 'preferenceKey'">
          <div class="stacked-cell">
            <strong>{{ preferenceLabel(record.preferenceKey) }}</strong>
            <span>{{ record.preferenceKey }}</span>
          </div>
        </template>
        <template v-else-if="column.dataIndex === 'preferenceValue'">
          <span class="preference-value">{{ record.preferenceValue }}</span>
        </template>
        <template v-else-if="column.key === 'source'">
          <div class="stacked-cell">
            <strong>{{ sourceLabel(record.sourceType) }}</strong>
            <span>
              {{ channelLabel(record.sourceChannel) }}
              <template v-if="record.sourceReference">
                · {{ record.sourceReference }}
              </template>
            </span>
          </div>
        </template>
        <template v-else-if="column.dataIndex === 'status'">
          <StatusTag :status="record.status" />
        </template>
        <template v-else-if="column.key === 'confirmed'">
          <div class="stacked-cell numeric-cell">
            <strong>操作人 {{ record.confirmedBy || '系统' }}</strong>
            <span>{{ formatTime(record.confirmedTime) }}</span>
          </div>
        </template>
        <template v-else-if="column.key === 'revoked'">
          <div v-if="record.status === 'REVOKED'" class="stacked-cell">
            <strong>{{ record.revokeReason || '未填写原因' }}</strong>
            <span>
              操作人 {{ record.revokedBy || '系统' }} ·
              {{ formatTime(record.revokedTime) }}
            </span>
          </div>
          <ATag v-else :bordered="false">未撤销</ATag>
        </template>
        <template v-else-if="column.key === 'action'">
          <ATooltip v-if="record.status === 'CONFIRMED'" title="撤销该偏好">
            <AButton
              danger
              size="small"
              type="text"
              aria-label="撤销该偏好"
              v-access:code="['nail:customer:preference:manage']"
              @click="openRevoke(record as CustomerPreference)"
            >
              <template #icon><StopOutlined /></template>
            </AButton>
          </ATooltip>
        </template>
      </template>
    </ATable>
  </NailDetailSection>

  <AModal
    v-model:open="createOpen"
    :confirm-loading="saving"
    title="登记客户显式偏好"
    @ok="createPreference"
  >
    <AForm layout="vertical" :model="createForm">
      <AFormItem label="偏好类型" required>
        <ASelect
          v-model:value="createForm.preferenceKey"
          :options="preferenceKeyOptions"
        />
      </AFormItem>
      <AFormItem label="已确认内容" required>
        <ATextarea
          v-model:value="createForm.preferenceValue"
          :maxlength="500"
          :rows="3"
          placeholder="只记录客户明确确认或店员核实的内容"
          show-count
        />
      </AFormItem>
      <AFormItem label="来源类型" required>
        <ASelect
          v-model:value="createForm.sourceType"
          :options="sourceTypeOptions"
        />
      </AFormItem>
      <AFormItem
        v-if="createForm.sourceType === 'CUSTOMER_EXPLICIT'"
        label="来源渠道"
        required
      >
        <ASelect
          v-model:value="createForm.sourceChannel"
          placeholder="选择客户表达偏好的渠道"
          :options="channelOptions"
        />
      </AFormItem>
      <AFormItem
        :label="
          createForm.sourceType === 'CUSTOMER_EXPLICIT'
            ? '来源凭据'
            : '登记依据'
        "
        :required="createForm.sourceType === 'CUSTOMER_EXPLICIT'"
      >
        <AInput
          v-model:value="createForm.sourceReference"
          :maxlength="128"
          placeholder="例如：会话消息 ID、预约单号或现场确认记录"
        />
      </AFormItem>
    </AForm>
  </AModal>

  <AModal
    v-model:open="revokeOpen"
    :confirm-loading="saving"
    title="撤销客户偏好"
    @ok="revokePreference"
  >
    <AForm layout="vertical" :model="revokeForm">
      <AFormItem label="偏好内容">
        <AInput :value="selected?.preferenceValue" disabled />
      </AFormItem>
      <AFormItem label="撤销原因" required>
        <ATextarea
          v-model:value="revokeForm.reason"
          :maxlength="500"
          :rows="4"
          placeholder="填写客户更改偏好或原记录不再有效的依据"
          show-count
        />
      </AFormItem>
    </AForm>
  </AModal>
</template>

<style scoped>
.preference-count {
  color: var(--nail-text-muted);
  font-size: 12px;
}

.stacked-cell {
  display: grid;
  min-width: 0;
  gap: 2px;
}

.stacked-cell strong,
.stacked-cell span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stacked-cell span,
.record-id {
  color: var(--nail-text-muted);
  font-size: 12px;
}

.record-id,
.numeric-cell {
  font-variant-numeric: tabular-nums;
}

.preference-value {
  display: -webkit-box;
  overflow: hidden;
  line-height: 1.55;
  overflow-wrap: anywhere;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

@media (max-width: 640px) {
  .section-heading {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
