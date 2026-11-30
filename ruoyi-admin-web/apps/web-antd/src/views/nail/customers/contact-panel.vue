<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  NailContact,
  NailContactOperation,
  NailCustomer,
} from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import {
  AuditOutlined,
  DisconnectOutlined,
  EditOutlined,
  LinkOutlined,
  ReloadOutlined,
  RollbackOutlined,
} from '@ant-design/icons-vue';
import {
  Avatar as AAvatar,
  Button as AButton,
  Descriptions as ADescriptions,
  DescriptionsItem as ADescriptionsItem,
  Drawer as ADrawer,
  Form as AForm,
  FormItem as AFormItem,
  Input as AInput,
  Modal as AModal,
  Select as ASelect,
  Space as ASpace,
  Table as ATable,
  Tag as ATag,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { statusLabel } from '../_shared/format';
import { sameId } from '../_shared/ids';
import { channelOptions, nailOptionLabel } from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { useLatestRequest } from '../_shared/use-latest-request';
import { usePagedList } from '../_shared/use-paged-list';
import StatusTag from '../components/status-tag.vue';

type ActionType = 'merge' | 'rollback' | 'status' | 'unbind';

const columns: TableColumnsType<NailContact> = [
  { title: '联系人', key: 'contact', width: 248 },
  { title: '来源渠道', dataIndex: 'channelCode', width: 112 },
  { title: '手机号', dataIndex: 'phoneMasked', width: 144 },
  { title: '分类', dataIndex: 'status', width: 112 },
  { title: '客户绑定', key: 'binding', width: 210 },
  { title: '最近更新', dataIndex: 'updateTime', width: 170 },
  { title: '操作', key: 'action', fixed: 'right', width: 92 },
];

const operationColumns: TableColumnsType<NailContactOperation> = [
  { title: '操作', dataIndex: 'operation', width: 118 },
  { title: '变更', key: 'change', width: 170 },
  { title: '依据', dataIndex: 'reason' },
  { title: '操作人', dataIndex: 'operatorId', width: 100 },
  { title: '时间', dataIndex: 'createTime', width: 156 },
  { title: '', key: 'action', fixed: 'right', width: 68 },
];

const contactStatusOptions = [
  { label: '普通联系人', value: 'CONTACT' },
  { label: '潜在线索', value: 'LEAD' },
  { label: '客户', value: 'CUSTOMER' },
  { label: '供应商', value: 'SUPPLIER' },
  { label: '内部人员', value: 'INTERNAL' },
  { label: '已屏蔽', value: 'BLOCKED' },
];

const transitions: Record<string, string[]> = {
  BLOCKED: ['CONTACT'],
  CONTACT: ['LEAD', 'SUPPLIER', 'INTERNAL', 'BLOCKED'],
  CUSTOMER: ['LEAD', 'BLOCKED'],
  INTERNAL: ['CONTACT'],
  LEAD: ['CONTACT', 'CUSTOMER', 'SUPPLIER', 'INTERNAL', 'BLOCKED'],
  SUPPLIER: ['CONTACT'],
};

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.contactList, {
    channelCode: '',
    keyword: '',
    status: undefined as string | undefined,
  });

const detailOpen = ref(false);
const detailLoading = ref(false);
const current = ref<NailContact>();
const operations = ref<NailContactOperation[]>([]);

const actionOpen = ref(false);
const actionSaving = ref(false);
const actionType = ref<ActionType>('status');
const selectedOperation = ref<NailContactOperation>();
const actionForm = reactive<{
  customerId?: number;
  reason: string;
  status?: string;
}>({
  customerId: undefined,
  reason: '',
  status: undefined,
});

const customerLoading = ref(false);
const customerOptions = ref<{ label: string; value: number }[]>([]);

const transitionOptions = computed(() => {
  const allowed = transitions[current.value?.status ?? ''] ?? [];
  return contactStatusOptions.filter((option) =>
    allowed.includes(option.value),
  );
});

const actionTitle = computed(() => {
  const titles: Record<ActionType, string> = {
    merge: '关联客户档案',
    rollback: '回滚治理操作',
    status: '变更联系人分类',
    unbind: '解除客户绑定',
  };
  return titles[actionType.value];
});

function formatTime(value?: string) {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '-';
}

function operationLabel(operation: string) {
  const labels: Record<string, string> = {
    MERGE_IDENTITY: '关联身份',
    ROLLBACK: '回滚',
    STATUS_CHANGE: '分类变更',
    UNBIND_IDENTITY: '解除绑定',
  };
  return labels[operation] ?? operation;
}

