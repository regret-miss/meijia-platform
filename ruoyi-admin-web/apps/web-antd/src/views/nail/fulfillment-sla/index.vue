<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  FulfillmentSlaInput,
  NailFulfillmentSla,
} from '#/api/nail/fulfillment-sla';

import { computed, onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Input,
  InputNumber,
  message,
  Modal,
  Popconfirm,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { fulfillmentSlaApi } from '#/api/nail/fulfillment-sla';
import { orderAdminApi } from '#/api/nail/order';

import { formatDateTime } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailPageHeader from '../components/page-header.vue';

/** 与后端 NailFulfillmentSlaService 的校验保持一致。 */
const PROMISE_DAYS_MAX = 90;
const REMARK_MAX = 200;
/** 覆盖原因上限与后端 NailOrderStateService / 审计列宽（VARCHAR(200)）一致。 */
const OVERRIDE_REASON_MAX = 200;

const {
  changePage,
  error: listError,
  load: loadRows,
  loading: rowsLoading,
  pagination,
  rows,
  search: searchRows,
} = usePagedList(fulfillmentSlaApi.list, {});

const effective = ref<NailFulfillmentSla | null>(null);
const effectiveLoading = ref(false);
const effectiveFailed = ref(false);

const loading = computed(() => rowsLoading.value || effectiveLoading.value);
const failed = computed(
  () => Boolean(listError.value) || effectiveFailed.value,
);

const columns: TableColumnsType<NailFulfillmentSla> = [
  { title: '承诺发货天数', dataIndex: 'promiseDays', width: 140 },
  { title: '生效时间', dataIndex: 'effectiveFrom', width: 180 },
  { title: '状态', key: 'status', width: 110 },
  { title: '备注', dataIndex: 'remark', width: 240 },
  { title: '操作', key: 'action', fixed: 'right', width: 130 },
];

async function loadEffective() {
  effectiveLoading.value = true;
  effectiveFailed.value = false;
  try {
    // API 已把"后端没有 data"的情况归一成 null，这里直接落值即可。
    effective.value = await fulfillmentSlaApi.effective();
  } catch {
    effective.value = null;
    effectiveFailed.value = true;
  } finally {
    effectiveLoading.value = false;
  }
}

/** 列表与"当前生效"一起刷新：新增/编辑/启停/删除都会改变生效结果。 */
async function load() {
  await Promise.all([loadRows(), loadEffective()]);
}

/** 新增/删除后回到第 1 页再加载：新记录不一定落在当前页，删除会让后续行整体前移。 */
async function loadFromFirstPage() {
  await Promise.all([searchRows(), loadEffective()]);
}

// 列表首屏由 usePagedList 自己拉起，这里只补当前生效承诺。
onMounted(loadEffective);

async function toggle(record: NailFulfillmentSla) {
  try {
    await runIdempotent(`fulfillment-sla:toggle:${record.id}`, (requestId) =>
      fulfillmentSlaApi.update(
        record.id,
        {
          promiseDays: record.promiseDays,
          enabled: record.enabled !== 1,
          effectiveFrom: record.effectiveFrom,
          remark: record.remark,
        },
        requestId,
      ),
    );
    await load();
  } catch {
    // 请求拦截器已提示错误
  }
}

async function remove(record: NailFulfillmentSla) {
  try {
    await fulfillmentSlaApi.remove(record.id);
    await loadFromFirstPage();
  } catch {
    // 请求拦截器已提示错误
  }
}

// ---------------- 新增 / 编辑 ----------------
const editorOpen = ref(false);
const saving = ref(false);
const editing = ref<NailFulfillmentSla>();
const formDays = ref<number>(7);
const formEnabled = ref(true);
const formEffectiveFrom = ref<string>();
const formRemark = ref('');

const editorTitle = computed(() =>
  editing.value ? `编辑承诺 ${editing.value.promiseDays} 天` : '新增履约承诺',
);

function openCreate() {
  editing.value = undefined;
  formDays.value = effective.value?.promiseDays ?? 7;
  formEnabled.value = true;
  formEffectiveFrom.value = undefined;
  formRemark.value = '';
  editorOpen.value = true;
}

function openEdit(record: NailFulfillmentSla) {
  editing.value = record;
  formDays.value = record.promiseDays;
  formEnabled.value = record.enabled === 1;
  formEffectiveFrom.value = record.effectiveFrom;
  formRemark.value = record.remark ?? '';
  editorOpen.value = true;
}

function validate(): string | undefined {
  if (formDays.value < 1 || formDays.value > PROMISE_DAYS_MAX) {
    return `承诺发货天数只能是 1-${PROMISE_DAYS_MAX}`;
  }
  if (formRemark.value.length > REMARK_MAX) {
    return `备注不能超过 ${REMARK_MAX} 字`;
  }
  return undefined;
}

function statusLabel(rule: NailFulfillmentSla) {
  return rule.enabled === 1 ? '启用' : '停用';
}

function statusColor(rule: NailFulfillmentSla) {
  return rule.enabled === 1 ? 'green' : 'default';
}

function toggleLabel(rule: NailFulfillmentSla) {
  return rule.enabled === 1 ? '停用' : '启用';
}

async function save() {
  const invalid = validate();
  if (invalid) {
    message.warning(invalid);
    return;
  }
  saving.value = true;
  try {
    const creating = !editing.value;
    const payload: FulfillmentSlaInput = {
      promiseDays: formDays.value,
      enabled: formEnabled.value,
      effectiveFrom: formEffectiveFrom.value,
      remark: formRemark.value.trim(),
    };
    await (editing.value
      ? runIdempotent(
          `fulfillment-sla:update:${editing.value.id}`,
          (requestId) =>
            fulfillmentSlaApi.update(editing.value!.id, payload, requestId),
        )
      : runIdempotent(`fulfillment-sla:create:${formDays.value}`, (requestId) =>
          fulfillmentSlaApi.create(payload, requestId),
        ));
    editorOpen.value = false;
    // 新增后回第 1 页；编辑的是当前页的行，留在原页更符合预期。
    await (creating ? loadFromFirstPage() : load());
  } catch {
    // 请求拦截器已提示错误
  } finally {
    saving.value = false;
  }
}

// ---------------- 订单级人工覆盖 ----------------
const overrideOpen = ref(false);
const overriding = ref(false);
const overrideOrderId = ref('');
const overrideTime = ref('');
const overrideReason = ref('');

function openOverride() {
  overrideOrderId.value = '';
  overrideTime.value = '';
  overrideReason.value = '';
  overrideOpen.value = true;
}

function validateOverride(): string | undefined {
  if (!overrideOrderId.value.trim()) return '请填写订单 ID';
  if (!overrideTime.value.trim()) return '请填写承诺发货时间';
  if (!overrideReason.value.trim())
    return '人工覆盖必须填写原因（会写入订单操作审计）';
  if (overrideReason.value.trim().length > OVERRIDE_REASON_MAX)
    return `原因不能超过 ${OVERRIDE_REASON_MAX} 字`;
  return undefined;
}

async function submitOverride() {
  const invalid = validateOverride();
  if (invalid) {
    message.warning(invalid);
    return;
  }
  const orderId = overrideOrderId.value.trim();
  // 后端接收 Date；页面用本地时间字符串，这里保留秒级精度并交给服务端解析。
  const promisedShipTime = overrideTime.value.trim().replace(' ', 'T');
  overriding.value = true;
  try {
    await runIdempotent(
      `order-promise:${orderId}:${promisedShipTime}`,
      (requestId) =>
        orderAdminApi.overridePromisedShipTime(
          orderId,
          { promisedShipTime, reason: overrideReason.value.trim() },
          requestId,
        ),
    );
    overrideOpen.value = false;
    message.success('已覆盖承诺发货时间');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    overriding.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="履约承诺配置"
        description="承诺发货天数从支付成功起算，支付成功时快照写入订单；准时发货率的分母只含有承诺时间的已发货订单。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button
            v-access:code="['nail:fulfillment-sla:create']"
            type="primary"
            @click="openCreate"
          >
            新增承诺
          </Button>
          <Button
            v-access:code="['nail:order:promise-override']"
            @click="openOverride"
          >
            按订单覆盖承诺时间
          </Button>
        </template>
      </NailPageHeader>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="履约承诺读取失败，请重试。"
      />

      <Alert v-if="effective" type="success" show-icon>
        <template #message>
          当前生效：付款后 {{ effective.promiseDays }} 天内发货（生效于
          {{ formatDateTime(effective.effectiveFrom) }}）
        </template>
      </Alert>
      <Alert v-else type="warning" show-icon>
        <template #message>
          当前没有生效承诺：新订单不写承诺发货时间，看板把它们计为"无承诺"，
          不计入准时发货率分母（避免用"没承诺"粉饰准时率）。
        </template>
      </Alert>

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        :scroll="{ x: 980 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'promiseDays'">
            {{ (record as NailFulfillmentSla).promiseDays }} 天
          </template>
          <template v-else-if="column.dataIndex === 'effectiveFrom'">
            {{ formatDateTime((record as NailFulfillmentSla).effectiveFrom) }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="statusColor(record as NailFulfillmentSla)">
              {{ statusLabel(record as NailFulfillmentSla) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button
                v-access:code="['nail:fulfillment-sla:edit']"
                type="link"
                size="small"
                @click="openEdit(record as NailFulfillmentSla)"
              >
                编辑
              </Button>
              <Button
                v-access:code="['nail:fulfillment-sla:edit']"
                type="link"
                size="small"
                @click="toggle(record as NailFulfillmentSla)"
              >
                {{ toggleLabel(record as NailFulfillmentSla) }}
              </Button>
              <Popconfirm
                title="删除后只影响之后支付成功的订单，已付款订单的承诺时间不变。确认删除？"
                ok-text="删除"
                cancel-text="取消"
                @confirm="remove(record as NailFulfillmentSla)"
              >
                <Button
                  v-access:code="['nail:fulfillment-sla:edit']"
                  type="link"
                  size="small"
                  danger
                >
                  删除
                </Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </div>

    <Modal
      v-model:open="editorOpen"
      :title="editorTitle"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      :width="600"
      @ok="save"
    >
      <Alert type="info" show-icon class="mb-4">
        <template #message>
          改动只对之后支付成功的订单生效；已付款订单的承诺时间在支付时就被快照，不会被重算。
        </template>
      </Alert>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="sla-days">承诺发货天数</label>
          <InputNumber
            id="sla-days"
            v-model:value="formDays"
            :min="1"
            :max="PROMISE_DAYS_MAX"
            :disabled="saving"
            class="w-40"
          />
          <span class="text-muted-foreground text-xs">从支付成功起算</span>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="sla-effective">生效时间</label>
          <Input
            id="sla-effective"
            v-model:value="formEffectiveFrom"
            :disabled="saving"
            placeholder="留空表示立即生效（由数据库时间决定）"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="sla-remark">备注</label>
          <Input
            id="sla-remark"
            v-model:value="formRemark"
            :maxlength="REMARK_MAX"
            :disabled="saving"
            placeholder="给同事看的说明，例如大促期间的承诺"
          />
        </div>
        <Space>
          <span class="text-sm">启用</span>
          <Switch v-model:checked="formEnabled" :disabled="saving" />
        </Space>
      </Space>
    </Modal>

    <Modal
      v-model:open="overrideOpen"
      title="按订单覆盖承诺发货时间"
      ok-text="提交覆盖"
      cancel-text="取消"
      :confirm-loading="overriding"
      :width="600"
      @ok="submitOverride"
    >
      <Alert type="warning" show-icon class="mb-4">
        <template #message>
          人工覆盖不改变订单状态，但会写一条订单操作审计（原因与操作人），并在订单时间线上可见。
        </template>
      </Alert>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="override-order">订单 ID</label>
          <Input
            id="override-order"
            v-model:value="overrideOrderId"
            :disabled="overriding"
            placeholder="例如 2100536608638418946"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="override-time">
            承诺发货时间
          </label>
          <Input
            id="override-time"
            v-model:value="overrideTime"
            :disabled="overriding"
            placeholder="例如 2026-09-30T18:00:00"
          />
          <p class="text-muted-foreground mt-1 text-xs">
            按 ISO-8601 填写（YYYY-MM-DDTHH:mm:ss），服务端按同一时区解析。
          </p>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="override-reason">原因</label>
          <Input
            id="override-reason"
            v-model:value="overrideReason"
            :maxlength="OVERRIDE_REASON_MAX"
            show-count
            :disabled="overriding"
            placeholder="例如 客户要求延后发货，已电话确认"
          />
          <p class="text-muted-foreground mt-1 text-xs">
            买家可见：该原因会作为"商家已调整发货时间：…"的说明展示在消费者订单详情里，请勿填写内部信息（最多
            {{ OVERRIDE_REASON_MAX }} 字，超长会被服务端拒绝）。
          </p>
        </div>
      </Space>
    </Modal>
  </Page>
</template>
