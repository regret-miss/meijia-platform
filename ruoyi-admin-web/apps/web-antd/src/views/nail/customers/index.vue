<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { NailCustomer } from '#/api/nail';

import { reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  EyeOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Descriptions as ADescriptions,
  DescriptionsItem as ADescriptionsItem,
  Drawer as ADrawer,
  Form as AForm,
  FormItem as AFormItem,
  Input as AInput,
  Modal as AModal,
  Select as ASelect,
  Table as ATable,
  TabPane as ATabPane,
  Tabs as ATabs,
  Tag as ATag,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { formatCent } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';
import ContactPanel from './contact-panel.vue';
import PreferencePanel from './preference-panel.vue';

const activeTab = ref('customers');

const columns: TableColumnsType<NailCustomer> = [
  { title: 'ID', dataIndex: 'id', width: 92 },
  { title: '客户', dataIndex: 'name', width: 160 },
  { title: '手机号', dataIndex: 'phoneMasked', width: 150 },
  { title: '到店次数', dataIndex: 'visitCount', width: 100 },
  { title: '累计消费', dataIndex: 'consumeTotalCent', width: 130 },
  { title: '最近到店', dataIndex: 'lastVisitTime', width: 170 },
  { title: '预计补甲', dataIndex: 'nextRefillDate', width: 170 },
  { title: '状态', dataIndex: 'status', width: 90 },
  { title: '最近更新', dataIndex: 'updateTime', width: 170 },
  { title: '操作', key: 'action', fixed: 'right', width: 90 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.customerList, {
    name: '',
    status: undefined as string | undefined,
  });

const createOpen = ref(false);
const saving = ref(false);
const form = reactive({ name: '', phoneMasked: '' });
const detailOpen = ref(false);
const current = ref<NailCustomer>();

function openCreate() {
  Object.assign(form, { name: '', phoneMasked: '' });
  createOpen.value = true;
}

async function createCustomer() {
  form.name = form.name.trim();
  form.phoneMasked = form.phoneMasked.trim();
  if (!form.name || !form.phoneMasked) {
    message.warning('请填写客户称呼和手机号');
    return;
  }
  saving.value = true;
  try {
    await runIdempotent(
      `customer:create:${form.name}:${form.phoneMasked}`,
      (requestId) => nailApi.customerCreate({ ...form }, requestId),
    );
    createOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

function showDetail(record: NailCustomer) {
  current.value = record;
  detailOpen.value = true;
}

function formatTime(value?: string) {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '-';
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="客户档案"
        description="统一管理客户经营档案、多渠道身份绑定与治理审计。"
      >
        <template #actions>
          <ATooltip v-if="activeTab === 'customers'" title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            v-if="activeTab === 'customers'"
            type="primary"
            v-access:code="['nail:customer:create']"
            @click="openCreate"
          >
            <template #icon><PlusOutlined /></template>
            人工建档
          </AButton>
        </template>
      </NailPageHeader>

      <ATabs v-model:active-key="activeTab">
        <ATabPane key="customers" tab="客户档案">
          <div class="nail-panel-stack">
            <NailFilterBar :model="query" @search="search" @reset="reset">
              <AFormItem label="客户称呼">
                <AInput v-model:value="query.name" allow-clear />
              </AFormItem>
              <AFormItem label="状态">
                <ASelect
                  v-model:value="query.status"
                  allow-clear
                  placeholder="全部"
                  style="width: 120px"
                  :options="[
                    { label: '启用', value: 'ACTIVE' },
                    { label: '停用', value: 'INACTIVE' },
                  ]"
                />
              </AFormItem>
            </NailFilterBar>

            <ATable
              :columns="columns"
              :data-source="rows"
              :loading="loading"
              :pagination="pagination"
              row-key="id"
              :scroll="{ x: 1330 }"
              @change="changePage"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.dataIndex === 'id'">
                  <ATooltip :title="`客户 ID：${record.id}`">
                    <span class="record-id">{{ record.id }}</span>
                  </ATooltip>
                </template>
                <template v-else-if="column.dataIndex === 'consumeTotalCent'">
                  {{ formatCent(record.consumeTotalCent) }}
                </template>
                <template
                  v-else-if="
                    column.dataIndex === 'lastVisitTime' ||
                    column.dataIndex === 'updateTime'
                  "
                >
                  <span class="table-time">{{
                    formatTime(
                      record[
                        column.dataIndex as 'lastVisitTime' | 'updateTime'
                      ],
                    )
                  }}</span>
                </template>
                <template v-else-if="column.dataIndex === 'status'">
                  <StatusTag :status="record.status" />
                  <ATag v-if="record.dormantFlag" color="orange">沉睡</ATag>
                </template>
                <template v-else-if="column.key === 'action'">
                  <AButton
                    size="small"
                    type="link"
                    v-access:code="['nail:customer:query']"
                    @click="showDetail(record as NailCustomer)"
                  >
                    <template #icon><EyeOutlined /></template>
                    查看
                  </AButton>
                </template>
              </template>
            </ATable>
          </div>
        </ATabPane>
        <ATabPane key="contacts" tab="渠道联系人">
          <ContactPanel />
        </ATabPane>
      </ATabs>
    </div>

    <AModal
      v-model:open="createOpen"
      :confirm-loading="saving"
      title="人工客户建档"
      @ok="createCustomer"
    >
      <AForm layout="vertical" :model="form">
        <AFormItem label="客户称呼" required>
          <AInput v-model:value="form.name" :maxlength="100" />
        </AFormItem>
        <AFormItem label="脱敏手机号">
          <AInput
            v-model:value="form.phoneMasked"
            :maxlength="64"
            placeholder="例如 138****0000"
          />
        </AFormItem>
      </AForm>
    </AModal>

    <ADrawer
      v-model:open="detailOpen"
      title="客户详情"
      width="min(960px, 96vw)"
    >
      <NailDetailSection v-if="current" title="客户概览">
        <ADescriptions bordered :column="1" size="small">
          <ADescriptionsItem label="客户 ID">
            {{ current.id }}
          </ADescriptionsItem>
          <ADescriptionsItem label="称呼">
            {{ current.name }}
          </ADescriptionsItem>
          <ADescriptionsItem label="手机号">
            {{ current.phoneMasked || '-' }}
          </ADescriptionsItem>
          <ADescriptionsItem label="到店次数">
            {{ current.visitCount }}
          </ADescriptionsItem>
          <ADescriptionsItem label="累计消费">
            {{ formatCent(current.consumeTotalCent) }}
          </ADescriptionsItem>
          <ADescriptionsItem label="最近到店">
            {{ current.lastVisitTime || '-' }}
          </ADescriptionsItem>
          <ADescriptionsItem label="预计补甲">
            {{ current.nextRefillDate || '-' }}
          </ADescriptionsItem>
          <ADescriptionsItem label="状态">
            <StatusTag :status="current.status" />
          </ADescriptionsItem>
          <ADescriptionsItem label="建档时间">
            {{ formatTime(current.createTime) }}
          </ADescriptionsItem>
          <ADescriptionsItem label="最近更新">
            {{ formatTime(current.updateTime) }}
          </ADescriptionsItem>
        </ADescriptions>
      </NailDetailSection>
      <PreferencePanel v-if="current" :customer-id="current.id" />
    </ADrawer>
  </Page>
</template>

<style scoped>
.record-id {
  display: block;
  overflow: hidden;
  color: var(--nail-text-muted);
  font-variant-numeric: tabular-nums;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.table-time {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