function operationChange(record: NailContactOperation) {
  if (record.operation === 'STATUS_CHANGE') {
    return `${statusLabel(record.fromStatus)} → ${statusLabel(record.toStatus)}`;
  }
  if (record.operation === 'MERGE_IDENTITY') {
    return `关联客户 ${record.targetCustomerId ?? '-'}`;
  }
  if (record.operation === 'UNBIND_IDENTITY') {
    return `解除客户 ${record.sourceCustomerId ?? '-'}`;
  }
  return `回滚操作 ${record.rollbackOfId ?? '-'}`;
}

function canRollback(record: NailContactOperation) {
  return record.operation !== 'ROLLBACK' && !record.rolledBackById;
}

const beginDetailRequest = useLatestRequest();
const beginCustomerRequest = useLatestRequest();
async function refreshDetail(contactId: number) {
  const isCurrent = beginDetailRequest();
  detailLoading.value = true;
  try {
    const [detail, audit] = await Promise.all([
      nailApi.contactGet(contactId),
      nailApi.contactOperations(contactId),
    ]);
    if (isCurrent()) {
      current.value = detail;
      operations.value = audit;
    }
  } catch {
    // The global interceptor reports request failures.
  } finally {
    if (isCurrent()) detailLoading.value = false;
  }
}

function showDetail(record: NailContact) {
  current.value = record;
  operations.value = [];
  detailOpen.value = true;
  void refreshDetail(record.id);
}

async function loadCustomerOptions(keyword = '') {
  const isCurrent = beginCustomerRequest();
  customerLoading.value = true;
  try {
    const result = await nailApi.customerList({
      name: keyword.trim() || undefined,
      pageNum: 1,
      pageSize: 100,
      status: 'ACTIVE',
    });
    if (!isCurrent()) return;
    customerOptions.value = result.rows.map((customer: NailCustomer) => ({
      label: `${customer.name} · ${customer.phoneMasked || customer.id}`,
      value: customer.id,
    }));
  } catch {
    if (isCurrent()) customerOptions.value = [];
  } finally {
    if (isCurrent()) customerLoading.value = false;
  }
}

function openAction(
  type: ActionType,
  contact: NailContact,
  operation?: NailContactOperation,
) {
  beginDetailRequest();
  detailLoading.value = false;
  current.value = contact;
  actionType.value = type;
  selectedOperation.value = operation;
  Object.assign(actionForm, {
    customerId: undefined,
    reason: '',
    status: undefined,
  });
  actionOpen.value = true;
  if (type === 'merge') void loadCustomerOptions();
}

async function saveAction() {
  const contact = current.value;
  const reason = actionForm.reason.trim();
  if (!contact || !reason) {
    message.warning('请填写操作依据');
    return;
  }
  if (actionType.value === 'status' && !actionForm.status) {
    message.warning('请选择新的联系人分类');
    return;
  }
  if (actionType.value === 'merge' && !actionForm.customerId) {
    message.warning('请选择要关联的客户档案');
    return;
  }
  if (actionType.value === 'rollback' && !selectedOperation.value) return;

  actionSaving.value = true;
  try {
    const key = [
      'contact',
      contact.id,
      actionType.value,
      selectedOperation.value?.id ?? actionForm.status ?? actionForm.customerId,
      reason,
    ].join(':');
    await runIdempotent(key, (requestId) => {
      switch (actionType.value) {
        case 'merge': {
          return nailApi.contactMerge(
            contact.id,
            { customerId: actionForm.customerId!, reason },
            requestId,
          );
        }
        case 'rollback': {
          return nailApi.contactRollback(
            contact.id,
            selectedOperation.value!.id,
            reason,
            requestId,
          );
        }
        case 'status': {
          return nailApi.contactChangeStatus(
            contact.id,
            { reason, status: actionForm.status! },
            requestId,
          );
        }
        case 'unbind': {
          return nailApi.contactUnbind(contact.id, reason, requestId);
        }
      }
    });
    actionOpen.value = false;
    await load();
    if (detailOpen.value && sameId(current.value?.id, contact.id))
      await refreshDetail(contact.id);
  } finally {
    actionSaving.value = false;
  }
}
</script>

