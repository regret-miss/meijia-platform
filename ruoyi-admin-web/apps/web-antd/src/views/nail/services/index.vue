<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  NailService,
  NailServiceInput,
  NailServiceVariant,
  NailServiceVariantInput,
} from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  DeleteOutlined,
  EditOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  Input as AInput,
  InputNumber as AInputNumber,
  Modal as AModal,
  Segmented as ASegmented,
  Select as ASelect,
  Space as ASpace,
  Table as ATable,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import { formatCent } from '../_shared/format';
import { parseIdList } from '../_shared/ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const columns: TableColumnsType<NailService> = [
  { title: '服务编码', dataIndex: 'serviceCode', width: 150 },
  { title: '服务名称', dataIndex: 'name', width: 180 },
  { title: '说明', dataIndex: 'description' },
  { title: '价目', key: 'variantCount', width: 90 },
  { title: '状态', dataIndex: 'status', width: 90 },
  { title: '排序', dataIndex: 'sort', width: 80 },
  { title: '操作', key: 'action', fixed: 'right', width: 210 },
];

const variantColumns: TableColumnsType<NailServiceVariant> = [
  { title: '价目名称', dataIndex: 'name' },
  { title: '价格', dataIndex: 'priceCent', width: 120 },
  { title: '时长', dataIndex: 'durationMinute', width: 100 },
  { title: '可服务技师 ID', dataIndex: 'technicianIds' },
  { title: '状态', dataIndex: 'status', width: 90 },
  { title: '操作', key: 'action', width: 150 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.serviceList, {
    name: '',
    status: undefined as string | undefined,
  });

const serviceModalOpen = ref(false);
const serviceSaving = ref(false);
const editingServiceId = ref<number>();
const serviceForm = reactive<NailServiceInput>({
  description: '',
  name: '',
  serviceCode: '',
  sort: 0,
  status: '0',
});
const serviceModalTitle = computed(() =>
  editingServiceId.value ? '编辑服务' : '新增服务',
);

const variantModalOpen = ref(false);
const variantSaving = ref(false);
const parentServiceId = ref<number>();
const editingVariantId = ref<number>();
const technicianText = ref('');
const variantForm = reactive<NailServiceVariantInput>({
  durationMinute: 60,
  name: '',
  priceCent: 0,
  sort: 0,
  status: '0',
  technicianIds: [],
});

function openService(record?: NailService) {
  editingServiceId.value = record?.id;
  Object.assign(serviceForm, {
    description: record?.description ?? '',
    name: record?.name ?? '',
    serviceCode: record?.serviceCode ?? '',
    sort: record?.sort ?? 0,
    status: record?.status ?? '0',
  });
  serviceModalOpen.value = true;
}

async function saveService() {
  serviceForm.name = serviceForm.name.trim();
  serviceForm.serviceCode = serviceForm.serviceCode.trim();
  if (!serviceForm.name || !serviceForm.serviceCode) {
    message.warning('请填写服务编码和服务名称');
    return;
  }
  serviceSaving.value = true;
  try {
    await (editingServiceId.value
      ? nailApi.serviceUpdate(editingServiceId.value, { ...serviceForm })
      : nailApi.serviceCreate({ ...serviceForm }));
    serviceModalOpen.value = false;
    await load();
  } finally {
    serviceSaving.value = false;
  }
}

function removeService(record: NailService) {
  AModal.confirm({
    title: `删除服务“${record.name}”？`,
    content: '服务和价目将被软删除，已有预约记录不受影响。',
    okType: 'danger',
    onOk: async () => {
      await nailApi.serviceDelete([record.id]);
      await load();
    },
  });
}

function openVariant(service: NailService, variant?: NailServiceVariant) {
  parentServiceId.value = service.id;
  editingVariantId.value = variant?.id;
  Object.assign(variantForm, {
    durationMinute: variant?.durationMinute ?? 60,
    name: variant?.name ?? '',
    priceCent: variant?.priceCent ?? 0,
    sort: variant?.sort ?? 0,
    status: variant?.status ?? '0',
    technicianIds: variant?.technicianIds ?? [],
  });
  technicianText.value = (variant?.technicianIds ?? []).join(',');
  variantModalOpen.value = true;
}

async function saveVariant() {
  if (!parentServiceId.value) return;
  variantForm.name = variantForm.name.trim();
  if (!variantForm.name || variantForm.durationMinute < 5) {
    message.warning('请填写价目名称和有效服务时长');
    return;
  }
  try {
    variantForm.technicianIds = parseIdList(technicianText.value);
  } catch (error) {
    message.warning((error as Error).message);
    return;
  }
  variantSaving.value = true;
  try {
    await (editingVariantId.value
      ? nailApi.variantUpdate(parentServiceId.value, editingVariantId.value, {
          ...variantForm,
        })
      : nailApi.variantCreate(parentServiceId.value, { ...variantForm }));
    variantModalOpen.value = false;
    await load();
  } finally {
    variantSaving.value = false;
  }
}

function removeVariant(service: NailService, variant: NailServiceVariant) {
  AModal.confirm({
    title: `删除价目“${variant.name}”？`,
    okType: 'danger',
    onOk: async () => {
      await nailApi.variantDelete(service.id, variant.id);
      await load();
    },
  });
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="服务价目"
        description="维护可预约服务、价格、时长和可服务技师。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            type="primary"
            v-access:code="['nail:service:create']"
            @click="openService()"
          >
            <template #icon><PlusOutlined /></template>
            新增服务
          </AButton>
        </template>
      </NailPageHeader>

      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="服务名称">
          <AInput v-model:value="query.name" allow-clear placeholder="名称" />
        </AFormItem>
        <AFormItem label="状态">
          <ASelect
            v-model:value="query.status"
            allow-clear
            placeholder="全部"
            style="width: 120px"
            :options="[
              { label: '启用', value: '0' },
              { label: '停用', value: '1' },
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
        :scroll="{ x: 980 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'variantCount'">
            {{ record.variants?.length ?? 0 }} 项
          </template>
          <template v-else-if="column.dataIndex === 'status'">
            <StatusTag :status="record.status" />
          </template>
          <template v-else-if="column.key === 'action'">
            <ASpace :size="4">
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:service:edit']"
                @click="openVariant(record as NailService)"
              >
                <template #icon><PlusOutlined /></template>
                价目
              </AButton>
              <AButton
                size="small"
                type="link"
                v-access:code="['nail:service:edit']"
                @click="openService(record as NailService)"
              >
                <template #icon><EditOutlined /></template>
                编辑
              </AButton>
              <AButton
                danger
                size="small"
                type="link"
                v-access:code="['nail:service:remove']"
                @click="removeService(record as NailService)"
              >
                <template #icon><DeleteOutlined /></template>
              </AButton>
            </ASpace>
          </template>
        </template>
        <template #expandedRowRender="{ record }">
          <ATable
            :columns="variantColumns"
            :data-source="record.variants ?? []"
            :pagination="false"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record: variant }">
              <template v-if="column.dataIndex === 'priceCent'">
                {{ formatCent(variant.priceCent) }}
              </template>
              <template v-else-if="column.dataIndex === 'durationMinute'">
                {{ variant.durationMinute }} 分钟
              </template>
              <template v-else-if="column.dataIndex === 'technicianIds'">
                {{ variant.technicianIds?.join('、') || '全部技师' }}
              </template>
              <template v-else-if="column.dataIndex === 'status'">
                <StatusTag :status="variant.status" />
              </template>
              <template v-else-if="column.key === 'action'">
                <ASpace :size="4">
                  <AButton
                    size="small"
                    type="link"
                    @click="
                      openVariant(
                        record as NailService,
                        variant as NailServiceVariant,
                      )
                    "
                  >
                    编辑
                  </AButton>
                  <AButton
                    danger
                    size="small"
                    type="link"
                    @click="
                      removeVariant(
                        record as NailService,
                        variant as NailServiceVariant,
                      )
                    "
                  >
                    删除
                  </AButton>
                </ASpace>
              </template>
            </template>
          </ATable>
        </template>
      </ATable>
    </div>

    <AModal
      v-model:open="serviceModalOpen"
      :confirm-loading="serviceSaving"
      :title="serviceModalTitle"
      @ok="saveService"
    >
      <AForm layout="vertical" :model="serviceForm">
        <AFormItem label="服务编码" required>
          <AInput v-model:value="serviceForm.serviceCode" :maxlength="64" />
        </AFormItem>
        <AFormItem label="服务名称" required>
          <AInput v-model:value="serviceForm.name" :maxlength="100" />
        </AFormItem>
        <AFormItem label="服务说明">
          <ATextarea
            v-model:value="serviceForm.description"
            :maxlength="1000"
            :rows="3"
          />
        </AFormItem>
        <div class="form-row">
          <AFormItem label="状态">
            <ASegmented
              v-model:value="serviceForm.status"
              :options="[
                { label: '启用', value: '0' },
                { label: '停用', value: '1' },
              ]"
            />
          </AFormItem>
          <AFormItem label="排序">
            <AInputNumber
              v-model:value="serviceForm.sort"
              :min="0"
              :max="9999"
            />
          </AFormItem>
        </div>
      </AForm>
    </AModal>

    <AModal
      v-model:open="variantModalOpen"
      :confirm-loading="variantSaving"
      :title="editingVariantId ? '编辑价目' : '新增价目'"
      @ok="saveVariant"
    >
      <AForm layout="vertical" :model="variantForm">
        <AFormItem label="价目名称" required>
          <AInput v-model:value="variantForm.name" :maxlength="100" />
        </AFormItem>
        <div class="form-row">
          <AFormItem label="价格（分）" required>
            <AInputNumber
              v-model:value="variantForm.priceCent"
              :min="0"
              :max="100000000"
            />
          </AFormItem>
          <AFormItem label="服务时长（分钟）" required>
            <AInputNumber
              v-model:value="variantForm.durationMinute"
              :min="5"
              :max="1440"
            />
          </AFormItem>
        </div>
        <AFormItem label="可服务技师 ID">
          <AInput
            v-model:value="technicianText"
            placeholder="多个 ID 使用逗号分隔，留空表示全部"
          />
        </AFormItem>
        <div class="form-row">
          <AFormItem label="状态">
            <ASegmented
              v-model:value="variantForm.status"
              :options="[
                { label: '启用', value: '0' },
                { label: '停用', value: '1' },
              ]"
            />
          </AFormItem>
          <AFormItem label="排序">
            <AInputNumber
              v-model:value="variantForm.sort"
              :min="0"
              :max="9999"
            />
          </AFormItem>
        </div>
      </AForm>
    </AModal>
  </Page>
</template>

<style scoped>
.form-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

@media (max-width: 640px) {
  .form-row {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
