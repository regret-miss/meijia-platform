<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { NailTenantFeature } from '#/api/nail/tenant-feature';

import { onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { ReloadOutlined } from '@ant-design/icons-vue';
import {
  Alert,
  Button,
  Switch,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { tenantFeatureApi } from '#/api/nail/tenant-feature';

import { formatDateTime } from '../_shared/format';
import NailPageHeader from '../components/page-header.vue';

/** 后端白名单（TenantFeatureService.SUPPORTED_FEATURE_CODES）的中文名；未登记的新键回退展示原始键名。 */
const FEATURE_LABELS: Record<string, string> = {
  'nail.booking': '预约与客户',
  'nail.catalog': '服务与商品目录',
  'nail.creation': '设计创作',
  'nail.dashboard': '经营看板',
  'nail.reception': '接待与知识库',
  'nail.touch': '触达任务',
};

const rows = ref<NailTenantFeature[]>([]);
const loading = ref(false);
const failed = ref(false);
/** 正在提交的功能键：只锁当前行，避免一个开关在途中把整表按钮都禁掉。 */
const savingCodes = ref<string[]>([]);

const columns: TableColumnsType<NailTenantFeature> = [
  { title: '功能键', dataIndex: 'featureCode', width: 180 },
  { title: '功能', key: 'featureName', width: 200 },
  { title: '状态', key: 'status', width: 110 },
  { title: '生效窗口', key: 'window', width: 260 },
  { title: '备注', dataIndex: 'remark', width: 220 },
  { title: '操作', key: 'action', fixed: 'right', width: 130 },
];

function featureName(code: string) {
  return FEATURE_LABELS[code] ?? code;
}

/** 生效窗口只读展示；窗口之外的开关读口径仍按未开通处理，不随启用状态放宽。 */
function windowLabel(record: NailTenantFeature) {
  const from = record.effectiveFrom
    ? `${formatDateTime(record.effectiveFrom)} 起`
    : '立即生效';
  const to = record.effectiveTo
    ? `${formatDateTime(record.effectiveTo)} 止`
    : '长期有效';
  return `${from}，${to}`;
}

function isSaving(record: NailTenantFeature) {
  return savingCodes.value.includes(record.featureCode);
}

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await tenantFeatureApi.list();
  } catch {
    rows.value = [];
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

onMounted(load);

async function toggle(record: NailTenantFeature, enabled: boolean) {
  savingCodes.value = [...savingCodes.value, record.featureCode];
  try {
    await tenantFeatureApi.toggle(record.featureCode, { enabled });
    await load();
  } catch {
    // 请求拦截器已提示错误；失败后回读一次，把开关拨回服务端真实状态。
    await load();
  } finally {
    savingCodes.value = savingCodes.value.filter(
      (code) => code !== record.featureCode,
    );
  }
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="功能开关配置"
        description="开关决定全店可用能力，只作用于当前登录门店（租户取自会话，页面不传门店标识）；启停用只改开关与备注，不越过生效窗口。"
      >
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="load">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </Tooltip>
        </template>
      </NailPageHeader>

      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="功能开关读取失败，请重试。"
      />

      <Alert type="info" show-icon>
        <template #message>
          <span>
            可维护的功能键由后端白名单限定，越界的功能键不会落库；从未维护过的功能键也会
            以"停用"占位出现，打开即补建该行。
          </span>
        </template>
        <template #description>
          <span class="text-xs">
            状态是落库的开关值；生效窗口尚未开始的开关即使显示"启用"，各端也仍按未开通处理。
          </span>
        </template>
      </Alert>

      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        row-key="featureCode"
        :pagination="false"
        :scroll="{ x: 1100 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'featureName'">
            {{ featureName((record as NailTenantFeature).featureCode) }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag
              :color="
                (record as NailTenantFeature).enabled ? 'green' : 'default'
              "
            >
              {{ (record as NailTenantFeature).enabled ? '启用' : '停用' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'window'">
            {{ windowLabel(record as NailTenantFeature) }}
          </template>
          <template v-else-if="column.key === 'action'">
            <Tooltip
              :title="
                (record as NailTenantFeature).enabled
                  ? '停用后全店不可用该能力'
                  : '启用后全店可用该能力'
              "
            >
              <Switch
                v-access:code="['nail:tenant-feature:edit']"
                :checked="(record as NailTenantFeature).enabled"
                :loading="isSaving(record as NailTenantFeature)"
                size="small"
                @change="toggle(record as NailTenantFeature, Boolean($event))"
              />
            </Tooltip>
          </template>
        </template>
      </Table>
    </div>
  </Page>
</template>
