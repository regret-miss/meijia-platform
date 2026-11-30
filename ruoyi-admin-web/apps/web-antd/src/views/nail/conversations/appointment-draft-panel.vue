<script setup lang="ts">
import type { NailId } from '#/api/nail';
import type { AppointmentDraftVo } from '#/api/nail/appointment-draft';

import { computed, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Descriptions,
  Input,
  message,
  Space,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { appointmentDraftApi } from '#/api/nail/appointment-draft';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';

const props = defineProps<{ conversationId: NailId }>();

/** 可编辑/可放弃的状态集合，与后端 MUTABLE_STATUSES 一致。 */
const MUTABLE_STATUSES = [
  'NEW',
  'SERVICE_IDENTIFIED',
  'SLOT_SELECTED',
  'WAIT_CONFIRM',
];

const draft = ref<AppointmentDraftVo | null>(null);
const loading = ref(false);
const loadFailed = ref(false);

// 表单字段一律用字符串保存：ID 为雪花值，转 number 会丢精度。
const customerId = ref('');
const serviceVariantId = ref('');
const technicianId = ref('');
const slotId = ref('');
const remark = ref('');
const saving = ref(false);
const abandoning = ref(false);
const confirming = ref(false);
const abandonReason = ref('');

const hasDraft = computed(() => !!draft.value);
const status = computed(() => draft.value?.status ?? '');
const mutable = computed(() => MUTABLE_STATUSES.includes(status.value));
const token = computed(() => draft.value?.confirmationToken ?? '');
/** confirm 只在 WAIT_CONFIRM 且后端下发了 64 位 token 时可用。 */
const canConfirm = computed(
  () => status.value === 'WAIT_CONFIRM' && token.value.length === 64,
);
const canAbandon = computed(
  () => hasDraft.value && mutable.value && (draft.value?.version ?? 0) >= 1,
);

async function load() {
  loading.value = true;
  loadFailed.value = false;
  try {
    const result = await appointmentDraftApi.get(props.conversationId);
    draft.value = result ?? null;
  } catch {
    // 草稿不存在与读取失败在 HTTP 层不可区分，统一按"暂无草稿"处理。
    draft.value = null;
    loadFailed.value = true;
  } finally {
    hydrate();
    loading.value = false;
  }
}

function hydrate() {
  const current = draft.value;
  customerId.value = current?.customerId ? String(current.customerId) : '';
  serviceVariantId.value = current?.serviceVariantId
    ? String(current.serviceVariantId)
    : '';
  technicianId.value = current?.technicianId
    ? String(current.technicianId)
    : '';
  slotId.value = current?.slotId ? String(current.slotId) : '';
  remark.value = current?.remark ?? '';
  abandonReason.value = '';
}

watch(() => props.conversationId, load, { immediate: true });

function trimmedOrUndefined(value: string) {
  const trimmed = value.trim();
  return trimmed === '' ? undefined : trimmed;
}

/** 单选技师/时段会被后端拒绝：两者必须同时提供或同时省略。 */
function scheduleConsistent() {
  const hasTechnician = !!trimmedOrUndefined(technicianId.value);
  const hasSlot = !!trimmedOrUndefined(slotId.value);
  return hasTechnician === hasSlot;
}

async function save() {
  if (saving.value) return;
  if (!scheduleConsistent()) {
    message.warning('技师与预约时段必须同时选择');
    return;
  }
  if (
    !trimmedOrUndefined(serviceVariantId.value) &&
    (trimmedOrUndefined(technicianId.value) || trimmedOrUndefined(slotId.value))
  ) {
    message.warning('选择技师或时段前必须先选择服务');
    return;
  }
  const expectedVersion = draft.value?.version ?? 0;
  const payload = {
    expectedVersion,
    customerId: trimmedOrUndefined(customerId.value),
    serviceVariantId: trimmedOrUndefined(serviceVariantId.value),
    technicianId: trimmedOrUndefined(technicianId.value),
    slotId: trimmedOrUndefined(slotId.value),
    remark: remark.value.trim(),
  };
  saving.value = true;
  try {
    draft.value = await runIdempotent(
      `appointment-draft:update:${props.conversationId}:${expectedVersion}:${JSON.stringify(payload)}`,
      (requestId) =>
        appointmentDraftApi.update(props.conversationId, payload, requestId),
    );
    hydrate();
    message.success('草稿已保存');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    saving.value = false;
  }
}

async function abandon() {
  if (!canAbandon.value || abandoning.value) return;
  const reason = abandonReason.value.trim();
  if (!reason) {
    message.warning('请填写放弃原因');
    return;
  }
  const expectedVersion = draft.value?.version ?? 0;
  abandoning.value = true;
  try {
    draft.value = await runIdempotent(
      `appointment-draft:abandon:${props.conversationId}:${expectedVersion}:${reason}`,
      (requestId) =>
        appointmentDraftApi.abandon(
          props.conversationId,
          { expectedVersion, reason },
          requestId,
        ),
    );
    hydrate();
    message.success('草稿已放弃，可重新起草');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    abandoning.value = false;
  }
}

async function confirm() {
  if (!canConfirm.value || confirming.value) return;
  const current = token.value;
  confirming.value = true;
  try {
    draft.value = await runIdempotent(
      `appointment-draft:confirm:${props.conversationId}:${current}`,
      (requestId) =>
        appointmentDraftApi.confirm(props.conversationId, current, requestId),
    );
    hydrate();
    message.success('预约已确认，草稿转为已预约');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    confirming.value = false;
  }
}

function display(value: null | number | string | undefined) {
  return value === null || value === undefined || value === '' ? '-' : value;
}

function formatPrice(cent: null | number | undefined) {
  if (cent === null || cent === undefined) return '-';
  return `¥${(cent / 100).toFixed(2)}`;
}
</script>

<template>
  <div>
    <Alert
      v-if="loadFailed"
      type="info"
      show-icon
      message="未读取到预约草稿，可能尚未创建；保存一次即可起草。"
      class="mb-4"
    />

    <NailDetailSection title="草稿状态">
      <template #extra>
        <Button size="small" :loading="loading" @click="load">刷新草稿</Button>
      </template>
      <p v-if="loading && !draft" class="text-muted-foreground text-sm">
        正在读取预约草稿…
      </p>
      <Descriptions v-else-if="hasDraft && draft" :column="2" bordered size="small">
        <Descriptions.Item label="状态">
          <Tag :color="statusColor(draft.status)">
            {{ statusLabel(draft.status) }}
          </Tag>
        </Descriptions.Item>
        <Descriptions.Item label="乐观锁版本">
          {{ draft.version }}
        </Descriptions.Item>
        <Descriptions.Item label="服务">
          {{ draft.serviceName || display(draft.serviceVariantId) }}
        </Descriptions.Item>
        <Descriptions.Item label="变体">
          {{ draft.variantName || '-' }}
        </Descriptions.Item>
        <Descriptions.Item label="技师 ID">
          {{ display(draft.technicianId) }}
        </Descriptions.Item>
        <Descriptions.Item label="时段 ID">
          {{ display(draft.slotId) }}
        </Descriptions.Item>
        <Descriptions.Item label="客户 ID">
          {{ display(draft.customerId) }}
        </Descriptions.Item>
        <Descriptions.Item label="价格">
          {{ formatPrice(draft.priceCent) }}
        </Descriptions.Item>
        <Descriptions.Item label="开始时间">
          {{ display(draft.appointmentStartTime) }}
        </Descriptions.Item>
        <Descriptions.Item label="结束时间">
          {{ display(draft.appointmentEndTime) }}
        </Descriptions.Item>
        <Descriptions.Item label="草稿有效期">
          {{ display(draft.expiresTime) }}
        </Descriptions.Item>
        <Descriptions.Item label="正式预约 ID">
          {{ display(draft.appointmentId) }}
        </Descriptions.Item>
        <Descriptions.Item label="放弃原因">
          {{ draft.abandonReason || '-' }}
        </Descriptions.Item>
        <Descriptions.Item label="更新时间">
          {{ display(draft.updateTime) }}
        </Descriptions.Item>
      </Descriptions>
      <p v-else class="text-muted-foreground text-sm">
        当前会话暂无预约草稿。
      </p>
    </NailDetailSection>

    <NailDetailSection title="编辑草稿">
      <p class="text-muted-foreground mb-4 text-sm">
        只能填写 ID：客户、服务变体、技师与时段均取自门店已有记录。技师与时段必须同时选择；未选服务时不能选技师或时段。四项齐全后状态自动进入待确认。
      </p>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="draft-customer">客户 ID（可选）</label>
          <Input
            id="draft-customer"
            v-model:value="customerId"
            :disabled="saving"
            placeholder="客户档案 ID"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="draft-service">服务变体 ID（可选）</label>
          <Input
            id="draft-service"
            v-model:value="serviceVariantId"
            :disabled="saving"
            placeholder="服务变体 ID"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="draft-technician">技师 ID（可选）</label>
          <Input
            id="draft-technician"
            v-model:value="technicianId"
            :disabled="saving"
            placeholder="技师员工 ID"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="draft-slot">预约时段 ID（可选）</label>
          <Input
            id="draft-slot"
            v-model:value="slotId"
            :disabled="saving"
            placeholder="可用时段 ID"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="draft-remark">备注（可选）</label>
          <Textarea
            id="draft-remark"
            v-model:value="remark"
            :rows="3"
            :maxlength="500"
            show-count
            :disabled="saving"
            placeholder="例如：客户指定周六下午"
          />
        </div>
      </Space>
      <Space class="mt-4" wrap>
        <Button
          v-access:code="['nail:appointment-draft:edit']"
          type="primary"
          :loading="saving"
          :disabled="!mutable && hasDraft && status !== 'ABANDONED' && status !== 'BOOKED'"
          @click="save"
        >
          保存草稿
        </Button>
      </Space>
    </NailDetailSection>

    <NailDetailSection title="确认预约">
      <Alert
        v-if="!canConfirm"
        type="info"
        show-icon
        class="mb-4"
        message="仅当草稿处于待确认状态时，后端才下发确认令牌；需先补齐客户、服务、技师与时段。"
      />
      <Descriptions v-if="canConfirm" :column="1" bordered size="small">
        <Descriptions.Item label="确认令牌">
          <span class="break-all">{{ token }}</span>
        </Descriptions.Item>
      </Descriptions>
      <Space class="mt-4" wrap>
        <Button
          v-access:code="['nail:appointment-draft:confirm']"
          type="primary"
          :loading="confirming"
          :disabled="!canConfirm"
          @click="confirm"
        >
          确认预约
        </Button>
      </Space>
    </NailDetailSection>

    <NailDetailSection title="放弃草稿">
      <p class="text-muted-foreground mb-4 text-sm">
        仅可变更状态（新建/已选服务/已选时段/待确认）的草稿可放弃；已预约与已放弃的草稿需要重新起草。
      </p>
      <Textarea
        v-model:value="abandonReason"
        :rows="3"
        :maxlength="500"
        show-count
        :disabled="abandoning"
        placeholder="例如：客户临时取消，本次不预约"
      />
      <Space class="mt-4" wrap>
        <Button
          v-access:code="['nail:appointment-draft:abandon']"
          danger
          :loading="abandoning"
          :disabled="!canAbandon"
          @click="abandon"
        >
          放弃草稿
        </Button>
      </Space>
    </NailDetailSection>
  </div>
</template>