<script setup lang="ts">
import type { WorkbenchProjectItem } from '@vben/common-ui';

import { computed } from 'vue';
import { useRouter } from 'vue-router';

import { useAccess } from '@vben/access';
import { WorkbenchHeader, WorkbenchProject } from '@vben/common-ui';
import { preferences } from '@vben/preferences';
import { useUserStore } from '@vben/stores';

import Analytics from '../analytics/index.vue';

const userStore = useUserStore();
const router = useRouter();
const { hasAccessByCodes } = useAccess();
const modules = [
  {
    title: '预约排班',
    content: '查看预约、到店状态与排班空档。',
    icon: 'solar:calendar-date-outline',
    url: '/nail/appointments',
    permission: 'nail:appointment:list',
  },
  {
    title: '客户档案',
    content: '维护客户偏好、到店记录与补甲周期。',
    icon: 'solar:users-group-rounded-outline',
    url: '/nail/customers',
    permission: 'nail:customer:list',
  },
  {
    title: '款式资产',
    content: '整理门店款式、风格标签与版权状态。',
    icon: 'solar:gallery-outline',
    url: '/nail/style-assets',
    permission: 'nail:style-asset:list',
  },
  {
    title: 'AI 创作',
    content: '生成新款灵感，审阅并采纳创作结果。',
    icon: 'solar:magic-stick-3-outline',
    url: '/nail/creation',
    permission: 'nail:creation:list',
  },
  {
    title: '服务价目',
    content: '配置护理、延长、卸甲等服务价目。',
    icon: 'solar:bill-list-outline',
    url: '/nail/services',
    permission: 'nail:service:list',
  },
  {
    title: '零售商品',
    content: '管理穿戴甲、护理油及门店零售库存。',
    icon: 'solar:box-outline',
    url: '/nail/products',
    permission: 'nail:product:list',
  },
  {
    title: '接待工作台',
    content: '处理客户咨询和转人工任务。',
    icon: 'solar:inbox-line-outline',
    url: '/nail/conversations',
    permission: 'nail:conversation:list',
  },
];
const projectItems = computed<WorkbenchProjectItem[]>(() =>
  modules
    .filter((item) => hasAccessByCodes([item.permission]))
    .map((item) => ({ ...item, color: '#a24663', date: '', group: '' })),
);

function navTo(item: WorkbenchProjectItem) {
  if (item.url) void router.push(item.url);
}
</script>

<template>
  <div class="p-4">
    <WorkbenchHeader
      :avatar="userStore.userInfo?.avatar || preferences.app.defaultAvatar"
    >
      <template #title>
        您好，{{
          userStore.userInfo?.realName || userStore.userInfo?.username
        }}。
      </template>
      <template #description>查看门店经营进展，进入业务模块处理待办。</template>
    </WorkbenchHeader>
    <WorkbenchProject
      v-if="projectItems.length > 0"
      :items="projectItems"
      class="mt-4"
      title="经营模块"
      @click="navTo"
    />
  </div>
  <Analytics />
</template>