<template>
  <div class="contact-panel">
    <div class="panel-heading">
      <div>
        <h2>渠道联系人</h2>
        <p>识别来源身份，治理客户关联，并保留可回滚的操作记录。</p>
      </div>
      <ATooltip title="刷新联系人">
        <AButton :loading="loading" aria-label="刷新联系人" @click="load">
          <template #icon><ReloadOutlined /></template>
        </AButton>
      </ATooltip>
    </div>

    <AForm layout="inline" :model="query" @finish="search">
      <AFormItem label="联系人">
        <AInput
          v-model:value="query.keyword"
          allow-clear
          placeholder="昵称、外部 ID 或手机号"
          style="width: 224px"
        />
      </AFormItem>
      <AFormItem label="来源渠道">
        <ASelect
          v-model:value="query.channelCode"
          allow-clear
          placeholder="全部渠道"
          style="width: 136px"
          :options="channelOptions"
        />
      </AFormItem>
      <AFormItem label="联系人分类">
        <ASelect
          v-model:value="query.status"
          allow-clear
          placeholder="全部分类"
          style="width: 144px"
          :options="contactStatusOptions"
        />
      </AFormItem>
      <AFormItem>
        <ASpace>
          <AButton type="primary" html-type="submit">查询</AButton>
          <AButton @click="reset">重置</AButton>
        </ASpace>
      </AFormItem>
    </AForm>

    <ATable
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      :pagination="pagination"
      row-key="id"
      :scroll="{ x: 1088 }"
      @change="changePage"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'contact'">
          <div class="contact-identity">
            <AAvatar :src="record.avatarUrl || undefined">
              {{ record.nickname?.slice(0, 1) || '?' }}
            </AAvatar>
            <div>
              <strong>{{ record.nickname || '未设置昵称' }}</strong>
              <span>{{ record.externalUserId }}</span>
            </div>
          </div>
        </template>
        <template v-else-if="column.dataIndex === 'channelCode'">
          <ATag :bordered="false">
            {{ nailOptionLabel(record.channelCode) }}
          </ATag>
        </template>
        <template v-else-if="column.dataIndex === 'phoneMasked'">
          {{ record.phoneMasked || '-' }}
        </template>
        <template v-else-if="column.dataIndex === 'status'">
          <StatusTag :status="record.status" />
        </template>
        <template v-else-if="column.key === 'binding'">
          <div v-if="record.customerId" class="binding-cell">
            <strong>{{
              record.customerName || `客户 ${record.customerId}`
            }}</strong>
            <span>ID {{ record.customerId }}</span>
          </div>
          <span v-else class="text-muted">未关联客户</span>
        </template>
        <template v-else-if="column.dataIndex === 'updateTime'">
          <span class="table-time">{{ formatTime(record.updateTime) }}</span>
        </template>
        <template v-else-if="column.key === 'action'">
          <AButton
            size="small"
            type="link"
            v-access:code="['nail:contact:query']"
            @click="showDetail(record as NailContact)"
          >
            <template #icon><AuditOutlined /></template>
            治理
          </AButton>
        </template>
      </template>
    </ATable>
  </div>

  <ADrawer
    v-model:open="detailOpen"
    :loading="detailLoading"
    title="联系人治理详情"
    width="min(840px, 96vw)"
  >
    <template v-if="current">
      <div class="detail-actions">
        <AButton
          v-if="transitionOptions.length > 0"
          v-access:code="['nail:contact:manage']"
          @click="openAction('status', current)"
        >
          <template #icon><EditOutlined /></template>
          变更分类
        </AButton>
        <AButton
          v-if="
            ['CUSTOMER', 'LEAD'].includes(current.status) && !current.customerId
          "
          v-access:code="['nail:contact:manage']"
          @click="openAction('merge', current)"
        >
          <template #icon><LinkOutlined /></template>
          关联客户
        </AButton>
        <AButton
          v-if="current.customerId"
          danger
          v-access:code="['nail:contact:manage']"
          @click="openAction('unbind', current)"
        >
          <template #icon><DisconnectOutlined /></template>
          解除绑定
        </AButton>
      </div>

      <ADescriptions bordered :column="2" size="small">
        <ADescriptionsItem label="联系人 ID">
          {{ current.id }}
        </ADescriptionsItem>
        <ADescriptionsItem label="联系人分类">
          <StatusTag :status="current.status" />
        </ADescriptionsItem>
        <ADescriptionsItem label="昵称">
          {{ current.nickname || '-' }}
        </ADescriptionsItem>
        <ADescriptionsItem label="脱敏手机号">
          {{ current.phoneMasked || '-' }}
        </ADescriptionsItem>
        <ADescriptionsItem label="渠道">
          {{ nailOptionLabel(current.channelCode) }}
        </ADescriptionsItem>
        <ADescriptionsItem label="外部身份 ID">
          {{ current.externalUserId }}
        </ADescriptionsItem>
        <ADescriptionsItem label="跨渠道 Union ID">
          {{ current.unionId || '-' }}
        </ADescriptionsItem>
        <ADescriptionsItem label="绑定状态">
          <StatusTag :status="current.bindingStatus" />
        </ADescriptionsItem>
        <ADescriptionsItem label="关联客户">
          {{ current.customerName || '-' }}
          <span v-if="current.customerId">（{{ current.customerId }}）</span>
        </ADescriptionsItem>
        <ADescriptionsItem label="首次记录">
          {{ formatTime(current.createTime) }}
        </ADescriptionsItem>
        <ADescriptionsItem label="最近更新" :span="2">
          {{ formatTime(current.updateTime) }}
        </ADescriptionsItem>
      </ADescriptions>

      <section class="audit-section">
        <div class="audit-heading">
          <h3>治理审计</h3>
          <span>最近 {{ operations.length }} 条</span>
        </div>
        <ATable
          :columns="operationColumns"
          :data-source="operations"
          :pagination="false"
          row-key="id"
          size="small"
          :scroll="{ x: 790 }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.dataIndex === 'operation'">
              <ATag :bordered="false">
                {{ operationLabel(record.operation) }}
              </ATag>
            </template>
            <template v-else-if="column.key === 'change'">
              {{ operationChange(record as NailContactOperation) }}
            </template>
            <template v-else-if="column.dataIndex === 'operatorId'">
              {{ record.operatorId || '系统' }}
            </template>
            <template v-else-if="column.dataIndex === 'createTime'">
              <span class="table-time">{{
                formatTime(record.createTime)
              }}</span>
            </template>
            <template v-else-if="column.key === 'action'">
              <ATooltip
                v-if="canRollback(record as NailContactOperation)"
                title="回滚此操作"
              >
                <AButton
                  size="small"
                  type="text"
                  aria-label="回滚此操作"
                  v-access:code="['nail:contact:rollback']"
                  @click="
                    openAction(
                      'rollback',
                      current as NailContact,
                      record as NailContactOperation,
                    )
                  "
                >
                  <template #icon><RollbackOutlined /></template>
                </AButton>
              </ATooltip>
              <ATag v-else-if="record.rolledBackById" color="default">
                已回滚
              </ATag>
            </template>
          </template>
        </ATable>
      </section>
    </template>
  </ADrawer>

  <AModal
    v-model:open="actionOpen"
    :confirm-loading="actionSaving"
    :title="actionTitle"
    @ok="saveAction"
  >
    <AForm layout="vertical" :model="actionForm">
      <AFormItem v-if="actionType === 'status'" label="新分类" required>
        <ASelect
          v-model:value="actionForm.status"
          placeholder="请选择联系人分类"
          :options="transitionOptions"
        />
      </AFormItem>
      <AFormItem v-if="actionType === 'merge'" label="客户档案" required>
        <ASelect
          v-model:value="actionForm.customerId"
          :filter-option="false"
          :loading="customerLoading"
          placeholder="输入客户称呼或手机号搜索"
          show-search
          :options="customerOptions"
          @search="loadCustomerOptions"
        />
      </AFormItem>
      <AFormItem v-if="actionType === 'rollback'" label="回滚对象">
        <AInput
          :value="
            selectedOperation
              ? `${operationLabel(selectedOperation.operation)} · ${operationChange(selectedOperation)}`
              : '-'
          "
          disabled
        />
      </AFormItem>
      <AFormItem label="操作依据" required>
        <ATextarea
          v-model:value="actionForm.reason"
          :maxlength="500"
          :rows="4"
          placeholder="填写核验过程、客户确认或内部处理依据"
          show-count
        />
      </AFormItem>
    </AForm>
  </AModal>
</template>

<style scoped>
.contact-panel {
  display: grid;
  gap: 16px;
  padding-top: 4px;
}

.panel-heading,
.detail-actions,
.audit-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

h2,
h3,
p {
  margin: 0;
}

h2 {
  font-size: 16px;
  font-weight: 650;
}

.panel-heading p,
.audit-heading span {
  margin-top: 3px;
  color: var(--nail-text-muted);
  font-size: 12px;
}

.contact-identity {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 10px;
}

.contact-identity > div,
.binding-cell {
  display: grid;
  min-width: 0;
  gap: 2px;
}

.contact-identity strong,
.binding-cell strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.contact-identity span,
.binding-cell span,
.text-muted {
  overflow: hidden;
  color: var(--nail-text-muted);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.table-time {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.detail-actions {
  justify-content: flex-start;
  margin-bottom: 16px;
}

.audit-section {
  margin-top: 24px;
}

.audit-heading {
  align-items: baseline;
  margin-bottom: 10px;
}

h3 {
  font-size: 15px;
  font-weight: 650;
}

@media (max-width: 640px) {
  .panel-heading {
    align-items: stretch;
  }

  .detail-actions {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
