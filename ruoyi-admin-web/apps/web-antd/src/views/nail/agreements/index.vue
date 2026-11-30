<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { AgreementType, ConsumerAgreement } from '#/api/nail/agreement';

import { computed, onMounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  FormItem as AFormItem,
  Input,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Textarea,
  Tooltip,
} from 'ant-design-vue';

import { agreementAdminApi } from '#/api/nail/agreement';

import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

const TYPE_OPTIONS: { label: string; value: AgreementType }[] = [
  { label: '服务条款', value: 'TERMS' },
  { label: '隐私政策', value: 'PRIVACY' },
  { label: '手部照片处理', value: 'HAND_PHOTO' },
  { label: '营销同意', value: 'MARKETING' },
];

/** 与后端 @Pattern 保持一致，避免提交后才报 422。 */
const VERSION_PATTERN = /^[a-zA-Z0-9._-]{1,40}$/;
const TITLE_MAX = 160;
const CONTENT_MAX = 20_000;

const type = ref<AgreementType>('TERMS');
const rows = ref<ConsumerAgreement[]>([]);
const loading = ref(false);
const failed = ref(false);

/** 后端未声明返回顺序，这里按生效时间倒序推导"消费者当前生效的版本"。 */
const ordered = computed(() =>
  [...rows.value].sort((a, b) => (a.effectiveFrom < b.effectiveFrom ? 1 : -1)),
);
const latestId = computed(() => ordered.value[0]?.id);

const selected = ref<ConsumerAgreement>();

