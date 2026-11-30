<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  Appointment,
  NailCustomer,
  NailId,
  NailService,
  ScheduleSlot,
} from '#/api/nail';
import type { User } from '#/api/system/user/model';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  CalendarOutlined,
  CheckOutlined,
  CloseOutlined,
  PlusOutlined,
  ReloadOutlined,
  StopOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  DatePicker as ADatePicker,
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
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';
import { userList } from '#/api/system/user';

import { formatCent, statusLabel } from '../_shared/format';
import { sameId } from '../_shared/ids';
import { runIdempotent } from '../_shared/request-ids';
import { useLatestRequest } from '../_shared/use-latest-request';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';

const columns: TableColumnsType<Appointment> = [
  { title: '预约 ID', dataIndex: 'id', width: 120 },
  { title: '预约时间', dataIndex: 'appointmentTime', width: 180 },
  { title: '客户', dataIndex: 'customerId', width: 140 },
  { title: '技师', dataIndex: 'technicianId', width: 140 },
  { title: '服务价目', dataIndex: 'serviceVariantId', width: 180 },
  { title: '状态', dataIndex: 'status', width: 110 },
  { title: '备注', dataIndex: 'remark' },
  { title: '操作', key: 'action', fixed: 'right', width: 250 },
];

const { changePage, load, loading, pagination, query, reset, rows, search } =
  usePagedList(nailApi.appointmentList, {
    customerId: undefined as number | undefined,
    from: undefined as string | undefined,
    status: undefined as string | undefined,
    technicianId: undefined as NailId | undefined,
    to: undefined as string | undefined,
  });

const customers = ref<NailCustomer[]>([]);
const services = ref<NailService[]>([]);
const users = ref<User[]>([]);
const slots = ref<ScheduleSlot[]>([]);
const optionLoading = ref(false);
const appointmentStatusOptions = [
  'PENDING_CONFIRM',
  'BOOKED',
  'CHECKED_IN',
  'CANCELLED',
  'NO_SHOW',
].map((value) => ({ label: statusLabel(value), value }));

const customerOptions = computed(() =>
  customers.value.map((item) => ({ label: item.name, value: item.id })),
);
const userOptions = computed(() =>
  users.value.map((item) => ({
    label: item.nickName || item.userName,
    value: item.userId,
  })),
);
const variantOptions = computed(() =>
  services.value.flatMap((service) =>
    (service.variants ?? []).map((variant) => ({
      label: `${service.name} · ${variant.name} · ${formatCent(variant.priceCent)}`,
      value: variant.id,
    })),
  ),
);
const slotOptions = computed(() =>
  slots.value.map((slot) => ({
    disabled: slot.remainingCapacity <= 0,
    label: `${slot.startTime} · 剩余 ${slot.remainingCapacity}/${slot.capacity}`,
    value: slot.id,
  })),
);

async function loadOptions() {
  optionLoading.value = true;
  try {
    const [customerResult, serviceResult, userResult] = await Promise.all([
      nailApi.customerList({ pageNum: 1, pageSize: 100, status: 'ACTIVE' }),
      nailApi.serviceList({ pageNum: 1, pageSize: 100, status: '0' }),
      userList({ pageNum: 1, pageSize: 100, status: '0' }),
    ]);
    customers.value = customerResult.rows;
    services.value = serviceResult.rows;
    users.value = userResult.rows;
  } finally {
    optionLoading.value = false;
  }
}

const createOpen = ref(false);
const creating = ref(false);
const createForm = reactive({
  customerId: undefined as number | undefined,
  remark: '',
  serviceVariantId: undefined as number | undefined,
  slotId: undefined as number | undefined,
  technicianId: undefined as NailId | undefined,
});

const beginSlotRequest = useLatestRequest();
async function loadSlots() {
  const isCurrent = beginSlotRequest();
  slots.value = [];
  createForm.slotId = undefined;
  try {
    const result = await nailApi.slotList({
      from: dayjs().format('YYYY-MM-DD HH:mm:ss'),
      technicianId: createForm.technicianId,
      to: dayjs().add(30, 'day').endOf('day').format('YYYY-MM-DD HH:mm:ss'),
    });
    if (isCurrent()) slots.value = result;
  } catch {
    // The request interceptor reports the error; leave no stale selectable slots.
  }
}

function openCreate() {
  Object.assign(createForm, {
    customerId: undefined,
    remark: '',
    serviceVariantId: undefined,
    slotId: undefined,
    technicianId: undefined,
  });
  createOpen.value = true;
  loadSlots();
}

watch(
  () => createForm.technicianId,
  () => {
    if (createOpen.value) loadSlots();
  },
);

