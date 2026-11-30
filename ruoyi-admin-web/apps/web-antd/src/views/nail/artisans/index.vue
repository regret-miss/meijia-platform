<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { NailArtisan, NailArtisanSkill, SkillLevel } from '#/api/nail/artisan';

import { computed, onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Form as AForm,
  FormItem as AFormItem,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { artisanAdminApi } from '#/api/nail/artisan';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailFilterBar from '../components/filter-bar.vue';
import NailDetailSection from '../components/detail-section.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';

const STATUS_OPTIONS = [
  { label: '启用', value: 'ACTIVE' },
  { label: '停用', value: 'INACTIVE' },
];

const LEVEL_LABELS: Record<string, string> = {
  STANDARD: '标准',
  SENIOR: '高级',
};

function levelLabel(level?: null | string) {
  if (!level) return '-';
  return LEVEL_LABELS[level] ?? level;
}

const columns: TableColumnsType<NailArtisan> = [
  { title: '美甲师 ID', dataIndex: 'id', width: 110 },
  { title: '名称', dataIndex: 'displayName', width: 140 },
  { title: '用户 ID', dataIndex: 'userId', width: 110 },
  { title: '手机号（密文）', dataIndex: 'phoneCipher', width: 200 },
  { title: '状态', key: 'status', width: 100 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
  { title: '操作', key: 'action', fixed: 'right', width: 150 },
];

// ---------- list ----------
const status = ref<string | undefined>(undefined);
const rows = ref<NailArtisan[]>([]);
const loading = ref(false);
const failed = ref(false);

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await artisanAdminApi.list(status.value);
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

// 技能维护需要从列表中选择美甲师，进入页面时先加载一次列表。
onMounted(load);

/** 重置状态筛选：清空后按全量重新加载。 */
function resetStatus() {
  status.value = undefined;
  return load();
}

// ---------- register ----------
const registerOpen = ref(false);
const registering = ref(false);
const formUserId = ref<number>();
const formDisplayName = ref('');
const formPhone = ref('');

function openRegister() {
  formUserId.value = undefined;
  formDisplayName.value = '';
  formPhone.value = '';
  registerOpen.value = true;
}

async function submitRegister() {
  if (!formUserId.value) {
    message.warning('请输入用户 ID');
    return;
  }
  if (!formDisplayName.value.trim()) {
    message.warning('请输入美甲师名称');
    return;
  }
  registering.value = true;
  const userId = formUserId.value;
  const displayName = formDisplayName.value.trim();
  const phoneCipher = formPhone.value.trim();
  try {
    await runIdempotent(
      `artisan-register-${userId}-${displayName}-${phoneCipher}`,
      (requestId) =>
        artisanAdminApi.register(
          {
            userId,
            displayName,
            phoneCipher: phoneCipher || undefined,
          },
          requestId,
        ),
    );
    message.success('美甲师已登记');
    registerOpen.value = false;
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    registering.value = false;
  }
}

// ---------- status ----------
const switching = ref<number | string>('');

async function toggleStatus(record: NailArtisan) {
  const action = record.status === 'ACTIVE' ? 'SUSPEND' : 'ACTIVATE';
  switching.value = record.id;
  try {
    await runIdempotent(`artisan-status-${record.id}-${action}`, (requestId) =>
      artisanAdminApi.status(record.id, action, requestId),
    );
    message.success(action === 'ACTIVATE' ? '已启用' : '已停用');
    await load();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    switching.value = '';
  }
}

// ---------- capacity ----------
const capacityOpen = ref(false);
const capacitySaving = ref(false);
const capacityArtisan = ref<NailArtisan>();
const capacityWorkDate = ref('');
const capacityValue = ref<number>(10);

function openCapacity(record: NailArtisan) {
  capacityArtisan.value = record;
  capacityWorkDate.value = '';
  capacityValue.value = 10;
  capacityOpen.value = true;
}

async function submitCapacity() {
  const artisan = capacityArtisan.value;
  if (!artisan) return;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(capacityWorkDate.value.trim())) {
    message.warning('请输入工作日期（YYYY-MM-DD）');
    return;
  }
  if (!capacityValue.value || capacityValue.value < 0) {
    message.warning('请输入有效产能');
    return;
  }
  capacitySaving.value = true;
  const workDate = capacityWorkDate.value.trim();
  const capacity = capacityValue.value;
  try {
    await runIdempotent(
      `artisan-capacity-${artisan.id}-${workDate}-${capacity}`,
      (requestId) =>
        artisanAdminApi.capacity(
          artisan.id,
          { workDate, capacity },
          requestId,
        ),
    );
    message.success('产能已保存');
    capacityOpen.value = false;
  } catch {
    // 请求拦截器已提示错误
  } finally {
    capacitySaving.value = false;
  }
}

// ---------- skills ----------
const skillArtisanId = ref<number | string | undefined>();
const skillCraftCode = ref('');
const skillLevel = ref<SkillLevel>('STANDARD');
const skillSaving = ref(false);
const skillFailed = ref(false);
const sessionSkills = ref<NailArtisanSkill[]>([]);

const SKILL_LEVEL_OPTIONS: { label: string; value: SkillLevel }[] = [
  { label: '标准 STANDARD', value: 'STANDARD' },
  { label: '高级 SENIOR', value: 'SENIOR' },
];

const artisanOptions = computed(() =>
  rows.value.map((item) => ({
    label: `${item.displayName}（${item.id}）`,
    value: item.id,
  })),
);

const skillColumns: TableColumnsType<NailArtisanSkill> = [
  { title: '美甲师 ID', dataIndex: 'artisanId', width: 140 },
  { title: '工艺编码', dataIndex: 'craftCode', width: 180 },
  { title: '等级', key: 'level', width: 110 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
];

async function submitSkill() {
  const artisanId = skillArtisanId.value;
  if (!artisanId) {
    message.warning('请选择美甲师');
    return;
  }
  const craftCode = skillCraftCode.value.trim();
  if (!craftCode) {
    message.warning('请输入工艺编码');
    return;
  }
  const level = skillLevel.value;
  skillSaving.value = true;
  skillFailed.value = false;
  try {
    const skill = await runIdempotent(
      `artisan-skill-${artisanId}-${craftCode}-${level}`,
      (requestId) =>
        artisanAdminApi.skill(artisanId, { craftCode, level }, requestId),
    );
    message.success('技能已维护');
    if (
      !sessionSkills.value.some((item) => String(item.id) === String(skill.id))
    ) {
      sessionSkills.value = [...sessionSkills.value, skill];
    }
    skillCraftCode.value = '';
  } catch {
    skillFailed.value = true;
  } finally {
    skillSaving.value = false;
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="美甲师管理"
        description="美甲师列表、登记、启用停用与日产能设置。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
          <Button type="primary" @click="openRegister">新增美甲师</Button>
        </template>
      </NailPageHeader>

      <NailFilterBar :model="{ status }" @search="load" @reset="resetStatus">
        <AFormItem label="状态">
          <Select
            v-model:value="status"
            :options="STATUS_OPTIONS"
            allow-clear
            placeholder="全部状态"
            style="width: 176px"
            @change="load"
          />
        </AFormItem>
      </NailFilterBar>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="美甲师列表读取失败，请重试。"
      />

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :pagination="false"
        :scroll="{ x: 1040 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as NailArtisan).status)">
              {{ statusLabel((record as NailArtisan).status) }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button
                type="link"
                size="small"
                :loading="switching === (record as NailArtisan).id"
                @click="toggleStatus(record as NailArtisan)"
              >
                {{
                  (record as NailArtisan).status === 'ACTIVE' ? '停用' : '启用'
                }}
              </Button>
              <Button
                type="link"
                size="small"
                @click="openCapacity(record as NailArtisan)"
              >
                产能
              </Button>
            </Space>
          </template>
        </template>
      </Table>

      <NailDetailSection title="技能维护">
        <AForm class="mb-4" layout="inline">
          <AFormItem>
            <template #label>
              美甲师
              <HelpHint
                text="为美甲师维护工艺技能：选择上方列表中的美甲师，填写工艺编码与等级后提交。后台暂无技能列表接口，提交成功的结果仅在下方“本次会话已维护的技能”中展示。"
              />
            </template>
            <Select
              v-model:value="skillArtisanId"
              :options="artisanOptions"
              allow-clear
              show-search
              option-filter-prop="label"
              class="w-64"
              placeholder="选择美甲师"
            />
          </AFormItem>
          <AFormItem label="工艺编码">
            <Input
              v-model:value="skillCraftCode"
              :maxlength="64"
              class="w-48"
              placeholder="工艺编码"
            />
          </AFormItem>
          <AFormItem label="等级">
            <Select
              v-model:value="skillLevel"
              class="w-44"
              :options="SKILL_LEVEL_OPTIONS"
            />
          </AFormItem>
          <AFormItem>
            <Button type="primary" :loading="skillSaving" @click="submitSkill">
              提交技能
            </Button>
          </AFormItem>
        </AForm>
        <Alert
          v-if="skillFailed"
          type="error"
          show-icon
          message="技能维护失败，请重试。"
        />
      </NailDetailSection>

      <NailDetailSection title="本次会话已维护的技能">
        <Table
          :columns="skillColumns"
          :data-source="sessionSkills"
          :pagination="false"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'level'">
              {{ levelLabel((record as NailArtisanSkill).level) }}
            </template>
          </template>
        </Table>
      </NailDetailSection>
    </div>

    <Modal
      v-model:open="registerOpen"
      title="新增美甲师"
      :confirm-loading="registering"
      @ok="submitRegister"
    >
      <Space class="w-full" direction="vertical">
        <label for="artisan-user-id">用户 ID</label>
        <InputNumber
          id="artisan-user-id"
          v-model:value="formUserId"
          class="w-full"
          placeholder="关联的用户 ID"
        />
        <label for="artisan-name">名称</label>
        <Input
          id="artisan-name"
          v-model:value="formDisplayName"
          :maxlength="50"
          placeholder="美甲师名称"
        />
        <label for="artisan-phone">手机号（密文）</label>
        <Input
          id="artisan-phone"
          v-model:value="formPhone"
          :maxlength="200"
          placeholder="加密后的手机号（可选）"
        />
      </Space>
    </Modal>

    <Modal
      v-model:open="capacityOpen"
      :title="`设置产能 - ${capacityArtisan?.displayName ?? ''}`"
      :confirm-loading="capacitySaving"
      @ok="submitCapacity"
    >
      <Space class="w-full" direction="vertical">
        <label for="capacity-date">工作日期</label>
        <Input
          id="capacity-date"
          v-model:value="capacityWorkDate"
          placeholder="YYYY-MM-DD"
        />
        <label for="capacity-value">产能（单/日）</label>
        <InputNumber
          id="capacity-value"
          v-model:value="capacityValue"
          :min="0"
          :precision="0"
          class="w-full"
        />
      </Space>
    </Modal>
  </Page>
</template>
