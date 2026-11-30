<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AfterSaleRuleInput,
  NailAfterSaleRule,
} from '#/api/nail/aftersale-rule';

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

import { afterSaleRuleApi } from '#/api/nail/aftersale-rule';

import { formatDateTime } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailPageHeader from '../components/page-header.vue';

/** 与后端 NailAfterSaleRuleService 的校验保持一致。 */
const VERSION_PATTERN = /^[\w.-]{1,16}$/;
const WINDOW_MAX = 365;
const REMARK_MAX = 200;

const {
  changePage,
  error: listError,
  load: loadRows,
  loading: rowsLoading,
  pagination,
  rows,
  search: searchRows,
} = usePagedList(afterSaleRuleApi.list, {});

const effective = ref<NailAfterSaleRule | null>(null);
const effectiveLoading = ref(false);
const effectiveFailed = ref(false);

const loading = computed(() => rowsLoading.value || effectiveLoading.value);
const failed = computed(
  () => Boolean(listError.value) || effectiveFailed.value,
);

const columns: TableColumnsType<NailAfterSaleRule> = [
  { title: '规则版本', dataIndex: 'rulesVersion', width: 140 },
  { title: '申请窗口', key: 'window', width: 140 },
  { title: '退款比例上限', key: 'ratio', width: 140 },
  { title: '举证要求', key: 'evidence', width: 110 },
  { title: '自动通过金额', key: 'autoApprove', width: 140 },
  { title: '生效时间', dataIndex: 'effectiveFrom', width: 180 },
  { title: '状态', key: 'status', width: 110 },
  { title: '操作', key: 'action', fixed: 'right', width: 130 },
];