async function createAppointment() {
  if (
    !createForm.customerId ||
    !createForm.technicianId ||
    !createForm.slotId ||
    !createForm.serviceVariantId
  ) {
    message.warning('请完整选择客户、技师、可用时段和服务价目');
    return;
  }
  creating.value = true;
  try {
    const key = `appointment:create:${createForm.customerId}:${createForm.slotId}`;
    await runIdempotent(key, (requestId) =>
      nailApi.appointmentCreate(
        {
          customerId: createForm.customerId!,
          remark: createForm.remark,
          serviceVariantId: createForm.serviceVariantId!,
          slotId: createForm.slotId!,
          technicianId: createForm.technicianId!,
        },
        requestId,
      ),
    );
    createOpen.value = false;
    await load();
  } finally {
    creating.value = false;
  }
}

const slotOpen = ref(false);
const slotSaving = ref(false);
const slotForm = reactive({
  capacity: 1,
  endTime: '',
  startTime: '',
  technicianId: undefined as NailId | undefined,
});

function openSlot() {
  Object.assign(slotForm, {
    capacity: 1,
    endTime: '',
    startTime: '',
    technicianId: undefined,
  });
  slotOpen.value = true;
}

async function createSlot() {
  if (!slotForm.technicianId || !slotForm.startTime || !slotForm.endTime) {
    message.warning('请完整填写技师和时段信息');
    return;
  }
  if (!dayjs(slotForm.endTime).isAfter(dayjs(slotForm.startTime))) {
    message.warning('结束时间必须晚于开始时间');
    return;
  }
  slotSaving.value = true;
  try {
    const key = `slot:create:${slotForm.technicianId}:${slotForm.startTime}`;
    await runIdempotent(key, (requestId) =>
      nailApi.slotCreate(
        {
          capacity: slotForm.capacity,
          endTime: slotForm.endTime,
          startTime: slotForm.startTime,
          technicianId: slotForm.technicianId!,
        },
        requestId,
      ),
    );
    slotOpen.value = false;
    await loadSlots();
  } finally {
    slotSaving.value = false;
  }
}

const actionOpen = ref(false);
const actionMode = ref<'cancel' | 'checkin'>('cancel');
const current = ref<Appointment>();
const actionSaving = ref(false);
const cancelReason = ref('');
const checkinForm = reactive({
  amountYuan: 0,
  refillCycleDays: 21,
  remark: '',
});

function openAction(record: Appointment, mode: 'cancel' | 'checkin') {
  current.value = record;
  actionMode.value = mode;
  cancelReason.value = '';
  Object.assign(checkinForm, {
    amountYuan: 0,
    refillCycleDays: 21,
    remark: '',
  });
  actionOpen.value = true;
}

async function saveAction() {
  if (!current.value) return;
  if (actionMode.value === 'cancel' && !cancelReason.value.trim()) {
    message.warning('请填写取消原因');
    return;
  }
  actionSaving.value = true;
  try {
    const id = current.value.id;
    await runIdempotent(`appointment:${actionMode.value}:${id}`, (requestId) =>
      actionMode.value === 'cancel'
        ? nailApi.appointmentCancel(id, cancelReason.value.trim(), requestId)
        : nailApi.appointmentCheckin(
            id,
            {
              amountCent: Math.round(checkinForm.amountYuan * 100),
              refillCycleDays: checkinForm.refillCycleDays,
              remark: checkinForm.remark,
            },
            requestId,
          ),
    );
    actionOpen.value = false;
    await load();
  } finally {
    actionSaving.value = false;
  }
}

function confirmAppointment(record: Appointment) {
  AModal.confirm({
    title: '确认该预约？',
    onOk: async () => {
      await runIdempotent(`appointment:confirm:${record.id}`, (requestId) =>
        nailApi.appointmentConfirm(record.id, requestId),
      );
      await load();
    },
  });
}

function markNoShow(record: Appointment) {
  AModal.confirm({
    title: '标记客户爽约？',
    content: '该操作会释放预约状态并进入经营指标。',
    okType: 'danger',
    onOk: async () => {
      await runIdempotent(`appointment:no-show:${record.id}`, (requestId) =>
        nailApi.appointmentNoShow(record.id, requestId),
      );
      await load();
    },
  });
}

