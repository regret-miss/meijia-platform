<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  NotificationBizType,
  NotificationTemplate,
} from '#/api/nail/notification-template';

import { computed, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  FormItem as AFormItem,
  Input,
  message,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Textarea,
  Tooltip,
} from 'ant-design-vue';

import { notificationTemplateApi } from '#/api/nail/notification-template';

import { runIdempotent } from '../_shared/request-ids';
import { usePagedList } from '../_shared/use-paged-list';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';

const BIZ_TYPE_OPTIONS: { label: string; value: NotificationBizType }[] = [
  { label: '订单', value: 'ORDER' },
  { label: '售后', value: 'AFTERSALE' },
  { label: '设计', value: 'DESIGN' },
  { label: '系统', value: 'SYSTEM' },
];

/** 与后端 NotificationTemplateService 的校验保持一致，避免提交后才报 422。 */
const CODE_PATTERN = /^[A-Z0-9_]{3,40}$/;
const TITLE_MAX = 100;
const BODY_MAX = 500;
const REMARK_MAX = 200;

/** 后端代码常量表里已有兜底文案的事件类型，用于提示"不建模板也有通知"。 */
const FALLBACK_EVENT_TYPES = [
  'ORDER_CREATED',
  'ORDER_PAID',
  'ORDER_CANCELLED',
  'ORDER_SHIPPED',
  'AFTERSALE_RESOLVED',
  'REFUND_SUCCEEDED',
];

/** Select 只接受 string/number 值，这里用枚举再映射成后端需要的布尔。 */
type EnabledFilter = '' | 'DISABLED' | 'ENABLED';

interface TemplateQuery {
  enabled?: EnabledFilter;
  templateCode?: string;
}

const ENABLED_OPTIONS: { label: string; value: EnabledFilter }[] = [
  { label: '全部状态', value: '' },
  { label: '仅启用', value: 'ENABLED' },
  { label: '仅停用', value: 'DISABLED' },
];

/** 空值表示不限状态：usePagedList 会把空字符串过滤掉，所以这里要显式区分三种取值。 */
function enabledParam(value: EnabledFilter | undefined) {
  if (value === 'ENABLED') return true;
  if (value === 'DISABLED') return false;
  return undefined;
}

const {
  changePage,
  error: listError,
  load,
  loading,
  pagination,
  query,
  reset,
  rows,
  search,
} = usePagedList<NotificationTemplate, TemplateQuery>(
  (params) =>
    notificationTemplateApi.list({
      enabled: enabledParam(params.enabled),
      pageNum: params.pageNum,
      pageSize: params.pageSize,
      templateCode: params.templateCode?.trim() || undefined,
    }),
  { enabled: '', templateCode: '' },
);

const failed = computed(() => Boolean(listError.value));

const columns: TableColumnsType<NotificationTemplate> = [
  { title: '事件类型', dataIndex: 'templateCode', width: 200 },
  { title: '业务类型', dataIndex: 'bizType', width: 100 },
  { title: '标题模板', dataIndex: 'title', width: 240 },
  { title: '正文模板', key: 'body', width: 320 },
  { title: '修订号', dataIndex: 'version', width: 90 },
  { title: '状态', key: 'status', width: 110 },
  { title: '操作', key: 'action', fixed: 'right', width: 150 },
];