const columns: TableColumnsType<ConsumerAgreement> = [
  { title: '版本号', dataIndex: 'version', width: 150 },
  { title: '标题', dataIndex: 'title', width: 240 },
  { title: '生效时间', dataIndex: 'effectiveFrom', width: 180 },
  { title: '发布人 ID', dataIndex: 'publishedBy', width: 140 },
  { title: '内容哈希', key: 'contentHash', width: 200 },
  { title: '操作', key: 'action', fixed: 'right', width: 100 },
];

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await agreementAdminApi.versions(type.value);
    const keep = rows.value.find((row) => row.id === selected.value?.id);
    selected.value = keep ?? ordered.value[0];
  } catch {
    rows.value = [];
    selected.value = undefined;
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

function switchType() {
  selected.value = undefined;
  void load();
}

/** 筛选条查询：按当前类型重读版本列表。 */
function search() {
  void load();
}

/** 筛选条重置：回到默认协议类型，由 type 监听触发重读。 */
function reset() {
  type.value = 'TERMS';
}

// 切换类型时列表由 switchType 触发；首次进入由 onMounted 触发。
watch(type, switchType);
onMounted(load);

function inspect(record: ConsumerAgreement) {
  selected.value = record;
}

// ---------------- 发布新版本 ----------------
const publishOpen = ref(false);
const publishing = ref(false);
const formVersion = ref('');
const formTitle = ref('');
const formContent = ref('');

function openPublish() {
  formVersion.value = '';
  formTitle.value = '';
  formContent.value = '';
  publishOpen.value = true;
}

function validate(): string | undefined {
  const version = formVersion.value.trim();
  const title = formTitle.value.trim();
  const content = formContent.value.trim();
  if (!VERSION_PATTERN.test(version)) {
    return '版本号只能包含字母、数字、点、下划线和短横线，长度 1-40';
  }
  if (!title) return '请填写协议标题';
  if (title.length > TITLE_MAX) return `协议标题不能超过 ${TITLE_MAX} 字`;
  if (!content) return '请填写协议正文';
  if (content.length > CONTENT_MAX) return `协议正文不能超过 ${CONTENT_MAX} 字`;
  return undefined;
}

async function publish() {
  const invalid = validate();
  if (invalid) {
    message.warning(invalid);
    return;
  }
  const version = formVersion.value.trim();
  publishing.value = true;
  try {
    // 同一 type + version 后端拒绝覆盖，重试复用同一幂等号即可。
    await runIdempotent(`agreement:${type.value}:${version}`, (requestId) =>
      agreementAdminApi.publish(
        {
          type: type.value,
          version,
          title: formTitle.value.trim(),
          content: formContent.value.trim(),
        },
        requestId,
      ),
    );
    publishOpen.value = false;
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    publishing.value = false;
  }
}

const typeLabel = computed(
  () => TYPE_OPTIONS.find((item) => item.value === type.value)?.label ?? '',
);
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="协议版本管理"
        description="发布服务条款、隐私政策与手部照片处理协议版本。已发布版本不可覆盖原文。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button
            v-access:code="['nail:agreement:publish']"
            type="primary"
            @click="openPublish"
          >
            发布新版本
          </Button>
        </template>
      </NailPageHeader>
      <NailFilterBar :model="{ type }" @search="search" @reset="reset">
        <AFormItem>
          <template #label>
            协议类型
            <HelpHint
              text="未发布任何版本的协议类型，消费者端无法展示对应条款。带「最新生效」标记的是按生效时间推导的当前版本。"
            />
          </template>
          <Select
            id="agreement-type"
            v-model:value="type"
            :options="TYPE_OPTIONS"
            style="width: 192px"
          />
        </AFormItem>
      </NailFilterBar>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="协议版本读取失败，请重试。"
      />
      <Table
        :columns="columns"
        :data-source="ordered"
        :loading="loading"
        row-key="id"
        :pagination="false"
        :scroll="{ x: 1040 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.dataIndex === 'version'">
            <Space>
              <span>{{ (record as ConsumerAgreement).version }}</span>
              <Tag v-if="(record as ConsumerAgreement).id === latestId" color="green">
                最新生效
              </Tag>
            </Space>
          </template>
          <template v-else-if="column.key === 'contentHash'">
            <Tooltip :title="(record as ConsumerAgreement).contentHash">
              <span class="block max-w-44 truncate">
                {{ (record as ConsumerAgreement).contentHash }}
              </span>
            </Tooltip>
          </template>
          <template v-else-if="column.key === 'action'">
            <Button type="link" size="small" @click="inspect(record as ConsumerAgreement)">
              查看正文
            </Button>
          </template>
        </template>
      </Table>
      <NailDetailSection title="正文预览">
        <template v-if="selected">
          <Space class="mb-4" wrap>
            <Tag color="blue">{{ typeLabel }}</Tag>
            <span class="text-sm">{{ selected.title }}</span>
            <span class="text-muted-foreground text-sm">
              版本 {{ selected.version }} · 生效于 {{ selected.effectiveFrom }}
            </span>
          </Space>
          <div
            class="max-h-96 overflow-auto rounded-lg border p-4 text-sm whitespace-pre-wrap"
          >
            {{ selected.content }}
          </div>
        </template>
        <p v-else class="text-muted-foreground text-sm">
          选择一条版本记录查看正文。
        </p>
      </NailDetailSection>
    </div>

    <Modal
      v-model:open="publishOpen"
      :title="`发布${typeLabel}新版本`"
      ok-text="确认发布"
      cancel-text="取消"
      :confirm-loading="publishing"
      :width="720"
      @ok="publish"
    >
      <p class="text-muted-foreground mb-4 text-sm">
        发布后不可覆盖同一版本号的原文；需要修改请发布新版本号。生效时间与内容哈希由服务端写入。
      </p>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="agreement-version">版本号</label>
          <Input
            id="agreement-version"
            v-model:value="formVersion"
            :maxlength="40"
            :disabled="publishing"
            placeholder="例如 2026-09-16 或 v1.2"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="agreement-title">协议标题</label>
          <Input
            id="agreement-title"
            v-model:value="formTitle"
            :maxlength="TITLE_MAX"
            show-count
            :disabled="publishing"
            placeholder="例如 湖湘非遗定制穿戴甲平台隐私政策"
          />
        </div>
        <div class="w-full">
          <label class="mb-1 block text-sm" for="agreement-content">协议正文</label>
          <Textarea
            id="agreement-content"
            v-model:value="formContent"
            :rows="14"
            :maxlength="CONTENT_MAX"
            show-count
            :disabled="publishing"
            placeholder="粘贴完整协议正文。用户端将按此原文展示，并以其哈希留痕。"
          />
        </div>
      </Space>
    </Modal>
  </Page>
</template>