onMounted(loadOptions);
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="预约排班"
        description="统一管理时段、预约确认、到店核销和异常履约。"
      >
        <template #actions>
          <ATooltip title="刷新">
            <AButton :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
          <AButton v-access:code="['nail:schedule:create']" @click="openSlot">
            <template #icon><CalendarOutlined /></template>新增时段
          </AButton>
          <AButton
            type="primary"
            v-access:code="['nail:appointment:create']"
            @click="openCreate"
          >
            <template #icon><PlusOutlined /></template>新建预约
          </AButton>
        </template>
      </NailPageHeader>
      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="客户">
          <ASelect
            v-model:value="query.customerId"
            allow-clear
            show-search
            option-filter-prop="label"
            placeholder="全部"
            style="width: 150px"
            :options="customerOptions"
          />
        </AFormItem>
        <AFormItem label="技师">
          <ASelect
            v-model:value="query.technicianId"
            allow-clear
            show-search
            option-filter-prop="label"
            placeholder="全部"
            style="width: 150px"
            :options="userOptions"
          />
        </AFormItem>
        <AFormItem label="状态">
          <ASelect
            v-model:value="query.status"
            allow-clear
            placeholder="全部"
            style="width: 140px"
            :options="appointmentStatusOptions"
          />
        </AFormItem>
      </NailFilterBar>
      <ATable
        :columns="columns"
        :data-source="rows"
        :loading="loading || optionLoading"
        :pagination="pagination"
        row-key="id"
        :scroll="{ x: 1250 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'customerId'">
            {{
              customers.find((item) => item.id === record.customerId)?.name ??
              record.customerId
            }}
          </template>
          <template v-else-if="column.dataIndex === 'technicianId'">
            {{
              users.find((item) => sameId(item.userId, record.technicianId))
                ?.nickName ?? record.technicianId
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
          <template v-else-if="column.key === 'action'">
            <ASpace :size="2" wrap>
              <AButton
                v-if="record.status === 'PENDING_CONFIRM'"
                size="small"
                type="link"
                v-access:code="['nail:appointment:confirm']"
                @click="confirmAppointment(record as Appointment)"
              >
                <template #icon><CheckOutlined /></template>确认
              </AButton>
              <AButton
                v-if="['PENDING_CONFIRM', 'BOOKED'].includes(record.status)"
                size="small"
                type="link"
                danger
                v-access:code="['nail:appointment:cancel']"
                @click="openAction(record as Appointment, 'cancel')"
              >
                <template #icon><CloseOutlined /></template>取消
              </AButton>
              <AButton
                v-if="record.status === 'BOOKED'"
                size="small"
                type="link"
                v-access:code="['nail:appointment:checkin']"
                @click="openAction(record as Appointment, 'checkin')"
              >
                <template #icon><CheckOutlined /></template>核销
              </AButton>
              <AButton
                v-if="record.status === 'BOOKED'"
                size="small"
                type="link"
                danger
                v-access:code="['nail:appointment:no-show']"
                @click="markNoShow(record as Appointment)"
              >
                <template #icon><StopOutlined /></template>爽约
              </AButton>
            </ASpace>
          </template>
        </template>
      </ATable>
    </div>

    <AModal
      v-model:open="createOpen"
      :confirm-loading="creating"
      title="新建预约"
      @ok="createAppointment"
    >
      <AForm layout="vertical" :model="createForm">
        <AFormItem label="客户" required>
          <ASelect
            v-model:value="createForm.customerId"
            show-search
            option-filter-prop="label"
            :options="customerOptions"
          />
        </AFormItem>
        <AFormItem label="技师" required>
          <ASelect
            v-model:value="createForm.technicianId"
            show-search
            option-filter-prop="label"
            :options="userOptions"
          />
        </AFormItem>
        <AFormItem label="可用时段" required>
          <ASelect
            v-model:value="createForm.slotId"
            show-search
            option-filter-prop="label"
            :loading="optionLoading"
            :options="slotOptions"
          />
        </AFormItem>
        <AFormItem label="服务价目" required>
          <ASelect
            v-model:value="createForm.serviceVariantId"
            show-search
            option-filter-prop="label"
            :options="variantOptions"
          />
        </AFormItem>
        <AFormItem label="备注">
          <ATextarea
            v-model:value="createForm.remark"
            :maxlength="500"
            :rows="3"
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="slotOpen"
      :confirm-loading="slotSaving"
      title="新增可预约时段"
      @ok="createSlot"
    >
      <AForm layout="vertical" :model="slotForm">
        <AFormItem label="技师" required>
          <ASelect
            v-model:value="slotForm.technicianId"
            show-search
            option-filter-prop="label"
            :options="userOptions"
          />
        </AFormItem>
        <AFormItem label="开始时间" required>
          <ADatePicker
            v-model:value="slotForm.startTime"
            show-time
            value-format="YYYY-MM-DD HH:mm:ss"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="结束时间" required>
          <ADatePicker
            v-model:value="slotForm.endTime"
            show-time
            value-format="YYYY-MM-DD HH:mm:ss"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="容量" required>
          <AInputNumber
            v-model:value="slotForm.capacity"
            :min="1"
            :max="20"
            class="field-full"
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="actionOpen"
      :confirm-loading="actionSaving"
      :title="actionMode === 'cancel' ? '取消预约' : '到店核销'"
      @ok="saveAction"
    >
      <AForm v-if="actionMode === 'cancel'" layout="vertical">
        <AFormItem label="取消原因" required>
          <ATextarea v-model:value="cancelReason" :maxlength="500" :rows="4" />
        </AFormItem>
      </AForm>
      <AForm v-else layout="vertical" :model="checkinForm">
        <AFormItem label="实收金额（元）" required>
          <AInputNumber
            v-model:value="checkinForm.amountYuan"
            :min="0"
            :max="1000000"
            :precision="2"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="补甲周期（天）">
          <AInputNumber
            v-model:value="checkinForm.refillCycleDays"
            :min="1"
            :max="365"
            class="field-full"
          />
        </AFormItem>
        <AFormItem label="核销备注">
          <ATextarea
            v-model:value="checkinForm.remark"
            :maxlength="500"
            :rows="3"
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