async function toggle(record: NotificationTemplate) {
  try {
    await runIdempotent(`notify-template:toggle:${record.id}`, (requestId) =>
      notificationTemplateApi.update(
        record.id,
        {
          bizType: record.bizType,
          title: record.title,
          body: record.body,
          enabled: record.enabled !== 1,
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

async function remove(record: NotificationTemplate) {
  try {
    await notificationTemplateApi.remove(record.id);
    await load();
  } catch {
    // 请求拦截器已提示错误
  }
}

// ---------------- 新增 / 编辑 ----------------
const editorOpen = ref(false);
const saving = ref(false);
const editing = ref<NotificationTemplate>();
const formCode = ref('');
const formBizType = ref<NotificationBizType>('ORDER');
const formTitle = ref('');
const formBody = ref('');
const formEnabled = ref(true);
const formRemark = ref('');

const editorTitle = computed(() =>
  editing.value ? `编辑 ${editing.value.templateCode}` : '新增通知模板',
);

function openCreate() {
  editing.value = undefined;
  formCode.value = '';
  formBizType.value = 'ORDER';
  formTitle.value = '';
  formBody.value = '';
  formEnabled.value = true;
  formRemark.value = '';
  editorOpen.value = true;
}

function openEdit(record: NotificationTemplate) {
  editing.value = record;
  formCode.value = record.templateCode;
  formBizType.value = record.bizType;
  formTitle.value = record.title;
  formBody.value = record.body;
  formEnabled.value = record.enabled === 1;
  formRemark.value = record.remark ?? '';
  editorOpen.value = true;
}

function validate(): string | undefined {
  if (!editing.value && !CODE_PATTERN.test(formCode.value.trim())) {
    return '事件类型只能是大写字母、数字或下划线，长度 3-40';
  }
  if (!formTitle.value.trim()) return '请填写标题模板';
  if (formTitle.value.trim().length > TITLE_MAX) {
    return `标题模板不能超过 ${TITLE_MAX} 字`;
  }
  if (!formBody.value.trim()) return '请填写正文模板';
  if (formBody.value.trim().length > BODY_MAX) {
    return `正文模板不能超过 ${BODY_MAX} 字`;
  }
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
    const remark = formRemark.value.trim();
    await (editing.value
      ? runIdempotent(
          `notify-template:update:${editing.value.id}`,
          (requestId) =>
            notificationTemplateApi.update(
              editing.value!.id,
              {
                bizType: formBizType.value,
                title: formTitle.value.trim(),
                body: formBody.value.trim(),
                enabled: formEnabled.value,
                remark,
              },
              requestId,
            ),
        )
      : runIdempotent(
          `notify-template:create:${formCode.value.trim()}`,
          (requestId) =>
            notificationTemplateApi.create(
              {
                templateCode: formCode.value.trim(),
                bizType: formBizType.value,
                title: formTitle.value.trim(),
                body: formBody.value.trim(),
                enabled: formEnabled.value,
                remark,
              },
              requestId,
            ),
        ));
    editorOpen.value = false;
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="通知模板配置"
        description="租户级通知文案：启用模板优先，缺行或停用回退后端代码兜底文案，因此停用不会停止通知本身。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button
            v-access:code="['nail:notification-template:create']"
            type="primary"
            @click="openCreate"
          >
            新增模板
          </Button>
        </template>
      </NailPageHeader>

      <NailFilterBar :model="query" @search="search" @reset="reset">
        <AFormItem label="事件类型">
          <Input
            v-model:value="query.templateCode"
            placeholder="按事件类型搜索，例如 ORDER_PAID"
            class="w-64"
            allow-clear
            @press-enter="search"
          />
        </AFormItem>
        <AFormItem label="状态">
          <Select
            v-model:value="query.enabled"
            :options="ENABLED_OPTIONS"
            class="w-36"
            @change="search"
          />
        </AFormItem>
      </NailFilterBar>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="通知模板读取失败，请重试。"
      />

      <Alert type="info" show-icon>
        <template #message>
          <span>
            占位符写 <code>${key}</code>，可用变量来自事件负载与
            <code>orderNo</code> / <code>orderId</code> /
            <code>eventType</code>； 未知占位符会原样保留，便于发现拼写错误。
          </span>
        </template>
        <template #description>
          <span class="text-xs">
            以下是代码已内置兜底文案的事件类型：
            {{
              FALLBACK_EVENT_TYPES.join('、')
            }}。为其它事件类型建模板会新开启该类通知。
          </span>
        </template>
      </Alert>

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="pagination"
        :scroll="{ x: 1200 }"
        @change="changePage"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'bizType'">
            <Tag>{{ (record as NotificationTemplate).bizType }}</Tag>
          </template>
          <template v-else-if="column.key === 'body'">
            <Tooltip :title="(record as NotificationTemplate).body">
              <span class="block max-w-72 truncate">
                {{ (record as NotificationTemplate).body }}
              </span>
            </Tooltip>
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag
              :color="
                (record as NotificationTemplate).enabled === 1
                  ? 'green'
                  : 'default'
              "
            >
              {{
                (record as NotificationTemplate).enabled === 1
                  ? '启用'
                  : '停用（回退兜底文案）'
              }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button
                v-access:code="['nail:notification-template:edit']"
                type="link"
                size="small"
                @click="openEdit(record as NotificationTemplate)"
              >
                编辑
              </Button>
              <Button
                v-access:code="['nail:notification-template:edit']"
                type="link"
                size="small"
                @click="toggle(record as NotificationTemplate)"
              >
                {{
                  (record as NotificationTemplate).enabled === 1
                    ? '停用'
                    : '启用'
                }}
              </Button>
              <Popconfirm
                title="删除后该事件类型回退代码兜底文案，历史通知不受影响。确认删除？"
                ok-text="删除"
                cancel-text="取消"
                @confirm="remove(record as NotificationTemplate)"
              >
                <Button
                  v-access:code="['nail:notification-template:remove']"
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
      :width="720"
      @ok="save"
    >
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="template-code">事件类型</label>
          <Input
            id="template-code"
            v-model:value="formCode"
            :maxlength="40"
            :disabled="Boolean(editing) || saving"
            placeholder="例如 ORDER_PAID"
          />
          <p v-if="editing" class="text-muted-foreground mt-1 text-xs">
            事件类型是既有通知的追溯键，创建后不可修改。
          </p>
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="template-biz">业务类型</label>
          <Select
            id="template-biz"
            v-model:value="formBizType"
            :options="BIZ_TYPE_OPTIONS"
            class="w-48"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="template-title">标题</label>
          <Input
            id="template-title"
            v-model:value="formTitle"
            :maxlength="TITLE_MAX"
            show-count
            :disabled="saving"
            placeholder="例如 订单 ${orderNo} 已支付"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="template-body">正文模板</label>
          <Textarea
            id="template-body"
            v-model:value="formBody"
            :rows="4"
            :maxlength="BODY_MAX"
            show-count
            :disabled="saving"
            placeholder="例如 订单 ${orderNo} 收款成功，我们会尽快安排制作。"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="template-remark">备注</label>
          <Input
            id="template-remark"
            v-model:value="formRemark"
            :maxlength="REMARK_MAX"
            :disabled="saving"
            placeholder="给同事看的说明，例如本次调整原因"
          />
        </div>
        <Space>
          <span class="text-sm">启用</span>
          <Switch v-model:checked="formEnabled" :disabled="saving" />
          <span class="text-muted-foreground text-xs">
            停用后该事件类型回退代码兜底文案
          </span>
        </Space>
      </Space>
    </Modal>
  </Page>
</template>
