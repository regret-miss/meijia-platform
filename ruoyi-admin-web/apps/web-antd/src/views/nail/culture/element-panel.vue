<script setup lang="ts">
import type { FormInstance, TableColumnsType } from 'ant-design-vue';
import type {
  CultureElement,
  CultureIp,
  CultureRevision,
  CultureRevisionDecision,
} from '#/api/nail/culture';
import { computed, reactive, ref, watch } from 'vue';
import {
  Alert,
  Button,
  Empty,
  Form,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Textarea,
  message,
} from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { useCursorList } from '../_shared/use-cursor-list';
import ElementVersionForm from './element-version-form.vue';

type VersionAction = 'retire' | 'review' | 'submit';

const props = defineProps<{ ip?: CultureIp }>();
const ipId = computed(() => props.ip?.id);

const elementColumns: TableColumnsType<CultureElement> = [
  { title: '元素 ID', dataIndex: 'id', width: 220 },
  { title: '元素编码', dataIndex: 'code', width: 220 },
  { title: '操作', key: 'actions', width: 140, fixed: 'right' },
];
const { rows, loading, failed, hasMore, reset, next } = useCursorList<
  CultureElement,
  string
>(
  (cursor) =>
    ipId.value ? cultureApi.elements(ipId.value, cursor) : Promise.resolve([]),
  '0',
  (row) => row.id,
);

const createOpen = ref(false);
const createForm = ref<FormInstance>();
const creating = ref(false);
const createFailed = ref(false);
const createInput = reactive({ code: '' });

const versionOpen = ref(false);
const selectedElement = ref<CultureElement>();
const versionFormOpen = ref(false);
const versionColumns: TableColumnsType<CultureRevision> = [
  { title: '版本号', key: 'revision', width: 90 },
  { title: '状态', key: 'state', width: 100 },
  { title: '内容哈希', key: 'contentHash', width: 240, ellipsis: true },
  { title: '审核意见', key: 'reviewReason', ellipsis: true },
  { title: '操作', key: 'actions', width: 200, fixed: 'right' },
];
const versionList = useCursorList<CultureRevision, number | undefined>(
  (cursor) =>
    selectedElement.value
      ? cultureApi.versions(selectedElement.value.id, cursor)
      : Promise.resolve([]),
  undefined,
  (row) => row.revision,
);
const versionRows = versionList.rows;
const versionLoading = versionList.loading;
const versionFailed = versionList.failed;
const versionHasMore = versionList.hasMore;
const resetVersions = versionList.reset;
const nextVersions = versionList.next;

const actionOpen = ref(false);
const actionFailed = ref(false);
const actionKind = ref<VersionAction>('submit');
const actionTarget = ref<CultureRevision>();
const actionReason = ref('');
const actionDecision = ref<CultureRevisionDecision>('APPROVE');
const acting = ref(false);
const actionTitles: Record<VersionAction, string> = {
  retire: '下架版本',
  review: '审核版本',
  submit: '提交审核',
};
const decisionOptions: { label: string; value: CultureRevisionDecision }[] = [
  { label: '通过并发布', value: 'APPROVE' },
  { label: '驳回', value: 'REJECT' },
];

function refresh() {
  if (ipId.value) void reset();
}

function openVersions(element: CultureElement) {
  selectedElement.value = element;
  versionOpen.value = true;
  void resetVersions();
}

async function createElement() {
  if (creating.value) return;
  const current = ipId.value;
  if (!current) return;
  try {
    await createForm.value?.validate();
  } catch {
    return;
  }
  const payload = { code: createInput.code.trim(), ipId: current };
  creating.value = true;
  createFailed.value = false;
  try {
    await runIdempotent(
      `culture:element-create:${current}:${JSON.stringify(payload)}`,
      (requestId) => cultureApi.registerElement(payload, requestId),
    );
    message.success('元素已登记，可继续新增版本');
    createOpen.value = false;
    createInput.code = '';
    await reset();
  } catch {
    createFailed.value = true;
  } finally {
    creating.value = false;
  }
}