async function loadEffective() {
  effectiveLoading.value = true;
  effectiveFailed.value = false;
  try {
    // API 已把"后端没有 data"的情况归一成 null，这里直接落值即可。
    effective.value = await afterSaleRuleApi.effective();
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

// 列表首屏由 usePagedList 自己拉起，这里只补当前生效规则。
onMounted(loadEffective);

async function toggle(record: NailAfterSaleRule) {
  try {
    await runIdempotent(`aftersale-rule:toggle:${record.id}`, (requestId) =>
      afterSaleRuleApi.update(
        record.id,
        {
          applyWindowDays: record.applyWindowDays,
          evidenceRequired: record.evidenceRequired === 1,
          maxRefundRatioBp: record.maxRefundRatioBp,
          autoApproveAmountCent: record.autoApproveAmountCent,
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

async function remove(record: NailAfterSaleRule) {
  try {
    await afterSaleRuleApi.remove(record.id);
    await loadFromFirstPage();
  } catch {
    // 请求拦截器已提示错误
  }
}

// ---------------- 新增 / 编辑 ----------------
const editorOpen = ref(false);
const saving = ref(false);
const editing = ref<NailAfterSaleRule>();
const formVersion = ref('');
const formWindow = ref<number>(15);
const formRatio = ref<number>(100);
const formEvidence = ref(true);
const formAutoApproveCent = ref<number>(0);
const formEnabled = ref(true);
const formEffectiveFrom = ref<string>();
const formRemark = ref('');

const editorTitle = computed(() =>
  editing.value ? `编辑规则 ${editing.value.rulesVersion}` : '新增售后规则',
);

function openCreate() {
  editing.value = undefined;
  formVersion.value = '';
  formWindow.value = 15;
  formRatio.value = 100;
  formEvidence.value = true;
  formAutoApproveCent.value = 0;
  formEnabled.value = true;
  formEffectiveFrom.value = undefined;
  formRemark.value = '';
  editorOpen.value = true;
}

function openEdit(record: NailAfterSaleRule) {
  editing.value = record;
  formVersion.value = record.rulesVersion;
  formWindow.value = record.applyWindowDays;
  formRatio.value = record.maxRefundRatioBp / 100;
  formEvidence.value = record.evidenceRequired === 1;
  formAutoApproveCent.value = record.autoApproveAmountCent;
  formEnabled.value = record.enabled === 1;
  formEffectiveFrom.value = record.effectiveFrom;
  formRemark.value = record.remark ?? '';
  editorOpen.value = true;
}

function validate(): string | undefined {
  if (!editing.value && !VERSION_PATTERN.test(formVersion.value.trim())) {
    return '规则版本号只能包含字母、数字、点、下划线和短横线，长度 1-16';
  }
  if (formWindow.value < 0 || formWindow.value > WINDOW_MAX) {
    return `申请窗口只能是 0-${WINDOW_MAX} 天（0 表示不限制）`;
  }
  if (formRatio.value < 0 || formRatio.value > 100) {
    return '退款比例上限只能是 0-100 %';
  }
  if (formAutoApproveCent.value < 0) return '自动通过金额不能为负';
  if (formRemark.value.length > REMARK_MAX) {
    return `备注不能超过 ${REMARK_MAX} 字`;
  }
  return undefined;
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
    const payload: AfterSaleRuleInput = {
      applyWindowDays: formWindow.value,
      evidenceRequired: formEvidence.value,
      // 页面用百分数，接口用万分比。
      maxRefundRatioBp: Math.round(formRatio.value * 100),
      autoApproveAmountCent: formAutoApproveCent.value,
      enabled: formEnabled.value,
      effectiveFrom: formEffectiveFrom.value,
      remark: formRemark.value.trim(),
    };
    await (editing.value
      ? runIdempotent(
          `aftersale-rule:update:${editing.value.id}`,
          (requestId) =>
            afterSaleRuleApi.update(editing.value!.id, payload, requestId),
        )
      : runIdempotent(
          `aftersale-rule:create:${formVersion.value.trim()}`,
          (requestId) =>
            afterSaleRuleApi.create(
              { ...payload, rulesVersion: formVersion.value.trim() },
              requestId,
            ),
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

function windowLabel(rule: NailAfterSaleRule) {
  return rule.applyWindowDays === 0
    ? '不限制'
    : `付款后 ${rule.applyWindowDays} 天`;
}

function ratioLabel(rule: NailAfterSaleRule) {
  return `${(rule.maxRefundRatioBp / 100).toFixed(2)}%`;
}

function evidenceLabel(rule: NailAfterSaleRule) {
  return rule.evidenceRequired === 1 ? '需要' : '不强制';
}

function autoApproveLabel(rule: NailAfterSaleRule) {
  return `${(rule.autoApproveAmountCent / 100).toFixed(2)} 元`;
}

function statusLabel(rule: NailAfterSaleRule) {
  return rule.enabled === 1 ? '启用' : '停用';
}

function effectiveSince(rule: NailAfterSaleRule) {
  return formatDateTime(rule.effectiveFrom);
}

function statusColor(rule: NailAfterSaleRule) {
  return rule.enabled === 1 ? 'green' : 'default';
}

function toggleLabel(rule: NailAfterSaleRule) {
  return rule.enabled === 1 ? '停用' : '启用';
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="售后规则配置"
        description="售后申请窗口与期望退款金额上限。规则版本会冻结在每个售后单上，改动只影响新申请。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button
            v-access:code="['nail:aftersale-rule:create']"
            type="primary"
            @click="openCreate"
          >
            新增规则
          </Button>
        </template>
      </NailPageHeader>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="售后规则读取失败，请重试。"
      />

      <Alert v-if="effective" type="success" show-icon>
        <template #message>
          当前生效：{{ effective.rulesVersion }} ·
          {{ windowLabel(effective) }} · 比例上限 {{ ratioLabel(effective) }}
        </template>
      </Alert>
      <Alert v-else type="warning" show-icon>
        <template #message>
          当前没有生效规则，售后申请按 V1
          兜底行为处理：申请窗口与退款比例都不限制。
        </template>
      </Alert>

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        :scroll="{ x: 1180 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'window'">
            {{ windowLabel(record as NailAfterSaleRule) }}
          </template>
          <template v-else-if="column.dataIndex === 'effectiveFrom'">
            {{ effectiveSince(record as NailAfterSaleRule) }}
          </template>
          <template v-else-if="column.key === 'ratio'">
            {{ ratioLabel(record as NailAfterSaleRule) }}
          </template>
          <template v-else-if="column.key === 'evidence'">
            <Tag>{{ evidenceLabel(record as NailAfterSaleRule) }}</Tag>
          </template>
          <template v-else-if="column.key === 'autoApprove'">
            <span>{{ autoApproveLabel(record as NailAfterSaleRule) }}</span>
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="statusColor(record as NailAfterSaleRule)">
              {{ statusLabel(record as NailAfterSaleRule) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button
                v-access:code="['nail:aftersale-rule:edit']"
                type="link"
                size="small"
                @click="openEdit(record as NailAfterSaleRule)"
              >
                编辑
              </Button>
              <Button
                v-access:code="['nail:aftersale-rule:edit']"
                type="link"
                size="small"
                @click="toggle(record as NailAfterSaleRule)"
              >
                {{ toggleLabel(record as NailAfterSaleRule) }}
              </Button>
              <Popconfirm
                title="已冻结在售后单上的版本不受影响。确认删除该规则？"
                ok-text="删除"
                cancel-text="取消"
                @confirm="remove(record as NailAfterSaleRule)"
              >
                <Button
                  v-access:code="['nail:aftersale-rule:remove']"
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
      :width="640"
      @ok="save"
    >
      <Alert type="info" show-icon class="mb-4">
        <template #message>
          申请窗口、退款比例上限、举证要求均参与校验；自动通过金额为 0
          时不会自动通过。
          举证要求与自动通过金额默认关闭，请按业务需要显式开启。
        </template>
      </Alert>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-version">版本号</label>
          <Input
            id="rule-version"
            v-model:value="formVersion"
            :maxlength="16"
            :disabled="Boolean(editing) || saving"
            placeholder="例如 V2-15D"
          />
          <p v-if="editing" class="text-muted-foreground mt-1 text-xs">
            历史售后单已冻结该版本号，创建后不可修改。
          </p>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-window">申请窗口</label>
          <InputNumber
            id="rule-window"
            v-model:value="formWindow"
            :min="0"
            :max="WINDOW_MAX"
            :disabled="saving"
            class="w-40"
          />
          <span class="text-muted-foreground ml-2 text-xs">
            从首次支付成功起算；0 表示不限制
          </span>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-ratio">退款比例</label>
          <InputNumber
            id="rule-ratio"
            v-model:value="formRatio"
            :min="0"
            :max="100"
            :step="5"
            :disabled="saving"
            class="w-40"
          />
          <span class="text-muted-foreground ml-2 text-xs">
            期望退款金额占订单额百分比；100% 表示不额外限制
          </span>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-approve">自动通过</label>
          <InputNumber
            id="rule-approve"
            v-model:value="formAutoApproveCent"
            :min="0"
            :disabled="saving"
            class="w-40"
          />
          <span class="text-muted-foreground ml-2 text-xs">
            单位分；0 =
            不自动通过（默认关闭），申请金额不超过该值且规则启用时自动通过审核
          </span>
        </div>
        <Space>
          <span class="text-sm">需要举证</span>
          <Switch v-model:checked="formEvidence" :disabled="saving" />
          <span class="text-muted-foreground text-xs">
            开启后申请必须携带证据（默认关闭）
          </span>
        </Space>
        <Space>
          <span class="text-sm">启用</span>
          <Switch v-model:checked="formEnabled" :disabled="saving" />
        </Space>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-effective">生效</label>
          <Input
            id="rule-effective"
            v-model:value="formEffectiveFrom"
            :disabled="saving"
            placeholder="留空表示立即生效（由数据库时间决定）"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="rule-remark">备注</label>
          <Input
            id="rule-remark"
            v-model:value="formRemark"
            :maxlength="REMARK_MAX"
            :disabled="saving"
            placeholder="给同事看的说明"
          />
        </div>
      </Space>
    </Modal>
  </Page>
</template>
