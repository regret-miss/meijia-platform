<script setup lang="ts">
import type { NailCustomer, NailService } from '#/api/nail';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue';
import {
  Button as AButton,
  DatePicker as ADatePicker,
  Form as AForm,
  FormItem as AFormItem,
  Modal as AModal,
  Select as ASelect,
  Table as ATable,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const columns = [
  { title: '候补 ID', dataIndex: 'id', width: 120 },
  { title: '客户', dataIndex: 'customerId', width: 120 },
  { title: '服务价目', dataIndex: 'serviceVariantId', width: 120 },
  { title: '期望开始', dataIndex: 'preferredStartTime', width: 180 },
  { title: '期望结束', dataIndex: 'preferredEndTime', width: 180 },
  { title: '过期时间', dataIndex: 'expireTime', width: 180 },
  { title: '状态', dataIndex: 'status', width: 100 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
];

const { changePage, load, loading, pagination, rows } = usePagedList(
  nailApi.waitlistList,
  {},
);
const createOpen = ref(false);
const saving = ref(false);
const customers = ref<NailCustomer[]>([]);
const services = ref<NailService[]>([]);
const form = reactive({
  customerId: undefined as number | undefined,
  expireTime: undefined as string | undefined,
  preferredEndTime: '',
  preferredStartTime: '',
  serviceVariantId: undefined as number | undefined,
});

const customerOptions = computed(() =>
  customers.value.map((item) => ({ label: item.name, value: item.id })),
);
const variantOptions = computed(() =>
  services.value.flatMap((service) =>
    (service.variants ?? []).map((variant) => ({
      label: `${service.name} · ${variant.name}`,
      value: variant.id,
    })),
  ),
);

async function loadOptions() {
  const [customerResult, serviceResult] = await Promise.all([
    nailApi.customerList({ pageNum: 1, pageSize: 100, status: 'ACTIVE' }),
    nailApi.serviceList({ pageNum: 1, pageSize: 100, status: '0' }),
  ]);
  customers.value = customerResult.rows;
  services.value = serviceResult.rows;
}

function openCreate() {
  Object.assign(form, {
    customerId: undefined,
    expireTime: undefined,
    preferredEndTime: '',
    preferredStartTime: '',
    serviceVariantId: undefined,
  });
  createOpen.value = true;
}

async function createWaitlist() {
  if (
    !form.customerId ||
    !form.serviceVariantId ||
    !form.preferredStartTime ||
    !form.preferredEndTime
  ) {
    message.warning('请完整选择客户、服务价目和期望时间');
    return;
  }
  if (!dayjs(form.preferredEndTime).isAfter(dayjs(form.preferredStartTime))) {
    message.warning('期望结束时间必须晚于开始时间');
    return;
  }
  saving.value = true;
  try {
    const key = `waitlist:create:${form.customerId}:${form.serviceVariantId}:${form.preferredStartTime}`;
    await runIdempotent(key, (requestId) =>
      nailApi.waitlistCreate(
        {
          customerId: form.customerId!,
          expireTime: form.expireTime,
          preferredEndTime: form.preferredEndTime,
          preferredStartTime: form.preferredStartTime,
          serviceVariantId: form.serviceVariantId!,
        },
        requestId,
      ),
    );
    createOpen.value = false;
    await load();
  } finally {
    saving.value = false;
  }
}

onMounted(loadOptions);
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="候补队列"
        description="登记客户可接受的时间范围，在时段释放时快速匹配。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton
            type="primary"
            v-access:code="['nail:waitlist:create']"
            @click="openCreate"
          >
            <template #icon><PlusOutlined /></template>新增候补
          </AButton>
        </template>
      </NailPageHeader>
      <ATable
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="pagination"
        row-key="id"
        :scroll="{ x: 1120 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'customerId'">
            {{
              customers.find((item) => item.id === record.customerId)?.name ??
              record.customerId
            }}
          </template>
          <template v-else-if="column.dataIndex === 'serviceVariantId'">
            {{
              variantOptions.find(
                (item) => item.value === record.serviceVariantId,
              )?.label ?? record.serviceVariantId
            }}
          </template>
          <template v-else-if="column.dataIndex === 'status'">
            <StatusTag :status="record.status" />
          </template>
        </template>
      </ATable>
    </div>

    <AModal
      v-model:open="createOpen"
      :confirm-loading="saving"
      title="新增候补"
      @ok="createWaitlist"
    >
      <AForm layout="vertical" :model="form">
        <AFormItem label="客户" required>
          <ASelect
            v-model:value="form.customerId"
            show-search
            option-filter-prop="label"
            :options="customerOptions"
          />
        </AFormItem>
        <AFormItem label="服务价目" required>
          <ASelect
            v-model:value="form.serviceVariantId"
            show-search
            option-filter-prop="label"
            :options="variantOptions"
          />
        </AFormItem>
        <AFormItem label="期望开始" required>
          <ADatePicker
            v-model:value="form.preferredStartTime"
            show-time
            value-format="YYYY-MM-DD HH:mm:ss"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="期望结束" required>
          <ADatePicker
            v-model:value="form.preferredEndTime"
            show-time
            value-format="YYYY-MM-DD HH:mm:ss"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="候补过期">
          <ADatePicker
            v-model:value="form.expireTime"
            show-time
            value-format="YYYY-MM-DD HH:mm:ss"
            class="field-full"
          />
        </AFormItem>
      </AForm>
    </AModal>
  </Page>
</template>

<style scoped>
.field-full {
  width: 100%;
}
</style>