function startAction(kind: VersionAction, target: CultureRevision) {
  actionKind.value = kind;
  actionTarget.value = target;
  actionReason.value = '';
  actionDecision.value = 'APPROVE';
  actionFailed.value = false;
  actionOpen.value = true;
}

async function runAction() {
  if (acting.value) return;
  const target = actionTarget.value;
  if (!target) return;
  const reason = actionReason.value.trim();
  if (!reason) {
    message.warning('请填写原因或审核意见');
    return;
  }
  const kind = actionKind.value;
  const command = { reason, version: target.version };
  const review = { decision: actionDecision.value, reason, version: target.version };
  acting.value = true;
  actionFailed.value = false;
  try {
    await runIdempotent(
      `culture:element-version-${kind}:${target.id}:${JSON.stringify(
        kind === 'review' ? review : command,
      )}`,
      (requestId) => {
        if (kind === 'review') return cultureApi.reviewVersion(target.id, review, requestId);
        if (kind === 'retire') return cultureApi.retireVersion(target.id, command, requestId);
        return cultureApi.submitVersion(target.id, command, requestId);
      },
    );
    message.success(`${actionTitles[kind]}成功`);
    actionOpen.value = false;
    await resetVersions();
  } catch {
    actionFailed.value = true;
  } finally {
    acting.value = false;
  }
}

watch(ipId, refresh, { immediate: true });
</script>

<template>
  <div v-if="!ip" class="py-6">
    <Empty description="请先在上方「IP 与授权台账」中选择一个 IP，再管理非遗元素。" />
  </div>
  <div v-else>
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <h3 class="font-semibold">{{ ip.name }} · 非遗元素</h3>
        <p class="text-muted-foreground">登记元素后按版本维护内容，草稿需提交审核并由他人审核通过后发布。</p>
      </div>
      <Space>
        <Button :loading="loading" @click="reset">刷新</Button>
        <Button v-access:code="['nail:culture:edit']" type="primary" @click="createOpen = true">
          登记元素
        </Button>
      </Space>
    </div>
    <Alert v-if="failed" class="mb-4" type="error" show-icon message="元素列表读取失败，请重试。" />
    <Table
      :columns="elementColumns"
      :data-source="rows"
      :loading="loading"
      row-key="id"
      :pagination="false"
      :scroll="{ x: 580 }"
    >
      <template #bodyCell="{ column, record }">
        <Button
          v-if="column.key === 'actions'"
          type="link"
          @click="openVersions(record as CultureElement)"
        >
          查看版本
        </Button>
      </template>
    </Table>
    <Button v-if="hasMore" class="mt-4" :loading="loading" @click="next">
      {{ failed ? '重试加载' : '加载更多元素' }}
    </Button>
  </div>

  <Modal
    v-model:open="createOpen"
    title="登记非遗元素"
    :confirm-loading="creating"
    :mask-closable="false"
    :closable="!creating"
    :cancel-button-props="{ disabled: creating }"
    @ok="createElement"
  >
    <Alert
      class="my-4"
      type="info"
      show-icon
      message="元素编码在租户内唯一，登记后不可修改，请使用稳定的业务编码。"
    />
    <Alert v-if="createFailed" class="mb-4" type="error" show-icon message="元素登记失败，请重试。" />
    <Form ref="createForm" :model="createInput" layout="vertical" :disabled="creating">
      <Form.Item
        name="code"
        label="元素编码"
        extra="仅限字母、数字、下划线与短横线，长度 1-64。"
        :rules="[
          {
            required: true,
            whitespace: true,
            pattern: /^[A-Za-z0-9_-]{1,64}$/,
            message: '请填写 1-64 位字母、数字、下划线或短横线编码',
          },
        ]"
      >
        <Input v-model:value="createInput.code" :maxlength="64" placeholder="例如 miao-embroidery-01" />
      </Form.Item>
    </Form>
  </Modal>

  <Modal
    v-model:open="versionOpen"
    :title="`元素 ${selectedElement?.code ?? ''} · 版本`"
    :width="1000"
    :footer="null"
  >
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <Button :loading="versionLoading" @click="resetVersions">刷新版本</Button>
      <Button
        v-access:code="['nail:culture:edit']"
        type="primary"
        @click="versionFormOpen = true"
      >
        新增版本
      </Button>
    </div>
    <Alert
      v-if="versionFailed"
      class="mb-4"
      type="error"
      show-icon
      message="版本列表读取失败，请重试。"
    />
    <Table
      :columns="versionColumns"
      :data-source="versionRows"
      :loading="versionLoading"
      row-key="id"
      :pagination="false"
      :scroll="{ x: 900 }"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'revision'">
          V{{ (record as CultureRevision).revision }}
        </template>
        <template v-else-if="column.key === 'state'">
          <Tag :color="statusColor((record as CultureRevision).state)">
            {{ statusLabel((record as CultureRevision).state) }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'reviewReason'">
          {{ (record as CultureRevision).reviewReason || '-' }}
        </template>
        <template v-else-if="column.key === 'actions'">
          <Space>
            <Button
              v-if="(record as CultureRevision).state === 'DRAFT'"
              v-access:code="['nail:culture:edit']"
              type="link"
              size="small"
              @click="startAction('submit', record as CultureRevision)"
            >
              提交审核
            </Button>
            <Button
              v-if="(record as CultureRevision).state === 'REVIEW'"
              v-access:code="['nail:culture:publish']"
              type="link"
              size="small"
              @click="startAction('review', record as CultureRevision)"
            >
              审核
            </Button>
            <Button
              v-if="(record as CultureRevision).state === 'PUBLISHED'"
              v-access:code="['nail:culture:publish']"
              type="link"
              danger
              size="small"
              @click="startAction('retire', record as CultureRevision)"
            >
              下架
            </Button>
            <span
              v-if="(record as CultureRevision).state === 'REJECTED'"
              class="text-muted-foreground"
            >
              已驳回，需新增版本
            </span>
            <span
              v-if="(record as CultureRevision).state === 'RETIRED'"
              class="text-muted-foreground"
            >
              已下架
            </span>
          </Space>
        </template>
      </template>
    </Table>
    <Button v-if="versionHasMore" class="mt-4" :loading="versionLoading" @click="nextVersions">
      {{ versionFailed ? '重试加载' : '加载更多版本' }}
    </Button>
    <ElementVersionForm
      v-if="selectedElement"
      v-model:open="versionFormOpen"
      :element="selectedElement"
      @saved="resetVersions"
    />
  </Modal>

  <Modal
    v-model:open="actionOpen"
    :title="`${actionTitles[actionKind]} · V${actionTarget?.revision ?? ''}`"
    :confirm-loading="acting"
    :mask-closable="false"
    :closable="!acting"
    :cancel-button-props="{ disabled: acting }"
    @ok="runAction"
  >
    <Alert
      v-if="actionKind === 'review'"
      class="my-4"
      type="warning"
      show-icon
      message="审核人不得为版本创建人，系统会拒绝自审；驳回后该版本不可再次提交，需新增版本。"
    />
    <Alert
      v-else-if="actionKind === 'retire'"
      class="my-4"
      type="warning"
      show-icon
      message="下架后该版本不再对外发布，历史内容与使用证据仍然保留。"
    />
    <Alert
      v-else
      class="my-4"
      type="info"
      show-icon
      message="提交后进入待审核状态，由他人审核决定发布或驳回。"
    />
    <Alert v-if="actionFailed" class="mb-4" type="error" show-icon message="操作失败，请重试。" />
    <Form layout="vertical">
      <Form.Item v-if="actionKind === 'review'" label="审核结论">
        <Select
          v-model:value="actionDecision"
          :options="decisionOptions"
          :disabled="acting"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="原因 / 审核意见" required extra="最多 500 字，会记入版本审核记录。">
        <Textarea
          v-model:value="actionReason"
          :maxlength="500"
          :rows="3"
          show-count
          :disabled="acting"
        />
      </Form.Item>
    </Form>
  </Modal>
</template>